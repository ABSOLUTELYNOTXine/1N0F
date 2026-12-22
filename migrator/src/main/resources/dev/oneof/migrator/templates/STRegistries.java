package net.hecco.subterrous.registry;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;

public final class STRegistries {
    private static final String MOD_ID = "subterrous";

    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, MOD_ID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);

    private STRegistries() {
    }

    public static void registerAll(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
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
}
