package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ForStatement;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class EventBusPostReturnRule {
    private static final String ID = "MC1211_FORGE1201_EVENTBUS_POST_RETURN";
    private static final String SOURCE_EVENT_BUS = "net.neoforged.bus.api.IEventBus";

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of());
        }

        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        AST ast = unit.getAST();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (!node.getName().getIdentifier().equals("post")
                        || !isKnownEventBusReceiver(node.getExpression(), node, unit)) {
                    return true;
                }

                if (node.arguments().size() == 2) {
                    addUnique(unresolved, "IEventBus.post(EventPriority, Event) has no verified Forge 1.20.1 equivalent");
                    return true;
                }
                if (node.arguments().size() != 1 || !isExpressionValueUsed(node)) {
                    return true;
                }

                rewrite.set(node, MethodInvocation.NAME_PROPERTY, ast.newSimpleName("fire"), null);
                applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition())
                        + ": IEventBus.post(event) -> IEventBus.fire(event) because the returned event value is used");
                return true;
            }
        });

        return new Result(List.copyOf(applied), List.copyOf(unresolved));
    }

    static boolean isKnownEventBusReceiver(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        if (expression == null) {
            return false;
        }
        while (expression instanceof ParenthesizedExpression parenthesized) {
            expression = parenthesized.getExpression();
        }

        if (expression instanceof SimpleName name) {
            String receiverName = name.getIdentifier();
            MethodDeclaration method = enclosingMethod(invocation);
            if (method != null) {
                for (Object value : method.parameters()) {
                    SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                    if (parameter.getName().getIdentifier().equals(receiverName)) {
                        return isEventBusType(parameter.getType(), unit);
                    }
                }
                if (declaresLocalName(method, receiverName)) {
                    return false;
                }
            }
            TypeDeclaration type = enclosingType(invocation);
            return type != null && isEventBusField(type, receiverName, unit);
        }
        if (expression instanceof FieldAccess fieldAccess
                && fieldAccess.getExpression() instanceof ThisExpression) {
            TypeDeclaration type = enclosingType(invocation);
            return type != null && isEventBusField(type, fieldAccess.getName().getIdentifier(), unit);
        }
        return false;
    }

    private static boolean declaresLocalName(MethodDeclaration method, String name) {
        if (method.getBody() == null) {
            return false;
        }
        boolean[] found = {false};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                return false;
            }

            @Override
            public boolean visit(AnonymousClassDeclaration node) {
                return false;
            }

            @Override
            public boolean visit(VariableDeclarationFragment node) {
                if (node.getName().getIdentifier().equals(name)) {
                    found[0] = true;
                }
                return !found[0];
            }

            @Override
            public boolean visit(SingleVariableDeclaration node) {
                if (node.getName().getIdentifier().equals(name)) {
                    found[0] = true;
                }
                return !found[0];
            }
        });
        return found[0];
    }

    private static boolean isEventBusField(TypeDeclaration type, String name, CompilationUnit unit) {
        for (Object value : type.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field) || !isEventBusType(field.getType(), unit)) {
                continue;
            }
            for (Object fragmentValue : field.fragments()) {
                VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                if (fragment.getName().getIdentifier().equals(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isEventBusType(Type type, CompilationUnit unit) {
        String name = type.toString();
        return name.equals(SOURCE_EVENT_BUS)
                || name.equals("IEventBus") && hasImport(unit, SOURCE_EVENT_BUS);
    }

    private static boolean isExpressionValueUsed(MethodInvocation invocation) {
        ASTNode parent = invocation.getParent();
        if (parent instanceof ExpressionStatement statement && statement.getExpression() == invocation) {
            return false;
        }
        if (parent instanceof ForStatement loop) {
            if (loop.initializers().contains(invocation) || loop.updaters().contains(invocation)) {
                return false;
            }
        }
        return true;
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
            if (current instanceof AnonymousClassDeclaration) {
                return null;
            }
            if (current instanceof TypeDeclaration type) {
                return type;
            }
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

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
