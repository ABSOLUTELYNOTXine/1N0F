package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionMethodReference;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class BillowingPotionItemForgeRule {
    private static final String ID = "MC1211_FORGE1201_BILLOWING_POTION_ITEM";

    record Result(
            List<String> appliedMappings,
            List<String> unresolvedApis,
            Set<Integer> handledComponentAccessPositions
    ) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            handledComponentAccessPositions = Set.copyOf(handledComponentAccessPositions);
        }

        Result(List<String> appliedMappings, List<String> unresolvedApis) {
            this(appliedMappings, unresolvedApis, Set.of());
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
                if (node.getName().getIdentifier().equals("BillowingPotionItem")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (owners.size() != 1) {
            return blocked("multiple BillowingPotionItem declarations were found");
        }

        TypeDeclaration owner = owners.getFirst();
        MethodDeclaration tooltip = findMethod(owner, "appendHoverText");
        MethodDeclaration name = findMethod(owner, "getName");
        if (tooltip == null || name == null) {
            return blocked("the expected appendHoverText and getName methods were not both found");
        }

        String problem = validateTooltip(tooltip);
        if (problem == null) {
            problem = validateName(name);
        }
        if (problem == null) {
            problem = validateOnlySupportedComponentUses(unit, tooltip, name);
        }
        if (problem != null) {
            return blocked(problem);
        }

        SingleVariableDeclaration stackParameter =
                (SingleVariableDeclaration) tooltip.parameters().get(0);
        SingleVariableDeclaration contextParameter =
                (SingleVariableDeclaration) tooltip.parameters().get(1);
        SingleVariableDeclaration listParameter =
                (SingleVariableDeclaration) tooltip.parameters().get(2);
        String stackName = stackParameter.getName().getIdentifier();
        String contextName = contextParameter.getName().getIdentifier();
        String listName = listParameter.getName().getIdentifier();

        VariableDeclarationStatement componentLocal = findPotionContentsLocal(tooltip);
        MethodInvocation tooltipCall = findMethodCall(tooltip, "addPotionTooltip");
        MethodInvocation potionNameCall = findPotionNameCall(name);
        MethodInvocation potionAccessor = findPotionAccessor(name);
        if (componentLocal == null || tooltipCall == null || potionNameCall == null || potionAccessor == null) {
            return blocked("the potion contents expressions do not match the verified 1.21.1 form");
        }

        AST ast = unit.getAST();
        MethodInvocation targetTooltipCall = ast.newMethodInvocation();
        targetTooltipCall.setExpression(ast.newSimpleName("PotionUtils"));
        targetTooltipCall.setName(ast.newSimpleName("addPotionTooltip"));
        targetTooltipCall.arguments().add(ast.newSimpleName(stackName));
        targetTooltipCall.arguments().add(ast.newSimpleName(listName));
        targetTooltipCall.arguments().add(ast.newNumberLiteral("0.5F"));

        MethodInvocation targetPotionGetter = ast.newMethodInvocation();
        targetPotionGetter.setExpression(ast.newSimpleName("PotionUtils"));
        targetPotionGetter.setName(ast.newSimpleName("getPotion"));
        targetPotionGetter.arguments().add(ast.newSimpleName(
                ((SingleVariableDeclaration) name.parameters().getFirst()).getName().getIdentifier()));

        MethodInvocation targetPotionNameCall = ast.newMethodInvocation();
        targetPotionNameCall.setExpression(targetPotionGetter);
        targetPotionNameCall.setName(ast.newSimpleName("getName"));
        org.eclipse.jdt.core.dom.StringLiteral emptyPrefix = ast.newStringLiteral();
        emptyPrefix.setLiteralValue("");
        targetPotionNameCall.arguments().add(emptyPrefix);

        rewrite.replace(tooltipCall, targetTooltipCall, null);
        rewrite.remove(componentLocal, null);
        rewrite.replace(potionNameCall, targetPotionNameCall, null);
        MethodInvocation tooltipComponentLookup =
                (MethodInvocation) ((VariableDeclarationFragment) componentLocal.fragments().getFirst())
                        .getInitializer();
        MethodInvocation nameComponentLookup = (MethodInvocation)
                ((ParenthesizedExpression) potionAccessor.getExpression()).getExpression();
        Set<Integer> handledComponentAccessPositions = Set.of(
                tooltipComponentLookup.getStartPosition(),
                nameComponentLookup.getStartPosition()
        );
        rewrite.set(
                contextParameter,
                SingleVariableDeclaration.TYPE_PROPERTY,
                ast.newSimpleType(ast.newSimpleName("Level")),
                null
        );
        ensureImport(unit, rewrite, "net.minecraft.world.item.alchemy.PotionUtils");
        ensureImport(unit, rewrite, "net.minecraft.world.level.Level");
        removeImport(unit, rewrite, "net.minecraft.core.component.DataComponents");
        removeImport(unit, rewrite, "net.minecraft.world.item.alchemy.PotionContents");
        removeImport(unit, rewrite, "net.minecraft.world.item.alchemy.Potion");

        return new Result(
                List.of(ID + " at line " + unit.getLineNumber(tooltip.getStartPosition())
                        + ": converted potion tooltip and potion lookup to the Forge 1.20.1 PotionUtils API"),
                List.of(),
                handledComponentAccessPositions
        );
    }

    private static String validateTooltip(MethodDeclaration method) {
        if (method.getBody() == null || method.parameters().size() != 4
                || method.getReturnType2() == null || !method.getReturnType2().toString().equals("void")) {
            return "appendHoverText must be a concrete four-parameter void method";
        }
        List<?> parameters = method.parameters();
        if (!((SingleVariableDeclaration) parameters.get(0)).getType().toString().equals("ItemStack")
                || !((SingleVariableDeclaration) parameters.get(1)).getType().toString().equals("Item.TooltipContext")
                || !((SingleVariableDeclaration) parameters.get(2)).getType().toString().equals("List<Component>")
                || !((SingleVariableDeclaration) parameters.get(3)).getType().toString().equals("TooltipFlag")) {
            return "appendHoverText does not have the exact ItemStack, Item.TooltipContext, List<Component>, TooltipFlag signature";
        }
        if (findMethodCall(method, "addPotionTooltip") == null
                || findPotionContentsLocal(method) == null) {
            return "appendHoverText does not use the supported PotionContents local and addPotionTooltip call";
        }
        if (countMethodCalls(method, "addPotionTooltip") != 1) {
            return "appendHoverText contains additional or ambiguous potion tooltip calls";
        }

        String contextName = ((SingleVariableDeclaration) parameters.get(1)).getName().getIdentifier();
        String listName = ((SingleVariableDeclaration) parameters.get(2)).getName().getIdentifier();
        String stackName = ((SingleVariableDeclaration) parameters.get(0)).getName().getIdentifier();
        MethodInvocation call = findMethodCall(method, "addPotionTooltip");
        if (!call.getExpression().toString().equals("potioncontents")
                || call.arguments().size() != 3
                || !call.arguments().get(1).toString().equals("0.5F")
                && !call.arguments().get(1).toString().equals("0.5f")
                || !call.arguments().get(2).toString().equals(contextName + ".tickRate()")) {
            return "addPotionTooltip must use the verified potioncontents, 0.5F, and context.tickRate() arguments";
        }
        if (!(call.arguments().get(0) instanceof ExpressionMethodReference reference)
                || !reference.getExpression().toString().equals(listName)
                || !reference.getName().getIdentifier().equals("add")) {
            return "addPotionTooltip must use the list's add method reference";
        }
        VariableDeclarationStatement local = findPotionContentsLocal(method);
        if (local.fragments().size() != 1) {
            return "the PotionContents local declaration must contain exactly one variable";
        }
        VariableDeclarationFragment fragment = (VariableDeclarationFragment) local.fragments().getFirst();
        if (!fragment.getName().getIdentifier().equals("potioncontents")
                || !local.getType().toString().equals("PotionContents")
                || !(fragment.getInitializer() instanceof MethodInvocation componentLookup)
                || !isPotionComponentLookup(componentLookup, stackName)) {
            return "the PotionContents local initializer is not the exact supported ItemStack component lookup";
        }
        int[] contextUses = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals(contextName)) {
                    contextUses[0]++;
                }
                return true;
            }
        });
        if (contextUses[0] != 1) {
            return "TooltipContext is used outside the single supported tickRate() argument";
        }
        int[] localUses = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals("potioncontents")) {
                    localUses[0]++;
                }
                return true;
            }
        });
        if (localUses[0] != 2) {
            return "the PotionContents local is used outside its declaration and tooltip call";
        }
        return null;
    }

    private static String validateName(MethodDeclaration method) {
        if (method.getBody() == null || method.parameters().size() != 1
                || !((SingleVariableDeclaration) method.parameters().getFirst()).getType().toString().equals("ItemStack")) {
            return "getName must be a concrete single-ItemStack method";
        }
        MethodInvocation potionNameCall = findPotionNameCall(method);
        MethodInvocation potionAccessor = findPotionAccessor(method);
        String stackName = ((SingleVariableDeclaration) method.parameters().getFirst()).getName().getIdentifier();
        if (potionNameCall == null || potionAccessor == null || countMethodCalls(method, "potion") != 1
                || !(potionAccessor.getExpression() instanceof ParenthesizedExpression parenthesized)
                || !(parenthesized.getExpression() instanceof MethodInvocation componentLookup)
                || !isPotionComponentLookup(componentLookup, stackName)) {
            return "getName must contain exactly one PotionContents.potion() lookup";
        }
        if (potionNameCall.arguments().size() != 2
                || !potionNameCall.arguments().get(1).toString().equals("\"\"")
                || !potionNameCall.getExpression().toString().equals("Potion")) {
            return "getName must call the verified Potion.getName(PotionContents.potion(), empty prefix) form";
        }
        return null;
    }

    private static String validateOnlySupportedComponentUses(
            CompilationUnit unit,
            MethodDeclaration tooltip,
            MethodDeclaration name
    ) {
        boolean[] unsupported = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                String identifier = node.getIdentifier();
                if (!identifier.equals("DataComponents") && !identifier.equals("PotionContents")) {
                    return true;
                }
                if (isInImport(node)) {
                    return true;
                }
                boolean inSupportedMethod = isWithin(node, tooltip) || isWithin(node, name);
                if (!inSupportedMethod) {
                    unsupported[0] = true;
                }
                return true;
            }
        });
        return unsupported[0]
                ? "DataComponents or PotionContents is also used outside the supported tooltip and name methods"
                : null;
    }

    private static boolean isInImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) return true;
        }
        return false;
    }

    private static boolean isWithin(ASTNode node, ASTNode ancestor) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current == ancestor) return true;
        }
        return false;
    }

    private static VariableDeclarationStatement findPotionContentsLocal(MethodDeclaration method) {
        List<VariableDeclarationStatement> matches = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(VariableDeclarationStatement node) {
                if (node.getType().toString().equals("PotionContents")) {
                    matches.add(node);
                }
                return true;
            }
        });
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static boolean isPotionComponentLookup(MethodInvocation invocation, String stackName) {
        return invocation.getName().getIdentifier().equals("getOrDefault")
                && invocation.getExpression() instanceof SimpleName receiver
                && receiver.getIdentifier().equals(stackName)
                && invocation.arguments().size() == 2
                && invocation.arguments().get(0).toString().equals("DataComponents.POTION_CONTENTS")
                && invocation.arguments().get(1).toString().equals("PotionContents.EMPTY");
    }

    private static MethodInvocation findPotionNameCall(MethodDeclaration method) {
        List<MethodInvocation> matches = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("getName")
                        && node.getExpression() instanceof SimpleName receiver
                        && receiver.getIdentifier().equals("Potion")
                        && node.arguments().size() == 2
                        && node.arguments().getFirst() instanceof MethodInvocation potion
                        && potion.getName().getIdentifier().equals("potion")) {
                    matches.add(node);
                }
                return true;
            }
        });
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static MethodInvocation findPotionAccessor(MethodDeclaration method) {
        List<MethodInvocation> matches = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("potion")
                        && node.arguments().isEmpty()
                        && node.getExpression() instanceof ParenthesizedExpression) {
                    matches.add(node);
                }
                return true;
            }
        });
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static MethodDeclaration findMethod(TypeDeclaration owner, String name) {
        List<MethodDeclaration> matches = new ArrayList<>();
        for (MethodDeclaration method : owner.getMethods()) {
            if (method.getName().getIdentifier().equals(name)) {
                matches.add(method);
            }
        }
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static MethodInvocation findMethodCall(MethodDeclaration method, String name) {
        List<MethodInvocation> matches = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals(name)) matches.add(node);
                return true;
            }
        });
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private static int countMethodCalls(MethodDeclaration method, String name) {
        int[] count = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals(name)) count[0]++;
                return true;
            }
        });
        return count[0];
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of("BillowingPotionItem compatibility needs manual review: " + reason));
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && declaration.getName().getFullyQualifiedName().equals(name)) return;
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && declaration.getName().getFullyQualifiedName().equals(name)) {
                imports.remove(declaration, null);
            }
        }
    }
}
