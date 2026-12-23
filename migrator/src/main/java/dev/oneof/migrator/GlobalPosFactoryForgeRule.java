package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class GlobalPosFactoryForgeRule {
    private static final String ID = "MC1211_FORGE1201_GLOBAL_POS_FACTORY";
    private static final String GLOBAL_POS = "net.minecraft.core.GlobalPos";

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

        boolean hasGlobalPosImport = hasGlobalPosImport(unit);
        List<ClassInstanceCreation> constructions = new ArrayList<>();
        List<String> blockers = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(ClassInstanceCreation node) {
                if (!isGlobalPosCreation(node, hasGlobalPosImport)) {
                    return true;
                }
                if (node.arguments().size() != 2) {
                    blockers.add("GlobalPos constructor at line " + unit.getLineNumber(node.getStartPosition())
                            + " needs manual review: expected exactly (ResourceKey<Level>, BlockPos)");
                    return true;
                }
                constructions.add(node);
                return true;
            }
        });

        if (constructions.isEmpty()) {
            return new Result(List.of(), blockers);
        }

        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();
        for (ClassInstanceCreation construction : constructions) {
            boolean qualified = construction.getType().toString().equals(GLOBAL_POS);
            MethodInvocation factory = ast.newMethodInvocation();
            factory.setExpression(qualified ? ast.newName(GLOBAL_POS) : ast.newSimpleName("GlobalPos"));
            factory.setName(ast.newSimpleName("of"));
            for (Object argument : construction.arguments()) {
                factory.arguments().add(ASTNode.copySubtree(ast, (ASTNode) argument));
            }
            rewrite.replace(construction, factory, null);
            applied.add(ID + " at line " + unit.getLineNumber(construction.getStartPosition())
                    + ": replaced the private GlobalPos constructor with the 1.20.1 GlobalPos.of factory");
        }

        return new Result(applied, blockers);
    }

    private static boolean isGlobalPosCreation(ClassInstanceCreation creation, boolean hasGlobalPosImport) {
        if (!(creation.getType() instanceof SimpleType simpleType)) {
            return false;
        }
        String name = simpleType.getName().getFullyQualifiedName();
        return name.equals(GLOBAL_POS) || hasGlobalPosImport && name.equals("GlobalPos");
    }

    private static boolean hasGlobalPosImport(CompilationUnit unit) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (declaration.isStatic()) {
                continue;
            }
            String name = declaration.getName().getFullyQualifiedName();
            if (!declaration.isOnDemand() && name.equals(GLOBAL_POS)
                    || declaration.isOnDemand() && name.equals("net.minecraft.core")) {
                return true;
            }
        }
        return false;
    }
}
