package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.NameQualifiedType;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.QualifiedType;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class BlockFamilyForgeRule {
    private static final String BLOCK_FAMILY_SOURCE =
            "net.hecco.nexuslib.lib.blockFamilyCreator.BlockFamilyCreator";
    private static final String MINEABLES_SOURCE =
            "net.hecco.nexuslib.lib.blockFamilyCreator.Mineables";
    private static final String MIN_TIER_SOURCE =
            "net.hecco.nexuslib.lib.blockFamilyCreator.MinMiningToolTier";
    private static final String NL_SERVICES_SOURCE = "net.hecco.nexuslib.platform.NLServices";

    private static final String BLOCK_FAMILY_TARGET =
            "net.hecco.subterrous.registry.STBlockFamilyCreator";
    private static final String MINEABLES_TARGET =
            "net.hecco.subterrous.registry.Mineables";
    private static final String MIN_TIER_TARGET =
            "net.hecco.subterrous.registry.MinMiningToolTier";
    private static final String REGISTRIES_TARGET =
            "net.hecco.subterrous.registry.STRegistries";

    record Result(List<String> appliedMappings, List<String> unresolvedApis, Set<String> resolvedImports, boolean requiresSupport) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            resolvedImports = Set.copyOf(resolvedImports);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of(), Set.of(), false);
        }

        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        Set<String> resolvedImports = new HashSet<>();
        boolean hasFamilyImports = hasImport(unit, BLOCK_FAMILY_SOURCE)
                || hasImport(unit, MINEABLES_SOURCE)
                || hasImport(unit, MIN_TIER_SOURCE);
        boolean hasRegistryCalls = hasSupportedRegistryCalls(unit);
        boolean[] requiresSupport = {false};

        if (hasFamilyImports) {
            replaceImport(unit, rewrite, BLOCK_FAMILY_SOURCE, BLOCK_FAMILY_TARGET);
            replaceImport(unit, rewrite, MINEABLES_SOURCE, MINEABLES_TARGET);
            replaceImport(unit, rewrite, MIN_TIER_SOURCE, MIN_TIER_TARGET);
            renameTypeReferences(unit, rewrite, "BlockFamilyCreator", "STBlockFamilyCreator");
            renameTypeReferences(unit, rewrite, "Mineables", "Mineables");
            renameTypeReferences(unit, rewrite, "MinMiningToolTier", "MinMiningToolTier");
            applied.add(BlockFamilyForgeSupport.MAPPING_PREFIX
                    + " at line " + firstTypeLine(unit, "STBlocks")
                    + ": replaced NexusLib block-family types with local Forge registration support");
            resolvedImports.add(BLOCK_FAMILY_SOURCE);
            resolvedImports.add(MINEABLES_SOURCE);
            resolvedImports.add(MIN_TIER_SOURCE);
            requiresSupport[0] = true;
        }

        Set<ASTNode> handledRegistryCalls = new HashSet<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() == null
                        || !node.getExpression().toString().equals("NLServices.REGISTRY")) {
                    return true;
                }

                String method = node.getName().getIdentifier();
                List<?> arguments = node.arguments();
                if (method.equals("addItemsToItemGroup") && arguments.size() == 2) {
                    // Handled by the dedicated Forge BuildCreativeModeTabContentsEvent adapter.
                    return true;
                }
                String targetMethod = null;
                List<ASTNode> removedArguments = new ArrayList<>();
                if (method.equals("createBlockEntity") && arguments.size() == 2) {
                    targetMethod = "createBlockEntity";
                } else if (!arguments.isEmpty()
                        && arguments.get(0).toString().equals("Subterrous.MOD_ID")) {
                    if (method.equals("registerBlock") && (arguments.size() == 3 || arguments.size() == 4)) {
                        targetMethod = "registerBlock";
                    } else if (method.equals("registerBlockNoItem") && arguments.size() == 3) {
                        targetMethod = "registerBlockNoItem";
                    } else if (method.equals("registerItem") && arguments.size() == 3) {
                        targetMethod = "registerItem";
                    } else if (method.equals("registerEntityType") && arguments.size() == 3) {
                        targetMethod = "registerEntityType";
                    } else if (method.equals("registerBlockEntityType") && arguments.size() == 3) {
                        targetMethod = "registerBlockEntityType";
                    } else if (method.equals("registerPoiType") && arguments.size() == 5) {
                        targetMethod = "registerPoiType";
                    } else if (method.equals("registerParticleType") && arguments.size() == 2) {
                        targetMethod = "registerSimpleParticle";
                    } else if (method.equals("register") && arguments.size() == 4) {
                        String registry = arguments.get(2).toString();
                        if (registry.equals("BuiltInRegistries.SOUND_EVENT")) {
                            targetMethod = "registerSound";
                            removedArguments.add((ASTNode) arguments.get(2));
                        } else if (registry.equals("BuiltInRegistries.CREATIVE_MODE_TAB")) {
                            targetMethod = "registerCreativeTab";
                            removedArguments.add((ASTNode) arguments.get(2));
                        }
                    }
                    if (targetMethod != null) {
                        removedArguments.add((ASTNode) arguments.get(0));
                    }
                }

                if (targetMethod == null) {
                    unresolved.add("NLServices.REGISTRY." + method + " at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + " was not converted: the call does not match an audited Forge 1.20.1 registry adapter.");
                    return true;
                }

                rewrite.set(
                        node,
                        MethodInvocation.EXPRESSION_PROPERTY,
                        unit.getAST().newSimpleName("STRegistries"),
                        null
                );
                if (!node.getName().getIdentifier().equals(targetMethod)) {
                    rewrite.set(node, MethodInvocation.NAME_PROPERTY, unit.getAST().newSimpleName(targetMethod), null);
                }
                ListRewrite argumentsRewrite = rewrite.getListRewrite(node, MethodInvocation.ARGUMENTS_PROPERTY);
                for (ASTNode removed : removedArguments) {
                    argumentsRewrite.remove(removed, null);
                }
                handledRegistryCalls.add(node);
                applied.add(BlockFamilyForgeSupport.MAPPING_PREFIX
                        + " at line " + unit.getLineNumber(node.getStartPosition())
                        + ": mapped NLServices.REGISTRY." + method + " to audited Forge DeferredRegister support");
                requiresSupport[0] = true;
                return true;
            }
        });

        if (!handledRegistryCalls.isEmpty()) {
            if (removeImportWhenHandled(unit, rewrite, NL_SERVICES_SOURCE, "NLServices", handledRegistryCalls)) {
                resolvedImports.add(NL_SERVICES_SOURCE);
            }
            ensureImport(unit, rewrite, REGISTRIES_TARGET);
        }

        String registryHelperImport = "net.hecco.nexuslib.platform.services.NLRegistryHelper";
        Set<ASTNode> convertedBlockEntitySupplierTypes =
                rewriteBlockEntitySupplierTypes(unit, rewrite);
        if (!convertedBlockEntitySupplierTypes.isEmpty()) {
            if (removeImportWhenHandled(
                    unit, rewrite, registryHelperImport, "NLRegistryHelper",
                    convertedBlockEntitySupplierTypes)) {
                resolvedImports.add(registryHelperImport);
            }
            ensureImport(unit, rewrite, REGISTRIES_TARGET);
            requiresSupport[0] = true;
        }

        if (hasType(unit, "SubterrousNeoforge")) {
            String eventBusName = findEventBusParameter(unit);
            Statement initStatement = findSubterrousInitStatement(unit);
            if (eventBusName == null || initStatement == null) {
                unresolved.add("SubterrousNeoforge registry bootstrap needs the verified IEventBus constructor and Subterrous.init() call.");
            } else if (!hasRegisterAllCall(unit)) {
                MethodInvocation registerAll = unit.getAST().newMethodInvocation();
                registerAll.setExpression(unit.getAST().newSimpleName("STRegistries"));
                registerAll.setName(unit.getAST().newSimpleName("registerAll"));
                registerAll.arguments().add(unit.getAST().newSimpleName(eventBusName));
                Statement registerAllStatement = unit.getAST().newExpressionStatement(registerAll);
                TypeDeclaration owner = findTypes(unit, "SubterrousNeoforge").getFirst();
                MethodDeclaration constructor = findConstructor(owner);
                if (constructor == null || constructor.getBody() == null) {
                    unresolved.add("SubterrousNeoforge has no concrete constructor for DeferredRegister bootstrap.");
                } else {
                    rewrite.getListRewrite(constructor.getBody(), Block.STATEMENTS_PROPERTY)
                            .insertAfter(registerAllStatement, initStatement, null);
                    ensureImport(unit, rewrite, REGISTRIES_TARGET);
                    applied.add(BlockFamilyForgeSupport.MAPPING_PREFIX
                            + " at line " + unit.getLineNumber(initStatement.getStartPosition())
                            + ": attached block and item DeferredRegisters to the Forge mod event bus");
                    requiresSupport[0] = true;
                }
            }
        }

        adaptPublicDoorBlocks(unit, rewrite, applied, unresolved, resolvedImports);
        return new Result(applied, unresolved, resolvedImports, requiresSupport[0]);
    }

    private static void adaptPublicDoorBlocks(
            CompilationUnit unit,
            ASTRewrite rewrite,
            List<String> applied,
            List<String> unresolved,
            Set<String> resolvedImports
    ) {
        List<ClassInstanceCreation> matches = new ArrayList<>();
        List<ClassInstanceCreation> blocked = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(ClassInstanceCreation node) {
                if (!node.getType().toString().equals("PublicDoorBlock")) {
                    return true;
                }
                List<?> arguments = node.arguments();
                if (arguments.size() == 2
                        && arguments.get(0).toString().contains(".BlockSetTypes.")
                        && arguments.get(1).toString().startsWith("BlockBehaviour.Properties.")) {
                    matches.add(node);
                } else {
                    blocked.add(node);
                }
                return true;
            }
        });

        for (ClassInstanceCreation node : blocked) {
            unresolved.add("PublicDoorBlock construction at line "
                    + unit.getLineNumber(node.getStartPosition())
                    + " does not match the verified (BlockSetType, BlockBehaviour.Properties) source contract.");
        }
        if (matches.isEmpty()) {
            return;
        }

        AST ast = unit.getAST();
        for (ClassInstanceCreation node : matches) {
            List<?> args = node.arguments();
            ASTNode blockSetType = (ASTNode) args.get(0);
            ASTNode properties = (ASTNode) args.get(1);
            ClassInstanceCreation replacement = ast.newClassInstanceCreation();
            replacement.setType(ast.newSimpleType(ast.newSimpleName("DoorBlock")));
            replacement.arguments().add(ASTNode.copySubtree(ast, properties));
            replacement.arguments().add(ASTNode.copySubtree(ast, blockSetType));
            rewrite.replace(node, replacement, null);
            applied.add("MC1211_FORGE1201_PUBLIC_DOOR_BLOCK at line "
                    + unit.getLineNumber(node.getStartPosition())
                    + ": mapped the verified public door constructor to vanilla Forge 1.20.1 DoorBlock");
        }
        if (blocked.isEmpty()) {
            replaceImport(
                    unit,
                    rewrite,
                    "net.hecco.nexuslib.lib.publicBlocks.PublicDoorBlock",
                    "net.minecraft.world.level.block.DoorBlock"
            );
            resolvedImports.add("net.hecco.nexuslib.lib.publicBlocks.PublicDoorBlock");
        }
        ensureImport(unit, rewrite, "net.minecraft.world.level.block.DoorBlock");
    }

    private static Set<ASTNode> rewriteBlockEntitySupplierTypes(
            CompilationUnit unit,
            ASTRewrite rewrite
    ) {
        Set<ASTNode> converted = new HashSet<>();
        AST ast = unit.getAST();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                if (node.getName() instanceof QualifiedName qualifiedName
                        && qualifiedName.getQualifier().getFullyQualifiedName().equals("NLRegistryHelper")
                        && qualifiedName.getName().getIdentifier().equals("BlockEntitySupplier")) {
                    SimpleType replacement = ast.newSimpleType(ast.newName("STRegistries.BlockEntitySupplier"));
                    rewrite.replace(node, replacement, null);
                    converted.add(node);
                }
                return true;
            }

            @Override
            public boolean visit(QualifiedType node) {
                if (node.getQualifier().toString().equals("NLRegistryHelper")
                        && node.getName().getIdentifier().equals("BlockEntitySupplier")) {
                    SimpleType replacement = ast.newSimpleType(ast.newName("STRegistries.BlockEntitySupplier"));
                    rewrite.replace(node, replacement, null);
                    converted.add(node);
                }
                return true;
            }

            @Override
            public boolean visit(NameQualifiedType node) {
                if (node.getQualifier().getFullyQualifiedName().equals("NLRegistryHelper")
                        && node.getName().getIdentifier().equals("BlockEntitySupplier")) {
                    SimpleType replacement = ast.newSimpleType(ast.newName("STRegistries.BlockEntitySupplier"));
                    rewrite.replace(node, replacement, null);
                    converted.add(node);
                }
                return true;
            }
        });
        return converted;
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String importName) {
        if (hasImport(unit, importName)) {
            return;
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(importName));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static boolean hasSupportedRegistryCalls(CompilationUnit unit) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() != null
                        && node.getExpression().toString().equals("NLServices.REGISTRY")
                        && node.arguments().size() >= 1
                        && node.arguments().get(0).toString().equals("Subterrous.MOD_ID")) {
                    found[0] = true;
                }
                return !found[0];
            }
        });
        return found[0];
    }

    private static int firstTypeLine(CompilationUnit unit, String name) {
        List<TypeDeclaration> types = findTypes(unit, name);
        return types.isEmpty() ? 1 : unit.getLineNumber(types.getFirst().getStartPosition());
    }

    private static void renameTypeReferences(
            CompilationUnit unit,
            ASTRewrite rewrite,
            String sourceName,
            String targetName
    ) {
        if (sourceName.equals(targetName)) {
            return;
        }
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals(sourceName) || isInsideImport(node)) {
                    return true;
                }
                rewrite.replace(node, unit.getAST().newSimpleName(targetName), null);
                return true;
            }
        });
    }

    private static void replaceImport(
            CompilationUnit unit,
            ASTRewrite rewrite,
            String sourceName,
            String targetName
    ) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(sourceName)) {
                ImportDeclaration replacement = unit.getAST().newImportDeclaration();
                replacement.setName(unit.getAST().newName(targetName));
                imports.replace(declaration, replacement, null);
            }
        }
    }

    private static boolean removeImportWhenHandled(
            CompilationUnit unit,
            ASTRewrite rewrite,
            String importName,
            String simpleName,
            Set<ASTNode> handledCalls
    ) {
        boolean[] otherUses = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals(simpleName) || isInsideImport(node)) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (handledCalls.contains(current)) {
                        return true;
                    }
                }
                otherUses[0] = true;
                return false;
            }
        });
        if (otherUses[0]) {
            return false;
        }
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        boolean removed = false;
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importName)) {
                imports.remove(declaration, null);
                removed = true;
            }
        }
        return removed;
    }

    private static boolean isInsideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) return true;
        }
        return false;
    }

    private static boolean hasImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(expected)) {
                return true;
            }
        }
        return false;
    }

    private static List<TypeDeclaration> findTypes(CompilationUnit unit, String name) {
        List<TypeDeclaration> matches = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals(name)) matches.add(node);
                return true;
            }
        });
        return matches;
    }

    private static boolean hasType(CompilationUnit unit, String name) {
        return !findTypes(unit, name).isEmpty();
    }

    private static MethodDeclaration findConstructor(TypeDeclaration owner) {
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof MethodDeclaration method && method.isConstructor()) {
                return method;
            }
        }
        return null;
    }

    private static String findEventBusParameter(CompilationUnit unit) {
        List<TypeDeclaration> owners = findTypes(unit, "SubterrousNeoforge");
        if (owners.size() != 1) return null;
        MethodDeclaration constructor = findConstructor(owners.getFirst());
        if (constructor == null) return null;
        for (Object value : constructor.parameters()) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
            if (parameter.getType().toString().equals("IEventBus")) {
                return parameter.getName().getIdentifier();
            }
        }
        return null;
    }

    private static Statement findSubterrousInitStatement(CompilationUnit unit) {
        List<Statement> matches = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() != null
                        && node.getExpression().toString().equals("Subterrous")
                        && node.getName().getIdentifier().equals("init")
                        && node.arguments().isEmpty()
                        && node.getParent() instanceof ExpressionStatement statement) {
                    matches.add(statement);
                }
                return true;
            }
        });
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static boolean hasRegisterAllCall(CompilationUnit unit) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() != null
                        && node.getExpression().toString().equals("STRegistries")
                        && node.getName().getIdentifier().equals("registerAll")) {
                    found[0] = true;
                    return false;
                }
                return !found[0];
            }
        });
        return found[0];
    }
}
