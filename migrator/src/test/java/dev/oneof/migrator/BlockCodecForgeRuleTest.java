package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockCodecForgeRuleTest {
    @Test
    void removesExactBlockMapCodecFieldAndGetterForForge1201() {
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.Block;

                final class GlassBulbBlock extends Block {
                    public static final MapCodec<GlassBulbBlock> CODEC = simpleCodec(GlassBulbBlock::new);

                    public GlassBulbBlock(Properties properties) {
                        super(properties);
                    }

                    public MapCodec<GlassBulbBlock> codec() {
                        return CODEC;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertFalse(result.source().contains("MapCodec"), result.source());
        assertFalse(result.source().contains("CODEC"), result.source());
        assertTrue(result.source().contains("class GlassBulbBlock extends Block"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.contains("MC1211_FORGE1201_REMOVE_BLOCK_MAPCODEC")));
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
    }

    @Test
    void leavesMapCodecOnNonBlockClassesUntouched() {
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;

                final class CustomCodecOwner {
                    public static final MapCodec<CustomCodecOwner> CODEC = createCodec();
                    public MapCodec<CustomCodecOwner> codec() {
                        return CODEC;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
    }

    @Test
    void reportsBlockCodecPatternsItCannotSafelyRewrite() {
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.Block;

                final class GlassBulbBlock extends Block {
                    public static final MapCodec<GlassBulbBlock> CODEC = customCodec();
                    public MapCodec<GlassBulbBlock> codec() {
                        return buildCodec();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("left unchanged for manual review")));
    }

    @Test
    void preservesMapCodecImportWhenOtherMembersStillUseIt() {
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.Block;

                final class GlassBulbBlock extends Block {
                    private static final MapCodec<?> OTHER_CODEC = createOtherCodec();
                    public static final MapCodec<GlassBulbBlock> CODEC = simpleCodec(GlassBulbBlock::new);
                    public MapCodec<GlassBulbBlock> codec() {
                        return CODEC;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("MapCodec<?> OTHER_CODEC"), result.source());
        assertTrue(result.source().contains("import com.mojang.serialization.MapCodec;"), result.source());
        assertFalse(result.source().contains("MapCodec<GlassBulbBlock> CODEC"), result.source());
        assertFalse(result.source().contains("MapCodec<GlassBulbBlock> codec()"), result.source());
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
    }

    @Test
    void leavesUnreviewedBlockSubclassesUntouched() {
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.Block;

                final class UnreviewedBlock extends Block {
                    public static final MapCodec<UnreviewedBlock> CODEC = simpleCodec(UnreviewedBlock::new);
                    public MapCodec<UnreviewedBlock> codec() {
                        return CODEC;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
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
