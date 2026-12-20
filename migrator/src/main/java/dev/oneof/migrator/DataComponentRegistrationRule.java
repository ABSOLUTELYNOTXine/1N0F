package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.LambdaExpression;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;

import java.util.ArrayList;
import java.util.List;

final class DataComponentRegistrationRule {
    private static final String SOURCE_DEFERRED_REGISTER =
            "net.neoforged.neoforge.registries.DeferredRegister";
    private static final String SOURCE_DATA_COMPONENTS =
            "net.neoforged.neoforge.registries.DeferredRegister.DataComponents";
    private static final String REGISTRATION_PACKAGE =
            "net.neoforged.neoforge.registries";

    Result apply(CompilationUnit unit, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of());
        }

        List<String> unresolved = new ArrayList<>();
        List<Registration> registrations = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (!node.getName().getIdentifier().equals("registerComponentType")
                        || !isDataComponentRegisterReceiver(node, unit)) {
                    return true;
                }

                List<?> arguments = node.arguments();
                if (arguments.size() != 2) {
                    addUnique(unresolved, "NeoForge DataComponentType registration at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + " has an unverified registerComponentType overload with "
                            + arguments.size() + " arguments");
                    return true;
                }

                Expression id = (Expression) arguments.get(0);
                Expression builderExpression = (Expression) arguments.get(1);
                BuilderDetails details = inspectBuilder(builderExpression);
                RegistrationSymbol symbol = registrationSymbol(node, unit);
                registrations.add(new Registration(
                        symbol.fieldName(),
                        symbol.ownerTypeName(),
                        id.toString(),
                        details.persistentCodec(),
                        details.networkCodec(),
                        unit.getLineNumber(node.getStartPosition()),
                        symbol.field(),
                        symbol.ownerType(),
                        symbol.scopeMethod()
                ));
                if (!DataComponentNbtSupport.supports(registrations.get(registrations.size() - 1))) {
                    addUnique(unresolved, "NeoForge DataComponentType registration at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + ": symbol=" + symbol.displayName()
                            + ", id=" + id
                            + ", persistentCodec=" + details.persistentCodec()
                            + ", networkCodec=" + details.networkCodec()
                            + ", builder=" + builderExpression
                            + ". No verified custom NBT adapter matches this registration codec pair.");
                }
                return true;
            }
        });
        return new Result(unresolved, registrations);
    }

    private static RegistrationSymbol registrationSymbol(MethodInvocation invocation, CompilationUnit unit) {
        ASTNode parent = invocation.getParent();
        if (parent instanceof VariableDeclarationFragment fragment) {
            ASTNode declaration = fragment.getParent();
            TypeDeclaration owner = enclosingType(invocation);
            if (declaration instanceof FieldDeclaration) {
                return new RegistrationSymbol(
                        fragment.getName().getIdentifier(),
                        qualifiedOwnerTypeName(unit, owner),
                        true,
                        owner,
                        null
                );
            }
            if (declaration instanceof VariableDeclarationStatement
                    || declaration instanceof VariableDeclarationExpression) {
                return new RegistrationSymbol(
                        fragment.getName().getIdentifier(),
                        qualifiedOwnerTypeName(unit, owner),
                        false,
                        owner,
                        enclosingMethod(invocation)
                );
            }
        }
        return new RegistrationSymbol(null, "", false, enclosingType(invocation), enclosingMethod(invocation));
    }

    private static String qualifiedOwnerTypeName(CompilationUnit unit, TypeDeclaration type) {
        if (type == null) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (ASTNode current = type; current != null; current = current.getParent()) {
            if (current instanceof TypeDeclaration owner) {
                names.add(0, owner.getName().getIdentifier());
            }
        }
        String packageName = unit.getPackage() == null
                ? ""
                : unit.getPackage().getName().getFullyQualifiedName();
        return packageName.isBlank()
                ? String.join(".", names)
                : packageName + "." + String.join(".", names);
    }

    private static boolean isDataComponentRegisterReceiver(
            MethodInvocation invocation,
            CompilationUnit unit
    ) {
        Expression receiver = invocation.getExpression();
        while (receiver instanceof ParenthesizedExpression parenthesized) {
            receiver = parenthesized.getExpression();
        }
        if (receiver instanceof MethodInvocation factory) {
            return factory.getName().getIdentifier().equals("createDataComponents")
                    && isDeferredRegisterTypeName(factory.getExpression(), unit);
        }
        if (receiver instanceof SimpleName name) {
            return isDataComponentsVariable(name.getIdentifier(), invocation, unit);
        }
        if (receiver instanceof FieldAccess fieldAccess
                && fieldAccess.getExpression() instanceof ThisExpression) {
            TypeDeclaration owner = enclosingType(invocation);
            return owner != null && isDataComponentsField(
                    owner, fieldAccess.getName().getIdentifier(), unit);
        }
        return false;
    }

    private static boolean isDeferredRegisterTypeName(Expression expression, CompilationUnit unit) {
        if (expression == null) {
            return hasStaticImport(unit, SOURCE_DEFERRED_REGISTER + ".createDataComponents");
        }
        String name = expression.toString();
        return name.equals(SOURCE_DEFERRED_REGISTER)
                || name.equals("DeferredRegister") && hasImport(unit, SOURCE_DEFERRED_REGISTER);
    }

    private static boolean isDataComponentsVariable(
            String name,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        MethodDeclaration method = enclosingMethod(invocation);
        if (method != null) {
            for (Object value : method.parameters()) {
                SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                if (parameter.getName().getIdentifier().equals(name)) {
                    return isDataComponentsType(parameter.getType(), unit);
                }
            }
            if (method.getBody() != null) {
                boolean[] found = {false};
                boolean[] matches = {false};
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
                        if (node.getName().getIdentifier().equals(name)
                                && node.getStartPosition() < invocation.getStartPosition()) {
                            found[0] = true;
                            ASTNode parent = node.getParent();
                            Type declaredType = parent instanceof VariableDeclarationStatement statement
                                    ? statement.getType()
                                    : parent instanceof VariableDeclarationExpression expression
                                    ? expression.getType()
                                    : null;
                            matches[0] = declaredType != null && !declaredType.toString().equals("var")
                                    ? isDataComponentsType(declaredType, unit)
                                    : isDataComponentsFactory(node.getInitializer(), unit);
                            return false;
                        }
                        return !found[0];
                    }

                    @Override
                    public boolean visit(SingleVariableDeclaration node) {
                        if (node.getName().getIdentifier().equals(name)
                                && node.getStartPosition() < invocation.getStartPosition()) {
                            found[0] = true;
                            matches[0] = isDataComponentsType(node.getType(), unit);
                            return false;
                        }
                        return !found[0];
                    }
                });
                if (found[0]) {
                    return matches[0];
                }
            }
        }
        TypeDeclaration owner = enclosingType(invocation);
        return owner != null && isDataComponentsField(owner, name, unit);
    }

    private static boolean isDataComponentsField(TypeDeclaration type, String name, CompilationUnit unit) {
        for (Object value : type.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field)) {
                continue;
            }
            for (Object fragmentValue : field.fragments()) {
                VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                if (fragment.getName().getIdentifier().equals(name)) {
                    return isDataComponentsType(field.getType(), unit);
                }
            }
        }
        return false;
    }

    private static boolean isDataComponentsType(Type type, CompilationUnit unit) {
        String name = type.toString();
        return name.equals(SOURCE_DATA_COMPONENTS)
                || name.equals("DeferredRegister.DataComponents")
                && hasImport(unit, SOURCE_DEFERRED_REGISTER)
                || name.equals("DataComponents")
                && hasImport(unit, SOURCE_DATA_COMPONENTS);
    }

    private static boolean isDataComponentsFactory(Expression expression, CompilationUnit unit) {
        if (!(expression instanceof MethodInvocation invocation)
                || !invocation.getName().getIdentifier().equals("createDataComponents")) {
            return false;
        }
        return isDeferredRegisterTypeName(invocation.getExpression(), unit);
    }

    private static BuilderDetails inspectBuilder(Expression builderExpression) {
        if (!(builderExpression instanceof LambdaExpression lambda)) {
            return new BuilderDetails("not statically visible", "not statically visible");
        }
        List<String> persistent = new ArrayList<>();
        List<String> network = new ArrayList<>();
        lambda.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                String method = node.getName().getIdentifier();
                if (!method.equals("persistent") && !method.equals("networkSynchronized")) {
                    return true;
                }
                String value = node.arguments().isEmpty()
                        ? "<missing codec argument>"
                        : ((Expression) node.arguments().get(0)).toString();
                addUnique(method.equals("persistent") ? persistent : network, value);
                return true;
            }
        });
        return new BuilderDetails(
                persistent.isEmpty() ? "not declared" : String.join(" | ", persistent),
                network.isEmpty() ? "not declared" : String.join(" | ", network)
        );
    }

    private static boolean hasImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic()) {
                continue;
            }
            String importedName = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand() && importedName.equals(expected)
                    || declaration.isOnDemand()
                    && (expected.equals(SOURCE_DEFERRED_REGISTER) && importedName.equals(REGISTRATION_PACKAGE)
                    || expected.equals(SOURCE_DATA_COMPONENTS) && importedName.equals(SOURCE_DEFERRED_REGISTER))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasStaticImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()) {
                continue;
            }
            String importedName = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand() && importedName.equals(expected)
                    || declaration.isOnDemand() && expected.startsWith(importedName + ".")) {
                return true;
            }
        }
        return false;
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

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    private static String ownerTypeName(TypeDeclaration type) {
        if (type == null) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (ASTNode current = type; current != null; current = current.getParent()) {
            if (current instanceof TypeDeclaration owner) {
                names.add(0, owner.getName().getIdentifier());
            }
        }
        return String.join(".", names);
    }

    private record RegistrationSymbol(
            String fieldName,
            String ownerTypeName,
            boolean field,
            TypeDeclaration ownerType,
            MethodDeclaration scopeMethod
    ) {
        String displayName() {
            if (fieldName == null) {
                return "<unassigned>";
            }
            return ownerTypeName.isBlank() ? fieldName : ownerTypeName + "." + fieldName;
        }
    }

    private record BuilderDetails(String persistentCodec, String networkCodec) {
    }

    record Registration(
            String fieldName,
            String ownerTypeName,
            String id,
            String persistentCodec,
            String networkCodec,
            int line,
            boolean field,
            TypeDeclaration ownerType,
            MethodDeclaration scopeMethod
    ) {
        Registration {
            fieldName = fieldName == null ? "" : fieldName;
            ownerTypeName = ownerTypeName == null ? "" : ownerTypeName;
        }

        String displayName() {
            if (fieldName.isBlank()) {
                return "<unassigned>";
            }
            return ownerTypeName.isBlank() ? fieldName : ownerTypeName + "." + fieldName;
        }
    }

    record Result(List<String> unresolvedApis, List<Registration> registrations) {
        Result {
            unresolvedApis = List.copyOf(unresolvedApis);
            registrations = List.copyOf(registrations);
        }

        Result(List<String> unresolvedApis) {
            this(unresolvedApis, List.of());
        }
    }
}
