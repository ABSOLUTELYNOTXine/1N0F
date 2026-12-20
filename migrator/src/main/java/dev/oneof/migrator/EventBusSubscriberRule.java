package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class EventBusSubscriberRule {
    private static final String ID = "MC1211_FORGE1201_EVENT_BUS_SUBSCRIBER_BUS";

    List<String> apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return List.of();
        }

        List<String> applied = new ArrayList<>();
        AST ast = unit.getAST();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(QualifiedName node) {
                String value = node.getFullyQualifiedName();
                String target = switch (value) {
                    case "Bus.GAME" -> "Bus.FORGE";
                    case "EventBusSubscriber.Bus.GAME" -> "EventBusSubscriber.Bus.FORGE";
                    case "net.neoforged.fml.common.EventBusSubscriber.Bus.GAME" ->
                            "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE";
                    default -> null;
                };
                if (target == null) {
                    return true;
                }

                rewrite.replace(node, ast.newName(target), null);
                applied.add(ID + " at line " + unit.getLineNumber(node.getStartPosition())
                        + ": " + value + " -> " + target);
                return true;
            }
        });
        return List.copyOf(applied);
    }
}
