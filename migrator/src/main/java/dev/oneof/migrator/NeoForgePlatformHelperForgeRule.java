package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.StringLiteral;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class NeoForgePlatformHelperForgeRule {
    private static final String ID = "MC1211_FORGE1201_NEOFORGE_PLATFORM_HELPER";
    private static final String FML_LOADER_IMPORT = "net.neoforged.fml.loading.FMLLoader";
    private static final String FORGE_ENVIRONMENT_IMPORT = "net.minecraftforge.fml.loading.FMLEnvironment";

    record Result(List<String> appliedMappings, List<String> unresolvedApis, List<String> handledImports) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            handledImports = List.copyOf(handledImports);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of(), List.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("NeoForgePlatformHelper")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of(), List.of());
        }
        if (owners.size() != 1) {
            return blocker("multiple NeoForgePlatformHelper declarations were found");
        }

        TypeDeclaration owner = owners.getFirst();
        List<MethodDeclaration> platformNames = methodsNamed(owner, "getPlatformName");
        List<MethodDeclaration> developmentChecks = methodsNamed(owner, "isDevelopmentEnvironment");
        if (platformNames.size() != 1 || developmentChecks.size() != 1) {
            return blocker("the helper must contain exactly one getPlatformName and one isDevelopmentEnvironment method");
        }

        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        List<String> handledImports = new ArrayList<>();

        ReturnStatement nameReturn = exactNeoForgeNameReturn(platformNames.getFirst());
        if (nameReturn == null) {
            unresolved.add("NeoForgePlatformHelper.getPlatformName must be the exact no-argument String method returning \"NeoForge\".");
        } else {
            StringLiteral forgeName = unit.getAST().newStringLiteral();
            forgeName.setLiteralValue("Forge");
            rewrite.replace(nameReturn.getExpression(), forgeName, null);
            applied.add(ID + ": changed the exact loader display name from NeoForge to Forge");
        }

        ReturnStatement productionReturn = exactFmlLoaderProductionReturn(developmentChecks.getFirst());
        int fmlLoaderReferences = countReferences(unit, "FMLLoader");
        if (productionReturn == null || fmlLoaderReferences != 1 || !hasImport(unit, FML_LOADER_IMPORT)) {
            unresolved.add("NeoForgePlatformHelper.isDevelopmentEnvironment must be the sole exact !FMLLoader.isProduction() call; other FMLLoader usages remain unsupported.");
        } else {
            AST ast = unit.getAST();
            PrefixExpression targetExpression = ast.newPrefixExpression();
            targetExpression.setOperator(PrefixExpression.Operator.NOT);
            targetExpression.setOperand(ast.newName("FMLEnvironment.production"));
            rewrite.replace(productionReturn.getExpression(), targetExpression, null);
            removeImport(unit, rewrite, FML_LOADER_IMPORT);
            ensureImport(unit, rewrite, FORGE_ENVIRONMENT_IMPORT);
            handledImports.add(FML_LOADER_IMPORT);
            applied.add(ID + ": replaced the exact FMLLoader.isProduction() check with Forge FMLEnvironment.production");
        }

        return new Result(applied, unresolved, handledImports);
    }

    private static List<MethodDeclaration> methodsNamed(TypeDeclaration owner, String name) {
        List<MethodDeclaration> methods = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof MethodDeclaration method && method.getName().getIdentifier().equals(name)) {
                methods.add(method);
            }
        }
        return methods;
    }

    private static ReturnStatement exactNeoForgeNameReturn(MethodDeclaration method) {
        if (method.getBody() == null || !method.parameters().isEmpty()
                || method.getReturnType2() == null || !method.getReturnType2().toString().equals("String")
                || method.getBody().statements().size() != 1
                || !(method.getBody().statements().get(0) instanceof ReturnStatement statement)
                || !(statement.getExpression() instanceof StringLiteral literal)
                || !literal.getLiteralValue().equals("NeoForge")) {
            return null;
        }
        return statement;
    }

    private static ReturnStatement exactFmlLoaderProductionReturn(MethodDeclaration method) {
        if (method.getBody() == null || !method.parameters().isEmpty()
                || method.getReturnType2() == null || !method.getReturnType2().toString().equals("boolean")
                || method.getBody().statements().size() != 1
                || !(method.getBody().statements().get(0) instanceof ReturnStatement statement)
                || !(statement.getExpression() instanceof PrefixExpression prefix)
                || prefix.getOperator() != PrefixExpression.Operator.NOT
                || !(prefix.getOperand() instanceof MethodInvocation invocation)
                || !invocation.getName().getIdentifier().equals("isProduction")
                || !(invocation.getExpression() instanceof SimpleName owner)
                || !owner.getIdentifier().equals("FMLLoader")
                || !invocation.arguments().isEmpty()) {
            return null;
        }
        return statement;
    }

    private static int countReferences(CompilationUnit unit, String identifier) {
        int[] count = {0};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals(identifier) && !isInsideImport(node)) {
                    count[0]++;
                }
                return true;
            }
        });
        return count[0];
    }

    private static boolean hasImport(CompilationUnit unit, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                rewrite.remove(declaration, null);
            }
        }
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        if (hasImport(unit, name)) {
            return;
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static boolean isInsideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static Result blocker(String reason) {
        return new Result(List.of(), List.of("NeoForgePlatformHelper API needs manual review: " + reason), List.of());
    }
}
