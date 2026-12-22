package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.NormalAnnotation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class AdvancementTabForgeRule {
    private static final String ID = "MC1211_FORGE1201_ADVANCEMENT_TAB_MIXIN";
    private static final String SOURCE_NODE = "net.minecraft.advancements.AdvancementNode";
    private static final String TARGET_ADVANCEMENT = "net.minecraft.advancements.Advancement";
    private static final String WRAP_OPERATION =
            "com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation";
    private static final String OPERATION =
            "com.llamalad7.mixinextras.injector.wrapoperation.Operation";
    private static final String WRAP_WITH_CONDITION =
            "com.llamalad7.mixinextras.injector.v2.WrapWithCondition";
    private static final String REDIRECT = "org.spongepowered.asm.mixin.injection.Redirect";

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || !hasImport(unit, SOURCE_NODE)
                || !hasImport(unit, WRAP_OPERATION)) {
            return new Result(List.of(), List.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("AdvancementTabMixin")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.size() != 1
                || unit.getPackage() == null
                || !unit.getPackage().getName().getFullyQualifiedName()
                .equals("net.hecco.subterrous.mixin.misc")) {
            return blocked("the exact AdvancementTabMixin source owner was not unique");
        }

        if (simpleNameCount(unit, "AdvancementNode") != 2
                || simpleNameCount(unit, "WrapOperation") != 2
                || simpleNameCount(unit, "Operation") != 2
                || simpleNameCount(unit, "WrapWithCondition") != 1) {
            return blocked("the AdvancementTabMixin imports and their uses do not match the audited source shape");
        }

        TypeDeclaration owner = owners.getFirst();
        List<FieldDeclaration> fields = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field)
                    || !field.getType().toString().equals("AdvancementNode")) {
                continue;
            }
            for (Object fragmentValue : field.fragments()) {
                if (fragmentValue instanceof VariableDeclarationFragment fragment
                        && fragment.getName().getIdentifier().equals("rootNode")) {
                    fields.add(field);
                }
            }
        }
        if (fields.size() != 1) {
            return blocked("the mixin must shadow exactly one AdvancementNode rootNode field");
        }

        List<MethodDeclaration> redirectMethods = new ArrayList<>();
        List<MethodDeclaration> renderMethods = new ArrayList<>();
        for (MethodDeclaration method : owner.getMethods()) {
            if (method.getName().getIdentifier().equals("subterrous$overrideAdvancementsBackground")) {
                redirectMethods.add(method);
            }
            if (method.getName().getIdentifier().equals("subterrous$renderCustomAdvancementsBackground")) {
                renderMethods.add(method);
            }
        }
        if (redirectMethods.size() != 1 || renderMethods.size() != 1) {
            return blocked("the two known advancement background hooks must each exist exactly once");
        }

        MethodDeclaration redirectMethod = redirectMethods.getFirst();
        if (redirectMethod.getBody() == null || redirectMethod.parameters().size() != 11) {
            return blocked("the background redirect handler must retain its exact ten target arguments and receiver");
        }
        Object finalParameter = redirectMethod.parameters().get(10);
        if (!(finalParameter instanceof SingleVariableDeclaration originalParameter)
                || !originalParameter.getName().getIdentifier().equals("original")
                || !originalParameter.getType().toString().equals("Operation<Void>")) {
            return blocked("the WrapOperation handler must have one final Operation<Void> parameter");
        }

        List<NormalAnnotation> wrappers = new ArrayList<>();
        for (Object value : redirectMethod.modifiers()) {
            if (value instanceof NormalAnnotation annotation
                    && annotation.getTypeName().getFullyQualifiedName().equals("WrapOperation")) {
                wrappers.add(annotation);
            }
        }
        if (wrappers.size() != 1) {
            return blocked("the background handler must use exactly one @WrapOperation annotation");
        }

        List<MethodInvocation> originalCalls = new ArrayList<>();
        redirectMethod.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() instanceof SimpleName receiver
                        && receiver.getIdentifier().equals("original")
                        && node.getName().getIdentifier().equals("call")) {
                    originalCalls.add(node);
                }
                return true;
            }
        });
        if (originalCalls.size() != 1 || originalCalls.getFirst().arguments().size() != 11
                || !originalCalls.getFirst().arguments().get(0).toString().equals("instance")) {
            return blocked("the background wrapper must delegate exactly one GuiGraphics.blit call");
        }

        List<MethodInvocation> rootIdLookups = new ArrayList<>();
        int[] rootNameReferences = {0};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals("rootNode")) {
                    rootNameReferences[0]++;
                }
                return true;
            }

            @Override
            public boolean visit(MethodInvocation node) {
                if (!node.getName().getIdentifier().equals("id")
                        || !node.arguments().isEmpty()
                        || !(node.getExpression() instanceof MethodInvocation holder)
                        || !holder.getName().getIdentifier().equals("holder")
                        || !holder.arguments().isEmpty()
                        || !isRootNodeReceiver(holder.getExpression())) {
                    return true;
                }
                rootIdLookups.add(node);
                return true;
            }
        });
        if (rootIdLookups.size() != 2 || rootNameReferences[0] != 3) {
            return blocked("the source rootNode must be used only by the two verified advancement ID lookups");
        }

        AST ast = unit.getAST();
        FieldDeclaration sourceField = fields.getFirst();
        rewrite.set(sourceField, FieldDeclaration.TYPE_PROPERTY,
                ast.newSimpleType(ast.newSimpleName("Advancement")), null);
        for (Object value : sourceField.fragments()) {
            VariableDeclarationFragment fragment = (VariableDeclarationFragment) value;
            if (fragment.getName().getIdentifier().equals("rootNode")) {
                rewrite.set(fragment, VariableDeclarationFragment.NAME_PROPERTY,
                        ast.newSimpleName("advancement"), null);
            }
        }

        for (MethodInvocation sourceLookup : rootIdLookups) {
            MethodInvocation getId = ast.newMethodInvocation();
            getId.setExpression(ast.newSimpleName("advancement"));
            getId.setName(ast.newSimpleName("getId"));
            rewrite.replace(sourceLookup, getId, null);
        }

        MethodInvocation sourceCall = originalCalls.getFirst();
        MethodInvocation redirectCall = ast.newMethodInvocation();
        redirectCall.setExpression(ast.newSimpleName("instance"));
        redirectCall.setName(ast.newSimpleName("blit"));
        for (int index = 1; index < sourceCall.arguments().size(); index++) {
            redirectCall.arguments().add(ASTNode.copySubtree(ast, (ASTNode) sourceCall.arguments().get(index)));
        }
        rewrite.replace(sourceCall, redirectCall, null);
        rewrite.getListRewrite(redirectMethod, MethodDeclaration.PARAMETERS_PROPERTY)
                .remove(originalParameter, null);
        rewrite.set(wrappers.getFirst(), NormalAnnotation.TYPE_NAME_PROPERTY,
                ast.newSimpleName("Redirect"), null);

        removeImport(unit, rewrite, SOURCE_NODE);
        removeImport(unit, rewrite, WRAP_OPERATION);
        removeImport(unit, rewrite, OPERATION);
        removeImport(unit, rewrite, WRAP_WITH_CONDITION);
        ensureImport(unit, rewrite, TARGET_ADVANCEMENT);
        ensureImport(unit, rewrite, REDIRECT);

        return new Result(
                List.of(ID + ": AdvancementNode holder IDs mapped to Advancement.getId; exact WrapOperation converted to vanilla Redirect"),
                List.of()
        );
    }

    private static boolean isRootNodeReceiver(Expression expression) {
        if (expression instanceof SimpleName simpleName) {
            return simpleName.getIdentifier().equals("rootNode");
        }
        return expression instanceof FieldAccess fieldAccess
                && fieldAccess.getName().getIdentifier().equals("rootNode")
                && fieldAccess.getExpression() instanceof ThisExpression;
    }

    private static int simpleNameCount(CompilationUnit unit, String value) {
        int[] count = {0};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals(value)) {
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

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        if (hasImport(unit, name)) {
            return;
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                imports.remove(declaration, null);
            }
        }
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of("AdvancementTab Forge compatibility needs manual review: " + reason));
    }
}
