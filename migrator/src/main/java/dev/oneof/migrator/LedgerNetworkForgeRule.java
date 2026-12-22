package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class LedgerNetworkForgeRule {
    private static final String SOURCE_IMPORT = "net.hecco.nexuslib.platform.NLServices";
    private static final String TARGET_IMPORT = "net.hecco.subterrous.network.STNetwork";
    private static final String ID = "MC1211_FORGE1201_LEDGER_NETWORK";

    record Result(List<String> appliedMappings, List<String> unresolvedApis, Set<String> resolvedImports) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            resolvedImports = Set.copyOf(resolvedImports);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of(), Set.of());
        }

        String packageName = unit.getPackage() == null
                ? ""
                : unit.getPackage().getName().getFullyQualifiedName();
        if (!packageName.equals("net.hecco.subterrous.definition.client.gui.screen.ledger")) {
            return new Result(List.of(), List.of(), Set.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("LedgerScreen")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of(), Set.of());
        }
        if (owners.size() != 1) {
            return blocked("LedgerScreen declaration was not unique");
        }

        List<MethodInvocation> candidates = new ArrayList<>();
        List<MethodInvocation> invalid = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() == null
                        || !node.getExpression().toString().equals("NLServices.NETWORK")) {
                    return true;
                }
                if (node.getName().getIdentifier().equals("sendToServer")
                        && node.arguments().size() == 1) {
                    candidates.add(node);
                } else {
                    invalid.add(node);
                }
                return true;
            }
        });

        if (!invalid.isEmpty()) {
            return blocked("NLServices.NETWORK has calls outside the verified one-argument sendToServer API");
        }
        if (candidates.isEmpty()) {
            return new Result(List.of(), List.of(), Set.of());
        }

        Set<ASTNode> handled = new HashSet<>(candidates);
        boolean[] otherNLServicesUse = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("NLServices") || isInsideImport(node)) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (current instanceof MethodInvocation invocation && handled.contains(invocation)) {
                        return true;
                    }
                }
                otherNLServicesUse[0] = true;
                return false;
            }
        });
        if (otherNLServicesUse[0]) {
            return blocked("NLServices is used outside the verified LedgerScreen network send calls");
        }

        AST ast = unit.getAST();
        for (MethodInvocation invocation : candidates) {
            rewrite.set(
                    invocation,
                    MethodInvocation.EXPRESSION_PROPERTY,
                    ast.newSimpleName("STNetwork"),
                    null
            );
        }
        removeImport(unit, rewrite, SOURCE_IMPORT);
        ensureImport(unit, rewrite, TARGET_IMPORT);

        return new Result(
                List.of(ID + ": replaced " + candidates.size()
                        + " NLServices.NETWORK.sendToServer calls with the local Forge STNetwork channel"),
                List.of(),
                Set.of(SOURCE_IMPORT)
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
        return new Result(List.of(), List.of("Ledger network compatibility needs manual review: " + reason), Set.of());
    }
}
