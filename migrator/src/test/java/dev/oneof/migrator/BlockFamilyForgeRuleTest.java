package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockFamilyForgeRuleTest {
    @Test
    void mapsBlockFamilyTypesAndSubterrousBlockRegistrationsToLocalForgeSupport() {
        String source = """
                package net.hecco.subterrous.registry.content;
                import net.hecco.nexuslib.lib.blockFamilyCreator.BlockFamilyCreator;
                import net.hecco.nexuslib.lib.blockFamilyCreator.Mineables;
                import net.hecco.nexuslib.lib.blockFamilyCreator.MinMiningToolTier;
                import net.hecco.nexuslib.platform.NLServices;
                import net.hecco.subterrous.Subterrous;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import java.util.function.Supplier;

                final class STBlocks {
                    static final BlockFamilyCreator FAMILY = new BlockFamilyCreator(
                            Subterrous.MOD_ID, "test", () -> BlockBehaviour.Properties.of())
                            .block("", "", "test", Mineables.PICKAXE, true)
                            .stairs()
                            .slab();

                    static Supplier<Block> registerBlock(String id, Supplier<Block> block) {
                        return NLServices.REGISTRY.registerBlock(Subterrous.MOD_ID, id, block);
                    }

                    static Supplier<Block> registerBlockNoItem(String id, Supplier<Block> block) {
                        return NLServices.REGISTRY.registerBlockNoItem(Subterrous.MOD_ID, id, block);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("import net.hecco.subterrous.registry.STBlockFamilyCreator;"));
        assertTrue(result.source().contains("import net.hecco.subterrous.registry.Mineables;"));
        assertTrue(result.source().contains("import net.hecco.subterrous.registry.MinMiningToolTier;"));
        assertTrue(result.source().contains("STBlockFamilyCreator FAMILY = new STBlockFamilyCreator"));
        assertTrue(result.source().contains("STRegistries.registerBlock(id, block)"));
        assertTrue(result.source().contains("STRegistries.registerBlockNoItem(id, block)"));
        assertFalse(result.source().contains("net.hecco.nexuslib"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith(BlockFamilyForgeSupport.MAPPING_PREFIX)));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void attachesDeferredBlockAndItemRegistriesToTheForgeModEventBus() {
        String source = """
                package net.hecco.subterrous;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.fml.common.Mod;

                @Mod(Subterrous.MOD_ID)
                final class SubterrousNeoforge {
                    SubterrousNeoforge(IEventBus eventBus) {
                        Subterrous.init();
                        eventBus.addListener(this::clientSetup);
                    }
                    private void clientSetup(Object event) {}
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("STRegistries.registerAll(eventBus)"));
        assertTrue(result.source().contains("import net.hecco.subterrous.registry.STRegistries;"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.contains("attached block and item DeferredRegisters")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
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
