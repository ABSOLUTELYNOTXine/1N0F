package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Annotation;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ModConstructorContextRule {
    private static final String SOURCE_MOD = "net.neoforged.fml.common.Mod";
    private static final String SOURCE_EVENT_BUS = "net.neoforged.bus.api.IEventBus";
    private static final String SOURCE_DIST = "net.neoforged.api.distmarker.Dist";
    private static final String SOURCE_MOD_CONTAINER = "net.neoforged.fml.ModContainer";
    private static final String TARGET_CONTEXT = "net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext";
    private static final String TARGET_LOADING_CONTEXT = "net.minecraftforge.fml.ModLoadingContext";
    private static final String TARGET_ENVIRONMENT = "net.minecraftforge.fml.loading.FMLEnvironment";

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of());
        }

        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        boolean[] needsContextImport = {false};
        boolean[] needsEnvironmentImport = {false};
        boolean[] needsLoadingContextImport = {false};

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration type) {
                if (!isModType(type, unit)) {
                    return true;
                }

                List<MethodDeclaration> constructors = new ArrayList<>();
                for (Object bodyDeclaration : type.bodyDeclarations()) {
                    if (bodyDeclaration instanceof MethodDeclaration method && method.isConstructor()
                            && Modifier.isPublic(method.getModifiers())) {
                        constructors.add(method);
                    }
                }

                if (constructors.isEmpty()) {
                    boolean declaresConstructor = type.bodyDeclarations().stream()
                            .anyMatch(value -> value instanceof MethodDeclaration method && method.isConstructor());
                    if (declaresConstructor) {
                        addUnique(unresolved, "@Mod class " + type.getName().getIdentifier()
                                + " declares constructors but has no public constructor accepted by NeoForge FML");
                    }
                    return true;
                }
                if (constructors.size() != 1) {
                    addUnique(unresolved, "@Mod class " + type.getName().getIdentifier()
                            + " has " + constructors.size()
                            + " public constructors; Forge 1.20.1 JavaFML requires one supported constructor");
                    return true;
                }

                MethodDeclaration constructor = constructors.get(0);
                if (constructor.parameters().isEmpty()) {
                    return true;
                }
                if (constructor.getBody() == null) {
                    addUnique(unresolved, "@Mod constructor " + constructor.getName().getIdentifier()
                            + " has no body to adapt");
                    return true;
                }

                List<InjectedParameter> injected = new ArrayList<>();
                Set<String> seenTypes = new HashSet<>();
                for (Object value : constructor.parameters()) {
                    SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                    String typeName = parameter.getType().toString();
                    InjectedParameter injection = resolveParameter(typeName, unit, profile);
                    if (injection == null || parameter.isVarargs()
                            || parameter.modifiers().stream().anyMatch(modifier -> modifier instanceof Annotation)) {
                        addUnique(unresolved, "@Mod constructor injection requires a target adapter for parameter "
                                + qualifiedTypeName(typeName, unit) + " " + parameter.getName().getIdentifier());
                        return true;
                    }
                    if (!seenTypes.add(injection.sourceType())) {
                        addUnique(unresolved, "@Mod constructor has duplicate injected parameter type "
                                + injection.sourceType());
                        return true;
                    }
                    injected.add(injection.withName(
                            parameter.getName().getIdentifier(),
                            Modifier.isFinal(parameter.getModifiers()),
                            parameter.getType()));
                }

                ASTNode explicitInvocation = explicitConstructorInvocation(constructor);
                if (explicitInvocation != null
                        && referencesAnyParameter(explicitInvocation,
                        injected.stream().map(InjectedParameter::name).collect(java.util.stream.Collectors.toSet()))) {
                    addUnique(unresolved, "@Mod constructor " + constructor.getName().getIdentifier()
                            + " uses an injected parameter in an explicit this/super invocation; "
                            + "the invocation must remain first and cannot read a context-derived local");
                    return true;
                }

                String contextName = uniqueContextName(type, constructor);
                ListRewrite parameters = rewrite.getListRewrite(constructor, MethodDeclaration.PARAMETERS_PROPERTY);
                for (Object value : constructor.parameters()) {
                    parameters.remove((ASTNode) value, null);
                }
                SingleVariableDeclaration contextParameter = ast.newSingleVariableDeclaration();
                contextParameter.setType(ast.newSimpleType(ast.newSimpleName("FMLJavaModLoadingContext")));
                contextParameter.setName(ast.newSimpleName(contextName));
                parameters.insertLast(contextParameter, null);
                needsContextImport[0] = true;

                ListRewrite statements = rewrite.getListRewrite(constructor.getBody(), Block.STATEMENTS_PROPERTY);
                for (int index = injected.size() - 1; index >= 0; index--) {
                    InjectedParameter parameter = injected.get(index);
                    VariableDeclarationFragment fragment = ast.newVariableDeclarationFragment();
                    fragment.setName(ast.newSimpleName(parameter.name()));
                    org.eclipse.jdt.core.dom.Expression initializer;
                    if (parameter.sourceType().equals(SOURCE_EVENT_BUS)) {
                        var call = ast.newMethodInvocation();
                        call.setExpression(ast.newSimpleName(contextName));
                        call.setName(ast.newSimpleName("getModEventBus"));
                        initializer = call;
                    } else if (parameter.sourceType().equals(SOURCE_DIST)) {
                        initializer = ast.newName("FMLEnvironment.dist");
                        needsEnvironmentImport[0] = true;
                    } else {
                        var context = ast.newMethodInvocation();
                        context.setExpression(ast.newName("ModLoadingContext"));
                        context.setName(ast.newSimpleName("get"));
                        var container = ast.newMethodInvocation();
                        container.setExpression(context);
                        container.setName(ast.newSimpleName("getActiveContainer"));
                        initializer = container;
                        needsLoadingContextImport[0] = true;
                    }
                    fragment.setInitializer(initializer);
                    VariableDeclarationStatement local = ast.newVariableDeclarationStatement(fragment);
                    local.setType(localType(ast, parameter));
                    if (parameter.isFinal()) {
                        local.modifiers().add(ast.newModifier(Modifier.ModifierKeyword.FINAL_KEYWORD));
                    }
                    if (explicitInvocation == null) {
                        statements.insertFirst(local, null);
                    } else {
                        statements.insertAfter(local, explicitInvocation, null);
                    }
                }

                applied.add("MC1211_FORGE1201_MOD_CONSTRUCTOR_CONTEXT at line "
                        + unit.getLineNumber(constructor.getStartPosition())
                        + ": injected " + injected.stream().map(InjectedParameter::sourceType).toList()
                        + " -> " + TARGET_CONTEXT);
                return true;
            }
        });

        if (needsContextImport[0]) {
            addImport(unit, rewrite, ast, TARGET_CONTEXT);
        }
        if (needsEnvironmentImport[0]) {
            addImport(unit, rewrite, ast, TARGET_ENVIRONMENT);
        }
        if (needsLoadingContextImport[0]) {
            addImport(unit, rewrite, ast, TARGET_LOADING_CONTEXT);
        }

        return new Result(List.copyOf(applied), List.copyOf(unresolved));
    }

    private static ASTNode explicitConstructorInvocation(MethodDeclaration constructor) {
        if (constructor.getBody() == null || constructor.getBody().statements().isEmpty()) {
            return null;
        }
        Object first = constructor.getBody().statements().get(0);
        if (first instanceof org.eclipse.jdt.core.dom.ConstructorInvocation
                || first instanceof org.eclipse.jdt.core.dom.SuperConstructorInvocation) {
            return (ASTNode) first;
        }
        return null;
    }

    private static boolean referencesAnyParameter(ASTNode invocation, Set<String> parameterNames) {
        boolean[] found = {false};
        invocation.accept(new ASTVisitor() {
            @Override
            public boolean visit(org.eclipse.jdt.core.dom.SimpleName node) {
                if (parameterNames.contains(node.getIdentifier())) {
                    found[0] = true;
                }
                return !found[0];
            }
        });
        return found[0];
    }

    private static org.eclipse.jdt.core.dom.Type localType(AST ast, InjectedParameter parameter) {
        if (parameter.typeNode() instanceof org.eclipse.jdt.core.dom.SimpleType simpleType
                && simpleType.getName().getFullyQualifiedName().equals(parameter.sourceType())) {
            String targetType = switch (parameter.sourceType()) {
                case SOURCE_EVENT_BUS -> "net.minecraftforge.eventbus.api.IEventBus";
                case SOURCE_DIST -> "net.minecraftforge.api.distmarker.Dist";
                case SOURCE_MOD_CONTAINER -> "net.minecraftforge.fml.ModContainer";
                default -> throw new IllegalStateException("Unsupported constructor injection type: " + parameter.sourceType());
            };
            return ast.newSimpleType(ast.newName(targetType));
        }
        return (org.eclipse.jdt.core.dom.Type) ASTNode.copySubtree(ast, parameter.typeNode());
    }

    private static String qualifiedTypeName(String typeName, CompilationUnit unit) {
        if (typeName.contains(".")) {
            return typeName;
        }
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic() || declaration.isOnDemand()) {
                continue;
            }
            String imported = declaration.getName().getFullyQualifiedName();
            int separator = imported.lastIndexOf('.');
            if (separator >= 0 && imported.substring(separator + 1).equals(typeName)) {
                return imported;
            }
        }
        return typeName;
    }

    private static InjectedParameter resolveParameter(String typeName, CompilationUnit unit, MigrationProfile profile) {
        if (typeName.equals("IEventBus") && hasImport(unit, SOURCE_EVENT_BUS)) {
            return new InjectedParameter(SOURCE_EVENT_BUS, null, "", false);
        }
        if (typeName.equals(SOURCE_EVENT_BUS)) {
            return new InjectedParameter(SOURCE_EVENT_BUS, null, "", false);
        }
        if (typeName.equals("Dist") && hasImport(unit, SOURCE_DIST)) {
            return new InjectedParameter(SOURCE_DIST, null, "", false);
        }
        if (typeName.equals(SOURCE_DIST)) {
            return new InjectedParameter(SOURCE_DIST, null, "", false);
        }
        if (typeName.equals("ModContainer") && hasImport(unit, SOURCE_MOD_CONTAINER)
                || typeName.equals(SOURCE_MOD_CONTAINER)) {
            boolean mapped = profile.symbolMappings().stream()
                    .anyMatch(mapping -> mapping.source().equals(SOURCE_MOD_CONTAINER)
                            && mapping.target().equals("net.minecraftforge.fml.ModContainer"));
            return mapped ? new InjectedParameter(SOURCE_MOD_CONTAINER, null, "", false) : null;
        }
        return null;
    }

    private static boolean isModType(TypeDeclaration type, CompilationUnit unit) {
        for (Object value : type.modifiers()) {
            if (!(value instanceof Annotation annotation)) {
                continue;
            }
            String name = annotation.getTypeName().getFullyQualifiedName();
            if (name.equals(SOURCE_MOD) || name.equals("Mod") && hasImport(unit, SOURCE_MOD)) {
                return true;
            }
        }
        return false;
    }

    private static String uniqueContextName(TypeDeclaration type, MethodDeclaration constructor) {
        Set<String> identifiers = new HashSet<>();
        type.accept(new ASTVisitor() {
            @Override
            public boolean visit(org.eclipse.jdt.core.dom.SimpleName node) {
                identifiers.add(node.getIdentifier());
                return true;
            }
        });
        constructor.accept(new ASTVisitor() {
            @Override
            public boolean visit(org.eclipse.jdt.core.dom.SimpleName node) {
                identifiers.add(node.getIdentifier());
                return true;
            }
        });
        String candidate = "oneofModContext";
        int suffix = 1;
        while (identifiers.contains(candidate)) {
            candidate = "oneofModContext" + suffix++;
        }
        return candidate;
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

    private static void addImport(
            CompilationUnit unit,
            ASTRewrite rewrite,
            AST ast,
            String importName
    ) {
        if (hasImport(unit, importName)) {
            return;
        }
        ImportDeclaration declaration = ast.newImportDeclaration();
        declaration.setName(ast.newName(importName));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    private record InjectedParameter(
            String sourceType,
            ASTNode typeNode,
            String name,
            boolean isFinal
    ) {
        InjectedParameter withName(String name, boolean isFinal, ASTNode typeNode) {
            return new InjectedParameter(sourceType, typeNode, name, isFinal);
        }
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
