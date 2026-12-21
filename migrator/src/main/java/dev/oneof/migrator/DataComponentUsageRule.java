package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ConditionalExpression;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.NullLiteral;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class DataComponentUsageRule {
    private static final String ITEM_STACK = "net.minecraft.world.item.ItemStack";
    private static final String ITEM_STACK_PACKAGE = "net.minecraft.world.item";
    private static final String DATA_COMPONENTS = "net.minecraft.core.component.DataComponents";
    private static final String DATA_COMPONENTS_PACKAGE = "net.minecraft.core.component";
    private static final Set<String> OPERATIONS = Set.of("get", "getOrDefault", "set", "remove", "has", "update");

    Result apply(CompilationUnit unit, MigrationProfile profile) {
        return apply(unit, profile, List.of());
    }

    Result apply(
            CompilationUnit unit,
            MigrationProfile profile,
            List<DataComponentRegistrationRule.Registration> registrations
    ) {
        return apply(unit, profile, registrations, (ASTRewrite) null);
    }

    Result apply(
            CompilationUnit unit,
            MigrationProfile profile,
            List<DataComponentRegistrationRule.Registration> registrations,
            Set<Integer> ignoredComponentAccessPositions
    ) {
        return apply(unit, profile, registrations, null, Set.of(), ignoredComponentAccessPositions);
    }

    Result apply(
            CompilationUnit unit,
            MigrationProfile profile,
            List<DataComponentRegistrationRule.Registration> registrations,
            ASTRewrite rewrite
    ) {
        return apply(unit, profile, registrations, rewrite, Set.of());
    }

    Result apply(
            CompilationUnit unit,
            MigrationProfile profile,
            List<DataComponentRegistrationRule.Registration> registrations,
            ASTRewrite rewrite,
            Set<String> convertedRegistrationKeys
    ) {
        return apply(unit, profile, registrations, rewrite, convertedRegistrationKeys, Set.of());
    }

    Result apply(
            CompilationUnit unit,
            MigrationProfile profile,
            List<DataComponentRegistrationRule.Registration> registrations,
            ASTRewrite rewrite,
            Set<String> convertedRegistrationKeys,
            Set<Integer> ignoredComponentAccessPositions
    ) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of());
        }

        List<String> unresolved = new ArrayList<>();
        List<CustomAccess> customAccesses = new ArrayList<>();
        Set<ASTNode> handledBuiltInComponentAccesses = new HashSet<>();
        int[] convertedAccesses = {0};
        int[] convertedBuiltInAccesses = {0};
        int[] customNameAccesses = {0};
        AST ast = unit.getAST();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (ignoredComponentAccessPositions.contains(node.getStartPosition())) {
                    return true;
                }
                String operation = node.getName().getIdentifier();
                if (!isItemStackReceiver(node, unit)) {
                    return true;
                }

                List<?> arguments = node.arguments();
                if (operation.equals("applyComponents")
                        || operation.equals("applyComponentsAndValidate")) {
                    if (arguments.size() != 1) {
                        addUnique(unresolved, "Minecraft Data Component bulk access at line "
                                + unit.getLineNumber(node.getStartPosition())
                                + ": operation=ItemStack." + operation
                                + ", argumentCount=" + arguments.size()
                                + "; the target migration needs a reviewed DataComponentPatch/DataComponentMap adapter");
                        return true;
                    }
                    String acceptedTypes = operation.equals("applyComponentsAndValidate")
                            ? "DataComponentPatch"
                            : "DataComponentPatch or DataComponentMap";
                    addUnique(unresolved, "Minecraft Data Component bulk access at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + ": operation=ItemStack." + operation
                            + ", argument=" + ((Expression) arguments.get(0))
                            + ", acceptedTypes=" + acceptedTypes
                            + ". Forge 1.20.1 has no equivalent component map/patch; preserve patch merge, removal, validation, defaults, copying and synchronization behavior.");
                    return true;
                }

                if (!OPERATIONS.contains(operation) || arguments.isEmpty()) {
                    return true;
                }
                Expression component = (Expression) arguments.get(0);
                int findingsBeforeReferenceResolution = unresolved.size();
                boolean builtInComponent = isDataComponentReference(component, node, unit, unresolved);
                if (!builtInComponent && unresolved.size() > findingsBeforeReferenceResolution) {
                    return true;
                }

                if (builtInComponent && isCustomNameComponent(component, node, unit)) {
                    if (migrateCustomNameAccess(node, operation, arguments, rewrite, ast, unresolved, unit)) {
                        handledBuiltInComponentAccesses.add(node);
                        customNameAccesses[0]++;
                        if (rewrite != null) {
                            convertedBuiltInAccesses[0]++;
                        }
                    }
                    return true;
                }

                DataComponentRegistrationRule.Registration customRegistration = null;
                if (!builtInComponent && registrations != null
                        && Set.of("get", "getOrDefault", "set", "remove", "has", "update").contains(operation)) {
                    CustomRegistrationMatch customMatch =
                            findCustomRegistration(component, node, unit, registrations, unresolved);
                    if (customMatch.ambiguous()) {
                        addUnique(unresolved, "Ambiguous custom DataComponent reference " + component
                                + " at line " + unit.getLineNumber(node.getStartPosition())
                                + "; matching registrations=" + customMatch.candidates().stream()
                                .map(DataComponentRegistrationRule.Registration::displayName).toList()
                                + ". Qualify the registered holder or split the declarations before migration.");
                        return true;
                    }
                    customRegistration = customMatch.registration();
                }
                if (!builtInComponent && customRegistration == null) {
                    return true;
                }

                String detail = relatedDetails(operation, arguments);
                if (customRegistration != null) {
                    boolean supportedShape = supportedAccessShape(operation, arguments.size());
                    customAccesses.add(new CustomAccess(
                            customRegistration, operation, unit.getLineNumber(node.getStartPosition()),
                            component.toString(), arguments.size(), supportedShape
                    ));
                    boolean registrationConverted = convertedRegistrationKeys.contains(
                            DataComponentNbtSupport.registrationKey(customRegistration));
                    if (rewrite != null && registrationConverted && supportedShape) {
                        MethodInvocation adapterCall = ast.newMethodInvocation();
                        adapterCall.setExpression(ast.newName(DataComponentNbtSupport.HELPER));
                        adapterCall.setName(ast.newSimpleName(operation));
                        adapterCall.arguments().add(ASTNode.copySubtree(ast, node.getExpression()));
                        for (Object argument : arguments) {
                            adapterCall.arguments().add(ASTNode.copySubtree(ast, (ASTNode) argument));
                        }
                        rewrite.replace(node, adapterCall, null);
                        convertedAccesses[0]++;
                    } else if (rewrite != null && (!registrationConverted || !supportedShape)) {
                        addUnique(unresolved, "Minecraft Custom DataComponent access at line "
                                + unit.getLineNumber(node.getStartPosition())
                                + ": operation=ItemStack." + operation
                                + ", component=" + customRegistration.displayName()
                                + ", registrationId=" + customRegistration.id()
                                + ", persistentCodec=" + customRegistration.persistentCodec()
                                + ", networkCodec=" + customRegistration.networkCodec()
                                + ", accessExpression=" + component + detail
                                + ". This access is outside the verified custom NBT adapter subset.");
                    }
                } else {
                    addUnique(unresolved, "Minecraft Data Component access at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + ": operation=ItemStack." + operation
                            + ", component=" + component
                            + detail
                            + ". Forge 1.20.1 has no DataComponentType equivalent; migrate this component to an explicit NBT key and codec/type check, preserving absence/default, copy and synchronization behavior. No generic method rename is safe.");
                }
                return true;
            }
        });

        boolean allCustomNameReferencesHandled = customNameAccesses[0] > 0
                && allCustomNameReferencesHandled(unit, handledBuiltInComponentAccesses);
        boolean allDataComponentReferencesHandled = allCustomNameReferencesHandled
                && allDataComponentReferencesHandled(unit, handledBuiltInComponentAccesses);
        if (rewrite != null && customNameAccesses[0] > 0) {
            removeHandledDataComponentsImports(
                    unit, rewrite, unresolved,
                    allDataComponentReferencesHandled,
                    allCustomNameReferencesHandled
            );
        }
        return new Result(
                unresolved,
                customAccesses,
                convertedAccesses[0],
                convertedBuiltInAccesses[0],
                allDataComponentReferencesHandled
        );
    }

    private static boolean isCustomNameComponent(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        String value = expression.toString();
        return value.equals("DataComponents.CUSTOM_NAME")
                || value.equals(DATA_COMPONENTS + ".CUSTOM_NAME")
                || value.equals("CUSTOM_NAME")
                && hasStaticImport(unit, DATA_COMPONENTS + ".CUSTOM_NAME");
    }

    private static boolean migrateCustomNameAccess(
            MethodInvocation node,
            String operation,
            List<?> arguments,
            ASTRewrite rewrite,
            AST ast,
            List<String> unresolved,
            CompilationUnit unit
    ) {
        boolean supported = switch (operation) {
            case "get", "has" -> arguments.size() == 1;
            case "getOrDefault", "set" -> arguments.size() == 2;
            case "remove" -> arguments.size() == 1
                    && node.getParent() instanceof ExpressionStatement statement
                    && statement.getExpression() == node;
            default -> false;
        };
        if (!supported) {
            addUnique(unresolved, "Minecraft built-in CUSTOM_NAME access at line "
                    + unit.getLineNumber(node.getStartPosition())
                    + ": operation=ItemStack." + operation
                    + ", argumentCount=" + arguments.size()
                    + ". Forge 1.20.1 exposes hasCustomHoverName/getHoverName/setHoverName/resetHoverName; "
                    + "this access shape does not preserve the original value or statement semantics.");
            return false;
        }

        if (rewrite == null) {
            return true;
        }

        Expression receiver = (Expression) node.getExpression();
        MethodInvocation replacement;
        switch (operation) {
            case "has" -> {
                replacement = itemStackCall(ast, receiver, "hasCustomHoverName");
            }
            case "get" -> {
                ConditionalExpression value = ast.newConditionalExpression();
                value.setExpression(itemStackCall(ast, receiver, "hasCustomHoverName"));
                value.setThenExpression(itemStackCall(ast, receiver, "getHoverName"));
                value.setElseExpression(ast.newNullLiteral());
                rewrite.replace(node, value, null);
                return true;
            }
            case "getOrDefault" -> {
                ConditionalExpression value = ast.newConditionalExpression();
                value.setExpression(itemStackCall(ast, receiver, "hasCustomHoverName"));
                value.setThenExpression(itemStackCall(ast, receiver, "getHoverName"));
                value.setElseExpression((Expression) ASTNode.copySubtree(ast, (ASTNode) arguments.get(1)));
                rewrite.replace(node, value, null);
                return true;
            }
            case "set" -> {
                replacement = itemStackCall(ast, receiver, "setHoverName");
                replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) arguments.get(1)));
            }
            case "remove" -> {
                replacement = itemStackCall(ast, receiver, "resetHoverName");
            }
            default -> throw new IllegalStateException("Unexpected supported CUSTOM_NAME operation: " + operation);
        }
        rewrite.replace(node, replacement, null);
        return true;
    }

    private static MethodInvocation itemStackCall(AST ast, Expression receiver, String methodName) {
        MethodInvocation call = ast.newMethodInvocation();
        call.setExpression((Expression) ASTNode.copySubtree(ast, receiver));
        call.setName(ast.newSimpleName(methodName));
        return call;
    }

    private static boolean allCustomNameReferencesHandled(
            CompilationUnit unit,
            Set<ASTNode> handledAccesses
    ) {
        return allNamedReferencesHandled(unit, handledAccesses, Set.of("CUSTOM_NAME"));
    }

    private static boolean allDataComponentReferencesHandled(
            CompilationUnit unit,
            Set<ASTNode> handledAccesses
    ) {
        return allNamedReferencesHandled(unit, handledAccesses, Set.of("DataComponents", "CUSTOM_NAME"));
    }

    private static boolean allNamedReferencesHandled(
            CompilationUnit unit,
            Set<ASTNode> handledAccesses,
            Set<String> identifiers
    ) {
        boolean[] unhandled = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!identifiers.contains(node.getIdentifier())) {
                    return true;
                }
                if (isInsideImport(node) || isInsideHandledAccess(node, handledAccesses)) {
                    return true;
                }
                unhandled[0] = true;
                return false;
            }
        });
        return !unhandled[0];
    }

    private static boolean isInsideHandledAccess(ASTNode node, Set<ASTNode> handledAccesses) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (handledAccesses.contains(current)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isInsideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static void removeHandledDataComponentsImports(
            CompilationUnit unit,
            ASTRewrite rewrite,
            List<String> unresolved,
            boolean allDataComponentReferencesHandled,
            boolean allCustomNameReferencesHandled
    ) {
        org.eclipse.jdt.core.dom.rewrite.ListRewrite imports =
                rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            String importedName = declaration.getName().getFullyQualifiedName();
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && importedName.equals(DATA_COMPONENTS)
                    && allDataComponentReferencesHandled) {
                imports.remove(declaration, null);
            } else if (declaration.isStatic() && !declaration.isOnDemand()
                    && importedName.equals(DATA_COMPONENTS + ".CUSTOM_NAME")
                    && allCustomNameReferencesHandled) {
                imports.remove(declaration, null);
            } else if (declaration.isOnDemand()
                    && (importedName.equals(DATA_COMPONENTS_PACKAGE)
                    || declaration.isStatic() && importedName.equals(DATA_COMPONENTS))) {
                addUnique(unresolved, "Minecraft Data Components wildcard import at "
                        + unit.getLineNumber(declaration.getStartPosition())
                        + " remains unresolved; only explicit CUSTOM_NAME references are supported.");
            }
        }
    }

    private static boolean supportedAccessShape(String operation, int argumentCount) {
        return switch (operation) {
            case "get", "remove", "has" -> argumentCount == 1;
            case "getOrDefault", "set" -> argumentCount == 2;
            case "update" -> argumentCount == 3 || argumentCount == 4;
            default -> false;
        };
    }

    private static boolean isItemStackReceiver(MethodInvocation invocation, CompilationUnit unit) {
        Expression receiver = invocation.getExpression();
        while (receiver instanceof ParenthesizedExpression parenthesized) {
            receiver = parenthesized.getExpression();
        }
        if (receiver instanceof SimpleName name) {
            return isItemStackVariable(name.getIdentifier(), invocation, unit);
        }
        if (receiver instanceof FieldAccess fieldAccess
                && fieldAccess.getExpression() instanceof ThisExpression) {
            TypeDeclaration owner = enclosingType(invocation);
            return owner != null && isItemStackField(owner, fieldAccess.getName().getIdentifier(), unit);
        }
        return false;
    }

    private static boolean isItemStackVariable(
            String name,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        MethodDeclaration method = enclosingMethod(invocation);
        if (method != null) {
            for (Object value : method.parameters()) {
                SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                if (parameter.getName().getIdentifier().equals(name)) {
                    return isItemStackType(parameter.getType(), unit);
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
                            matches[0] = declaredType != null
                                    && !declaredType.toString().equals("var")
                                    && isItemStackType(declaredType, unit);
                            return false;
                        }
                        return !found[0];
                    }

                    @Override
                    public boolean visit(SingleVariableDeclaration node) {
                        if (node.getName().getIdentifier().equals(name)
                                && node.getStartPosition() < invocation.getStartPosition()) {
                            found[0] = true;
                            matches[0] = isItemStackType(node.getType(), unit);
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
        return owner != null && isItemStackField(owner, name, unit);
    }

    private static boolean isItemStackField(TypeDeclaration type, String name, CompilationUnit unit) {
        for (Object value : type.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field)) {
                continue;
            }
            for (Object fragmentValue : field.fragments()) {
                VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                if (fragment.getName().getIdentifier().equals(name)) {
                    return isItemStackType(field.getType(), unit);
                }
            }
        }
        return false;
    }

    private static boolean isItemStackType(Type type, CompilationUnit unit) {
        String name = type.toString();
        return name.equals(ITEM_STACK)
                || name.equals("ItemStack")
                && hasImportOrWildcard(unit, ITEM_STACK, ITEM_STACK_PACKAGE);
    }

    private static CustomRegistrationMatch findCustomRegistration(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit,
            List<DataComponentRegistrationRule.Registration> registrations,
            List<String> unresolved
    ) {
        Expression candidate = unwrap(expression);
        if (candidate instanceof MethodInvocation getter
                && getter.getName().getIdentifier().equals("get")
                && getter.arguments().isEmpty()) {
            candidate = unwrap(getter.getExpression());
        }

        List<DataComponentRegistrationRule.Registration> matches = new ArrayList<>();
        if (candidate instanceof SimpleName name) {
            String symbol = name.getIdentifier();
            MethodDeclaration currentMethod = enclosingMethod(invocation);
            TypeDeclaration currentType = enclosingType(invocation);

            for (DataComponentRegistrationRule.Registration registration : registrations) {
                if (!registration.field()
                        && registration.fieldName().equals(symbol)
                        && registration.scopeMethod() != null
                        && registration.scopeMethod() == currentMethod
                        && registration.line() < unit.getLineNumber(invocation.getStartPosition())) {
                    matches.add(registration);
                }
            }
            if (matches.isEmpty()) {
                boolean couldReferToField = registrations.stream().anyMatch(registration ->
                        registration.field()
                                && registration.fieldName().equals(symbol)
                                && ((registration.ownerType() != null && registration.ownerType() == currentType)
                                || !registration.ownerTypeName().isBlank()
                                && hasStaticImport(unit, registration.ownerTypeName() + "." + symbol)));
                if (couldReferToField && isCustomFieldNameShadowed(symbol, invocation)) {
                    addUnique(unresolved, "Custom DataComponent holder name " + symbol
                            + " is shadowed by a method parameter or local variable at line "
                            + unit.getLineNumber(invocation.getStartPosition())
                            + "; qualify the registered holder before migration can link this access");
                    return new CustomRegistrationMatch(null, false, List.of());
                }
                for (DataComponentRegistrationRule.Registration registration : registrations) {
                    if (!registration.field() || !registration.fieldName().equals(symbol)) {
                        continue;
                    }
                    boolean sameOwner = registration.ownerType() != null
                            && registration.ownerType() == currentType;
                    boolean staticImport = !registration.ownerTypeName().isBlank()
                            && hasStaticImport(unit, registration.ownerTypeName() + "." + symbol);
                    if (sameOwner || staticImport) {
                        matches.add(registration);
                    }
                }
            }
        } else {
            String fieldName = null;
            String qualifier = null;
            if (candidate instanceof FieldAccess fieldAccess) {
                fieldName = fieldAccess.getName().getIdentifier();
                if (fieldAccess.getExpression() instanceof ThisExpression) {
                    TypeDeclaration currentType = enclosingType(invocation);
                    for (DataComponentRegistrationRule.Registration registration : registrations) {
                        if (registration.field()
                                && registration.fieldName().equals(fieldName)
                                && registration.ownerType() != null
                                && registration.ownerType() == currentType) {
                            matches.add(registration);
                        }
                    }
                } else {
                    qualifier = fieldAccess.getExpression().toString();
                }
            } else if (candidate instanceof QualifiedName qualifiedName) {
                fieldName = qualifiedName.getName().getIdentifier();
                qualifier = qualifiedName.getQualifier().getFullyQualifiedName();
            }

            if (fieldName != null && qualifier != null) {
                for (DataComponentRegistrationRule.Registration registration : registrations) {
                    if (registration.field()
                            && registration.fieldName().equals(fieldName)
                            && ownerQualifierMatches(qualifier, registration.ownerTypeName(), unit)) {
                        matches.add(registration);
                    }
                }
            }
        }

        if (matches.size() > 1) {
            return new CustomRegistrationMatch(null, true, List.copyOf(matches));
        }
        return new CustomRegistrationMatch(
                matches.isEmpty() ? null : matches.get(0),
                false,
                List.copyOf(matches)
        );
    }

    private static boolean isCustomFieldNameShadowed(String name, ASTNode invocation) {
        MethodDeclaration method = enclosingMethod(invocation);
        if (method == null) {
            return false;
        }
        for (Object value : method.parameters()) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
            if (parameter.getName().getIdentifier().equals(name)) {
                return true;
            }
        }
        if (method.getBody() == null) {
            return false;
        }
        boolean[] shadowed = {false};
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
                    shadowed[0] = true;
                    return false;
                }
                return !shadowed[0];
            }

            @Override
            public boolean visit(SingleVariableDeclaration node) {
                if (node.getName().getIdentifier().equals(name)
                        && node.getStartPosition() < invocation.getStartPosition()) {
                    shadowed[0] = true;
                    return false;
                }
                return !shadowed[0];
            }
        });
        return shadowed[0];
    }

    private static Expression unwrap(Expression expression) {
        while (expression instanceof ParenthesizedExpression parenthesized) {
            expression = parenthesized.getExpression();
        }
        return expression;
    }

    private static boolean ownerQualifierMatches(
            String qualifier,
            String ownerTypeName,
            CompilationUnit unit
    ) {
        if (ownerTypeName == null || ownerTypeName.isBlank()) {
            return false;
        }
        if (qualifier.equals(ownerTypeName)) {
            return true;
        }

        String currentPackage = unit.getPackage() == null
                ? ""
                : unit.getPackage().getName().getFullyQualifiedName();
        if (!currentPackage.isBlank() && ownerTypeName.startsWith(currentPackage + ".")) {
            String relativeOwner = ownerTypeName.substring(currentPackage.length() + 1);
            if (qualifier.equals(relativeOwner)) {
                return true;
            }
        }

        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic()) {
                continue;
            }
            String importedName = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand()) {
                if (importedName.equals(ownerTypeName)
                        && qualifier.equals(simpleName(importedName))) {
                    return true;
                }
                if (ownerTypeName.startsWith(importedName + ".")) {
                    String suffix = ownerTypeName.substring(importedName.length() + 1);
                    String expectedQualifier = simpleName(importedName) + "." + suffix;
                    if (qualifier.equals(expectedQualifier)) {
                        return true;
                    }
                }
            } else if (ownerTypeName.startsWith(importedName + ".")
                    && qualifier.equals(ownerTypeName.substring(importedName.length() + 1))) {
                return true;
            }
        }
        return false;
    }

    private static String simpleName(String qualifiedName) {
        int separator = qualifiedName.lastIndexOf('.');
        return separator < 0 ? qualifiedName : qualifiedName.substring(separator + 1);
    }

    private record CustomRegistrationMatch(
            DataComponentRegistrationRule.Registration registration,
            boolean ambiguous,
            List<DataComponentRegistrationRule.Registration> candidates
    ) {
    }

    private static boolean isDataComponentReference(
            Expression expression,
            ASTNode invocation,
            CompilationUnit unit,
            List<String> unresolved
    ) {
        String value = expression.toString();
        if (value.startsWith(DATA_COMPONENTS + ".")) {
            return true;
        }
        if (value.startsWith("DataComponents.")
                && hasImportOrWildcard(unit, DATA_COMPONENTS, DATA_COMPONENTS_PACKAGE)) {
            return true;
        }
        if (!(expression instanceof SimpleName name)
                || !hasStaticImport(unit, DATA_COMPONENTS + "." + name.getIdentifier())) {
            return false;
        }
        if (isSimpleNameShadowed(name.getIdentifier(), invocation)) {
            addUnique(unresolved, "Data Component simple name " + name.getIdentifier()
                    + " is shadowed by a local, parameter, or field at line "
                    + unit.getLineNumber(invocation.getStartPosition())
                    + "; qualify the DataComponents field or rename the shadowing symbol before inventory can classify it");
            return false;
        }
        return true;
    }

    private static boolean isSimpleNameShadowed(String name, ASTNode invocation) {
        MethodDeclaration method = enclosingMethod(invocation);
        if (method != null) {
            for (Object value : method.parameters()) {
                SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                if (parameter.getName().getIdentifier().equals(name)) {
                    return true;
                }
            }
            if (method.getBody() != null) {
                boolean[] shadowed = {false};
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
                            shadowed[0] = true;
                            return false;
                        }
                        return !shadowed[0];
                    }

                    @Override
                    public boolean visit(SingleVariableDeclaration node) {
                        if (node.getName().getIdentifier().equals(name)
                                && node.getStartPosition() < invocation.getStartPosition()) {
                            shadowed[0] = true;
                            return false;
                        }
                        return !shadowed[0];
                    }
                });
                if (shadowed[0]) {
                    return true;
                }
            }
        }

        for (ASTNode current = invocation.getParent(); current != null; current = current.getParent()) {
            if (current instanceof AnonymousClassDeclaration) {
                return true;
            }
            if (current instanceof TypeDeclaration type) {
                for (Object value : type.bodyDeclarations()) {
                    if (!(value instanceof FieldDeclaration field)) {
                        continue;
                    }
                    for (Object fragmentValue : field.fragments()) {
                        VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                        if (fragment.getName().getIdentifier().equals(name)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static String relatedDetails(String operation, List<?> arguments) {
        if (operation.equals("getOrDefault") && arguments.size() >= 2) {
            return ", defaultValue=" + ((Expression) arguments.get(1));
        }
        if (operation.equals("set") && arguments.size() >= 2) {
            return ", value=" + ((Expression) arguments.get(1));
        }
        if (operation.equals("update") && arguments.size() >= 3) {
            String details = ", defaultValue=" + ((Expression) arguments.get(1));
            if (arguments.size() >= 4) {
                details += ", updateValue=" + ((Expression) arguments.get(2));
            }
            details += ", updater=" + ((Expression) arguments.get(arguments.size() - 1));
            return details;
        }
        return "";
    }

    private static boolean hasImportOrWildcard(
            CompilationUnit unit,
            String exactName,
            String packageName
    ) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic()) {
                continue;
            }
            String name = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand() && name.equals(exactName)
                    || declaration.isOnDemand() && name.equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasStaticImport(CompilationUnit unit, String exactName) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()) {
                continue;
            }
            String importedName = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand() && importedName.equals(exactName)
                    || declaration.isOnDemand() && exactName.startsWith(importedName + ".")) {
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

    record CustomAccess(
            DataComponentRegistrationRule.Registration registration,
            String operation,
            int line,
            String expression,
            int argumentCount,
            boolean supportedShape
    ) {
    }

    record Result(
            List<String> unresolvedApis,
            List<CustomAccess> customAccesses,
            int convertedAccesses,
            int convertedBuiltInAccesses,
            boolean allCustomNameReferencesHandled
    ) {
        Result {
            unresolvedApis = List.copyOf(unresolvedApis);
            customAccesses = List.copyOf(customAccesses);
        }

        Result(List<String> unresolvedApis) {
            this(unresolvedApis, List.of(), 0, 0, false);
        }
    }
}
