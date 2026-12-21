package dev.oneof.generated.compat.nexuslib;

import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class GeneratedNexusClient {
    private GeneratedNexusClient() {
    }

    public static void setBlockRenderType(Block block, RenderType renderType) {
        ItemBlockRenderTypes.setRenderLayer(block, renderType);
    }

    public static void registerItemModelPredicate(
            Item item, ResourceLocation name, ClampedItemPropertyFunction property) {
        ItemProperties.register(item, name, property);
    }

    public static <T extends ParticleOptions> void registerParticle(
            ParticleType<T> type, ParticleProvider<T> provider) {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (RegisterParticleProvidersEvent event) -> event.registerSpecial(type, provider));
    }
}
