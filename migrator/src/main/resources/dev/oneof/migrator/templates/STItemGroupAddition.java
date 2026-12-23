package net.hecco.subterrous.registry;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.Optional;

public record STItemGroupAddition(
        STItemGroupAdditionType type,
        Optional<ItemLike> origin,
        ItemStack stack
) {
    public static STItemGroupAddition create(ItemLike origin, ItemStack stack) {
        return new STItemGroupAddition(STItemGroupAdditionType.ADD_AFTER, Optional.of(origin), stack);
    }

    public static STItemGroupAddition create(ItemStack stack) {
        return new STItemGroupAddition(STItemGroupAdditionType.ADD_LAST, Optional.empty(), stack);
    }

    public static STItemGroupAddition create(
            STItemGroupAdditionType type,
            ItemLike origin,
            ItemStack stack
    ) {
        return new STItemGroupAddition(type, Optional.of(origin), stack);
    }
}
