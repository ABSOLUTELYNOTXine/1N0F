package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.SuperMethodInvocation;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class ItemTooltipContextForgeRule {
    private static final String ID = "MC1211_FORGE1201_ITEM_TOOLTIP_CONTEXT";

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
            public boolean visit(TypeDeclaration node) {
                for (MethodDeclaration method : node.getMethods()) {
                    if (method.getName().getIdentifier().equals("appendHoverText")
                            && method.parameters().size() == 4
                            && ((SingleVariableDeclaration) method.parameters().get(1))
                            .getType().toString().equals("TooltipContext")) {
                        candidates.add(method);
                    }
                }
                return true;
            }
        });
        if (candidates.isEmpty()) {
            return new Result(List.of(), List.of());
        }

        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        for (MethodDeclaration method : candidates) {
            String problem = validate(method);
            if (problem != null) {
                unresolved.add("TooltipContext API at line " + unit.getLineNumber(method.getStartPosition())
                        + " needs manual review: " + problem);
                continue;
            }

            SingleVariableDeclaration contextParameter =
                    (SingleVariableDeclaration) method.parameters().get(1);
            SuperMethodInvocation superCall = findSuperCall(method);
            rewrite.set(
                    contextParameter,
                    SingleVariableDeclaration.TYPE_PROPERTY,
                    unit.getAST().newSimpleType(unit.getAST().newSimpleName("Level")),
                    null
            );
            rewrite.set(
                    contextParameter,
                    SingleVariableDeclaration.NAME_PROPERTY,
                    unit.getAST().newSimpleName("level"),
                    null
            );
            rewrite.getListRewrite(superCall, SuperMethodInvocation.ARGUMENTS_PROPERTY)
                    .replace((org.eclipse.jdt.core.dom.ASTNode) superCall.arguments().get(1),
                            unit.getAST().newSimpleName("level"), null);
            ensureLevelImport(unit, rewrite);
            applied.add(ID + " at line " + unit.getLineNumber(method.getStartPosition())
                    + ": converted the unused Item.TooltipContext pass-through parameter to Forge 1.20.1 Level");
        }

        return new Result(applied, unresolved);
    }

    private static String validate(MethodDeclaration method) {
        if (method.getBody() == null || method.isConstructor()
                || method.parameters().size() != 4
                || method.getReturnType2() == null
                || !method.getReturnType2().toString().equals("void")
                || Modifier.isStatic(method.getModifiers())) {
            return "appendHoverText must be a concrete four-parameter instance method returning void";
        }

        List<?> parameters = method.parameters();
        if (!((SingleVariableDeclaration) parameters.get(0)).getType().toString().equals("ItemStack")
                || !((SingleVariableDeclaration) parameters.get(1)).getType().toString().equals("TooltipContext")
                || !((SingleVariableDeclaration) parameters.get(2)).getType().toString().equals("List<Component>")
                || !((SingleVariableDeclaration) parameters.get(3)).getType().toString().equals("TooltipFlag")) {
            return "the method must use the exact ItemStack, TooltipContext, List<Component>, TooltipFlag signature";
        }
        if (method.modifiers().stream().noneMatch(value ->
                value instanceof MarkerAnnotation annotation
                        && annotation.getTypeName().getFullyQualifiedName().equals("Override"))) {
            return "appendHoverText is not marked as an override";
        }
        if (hasLevelNameConflict(method)) {
            return "renaming the pass-through parameter to level would shadow an existing parameter, local, or unqualified field reference";
        }

        SuperMethodInvocation superCall = findSuperCall(method);
        if (superCall == null || superCall.arguments().size() != 4) {
            return "the body must contain exactly one super.appendHoverText call with all four original parameters";
        }

        for (int index = 0; index < parameters.size(); index++) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) parameters.get(index);
            Object argument = superCall.arguments().get(index);
            if (!(argument instanceof SimpleName name)
                    || !name.getIdentifier().equals(parameter.getName().getIdentifier())) {
                return "super.appendHoverText must pass each original parameter through in declaration order";
            }
        }

        String contextName = ((SingleVariableDeclaration) parameters.get(1)).getName().getIdentifier();
        int[] contextReferences = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals(contextName)) {
                    contextReferences[0]++;
                }
                return true;
            }
        });
        if (contextReferences[0] != 1) {
            return "TooltipContext is used outside the single verified super.appendHoverText pass-through";
        }

        int[] superCalls = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SuperMethodInvocation node) {
                if (node.getName().getIdentifier().equals("appendHoverText")) {
                    superCalls[0]++;
                }
                return true;
            }
        });
        if (superCalls[0] != 1) {
            return "the body contains additional or ambiguous super.appendHoverText calls";
        }
        return null;
    }

    private static boolean hasLevelNameConflict(MethodDeclaration method) {
        for (Object value : method.parameters()) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
            if (parameter != method.parameters().get(1)
                    && parameter.getName().getIdentifier().equals("level")) {
                return true;
            }
        }
        boolean[] conflict = {false};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("level")) {
                    return true;
                }
                if (node.getParent() instanceof org.eclipse.jdt.core.dom.FieldAccess fieldAccess
                        && fieldAccess.getName() == node
                        && fieldAccess.getExpression() instanceof org.eclipse.jdt.core.dom.ThisExpression) {
                    return true;
                }
                conflict[0] = true;
                return false;
            }
        });
        return conflict[0];
    }

    private static SuperMethodInvocation findSuperCall(MethodDeclaration method) {
        List<SuperMethodInvocation> calls = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SuperMethodInvocation node) {
                if (node.getName().getIdentifier().equals("appendHoverText")) {
                    calls.add(node);
                }
                return true;
            }
        });
        return calls.size() == 1 ? calls.getFirst() : null;
    }

    private static void ensureLevelImport(CompilationUnit unit, ASTRewrite rewrite) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals("net.minecraft.world.level.Level")) {
                return;
            }
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName("net.minecraft.world.level.Level"));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }
}
