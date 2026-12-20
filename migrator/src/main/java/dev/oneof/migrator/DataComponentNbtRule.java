package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import dev.oneof.migrator.DataComponentRegistrationRule.Registration;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.LambdaExpression;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.StringLiteral;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class DataComponentNbtRule {
    Result apply(CompilationUnit unit, MigrationProfile profile, List<Registration> registrations,
                 List<DataComponentUsageRule.CustomAccess> accesses, List<String> inventoryUnresolved,
                 ASTRewrite rewrite) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || registrations.isEmpty() || accesses.isEmpty()) {
            return new Result(List.of(), List.of(), Set.of(), false);
        }

        List<String> unresolved = new ArrayList<>();
        List<RegistrationRewrite> rewrites = new ArrayList<>();
        Set<MethodInvocation> convertedCalls = new HashSet<>();
        Set<SimpleType> convertedRawTypes = new HashSet<>();

        for (Registration registration : registrations) {
            List<DataComponentUsageRule.CustomAccess> componentAccesses = accesses.stream()
                    .filter(access -> DataComponentNbtSupport.registrationKey(registration)
                            .equals(DataComponentNbtSupport.registrationKey(access.registration())))
                    .toList();
            if (componentAccesses.isEmpty()) {
                addUnique(unresolved, "Custom DataComponent registration " + registration.displayName()
                        + " has no proven ItemStack access site in the selected Java source set.");
                continue;
            }
            boolean unresolvedReference = inventoryUnresolved.stream().anyMatch(message ->
                    message.contains(registration.displayName())
                            || message.contains("holder name " + registration.fieldName() + " is shadowed"));
            if (unresolvedReference) {
                addUnique(unresolved, "NeoForge DataComponentType registration at line " + registration.line()
                        + ": symbol=" + registration.displayName()
                        + ", id=" + registration.id()
                        + ", persistentCodec=" + registration.persistentCodec()
                        + ", networkCodec=" + registration.networkCodec()
                        + "; one or more references are shadowed or unresolved, so the registration is not rewritten.");
                continue;
            }
            if (!DataComponentNbtSupport.supports(registration)) {
                addUnique(unresolved, "Custom DataComponent registration " + registration.displayName()
                        + " is outside the first adapter's supported primitive codec pairs: expected one of "
                        + DataComponentNbtSupport.supportedCodecPairsDescription() + "; found "
                        + registration.persistentCodec() + " + " + registration.networkCodec() + ".");
                continue;
            }
            if (componentAccesses.stream().anyMatch(access -> !access.supportedShape())) {
                addUnique(unresolved, "Custom DataComponent " + registration.displayName()
                        + " has one or more access calls outside the verified get/getOrDefault/set/remove/has/update overloads.");
                continue;
            }
            if (registration.ownerType() == null) {
                addUnique(unresolved, "Custom DataComponent " + registration.displayName()
                        + " has no field owner that can be rewritten safely.");
                continue;
            }

            VariableDeclarationFragment fragment = findRegistrationFragment(registration);
            if (fragment == null || !(fragment.getInitializer() instanceof MethodInvocation registerCall)
                    || registerCall.arguments().size() != 2
                    || !(registerCall.arguments().get(0) instanceof StringLiteral id)) {
                addUnique(unresolved, "Custom DataComponent " + registration.displayName()
                        + " must be a field registration with a literal string ID.");
                continue;
            }
            FieldDeclaration field = (FieldDeclaration) fragment.getParent();
            if (!(field.getType() instanceof ParameterizedType componentType)
                    || componentType.typeArguments().size() != 1
                    || !isDataComponentType(componentType.getType())) {
                addUnique(unresolved, "Custom DataComponent field " + registration.displayName()
                        + " does not have the verified DataComponentType<T> declaration shape.");
                continue;
            }
            if (!(registerCall.arguments().get(1) instanceof LambdaExpression)) {
                addUnique(unresolved, "Custom DataComponent " + registration.displayName()
                        + " does not expose a directly inspectable builder lambda.");
                continue;
            }

            String key = registration.ownerTypeName() + "#" + id.getLiteralValue();
            rewrites.add(new RegistrationRewrite(registration, fragment, field, registerCall, componentType, key));
            convertedCalls.add(registerCall);
            if (componentType.getType() instanceof SimpleType simpleType) {
                convertedRawTypes.add(simpleType);
            }
        }

        if (!unresolved.isEmpty() || rewrites.size() != registrations.size()) {
            return new Result(List.of(), unresolved, Set.of(), false);
        }

        HolderValidation holderValidation = validateComponentRegisterHolders(unit, convertedCalls, unresolved);
        if (!holderValidation.safe()) {
            return new Result(List.of(), unresolved, Set.of(), false);
        }
        if (hasExternalDataComponentsReferences(unit)) {
            unresolved.add("DeferredRegister.DataComponents is used outside the registrations accepted by the NBT adapter.");
        }
        if (hasExternalDataComponentTypeUse(unit, convertedRawTypes)) {
            unresolved.add("DataComponentType is used outside the registrations accepted by the NBT adapter.");
        }
        if (!unresolved.isEmpty()) {
            return new Result(List.of(), unresolved, Set.of(), false);
        }

        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();
        Set<String> convertedKeys = new HashSet<>();
        for (RegistrationRewrite target : rewrites) {
            MethodInvocation keyCall = ast.newMethodInvocation();
            keyCall.setExpression(ast.newName(DataComponentNbtSupport.HELPER));
            keyCall.setName(ast.newSimpleName("key"));
            StringLiteral keyLiteral = ast.newStringLiteral();
            keyLiteral.setLiteralValue(target.key());
            keyCall.arguments().add(keyLiteral);
            keyCall.arguments().add(parseExpression(ast, target.registration().persistentCodec()));

            ParameterizedType targetType = ast.newParameterizedType(
                    ast.newSimpleType(ast.newName(DataComponentNbtSupport.HELPER + ".Key")));
            targetType.typeArguments().add(ASTNode.copySubtree(
                    ast, (ASTNode) target.componentType().typeArguments().get(0)));
            rewrite.replace(target.field().getType(), targetType, null);
            rewrite.replace(target.fragment().getInitializer(), keyCall, null);
            convertedKeys.add(DataComponentNbtSupport.registrationKey(target.registration()));
            applied.add(DataComponentNbtSupport.MAPPING_PREFIX + " registration "
                    + target.registration().displayName() + " -> " + target.key());
        }

        holderValidation.fields().forEach(holder -> rewrite.remove(holder, null));
        removeDataComponentTypeImport(unit, rewrite);
        removeUnusedNetworkCodecImport(unit, rewrite, convertedCalls);
        return new Result(applied, List.of(), convertedKeys, true);
    }

    private static VariableDeclarationFragment findRegistrationFragment(Registration registration) {
        for (Object declaration : registration.ownerType().bodyDeclarations()) {
            if (!(declaration instanceof FieldDeclaration field)) {
                continue;
            }
            for (Object value : field.fragments()) {
                VariableDeclarationFragment fragment = (VariableDeclarationFragment) value;
                if (fragment.getName().getIdentifier().equals(registration.fieldName())
                        && fragment.getInitializer() instanceof MethodInvocation invocation
                        && invocation.getName().getIdentifier().equals("registerComponentType")) {
                    return fragment;
                }
            }
        }
        return null;
    }

    private static boolean isDataComponentType(Type type) {
        String name = type.toString();
        return name.equals("DataComponentType")
                || name.equals("net.minecraft.core.component.DataComponentType");
    }

    private static org.eclipse.jdt.core.dom.Expression parseExpression(AST ast, String source) {
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_EXPRESSION);
        parser.setSource(source.toCharArray());
        return (org.eclipse.jdt.core.dom.Expression) ASTNode.copySubtree(ast, (ASTNode) parser.createAST(null));
    }

    private static HolderValidation validateComponentRegisterHolders(
            CompilationUnit unit, Set<MethodInvocation> convertedCalls, List<String> unresolved) {
        if (convertedCalls.isEmpty()) {
            unresolved.add("No custom DataComponent registration calls were accepted for conversion.");
            return new HolderValidation(List.of(), false);
        }
        boolean[] safe = {true};
        List<FieldDeclaration> holders = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(FieldDeclaration field) {
                if (!isDataComponentsRegisterType(field.getType(), unit)) {
                    return true;
                }
                for (Object value : field.fragments()) {
                    VariableDeclarationFragment fragment = (VariableDeclarationFragment) value;
                    if (!(fragment.getInitializer() instanceof MethodInvocation initializer)
                            || !initializer.getName().getIdentifier().equals("createDataComponents")) {
                        addUnique(unresolved, "DataComponents holder " + fragment.getName()
                                + " does not use the verified createDataComponents factory.");
                        safe[0] = false;
                        return true;
                    }
                    if (!onlyConvertedRegistrationUses(unit, fragment.getName().getIdentifier(), convertedCalls)) {
                        addUnique(unresolved, "DataComponents holder " + fragment.getName()
                                + " has references outside converted registerComponentType calls.");
                        safe[0] = false;
                        return true;
                    }
                }
                holders.add(field);
                return true;
            }
        });
        return new HolderValidation(List.copyOf(holders), safe[0]);
    }

    private static boolean isDataComponentsRegisterType(Type type, CompilationUnit unit) {
        String name = type.toString();
        if (name.equals("DeferredRegister.DataComponents")
                || name.equals("net.neoforged.neoforge.registries.DeferredRegister.DataComponents")) {
            return true;
        }
        if (!name.equals("DataComponents")) {
            return false;
        }
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName()
                    .equals("net.neoforged.neoforge.registries.DeferredRegister.DataComponents")) {
                return true;
            }
        }
        return false;
    }

    private static boolean onlyConvertedRegistrationUses(CompilationUnit unit, String name,
                                                           Set<MethodInvocation> convertedCalls) {
        boolean[] valid = {true};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals(name)) {
                    return true;
                }
                ASTNode parent = node.getParent();
                if (parent instanceof VariableDeclarationFragment fragment && fragment.getName() == node) {
                    return true;
                }
                if (parent instanceof MethodInvocation invocation && invocation.getExpression() == node
                        && invocation.getName().getIdentifier().equals("registerComponentType")
                        && convertedCalls.contains(invocation)) {
                    return true;
                }
                valid[0] = false;
                return false;
            }
        });
        return valid[0];
    }

    private static boolean hasExternalDataComponentsReferences(CompilationUnit unit) {
        boolean[] externalUse = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("DataComponents")) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (current instanceof ImportDeclaration declaration) {
                        String importedName = declaration.getName().getFullyQualifiedName();
                        if (importedName.equals(
                                "net.neoforged.neoforge.registries.DeferredRegister.DataComponents")) {
                            return true;
                        }
                        externalUse[0] = true;
                        return false;
                    }
                    if (current instanceof FieldDeclaration field
                            && isDataComponentsRegisterType(field.getType(), unit)) {
                        return true;
                    }
                }
                externalUse[0] = true;
                return false;
            }
        });
        return externalUse[0];
    }

    private static boolean hasExternalDataComponentTypeUse(
            CompilationUnit unit, Set<SimpleType> convertedRawTypes) {
        boolean[] externalUse = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("DataComponentType")) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (current instanceof ImportDeclaration) {
                        return true;
                    }
                    if (current instanceof SimpleType simpleType && convertedRawTypes.contains(simpleType)) {
                        return true;
                    }
                }
                externalUse[0] = true;
                return false;
            }
        });
        return externalUse[0];
    }

    private static void removeDataComponentTypeImport(CompilationUnit unit, ASTRewrite rewrite) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName()
                    .equals("net.minecraft.core.component.DataComponentType")) {
                rewrite.remove(declaration, null);
            }
        }
    }

    private static void removeUnusedNetworkCodecImport(
            CompilationUnit unit, ASTRewrite rewrite, Set<MethodInvocation> convertedCalls) {
        boolean[] usedOutsideConvertedBuilders = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("ByteBufCodecs")) {
                    return true;
                }
                ASTNode current = node;
                while (current != null) {
                    if (current instanceof ImportDeclaration) {
                        return true;
                    }
                    if (current instanceof MethodInvocation invocation && convertedCalls.contains(invocation)) {
                        return true;
                    }
                    current = current.getParent();
                }
                usedOutsideConvertedBuilders[0] = true;
                return false;
            }
        });
        if (usedOutsideConvertedBuilders[0]) {
            return;
        }
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName()
                    .equals("net.minecraft.network.codec.ByteBufCodecs")) {
                rewrite.remove(declaration, null);
            }
        }
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    private record RegistrationRewrite(
            Registration registration,
            VariableDeclarationFragment fragment,
            FieldDeclaration field,
            MethodInvocation registerCall,
            ParameterizedType componentType,
            String key
    ) {
    }

    private record HolderValidation(List<FieldDeclaration> fields, boolean safe) {
    }

    record Result(
            List<String> appliedMappings,
            List<String> unresolvedApis,
            Set<String> convertedRegistrationKeys,
            boolean specializedApisHandled
    ) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            convertedRegistrationKeys = Set.copyOf(convertedRegistrationKeys);
        }
    }
}
