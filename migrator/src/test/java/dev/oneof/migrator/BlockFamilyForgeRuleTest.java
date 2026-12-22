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
                    public SubterrousNeoforge(IEventBus eventBus) {
                        Subterrous.init();
                    }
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

    @Test
    void mapsVerifiedNexusPublicDoorConstructorToForgeVanillaDoorBlock() {
        String source = """
                package net.hecco.subterrous.registry.content;
                import net.hecco.nexuslib.lib.publicBlocks.PublicDoorBlock;
                import net.hecco.subterrous.registry.misc.STBlockItemRegistries;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import java.util.function.Supplier;

                final class STBlocks {
                    static final Supplier<Block> ROOTWOOD_DOOR = () -> new PublicDoorBlock(
                            STBlockItemRegistries.BlockSetTypes.ROOTWOOD,
                            BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_DOOR));
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("import net.minecraft.world.level.block.DoorBlock;"));
        assertTrue(result.source().contains("new DoorBlock("));
        assertTrue(result.source().contains("BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_DOOR)"));
        assertTrue(result.source().contains("STBlockItemRegistries.BlockSetTypes.ROOTWOOD"));
        assertTrue(result.source().indexOf("BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_DOOR)")
                < result.source().indexOf("STBlockItemRegistries.BlockSetTypes.ROOTWOOD"));
        assertFalse(result.source().contains("PublicDoorBlock"));
        assertFalse(result.source().contains("net.hecco.nexuslib.lib.publicBlocks"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_PUBLIC_DOOR_BLOCK")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsUnknownPublicDoorConstructorShapesBlocked() {
        String source = """
                package example;
                import net.hecco.nexuslib.lib.publicBlocks.PublicDoorBlock;

                class UnknownDoor {
                    Object create(Object properties, Object blockSetType) {
                        return new PublicDoorBlock(properties, blockSetType, true);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("new PublicDoorBlock(properties, blockSetType, true)"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("PublicDoorBlock construction")));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(value -> value.startsWith("MC1211_FORGE1201_PUBLIC_DOOR_BLOCK")));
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

    @Test
    void mapsAuditedNexusRegistryHelpersToLocalForgeDeferredRegisters() {
        String source = """
                package net.hecco.subterrous.registry.content;
                import net.hecco.nexuslib.platform.NLServices;
                import net.hecco.nexuslib.platform.services.NLRegistryHelper;
                import net.hecco.subterrous.Subterrous;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.minecraft.world.entity.EntityType;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.level.block.entity.BlockEntity;
                import net.minecraft.world.level.block.entity.BlockEntityType;
                import net.minecraft.world.level.block.Block;
                import java.util.function.Supplier;

                final class STRegistryCalls {
                    static Supplier<Item> item = NLServices.REGISTRY.registerItem(Subterrous.MOD_ID, "item", Item::new);
                    static Supplier<EntityType<?>> entity = NLServices.REGISTRY.registerEntityType(Subterrous.MOD_ID, "entity", () -> null);
                    static Supplier<BlockEntityType<?>> blockEntity = NLServices.REGISTRY.registerBlockEntityType(
                            Subterrous.MOD_ID, "entity", () -> NLServices.REGISTRY.createBlockEntity(
                                    (NLRegistryHelper.BlockEntitySupplier<BlockEntity>) (pos, state) -> null,
                                    new Supplier[]{() -> null}));
                    static void poi() {
                        NLServices.REGISTRY.registerPoiType(Subterrous.MOD_ID, "poi", java.util.Set.<net.minecraft.world.level.block.state.BlockState>of(), 1, 1);
                    }
                    static void creativeTab() {
                        NLServices.REGISTRY.register(Subterrous.MOD_ID, "tab", BuiltInRegistries.CREATIVE_MODE_TAB, () -> null);
                    }
                    static void sound() {
                        NLServices.REGISTRY.register(Subterrous.MOD_ID, "sound", BuiltInRegistries.SOUND_EVENT, () -> null);
                    }
                    static void particle() {
                        NLServices.REGISTRY.registerParticleType(Subterrous.MOD_ID, "particle");
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("STRegistries.registerItem("), result.source());
        assertTrue(result.source().contains("STRegistries.registerEntityType("), result.source());
        assertTrue(result.source().contains("STRegistries.registerBlockEntityType("), result.source());
        assertTrue(result.source().contains("STRegistries.createBlockEntity("), result.source());
        assertTrue(result.source().contains("STRegistries.registerPoiType("), result.source());
        assertTrue(result.source().contains("STRegistries.registerCreativeTab("), result.source());
        assertTrue(result.source().contains("STRegistries.registerSound("), result.source());
        assertTrue(result.source().contains("STRegistries.registerSimpleParticle("), result.source());
        assertTrue(result.source().contains("import net.hecco.subterrous.registry.STRegistries;"), result.source());
        assertFalse(result.source().contains("NLServices.REGISTRY"), result.source());
        assertFalse(result.source().contains("NLRegistryHelper"), result.source());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
    }


}
