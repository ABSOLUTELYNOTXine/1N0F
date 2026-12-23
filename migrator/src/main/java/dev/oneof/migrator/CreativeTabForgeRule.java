package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.StringLiteral;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class CreativeTabForgeRule {
    static final String MAPPING_PREFIX = CreativeTabForgeSupport.MAPPING_PREFIX;

    private static final String ITEM_GROUP_ADDITION_IMPORT =
            "net.hecco.nexuslib.lib.util.ItemGroupAddition";
    private static final String ITEM_GROUP_ADDITION_TYPE_IMPORT =
            "net.hecco.nexuslib.lib.util.ItemGroupAdditionType";
    private static final String TARGET_ADDITION_IMPORT =
            "net.hecco.subterrous.registry.STItemGroupAddition";
    private static final String TARGET_ADDITION_TYPE_IMPORT =
            "net.hecco.subterrous.registry.STItemGroupAdditionType";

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
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), Set.of(), List.of());
        }

        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();
        Set<String> resolved = new HashSet<>();
        boolean hasAdditionImport = false;
        boolean hasAdditionTypeImport = false;
        boolean[] needsAdditionSupport = {false};
        boolean[] needsTabRegistration = {false};

        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic() || declaration.isOnDemand()) {
                continue;
            }

            String imported = declaration.getName().getFullyQualifiedName();
            if (imported.equals(ITEM_GROUP_ADDITION_IMPORT)) {
                imports.remove(declaration, null);
                resolved.add(ITEM_GROUP_ADDITION_IMPORT);
                hasAdditionImport = true;
                addUnique(applied, MAPPING_PREFIX + "_ITEM_GROUP_ADDITION_TYPE");
            } else if (imported.equals(ITEM_GROUP_ADDITION_TYPE_IMPORT)) {
                imports.remove(declaration, null);
                resolved.add(ITEM_GROUP_ADDITION_TYPE_IMPORT);
                hasAdditionTypeImport = true;
                addUnique(applied, MAPPING_PREFIX + "_ITEM_GROUP_ADDITION_ENUM");
            }
        }

        if (hasAdditionImport) {
            ensureImport(unit, rewrite, TARGET_ADDITION_IMPORT);
        }
        if (hasAdditionTypeImport) {
            ensureImport(unit, rewrite, TARGET_ADDITION_TYPE_IMPORT);
        }

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (insideImport(node)) {
                    return true;
                }

                if (node.getIdentifier().equals("ItemGroupAddition")) {
                    rewrite.replace(node, ast.newSimpleName("STItemGroupAddition"), null);
                    needsAdditionSupport[0] = true;
                    addUnique(applied, MAPPING_PREFIX + "_ITEM_GROUP_ADDITION_REFERENCE at line "
                            + unit.getLineNumber(node.getStartPosition()));
                } else if (node.getIdentifier().equals("ItemGroupAdditionType")) {
                    rewrite.replace(node, ast.newSimpleName("STItemGroupAdditionType"), null);
                    needsAdditionSupport[0] = true;
                    addUnique(applied, MAPPING_PREFIX + "_ITEM_GROUP_ADDITION_TYPE_REFERENCE at line "
                            + unit.getLineNumber(node.getStartPosition()));
                }
                return true;
            }

            @Override
            public boolean visit(MethodInvocation node) {
                if (!isRegistryReceiver(node.getExpression())) {
                    return true;
                }

                String method = node.getName().getIdentifier();
                List<?> arguments = node.arguments();

                if (method.equals("addItemsToItemGroup") && arguments.size() == 2) {
                    MethodInvocation replacement = ast.newMethodInvocation();
                    replacement.setExpression(ast.newSimpleName("STItemGroupSupport"));
                    replacement.setName(ast.newSimpleName("addItemsToItemGroup"));
                    replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) arguments.get(0)));
                    replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) arguments.get(1)));
                    rewrite.replace(node, replacement, null);
                    ensureImport(unit, rewrite, "net.hecco.subterrous.registry.STItemGroupSupport");
                    needsAdditionSupport[0] = true;
                    addUnique(applied, MAPPING_PREFIX + "_ADD_ITEMS_TO_VANILLA_TAB at line "
                            + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                if (method.equals("register")
                        && arguments.size() == 4
                        && isCreativeTabRegistry((Expression) arguments.get(2))
                        && arguments.get(1) instanceof StringLiteral) {
                    MethodInvocation replacement = ast.newMethodInvocation();
                    replacement.setExpression(ast.newSimpleName("STRegistries"));
                    replacement.setName(ast.newSimpleName("registerCreativeTab"));
                    replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) arguments.get(1)));
                    replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) arguments.get(3)));
                    rewrite.replace(node, replacement, null);
                    ensureImport(unit, rewrite, "net.hecco.subterrous.registry.STRegistries");
                    needsTabRegistration[0] = true;
                    addUnique(applied, MAPPING_PREFIX + "_REGISTER_CUSTOM_TAB at line "
                            + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                return true;
            }
        });

        if (needsAdditionSupport[0]) {
            addUnique(applied, MAPPING_PREFIX + "_FORGE_BUILD_CREATIVE_TAB_EVENT");
        }
        if (needsTabRegistration[0]) {
            addUnique(applied, MAPPING_PREFIX + "_FORGE_DEFERRED_CREATIVE_TAB_REGISTRATION");
        }
        if (hasAdditionImport || hasAdditionTypeImport) {
            // These imports have been replaced by local target-version records.
        }

        return new Result(applied, resolved, List.of());
    }

    private static boolean isRegistryReceiver(Expression expression) {
        return expression != null && expression.toString().equals("NLServices.REGISTRY");
    }

    private static boolean isCreativeTabRegistry(Expression expression) {
        return expression != null && expression.toString().equals("BuiltInRegistries.CREATIVE_MODE_TAB");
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
