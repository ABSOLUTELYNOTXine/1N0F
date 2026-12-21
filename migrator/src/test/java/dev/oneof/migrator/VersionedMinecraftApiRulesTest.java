package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionedMinecraftApiRulesTest {
    @Test
    void adaptsBillowingPotionItemToForge1201PotionUtilsAndTooltipSignature() {
        String source = """
                package example;
                import java.util.List;
                import java.util.Objects;
                import net.minecraft.core.component.DataComponents;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ThrowablePotionItem;
                import net.minecraft.world.item.TooltipFlag;
                import net.minecraft.world.item.alchemy.Potion;
                import net.minecraft.world.item.alchemy.PotionContents;
                import net.minecraft.world.level.Level;

                final class BillowingPotionItem extends ThrowablePotionItem {
                    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                                                List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
                        PotionContents potioncontents = stack.getOrDefault(
                                DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
                        Objects.requireNonNull(tooltipComponents);
                        potioncontents.addPotionTooltip(tooltipComponents::add, 0.5F, context.tickRate());
                    }

                    @Override
                    public Component getName(ItemStack stack) {
                        return Potion.getName(
                                (stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)).potion(), "");
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("PotionUtils.addPotionTooltip(stack, tooltipComponents, 0.5F)"));
        assertTrue(result.source().contains("PotionUtils.getPotion(stack).getName(\"\")"));
        assertTrue(result.source().contains("appendHoverText(ItemStack stack, Level context"));
        assertTrue(result.source().contains("import net.minecraft.world.item.alchemy.PotionUtils;"));
        assertFalse(result.source().contains("PotionContents"));
        assertFalse(result.source().contains("DataComponents"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.contains("MC1211_FORGE1201_BILLOWING_POTION_ITEM")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsBillowingPotionItemUnchangedWhenTooltipContextHasAdditionalUses() {
        String source = """
                package example;
                import java.util.List;
                import java.util.Objects;
                import net.minecraft.core.component.DataComponents;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ThrowablePotionItem;
                import net.minecraft.world.item.TooltipFlag;
                import net.minecraft.world.item.alchemy.Potion;
                import net.minecraft.world.item.alchemy.PotionContents;

                final class BillowingPotionItem extends ThrowablePotionItem {
                    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                                                List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
                        PotionContents potioncontents = stack.getOrDefault(
                                DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
                        tooltipComponents.add(Component.literal(context.tickRate()));
                        potioncontents.addPotionTooltip(tooltipComponents::add, 0.5F, context.tickRate());
                    }

                    public Component getName(ItemStack stack) {
                        return Potion.getName(
                                (stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)).potion(), "");
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("Item.TooltipContext context"));
        assertTrue(result.source().contains("PotionContents potioncontents"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("BillowingPotionItem")));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(value -> value.contains("MC1211_FORGE1201_BILLOWING_POTION_ITEM")));
    }

    @Test
    void adaptsRecipeOutputToTheForge1201FinishedRecipeConsumer() {
        String source = """
                package example;
                import java.util.List;
                import java.util.function.Supplier;
                import net.minecraft.data.recipes.RecipeCategory;
                import net.minecraft.data.recipes.RecipeOutput;
                import net.minecraft.data.recipes.ShapedRecipeBuilder;
                import net.minecraft.world.level.block.Block;

                class CompatBlockFamilyCreator {
                    void generateRecipes(RecipeOutput exporter) {
                        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, block, 4)
                                .pattern("#  ").pattern("## ").pattern("###").save(exporter);
                        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, slab, 6)
                                .pattern("###").save(exporter);
                    }
                    Supplier<Block> block;
                    Supplier<Block> slab;
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("generateRecipes(Consumer<FinishedRecipe> exporter)"));
        assertTrue(result.source().contains("import java.util.function.Consumer;"));
        assertTrue(result.source().contains("import net.minecraft.data.recipes.FinishedRecipe;"));
        assertFalse(result.source().contains("RecipeOutput"));
        assertEquals(1, result.appliedMappings().stream()
                .filter(value -> value.contains("MC1211_FORGE1201_RECIPE_OUTPUT_CONSUMER"))
                .count());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotAdaptRecipeOutputWhenItEscapesTheVerifiedSaveCalls() {
        String source = """
                package example;
                import net.minecraft.data.recipes.RecipeOutput;

                class CompatBlockFamilyCreator {
                    RecipeOutput retained;
                    void generateRecipes(RecipeOutput exporter) {
                        this.retained = exporter;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("generateRecipes(RecipeOutput exporter)"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("RecipeOutput")));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(value -> value.contains("MC1211_FORGE1201_RECIPE_OUTPUT_CONSUMER")));
    }

    @Test
    void adaptsTooltipContextForEveryExactPassThroughItemOverride() {
        String source = """
                package example;
                import java.util.List;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.TooltipFlag;

                final class AxeLike extends Item {
                    AxeLike(Properties properties) { super(properties); }
                    @Override
                    public void appendHoverText(ItemStack stack, TooltipContext context,
                                                List<Component> tooltip, TooltipFlag flag) {
                        super.appendHoverText(stack, context, tooltip, flag);
                    }
                }

                final class StopwatchLike extends Item {
                    StopwatchLike(Properties properties) { super(properties); }
                    @Override
                    public void appendHoverText(ItemStack stack, TooltipContext context,
                                                List<Component> tooltip, TooltipFlag flag) {
                        tooltip.add(Component.literal("timing"));
                        super.appendHoverText(stack, context, tooltip, flag);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertEquals(2, result.appliedMappings().stream()
                .filter(value -> value.contains("MC1211_FORGE1201_ITEM_TOOLTIP_CONTEXT"))
                .count());
        assertTrue(result.source().contains("appendHoverText(ItemStack stack, Level level"));
        assertTrue(result.source().contains("super.appendHoverText(stack, level, tooltip, flag)"));
        assertTrue(result.source().contains("import net.minecraft.world.level.Level;"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksTooltipContextWhenItIsUsedBeyondTheSuperPassThrough() {
        String source = """
                package example;
                import java.util.List;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.TooltipFlag;

                final class ContextUsingItem extends Item {
                    ContextUsingItem(Properties properties) { super(properties); }
                    @Override
                    public void appendHoverText(ItemStack stack, TooltipContext context,
                                                List<Component> tooltip, TooltipFlag flag) {
                        tooltip.add(Component.literal(context.tickRate()));
                        super.appendHoverText(stack, context, tooltip, flag);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("TooltipContext context"));
        assertTrue(result.unresolvedApis().stream().anyMatch(value ->
                value.contains("TooltipContext API")));
        assertTrue(result.appliedMappings().stream().noneMatch(value ->
                value.contains("MC1211_FORGE1201_ITEM_TOOLTIP_CONTEXT")));
    }

    @Test
    void adaptsCustomNameOperationsToForge1201HoverNameMethods() {
        String source = """
                package example;
                import net.minecraft.core.component.DataComponents;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.ItemStack;

                final class CustomNames {
                    void update(ItemStack stack, Component name) {
                        Component nullableName = stack.get(DataComponents.CUSTOM_NAME);
                        Component fallbackName = stack.getOrDefault(DataComponents.CUSTOM_NAME, Component.empty());
                        boolean custom = stack.has(DataComponents.CUSTOM_NAME);
                        stack.set(DataComponents.CUSTOM_NAME, name);
                        stack.remove(DataComponents.CUSTOM_NAME);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("stack.hasCustomHoverName() ? stack.getHoverName() : null"));
        assertTrue(result.source().contains(
                "stack.hasCustomHoverName() ? stack.getHoverName() : Component.empty()"));
        assertTrue(result.source().contains("stack.hasCustomHoverName()"));
        assertTrue(result.source().contains("stack.setHoverName(name)"));
        assertTrue(result.source().contains("stack.resetHoverName()"));
        assertFalse(result.source().contains("DataComponents"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_BUILTIN_CUSTOM_NAME")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void preservesUnresolvedComponentsWhenCustomNameIsAlsoAdapted() {
        String source = """
                package example;
                import net.minecraft.core.component.DataComponents;
                import net.minecraft.world.item.ItemStack;

                final class MixedComponents {
                    void inspect(ItemStack stack) {
                        boolean custom = stack.has(DataComponents.CUSTOM_NAME);
                        boolean dyed = stack.has(DataComponents.DYED_COLOR);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("stack.hasCustomHoverName()"));
        assertTrue(result.source().contains("stack.has(DataComponents.DYED_COLOR)"));
        assertTrue(result.source().contains("import net.minecraft.core.component.DataComponents;"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("DataComponents.DYED_COLOR")));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_BUILTIN_CUSTOM_NAME")));
    }

    private static MigrationProfile profile() {
        return new MigrationProfile(
                "mc-1.21.1-neoforge-to-1.20.1-forge",
                "Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }
}
