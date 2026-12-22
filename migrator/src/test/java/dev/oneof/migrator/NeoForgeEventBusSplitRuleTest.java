package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.SymbolMapping;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NeoForgeEventBusSplitRuleTest {
    @Test
    void routesVerifiedModBusHandlersSeparatelyFromForgeGameBusHandlers() {
        String source = """
                package net.hecco.subterrous;

                import net.neoforged.bus.api.SubscribeEvent;
                import net.neoforged.fml.common.EventBusSubscriber;
                import net.neoforged.fml.event.config.ModConfigEvent;
                import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
                import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
                import net.neoforged.neoforge.event.entity.player.PlayerEvent;

                @EventBusSubscriber(modid = Subterrous.MOD_ID)
                public class NeoForgeEvents {
                    @SubscribeEvent
                    public static void onRegisterSpawnRestrictions(RegisterSpawnPlacementsEvent event) {
                    }

                    @SubscribeEvent
                    public static void onModifyEntityAttributes(EntityAttributeModificationEvent event) {
                    }

                    @SubscribeEvent
                    public static void onLoad(ModConfigEvent.Loading event) {
                    }

                    @SubscribeEvent
                    public static void onReload(ModConfigEvent.Reloading event) {
                    }

                    @SubscribeEvent
                    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(
                result.source().contains("public static final class SubterrousModBusEvents"),
                "Expected generated Mod-bus subscriber.\nMappings: " + result.appliedMappings()
                        + "\nUnresolved: " + result.unresolvedApis()
                        + "\nTransformed source:\n" + result.source()
        );
        assertTrue(result.source().contains("net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD"));
        assertTrue(result.source().contains("net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE"));
        assertTrue(result.source().contains("onRegisterSpawnRestrictions(SpawnPlacementRegisterEvent event)"));
        assertTrue(result.source().contains("onModifyEntityAttributes(EntityAttributeModificationEvent event)"));
        assertTrue(result.source().contains("onLoad(ModConfigEvent.Loading event)"));
        assertTrue(result.source().contains("onReload(ModConfigEvent.Reloading event)"));
        assertTrue(result.source().contains("onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event)"));
        assertTrue(result.source().contains("import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;"));
        assertTrue(result.source().contains("import net.minecraftforge.event.entity.EntityAttributeModificationEvent;"));
        assertFalse(result.source().contains("net.neoforged."));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_EVENT_BUS_ROUTING")));
    }

    @Test
    void refusesUnverifiedOrNonStaticModBusHandlersWithoutMovingAnything() {
        String source = """
                package net.hecco.subterrous;

                import net.neoforged.bus.api.SubscribeEvent;
                import net.neoforged.fml.common.EventBusSubscriber;
                import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;

                @EventBusSubscriber(modid = Subterrous.MOD_ID)
                public class NeoForgeEvents {
                    @SubscribeEvent
                    public void onModifyEntityAttributes(EntityAttributeModificationEvent event) {
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty());
        assertFalse(result.source().contains("SubterrousModBusEvents"));
        assertTrue(result.source().contains("onModifyEntityAttributes(EntityAttributeModificationEvent event)"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("not a static @SubscribeEvent method")));
    }

    @Test
    void splitsClientOnlyModBusHandlersAndRetainsForgeClientGameBusHandlers() {
        String source = """
                package net.hecco.subterrous;

                import net.neoforged.api.distmarker.Dist;
                import net.neoforged.bus.api.SubscribeEvent;
                import net.neoforged.fml.common.EventBusSubscriber;
                import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
                import net.neoforged.neoforge.client.event.*;

                @EventBusSubscriber(modid = Subterrous.MOD_ID, value = Dist.CLIENT)
                public class NeoForgeClientEvents {
                    @SubscribeEvent
                    public static void onClientSetup(FMLClientSetupEvent event) {
                    }

                    @SubscribeEvent
                    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
                    }

                    @SubscribeEvent
                    public static void onClientConnection(ClientPlayerNetworkEvent.LoggingIn event) {
                    }

                    @SubscribeEvent
                    public static void onDisplayTooltip(AddAttributeTooltipsEvent event) {
                        ItemStack stack = event.getStack();
                        ItemAttributeModifiers modifiers = stack.getAttributeModifiers();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.source().contains("public static final class SubterrousClientModBusEvents"), result.source());
        assertTrue(result.source().contains("net.minecraftforge.client.event.*"), result.source());
        assertTrue(result.source().contains("FMLClientSetupEvent event"), result.source());
        assertTrue(result.source().contains("EntityRenderersEvent.RegisterRenderers event"), result.source());
        assertTrue(result.source().contains("ClientPlayerNetworkEvent.LoggingIn event"), result.source());
        assertTrue(result.source().contains("value = Dist.CLIENT") || result.source().contains("value=Dist.CLIENT"),
                result.source());
        assertTrue(result.source().contains("Bus.MOD"), result.source());
        assertTrue(result.source().contains("Bus.FORGE"), result.source());
        assertFalse(result.source().contains("onDisplayTooltip"));
        assertFalse(result.source().contains("AddAttributeTooltipsEvent"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_EVENT_BUS_ROUTING")));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_REMOVE_EMPTY_ATTRIBUTE_TOOLTIP_HANDLER")));
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
    }

    private static MigrationProfile profile() {
        return new MigrationProfile(
                "mc-1.21.1-neoforge-to-1.20.1-forge",
                "Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping(
                                "net.neoforged.bus.api.SubscribeEvent",
                                "net.minecraftforge.eventbus.api.SubscribeEvent",
                                "CONSERVATIVE",
                                "Exact event subscription annotation type."
                        ),
                        new SymbolMapping(
                                "net.neoforged.fml.common.EventBusSubscriber",
                                "net.minecraftforge.fml.common.Mod.EventBusSubscriber",
                                "CONSERVATIVE",
                                "Forge automatic subscriber annotation."
                        ),
                        new SymbolMapping(
                                "net.neoforged.api.distmarker.Dist",
                                "net.minecraftforge.api.distmarker.Dist",
                                "CONSERVATIVE",
                                "Forge physical distribution enum."
                        ),
                        new SymbolMapping(
                                "net.neoforged.fml.event.lifecycle.FMLClientSetupEvent",
                                "net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent",
                                "CONSERVATIVE",
                                "Forge client setup lifecycle event."
                        ),
                        new SymbolMapping(
                                "net.neoforged.neoforge.client.event",
                                "net.minecraftforge.client.event",
                                "CONSERVATIVE",
                                "Forge 1.20.1 client event package."
                        ),
                        new SymbolMapping(
                                "net.neoforged.fml.event.config.ModConfigEvent",
                                "net.minecraftforge.fml.event.config.ModConfigEvent",
                                "CONSERVATIVE",
                                "Matching Forge config event hierarchy."
                        ),
                        new SymbolMapping(
                                "net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent",
                                "net.minecraftforge.event.entity.EntityAttributeModificationEvent",
                                "CONSERVATIVE",
                                "Matching Forge Mod-bus attribute modification event."
                        ),
                        new SymbolMapping(
                                "net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent",
                                "net.minecraftforge.event.entity.SpawnPlacementRegisterEvent",
                                "CONSERVATIVE",
                                "Matching Forge Mod-bus spawn placement registration event."
                        ),
                        new SymbolMapping(
                                "net.neoforged.neoforge.event.entity.player.PlayerEvent",
                                "net.minecraftforge.event.entity.player.PlayerEvent",
                                "CONSERVATIVE",
                                "Matching Forge game-bus player event."
                        )
                ),
                List.of()
        );
    }
}
