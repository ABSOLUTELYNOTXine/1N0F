package net.hecco.subterrous.registry;

import net.hecco.subterrous.Subterrous;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.Arrays;
import java.util.Set;
import java.util.function.Supplier;

public final class STRegistries {
    private static final String MOD_ID = Subterrous.MOD_ID;

    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, MOD_ID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MOD_ID);
    private static final DeferredRegister<SimpleParticleType> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, MOD_ID);
    private static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, MOD_ID);
    private static final DeferredRegister<PoiType> POI_TYPES =
            DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    private STRegistries() {
    }

    public static void registerAll(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITY_TYPES.register(modBus);
        BLOCK_ENTITY_TYPES.register(modBus);
        SOUND_EVENTS.register(modBus);
        PARTICLE_TYPES.register(modBus);
        MOB_EFFECTS.register(modBus);
        POI_TYPES.register(modBus);
        CREATIVE_TABS.register(modBus);
    }

    public static <T extends Block> RegistryObject<T> registerBlock(String id, Supplier<T> block) {
        RegistryObject<T> registered = BLOCKS.register(id, block);
        ITEMS.register(id, () -> new BlockItem(registered.get(), new Item.Properties()));
        return registered;
    }

    public static <T extends Block> RegistryObject<T> registerBlock(
            String id,
            Supplier<T> block,
            Item.Properties itemProperties
    ) {
        RegistryObject<T> registered = BLOCKS.register(id, block);
        ITEMS.register(id, () -> new BlockItem(registered.get(), itemProperties));
        return registered;
    }

    public static <T extends Block> RegistryObject<T> registerBlockNoItem(String id, Supplier<T> block) {
        return BLOCKS.register(id, block);
    }

    public static <T extends Item> RegistryObject<T> registerItem(String id, Supplier<T> item) {
        return ITEMS.register(id, item);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <T extends EntityType<?>> RegistryObject<T> registerEntityType(String id, Supplier<T> type) {
        return (RegistryObject<T>) (RegistryObject<?>) ENTITY_TYPES.register(id, type);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <T extends BlockEntity> RegistryObject<BlockEntityType<T>> registerBlockEntityType(
            String id,
            Supplier<BlockEntityType<T>> type
    ) {
        return (RegistryObject<BlockEntityType<T>>) (RegistryObject<?>) BLOCK_ENTITY_TYPES.register(id, type);
    }

    @FunctionalInterface
    public interface BlockEntitySupplier<T extends BlockEntity> {
        T create(BlockPos position, BlockState state);
    }

    @SafeVarargs
    public static <T extends BlockEntity> BlockEntityType<T> createBlockEntity(
            BlockEntitySupplier<T> factory,
            Supplier<Block>... validBlocks
    ) {
        Block[] blocks = Arrays.stream(validBlocks).map(Supplier::get).toArray(Block[]::new);
        return BlockEntityType.Builder.of(factory::create, blocks).build(null);
    }

    public static RegistryObject<SoundEvent> registerSound(String id, Supplier<SoundEvent> sound) {
        return SOUND_EVENTS.register(id, sound);
    }

    public static RegistryObject<SimpleParticleType> registerSimpleParticle(String id) {
        return PARTICLE_TYPES.register(id, () -> new SimpleParticleType(false));
    }

    public static RegistryObject<MobEffect> registerEffect(String id, Supplier<MobEffect> effect) {
        return MOB_EFFECTS.register(id, effect);
    }

    public static RegistryObject<PoiType> registerPoiType(
            String id,
            Set<BlockState> states,
            int maxTickets,
            int validRange
    ) {
        return POI_TYPES.register(id, () -> new PoiType(states, maxTickets, validRange));
    }

    public static RegistryObject<CreativeModeTab> registerCreativeTab(
            String id,
            Supplier<CreativeModeTab> tab
    ) {
        return CREATIVE_TABS.register(id, tab);
    }
}
