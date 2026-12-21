package dev.oneof.generated.compat.nexuslib.features;

import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class NLFeatureReplacementRegistry {
    private static final List<PlacedFeatureReplacement> CONFIGURED_REGISTRY = new ArrayList<>();
    private static final List<PlacedFeatureReplacement> PLACED_REGISTRY = new ArrayList<>();

    private NLFeatureReplacementRegistry() {
    }

    public static void registerConfiguredFeatureReplacement(
            ResourceLocation targetFeature, BooleanSupplier condition, ResourceLocation replacementFeature) {
        CONFIGURED_REGISTRY.add(new PlacedFeatureReplacement(targetFeature, condition, replacementFeature));
    }

    public static void registerPlacedFeatureReplacement(
            ResourceLocation targetFeature, BooleanSupplier condition, ResourceLocation replacementFeature) {
        PLACED_REGISTRY.add(new PlacedFeatureReplacement(targetFeature, condition, replacementFeature));
    }

    public static List<PlacedFeatureReplacement> getConfiguredReplacements() {
        return CONFIGURED_REGISTRY;
    }

    public static List<PlacedFeatureReplacement> getPlacedReplacements() {
        return PLACED_REGISTRY;
    }

    public record PlacedFeatureReplacement(
            ResourceLocation targetFeature, BooleanSupplier condition, ResourceLocation replacementFeature) {
    }
}
