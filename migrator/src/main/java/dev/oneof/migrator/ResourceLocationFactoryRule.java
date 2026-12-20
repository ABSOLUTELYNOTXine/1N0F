package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Name;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class ResourceLocationFactoryRule {
    private static final String ID = "MC1211_FORGE1201_RESOURCE_LOCATION_FACTORY";
    private static final String RESOURCE_LOCATION = "net.minecraft.resources.ResourceLocation";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return List.of();
        }

        boolean hasResourceLocationImport = hasImport(unit, RESOURCE_LOCATION);
        boolean hasResourcePackageWildcard = hasPackageWildcardImport(unit, "net.minecraft.resources");
        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (!node.getName().getIdentifier().equals("fromNamespaceAndPath")
                        || node.arguments().size() != 2) {
                    return true;
                }

                ExpressionInfo receiver = receiver(node.getExpression());
                if (receiver == null || !receiver.matches(
                        RESOURCE_LOCATION, hasResourceLocationImport || hasResourcePackageWildcard)) {
                    return true;
                }

                ClassInstanceCreation replacement = ast.newClassInstanceCreation();
                Type type = ast.newSimpleType(ast.newName(receiver.fullyQualified()
                        ? RESOURCE_LOCATION : "ResourceLocation"));
                replacement.setType(type);
                for (Object argument : node.arguments()) {
                    replacement.arguments().add(rewrite.createMoveTarget((ASTNode) argument));
                }
                rewrite.replace(node, replacement, null);

                applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition())
                        + ": ResourceLocation.fromNamespaceAndPath(namespace, path) -> new ResourceLocation(namespace, path)");
                return true;
            }
        });
        return List.copyOf(applied);
    }

    private static ExpressionInfo receiver(org.eclipse.jdt.core.dom.Expression expression) {
        if (!(expression instanceof Name name)) {
            return null;
        }
        String value = name.getFullyQualifiedName();
        if (value.equals(RESOURCE_LOCATION)) {
            return new ExpressionInfo(true);
        }
        if (value.equals("ResourceLocation")) {
            return new ExpressionInfo(false);
        }
        return null;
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

    private static boolean hasPackageWildcardImport(CompilationUnit unit, String packageName) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    private record ExpressionInfo(boolean fullyQualified) {
        boolean matches(String expected, boolean hasImport) {
            return fullyQualified || hasImport && expected.equals(RESOURCE_LOCATION);
        }
    }
}
