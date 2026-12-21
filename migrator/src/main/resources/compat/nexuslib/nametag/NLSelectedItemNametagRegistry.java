package dev.oneof.generated.compat.nexuslib.nametag;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

public final class NLSelectedItemNametagRegistry {
    private static final Map<Item, CustomItemNametag> REGISTRY = new LinkedHashMap<>();

    private NLSelectedItemNametagRegistry() {
    }

    public static void register(ItemLike item, CustomItemNametag nametag) {
        REGISTRY.put(item.asItem(), nametag);
    }

    public static Map<Item, CustomItemNametag> getValues() {
        return REGISTRY;
    }

    public record CustomItemNametag(
            BiFunction<ItemStack, Component, List<Component>> components,
            BiFunction<ItemStack, Component, Boolean> persistent) {
    }
}
