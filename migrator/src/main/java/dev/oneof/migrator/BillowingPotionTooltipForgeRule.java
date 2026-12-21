package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class BillowingPotionTooltipForgeRule {
    private static final String ID = "MC1211_FORGE1201_BILLOWING_POTION_TOOLTIP";

    record Result(
            List<String> appliedMappings,
            List<String> unresolvedApis,
            Set<MethodInvocation> handledDataComponentCalls
    ) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            handledDataComponentCalls = Set.copyOf(handledDataComponentCalls);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of(), Set.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("BillowingPotionItem")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of(), Set.of());
        }
        if (owners.size() != 1) {
            return blocker("multiple BillowingPotionItem declarations were found");
        }

        List<MethodDeclaration> tooltipMethods = new ArrayList<>();
        List<MethodDeclaration> nameMethods = new ArrayList<>();
        for (MethodDeclaration method : owners.getFirst().getMethods()) {
            if (method.getName().getIdentifier().equals("appendHoverText")) {
                tooltipMethods.add(method);
            } else if (method.getName().getIdentifier().equals("getName")) {
                nameMethods.add(method);
            }
        }
        if (tooltipMethods.size() != 1 || nameMethods.size() != 1) {
            return blocker("the class must contain exactly one appendHoverText and one getName method");
        }

        MethodDeclaration tooltipMethod = tooltipMethods.getFirst();
        MethodDeclaration nameMethod = nameMethods.getFirst();
        String problem = validateTooltipMethod(tooltipMethod);
        if (problem != null) {
            return blocker(problem);
        }
        MethodInvocation potionName = findPotionNameInvocation(nameMethod);
        if (potionName == null || potionName.arguments().size() != 2) {
            return blocker("getName must contain one two-argument Potion.getName call");
        }
        Set<MethodInvocation> handledDataComponentCalls =
                findPotionContentsAccessCalls(tooltipMethod, nameMethod);
        if (handledDataComponentCalls.size() != 2) {
            return blocker("expected exactly two proven ItemStack POTION_CONTENTS lookups across appendHoverText and getName");
        }

        String potionExpression = potionName.arguments().get(0).toString();
        if (!potionExpression.contains("getOrDefault")
                || !potionExpression.contains("DataComponents.POTION_CONTENTS")
                || !potionExpression.contains("PotionContents.EMPTY")
                || countPotionNameInvocations(nameMethod) != 1) {
            return blocker("getName does not use the exact single POTION_CONTENTS lookup");
        }

        AST ast = unit.getAST();
        SingleVariableDeclaration contextParameter =
                (SingleVariableDeclaration) tooltipMethod.parameters().get(1);
        rewrite.set(
                contextParameter,
                SingleVariableDeclaration.TYPE_PROPERTY,
                ast.newSimpleType(ast.newSimpleName("Level")),
                null
        );
        rewrite.set(
                contextParameter,
                SingleVariableDeclaration.NAME_PROPERTY,
                ast.newSimpleName("level"),
                null
        );

        boolean alreadyOverride = tooltipMethod.modifiers().stream().anyMatch(value ->
                value instanceof MarkerAnnotation annotation
                        && annotation.getTypeName().getFullyQualifiedName().equals("Override"));
        if (!alreadyOverride) {
            MarkerAnnotation override = ast.newMarkerAnnotation();
            override.setTypeName(ast.newSimpleName("Override"));
            rewrite.getListRewrite(tooltipMethod, MethodDeclaration.MODIFIERS2_PROPERTY)
                    .insertFirst(override, null);
        }

        Block body = ast.newBlock();
        MethodInvocation requireNonNull = ast.newMethodInvocation();
        requireNonNull.setExpression(ast.newSimpleName("Objects"));
        requireNonNull.setName(ast.newSimpleName("requireNonNull"));
        requireNonNull.arguments().add(ast.newSimpleName("tooltipComponents"));
        body.statements().add(ast.newExpressionStatement(requireNonNull));

        MethodInvocation addPotionTooltip = ast.newMethodInvocation();
        addPotionTooltip.setExpression(ast.newSimpleName("PotionUtils"));
        addPotionTooltip.setName(ast.newSimpleName("addPotionTooltip"));
        addPotionTooltip.arguments().add(ast.newSimpleName("stack"));
        addPotionTooltip.arguments().add(ast.newSimpleName("tooltipComponents"));
        addPotionTooltip.arguments().add(ast.newNumberLiteral("0.5F"));
        body.statements().add(ast.newExpressionStatement(addPotionTooltip));
        rewrite.set(tooltipMethod, MethodDeclaration.BODY_PROPERTY, body, null);

        MethodInvocation getPotion = ast.newMethodInvocation();
        getPotion.setExpression(ast.newSimpleName("PotionUtils"));
        getPotion.setName(ast.newSimpleName("getPotion"));
        getPotion.arguments().add(ast.newSimpleName("stack"));
        rewrite.getListRewrite(potionName, MethodInvocation.ARGUMENTS_PROPERTY)
                .replace((Expression) potionName.arguments().get(0), getPotion, null);

        removeImport(unit, rewrite, "net.minecraft.core.component.DataComponents");
        removeImport(unit, rewrite, "net.minecraft.world.item.alchemy.PotionContents");
        ensureImport(unit, rewrite, "net.minecraft.world.item.alchemy.PotionUtils");
        ensureImport(unit, rewrite, "net.minecraft.world.level.Level");

        return new Result(
                List.of(ID + ": converted PotionContents tooltip/name access to the Forge 1.20.1 PotionUtils API"),
                List.of(),
                handledDataComponentCalls
        );
    }

    private static Set<MethodInvocation> findPotionContentsAccessCalls(
            MethodDeclaration tooltipMethod,
            MethodDeclaration nameMethod
    ) {
        Set<MethodInvocation> calls = new java.util.LinkedHashSet<>();
        for (MethodDeclaration method : List.of(tooltipMethod, nameMethod)) {
            method.getBody().accept(new ASTVisitor() {
                @Override
                public boolean visit(MethodInvocation node) {
                    if (node.getName().getIdentifier().equals("getOrDefault")
                            && node.getExpression() instanceof SimpleName receiver
                            && receiver.getIdentifier().equals("stack")
                            && node.arguments().size() == 2
                            && node.arguments().get(0).toString().equals("DataComponents.POTION_CONTENTS")
                            && node.arguments().get(1).toString().equals("PotionContents.EMPTY")) {
                        calls.add(node);
                    }
                    return true;
                }
            });
        }
        return Set.copyOf(calls);
    }

    private static String validateTooltipMethod(MethodDeclaration method) {
        if (method.getBody() == null || method.parameters().size() != 4
                || !((SingleVariableDeclaration) method.parameters().get(0)).getType().toString().equals("ItemStack")
                || !((SingleVariableDeclaration) method.parameters().get(1)).getType().toString().equals("Item.TooltipContext")
                || !((SingleVariableDeclaration) method.parameters().get(2)).getType().toString().equals("List<Component>")
                || !((SingleVariableDeclaration) method.parameters().get(3)).getType().toString().equals("TooltipFlag")
                || method.getBody().statements().size() != 3) {
            return "appendHoverText must use the exact ItemStack, Item.TooltipContext, List<Component>, TooltipFlag signature and three-statement PotionContents body";
        }

        Statement first = (Statement) method.getBody().statements().get(0);
        Statement second = (Statement) method.getBody().statements().get(1);
        Statement third = (Statement) method.getBody().statements().get(2);
        if (!(first instanceof VariableDeclarationStatement declaration)
                || !declaration.getType().toString().equals("PotionContents")
                || declaration.fragments().size() != 1
                || !(((VariableDeclarationFragment) declaration.fragments().get(0))
                        .getName().getIdentifier().equals("potioncontents"))
                || !(second instanceof ExpressionStatement requireStatement)
                || !(requireStatement.getExpression() instanceof MethodInvocation require)
                || !require.getName().getIdentifier().equals("requireNonNull")
                || require.arguments().size() != 1
                || !require.arguments().get(0).toString().equals("tooltipComponents")
                || !(third instanceof ExpressionStatement tooltipStatement)
                || !(tooltipStatement.getExpression() instanceof MethodInvocation invocation)
                || !invocation.getName().getIdentifier().equals("addPotionTooltip")
                || invocation.arguments().size() != 3
                || !invocation.getExpression().toString().equals("potioncontents")
                || !invocation.arguments().get(0).toString().equals("tooltipComponents::add")
                || !invocation.arguments().get(1).toString().equals("0.5F")
                || !invocation.arguments().get(2).toString().equals("context.tickRate()")) {
            return "appendHoverText does not match the verified PotionContents tooltip implementation";
        }
        return null;
    }

    private static MethodInvocation findPotionNameInvocation(MethodDeclaration method) {
        List<MethodInvocation> matches = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("getName")
                        && node.getExpression() instanceof SimpleName name
                        && name.getIdentifier().equals("Potion")) {
                    matches.add(node);
                }
                return true;
            }
        });
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static int countPotionNameInvocations(MethodDeclaration method) {
        int[] count = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("getName")
                        && node.getExpression() instanceof SimpleName name
                        && name.getIdentifier().equals("Potion")) {
                    count[0]++;
                }
                return true;
            }
        });
        return count[0];
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                rewrite.remove(declaration, null);
            }
        }
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                return;
            }
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static Result blocker(String reason) {
        return new Result(List.of(), List.of(
                "BillowingPotionItem PotionContents API needs manual review: " + reason
        ), Set.of());
    }
}
