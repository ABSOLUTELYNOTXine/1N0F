package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class NeoForgeConfigForgeRule {
    private static final String ID = "MC1211_FORGE1201_CONFIG_API";
    private static final String SOURCE_MOD_CONTAINER = "net.neoforged.fml.ModContainer";
    private static final String TARGET_LOADING_CONTEXT = "net.minecraftforge.fml.ModLoadingContext";
    private static final String SOURCE_CONFIG_SPEC = "net.neoforged.neoforge.common.ModConfigSpec";

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of());
        }

        boolean hasSourceConfigSpec = hasImport(unit, SOURCE_CONFIG_SPEC);
        boolean hasSourceModContainer = hasImport(unit, SOURCE_MOD_CONTAINER);
        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        boolean[] needsLoadingContextImport = {false};

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                String name = node.getName().getIdentifier();

                if (name.equals("registerConfig")) {
                    if (!(node.getExpression() instanceof SimpleName receiver)
                            || node.arguments().size() != 2) {
                        if (hasSourceModContainer) {
                            unresolved.add(blocker(unit, node,
                                    "registerConfig must be called on a directly typed ModContainer parameter with two arguments"));
                        }
                        return true;
                    }

                    MethodDeclaration enclosingMethod = enclosingMethod(node);
                    if (enclosingMethod == null || !hasModContainerParameter(
                            enclosingMethod, receiver.getIdentifier(), unit)) {
                        if (hasSourceModContainer) {
                            unresolved.add(blocker(unit, node,
                                    "the registerConfig receiver is not a method parameter proven to be NeoForge ModContainer"));
                        }
                        return true;
                    }

                    rewrite.set(node, MethodInvocation.EXPRESSION_PROPERTY, loadingContext(node.getAST()), null);
                    needsLoadingContextImport[0] = true;
                    applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition())
                            + ": ModContainer.registerConfig -> ModLoadingContext.registerConfig");
                    return true;
                }

                if (name.equals("getAsBoolean") || name.equals("getAsInt") || name.equals("getAsDouble")) {
                    String expectedMap = switch (name) {
                        case "getAsBoolean" -> "BOOL_CONFIGS";
                        case "getAsInt" -> "INT_CONFIGS";
                        case "getAsDouble" -> "FLOAT_CONFIGS";
                        default -> "";
                    };
                    if (isConfigMapLookup(node.getExpression(), expectedMap)) {
                        rewrite.set(node, MethodInvocation.NAME_PROPERTY, node.getAST().newSimpleName("get"), null);
                        applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition())
                                + ": " + expectedMap + " value " + name + " -> get");
                    } else if (hasSourceConfigSpec) {
                        unresolved.add(blocker(unit, node,
                                name + " receiver is not the matching " + expectedMap + " lookup"));
                    }
                }
                return true;
            }
        });

        if (needsLoadingContextImport[0]) {
            addImport(unit, rewrite, unit.getAST(), TARGET_LOADING_CONTEXT);
        }
        return new Result(applied, unresolved);
    }

    private static boolean isConfigMapLookup(ASTNode receiver, String expectedMap) {
        if (!(receiver instanceof MethodInvocation lookup)
                || !lookup.getName().getIdentifier().equals("get")
                || lookup.arguments().size() != 1
                || !(lookup.getExpression() instanceof SimpleName mapName)) {
            return false;
        }
        return mapName.getIdentifier().equals(expectedMap);
    }

    private static MethodDeclaration enclosingMethod(ASTNode node) {
        for (ASTNode parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof MethodDeclaration method) {
                return method;
            }
        }
        return null;
    }

    private static boolean hasModContainerParameter(
            MethodDeclaration method,
            String parameterName,
            CompilationUnit unit
    ) {
        for (Object value : method.parameters()) {
            if (!(value instanceof SingleVariableDeclaration parameter)
                    || !parameter.getName().getIdentifier().equals(parameterName)) {
                continue;
            }
            String type = parameter.getType().toString();
            if (type.equals(SOURCE_MOD_CONTAINER)) {
                return true;
            }
            return type.equals("ModContainer") && hasImport(unit, SOURCE_MOD_CONTAINER);
        }
        return false;
    }

    private static MethodInvocation loadingContext(AST ast) {
        MethodInvocation context = ast.newMethodInvocation();
        context.setExpression(ast.newName("ModLoadingContext"));
        context.setName(ast.newSimpleName("get"));
        return context;
    }

    private static String blocker(CompilationUnit unit, MethodInvocation invocation, String reason) {
        return "NeoForge config API at line " + unit.getLineNumber(invocation.getStartPosition())
                + " needs manual review: " + reason;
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

    private static void addImport(CompilationUnit unit, ASTRewrite rewrite, AST ast, String importName) {
        if (hasImport(unit, importName)) {
            return;
        }
        ImportDeclaration declaration = ast.newImportDeclaration();
        declaration.setName(ast.newName(importName));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }
}
