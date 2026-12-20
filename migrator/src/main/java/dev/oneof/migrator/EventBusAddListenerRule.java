package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.BooleanLiteral;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.PrimitiveType;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.TypeLiteral;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.WildcardType;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class EventBusAddListenerRule {
    private static final String ID = "MC1211_FORGE1201_EVENTBUS_ADD_LISTENER";
    private static final String SOURCE_EVENT_PRIORITY = "net.neoforged.bus.api.EventPriority";
    private static final String TARGET_NORMAL_PRIORITY =
            "net.minecraftforge.eventbus.api.EventPriority.NORMAL";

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
                if (!node.getName().getIdentifier().equals("addListener")
                        || !EventBusPostReturnRule.isKnownEventBusReceiver(
                        node.getExpression(), node, unit)) {
                    return true;
                }

                List<?> arguments = node.arguments();
                int count = arguments.size();
                if (count == 1) {
                    return true;
                }

                if (count == 2) {
                    Expression first = (Expression) arguments.get(0);
                    if (isEventTypeClassExpression(first, node, unit)) {
                        insertPriorityAndReceiveCanceled(node, rewrite, ast);
                        recordApplied(applied, unit, node,
                                "addListener(EventType.class, consumer) -> addListener(NORMAL, false, EventType.class, consumer)");
                        return true;
                    }
                    if (isBooleanExpression(first, node, unit)) {
                        insertPriority(node, rewrite, ast);
                        recordApplied(applied, unit, node,
                                "addListener(receiveCanceled, consumer) -> addListener(NORMAL, receiveCanceled, consumer)");
                        return true;
                    }
                    if (isEventPriorityExpression(first, node, unit)) {
                        return true;
                    }
                    addUnique(unresolved, "IEventBus.addListener has an unverified two-argument overload at line "
                            + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                if (count == 3) {
                    Expression first = (Expression) arguments.get(0);
                    Expression second = (Expression) arguments.get(1);
                    if (isEventPriorityExpression(first, node, unit) && isEventTypeClassExpression(second, node, unit)) {
                        insertReceiveCanceledAfterFirst(node, rewrite, ast);
                        recordApplied(applied, unit, node,
                                "addListener(priority, EventType.class, consumer) -> addListener(priority, false, EventType.class, consumer)");
                        return true;
                    }
                    if (isBooleanExpression(first, node, unit) && isEventTypeClassExpression(second, node, unit)) {
                        insertPriority(node, rewrite, ast);
                        recordApplied(applied, unit, node,
                                "addListener(receiveCanceled, EventType.class, consumer) -> addListener(NORMAL, receiveCanceled, EventType.class, consumer)");
                        return true;
                    }
                    if (isEventPriorityExpression(first, node, unit)
                            && isBooleanExpression(second, node, unit)) {
                        return true;
                    }
                    addUnique(unresolved, "IEventBus.addListener has an unverified three-argument overload at line "
                            + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                if (count == 4) {
                    Expression first = (Expression) arguments.get(0);
                    Expression second = (Expression) arguments.get(1);
                    Expression third = (Expression) arguments.get(2);
                    if (isEventPriorityExpression(first, node, unit)
                            && isBooleanExpression(second, node, unit)
                            && isEventTypeClassExpression(third, node, unit)) {
                        return true;
                    }
                    addUnique(unresolved, "IEventBus.addListener has an unverified four-argument overload at line "
                            + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }

                addUnique(unresolved, "IEventBus.addListener has an unsupported argument count " + count
                        + " at line " + unit.getLineNumber(node.getStartPosition()));
                return true;
            }
        });

        return new Result(List.copyOf(applied), List.copyOf(unresolved));
    }

    private static boolean isEventTypeClassExpression(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        while (expression instanceof ParenthesizedExpression parenthesized) {
            expression = parenthesized.getExpression();
        }
        if (expression instanceof TypeLiteral) {
            return true;
        }
        if (expression instanceof FieldAccess fieldAccess
                && fieldAccess.getExpression() instanceof ThisExpression) {
            TypeDeclaration type = enclosingType(invocation);
            return type != null && isEventTypeClassField(
                    type, fieldAccess.getName().getIdentifier(), unit);
        }
        if (expression instanceof SimpleName name) {
            String variableName = name.getIdentifier();
            MethodDeclaration method = enclosingMethod(invocation);
            if (method != null) {
                for (Object value : method.parameters()) {
                    SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                    if (parameter.getName().getIdentifier().equals(variableName)) {
                        return isEventTypeClass(parameter.getType(), unit);
                    }
                }
                if (declaresLocalName(method, variableName)) {
                    return false;
                }
            }
            TypeDeclaration type = enclosingType(invocation);
            return type != null && isEventTypeClassField(type, variableName, unit);
        }
        return false;
    }

    private static boolean isEventTypeClass(Type type, CompilationUnit unit) {
        if (!(type instanceof ParameterizedType parameterizedType)) {
            return false;
        }
        String rawType = parameterizedType.getType().toString();
        if (!rawType.equals("Class") && !rawType.equals("java.lang.Class")) {
            return false;
        }
        if (parameterizedType.typeArguments().size() != 1) {
            return false;
        }

        Type argument = (Type) parameterizedType.typeArguments().get(0);
        if (argument instanceof WildcardType wildcardType) {
            if (!wildcardType.isUpperBound() || wildcardType.getBound() == null) {
                return false;
            }
            argument = wildcardType.getBound();
        }
        String eventType = argument.toString();
        return eventType.equals("net.neoforged.bus.api.Event")
                || eventType.equals("Event") && hasImport(unit, "net.neoforged.bus.api.Event");
    }

    private static boolean isEventTypeClassField(
            TypeDeclaration type,
            String name,
            CompilationUnit unit
    ) {
        for (Object value : type.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field) || !isEventTypeClass(field.getType(), unit)) {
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

    private static boolean isBooleanExpression(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        while (expression instanceof ParenthesizedExpression parenthesized) {
            expression = parenthesized.getExpression();
        }
        if (expression instanceof BooleanLiteral) {
            return true;
        }
        if (expression instanceof PrefixExpression prefix
                && prefix.getOperator() == PrefixExpression.Operator.NOT) {
            return isBooleanExpression(prefix.getOperand(), invocation, unit);
        }
        if (expression instanceof SimpleName name) {
            MethodDeclaration method = enclosingMethod(invocation);
            if (method != null) {
                for (Object value : method.parameters()) {
                    SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                    if (parameter.getName().getIdentifier().equals(name.getIdentifier())
                            && isPrimitiveBoolean(parameter.getType())) {
                        return true;
                    }
                }
            }
            TypeDeclaration type = enclosingType(invocation);
            if (type != null) {
                for (Object value : type.bodyDeclarations()) {
                    if (value instanceof FieldDeclaration field && isPrimitiveBoolean(field.getType())) {
                        for (Object fragmentValue : field.fragments()) {
                            org.eclipse.jdt.core.dom.VariableDeclarationFragment fragment =
                                    (org.eclipse.jdt.core.dom.VariableDeclarationFragment) fragmentValue;
                            if (fragment.getName().getIdentifier().equals(name.getIdentifier())) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean isPrimitiveBoolean(Type type) {
        return type instanceof PrimitiveType primitive
                && primitive.getPrimitiveTypeCode() == PrimitiveType.BOOLEAN;
    }

    private static boolean isEventPriorityExpression(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        while (expression instanceof ParenthesizedExpression parenthesized) {
            expression = parenthesized.getExpression();
        }
        String value = expression.toString();
        if (value.matches("net\\.neoforged\\.bus\\.api\\.EventPriority\\.(HIGHEST|HIGH|NORMAL|LOW|LOWEST)")) {
            return true;
        }
        if (value.matches("EventPriority\\.(HIGHEST|HIGH|NORMAL|LOW|LOWEST)")
                && hasImport(unit, SOURCE_EVENT_PRIORITY)) {
            return true;
        }
        if (expression instanceof SimpleName name) {
            MethodDeclaration method = enclosingMethod(invocation);
            if (method != null) {
                for (Object parameterValue : method.parameters()) {
                    SingleVariableDeclaration parameter = (SingleVariableDeclaration) parameterValue;
                    if (parameter.getName().getIdentifier().equals(name.getIdentifier())
                            && isEventPriorityType(parameter.getType(), unit)) {
                        return true;
                    }
                }
            }
            TypeDeclaration type = enclosingType(invocation);
            if (type != null) {
                for (Object bodyValue : type.bodyDeclarations()) {
                    if (bodyValue instanceof FieldDeclaration field
                            && isEventPriorityType(field.getType(), unit)) {
                        for (Object fragmentValue : field.fragments()) {
                            org.eclipse.jdt.core.dom.VariableDeclarationFragment fragment =
                                    (org.eclipse.jdt.core.dom.VariableDeclarationFragment) fragmentValue;
                            if (fragment.getName().getIdentifier().equals(name.getIdentifier())) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean isEventPriorityType(Type type, CompilationUnit unit) {
        String name = type.toString();
        return name.equals(SOURCE_EVENT_PRIORITY)
                || name.equals("EventPriority") && hasImport(unit, SOURCE_EVENT_PRIORITY);
    }

    private static void insertPriority(MethodInvocation node, ASTRewrite rewrite, AST ast) {
        rewrite.getListRewrite(node, MethodInvocation.ARGUMENTS_PROPERTY)
                .insertFirst(ast.newName(TARGET_NORMAL_PRIORITY), null);
    }

    private static void insertPriorityAndReceiveCanceled(MethodInvocation node, ASTRewrite rewrite, AST ast) {
        ListRewrite arguments = rewrite.getListRewrite(node, MethodInvocation.ARGUMENTS_PROPERTY);
        org.eclipse.jdt.core.dom.Name priority = ast.newName(TARGET_NORMAL_PRIORITY);
        arguments.insertFirst(priority, null);
        arguments.insertAfter(ast.newBooleanLiteral(false), priority, null);
    }

    private static void insertReceiveCanceledAfterFirst(MethodInvocation node, ASTRewrite rewrite, AST ast) {
        ASTNode firstArgument = (ASTNode) node.arguments().get(0);
        rewrite.getListRewrite(node, MethodInvocation.ARGUMENTS_PROPERTY)
                .insertAfter(ast.newBooleanLiteral(false), firstArgument, null);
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

    private static void recordApplied(
            List<String> applied,
            CompilationUnit unit,
            MethodInvocation node,
            String description
    ) {
        applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition()) + ": " + description);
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
