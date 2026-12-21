package dev.oneof.generated.compat.nexuslib;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import java.util.Optional;

public record ItemGroupAddition(ItemGroupAdditionType type, Optional<ItemLike> origin, ItemStack stack) {
    public static ItemGroupAddition create(ItemLike origin, ItemStack stack) {
        return new ItemGroupAddition(ItemGroupAdditionType.ADD_AFTER, Optional.of(origin), stack);
    }
    public static ItemGroupAddition create(ItemStack stack) {
        return new ItemGroupAddition(ItemGroupAdditionType.ADD_LAST, Optional.empty(), stack);
    }
    public static ItemGroupAddition create(ItemGroupAdditionType type, ItemLike origin, ItemStack stack) {
        return new ItemGroupAddition(type, Optional.of(origin), stack);
    }
}
