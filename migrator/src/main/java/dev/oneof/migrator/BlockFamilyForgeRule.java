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

    record Result(List<String> appliedMappings, List<String> unresolvedApis, boolean requiresSupport) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of(), false);
        }

        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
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
                boolean supported = (method.equals("registerBlock") && (arguments.size() == 3 || arguments.size() == 4)
                        || method.equals("registerBlockNoItem") && arguments.size() == 3)
                        && arguments.get(0).toString().equals("Subterrous.MOD_ID");

                if (!supported) {
                    unresolved.add("NLServices.REGISTRY." + method + " at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + " was not converted: only Subterrous block registrations with verified signatures are supported.");
                    return true;
                }

                rewrite.set(
                        node,
                        MethodInvocation.EXPRESSION_PROPERTY,
                        unit.getAST().newSimpleName("STRegistries"),
                        null
                );
                rewrite.getListRewrite(node, MethodInvocation.ARGUMENTS_PROPERTY)
                        .remove((ASTNode) arguments.get(0), null);
                handledRegistryCalls.add(node);
                applied.add(BlockFamilyForgeSupport.MAPPING_PREFIX
                        + " at line " + unit.getLineNumber(node.getStartPosition())
                        + ": mapped NLServices.REGISTRY." + method + " to Forge DeferredRegister support");
                requiresSupport[0] = true;
                return true;
            }
        });

        if (!handledRegistryCalls.isEmpty()) {
            removeImportWhenHandled(unit, rewrite, NL_SERVICES_SOURCE, "NLServices", handledRegistryCalls);
            ensureImport(unit, rewrite, REGISTRIES_TARGET);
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

        boolean doorAdapted = adaptPublicDoorBlocks(unit, rewrite, applied, unresolved);
        return new Result(applied, unresolved, requiresSupport[0]);
    }

    private static boolean adaptPublicDoorBlocks(
            CompilationUnit unit,
            ASTRewrite rewrite,
            List<String> applied,
            List<String> unresolved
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
            return false;
        }

        AST ast = unit.getAST();
        for (ClassInstanceCreation node : matches) {
            List<?> args = node.arguments();
            ASTNode blockSetType = (ASTNode) args.get(0);
            ASTNode properties = (ASTNode) args.get(1);
            ListRewrite arguments = rewrite.getListRewrite(node, ClassInstanceCreation.ARGUMENTS_PROPERTY);
            arguments.replace(blockSetType, ASTNode.copySubtree(ast, properties), null);
            arguments.replace(properties, ASTNode.copySubtree(ast, blockSetType), null);
            rewrite.set(
                    node,
                    ClassInstanceCreation.TYPE_PROPERTY,
                    ast.newSimpleType(ast.newSimpleName("DoorBlock")),
                    null
            );
            applied.add("MC1211_FORGE1201_PUBLIC_DOOR_BLOCK at line "
                    + unit.getLineNumber(node.getStartPosition())
                    + ": mapped the verified public door constructor to vanilla Forge 1.20.1 DoorBlock");
        }
        replaceImport(
                unit,
                rewrite,
                "net.hecco.nexuslib.lib.publicBlocks.PublicDoorBlock",
                "net.minecraft.world.level.block.DoorBlock"
        );
        ensureImport(unit, rewrite, "net.minecraft.world.level.block.DoorBlock");
        return true;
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

    private static void removeImportWhenHandled(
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
            return;
        }
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importName)) {
                imports.remove(declaration, null);
            }
        }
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

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        if (hasImport(unit, name)) return;
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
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
        for (MethodDeclaration method : owner.getMethods()) {
            if (method.isConstructor()) return method;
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
