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

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("BulwarkItem")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (owners.size() != 1) {
            return new Result(List.of(), List.of(
                    "TooltipContext API needs manual review: multiple BulwarkItem declarations were found."
            ));
        }

        List<MethodDeclaration> methods = new ArrayList<>();
        for (MethodDeclaration method : owners.getFirst().getMethods()) {
            if (method.getName().getIdentifier().equals("appendHoverText")) {
                methods.add(method);
            }
        }
        if (methods.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (methods.size() != 1) {
            return new Result(List.of(), List.of(
                    "TooltipContext API needs manual review: BulwarkItem has overloaded appendHoverText methods."
            ));
        }

        MethodDeclaration method = methods.getFirst();
        String problem = validate(method);
        if (problem != null) {
            return new Result(List.of(), List.of(
                    "TooltipContext API at line " + unit.getLineNumber(method.getStartPosition())
                            + " needs manual review: " + problem
            ));
        }

        SingleVariableDeclaration contextParameter =
                (SingleVariableDeclaration) method.parameters().get(1);
        String contextName = contextParameter.getName().getIdentifier();
        SuperMethodInvocation superCall = findSuperCall(method);
        String levelName = "level";

        rewrite.set(
                contextParameter,
                SingleVariableDeclaration.TYPE_PROPERTY,
                unit.getAST().newSimpleType(unit.getAST().newSimpleName("Level")),
                null
        );
        rewrite.set(
                contextParameter,
                SingleVariableDeclaration.NAME_PROPERTY,
                unit.getAST().newSimpleName(levelName),
                null
        );
        rewrite.getListRewrite(superCall, SuperMethodInvocation.ARGUMENTS_PROPERTY)
                .replace((org.eclipse.jdt.core.dom.ASTNode) superCall.arguments().get(1),
                        unit.getAST().newSimpleName(levelName), null);
        ensureLevelImport(unit, rewrite);

        return new Result(
                List.of(ID + " at line " + unit.getLineNumber(method.getStartPosition())
                        + ": converted the unused Item.TooltipContext override parameter to the Forge 1.20.1 Level parameter"),
                List.of()
        );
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
