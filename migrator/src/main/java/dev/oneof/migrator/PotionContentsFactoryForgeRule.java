package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class PotionContentsFactoryForgeRule {
    private static final String ID = "MC1211_FORGE1201_POTION_CONTENTS_FACTORY";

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

        String packageName = unit.getPackage() == null
                ? ""
                : unit.getPackage().getName().getFullyQualifiedName();
        if (!packageName.equals("net.hecco.subterrous.definition.item")) {
            return new Result(List.of(), List.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("RedriftBottleItem")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (owners.size() != 1) {
            return blocked("RedriftBottleItem declaration was not unique");
        }

        List<MethodInvocation> calls = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() instanceof SimpleName receiver
                        && receiver.getIdentifier().equals("PotionContents")
                        && node.getName().getIdentifier().equals("createItemStack")) {
                    calls.add(node);
                }
                return true;
            }
        });
        if (calls.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (calls.size() != 1 || calls.getFirst().arguments().size() != 2) {
            return blocked("only the verified two-argument PotionContents.createItemStack(Item, Potion) form is supported");
        }

        MethodInvocation source = calls.getFirst();
        boolean[] otherPotionContentsUse = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("PotionContents") || isInsideImport(node)) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (current == source) {
                        return true;
                    }
                }
                otherPotionContentsUse[0] = true;
                return false;
            }
        });
        if (otherPotionContentsUse[0]) {
            return blocked("PotionContents is referenced outside the verified createItemStack call");
        }

        AST ast = unit.getAST();
        ClassInstanceCreation newStack = ast.newClassInstanceCreation();
        newStack.setType(ast.newSimpleType(ast.newSimpleName("ItemStack")));
        newStack.arguments().add(ASTNode.copySubtree(ast, (ASTNode) source.arguments().get(0)));

        MethodInvocation replacement = ast.newMethodInvocation();
        replacement.setExpression(ast.newSimpleName("PotionUtils"));
        replacement.setName(ast.newSimpleName("setPotion"));
        replacement.arguments().add(newStack);
        replacement.arguments().add(ASTNode.copySubtree(ast, (ASTNode) source.arguments().get(1)));
        rewrite.replace(source, replacement, null);

        removeImport(unit, rewrite, "net.minecraft.world.item.alchemy.PotionContents");
        ensureImport(unit, rewrite, "net.minecraft.world.item.alchemy.PotionUtils");
        ensureImport(unit, rewrite, "net.minecraft.world.item.ItemStack");

        return new Result(
                List.of(ID + " at line " + unit.getLineNumber(source.getStartPosition())
                        + ": replaced PotionContents.createItemStack with the Forge 1.20.1 PotionUtils.setPotion API"),
                List.of()
        );
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String importName) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importName)) {
                return;
            }
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(importName));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String importName) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importName)) {
                imports.remove(declaration, null);
            }
        }
    }

    private static boolean isInsideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of("RedriftBottleItem potion compatibility needs manual review: " + reason));
    }
}
