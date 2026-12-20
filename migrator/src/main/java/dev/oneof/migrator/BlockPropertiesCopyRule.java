package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class BlockPropertiesCopyRule {
    private static final String ID = "MC1211_FORGE1201_BLOCK_PROPERTIES_COPY_FACTORY";
    private static final String BLOCK_BEHAVIOUR =
            "net.minecraft.world.level.block.state.BlockBehaviour";
    private static final String PROPERTIES = BLOCK_BEHAVIOUR + ".Properties";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return List.of();
        }

        boolean hasBlockBehaviourImport = hasImport(unit, BLOCK_BEHAVIOUR);
        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (!node.getName().getIdentifier().equals("ofFullCopy")
                        || node.arguments().size() != 1
                        || !isBlockPropertiesReceiver(node.getExpression(), hasBlockBehaviourImport)) {
                    return true;
                }

                rewrite.set(node, MethodInvocation.NAME_PROPERTY, ast.newSimpleName("copy"), null);
                int line = unit.getLineNumber(node.getStartPosition());
                applied.add(ID + " at line " + line
                        + ": BlockBehaviour.Properties.ofFullCopy -> copy");
                return true;
            }
        });

        return List.copyOf(applied);
    }

    private static boolean isBlockPropertiesReceiver(Expression receiver, boolean hasBlockBehaviourImport) {
        if (receiver == null) {
            return false;
        }
        boolean[] found = {false};
        receiver.accept(new ASTVisitor() {
            @Override
            public boolean visit(org.eclipse.jdt.core.dom.QualifiedName node) {
                String name = node.getFullyQualifiedName();
                if (name.equals(PROPERTIES)
                        || hasBlockBehaviourImport && name.equals("BlockBehaviour.Properties")) {
                    found[0] = true;
                }
                return !found[0];
            }
        });
        return found[0];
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
}
