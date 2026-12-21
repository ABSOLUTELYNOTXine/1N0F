package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class RecipeOutputForgeRule {
    private static final String ID = "MC1211_FORGE1201_RECIPE_OUTPUT_CONSUMER";

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || !hasImport(unit, "net.minecraft.data.recipes.RecipeOutput")) {
            return new Result(List.of(), List.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("CompatBlockFamilyCreator")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.size() != 1) {
            return blocked("the expected CompatBlockFamilyCreator owner was not unique");
        }

        List<MethodDeclaration> methods = new ArrayList<>();
        for (MethodDeclaration method : owners.getFirst().getMethods()) {
            if (method.getName().getIdentifier().equals("generateRecipes")) methods.add(method);
        }
        if (methods.size() != 1) {
            return blocked("generateRecipes must be a single unambiguous method");
        }

        MethodDeclaration method = methods.getFirst();
        if (method.getBody() == null || method.parameters().size() != 1
                || !method.getReturnType2().toString().equals("void")) {
            return blocked("generateRecipes must be a concrete one-parameter void method");
        }
        SingleVariableDeclaration parameter = (SingleVariableDeclaration) method.parameters().getFirst();
        String parameterName = parameter.getName().getIdentifier();
        if (!parameter.getType().toString().equals("RecipeOutput")) {
            return blocked("generateRecipes does not accept the exact RecipeOutput parameter");
        }

        int[] saveCalls = {0};
        int[] unexpectedUses = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("save")
                        && node.arguments().size() == 1
                        && node.getExpression() != null
                        && node.getExpression().toString().contains("ShapedRecipeBuilder.shaped(")
                        && node.arguments().getFirst() instanceof SimpleName name
                        && name.getIdentifier().equals(parameterName)) {
                    saveCalls[0]++;
                }
                return true;
            }

            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals(parameterName)
                        && node != parameter.getName()
                        && !isSaveArgument(node, parameterName)) {
                    unexpectedUses[0]++;
                }
                return true;
            }
        });
        if (saveCalls[0] == 0 || unexpectedUses[0] != 0) {
            return blocked("RecipeOutput must be passed only as the sole argument to verified recipe save calls");
        }

        AST ast = unit.getAST();
        org.eclipse.jdt.core.dom.ParameterizedType consumer =
                ast.newParameterizedType(ast.newSimpleType(ast.newSimpleName("Consumer")));
        consumer.typeArguments().add(ast.newSimpleType(ast.newSimpleName("FinishedRecipe")));
        rewrite.set(parameter, SingleVariableDeclaration.TYPE_PROPERTY, consumer, null);
        removeImport(unit, rewrite, "net.minecraft.data.recipes.RecipeOutput");
        ensureImport(unit, rewrite, "java.util.function.Consumer");
        ensureImport(unit, rewrite, "net.minecraft.data.recipes.FinishedRecipe");

        return new Result(
                List.of(ID + " at line " + unit.getLineNumber(method.getStartPosition())
                        + ": converted the verified recipe output parameter to Consumer<FinishedRecipe>"),
                List.of()
        );
    }

    private static boolean isSaveArgument(SimpleName name, String parameterName) {
        if (!name.getIdentifier().equals(parameterName)
                || !(name.getParent() instanceof org.eclipse.jdt.core.dom.MethodInvocation invocation)
                || !invocation.getName().getIdentifier().equals("save")
                || invocation.arguments().size() != 1
                || invocation.arguments().getFirst() != name) {
            return false;
        }
        return invocation.getExpression() != null
                && invocation.getExpression().toString().contains("ShapedRecipeBuilder.shaped(");
    }

    private static boolean hasImport(CompilationUnit unit, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) return true;
        }
        return false;
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) return;
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && declaration.getName().getFullyQualifiedName().equals(name)) {
                imports.remove(declaration, null);
            }
        }
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of("RecipeOutput compatibility needs manual review: " + reason));
    }
}
