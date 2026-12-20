package oneof.generated;

import com.mojang.serialization.Codec;
import net.minecraft.world.item.ItemStack;

public final class DataComponentNbtCompileFixture {
    private static final DataComponentNbt.Key<Integer> ENERGY =
            DataComponentNbt.key("example:energy", Codec.INT);

    private DataComponentNbtCompileFixture() {
    }

    public static void exercise(ItemStack stack) {
        Integer value = DataComponentNbt.get(stack, ENERGY);
        Integer fallback = DataComponentNbt.getOrDefault(stack, ENERGY, 0);
        Integer previousSet = DataComponentNbt.set(stack, ENERGY, 7);
        Integer previousRemoved = DataComponentNbt.remove(stack, ENERGY);
        boolean present = DataComponentNbt.has(stack, ENERGY);
        Integer previousUpdate = DataComponentNbt.update(stack, ENERGY, 0, current -> current + 1);
        Integer previousBiUpdate = DataComponentNbt.update(
                stack, ENERGY, 0, 3, Integer::sum);
    }
}
