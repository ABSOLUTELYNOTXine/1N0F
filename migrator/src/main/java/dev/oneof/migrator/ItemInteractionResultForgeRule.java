package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.Block;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.Name;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.SuperMethodInvocation;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class ItemInteractionResultForgeRule {
    private static final String ID = "MC1211_FORGE1201_ITEM_INTERACTION_RESULT";
    private static final String SOURCE_TYPE = "net.minecraft.world.ItemInteractionResult";
    private static final String TARGET_TYPE = "net.minecraft.world.InteractionResult";
    private static final List<String> PARAMETERS = List.of(
            "ItemStack",
            "BlockState",
            "Level",
            "BlockPos",
            "Player",
            "InteractionHand",
            "BlockHitResult"
    );

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }

        static Result empty() {
            return new Result(List.of(), List.of());
        }
    }

    private record MethodModel(
            MethodDeclaration method,
            String stackName,
            String playerName,
            String handName,
            List<SuperMethodInvocation> superCalls
    ) {
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return Result.empty();
        }

        List<MethodDeclaration> candidates = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodDeclaration node) {
                if (node.getName().getIdentifier().equals("useItemOn")
                        && node.getReturnType2() != null
                        && simpleTypeName(node.getReturnType2()).equals("ItemInteractionResult")) {
                    candidates.add(node);
                }
                return true;
            }
        });
        if (candidates.isEmpty()) {
            if (!hasResultTypeReferences(unit)) {
                return Result.empty();
            }
            rewriteResultTypeImports(unit, rewrite);
            return new Result(
                    List.of(ID + " converted standalone ItemInteractionResult callback type and result references"),
                    List.of()
            );
        }

        List<MethodModel> models = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        for (MethodDeclaration candidate : candidates) {
            String problem = validate(candidate);
            if (problem != null) {
                blockers.add(blocker(unit, candidate, problem));
                continue;
            }

            List<?> parameters = candidate.parameters();
            SingleVariableDeclaration stack = (SingleVariableDeclaration) parameters.get(0);
            SingleVariableDeclaration player = (SingleVariableDeclaration) parameters.get(4);
            SingleVariableDeclaration hand = (SingleVariableDeclaration) parameters.get(5);
            List<SuperMethodInvocation> superCalls = superCalls(candidate);
            for (SuperMethodInvocation call : superCalls) {
                List<?> arguments = call.arguments();
                if (arguments.size() != PARAMETERS.size()
                        || !(arguments.get(0) instanceof SimpleName firstArgument)
                        || !firstArgument.getIdentifier().equals(stack.getName().getIdentifier())) {
                    blockers.add(blocker(unit, candidate,
                            "a super.useItemOn call does not use the removed ItemStack parameter as its first argument"));
                    break;
                }
            }
            models.add(new MethodModel(
                    candidate,
                    stack.getName().getIdentifier(),
                    player.getName().getIdentifier(),
                    hand.getName().getIdentifier(),
                    superCalls
            ));
        }

        if (!blockers.isEmpty()) {
            return new Result(List.of(), blockers);
        }

        for (MethodModel model : models) {
            rewriteMethod(model, rewrite);
        }
        rewriteResultTypeImports(unit, rewrite);
        return new Result(
                List.of(ID + " converted " + models.size()
                        + " useItemOn(ItemStack, BlockState, Level, BlockPos, Player, InteractionHand, BlockHitResult) method(s)"),
                List.of()
        );
    }

    private static String validate(MethodDeclaration method) {
        if (!method.getName().getIdentifier().equals("useItemOn")) {
            return "ItemInteractionResult is returned by a method other than useItemOn";
        }
        if (method.getBody() == null || Modifier.isStatic(method.getModifiers())
                || method.isConstructor() || method.isVarargs() || !method.typeParameters().isEmpty()) {
            return "the useItemOn declaration is not a concrete instance method with a body";
        }
        if (method.parameters().size() != PARAMETERS.size()) {
            return "useItemOn does not have the exact seven-parameter NeoForge signature";
        }
        for (int index = 0; index < PARAMETERS.size(); index++) {
            Object parameter = method.parameters().get(index);
            if (!(parameter instanceof SingleVariableDeclaration variable)
                    || !simpleTypeName(variable.getType()).equals(PARAMETERS.get(index))) {
                return "useItemOn parameter " + (index + 1) + " is not the expected " + PARAMETERS.get(index);
            }
        }
        return null;
    }

    private static void rewriteMethod(MethodModel model, ASTRewrite rewrite) {
        MethodDeclaration method = model.method();
        AST ast = method.getAST();

        rewrite.set(method, MethodDeclaration.NAME_PROPERTY, ast.newSimpleName("use"), null);
        ListRewrite parameters = rewrite.getListRewrite(method, MethodDeclaration.PARAMETERS_PROPERTY);
        parameters.remove((ASTNode) method.parameters().get(0), null);

        ListRewrite modifiers = rewrite.getListRewrite(method, MethodDeclaration.MODIFIERS2_PROPERTY);
        boolean alreadyPublic = false;
        for (Object value : method.modifiers()) {
            if (value instanceof Modifier modifier) {
                if (modifier.isPublic()) {
                    alreadyPublic = true;
                } else if (modifier.isProtected() || modifier.isPrivate()) {
                    modifiers.remove(modifier, null);
                }
            }
        }
        if (!alreadyPublic) {
            modifiers.insertFirst(ast.newModifier(Modifier.ModifierKeyword.PUBLIC_KEYWORD), null);
        }

        VariableDeclarationFragment stackFragment = ast.newVariableDeclarationFragment();
        stackFragment.setName(ast.newSimpleName(model.stackName()));

        MethodInvocation getItemInHand = ast.newMethodInvocation();
        getItemInHand.setExpression(ast.newSimpleName(model.playerName()));
        getItemInHand.setName(ast.newSimpleName("getItemInHand"));
        getItemInHand.arguments().add(ast.newSimpleName(model.handName()));
        stackFragment.setInitializer(getItemInHand);

        VariableDeclarationStatement stackDeclaration = ast.newVariableDeclarationStatement(stackFragment);
        stackDeclaration.setType(ast.newSimpleType(ast.newSimpleName("ItemStack")));
        ListRewrite statements = rewrite.getListRewrite(method.getBody(), Block.STATEMENTS_PROPERTY);
        statements.insertFirst(stackDeclaration, null);

        for (SuperMethodInvocation superCall : model.superCalls()) {
            rewrite.set(
                    superCall,
                    SuperMethodInvocation.NAME_PROPERTY,
                    ast.newSimpleName("use"),
                    null
            );
            rewrite.getListRewrite(superCall, SuperMethodInvocation.ARGUMENTS_PROPERTY)
                    .remove((ASTNode) superCall.arguments().get(0), null);
        }
    }

    private static void rewriteResultTypeImports(CompilationUnit unit, ASTRewrite rewrite) {
        boolean explicitImport = false;
        boolean wildcardImport = false;
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            String name = declaration.getName().getFullyQualifiedName();
            if (declaration.isStatic()) {
                if (name.startsWith(SOURCE_TYPE + ".")) {
                    String suffix = name.substring(SOURCE_TYPE.length() + 1);
                    String target = TARGET_TYPE + "." + mapResultConstant(suffix);
                    rewrite.set(declaration, ImportDeclaration.NAME_PROPERTY, unit.getAST().newName(target), null);
                }
                continue;
            }
            if (!declaration.isOnDemand() && name.equals(SOURCE_TYPE)) {
                explicitImport = true;
                rewrite.set(
                        declaration,
                        ImportDeclaration.NAME_PROPERTY,
                        unit.getAST().newName(TARGET_TYPE),
                        null
                );
            } else if (declaration.isOnDemand() && name.equals("net.minecraft.world")) {
                wildcardImport = true;
            }
        }

        if (!explicitImport && !wildcardImport && usesSimpleResultType(unit)) {
            ImportDeclaration targetImport = unit.getAST().newImportDeclaration();
            targetImport.setName(unit.getAST().newName(TARGET_TYPE));
            rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(targetImport, null);
        }

        AST ast = unit.getAST();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                String name = node.getName().getFullyQualifiedName();
                if (name.equals("ItemInteractionResult") || name.equals(SOURCE_TYPE)) {
                    rewrite.set(node, SimpleType.NAME_PROPERTY,
                            ast.newName(name.equals(SOURCE_TYPE) ? TARGET_TYPE : "InteractionResult"), null);
                }
                return true;
            }

            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() instanceof Name name
                        && (name.getFullyQualifiedName().equals(SOURCE_TYPE)
                        || name.getFullyQualifiedName().equals("ItemInteractionResult"))) {
                    rewrite.set(
                            node,
                            MethodInvocation.EXPRESSION_PROPERTY,
                            unit.getAST().newName(name.getFullyQualifiedName().equals(SOURCE_TYPE)
                                    ? TARGET_TYPE : "InteractionResult"),
                            null
                    );
                }
                return true;
            }

            @Override
            public boolean visit(QualifiedName node) {
                String qualifier = node.getQualifier().getFullyQualifiedName();
                if (qualifier.equals(SOURCE_TYPE) || qualifier.equals("ItemInteractionResult")) {
                    rewrite.set(
                            node,
                            QualifiedName.QUALIFIER_PROPERTY,
                            unit.getAST().newName(qualifier.equals(SOURCE_TYPE)
                                    ? TARGET_TYPE : "InteractionResult"),
                            null
                    );
                    String mappedConstant = mapResultConstant(node.getName().getIdentifier());
                    if (!mappedConstant.equals(node.getName().getIdentifier())) {
                        rewrite.set(node, QualifiedName.NAME_PROPERTY,
                                unit.getAST().newSimpleName(mappedConstant), null);
                    }
                }
                return true;
            }

            @Override
            public boolean visit(FieldAccess node) {
                String qualifier = node.getExpression().toString();
                if (qualifier.equals(SOURCE_TYPE) || qualifier.equals("ItemInteractionResult")) {
                    rewrite.set(
                            node,
                            FieldAccess.EXPRESSION_PROPERTY,
                            unit.getAST().newName(qualifier.equals(SOURCE_TYPE)
                                    ? TARGET_TYPE : "InteractionResult"),
                            null
                    );
                    String mappedConstant = mapResultConstant(node.getName().getIdentifier());
                    if (!mappedConstant.equals(node.getName().getIdentifier())) {
                        rewrite.set(node, FieldAccess.NAME_PROPERTY,
                                unit.getAST().newSimpleName(mappedConstant), null);
                    }
                }
                return true;
            }
        });
    }

    private static boolean hasResultTypeReferences(CompilationUnit unit) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.getName().getFullyQualifiedName().equals(SOURCE_TYPE)
                    && !declaration.isOnDemand()
                    || declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName().startsWith(SOURCE_TYPE + ".")) {
                return true;
            }
        }
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                if (node.getName().getFullyQualifiedName().equals(SOURCE_TYPE)
                        || node.getName().getFullyQualifiedName().equals("ItemInteractionResult")) {
                    found[0] = true;
                    return false;
                }
                return true;
            }

            @Override
            public boolean visit(QualifiedName node) {
                if (node.getQualifier().getFullyQualifiedName().equals(SOURCE_TYPE)
                        || node.getQualifier().getFullyQualifiedName().equals("ItemInteractionResult")) {
                    found[0] = true;
                    return false;
                }
                return true;
            }

            @Override
            public boolean visit(FieldAccess node) {
                String qualifier = node.getExpression().toString();
                if (qualifier.equals(SOURCE_TYPE) || qualifier.equals("ItemInteractionResult")) {
                    found[0] = true;
                    return false;
                }
                return true;
            }
        });
        return found[0];
    }

    private static String mapResultConstant(String name) {
        return switch (name) {
            case "PASS_TO_DEFAULT_BLOCK_INTERACTION" -> "PASS";
            case "SKIP_DEFAULT_BLOCK_INTERACTION" -> "SUCCESS";
            default -> name;
        };
    }

    private static boolean usesSimpleResultType(CompilationUnit unit) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                found[0] |= node.getName().getFullyQualifiedName().equals("ItemInteractionResult");
                return !found[0];
            }
        });
        return found[0];
    }

    private static List<SuperMethodInvocation> superCalls(MethodDeclaration method) {
        List<SuperMethodInvocation> result = new ArrayList<>();
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SuperMethodInvocation node) {
                if (node.getName().getIdentifier().equals("useItemOn")) {
                    result.add(node);
                }
                return true;
            }
        });
        return List.copyOf(result);
    }

    private static String simpleTypeName(Type type) {
        String value = type.toString();
        int separator = value.lastIndexOf('.');
        return separator < 0 ? value : value.substring(separator + 1);
    }

    private static String blocker(CompilationUnit unit, MethodDeclaration method, String reason) {
        return "ItemInteractionResult API at line " + unit.getLineNumber(method.getStartPosition())
                + " needs manual review: " + reason;
    }
}
