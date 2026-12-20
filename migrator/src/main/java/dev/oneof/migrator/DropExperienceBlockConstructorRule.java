package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Comment;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class DropExperienceBlockConstructorRule {
    private static final String ID = "MC1211_FORGE1201_DROP_EXPERIENCE_BLOCK_CTOR_ORDER";
    private static final String DROP_EXPERIENCE_BLOCK =
            "net.minecraft.world.level.block.DropExperienceBlock";
    private static final String UNIFORM_INT = "net.minecraft.util.valueproviders.UniformInt";
    private static final String BLOCK_BEHAVIOUR =
            "net.minecraft.world.level.block.state.BlockBehaviour";
    private static final String BLOCK_PROPERTIES = BLOCK_BEHAVIOUR + ".Properties";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!supports(profile)) {
            return List.of();
        }

        boolean hasDropExperienceBlockImport = hasImportOrPackageWildcard(unit, DROP_EXPERIENCE_BLOCK);
        boolean hasUniformIntImport = hasImport(unit, UNIFORM_INT);
        boolean hasBlockBehaviourImport = hasImport(unit, BLOCK_BEHAVIOUR);
        List<String> applied = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(ClassInstanceCreation node) {
                if (!isTargetType(node, hasDropExperienceBlockImport)
                        || node.arguments().size() != 2
                        || hasCommentsWithin(unit, node)) {
                    return true;
                }

                Expression first = (Expression) node.arguments().get(0);
                Expression second = (Expression) node.arguments().get(1);
                if (!isUniformIntFactory(first, hasUniformIntImport)
                        || !isBlockPropertiesExpression(second, hasBlockBehaviourImport)) {
                    return true;
                }

                ListRewrite arguments = rewrite.getListRewrite(node, ClassInstanceCreation.ARGUMENTS_PROPERTY);
                ASTNode firstTarget = rewrite.createMoveTarget(first);
                ASTNode secondTarget = rewrite.createMoveTarget(second);
                arguments.replace(first, secondTarget, null);
                arguments.replace(second, firstTarget, null);

                int line = unit.getLineNumber(node.getStartPosition());
                applied.add(ID + " at line " + line + ": swapped UniformInt and BlockBehaviour.Properties arguments");
                return true;
            }
        });

        return List.copyOf(applied);
    }

    private static boolean supports(MigrationProfile profile) {
        return MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile);
    }

    private static boolean isTargetType(ClassInstanceCreation creation, boolean hasImport) {
        if (!(creation.getType() instanceof SimpleType simpleType)) {
            return false;
        }
        String name = simpleType.getName().getFullyQualifiedName();
        return name.equals(DROP_EXPERIENCE_BLOCK)
                || hasImport && name.equals("DropExperienceBlock");
    }

    private static boolean isUniformIntFactory(Expression expression, boolean hasImport) {
        Expression candidate = unwrap(expression);
        if (!(candidate instanceof MethodInvocation invocation)
                || !invocation.getName().getIdentifier().equals("of")
                || invocation.arguments().size() != 2) {
            return false;
        }
        Expression owner = invocation.getExpression();
        if (owner instanceof SimpleName simpleName) {
            return hasImport && simpleName.getIdentifier().equals("UniformInt");
        }
        return owner instanceof QualifiedName qualifiedName
                && qualifiedName.getFullyQualifiedName().equals(UNIFORM_INT);
    }

    private static boolean isBlockPropertiesExpression(
            Expression expression,
            boolean hasBlockBehaviourImport
    ) {
        Expression candidate = unwrap(expression);
        if (!(candidate instanceof MethodInvocation)) {
            return false;
        }
        boolean[] found = {false};
        candidate.accept(new ASTVisitor() {
            @Override
            public boolean visit(QualifiedName node) {
                String name = node.getFullyQualifiedName();
                if (name.equals(BLOCK_PROPERTIES)
                        || hasBlockBehaviourImport && name.equals("BlockBehaviour.Properties")) {
                    found[0] = true;
                }
                return !found[0];
            }
        });
        return found[0];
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

    private static boolean hasImportOrPackageWildcard(CompilationUnit unit, String expected) {
        if (hasImport(unit, expected)) {
            return true;
        }
        int separator = expected.lastIndexOf('.');
        if (separator < 0) {
            return false;
        }
        String packageName = expected.substring(0, separator);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isOnDemand() && !declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName().equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isOnDemand() && !declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName().equals(expected)) {
                return true;
            }
        }
        return false;
    }

    private static Expression unwrap(Expression expression) {
        Expression candidate = expression;
        while (candidate instanceof ParenthesizedExpression parenthesized) {
            candidate = parenthesized.getExpression();
        }
        return candidate;
    }
}
