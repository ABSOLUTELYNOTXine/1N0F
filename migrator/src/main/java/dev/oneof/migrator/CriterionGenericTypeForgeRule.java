package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class CriterionGenericTypeForgeRule {
    private static final String ID = "MC1211_FORGE1201_CRITERION_GENERIC";

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || !hasExactCriterionImport(unit)) {
            return new Result(List.of(), List.of());
        }

        List<String> applied = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(ParameterizedType node) {
                String typeName = node.getType().toString();
                if (!typeName.equals("Criterion")
                        && !typeName.equals("net.minecraft.advancements.Criterion")) {
                    return true;
                }
                if (node.typeArguments().size() != 1) {
                    blockers.add("Criterion at line " + unit.getLineNumber(node.getStartPosition())
                            + " has an unsupported generic arity; expected one source criterion instance type.");
                    return false;
                }

                Type rawType = (Type) ASTNode.copySubtree(node.getAST(), node.getType());
                rewrite.replace(node, rawType, null);
                applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition())
                        + ": removed the source-only Criterion<T> type argument");
                return false;
            }
        });
        return new Result(applied, blockers);
    }

    private static boolean hasExactCriterionImport(CompilationUnit unit) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName()
                    .equals("net.minecraft.advancements.Criterion")) {
                return true;
            }
        }
        return false;
    }
}
