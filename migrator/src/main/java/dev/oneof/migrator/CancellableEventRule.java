package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SuperMethodInvocation;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

final class CancellableEventRule {
    private static final String SOURCE_INTERFACE = "net.neoforged.bus.api.ICancellableEvent";
    private static final String SOURCE_EVENT = "net.neoforged.bus.api.Event";
    private static final String TARGET_CANCELABLE = "net.minecraftforge.eventbus.api.Cancelable";

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of());
        }

        ImportDeclaration sourceImport = findExplicitImport(unit, SOURCE_INTERFACE);
        Set<SimpleType> supportedInterfaces = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<TypeDeclaration> cancellableTypes = Collections.newSetFromMap(new IdentityHashMap<>());
        List<String> unresolved = new ArrayList<>();
        List<String> applied = new ArrayList<>();
        boolean[] foundSourceInterfaceUse = {false};

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                String interfaceName = node.getName().getFullyQualifiedName();
                if (!isSourceInterfaceName(interfaceName, unit)) {
                    return true;
                }
                foundSourceInterfaceUse[0] = true;

                ASTNode parent = node.getParent();
                if (!(parent instanceof TypeDeclaration type)
                        || !type.superInterfaceTypes().contains(node)) {
                    addUnique(unresolved, "ICancellableEvent is used outside a direct implements clause at line "
                            + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }
                if (!directlyExtendsSourceEvent(type, unit)) {
                    addUnique(unresolved, "@Cancelable conversion requires a direct " + SOURCE_EVENT
                            + " superclass for " + type.getName().getIdentifier());
                    return true;
                }

                supportedInterfaces.add(node);
                cancellableTypes.add(type);
                return true;
            }
        });

        if (!foundSourceInterfaceUse[0]) {
            return new Result(List.of(), List.of());
        }
        if (supportedInterfaces.isEmpty() || !unresolved.isEmpty()) {
            if (supportedInterfaces.isEmpty() && unresolved.isEmpty()) {
                unresolved.add("ICancellableEvent is referenced but no supported event declaration was found");
            }
            return new Result(List.of(), List.copyOf(unresolved), List.of());
        }

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SuperMethodInvocation node) {
                if (node.getQualifier() == null
                        || !isSourceInterfaceName(node.getQualifier().getFullyQualifiedName(), unit)) {
                    return true;
                }
                TypeDeclaration owner = enclosingType(node);
                String methodName = node.getName().getIdentifier();
                if (owner == null || !cancellableTypes.contains(owner)
                        || !(methodName.equals("setCanceled") || methodName.equals("isCanceled"))) {
                    addUnique(unresolved, "ICancellableEvent.super invocation cannot be adapted at line "
                            + unit.getLineNumber(node.getStartPosition()));
                }
                return true;
            }
        });
        if (!unresolved.isEmpty()) {
            return new Result(List.of(), List.copyOf(unresolved), List.of());
        }

        AST ast = unit.getAST();
        for (TypeDeclaration type : cancellableTypes) {
            ListRewrite interfaces = rewrite.getListRewrite(type, TypeDeclaration.SUPER_INTERFACE_TYPES_PROPERTY);
            for (Object value : type.superInterfaceTypes()) {
                if (value instanceof SimpleType simpleType && supportedInterfaces.contains(simpleType)) {
                    interfaces.remove(simpleType, null);
                }
            }

            if (!hasCancelableAnnotation(type, unit)) {
                MarkerAnnotation annotation = ast.newMarkerAnnotation();
                annotation.setTypeName(ast.newName(TARGET_CANCELABLE));
                rewrite.getListRewrite(type, TypeDeclaration.MODIFIERS2_PROPERTY)
                        .insertFirst(annotation, null);
            }

            applied.add("MC1211_FORGE1201_CANCELLABLE_EVENT at line "
                    + unit.getLineNumber(type.getStartPosition())
                    + ": implements ICancellableEvent -> @Cancelable on "
                    + type.getName().getIdentifier());
        }

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SuperMethodInvocation node) {
                if (node.getQualifier() != null
                        && isSourceInterfaceName(node.getQualifier().getFullyQualifiedName(), unit)) {
                    rewrite.set(node, SuperMethodInvocation.QUALIFIER_PROPERTY, null, null);
                    applied.add("MC1211_FORGE1201_CANCELLABLE_EVENT at line "
                            + unit.getLineNumber(node.getStartPosition())
                            + ": ICancellableEvent.super." + node.getName().getIdentifier()
                            + " -> super." + node.getName().getIdentifier());
                }
                return true;
            }
        });

        if (sourceImport != null) {
            rewrite.remove(sourceImport, null);
        }
        List<String> handledImports = sourceImport == null ? List.of() : List.of(SOURCE_INTERFACE);
        return new Result(List.copyOf(applied), List.of(), handledImports);
    }

    private static boolean isSourceInterfaceName(String name, CompilationUnit unit) {
        return name.equals(SOURCE_INTERFACE)
                || name.equals("ICancellableEvent") && hasExplicitImport(unit, SOURCE_INTERFACE);
    }

    private static boolean directlyExtendsSourceEvent(TypeDeclaration type, CompilationUnit unit) {
        Type superclass = type.getSuperclassType();
        if (superclass == null) {
            return false;
        }
        String name = superclass.toString();
        return name.equals(SOURCE_EVENT)
                || name.equals("Event") && hasExplicitImport(unit, SOURCE_EVENT);
    }

    private static boolean hasCancelableAnnotation(TypeDeclaration type, CompilationUnit unit) {
        for (Object value : type.modifiers()) {
            if (value instanceof org.eclipse.jdt.core.dom.Annotation annotation) {
                String annotationName = annotation.getTypeName().getFullyQualifiedName();
                if (annotationName.equals(TARGET_CANCELABLE)
                        || annotationName.equals("Cancelable") && hasExplicitImport(unit, TARGET_CANCELABLE)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static ImportDeclaration findExplicitImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(expected)) {
                return declaration;
            }
        }
        return null;
    }

    private static boolean hasExplicitImport(CompilationUnit unit, String expected) {
        return findExplicitImport(unit, expected) != null;
    }

    private static TypeDeclaration enclosingType(ASTNode node) {
        for (ASTNode current = node.getParent(); current != null; current = current.getParent()) {
            if (current instanceof TypeDeclaration type) {
                return type;
            }
        }
        return null;
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis, List<String> handledImports) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
            handledImports = List.copyOf(handledImports);
        }

        Result(List<String> appliedMappings, List<String> unresolvedApis) {
            this(appliedMappings, unresolvedApis, List.of());
        }
    }
}
