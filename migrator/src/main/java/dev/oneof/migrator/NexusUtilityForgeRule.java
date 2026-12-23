package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.InfixExpression;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.Name;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class NexusUtilityForgeRule {
    static final String ST_MATH_MAPPING_PREFIX = "MC1211_FORGE1201_NEXUSLIB_MATH_BERP";
    private static final String PARTICLE_MAPPING_PREFIX = "MC1211_FORGE1201_NEXUSLIB_CLOUD_PARTICLE_RENDER_TYPE";
    private static final String PLATFORM_MAPPING_PREFIX = "MC1211_FORGE1201_NLSERVICES_PLATFORM";
    private static final String NL_MATH_IMPORT = "net.hecco.nexuslib.lib.util.NLMath";
    private static final String NL_PARTICLE_IMPORT = "net.hecco.nexuslib.lib.util.NLParticleRenderTypes";
    private static final String NL_SERVICES_IMPORT = "net.hecco.nexuslib.platform.NLServices";

    record Result(
            List<String> appliedMappings,
            Set<String> resolvedImports,
            List<String> unresolvedImports
    ) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            resolvedImports = Set.copyOf(resolvedImports);
            unresolvedImports = List.copyOf(unresolvedImports);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        return apply(unit, rewrite, profile, Set.of());
    }

    Result apply(
            CompilationUnit unit,
            ASTRewrite rewrite,
            MigrationProfile profile,
            Set<String> alreadyResolvedImports
    ) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), Set.of(), List.of());
        }

        List<String> applied = new ArrayList<>();
        Set<ASTNode> handledNodes = new HashSet<>();
        boolean ledgerScreen = unit.getPackage() != null
                && unit.getPackage().getName().getFullyQualifiedName()
                .equals("net.hecco.subterrous.definition.client.gui.screen.ledger");
        boolean ledgerNetworkApproved = alreadyResolvedImports.contains(NL_SERVICES_IMPORT);
        AST ast = unit.getAST();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (isNamedReceiver(node.getExpression(), "NLMath")
                        && node.getName().getIdentifier().equals("berp")
                        && node.arguments().size() == 4) {
                    MethodInvocation replacement = ast.newMethodInvocation();
                    replacement.setExpression(ast.newSimpleName("STMath"));
                    replacement.setName(ast.newSimpleName("berp"));
                    for (Object argument : node.arguments()) {
                        replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) argument));
                    }
                    rewrite.replace(node, replacement, null);
                    handledNodes.add(node);
                    ensureImport(unit, rewrite, "net.hecco.subterrous.util.STMath");
                    addUnique(applied, ST_MATH_MAPPING_PREFIX + " at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + ": mapped the verified easing helper to the generated Forge support implementation");
                    return true;
                }

                if (isNetworkReceiver(node.getExpression())) {
                    if (ledgerScreen && !ledgerNetworkApproved) {
                        return true;
                    }
                    String method = node.getName().getIdentifier();
                    String targetMethod = switch (method) {
                        case "sendToServer" -> "sendToServer";
                        case "sendToPlayer" -> "sendToPlayer";
                        case "sendToPlayersTrackingChunk" -> "sendToTrackingChunk";
                        case "sendToAllInChunk" -> "sendToAllInChunk";
                        default -> null;
                    };
                    if (targetMethod == null || !isVerifiedNetworkCall(node)) {
                        return true;
                    }
                    MethodInvocation call = ast.newMethodInvocation();
                    call.setExpression(ast.newSimpleName("STNetwork"));
                    call.setName(ast.newSimpleName(targetMethod));
                    for (Object argument : node.arguments()) {
                        call.arguments().add(ASTNode.copySubtree(ast, (ASTNode) argument));
                    }
                    rewrite.replace(node, call, null);
                    handledNodes.add(node);
                    ensureImport(unit, rewrite, "net.hecco.subterrous.network.STNetwork");
                    addUnique(applied, "MC1211_FORGE1201_SIMPLE_CHANNEL_SEND_" + targetMethod
                            + " at line " + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                if (isCreativeTabRegistryCall(node)) {
                    // CreativeTabForgeRule has already replaced this verified call with the local Forge adapter.
                    // Mark the original invocation as handled so NLServices can be removed once its remaining
                    // platform calls have also been mapped.
                    handledNodes.add(node);
                    return true;
                }

                if (isNamedReceiver(node.getExpression(), "PacketDistributor")
                        && node.getName().getIdentifier().equals("sendToPlayer")
                        && node.arguments().size() == 2
                        && isPayloadArgument((Expression) node.arguments().get(1), node, Set.of(
                                "CladdingMaterialsSyncPayload", "NoteChannelInstrumentsSyncPayload"))) {
                    MethodInvocation call = ast.newMethodInvocation();
                    call.setExpression(ast.newSimpleName("STNetwork"));
                    call.setName(ast.newSimpleName("sendToPlayer"));
                    for (Object argument : node.arguments()) {
                        call.arguments().add(ASTNode.copySubtree(ast, (ASTNode) argument));
                    }
                    rewrite.replace(node, call, null);
                    handledNodes.add(node);
                    ensureImport(unit, rewrite, "net.hecco.subterrous.network.STNetwork");
                    addUnique(applied, "MC1211_FORGE1201_SIMPLE_CHANNEL_PACKET_DISTRIBUTOR_SEND_TO_PLAYER"
                            + " at line " + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                if (!isPlatformReceiver(node.getExpression())
                        || ledgerScreen && !ledgerNetworkApproved) {
                    return true;
                }

                String method = node.getName().getIdentifier();
                List<?> arguments = node.arguments();
                Expression replacement = switch (method) {
                    case "isModLoaded" -> arguments.size() == 1
                            ? modLoadedExpression(ast, (Expression) arguments.get(0))
                            : null;
                    case "isDevelopmentEnvironment" -> arguments.isEmpty()
                            ? developmentEnvironmentExpression(ast)
                            : null;
                    case "isClientSide" -> arguments.isEmpty()
                            ? clientSideExpression(ast)
                            : null;
                    case "isDatagen" -> arguments.isEmpty()
                            ? datagenExpression(ast)
                            : null;
                    default -> null;
                };
                if (replacement == null) {
                    return true;
                }

                rewrite.replace(node, replacement, null);
                handledNodes.add(node);
                switch (method) {
                    case "isModLoaded" -> ensureImport(unit, rewrite, "net.minecraftforge.fml.ModList");
                    case "isDevelopmentEnvironment" -> ensureImport(unit, rewrite,
                            "net.minecraftforge.fml.loading.FMLEnvironment");
                    case "isClientSide" -> {
                        ensureImport(unit, rewrite, "net.minecraftforge.fml.loading.FMLEnvironment");
                        ensureImport(unit, rewrite, "net.minecraftforge.api.distmarker.Dist");
                    }
                    case "isDatagen" -> ensureImport(unit, rewrite, "net.minecraftforge.data.loading.DatagenModLoader");
                    default -> {
                    }
                }
                addUnique(applied, PLATFORM_MAPPING_PREFIX + "_" + method + " at line "
                        + unit.getLineNumber(node.getStartPosition()));
                return true;
            }

            @Override
            public boolean visit(QualifiedName node) {
                if (!node.getName().getIdentifier().equals("PARTICLE_SHEET_CLOUD")
                        || !node.getQualifier().getFullyQualifiedName().equals("NLParticleRenderTypes")) {
                    return true;
                }
                Name replacement = ast.newName("ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT");
                rewrite.replace(node, replacement, null);
                handledNodes.add(node);
                ensureImport(unit, rewrite, "net.minecraft.client.particle.ParticleRenderType");
                addUnique(applied, PARTICLE_MAPPING_PREFIX + " at line "
                        + unit.getLineNumber(node.getStartPosition())
                        + ": mapped cloud particles to the verified translucent particle sheet render type");
                return true;
            }

            @Override
            public boolean visit(FieldAccess node) {
                if (!node.getName().getIdentifier().equals("PARTICLE_SHEET_CLOUD")
                        || !isNamedReceiver(node.getExpression(), "NLParticleRenderTypes")) {
                    return true;
                }
                Name replacement = ast.newName("ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT");
                rewrite.replace(node, replacement, null);
                handledNodes.add(node);
                ensureImport(unit, rewrite, "net.minecraft.client.particle.ParticleRenderType");
                addUnique(applied, PARTICLE_MAPPING_PREFIX + " at line "
                        + unit.getLineNumber(node.getStartPosition())
                        + ": mapped cloud particles to the verified translucent particle sheet render type");
                return true;
            }
        });

        Set<String> resolvedImports = new HashSet<>();
        List<String> unresolvedImports = new ArrayList<>();
        collectImportResolution(unit, rewrite, NL_MATH_IMPORT, "NLMath", handledNodes,
                resolvedImports, unresolvedImports);
        collectImportResolution(unit, rewrite, NL_PARTICLE_IMPORT, "NLParticleRenderTypes", handledNodes,
                resolvedImports, unresolvedImports);
        if (alreadyResolvedImports.contains(NL_SERVICES_IMPORT)) {
            resolvedImports.add(NL_SERVICES_IMPORT);
        } else {
            collectImportResolution(unit, rewrite, NL_SERVICES_IMPORT, "NLServices", handledNodes,
                    resolvedImports, unresolvedImports);
        }
        collectImportResolution(unit, rewrite,
                "net.neoforged.neoforge.network.PacketDistributor", "PacketDistributor",
                handledNodes, resolvedImports, unresolvedImports);
        return new Result(applied, resolvedImports, unresolvedImports);
    }

    private static Expression modLoadedExpression(AST ast, Expression modId) {
        MethodInvocation get = ast.newMethodInvocation();
        get.setExpression(ast.newSimpleName("ModList"));
        get.setName(ast.newSimpleName("get"));

        MethodInvocation isLoaded = ast.newMethodInvocation();
        isLoaded.setExpression(get);
        isLoaded.setName(ast.newSimpleName("isLoaded"));
        isLoaded.arguments().add(ASTNode.copySubtree(ast, modId));
        return isLoaded;
    }

    private static Expression developmentEnvironmentExpression(AST ast) {
        FieldAccess production = ast.newFieldAccess();
        production.setExpression(ast.newSimpleName("FMLEnvironment"));
        production.setName(ast.newSimpleName("production"));

        PrefixExpression notProduction = ast.newPrefixExpression();
        notProduction.setOperator(PrefixExpression.Operator.NOT);
        notProduction.setOperand(production);
        return notProduction;
    }

    private static Expression clientSideExpression(AST ast) {
        FieldAccess currentDist = ast.newFieldAccess();
        currentDist.setExpression(ast.newSimpleName("FMLEnvironment"));
        currentDist.setName(ast.newSimpleName("dist"));

        InfixExpression isClient = ast.newInfixExpression();
        isClient.setLeftOperand(currentDist);
        isClient.setOperator(InfixExpression.Operator.EQUALS);
        isClient.setRightOperand(ast.newName("Dist.CLIENT"));
        return isClient;
    }

    private static Expression datagenExpression(AST ast) {
        MethodInvocation datagen = ast.newMethodInvocation();
        datagen.setExpression(ast.newSimpleName("DatagenModLoader"));
        datagen.setName(ast.newSimpleName("isRunningDataGen"));
        return datagen;
    }

    private static boolean isVerifiedNetworkCall(MethodInvocation invocation) {
        String method = invocation.getName().getIdentifier();
        List<?> arguments = invocation.arguments();
        return switch (method) {
            case "sendToServer" -> arguments.size() == 1
                    && isPayloadArgument((Expression) arguments.get(0), invocation, Set.of(
                    "PingInventoryNodesPayload",
                    "RequestLedgerRefreshPayload",
                    "MiasmerDancePayload",
                    "BulwarkBashPayload",
                    "StartMiningEntityPayload",
                    "StopMiningEntityPayload"));
            case "sendToPlayer" -> arguments.size() == 2
                    && isPayloadArgument((Expression) arguments.get(1), invocation, Set.of("OpenLedgerDataPayload"));
            case "sendToPlayersTrackingChunk", "sendToAllInChunk" -> arguments.size() == 3
                    && isPayloadArgument((Expression) arguments.get(2), invocation, Set.of(
                    "EntityMiningStatePayload", "BulwarkBashReturnPayload"));
            default -> false;
        };
    }

    private static boolean isPayloadArgument(Expression expression, ASTNode use, Set<String> acceptedTypes) {
        String type = payloadArgumentType(expression, use);
        if (type == null) {
            return false;
        }
        int generic = type.indexOf('<');
        if (generic >= 0) {
            type = type.substring(0, generic);
        }
        int separator = type.lastIndexOf('.');
        String simple = separator >= 0 ? type.substring(separator + 1) : type;
        return acceptedTypes.contains(simple);
    }

    private static String payloadArgumentType(Expression expression, ASTNode use) {
        if (expression instanceof org.eclipse.jdt.core.dom.ClassInstanceCreation creation) {
            return creation.getType().toString();
        }
        if (!(expression instanceof SimpleName name)) {
            return null;
        }
        String variableName = name.getIdentifier();
        MethodDeclaration method = enclosingMethod(use);
        if (method != null) {
            for (Object value : method.parameters()) {
                org.eclipse.jdt.core.dom.SingleVariableDeclaration parameter =
                        (org.eclipse.jdt.core.dom.SingleVariableDeclaration) value;
                if (parameter.getName().getIdentifier().equals(variableName)) {
                    return parameter.getType().toString();
                }
            }
            if (method.getBody() != null) {
                String[] matched = {null};
                int usePosition = use.getStartPosition();
                method.getBody().accept(new ASTVisitor() {
                    @Override
                    public boolean visit(org.eclipse.jdt.core.dom.TypeDeclaration node) {
                        return false;
                    }

                    @Override
                    public boolean visit(org.eclipse.jdt.core.dom.AnonymousClassDeclaration node) {
                        return false;
                    }

                    @Override
                    public boolean visit(org.eclipse.jdt.core.dom.VariableDeclarationFragment fragment) {
                        if (!fragment.getName().getIdentifier().equals(variableName)
                                || fragment.getStartPosition() >= usePosition) {
                            return true;
                        }
                        ASTNode parent = fragment.getParent();
                        if (parent instanceof org.eclipse.jdt.core.dom.VariableDeclarationStatement statement) {
                            matched[0] = statement.getType().toString();
                        } else if (parent instanceof org.eclipse.jdt.core.dom.VariableDeclarationExpression declaration) {
                            matched[0] = declaration.getType().toString();
                        } else if (parent instanceof org.eclipse.jdt.core.dom.FieldDeclaration field) {
                            matched[0] = field.getType().toString();
                        }
                        return true;
                    }
                });
                if (matched[0] != null) {
                    return matched[0];
                }
            }
        }
        TypeDeclaration owner = enclosingType(use);
        if (owner != null) {
            for (Object value : owner.bodyDeclarations()) {
                if (!(value instanceof org.eclipse.jdt.core.dom.FieldDeclaration field)) {
                    continue;
                }
                for (Object fragmentValue : field.fragments()) {
                    org.eclipse.jdt.core.dom.VariableDeclarationFragment fragment =
                            (org.eclipse.jdt.core.dom.VariableDeclarationFragment) fragmentValue;
                    if (fragment.getName().getIdentifier().equals(variableName)) {
                        return field.getType().toString();
                    }
                }
            }
        }
        return null;
    }

    private static MethodDeclaration enclosingMethod(ASTNode node) {
        for (ASTNode current = node.getParent(); current != null; current = current.getParent()) {
            if (current instanceof MethodDeclaration method) {
                return method;
            }
        }
        return null;
    }

    private static TypeDeclaration enclosingType(ASTNode node) {
        for (ASTNode current = node.getParent(); current != null; current = current.getParent()) {
            if (current instanceof org.eclipse.jdt.core.dom.AnonymousClassDeclaration) {
                return null;
            }
            if (current instanceof TypeDeclaration type) {
                return type;
            }
        }
        return null;
    }

    private static boolean isCreativeTabRegistryCall(MethodInvocation node) {
        if (node.getExpression() == null || !node.getExpression().toString().equals("NLServices.REGISTRY")) {
            return false;
        }

        String method = node.getName().getIdentifier();
        if (method.equals("addItemsToItemGroup")) {
            return node.arguments().size() == 2;
        }

        return method.equals("register")
                && node.arguments().size() == 4
                && node.arguments().get(1) instanceof org.eclipse.jdt.core.dom.StringLiteral
                && node.arguments().get(2).toString().equals("BuiltInRegistries.CREATIVE_MODE_TAB");
    }

    private static boolean isNetworkReceiver(Expression expression) {
        return expression != null && expression.toString().equals("NLServices.NETWORK");
    }

    private static boolean isPlatformReceiver(Expression expression) {
        return expression != null && expression.toString().equals("NLServices.PLATFORM");
    }

    private static boolean isNamedReceiver(Expression expression, String name) {
        return expression instanceof SimpleName simpleName
                && simpleName.getIdentifier().equals(name)
                || expression != null && expression.toString().equals(name);
    }

    private static void collectImportResolution(
            CompilationUnit unit,
            ASTRewrite rewrite,
            String importedName,
            String simpleName,
            Set<ASTNode> handledNodes,
            Set<String> resolvedImports,
            List<String> unresolvedImports
    ) {
        boolean imported = hasImport(unit, importedName);
        if (!imported) {
            return;
        }
        if (removeImportWhenUnused(unit, rewrite, importedName, simpleName, handledNodes)) {
            resolvedImports.add(importedName);
        } else {
            addUnique(unresolvedImports, importedName);
        }
    }

    private static boolean hasImport(CompilationUnit unit, String importedName) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()
                    && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importedName)) {
                return true;
            }
        }
        return false;
    }

    private static boolean removeImportWhenUnused(
            CompilationUnit unit,
            ASTRewrite rewrite,
            String importedName,
            String simpleName,
            Set<ASTNode> handledNodes
    ) {
        boolean[] usedOutsideHandledCalls = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals(simpleName) || insideImport(node)) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (handledNodes.contains(current)) {
                        return true;
                    }
                }
                usedOutsideHandledCalls[0] = true;
                return false;
            }
        });
        if (usedOutsideHandledCalls[0]) {
            return false;
        }
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        boolean found = false;
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()
                    && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importedName)) {
                imports.remove(declaration, null);
                found = true;
            }
        }
        return found;
    }

    private static boolean insideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                return;
            }
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }
}
