package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class NetworkEntrypointForgeRule {
    private static final String ENTRYPOINT = "SubterrousNeoforge";
    private static final String REGISTRATION_METHOD = "payloadHandlersSetup";
    private static final String SOURCE_REGISTRATION_EVENT =
            "net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent";

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || unit.getPackage() == null
                || !unit.getPackage().getName().getFullyQualifiedName().equals("net.hecco.subterrous")) {
            return new Result(List.of(), List.of());
        }

        TypeDeclaration owner = null;
        for (Object value : unit.types()) {
            if (value instanceof TypeDeclaration type
                    && type.getName().getIdentifier().equals(ENTRYPOINT)) {
                if (owner != null) {
                    return blocked("SubterrousNeoforge declaration is not unique");
                }
                owner = type;
            }
        }
        if (owner == null) {
            return new Result(List.of(), List.of());
        }

        List<MethodDeclaration> registrationMethods = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof MethodDeclaration method
                    && method.getName().getIdentifier().equals(REGISTRATION_METHOD)) {
                registrationMethods.add(method);
            }
        }
        if (registrationMethods.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (registrationMethods.size() != 1
                || registrationMethods.getFirst().parameters().size() != 1
                || !registrationMethods.getFirst().parameters().get(0).toString().contains("RegisterPayloadHandlersEvent")) {
            return blocked("payloadHandlersSetup signature is not the recognized NeoForge payload registration shape");
        }

        MethodDeclaration targetConstructor = null;
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof MethodDeclaration method && method.isConstructor()) {
                boolean registersPayloads = containsPayloadRegistrationListener(method);
                if (registersPayloads) {
                    if (targetConstructor != null) {
                        return blocked("more than one constructor registers payloadHandlersSetup");
                    }
                    targetConstructor = method;
                }
            }
        }
        if (targetConstructor == null) {
            return blocked("no constructor listener reference to payloadHandlersSetup was found");
        }

        AST ast = unit.getAST();
        MethodInvocation replacementCall = ast.newMethodInvocation();
        replacementCall.setExpression(ast.newSimpleName("STNetwork"));
        replacementCall.setName(ast.newSimpleName("registerMessages"));
        ExpressionStatement replacementStatement = ast.newExpressionStatement(replacementCall);

        boolean[] replaced = {false};
        targetConstructor.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (replaced[0] || !node.getName().getIdentifier().equals("addListener")
                        || node.arguments().size() != 1
                        || !node.arguments().get(0).toString().contains("payloadHandlersSetup")) {
                    return true;
                }
                ASTNode parent = node.getParent();
                if (!(parent instanceof ExpressionStatement statement)) {
                    return true;
                }
                rewrite.replace(statement, ASTNode.copySubtree(ast, replacementStatement), null);
                replaced[0] = true;
                return false;
            }
        });
        if (!replaced[0]) {
            return blocked("could not replace the payloadHandlersSetup event-bus listener");
        }

        rewrite.getListRewrite(owner, TypeDeclaration.BODY_DECLARATIONS_PROPERTY)
                .remove(registrationMethods.getFirst(), null);
        removeImport(unit, rewrite, SOURCE_REGISTRATION_EVENT);
        removeImport(unit, rewrite, "net.neoforged.neoforge.network.registration.PayloadRegistrar");
        removeImport(unit, rewrite, "net.neoforged.neoforge.network.handling.DirectionalPayloadHandler");
        ensureImport(unit, rewrite, "net.hecco.subterrous.network.STNetwork");

        return new Result(List.of(
                NetworkForgeSupport.MAPPING_PREFIX
                        + "_REGISTRATION: replaced the NeoForge payload registrar lifecycle hook with one Forge SimpleChannel registration"
        ), List.of());
    }

    private static boolean containsPayloadRegistrationListener(MethodDeclaration method) {
        if (method.getBody() == null) {
            return false;
        }
        boolean[] found = {false};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("addListener")
                        && node.arguments().size() == 1
                        && node.arguments().get(0).toString().contains("payloadHandlersSetup")) {
                    found[0] = true;
                    return false;
                }
                return !found[0];
            }
        });
        return found[0];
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
        return new Result(List.of(), List.of("SimpleChannel registration needs manual review: " + reason));
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
