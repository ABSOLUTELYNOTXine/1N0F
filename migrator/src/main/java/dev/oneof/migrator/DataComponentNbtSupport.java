package dev.oneof.migrator;

import dev.oneof.migrator.DataComponentRegistrationRule.Registration;

final class DataComponentNbtSupport {
    static final String HELPER = "oneof.generated.DataComponentNbt";
    static final String OUTPUT_PATH = "src/main/java/oneof/generated/DataComponentNbt.java";
    static final String MAPPING_PREFIX = "MC1211_FORGE1201_CUSTOM_DATA_COMPONENT_NBT";

    private DataComponentNbtSupport() {
    }

    static String registrationKey(Registration registration) {
        return registration.ownerTypeName() + "#" + registration.fieldName();
    }

    static boolean supports(Registration registration) {
        return registration != null
                && registration.field()
                && !registration.fieldName().isBlank()
                && registration.persistentCodec().equals("Codec.INT")
                && registration.networkCodec().equals("ByteBufCodecs.VAR_INT");
    }

    static String source() {
        return """
                package oneof.generated;

                import com.mojang.serialization.Codec;
                import net.minecraft.nbt.CompoundTag;
                import net.minecraft.nbt.NbtOps;
                import net.minecraft.nbt.Tag;
                import net.minecraft.world.item.ItemStack;
                import java.util.Objects;
                import java.util.function.BiFunction;
                import java.util.function.UnaryOperator;

                public final class DataComponentNbt {
                    private static final String ROOT = "1N0FDataComponents";

                    private DataComponentNbt() {
                    }

                    public static final class Key<T> {
                        private final String id;
                        private final Codec<T> codec;

                        private Key(String id, Codec<T> codec) {
                            this.id = Objects.requireNonNull(id);
                            this.codec = Objects.requireNonNull(codec);
                        }
                    }

                    public static <T> Key<T> key(String id, Codec<T> codec) {
                        return new Key<>(id, codec);
                    }

                    public static <T> T get(ItemStack stack, Key<T> key) {
                        CompoundTag stored = stack.getTagElement(ROOT);
                        if (stored == null || !stored.contains(key.id)) {
                            return null;
                        }
                        return key.codec.parse(NbtOps.INSTANCE, stored.get(key.id))
                                .result()
                                .orElseThrow(() -> new IllegalStateException(
                                        "Could not decode custom Data Component '" + key.id + "'"));
                    }

                    public static <T> T getOrDefault(ItemStack stack, Key<T> key, T defaultValue) {
                        T value = get(stack, key);
                        return value == null ? defaultValue : value;
                    }

                    public static <T> T set(ItemStack stack, Key<T> key, T value) {
                        T previous = get(stack, key);
                        if (value == null) {
                            removeStored(stack, key);
                            return previous;
                        }
                        Tag encoded = key.codec.encodeStart(NbtOps.INSTANCE, value)
                                .result()
                                .orElseThrow(() -> new IllegalStateException(
                                        "Could not encode custom Data Component '" + key.id + "'"));
                        stack.getOrCreateTagElement(ROOT).put(key.id, encoded);
                        return previous;
                    }

                    public static <T> T remove(ItemStack stack, Key<T> key) {
                        T previous = get(stack, key);
                        removeStored(stack, key);
                        return previous;
                    }

                    public static <T> boolean has(ItemStack stack, Key<T> key) {
                        CompoundTag stored = stack.getTagElement(ROOT);
                        return stored != null && stored.contains(key.id);
                    }

                    public static <T> T update(
                            ItemStack stack, Key<T> key, T defaultValue, UnaryOperator<T> updater
                    ) {
                        T previous = get(stack, key);
                        T current = previous == null ? defaultValue : previous;
                        set(stack, key, updater.apply(current));
                        return previous;
                    }

                    public static <T, U> T update(
                            ItemStack stack, Key<T> key, T defaultValue, U updateValue,
                            BiFunction<T, U, T> updater
                    ) {
                        T previous = get(stack, key);
                        T current = previous == null ? defaultValue : previous;
                        set(stack, key, updater.apply(current, updateValue));
                        return previous;
                    }

                    private static <T> void removeStored(ItemStack stack, Key<T> key) {
                        CompoundTag stored = stack.getTagElement(ROOT);
                        if (stored == null) {
                            return;
                        }
                        stored.remove(key.id);
                        if (stored.isEmpty()) {
                            stack.removeTagKey(ROOT);
                        }
                    }
                }
                """;
    }
}
