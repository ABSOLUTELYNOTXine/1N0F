package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Annotation;
import org.eclipse.jdt.core.dom.Comment;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.CreationReference;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.Modifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class BlockCodecForgeRule {
    private static final String ID = "MC1211_FORGE1201_REMOVE_BLOCK_MAPCODEC";
    private static final String BLOCK = "net.minecraft.world.level.block.Block";
    private static final String MAP_CODEC = "com.mojang.serialization.MapCodec";
    private static final Set<String> SAFE_BLOCK_TYPES = Set.of(
            "GlassBulbBlock", "RootFruitBlock", "BuddingCitrineBlock", "BuddingAmetrineBlock"
    );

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

        boolean hasBlockImport = hasImport(unit, BLOCK) || hasPackageWildcard(unit, "net.minecraft.world.level.block");
        boolean hasMapCodecImport = hasImport(unit, MAP_CODEC)
                || hasPackageWildcard(unit, "com.mojang.serialization");
        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        List<ASTNode> removedMembers = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration owner) {
                if (!extendsBlock(owner, hasBlockImport)
                        || !SAFE_BLOCK_TYPES.contains(owner.getName().getIdentifier())) {
                    return true;
                }

                List<FieldDeclaration> codecFields = new ArrayList<>();
                List<MethodDeclaration> codecMethods = new ArrayList<>();
                List<FieldDeclaration> exactFields = new ArrayList<>();
                List<MethodDeclaration> exactMethods = new ArrayList<>();

                for (FieldDeclaration field : owner.getFields()) {
                    if (isMapCodecType(field.getType(), owner.getName().getIdentifier(), hasMapCodecImport)
                            && field.fragments().size() == 1
                            && ((VariableDeclarationFragment) field.fragments().get(0)).getName()
                                    .getIdentifier().equals("CODEC")) {
                        codecFields.add(field);
                        if (isExactCodecField(field, owner)) {
                            exactFields.add(field);
                        }
                    }
                }

                for (MethodDeclaration method : owner.getMethods()) {
                    if (method.getName().getIdentifier().equals("codec")
                            && isMapCodecType(method.getReturnType2(), owner.getName().getIdentifier(), hasMapCodecImport)) {
                        codecMethods.add(method);
                        if (isExactCodecGetter(method)) {
                            exactMethods.add(method);
                        }
                    }
                }

                if (codecFields.isEmpty() && codecMethods.isEmpty()) {
                    return true;
                }

                if (codecFields.size() != 1 || codecMethods.size() != 1
                        || exactFields.size() != 1 || exactMethods.size() != 1) {
                    unresolved.add(ID + " in " + owner.getName().getIdentifier()
                            + ": expected one exact MapCodec<T> CODEC = simpleCodec(T::new) field "
                            + "and one codec() getter returning CODEC; left unchanged for manual review");
                    return true;
                }

                FieldDeclaration field = exactFields.get(0);
                MethodDeclaration method = exactMethods.get(0);
                if (field.getJavadoc() != null || method.getJavadoc() != null
                        || hasAnnotations(field.modifiers()) || hasAnnotations(method.modifiers())
                        || hasCommentsWithin(unit, field) || hasCommentsWithin(unit, method)) {
                    unresolved.add(ID + " in " + owner.getName().getIdentifier()
                            + ": comments are attached to the codec field/getter; left unchanged to preserve them");
                    return true;
                }

                rewrite.remove(field, null);
                rewrite.remove(method, null);
                removedMembers.add(field);
                removedMembers.add(method);
                applied.add(ID + " in " + owner.getName().getIdentifier()
                        + ": removed the exact MapCodec constructor field and codec() getter unsupported by Forge 1.20.1");
                return true;
            }
        });

        ImportDeclaration mapCodecImport = findImport(unit, MAP_CODEC);
        if (mapCodecImport != null && !hasMapCodecReferenceOutsideRemovedMembers(unit, removedMembers)) {
            rewrite.remove(mapCodecImport, null);
        }

        return new Result(applied, unresolved);
    }

    private static boolean hasMapCodecReferenceOutsideRemovedMembers(
            CompilationUnit unit,
            List<ASTNode> removedMembers
    ) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("MapCodec") || isWithinImport(node)
                        || isWithinRemovedMember(node, removedMembers)) {
                    return true;
                }
                found[0] = true;
                return false;
            }
        });
        return found[0];
    }

    private static boolean isWithinRemovedMember(ASTNode node, List<ASTNode> removedMembers) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (removedMembers.contains(current)) {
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

    private static boolean extendsBlock(TypeDeclaration owner, boolean hasBlockImport) {
        Type parent = owner.getSuperclassType();
        if (!(parent instanceof SimpleType simpleType)) {
            return false;
        }
        String name = simpleType.getName().getFullyQualifiedName();
        return name.equals(BLOCK) || hasBlockImport && name.equals("Block");
    }

    private static boolean isExactCodecField(FieldDeclaration field, TypeDeclaration owner) {
        int modifiers = field.getModifiers();
        if (!Modifier.isStatic(modifiers) || !Modifier.isFinal(modifiers)) {
            return false;
        }
        VariableDeclarationFragment fragment = (VariableDeclarationFragment) field.fragments().get(0);
        Expression initializer = fragment.getInitializer();
        if (!(initializer instanceof MethodInvocation invocation)
                || invocation.getExpression() != null
                || !invocation.getName().getIdentifier().equals("simpleCodec")
                || invocation.arguments().size() != 1
                || !(invocation.arguments().get(0) instanceof CreationReference reference)
                || !reference.typeArguments().isEmpty()
                || !(reference.getType() instanceof SimpleType referenceType)) {
            return false;
        }
        return referenceType.getName().getFullyQualifiedName().equals(owner.getName().getIdentifier());
    }

    private static boolean isExactCodecGetter(MethodDeclaration method) {
        if (!Modifier.isPublic(method.getModifiers())
                || !method.parameters().isEmpty()
                || !method.typeParameters().isEmpty()
                || !method.thrownExceptionTypes().isEmpty()
                || method.getBody() == null
                || method.getJavadoc() != null
                || method.getBody().statements().size() != 1) {
            return false;
        }
        Statement statement = (Statement) method.getBody().statements().get(0);
        if (!(statement instanceof ReturnStatement returnStatement)
                || !(returnStatement.getExpression() instanceof SimpleName name)) {
            return false;
        }
        return name.getIdentifier().equals("CODEC");
    }

    private static boolean isMapCodecType(Type type, String ownerName, boolean hasMapCodecImport) {
        if (!(type instanceof ParameterizedType parameterized)
                || parameterized.typeArguments().size() != 1
                || !(parameterized.getType() instanceof SimpleType simpleType)) {
            return false;
        }
        String name = simpleType.getName().getFullyQualifiedName();
        if (!(name.equals(MAP_CODEC) || hasMapCodecImport && name.equals("MapCodec"))) {
            return false;
        }
        Type valueType = (Type) parameterized.typeArguments().get(0);
        return valueType instanceof SimpleType value && value.getName().getFullyQualifiedName().equals(ownerName);
    }

    private static boolean hasAnnotations(List<?> modifiers) {
        for (Object modifier : modifiers) {
            if (modifier instanceof Annotation) {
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
            if (!declaration.isStatic() && !declaration.isOnDemand()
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
