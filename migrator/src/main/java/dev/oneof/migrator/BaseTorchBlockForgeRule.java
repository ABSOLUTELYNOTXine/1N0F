package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Comment;
import org.eclipse.jdt.core.dom.CreationReference;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.NullLiteral;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.SuperConstructorInvocation;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.WildcardType;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class BaseTorchBlockForgeRule {
    private static final String ID = "MC1211_FORGE1201_BASE_TORCH_BLOCK";
    private static final String SOURCE_TYPE = "net.minecraft.world.level.block.BaseTorchBlock";
    private static final String MAP_CODEC = "com.mojang.serialization.MapCodec";

    private record Adaptation(
            TypeDeclaration owner,
            MethodDeclaration constructor,
            SingleVariableDeclaration particleParameter,
            SingleVariableDeclaration propertiesParameter,
            SuperConstructorInvocation superCall,
            MethodDeclaration codecMethod
    ) {
    }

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
        if (!hasSourceTypeImport(unit)) {
            return new Result(List.of(), List.of());
        }

        List<TypeDeclaration> sourceClasses = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getSuperclassType() instanceof SimpleType simpleType
                        && simpleType.getName().getFullyQualifiedName().equals("BaseTorchBlock")) {
                    sourceClasses.add(node);
                }
                return true;
            }
        });
        if (sourceClasses.isEmpty()) {
            return new Result(List.of(), List.of());
        }

        List<Adaptation> adaptations = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        for (TypeDeclaration owner : sourceClasses) {
            if (!owner.getName().getIdentifier().equals("CrystalTorchBlock")) {
                blockers.add(blocker(unit, owner, "only the verified CrystalTorchBlock subclass is supported"));
                continue;
            }

            List<MethodDeclaration> constructors = new ArrayList<>();
            MethodDeclaration codecMethod = null;
            for (MethodDeclaration method : owner.getMethods()) {
                if (method.isConstructor()) {
                    constructors.add(method);
                } else if (method.getName().getIdentifier().equals("codec")) {
                    if (codecMethod != null) {
                        blockers.add(blocker(unit, method, "more than one codec() method was found"));
                    }
                    codecMethod = method;
                }
            }
            if (constructors.size() != 1) {
                blockers.add(blocker(unit, owner, "expected exactly one CrystalTorchBlock constructor"));
                continue;
            }

            MethodDeclaration constructor = constructors.getFirst();
            if (constructor.parameters().size() != 2
                    || !(constructor.parameters().get(0) instanceof SingleVariableDeclaration particle)
                    || !(constructor.parameters().get(1) instanceof SingleVariableDeclaration properties)
                    || !particle.getType().toString().equals("Supplier<SimpleParticleType>")
                    || !properties.getType().toString().equals("BlockBehaviour.Properties")
                    || constructor.getBody() == null) {
                blockers.add(blocker(unit, constructor,
                        "constructor must be (Supplier<SimpleParticleType>, BlockBehaviour.Properties)"));
                continue;
            }

            SuperConstructorInvocation superCall = null;
            if (!constructor.getBody().statements().isEmpty()
                    && constructor.getBody().statements().getFirst() instanceof SuperConstructorInvocation invocation) {
                superCall = invocation;
            }
            if (superCall == null || superCall.arguments().size() != 1
                    || !(superCall.arguments().getFirst() instanceof SimpleName firstArgument)
                    || !firstArgument.getIdentifier().equals(properties.getName().getIdentifier())) {
                blockers.add(blocker(unit, constructor,
                        "constructor must call super(properties) as its first statement"));
                continue;
            }

            if (codecMethod != null && !isRemovableNullCodec(unit, owner, codecMethod)) {
                blockers.add(blocker(unit, codecMethod,
                        "codec() is not the exact protected MapCodec<? extends CrystalTorchBlock> null override"));
                continue;
            }

            adaptations.add(new Adaptation(owner, constructor, particle, properties, superCall, codecMethod));
        }

        if (!blockers.isEmpty()) {
            return new Result(List.of(), blockers);
        }

        for (Adaptation adaptation : adaptations) {
            AST ast = unit.getAST();
            MethodInvocation particle = ast.newMethodInvocation();
            particle.setExpression(ast.newSimpleName(adaptation.particleParameter().getName().getIdentifier()));
            particle.setName(ast.newSimpleName("get"));
            rewrite.getListRewrite(adaptation.superCall(), SuperConstructorInvocation.ARGUMENTS_PROPERTY)
                    .insertLast(particle, null);

            if (adaptation.codecMethod() != null) {
                rewrite.remove(adaptation.codecMethod(), null);
            }
        }

        ImportDeclaration mapCodecImport = findImport(unit, MAP_CODEC);
        if (mapCodecImport != null && !hasMapCodecReferenceOutsideRemovedMethods(unit, adaptations)) {
            rewrite.remove(mapCodecImport, null);
        }

        List<String> applied = new ArrayList<>();
        for (Adaptation adaptation : adaptations) {
            applied.add(ID + " at line " + unit.getLineNumber(adaptation.owner().getStartPosition())
                    + ": BaseTorchBlock constructor receives flameParticle.get(); exact null codec override removed");
        }
        return new Result(applied, List.of());
    }

    private static boolean isRemovableNullCodec(
            CompilationUnit unit,
            TypeDeclaration owner,
            MethodDeclaration method
    ) {
        if (!Modifier.isProtected(method.getModifiers())
                || !method.getName().getIdentifier().equals("codec")
                || !method.parameters().isEmpty()
                || !method.typeParameters().isEmpty()
                || !method.thrownExceptionTypes().isEmpty()
                || method.getJavadoc() != null
                || method.getBody() == null
                || !hasOverride(method)
                || method.getBody().statements().size() != 1
                || !(method.getBody().statements().getFirst() instanceof ReturnStatement statement)
                || !(statement.getExpression() instanceof NullLiteral)) {
            return false;
        }
        if (!(method.getReturnType2() instanceof ParameterizedType returnType)
                || !simpleName(returnType.getType()).equals("MapCodec")
                || returnType.typeArguments().size() != 1
                || !(returnType.typeArguments().getFirst() instanceof WildcardType wildcard)
                || !wildcard.isUpperBound()
                || !simpleName(wildcard.getBound()).equals(owner.getName().getIdentifier())) {
            return false;
        }
        int start = method.getStartPosition();
        int end = start + method.getLength();
        for (Object value : unit.getCommentList()) {
            Comment comment = (Comment) value;
            int position = comment.getStartPosition();
            if (position >= start && position < end) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasOverride(MethodDeclaration method) {
        return method.modifiers().stream().anyMatch(value ->
                value instanceof MarkerAnnotation annotation
                        && annotation.getTypeName().getFullyQualifiedName().equals("Override"));
    }

    private static boolean hasMapCodecReferenceOutsideRemovedMethods(
            CompilationUnit unit,
            List<Adaptation> adaptations
    ) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("MapCodec") || insideImport(node)
                        || insideRemovedCodec(node, adaptations)) {
                    return true;
                }
                found[0] = true;
                return false;
            }
        });
        return found[0];
    }

    private static boolean insideRemovedCodec(SimpleName node, List<Adaptation> adaptations) {
        for (ASTNode parent = node; parent != null; parent = parent.getParent()) {
            for (Adaptation adaptation : adaptations) {
                if (adaptation.codecMethod() == parent) return true;
            }
        }
        return false;
    }

    private static boolean insideImport(ASTNode node) {
        for (ASTNode parent = node; parent != null; parent = parent.getParent()) {
            if (parent instanceof ImportDeclaration) return true;
        }
        return false;
    }

    private static String simpleName(Type type) {
        String value = type.toString();
        int separator = value.lastIndexOf('.');
        return separator < 0 ? value : value.substring(separator + 1);
    }

    private static boolean hasSourceTypeImport(CompilationUnit unit) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(SOURCE_TYPE)) return true;
        }
        return false;
    }

    private static ImportDeclaration findImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(expected)) return declaration;
        }
        return null;
    }

    private static String blocker(CompilationUnit unit, ASTNode node, String reason) {
        return "BaseTorchBlock API at line " + unit.getLineNumber(node.getStartPosition())
                + " needs manual review: " + reason;
    }
}
