package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.VariableDeclarationExpression;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class DyeColorMapColorRule {
    private static final String ID = "MC1211_FORGE1201_DYE_COLOR_MAP_COLOR";
    private static final String DYE_COLOR = "net.minecraft.world.item.DyeColor";
    private static final String BLOCK_BEHAVIOUR_PROPERTIES =
            "net.minecraft.world.level.block.state.BlockBehaviour.Properties";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!supports(profile)) {
            return List.of();
        }

        boolean hasDyeColorImport = hasImport(unit, DYE_COLOR);
        VariableTypes variableTypes = collectVariableTypes(unit, hasDyeColorImport);
        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (!node.getName().getIdentifier().equals("mapColor")
                        || node.arguments().size() != 1
                        || !isBlockPropertiesReceiver(node.getExpression())) {
                    return true;
                }

                Expression argument = (Expression) node.arguments().get(0);
                if (!isDyeColorExpression(argument, hasDyeColorImport, variableTypes)) {
                    return true;
                }

                MethodInvocation conversion = ast.newMethodInvocation();
                conversion.setExpression((Expression) ASTNode.copySubtree(ast, unwrap(argument)));
                conversion.setName(ast.newSimpleName("getMapColor"));
                rewrite.replace(argument, conversion, null);

                int line = unit.getLineNumber(argument.getStartPosition());
                applied.add(ID + " at line " + line + ": DyeColor -> MapColor via getMapColor()");
                return true;
            }
        });

        return List.copyOf(applied);
    }

    private static boolean supports(MigrationProfile profile) {
        return profile.source().minecraft().equals("1.21.1")
                && profile.target().minecraft().equals("1.20.1")
                && profile.source().loader().equalsIgnoreCase("NeoForge")
                && profile.target().loader().equalsIgnoreCase("Forge");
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

    private static VariableTypes collectVariableTypes(CompilationUnit unit, boolean hasDyeColorImport) {
        Map<String, Boolean> dyeColorByName = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SingleVariableDeclaration node) {
                recordType(node.getName().getIdentifier(), node.getType(),
                        hasDyeColorImport, dyeColorByName, ambiguous);
                return true;
            }

            @Override
            public boolean visit(VariableDeclarationFragment node) {
                ASTNode parent = node.getParent();
                Type type = null;
                if (parent instanceof VariableDeclarationStatement statement) {
                    type = statement.getType();
                } else if (parent instanceof VariableDeclarationExpression expression) {
                    type = expression.getType();
                } else if (parent instanceof FieldDeclaration field) {
                    type = field.getType();
                }
                if (type != null) {
                    recordType(node.getName().getIdentifier(), type,
                            hasDyeColorImport, dyeColorByName, ambiguous);
                }
                return true;
            }
        });

        return new VariableTypes(Map.copyOf(dyeColorByName), Set.copyOf(ambiguous));
    }

    private static void recordType(
            String name,
            Type type,
            boolean hasDyeColorImport,
            Map<String, Boolean> dyeColorByName,
            Set<String> ambiguous
    ) {
        String typeName = type.toString();
        boolean isDyeColor = typeName.equals(DYE_COLOR)
                || typeName.equals("DyeColor") && hasDyeColorImport;
        Boolean previous = dyeColorByName.putIfAbsent(name, isDyeColor);
        if (previous != null && previous != isDyeColor) {
            ambiguous.add(name);
        }
    }

    private static boolean isDyeColorExpression(
            Expression expression,
            boolean hasDyeColorImport,
            VariableTypes variableTypes
    ) {
        Expression candidate = unwrap(expression);
        if (candidate instanceof QualifiedName name) {
            String qualified = name.getFullyQualifiedName();
            return qualified.startsWith(DYE_COLOR + ".")
                    || hasDyeColorImport && qualified.startsWith("DyeColor.");
        }
        if (candidate instanceof FieldAccess access) {
            return hasDyeColorImport
                    && access.getExpression() instanceof SimpleName typeName
                    && typeName.getIdentifier().equals("DyeColor");
        }
        if (candidate instanceof SimpleName name) {
            return Boolean.TRUE.equals(variableTypes.dyeColorByName().get(name.getIdentifier()))
                    && !variableTypes.ambiguousNames().contains(name.getIdentifier());
        }
        return false;
    }

    private static boolean isBlockPropertiesReceiver(Expression receiver) {
        if (receiver == null) {
            return false;
        }
        boolean[] found = {false};
        receiver.accept(new ASTVisitor() {
            @Override
            public boolean visit(QualifiedName node) {
                String name = node.getFullyQualifiedName();
                if (name.equals("BlockBehaviour.Properties")
                        || name.endsWith(".BlockBehaviour.Properties")
                        || name.equals(BLOCK_BEHAVIOUR_PROPERTIES)) {
                    found[0] = true;
                }
                return !found[0];
            }
        });
        return found[0];
    }

    private static Expression unwrap(Expression expression) {
        Expression candidate = expression;
        while (candidate instanceof ParenthesizedExpression parenthesized) {
            candidate = parenthesized.getExpression();
        }
        return candidate;
    }

    private record VariableTypes(Map<String, Boolean> dyeColorByName, Set<String> ambiguousNames) {
    }
}
