package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;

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
                        || !isPayloadRegistrarCall(node, registrarImported)) {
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

    private static boolean isPayloadRegistrarCall(MethodInvocation invocation, boolean registrarImported) {
        if (registrarImported) {
            return true;
        }
        return receiverContainsRegistrar(invocation.getExpression());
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
