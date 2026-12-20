package oneof.generated;

import com.mojang.serialization.Codec;
import net.minecraft.world.item.ItemStack;

public final class DataComponentNbtCompileFixture {
    private static final DataComponentNbt.Key<Boolean> ENABLED =
            DataComponentNbt.key("example:enabled", Codec.BOOL);
    private static final DataComponentNbt.Key<Byte> LEVEL =
            DataComponentNbt.key("example:level", Codec.BYTE);
    private static final DataComponentNbt.Key<Short> FLAGS =
            DataComponentNbt.key("example:flags", Codec.SHORT);
    private static final DataComponentNbt.Key<Integer> ENERGY =
            DataComponentNbt.key("example:energy", Codec.INT);
    private static final DataComponentNbt.Key<Long> TOTAL =
            DataComponentNbt.key("example:total", Codec.LONG);
    private static final DataComponentNbt.Key<Float> RATIO =
            DataComponentNbt.key("example:ratio", Codec.FLOAT);
    private static final DataComponentNbt.Key<Double> WEIGHT =
            DataComponentNbt.key("example:weight", Codec.DOUBLE);
    private static final DataComponentNbt.Key<String> LABEL =
            DataComponentNbt.key("example:label", Codec.STRING);

    private DataComponentNbtCompileFixture() {
    }

    public static void exercise(ItemStack stack) {
        Boolean enabled = DataComponentNbt.get(stack, ENABLED);
        Byte level = DataComponentNbt.getOrDefault(stack, LEVEL, (byte) 0);
        Short flags = DataComponentNbt.set(stack, FLAGS, (short) 2);
        Integer previousSet = DataComponentNbt.set(stack, ENERGY, 7);
        Long total = DataComponentNbt.update(stack, TOTAL, 0L, value -> value + 1L);
        Float ratio = DataComponentNbt.update(stack, RATIO, 0.0F, 1.0F, Float::sum);
        Double weight = DataComponentNbt.get(stack, WEIGHT);
        String label = DataComponentNbt.get(stack, LABEL);
        boolean present = DataComponentNbt.has(stack, ENERGY);
        Integer previousRemoved = DataComponentNbt.remove(stack, ENERGY);
    }
}
