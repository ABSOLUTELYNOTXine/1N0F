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
import org.eclipse.jdt.core.dom.NumberLiteral;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class ColoredFallingBlockSandBlockRule {
    private static final String ID = "MC1211_FORGE1201_COLORED_FALLING_BLOCK_TO_SAND_BLOCK";
    private static final String COLORED_FALLING_BLOCK =
            "net.minecraft.world.level.block.ColoredFallingBlock";
    private static final String SAND_BLOCK = "net.minecraft.world.level.block.SandBlock";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!supports(profile)) {
            return List.of();
        }

        ImportDeclaration sourceImport = findImport(unit, COLORED_FALLING_BLOCK);
        if (sourceImport == null) {
            return List.of();
        }

        boolean targetImportExists = findImport(unit, SAND_BLOCK) != null;
        List<ClassInstanceCreation> constructors = new ArrayList<>();
        List<SimpleType> sourceTypes = new ArrayList<>();
        boolean[] unsupportedReference = {false};

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                if (node.getName().getFullyQualifiedName().equals("ColoredFallingBlock")) {
                    sourceTypes.add(node);
                }
                return true;
            }

            @Override
            public boolean visit(ClassInstanceCreation node) {
                if (node.getType() instanceof SimpleType type
                        && type.getName().getFullyQualifiedName().equals("ColoredFallingBlock")) {
                    constructors.add(node);
                }
                return true;
            }

            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("ColoredFallingBlock") || isInsideImport(node)) {
                    return true;
                }
                if (node.getParent() instanceof SimpleType type
                        && type.getName() == node) {
                    return true;
                }
                unsupportedReference[0] = true;
                return true;
            }
        });

        if (constructors.isEmpty() || sourceTypes.isEmpty() || unsupportedReference[0]) {
            return List.of();
        }

        for (ClassInstanceCreation constructor : constructors) {
            if (constructor.arguments().size() != 2
                    || hasCommentsWithin(unit, constructor)
                    || !isIntConstant((Expression) constructor.arguments().get(0))
                    || !isBlockPropertiesExpression((Expression) constructor.arguments().get(1))) {
                return List.of();
            }
        }

        if (targetImportExists) {
            rewrite.remove(sourceImport, null);
        } else {
            rewrite.set(sourceImport, ImportDeclaration.NAME_PROPERTY,
                    unit.getAST().newName(SAND_BLOCK), null);
        }

        for (SimpleType type : sourceTypes) {
            rewrite.set(type, SimpleType.NAME_PROPERTY, unit.getAST().newSimpleName("SandBlock"), null);
        }

        List<String> applied = new ArrayList<>();
        for (ClassInstanceCreation constructor : constructors) {
            int line = unit.getLineNumber(constructor.getStartPosition());
            applied.add(ID + " at line " + line + ": ColoredFallingBlock -> SandBlock");
        }
        return List.copyOf(applied);
    }

    private static boolean supports(MigrationProfile profile) {
        return profile.source().minecraft().equals("1.21.1")
                && profile.target().minecraft().equals("1.20.1")
                && profile.source().loader().equalsIgnoreCase("NeoForge")
                && profile.target().loader().equalsIgnoreCase("Forge");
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

    private static boolean isInsideImport(ASTNode node) {
        ASTNode current = node;
        while (current != null) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    private static boolean isIntConstant(Expression expression) {
        Expression candidate = unwrap(expression);
        if (candidate instanceof NumberLiteral literal) {
            return isIntegerToken(literal.getToken());
        }
        if (candidate instanceof PrefixExpression prefix
                && (prefix.getOperator() == PrefixExpression.Operator.MINUS
                || prefix.getOperator() == PrefixExpression.Operator.PLUS)
                && prefix.getOperand() instanceof NumberLiteral literal) {
            return isIntegerToken(literal.getToken());
        }
        return false;
    }

    private static boolean isIntegerToken(String token) {
        String value = token.replace("_", "");
        if (value.endsWith("l") || value.endsWith("L")
                || value.endsWith("f") || value.endsWith("F")
                || value.endsWith("d") || value.endsWith("D")) {
            return false;
        }
        if (value.matches("0[xX][0-9a-fA-F]+")) {
            return true;
        }
        if (value.matches("0[bB][01]+")) {
            return true;
        }
        return value.matches("0[0-7]*") || value.matches("[1-9][0-9]*");
    }

    private static boolean isBlockPropertiesExpression(Expression expression) {
        Expression candidate = unwrap(expression);
        if (!(candidate instanceof MethodInvocation)) {
            return false;
        }
        boolean[] found = {false};
        candidate.accept(new ASTVisitor() {
            @Override
            public boolean visit(QualifiedName node) {
                String name = node.getFullyQualifiedName();
                if (name.equals("BlockBehaviour.Properties")
                        || name.endsWith(".BlockBehaviour.Properties")
                        || name.equals("net.minecraft.world.level.block.state.BlockBehaviour.Properties")) {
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

    private static Expression unwrap(Expression expression) {
        Expression candidate = expression;
        while (candidate instanceof ParenthesizedExpression parenthesized) {
            candidate = parenthesized.getExpression();
        }
        return candidate;
    }
}
