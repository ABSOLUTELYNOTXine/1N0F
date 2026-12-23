package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlobalPosFactoryForgeRuleTest {
    @Test
    void rewritesImportedGlobalPosConstructorsToTheForge1201Factory() {
        String source = """
                package example;
                import java.util.Optional;
                import net.minecraft.core.BlockPos;
                import net.minecraft.core.GlobalPos;
                import net.minecraft.resources.ResourceKey;
                import net.minecraft.world.level.Level;

                final class Example {
                    Optional<GlobalPos> locate(ResourceKey<Level> dimension, BlockPos pos) {
                        return Optional.of(new GlobalPos(dimension, pos));
                    }

                    GlobalPos locateAgain(ResourceKey<Level> dimension, BlockPos pos) {
                        return new GlobalPos(dimension, BlockPos.containing(pos));
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("Optional.of(GlobalPos.of(dimension, pos))"), result.source());
        assertTrue(result.source().contains("return GlobalPos.of(dimension, BlockPos.containing(pos))"), result.source());
        assertFalse(result.source().contains("new GlobalPos"), result.source());
        assertEquals(2, result.appliedMappings().stream()
                .filter(value -> value.contains("MC1211_FORGE1201_GLOBAL_POS_FACTORY"))
                .count());
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
    }

    @Test
    void leavesAnUnrelatedSameNamedClassUntouchedWithoutTheMinecraftImport() {
        String source = """
                package example;
                final class GlobalPos {
                    GlobalPos(int x, int y) {}
                }
                final class Example {
                    GlobalPos create() {
                        return new GlobalPos(1, 2);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
    }

    @Test
    void reportsUnsupportedGlobalPosConstructorArityInsteadOfGuessing() {
        String source = """
                package example;
                import net.minecraft.core.GlobalPos;
                final class Example {
                    GlobalPos create(Object value) {
                        return new GlobalPos(value);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("expected exactly (ResourceKey<Level>, BlockPos)")));
    }

    private static MigrationProfile profile() {
        return new MigrationProfile(
                "mc-1.21.1-neoforge-to-1.20.1-forge",
                "Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }
}
