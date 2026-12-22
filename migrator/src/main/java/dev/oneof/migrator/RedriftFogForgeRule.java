package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.InfixExpression;
import org.eclipse.jdt.core.dom.Initializer;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Statement;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class RedriftFogForgeRule {
    private static final String ID = "MC1211_FORGE1201_REDRIFT_FOG_RENDERER";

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

        if (hasType(unit, "RedriftedFogFunction")) {
            return removeInaccessibleFogFunction(unit, rewrite);
        }
        if (hasType(unit, "FogRendererMixin")) {
            return adaptFogRendererMixin(unit, rewrite);
        }
        return new Result(List.of(), List.of());
    }

    private static Result removeInaccessibleFogFunction(CompilationUnit unit, ASTRewrite rewrite) {
        List<TypeDeclaration> matches = findTypes(unit, "RedriftedFogFunction");
        if (matches.size() != 1 || unit.types().size() != 1) {
            return blocked("RedriftedFogFunction must be the only top-level type in its source file");
        }

        rewrite.remove(matches.getFirst(), null);
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            imports.remove((ASTNode) value, null);
        }
        return new Result(
                List.of(ID + ": removed the NeoForge-only FogRenderer nested-interface implementation; "
                        + "its visible fog calculations are now applied by the Forge mixin"),
                List.of()
        );
    }

    private static Result adaptFogRendererMixin(CompilationUnit unit, ASTRewrite rewrite) {
        List<TypeDeclaration> owners = findTypes(unit, "FogRendererMixin");
        if (owners.size() != 1) {
            return blocked("FogRendererMixin declaration was not unique");
        }
        TypeDeclaration owner = owners.getFirst();

        List<FieldDeclaration> inaccessibleFields = new ArrayList<>();
        List<MethodDeclaration> inaccessibleMethods = new ArrayList<>();
        List<Initializer> staticInitializers = new ArrayList<>();
        for (Object declaration : owner.bodyDeclarations()) {
            if (declaration instanceof FieldDeclaration field
                    && field.getType().toString().contains("MobEffectFogFunction")
                    && containsFragment(field, "MOB_EFFECT_FOG")) {
                inaccessibleFields.add(field);
            } else if (declaration instanceof MethodDeclaration method
                    && method.getName().getIdentifier().equals("getPriorityFogFunction")) {
                inaccessibleMethods.add(method);
            } else if (declaration instanceof Initializer initializer
                    && Modifier.isStatic(initializer.getModifiers())
                    && initializer.getBody().toString().contains("MOB_EFFECT_FOG")
                    && initializer.getBody().toString().contains("RedriftedFogFunction")) {
                staticInitializers.add(initializer);
            }
        }

        if (inaccessibleFields.size() != 1 || inaccessibleMethods.size() != 1
                || staticInitializers.size() != 1) {
            return blocked("the expected MOB_EFFECT_FOG shadow, priority helper, and registration initializer "
                    + "were not all present exactly once");
        }

        List<MethodDeclaration> depthMethods = new ArrayList<>();
        for (MethodDeclaration method : owner.getMethods()) {
            if (method.getName().getIdentifier().equals("subterrous$depthFog")) {
                depthMethods.add(method);
            }
        }
        if (depthMethods.size() != 1 || depthMethods.getFirst().getBody() == null) {
            return blocked("the existing subterrous$depthFog injection was not found exactly once");
        }

        List<MethodInvocation> priorityCalls = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getName().getIdentifier().equals("getPriorityFogFunction")
                        && node.arguments().size() == 2
                        && node.getExpression() == null) {
                    priorityCalls.add(node);
                }
                return true;
            }
        });
        if (priorityCalls.size() != 1) {
            return blocked("the fog-priority query did not match the single verified call site");
        }

        MethodDeclaration depthMethod = depthMethods.getFirst();
        List<SingleVariableDeclaration> inaccessibleParameters = new ArrayList<>();
        for (Object value : depthMethod.parameters()) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
            if (parameter.getType().toString().contains("FogData")) {
                inaccessibleParameters.add(parameter);
            }
        }
        if (inaccessibleParameters.size() != 1) {
            return blocked("the obsolete FogData local parameter was not found exactly once");
        }

        AST ast = unit.getAST();
        rewrite.remove(inaccessibleFields.getFirst(), null);
        rewrite.remove(inaccessibleMethods.getFirst(), null);
        rewrite.remove(staticInitializers.getFirst(), null);
        rewrite.getListRewrite(depthMethod, MethodDeclaration.PARAMETERS_PROPERTY)
                .remove(inaccessibleParameters.getFirst(), null);

        InfixExpression effectCheck = effectCheck(ast,
                (Expression) priorityCalls.getFirst().arguments().get(0));
        rewrite.replace(priorityCalls.getFirst(), effectCheck, null);

        List<Statement> fogStatements = parseFogStatements(ast);
        ListRewrite methodStatements = rewrite.getListRewrite(
                depthMethod.getBody(), org.eclipse.jdt.core.dom.Block.STATEMENTS_PROPERTY);
        for (int index = fogStatements.size() - 1; index >= 0; index--) {
            methodStatements.insertFirst(fogStatements.get(index), null);
        }

        removeImport(unit, rewrite, "net.hecco.subterrous.definition.effect.RedriftedFogFunction");
        removeImport(unit, rewrite, "com.llamalad7.mixinextras.sugar.Local");
        removeImport(unit, rewrite, "java.util.ArrayList");
        removeImport(unit, rewrite, "java.util.List");

        return new Result(
                List.of(ID + ": replaced the inaccessible FogRenderer nested function with equivalent "
                        + "Forge 1.20.1 RenderSystem fog start/end calculations and preserved the cave-fog blend order"),
                List.of()
        );
    }

    private static InfixExpression effectCheck(AST ast, Expression entityExpression) {
        MethodInvocation blindness = hasEffect(ast, entityExpression, "BLINDNESS");
        MethodInvocation darkness = hasEffect(ast, entityExpression, "DARKNESS");
        MethodInvocation redFever = hasEffect(ast, entityExpression, "STEffects.RED_FEVER");

        InfixExpression expression = ast.newInfixExpression();
        expression.setLeftOperand(blindness);
        expression.setOperator(InfixExpression.Operator.CONDITIONAL_OR);
        expression.setRightOperand(darkness);
        expression.extendedOperands().add(redFever);
        return expression;
    }

    private static MethodInvocation hasEffect(AST ast, Expression receiver, String effect) {
        MethodInvocation call = ast.newMethodInvocation();
        call.setExpression((Expression) ASTNode.copySubtree(ast, receiver));
        call.setName(ast.newSimpleName("hasEffect"));
        String effectName = effect.startsWith("STEffects.")
                ? effect
                : "net.minecraft.world.effect.MobEffects." + effect;
        call.arguments().add(ast.newName(effectName));
        return call;
    }

    private static List<Statement> parseFogStatements(AST targetAst) {
        String source = """
                class OneOfRedriftFogSnippet {
                    void apply(Camera camera, float farPlaneDistance, float partialTick) {
                        if (camera.getFluidInCamera() == FogType.NONE
                                && camera.getEntity() instanceof LivingEntity) {
                            LivingEntity redriftEntity = (LivingEntity) camera.getEntity();
                            if (redriftEntity.getEffect(STEffects.RED_FEVER) != null) {
                                float eased = redriftEntity.getEffect(STEffects.RED_FEVER)
                                        .getBlendFactor(redriftEntity, partialTick);
                                float blend = 1.0F - (1.0F - eased) * (1.0F - eased);
                                float fogStart = Mth.lerp(
                                        blend,
                                        farPlaneDistance - Mth.clamp(farPlaneDistance / 10.0F, 4.0F, 64.0F),
                                        0.0F
                                );
                                float fogEnd = Mth.lerp(
                                        blend,
                                        farPlaneDistance,
                                        200 / Mth.clamp(
                                                (redriftEntity.getEffect(STEffects.RED_FEVER).getAmplifier() * 4) + 4,
                                                8,
                                                64
                                        )
                                );
                                RenderSystem.setShaderFogStart(fogStart);
                                RenderSystem.setShaderFogEnd(fogEnd);
                            }
                        }
                    }
                }
                """;
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setSource(source.toCharArray());
        CompilationUnit parsed = (CompilationUnit) parser.createAST(null);
        TypeDeclaration type = (TypeDeclaration) parsed.types().getFirst();
        MethodDeclaration method = type.getMethods()[0];
        List<Statement> result = new ArrayList<>();
        for (Object value : method.getBody().statements()) {
            result.add((Statement) ASTNode.copySubtree(targetAst, (ASTNode) value));
        }
        return result;
    }

    private static List<TypeDeclaration> findTypes(CompilationUnit unit, String name) {
        List<TypeDeclaration> result = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals(name)) {
                    result.add(node);
                }
                return true;
            }
        });
        return result;
    }

    private static boolean hasType(CompilationUnit unit, String name) {
        return !findTypes(unit, name).isEmpty();
    }

    private static boolean containsFragment(FieldDeclaration field, String name) {
        return field.fragments().stream().anyMatch(value ->
                ((org.eclipse.jdt.core.dom.VariableDeclarationFragment) value)
                        .getName().getIdentifier().equals(name));
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String importName) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic()
                    && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(importName)) {
                imports.remove(declaration, null);
            }
        }
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of("Redrift fog compatibility needs manual review: " + reason));
    }
}
