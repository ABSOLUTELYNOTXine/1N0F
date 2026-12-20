package dev.oneof.migrator;

import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Assignment;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CastExpression;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ConditionalExpression;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ExpressionStatement;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.IfStatement;
import org.eclipse.jdt.core.dom.InfixExpression;
import org.eclipse.jdt.core.dom.InstanceofExpression;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.ParenthesizedExpression;
import org.eclipse.jdt.core.dom.PatternInstanceofExpression;
import org.eclipse.jdt.core.dom.PostfixExpression;
import org.eclipse.jdt.core.dom.PrefixExpression;
import org.eclipse.jdt.core.dom.RecordDeclaration;
import org.eclipse.jdt.core.dom.RecordPattern;
import org.eclipse.jdt.core.dom.ReturnStatement;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.ThisExpression;
import org.eclipse.jdt.core.dom.ThrowStatement;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypePattern;
import org.eclipse.jdt.core.dom.VariableDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class RecordPatternJava17Rule {
    private static final String MAPPING_ID = "MC1211_FORGE1201_JAVA21_RECORD_PATTERN";

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }

        static Result empty() {
            return new Result(List.of(), List.of());
        }
    }

    private record ComponentBinding(
            String variableName,
            String accessorName,
            Type componentType
    ) {
    }

    private record PatternModel(
            PatternInstanceofExpression expression,
            RecordPattern pattern,
            RecordDeclaration declaration,
            Expression receiver,
            List<ComponentBinding> components
    ) {
    }

    private record Reference(SimpleName name, ComponentBinding component) {
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite) {
        List<PatternInstanceofExpression> candidates = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(PatternInstanceofExpression node) {
                if (node.getPattern() instanceof RecordPattern) {
                    candidates.add(node);
                }
                return true;
            }
        });

        List<String> applied = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        for (PatternInstanceofExpression candidate : candidates) {
            PatternModel model;
            try {
                model = model(unit, candidate);
            } catch (UnsupportedPatternException exception) {
                blockers.add(blocker(unit, candidate, exception.getMessage()));
                continue;
            }

            ASTNode parent = candidate.getParent();
            if (parent instanceof IfStatement ifStatement && ifStatement.getExpression() == candidate) {
                if (!(ifStatement.getThenStatement() instanceof Block block)) {
                    blockers.add(blocker(unit, candidate, "the true branch is not a block"));
                    continue;
                }
                Set<String> names = componentNames(model);
                if (hasDeclarationCollision(List.of(block), names)) {
                    blockers.add(blocker(unit, candidate, "a pattern variable name is redeclared in the true branch"));
                    continue;
                }
                rewrite.replace(candidate, classicInstanceof(model), null);
                insertComponentLocals(block, model, rewrite);
            } else if (parent instanceof InfixExpression infix
                    && infix.getOperator() == InfixExpression.Operator.CONDITIONAL_AND
                    && infix.getLeftOperand() == candidate) {
                List<ASTNode> scopes = new ArrayList<>();
                scopes.add(infix.getRightOperand());
                scopes.addAll(infix.extendedOperands());
                IfStatement enclosingIf = enclosingIfCondition(infix);
                if (enclosingIf != null && enclosingIf.getThenStatement() instanceof Block block) {
                    scopes.add(block);
                }
                Set<String> names = componentNames(model);
                if (hasDeclarationCollision(scopes, names)) {
                    blockers.add(blocker(unit, candidate, "a pattern variable name is redeclared in the short-circuit scope"));
                    continue;
                }
                List<Reference> references = collectReferences(scopes, model);
                if (references == null) {
                    blockers.add(blocker(unit, candidate, "a pattern variable is used in a context that cannot be rewritten safely"));
                    continue;
                }
                rewrite.replace(candidate, classicInstanceof(model), null);
                for (Reference reference : references) {
                    rewrite.replace(reference.name(), accessor(model, reference.component()), null);
                }
            } else {
                blockers.add(blocker(unit, candidate, "only a direct if condition or the left operand of && is supported"));
                continue;
            }

            applied.add(MAPPING_ID + " record=" + model.declaration().getName().getIdentifier()
                    + " components=" + model.components().size());
        }
        return new Result(applied, blockers);
    }

    private static PatternModel model(
            CompilationUnit unit,
            PatternInstanceofExpression expression
    ) throws UnsupportedPatternException {
        RecordPattern pattern = (RecordPattern) expression.getPattern();
        Expression receiver = expression.getLeftOperand();
        if (!(receiver instanceof SimpleName) && !(receiver instanceof ThisExpression)) {
            throw new UnsupportedPatternException("the instanceof receiver is not a stable local name or this");
        }

        String recordName = simpleTypeName(pattern.getPatternType());
        List<RecordDeclaration> matches = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(RecordDeclaration node) {
                if (node.getName().getIdentifier().equals(recordName)) {
                    matches.add(node);
                }
                return true;
            }
        });
        if (matches.size() != 1) {
            throw new UnsupportedPatternException("the record declaration is absent or ambiguous in this source file");
        }

        RecordDeclaration declaration = matches.get(0);
        List<?> recordComponents = declaration.recordComponents();
        List<?> patterns = pattern.patterns();
        if (recordComponents.size() != patterns.size()) {
            throw new UnsupportedPatternException("the pattern component count does not match the record declaration");
        }

        List<ComponentBinding> bindings = new ArrayList<>();
        Set<String> variableNames = new LinkedHashSet<>();
        for (int index = 0; index < patterns.size(); index++) {
            Object patternComponent = patterns.get(index);
            Object recordComponent = recordComponents.get(index);
            if (!(patternComponent instanceof TypePattern typePattern)
                    || !(typePattern.getPatternVariable2() instanceof SingleVariableDeclaration variable)
                    || !(recordComponent instanceof SingleVariableDeclaration component)) {
                throw new UnsupportedPatternException("nested, unnamed, or non-type component patterns are not supported");
            }
            if (!variable.getType().toString().equals(component.getType().toString())) {
                throw new UnsupportedPatternException("a pattern component type does not exactly match its record component type");
            }
            String variableName = variable.getName().getIdentifier();
            if (!variableNames.add(variableName)) {
                throw new UnsupportedPatternException("pattern variable names are not unique");
            }
            bindings.add(new ComponentBinding(
                    variableName,
                    component.getName().getIdentifier(),
                    component.getType()
            ));
        }

        return new PatternModel(expression, pattern, declaration, receiver, List.copyOf(bindings));
    }

    private static String simpleTypeName(Type type) throws UnsupportedPatternException {
        String name = type.toString().replaceAll("<.*>", "").trim();
        int separator = name.lastIndexOf('.');
        if (name.isBlank() || name.endsWith("[]")) {
            throw new UnsupportedPatternException("the record pattern type is not a simple declared record type");
        }
        return separator < 0 ? name : name.substring(separator + 1);
    }

    private static InstanceofExpression classicInstanceof(PatternModel model) {
        AST ast = model.expression().getAST();
        InstanceofExpression replacement = ast.newInstanceofExpression();
        replacement.setLeftOperand((Expression) ASTNode.copySubtree(ast, model.receiver()));
        replacement.setRightOperand((Type) ASTNode.copySubtree(ast, model.pattern().getPatternType()));
        return replacement;
    }

    private static void insertComponentLocals(
            Block block,
            PatternModel model,
            ASTRewrite rewrite
    ) {
        AST ast = block.getAST();
        ListRewrite statements = rewrite.getListRewrite(block, Block.STATEMENTS_PROPERTY);
        List<ComponentBinding> components = model.components();
        for (int index = components.size() - 1; index >= 0; index--) {
            ComponentBinding component = components.get(index);
            VariableDeclarationFragment fragment = ast.newVariableDeclarationFragment();
            fragment.setName(ast.newSimpleName(component.variableName()));
            fragment.setInitializer(accessor(model, component));

            VariableDeclarationStatement declaration = ast.newVariableDeclarationStatement(fragment);
            declaration.setType((Type) ASTNode.copySubtree(ast, component.componentType()));
            statements.insertFirst(declaration, null);
        }
    }

    private static MethodInvocation accessor(PatternModel model, ComponentBinding component) {
        AST ast = model.expression().getAST();
        CastExpression cast = ast.newCastExpression();
        cast.setType((Type) ASTNode.copySubtree(ast, model.pattern().getPatternType()));
        cast.setExpression((Expression) ASTNode.copySubtree(ast, model.receiver()));

        MethodInvocation invocation = ast.newMethodInvocation();
        ParenthesizedExpression receiver = ast.newParenthesizedExpression();
        receiver.setExpression(cast);
        invocation.setExpression(receiver);
        invocation.setName(ast.newSimpleName(component.accessorName()));
        return invocation;
    }

    private static IfStatement enclosingIfCondition(InfixExpression expression) {
        ASTNode cursor = expression.getParent();
        while (cursor instanceof ParenthesizedExpression parenthesized) {
            cursor = parenthesized.getParent();
        }
        return cursor instanceof IfStatement ifStatement && ifStatement.getExpression() == expression
                ? ifStatement
                : null;
    }

    private static Set<String> componentNames(PatternModel model) {
        Set<String> names = new LinkedHashSet<>();
        for (ComponentBinding component : model.components()) {
            names.add(component.variableName());
        }
        return names;
    }

    private static boolean hasDeclarationCollision(List<ASTNode> scopes, Set<String> names) {
        boolean[] collision = {false};
        for (ASTNode scope : scopes) {
            scope.accept(new ASTVisitor() {
                @Override
                public boolean visit(SingleVariableDeclaration node) {
                    collision[0] |= names.contains(node.getName().getIdentifier());
                    return !collision[0];
                }

                @Override
                public boolean visit(VariableDeclarationFragment node) {
                    collision[0] |= names.contains(node.getName().getIdentifier());
                    return !collision[0];
                }
            });
            if (collision[0]) return true;
        }
        return false;
    }

    private static List<Reference> collectReferences(List<ASTNode> scopes, PatternModel model) {
        Map<String, ComponentBinding> componentsByName = new LinkedHashMap<>();
        for (ComponentBinding component : model.components()) {
            componentsByName.put(component.variableName(), component);
        }
        List<Reference> references = new ArrayList<>();
        boolean[] unsupported = {false};
        for (ASTNode scope : scopes) {
            scope.accept(new ASTVisitor() {
                @Override
                public boolean visit(SimpleName node) {
                    ComponentBinding component = componentsByName.get(node.getIdentifier());
                    if (component == null) return true;
                    if (isMethodOrMemberName(node)) return true;
                    if (!isReplaceableVariableReference(node)) {
                        unsupported[0] = true;
                        return false;
                    }
                    references.add(new Reference(node, component));
                    return true;
                }
            });
            if (unsupported[0]) return null;
        }
        return List.copyOf(references);
    }

    private static boolean isMethodOrMemberName(SimpleName name) {
        ASTNode parent = name.getParent();
        if (parent instanceof MethodInvocation invocation && invocation.getName() == name) return true;
        if (parent instanceof FieldAccess fieldAccess && fieldAccess.getName() == name) return true;
        return false;
    }

    private static boolean isReplaceableVariableReference(SimpleName name) {
        ASTNode parent = name.getParent();
        if (parent instanceof MethodInvocation invocation) {
            return invocation.getExpression() == name || invocation.arguments().contains(name);
        }
        if (parent instanceof InfixExpression infix) {
            return infix.getLeftOperand() == name || infix.getRightOperand() == name
                    || infix.extendedOperands().contains(name);
        }
        if (parent instanceof Assignment assignment) {
            return assignment.getLeftHandSide() == name || assignment.getRightHandSide() == name;
        }
        if (parent instanceof FieldAccess fieldAccess) return fieldAccess.getExpression() == name;
        if (parent instanceof ParenthesizedExpression parenthesized) return parenthesized.getExpression() == name;
        if (parent instanceof CastExpression cast) return cast.getExpression() == name;
        if (parent instanceof PrefixExpression prefix) return prefix.getOperand() == name;
        if (parent instanceof PostfixExpression postfix) return postfix.getOperand() == name;
        if (parent instanceof ConditionalExpression conditional) {
            return conditional.getExpression() == name || conditional.getThenExpression() == name
                    || conditional.getElseExpression() == name;
        }
        if (parent instanceof ReturnStatement statement) return statement.getExpression() == name;
        if (parent instanceof ThrowStatement statement) return statement.getExpression() == name;
        if (parent instanceof ExpressionStatement statement) return statement.getExpression() == name;
        if (parent instanceof VariableDeclarationFragment fragment) return fragment.getInitializer() == name;
        if (parent instanceof IfStatement statement) return statement.getExpression() == name;
        return false;
    }

    private static String blocker(CompilationUnit unit, PatternInstanceofExpression expression, String reason) {
        int line = unit.getLineNumber(expression.getStartPosition());
        return "Java 21 record pattern at line " + line + " needs manual review: " + reason;
    }

    private static final class UnsupportedPatternException extends Exception {
        private UnsupportedPatternException(String message) {
            super(message);
        }
    }
}
