package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.AnonymousClassDeclaration;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class NetworkPayloadRule {
    private static final String PAYLOAD_REGISTRAR =
            "net.neoforged.neoforge.network.registration.PayloadRegistrar";
    private static final String REGISTER_EVENT =
            "net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent";
    private static final String REGISTRATION_PACKAGE =
            "net.neoforged.neoforge.network.registration";
    private static final String EVENT_PACKAGE =
            "net.neoforged.neoforge.network.event";
    private static final Set<String> REGISTRATION_METHODS = Set.of(
            "playToClient",
            "playToServer",
            "playBidirectional",
            "configurationToClient",
            "configurationToServer",
            "configurationBidirectional",
            "commonToClient",
            "commonToServer",
            "commonBidirectional"
    );

    Result apply(CompilationUnit unit, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of());
        }

        boolean registrarImported = hasImportOrWildcard(unit, PAYLOAD_REGISTRAR, REGISTRATION_PACKAGE);
        boolean eventImported = hasImportOrWildcard(unit, REGISTER_EVENT, EVENT_PACKAGE)
                || unit.toString().contains(REGISTER_EVENT);
        if (!registrarImported && !eventImported) {
            return new Result(List.of());
        }

        List<String> unresolved = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                String method = node.getName().getIdentifier();
                if (!REGISTRATION_METHODS.contains(method)
                        || !isPayloadRegistrarCall(node, registrarImported, unit)) {
                    return true;
                }

                List<?> arguments = node.arguments();
                if (arguments.size() != 3) {
                    addUnique(unresolved, "NeoForge payload registration at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + " uses " + method + " with " + arguments.size()
                            + " arguments; the SimpleChannel adapter requires reviewed payload type, codec and handler inputs");
                    return true;
                }

                String registrarChain = node.getExpression() == null
                        ? ""
                        : node.getExpression().toString();
                String handlerThread = handlerThread(registrarChain);
                String registrarOptions = registrarOptions(registrarChain);
                addUnique(unresolved, "NeoForge payload registration at line "
                        + unit.getLineNumber(node.getStartPosition())
                        + ": route=" + route(method)
                        + ", payloadType=" + argument(arguments, 0)
                        + ", codec=" + argument(arguments, 1)
                        + ", handler=" + argument(arguments, 2)
                        + ", handlerThread=" + handlerThread
                        + ", registrarOptions=" + registrarOptions
                        + ". Forge 1.20.1 requires an explicit SimpleChannel message ID, FriendlyByteBuf encoder/decoder, NetworkDirection, protocol-version policy and handler-thread adapter; StreamCodec cannot be renamed into that API.");
                return true;
            }
        });
        return new Result(unresolved);
    }

    private static boolean isPayloadRegistrarCall(
            MethodInvocation invocation,
            boolean registrarImported,
            CompilationUnit unit
    ) {
        Expression receiver = invocation.getExpression();
        if (receiverContainsRegistrar(receiver)) {
            return true;
        }
        if (!registrarImported || receiver == null) {
            return false;
        }
        while (receiver instanceof ParenthesizedExpression parenthesized) {
            receiver = parenthesized.getExpression();
        }
        if (receiver instanceof SimpleName name) {
            return isPayloadRegistrarVariable(name.getIdentifier(), invocation, unit);
        }
        if (receiver instanceof FieldAccess fieldAccess
                && fieldAccess.getExpression() instanceof ThisExpression) {
            TypeDeclaration owner = enclosingType(invocation);
            return owner != null && isPayloadRegistrarField(
                    owner, fieldAccess.getName().getIdentifier(), unit);
        }
        return false;
    }

    private static boolean isPayloadRegistrarVariable(
            String name,
            ASTNode invocation,
            CompilationUnit unit
    ) {
        MethodDeclaration method = enclosingMethod(invocation);
        if (method != null) {
            for (Object value : method.parameters()) {
                SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
                if (parameter.getName().getIdentifier().equals(name)) {
                    return isPayloadRegistrarType(parameter.getType(), unit);
                }
            }
            if (method.getBody() != null) {
                boolean[] found = {false};
                boolean[] matches = {false};
                method.getBody().accept(new ASTVisitor() {
                    @Override
                    public boolean visit(TypeDeclaration node) {
                        return false;
                    }

                    @Override
                    public boolean visit(AnonymousClassDeclaration node) {
                        return false;
                    }

                    @Override
                    public boolean visit(VariableDeclarationFragment node) {
                        if (node.getName().getIdentifier().equals(name)
                                && node.getStartPosition() < invocation.getStartPosition()) {
                            found[0] = true;
                            ASTNode parent = node.getParent();
                            Type declaredType = parent instanceof VariableDeclarationStatement statement
                                    ? statement.getType()
                                    : parent instanceof VariableDeclarationExpression expression
                                    ? expression.getType()
                                    : null;
                            matches[0] = declaredType != null && !declaredType.toString().equals("var")
                                    ? isPayloadRegistrarType(declaredType, unit)
                                    : receiverContainsRegistrar(node.getInitializer());
                            return false;
                        }
                        return !found[0];
                    }

                    @Override
                    public boolean visit(SingleVariableDeclaration node) {
                        if (node.getName().getIdentifier().equals(name)
                                && node.getStartPosition() < invocation.getStartPosition()) {
                            found[0] = true;
                            matches[0] = isPayloadRegistrarType(node.getType(), unit);
                            return false;
                        }
                        return !found[0];
                    }
                });
                if (found[0]) {
                    return matches[0];
                }
            }
        }
        TypeDeclaration owner = enclosingType(invocation);
        return owner != null && isPayloadRegistrarField(owner, name, unit);
    }

    private static boolean isPayloadRegistrarField(
            TypeDeclaration type,
            String name,
            CompilationUnit unit
    ) {
        for (Object value : type.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field)) {
                continue;
            }
            for (Object fragmentValue : field.fragments()) {
                VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                if (fragment.getName().getIdentifier().equals(name)) {
                    return isPayloadRegistrarType(field.getType(), unit);
                }
            }
        }
        return false;
    }

    private static boolean isPayloadRegistrarType(Type type, CompilationUnit unit) {
        String name = type.toString();
        return name.equals(PAYLOAD_REGISTRAR)
                || name.equals("PayloadRegistrar")
                && hasImportOrWildcard(unit, PAYLOAD_REGISTRAR, REGISTRATION_PACKAGE);
    }

    private static MethodDeclaration enclosingMethod(ASTNode node) {
        for (ASTNode current = node.getParent(); current != null; current = current.getParent()) {
            if (current instanceof MethodDeclaration method) {
                return method;
            }
        }
        return null;
    }

    private static TypeDeclaration enclosingType(ASTNode node) {
        for (ASTNode current = node.getParent(); current != null; current = current.getParent()) {
            if (current instanceof AnonymousClassDeclaration) {
                return null;
            }
            if (current instanceof TypeDeclaration type) {
                return type;
            }
        }
        return null;
    }

    private static boolean receiverContainsRegistrar(Expression expression) {
        while (expression instanceof ParenthesizedExpression parenthesized) {
            expression = parenthesized.getExpression();
        }
        if (!(expression instanceof MethodInvocation invocation)) {
            return false;
        }
        String name = invocation.getName().getIdentifier();
        if (name.equals("registrar")) {
            return true;
        }
        if (name.equals("optional") || name.equals("versioned") || name.equals("executesOn")) {
            return receiverContainsRegistrar(invocation.getExpression());
        }
        return false;
    }

    private static String route(String method) {
        return switch (method) {
            case "playToClient" -> "PLAY_CLIENTBOUND";
            case "playToServer" -> "PLAY_SERVERBOUND";
            case "playBidirectional" -> "PLAY_BIDIRECTIONAL";
            case "configurationToClient" -> "CONFIGURATION_CLIENTBOUND";
            case "configurationToServer" -> "CONFIGURATION_SERVERBOUND";
            case "configurationBidirectional" -> "CONFIGURATION_BIDIRECTIONAL";
            case "commonToClient" -> "ALL_PHASES_CLIENTBOUND";
            case "commonToServer" -> "ALL_PHASES_SERVERBOUND";
            case "commonBidirectional" -> "ALL_PHASES_BIDIRECTIONAL";
            default -> throw new IllegalArgumentException("Unsupported payload registration method: " + method);
        };
    }

    private static String handlerThread(String registrarChain) {
        int start = registrarChain.lastIndexOf(".executesOn(");
        if (start < 0) {
            return "MAIN (PayloadRegistrar default)";
        }
        int argumentStart = start + ".executesOn(".length();
        int argumentEnd = registrarChain.indexOf(')', argumentStart);
        if (argumentEnd < 0) {
            return "custom executesOn expression";
        }
        return registrarChain.substring(argumentStart, argumentEnd).strip();
    }

    private static String registrarOptions(String registrarChain) {
        List<String> options = new ArrayList<>();
        if (registrarChain.contains(".optional()")) {
            options.add("optional");
        }
        if (registrarChain.contains(".versioned(")) {
            options.add("versioned");
        }
        return options.isEmpty() ? "required, registrar version inherited" : String.join(", ", options);
    }

    private static String argument(List<?> arguments, int index) {
        return ((Expression) arguments.get(index)).toString();
    }

    private static boolean hasImportOrWildcard(
            CompilationUnit unit,
            String exactName,
            String packageName
    ) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic()) {
                continue;
            }
            String name = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand() && name.equals(exactName)
                    || declaration.isOnDemand() && name.equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    record Result(List<String> unresolvedApis) {
        Result {
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
