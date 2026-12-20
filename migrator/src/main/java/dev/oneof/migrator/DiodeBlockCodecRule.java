package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.TypeMethodReference;
import org.eclipse.jdt.core.dom.WildcardType;
import org.eclipse.jdt.core.dom.Comment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class DiodeBlockCodecRule {
    private static final String ID = "MC1211_FORGE1201_REMOVE_UNSUPPORTED_DIODE_BLOCK_CODEC_OVERRIDE";
    private static final String MAP_CODEC = "com.mojang.serialization.MapCodec";
    private static final String DIODE_BLOCK = "net.minecraft.world.level.block.DiodeBlock";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return List.of();
        }

        boolean hasMapCodecImport = hasImport(unit, MAP_CODEC) || hasPackageWildcard(unit, "com.mojang.serialization");
        boolean hasDiodeBlockImport = hasImport(unit, DIODE_BLOCK)
                || hasPackageWildcard(unit, "net.minecraft.world.level.block");
        List<MethodDeclaration> removable = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (!extendsDiodeBlock(node, hasDiodeBlockImport)) {
                    return true;
                }
                for (MethodDeclaration method : node.getMethods()) {
                    if (isExactCodecOverride(node, method, hasMapCodecImport, hasDiodeBlockImport)
                            && !hasCommentsWithin(unit, method)) {
                        removable.add(method);
                    }
                }
                return true;
            }
        });

        if (removable.isEmpty()) {
            return List.of();
        }

        List<String> applied = new ArrayList<>();
        for (MethodDeclaration method : removable) {
            int line = unit.getLineNumber(method.getStartPosition());
            String className = ((TypeDeclaration) method.getParent()).getName().getIdentifier();
            rewrite.remove(method, null);
            applied.add(ID + " at line " + line
                    + ": removed the exact MapCodec codec() override from DiodeBlock subclass " + className);
        }

        ImportDeclaration mapCodecImport = findImport(unit, MAP_CODEC);
        if (mapCodecImport != null && !hasMapCodecReferenceOutside(unit, removable)) {
            rewrite.remove(mapCodecImport, null);
        }

        return List.copyOf(applied);
    }

    private static boolean extendsDiodeBlock(TypeDeclaration type, boolean hasImport) {
        Type parent = type.getSuperclassType();
        return parent != null && typeMatches(parent, "DiodeBlock", DIODE_BLOCK, hasImport);
    }

    private static boolean isExactCodecOverride(
            TypeDeclaration owner,
            MethodDeclaration method,
            boolean hasMapCodecImport,
            boolean hasDiodeBlockImport
    ) {
        if (!method.getName().getIdentifier().equals("codec")
                || !method.parameters().isEmpty()
                || !method.typeParameters().isEmpty()
                || !method.thrownExceptionTypes().isEmpty()
                || !Modifier.isProtected(method.getModifiers())
                || method.getBody() == null
                || method.getJavadoc() != null
                || !hasOverrideAnnotation(method)) {
            return false;
        }

        if (!(method.getReturnType2() instanceof ParameterizedType returnType)
                || !typeMatches(returnType.getType(), "MapCodec", MAP_CODEC, hasMapCodecImport)
                || returnType.typeArguments().size() != 1
                || !(returnType.typeArguments().get(0) instanceof WildcardType wildcard)
                || !wildcard.isUpperBound()
                || !typeMatches(wildcard.getBound(), "DiodeBlock", DIODE_BLOCK, hasDiodeBlockImport)) {
            return false;
        }

        if (method.getBody().statements().size() != 1
                || !(method.getBody().statements().get(0) instanceof ReturnStatement statement)
                || !(statement.getExpression() instanceof MethodInvocation invocation)
                || invocation.getExpression() != null
                || !invocation.getName().getIdentifier().equals("simpleCodec")
                || invocation.arguments().size() != 1
                || !(invocation.arguments().get(0) instanceof TypeMethodReference constructorReference)
                || !constructorReference.getName().getIdentifier().equals("new")
                || !(constructorReference.getType() instanceof SimpleType constructorType)) {
            return false;
        }

        return constructorType.getName().getFullyQualifiedName().equals(owner.getName().getIdentifier());
    }

    private static boolean hasOverrideAnnotation(MethodDeclaration method) {
        for (Object modifier : method.modifiers()) {
            if (modifier instanceof MarkerAnnotation annotation) {
                String name = annotation.getTypeName().getFullyQualifiedName();
                if (name.equals("Override") || name.equals("java.lang.Override")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean typeMatches(Type type, String simpleName, String qualifiedName, boolean hasImport) {
        if (type instanceof SimpleType simpleType) {
            String name = simpleType.getName().getFullyQualifiedName();
            return name.equals(qualifiedName) || hasImport && name.equals(simpleName);
        }
        if (type instanceof QualifiedName qualifiedNameType) {
            return qualifiedNameType.getFullyQualifiedName().equals(qualifiedName);
        }
        return false;
    }

    private static boolean hasMapCodecReferenceOutside(
            CompilationUnit unit,
            List<MethodDeclaration> removedMethods
    ) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("MapCodec") || isWithinImport(node)
                        || isWithinRemovedMethod(node, removedMethods)) {
                    return true;
                }
                found[0] = true;
                return false;
            }
        });
        return found[0];
    }

    private static boolean isWithinRemovedMethod(ASTNode node, List<MethodDeclaration> methods) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (methods.contains(current)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWithinImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCommentsWithin(CompilationUnit unit, ASTNode node) {
        int start = node.getStartPosition();
        int end = start + node.getLength();
        for (Object value : unit.getCommentList()) {
            Comment comment = (Comment) value;
            int position = comment.getStartPosition();
            if (position >= start && position < end) {
                return true;
            }
        }
        return false;
    }

    private static ImportDeclaration findImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isOnDemand() && !declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName().equals(expected)) {
                return declaration;
            }
        }
        return null;
    }

    private static boolean hasImport(CompilationUnit unit, String expected) {
        return findImport(unit, expected) != null;
    }

    private static boolean hasPackageWildcard(CompilationUnit unit, String packageName) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isOnDemand() && !declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName().equals(packageName)) {
                return true;
            }
        }
        return false;
    }
}
