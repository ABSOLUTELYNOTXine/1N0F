package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.ManualGate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataComponentNbtRuleTest {
    private MigrationProfile profile() {
        return new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new dev.oneof.core.model.SymbolMapping(
                        "net.neoforged.neoforge.registries.DeferredRegister",
                        "net.minecraftforge.registries.DeferredRegister",
                        "CONSERVATIVE",
                        "Test registration holder import mapping"
                )),
                List.of(new ManualGate(
                        "minecraft-data-components",
                        "Minecraft Data Components",
                        "BLOCKED",
                        List.of("DataComponentType", "DataComponents", "DataComponentPatch"),
                        "Test manual gate."
                ))
        );
    }

    @Test
    void rewritesIntegerComponentRegistrationAndEverySupportedItemStackOperation() {
        String source = """
                package example.content;

                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.world.item.ItemStack;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class EnergyComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy",
                            builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    );

                    void use(ItemStack stack) {
                        Integer current = stack.get(ENERGY);
                        Integer defaulted = stack.getOrDefault(ENERGY, 0);
                        Integer previousSet = stack.set(ENERGY, 8);
                        Integer previousRemove = stack.remove(ENERGY);
                        boolean present = stack.has(ENERGY);
                        Integer previousUpdate = stack.update(ENERGY, 0, value -> value + 1);
                        Integer previousBiUpdate = stack.update(ENERGY, 0, 2, Integer::sum);
                    }
                }
                """;

        JavaAstTransformer.TransformResult result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.gateMatches().isEmpty(), result.gateMatches().toString());
        assertTrue(result.source().contains("oneof.generated.DataComponentNbt.Key<Integer>"));
        assertTrue(result.source().contains("DataComponentNbt.key(\"example.content.EnergyComponents#energy\", Codec.INT)"));
        assertTrue(result.source().contains("DataComponentNbt.get(stack, ENERGY)"));
        assertTrue(result.source().contains("DataComponentNbt.getOrDefault(stack, ENERGY, 0)"));
        assertTrue(result.source().contains("DataComponentNbt.set(stack, ENERGY, 8)"));
        assertTrue(result.source().contains("DataComponentNbt.remove(stack, ENERGY)"));
        assertTrue(result.source().contains("DataComponentNbt.has(stack, ENERGY)"));
        assertTrue(result.source().contains("DataComponentNbt.update(stack, ENERGY, 0, value -> value + 1)"));
        assertTrue(result.source().contains("DataComponentNbt.update(stack, ENERGY, 0, 2, Integer::sum)"));
        assertFalse(result.source().contains("registerComponentType"));
        assertFalse(result.source().contains("createDataComponents"));
        assertFalse(result.source().contains("ByteBufCodecs"));
        assertFalse(result.source().contains("DataComponentType"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX)));
    }

    @Test
    void leavesUnsupportedCodecPairsUnchangedAndReportsBlockers() {
        String source = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.neoforged.neoforge.registries.DeferredRegister;
                final class TextComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    static final DataComponentType<String> LABEL = COMPONENTS.registerComponentType(
                            "label", builder -> builder.persistent(Codec.STRING));
                    void use(net.minecraft.world.item.ItemStack stack) {
                        stack.get(LABEL);
                    }
                }
                """;

        JavaAstTransformer.TransformResult result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(message -> message.contains("outside the first adapter")));
        assertTrue(result.source().contains("registerComponentType"));
        assertTrue(result.source().contains("stack.get(LABEL)"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX)));
        assertTrue(result.gateMatches().stream().anyMatch(match -> match.contains("DataComponentType")));
    }

    @Test
    void rewritesTheSupportedPrimitiveCodecPairsAsTypedNbtKeys() {
        String source = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.world.item.ItemStack;
                import net.neoforged.neoforge.registries.DeferredRegister;
                final class PrimitiveComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    static final DataComponentType<Boolean> ENABLED = COMPONENTS.registerComponentType(
                            "enabled", builder -> builder.persistent(Codec.BOOL)
                                    .networkSynchronized(ByteBufCodecs.BOOL));
                    static final DataComponentType<Byte> LEVEL = COMPONENTS.registerComponentType(
                            "level", builder -> builder.persistent(Codec.BYTE)
                                    .networkSynchronized(ByteBufCodecs.BYTE));
                    static final DataComponentType<Short> FLAGS = COMPONENTS.registerComponentType(
                            "flags", builder -> builder.persistent(Codec.SHORT)
                                    .networkSynchronized(ByteBufCodecs.SHORT));
                    static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT));
                    static final DataComponentType<Integer> RAW_COUNT = COMPONENTS.registerComponentType(
                            "raw_count", builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.INT));
                    static final DataComponentType<Long> TOTAL = COMPONENTS.registerComponentType(
                            "total", builder -> builder.persistent(Codec.LONG)
                                    .networkSynchronized(ByteBufCodecs.VAR_LONG));
                    static final DataComponentType<Float> RATIO = COMPONENTS.registerComponentType(
                            "ratio", builder -> builder.persistent(Codec.FLOAT)
                                    .networkSynchronized(ByteBufCodecs.FLOAT));
                    static final DataComponentType<Double> WEIGHT = COMPONENTS.registerComponentType(
                            "weight", builder -> builder.persistent(Codec.DOUBLE)
                                    .networkSynchronized(ByteBufCodecs.DOUBLE));
                    static final DataComponentType<String> LABEL = COMPONENTS.registerComponentType(
                            "label", builder -> builder.persistent(Codec.STRING)
                                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));
                    void use(ItemStack stack) {
                        stack.get(ENABLED);
                        stack.get(LEVEL);
                        stack.get(FLAGS);
                        stack.get(ENERGY);
                        stack.get(RAW_COUNT);
                        stack.get(TOTAL);
                        stack.get(RATIO);
                        stack.get(WEIGHT);
                        stack.get(LABEL);
                    }
                }
                """;

        JavaAstTransformer.TransformResult result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.gateMatches().isEmpty(), result.gateMatches().toString());
        assertEquals(9, result.appliedMappings().stream()
                .filter(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX))
                .count());
        assertTrue(result.source().contains("DataComponentNbt.Key<Boolean> ENABLED"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Byte> LEVEL"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Short> FLAGS"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Integer> ENERGY"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Integer> RAW_COUNT"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Long> TOTAL"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Float> RATIO"));
        assertTrue(result.source().contains("DataComponentNbt.Key<Double> WEIGHT"));
        assertTrue(result.source().contains("DataComponentNbt.Key<String> LABEL"));
        assertFalse(result.source().contains("registerComponentType"));
        assertFalse(result.source().contains("ByteBufCodecs"));
        assertFalse(result.source().contains("DataComponentType"));
    }

    @Test
    void generatedHelperUsesCodecNbtAndRemovesTheEmptyCustomRoot() {
        String helper = DataComponentNbtSupport.source();

        assertTrue(helper.contains("Codec<T>"));
        assertTrue(helper.contains("NbtOps.INSTANCE"));
        assertTrue(helper.contains("stack.getOrCreateTagElement(ROOT)"));
        assertTrue(helper.contains("stack.removeTagKey(ROOT)"));
        assertTrue(helper.contains("BiFunction<T, U, T>"));
        assertTrue(helper.contains("UnaryOperator<T>"));
    }
    @Test
    void doesNotPartiallyRewriteAFileWhenOneRegisteredComponentIsUnsupported() {
        String source = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.world.item.ItemStack;
                import net.neoforged.neoforge.registries.DeferredRegister;
                final class MixedComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT));
                    static final DataComponentType<String> LABEL = COMPONENTS.registerComponentType(
                            "label", builder -> builder.persistent(Codec.STRING));
                    void read(ItemStack stack) {
                        stack.get(ENERGY);
                        stack.get(LABEL);
                    }
                }
                """;

        JavaAstTransformer.TransformResult result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(message -> message.contains("outside the first adapter")));
        assertTrue(result.source().contains("DataComponentType<Integer> ENERGY"));
        assertTrue(result.source().contains("registerComponentType"));
        assertTrue(result.source().contains("stack.get(ENERGY)"));
        assertFalse(result.source().contains("oneof.generated.DataComponentNbt"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX)));
    }

}
