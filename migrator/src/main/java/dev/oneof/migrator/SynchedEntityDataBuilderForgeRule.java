package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.SuperMethodInvocation;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class SynchedEntityDataBuilderForgeRule {
    private static final String ID = "MC1211_FORGE1201_SYNCHED_ENTITY_DATA_BUILDER";

    private record DefineChain(ExpressionStatement statement, List<MethodInvocation> calls) {
        private DefineChain {
            calls = List.copyOf(calls);
        }
    }

    private record MethodModel(
            MethodDeclaration method,
            SingleVariableDeclaration builderParameter,
            List<DefineChain> defineChains,
            List<SuperMethodInvocation> superCalls,
            int defineCount
    ) {
        private MethodModel {
            defineChains = List.copyOf(defineChains);
            superCalls = List.copyOf(superCalls);
        }
    }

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

        List<MethodDeclaration> candidates = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodDeclaration node) {
                if (node.getName().getIdentifier().equals("defineSynchedData")
                        && node.parameters().stream().anyMatch(parameter ->
                        parameter instanceof SingleVariableDeclaration variable
                                && isBuilderType(variable.getType()))) {
                    candidates.add(node);
                }
                return true;
            }
        });

        if (candidates.isEmpty()) {
            return new Result(List.of(), List.of());
        }

        List<MethodModel> models = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        for (MethodDeclaration candidate : candidates) {
            MethodModel model = analyze(unit, candidate, blockers);
            if (model != null) {
                models.add(model);
            }
        }
        if (!blockers.isEmpty()) {
            return new Result(List.of(), blockers);
        }

        for (MethodModel model : models) {
            rewriteMethod(model, rewrite);
        }

        List<String> applied = models.stream()
                .map(model -> ID + " at line " + unit.getLineNumber(model.method().getStartPosition())
                        + ": converted " + model.defineCount()
                        + " SynchedEntityData.Builder definition(s) to 1.20.1 entityData.define calls")
                .toList();
        return new Result(applied, List.of());
    }

    private static MethodModel analyze(
            CompilationUnit unit,
            MethodDeclaration method,
            List<String> blockers
    ) {
        if (method.getBody() == null || method.isConstructor()
                || method.parameters().size() != 1
                || method.getReturnType2() == null
                || !method.getReturnType2().toString().equals("void")) {
            blockers.add(blocker(unit, method,
                    "defineSynchedData must be a concrete void override with one SynchedEntityData.Builder parameter"));
            return null;
        }

        SingleVariableDeclaration builderParameter =
                (SingleVariableDeclaration) method.parameters().get(0);
        String builderName = builderParameter.getName().getIdentifier();
        List<DefineChain> defineChains = new ArrayList<>();
        List<SuperMethodInvocation> superCalls = new ArrayList<>();
        List<String> unsupportedUses = new ArrayList<>();
        int[] builderReferences = {0};

        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals(builderName)) {
                    return true;
                }
                builderReferences[0]++;
                ASTNode parent = node.getParent();

                if (parent instanceof MethodInvocation invocation
                        && invocation.getExpression() == node) {
                    DefineChain chain = analyzeDefineChain(invocation, builderName);
                    if (chain == null) {
                        unsupportedUses.add("builder is used by a method other than a supported define chain");
                    } else {
                        defineChains.add(chain);
                    }
                    return true;
                }

                if (parent instanceof SuperMethodInvocation invocation
                        && invocation.getName().getIdentifier().equals("defineSynchedData")
                        && invocation.arguments().size() == 1
                        && invocation.arguments().get(0) == node
                        && invocation.getParent() instanceof ExpressionStatement statement
                        && statement.getExpression() == invocation) {
                    superCalls.add(invocation);
                    return true;
                }

                unsupportedUses.add("builder escapes into an unsupported expression or call");
                return true;
            }
        });

        if (!unsupportedUses.isEmpty()) {
            blockers.add(blocker(unit, method, String.join("; ", unsupportedUses)));
            return null;
        }

        int expectedReferences = defineChains.size() + superCalls.size();
        if (builderReferences[0] != expectedReferences) {
            blockers.add(blocker(unit, method,
                    "not every builder reference is accounted for by an exact define chain or super call"));
            return null;
        }

        for (DefineChain chain : defineChains) {
            if (chain.calls().size() > 1 && containsComment(unit, chain.statement())) {
                blockers.add(blocker(unit, method,
                        "a fluent define chain containing comments cannot be split without risking comment loss"));
                return null;
            }
        }

        int defineCount = defineChains.stream().mapToInt(chain -> chain.calls().size()).sum();
        return new MethodModel(method, builderParameter, defineChains, superCalls, defineCount);
    }

    private static DefineChain analyzeDefineChain(MethodInvocation first, String builderName) {
        List<MethodInvocation> calls = new ArrayList<>();
        MethodInvocation current = first;
        while (true) {
            if (!current.getName().getIdentifier().equals("define")
                    || current.arguments().size() != 2) {
                return null;
            }
            calls.add(0, current);

            ASTNode parent = current.getParent();
            if (parent instanceof MethodInvocation outer && outer.getExpression() == current) {
                current = outer;
                continue;
            }
            if (!(parent instanceof ExpressionStatement statement)
                    || statement.getExpression() != current) {
                return null;
            }
            break;
        }

        if (!(calls.getFirst().getExpression() instanceof SimpleName builder)
                || !builder.getIdentifier().equals(builderName)) {
            return null;
        }
        return new DefineChain((ExpressionStatement) calls.getLast().getParent(), calls);
    }

    private static void rewriteMethod(MethodModel model, ASTRewrite rewrite) {
        MethodDeclaration method = model.method();
        AST ast = method.getAST();

        rewrite.getListRewrite(method, MethodDeclaration.PARAMETERS_PROPERTY)
                .remove(model.builderParameter(), null);

        for (SuperMethodInvocation superCall : model.superCalls()) {
            rewrite.getListRewrite(superCall, SuperMethodInvocation.ARGUMENTS_PROPERTY)
                    .remove((ASTNode) superCall.arguments().get(0), null);
        }

        for (DefineChain chain : model.defineChains()) {
            if (chain.calls().size() == 1) {
                rewrite.set(
                        chain.calls().getFirst(),
                        MethodInvocation.EXPRESSION_PROPERTY,
                        entityDataExpression(ast),
                        null
                );
                continue;
            }

            Block replacement = ast.newBlock();
            for (MethodInvocation sourceCall : chain.calls()) {
                MethodInvocation targetCall = ast.newMethodInvocation();
                targetCall.setExpression(entityDataExpression(ast));
                targetCall.setName(ast.newSimpleName("define"));
                for (Object argument : sourceCall.arguments()) {
                    targetCall.arguments().add(ASTNode.copySubtree(ast, (ASTNode) argument));
                }
                replacement.statements().add(ast.newExpressionStatement(targetCall));
            }
            rewrite.replace(chain.statement(), replacement, null);
        }
    }

    private static org.eclipse.jdt.core.dom.FieldAccess entityDataExpression(AST ast) {
        org.eclipse.jdt.core.dom.FieldAccess access = ast.newFieldAccess();
        access.setExpression(ast.newThisExpression());
        access.setName(ast.newSimpleName("entityData"));
        return access;
    }

    private static boolean isBuilderType(Type type) {
        String name = type.toString();
        return name.equals("SynchedEntityData.Builder")
                || name.equals("net.minecraft.network.syncher.SynchedEntityData.Builder");
    }

    private static boolean containsComment(CompilationUnit unit, ASTNode node) {
        int start = node.getStartPosition();
        int end = start + node.getLength();
        for (Object value : unit.getCommentList()) {
            org.eclipse.jdt.core.dom.Comment comment = (org.eclipse.jdt.core.dom.Comment) value;
            int commentStart = comment.getStartPosition();
            int commentEnd = commentStart + comment.getLength();
            if (commentStart < end && commentEnd > start) {
                return true;
            }
        }
        return false;
    }

    private static String blocker(CompilationUnit unit, MethodDeclaration method, String reason) {
        return "SynchedEntityData.Builder API at line " + unit.getLineNumber(method.getStartPosition())
                + " needs manual review: " + reason;
    }
}
