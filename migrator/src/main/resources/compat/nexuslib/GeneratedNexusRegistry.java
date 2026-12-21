package dev.oneof.generated.compat.nexuslib;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.serialization.MapCodec;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraftforge.common.util.MutableHashedLinkedMap;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public final class GeneratedNexusRegistry {
    private GeneratedNexusRegistry() {
    }

    private static <T> DeferredRegister<T> attach(DeferredRegister<T> register) {
        register.register(FMLJavaModLoadingContext.get().getModEventBus());
        return register;
    }

    private static <T> DeferredRegister<T> forge(IForgeRegistry<T> registry, String modId) {
        return attach(DeferredRegister.create(registry, modId));
    }

    private static <T> DeferredRegister<T> vanilla(Registry<T> registry, String modId) {
        return attach(DeferredRegister.create(registry.key(), modId));
    }

    public static <T> Supplier<T> register(String modId, String id, Registry<T> registry, Supplier<T> supplier) {
        return vanilla(registry, modId).register(id, supplier);
    }

    public static <T> Holder<T> registerForHolder(
            String modId, String id, Registry<T> registry, Supplier<T> value) {
        RegistryObject<T> registered = vanilla(registry, modId).register(id, value);
        return registered.getHolder().orElseThrow(() ->
                new IllegalStateException("Forge did not create a holder for " + modId + ":" + id));
    }

    public static <T extends Block> Supplier<T> registerBlock(String modId, String id, Supplier<T> block) {
        RegistryObject<T> registered = forge(ForgeRegistries.BLOCKS, modId).register(id, block);
        forge(ForgeRegistries.ITEMS, modId).register(id, () -> new BlockItem(registered.get(), new Item.Properties()));
        return registered;
    }

    public static <T extends Block> Supplier<T> registerBlock(
            String modId, String id, Supplier<T> block, Item.Properties itemProperties) {
        RegistryObject<T> registered = forge(ForgeRegistries.BLOCKS, modId).register(id, block);
        forge(ForgeRegistries.ITEMS, modId).register(id, () -> new BlockItem(registered.get(), itemProperties));
        return registered;
    }

    public static <T extends Block> Supplier<T> registerBlockNoItem(String modId, String id, Supplier<T> block) {
        return forge(ForgeRegistries.BLOCKS, modId).register(id, block);
    }

    public static <T extends Item> Supplier<T> registerItem(String modId, String id, Supplier<T> item) {
        return forge(ForgeRegistries.ITEMS, modId).register(id, item);
    }

    public static <T extends EntityType<?>> Supplier<T> registerEntityType(String modId, String id, Supplier<T> type) {
        return forge(ForgeRegistries.ENTITY_TYPES, modId).register(id, type);
    }

    public static <T extends BlockEntity> Supplier<BlockEntityType<T>> registerBlockEntityType(
            String modId, String id, Supplier<BlockEntityType<T>> type) {
        return forge(ForgeRegistries.BLOCK_ENTITY_TYPES, modId).register(id, type);
    }

    @SafeVarargs
    public static <T extends BlockEntity> BlockEntityType<T> createBlockEntity(
            NLRegistryHelper.BlockEntitySupplier<T> factory, Supplier<Block>... validBlocks) {
        Block[] blocks = java.util.Arrays.stream(validBlocks).map(Supplier::get).toArray(Block[]::new);
        return BlockEntityType.Builder.of(factory::create, blocks).build(null);
    }

    public static <T extends BlockEntity> BlockEntityType<T> createBlockEntity(
            NLRegistryHelper.BlockEntitySupplier<T> factory, List<Supplier<Block>> validBlocks) {
        Block[] blocks = validBlocks.stream().map(Supplier::get).toArray(Block[]::new);
        return BlockEntityType.Builder.of(factory::create, blocks).build(null);
    }

    public static Supplier<PoiType> registerPoiType(
            String modId, String id, Set<BlockState> states, int maxTickets, int validRange) {
        return forge(ForgeRegistries.POI_TYPES, modId).register(id, () -> new PoiType(states, maxTickets, validRange));
    }

    public static <T extends CriterionTrigger<?>> Supplier<T> registerCriterionTriggerType(
            String modId, String id, Supplier<T> trigger) {
        return vanilla(BuiltInRegistries.TRIGGER_TYPES, modId).register(id, trigger);
    }

    public static <A extends ArgumentType<?>, T extends ArgumentTypeInfo.Template<A>> void registerCommandArgumentType(
            String modId, String id, Class<A> argumentType, ArgumentTypeInfo<A, T> serializer) {
        vanilla(BuiltInRegistries.COMMAND_ARGUMENT_TYPE, modId).register(id, () -> {
            ArgumentTypeInfos.registerByClass(argumentType, serializer);
            return serializer;
        });
    }

    public static <T extends Recipe<?>> Supplier<RecipeSerializer<T>> registerRecipeSerializer(
            String modId, String id, RecipeSerializer<T> serializer) {
        return forge(ForgeRegistries.RECIPE_SERIALIZERS, modId).register(id, () -> serializer);
    }

    public static <T extends Recipe<?>> Supplier<RecipeType<T>> registerRecipeType(String modId, String id) {
        return forge(ForgeRegistries.RECIPE_TYPES, modId)
                .register(id, () -> RecipeType.simple(new net.minecraft.resources.ResourceLocation(modId, id)));
    }

    public static Supplier<SimpleParticleType> registerParticleType(String modId, String id) {
        return forge(ForgeRegistries.PARTICLE_TYPES, modId).register(id, () -> new SimpleParticleType(false));
    }

    public static <T extends Structure> Supplier<StructureType<T>> registerStructureType(
            String modId, String id, Supplier<MapCodec<T>> codec) {
        return vanilla(BuiltInRegistries.STRUCTURE_TYPE, modId).register(id, () -> codec::get);
    }

    public static <T extends StructurePieceType> Supplier<T> registerStructurePiece(
            String modId, String id, Supplier<T> type) {
        return vanilla(BuiltInRegistries.STRUCTURE_PIECE, modId).register(id, type);
    }

    public static <P extends StructureProcessor> Supplier<StructureProcessorType<P>> registerStructureProcessor(
            String modId, String id, Supplier<MapCodec<P>> codec) {
        return vanilla(BuiltInRegistries.STRUCTURE_PROCESSOR, modId).register(id, () -> codec::get);
    }

    public static void registerBuiltInDatapack(
            String modId, String packId, String displayName, boolean required, boolean enabledByDefault) {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((AddPackFindersEvent event) -> {
            if (event.getPackType() != PackType.SERVER_DATA) return;
            var modFile = ModList.getModFileById(modId);
            if (modFile == null) return;
            var root = modFile.getFile().findResource("resourcepacks/" + packId);
            var supplier = new PathPackResources.PathResourcesSupplier(root, false);
            var pack = Pack.readMetaAndCreate(
                    modId + ":" + packId,
                    Component.literal(displayName),
                    required,
                    supplier,
                    PackType.SERVER_DATA,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN);
            if (pack != null) {
                event.addRepositorySource(source -> source.accept(pack));
            }
        });
    }

    public static void registerDefaultAttributes(
            Supplier<?> entity, Supplier<AttributeSupplier.Builder> attributes) {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((EntityAttributeCreationEvent event) ->
                event.put((EntityType<? extends LivingEntity>) entity.get(), attributes.get().build()));
    }

    public static void addItemsToItemGroup(
            ResourceKey<CreativeModeTab> tab, ArrayList<ItemGroupAddition> additions) {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (!event.getTabKey().equals(tab)) return;
            MutableHashedLinkedMap<net.minecraft.world.item.ItemStack, CreativeModeTab.TabVisibility> entries =
                    event.getEntries();
            for (ItemGroupAddition addition : additions) {
                switch (addition.type()) {
                    case ADD_AFTER -> addition.origin().ifPresent(origin -> entries.putAfter(
                            origin.asItem().getDefaultInstance(), addition.stack(),
                            CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS));
                    case ADD_BEFORE -> addition.origin().ifPresent(origin -> entries.putBefore(
                            origin.asItem().getDefaultInstance(), addition.stack(),
                            CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS));
                    case ADD_LAST -> event.accept(addition.stack(),
                            CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
                }
            }
        });
    }
}
