package dev.oneof.generated.compat.nexuslib.compat;

import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.Nullable;
import oshi.util.tuples.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

public interface ModIntegration {
    CompatManager getCompatManager();
    List<String> modIds();
    void registerContent();

    default Supplier<?> registerContent(ResourceLocation location, Supplier<?> content) {
        getCompatManager().CONTENT_ID_TO_INTEGRATION.put(location, this);
        getCompatManager().CONTENT_TO_INTEGRATION.put(content, this);
        return content;
    }

    default boolean shouldCreateDatapack() {
        return false;
    }

    @Nullable
    default String getDatapackName() {
        return null;
    }

    default Pair<List<Map.Entry<ItemLike, Pair<ItemLike, Integer>>>,
            List<Map.Entry<ItemLike, Pair<ItemLike, Integer>>>> recipeGeneration(
            Consumer<FinishedRecipe> output,
            List<Map.Entry<ItemLike, Pair<ItemLike, Integer>>> recipes,
            List<Map.Entry<ItemLike, Pair<ItemLike, Integer>>> shadowRecipes) {
        return new Pair<>(new ArrayList<>(), new ArrayList<>());
    }

    default void recipeGeneration(Consumer<FinishedRecipe> output) {
    }

    default void onCommonSetup() {
    }

    default Criterion<InventoryChangeTrigger.TriggerInstance> has(ResourceLocation id) {
        return CriteriaTriggers.INVENTORY_CHANGED.createCriterion(
                new InventoryChangeTrigger.TriggerInstance(
                        Optional.empty(),
                        InventoryChangeTrigger.TriggerInstance.Slots.ANY,
                        List.of(ItemPredicate.Builder.item().of(BuiltInRegistries.ITEM.get(id)).build())));
    }

    default Criterion<InventoryChangeTrigger.TriggerInstance> has(TagKey<Item> tag) {
        return CriteriaTriggers.INVENTORY_CHANGED.createCriterion(
                new InventoryChangeTrigger.TriggerInstance(
                        Optional.empty(),
                        InventoryChangeTrigger.TriggerInstance.Slots.ANY,
                        List.of(ItemPredicate.Builder.item().of(tag).build())));
    }
}
