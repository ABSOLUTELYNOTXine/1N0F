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

    @Test
    void removesNeoForgeFogFunctionAndMovesItsFogValuesIntoTheForgeMixin() {
        String source = """
                package net.hecco.subterrous.definition.effect;
                import net.hecco.subterrous.registry.content.STEffects;
                import net.minecraft.client.renderer.FogRenderer;
                import net.minecraft.core.Holder;
                import net.minecraft.util.Mth;
                import net.minecraft.world.effect.MobEffect;
                import net.minecraft.world.effect.MobEffectInstance;
                import net.minecraft.world.entity.LivingEntity;

                public class RedriftedFogFunction implements FogRenderer.MobEffectFogFunction {
                    public Holder<MobEffect> getMobEffect() { return STEffects.RED_FEVER; }
                    public void setupFog(FogRenderer.FogData fogData, LivingEntity entity,
                            MobEffectInstance effect, float farPlaneDistance, float partialTick) {
                        fogData.start = Mth.lerp(effect.getBlendFactor(entity, partialTick),
                                farPlaneDistance, 0.0F);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("package net.hecco.subterrous.definition.effect;"));
        assertFalse(result.source().contains("FogRenderer.MobEffectFogFunction"));
        assertFalse(result.source().contains("FogRenderer.FogData"));
        assertFalse(result.source().contains("RedriftedFogFunction"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_REDRIFT_FOG_RENDERER")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsFogRendererMixinWithoutInaccessibleNestedTypes() {
        String source = """
                package net.hecco.subterrous.mixin.ambience;
                import com.llamalad7.mixinextras.sugar.Local;
                import net.hecco.subterrous.definition.effect.RedriftedFogFunction;
                import net.hecco.subterrous.registry.content.STEffects;
                import net.minecraft.client.Camera;
                import net.minecraft.client.Minecraft;
                import net.minecraft.client.renderer.FogRenderer;
                import net.minecraft.world.entity.Entity;
                import net.minecraft.world.entity.LivingEntity;
                import java.util.ArrayList;
                import java.util.List;
                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.Shadow;
                import org.spongepowered.asm.mixin.Final;
                import org.spongepowered.asm.mixin.Mutable;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Inject;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

                @Mixin(FogRenderer.class)
                abstract class FogRendererMixin {
                    @Shadow @Final @Mutable
                    private static List<FogRenderer.MobEffectFogFunction> MOB_EFFECT_FOG;
                    @Shadow
                    private static FogRenderer.MobEffectFogFunction getPriorityFogFunction(
                            Entity entity, float partialTick) { return null; }
                    static {
                        MOB_EFFECT_FOG = new ArrayList<>(MOB_EFFECT_FOG);
                        MOB_EFFECT_FOG.add(new RedriftedFogFunction());
                    }
                    @Inject(method = "setupFog", at = @At("TAIL"))
                    private static void subterrous$depthFog(Camera camera,
                            FogRenderer.FogMode mode, float farPlaneDistance, boolean thick,
                            float partialTick, CallbackInfo ci, @Local FogRenderer.FogData fogData) {
                        if (getPriorityFogFunction(Minecraft.getInstance().player, partialTick) != null) {
                            RenderSystem.setShaderFogEnd(64.0F);
                        }
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertFalse(result.source().contains("MobEffectFogFunction"));
        assertFalse(result.source().contains("FogRenderer.FogData"));
        assertFalse(result.source().contains("getPriorityFogFunction"));
        assertFalse(result.source().contains("MOB_EFFECT_FOG"));
        assertFalse(result.source().contains("RedriftedFogFunction"));
        assertTrue(result.source().contains("MobEffects.BLINDNESS"));
        assertTrue(result.source().contains("MobEffects.DARKNESS"));
        assertTrue(result.source().contains("STEffects.RED_FEVER"));
        assertTrue(result.source().contains("RenderSystem.setShaderFogStart(fogStart)"));
        assertTrue(result.source().contains("RenderSystem.setShaderFogEnd(fogEnd)"));
        assertTrue(result.source().contains("subterrous$depthFog"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_REDRIFT_FOG_RENDERER")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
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

    @Test
    void mapsItemInteractionResultMixinCallbackReferencesWithoutAnOverrideMethod() {
        String source = """
                package net.hecco.subterrous.mixin.ledger;
                import net.minecraft.world.ItemInteractionResult;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

                final class LecternMixin {
                    private void subterrous$callback(CallbackInfoReturnable<ItemInteractionResult> cir) {
                        cir.setReturnValue(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION);
                        cir.setReturnValue(ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION);
                        cir.setReturnValue(ItemInteractionResult.sidedSuccess(true));
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("import net.minecraft.world.InteractionResult;"), result.source());
        assertTrue(result.source().contains("CallbackInfoReturnable<InteractionResult>"), result.source());
        assertTrue(result.source().contains("InteractionResult.PASS"), result.source());
        assertTrue(result.source().contains("InteractionResult.SUCCESS"), result.source());
        assertTrue(result.source().contains("InteractionResult.sidedSuccess(true)"), result.source());
        assertFalse(result.source().contains("ItemInteractionResult"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.contains("standalone ItemInteractionResult callback")));
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
    }



    @Test
    void adaptsAdvancementTabMixinToForge1201WithoutMixinExtras() {
        String source = """
                package net.hecco.subterrous.mixin.misc;
                import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
                import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
                import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
                import net.hecco.subterrous.Subterrous;
                import net.hecco.subterrous.definition.client.gui.screen.advancements.SubterrousAdvancementsBackground;
                import net.minecraft.advancements.AdvancementNode;
                import net.minecraft.client.gui.GuiGraphics;
                import net.minecraft.client.gui.screens.advancements.AdvancementTab;
                import net.minecraft.resources.ResourceLocation;
                import net.minecraft.util.Mth;
                import org.spongepowered.asm.mixin.Final;
                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.Shadow;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Inject;
                import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

                @Mixin(AdvancementTab.class)
                abstract class AdvancementTabMixin {
                    @Shadow private double scrollX;
                    @Shadow private double scrollY;
                    @Shadow private int minX;
                    @Shadow private int maxX;
                    @Shadow private int minY;
                    @Shadow private int maxY;
                    @Shadow @Final private AdvancementNode rootNode;

                    @WrapOperation(method = "drawContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIFFIIII)V"))
                    private void subterrous$overrideAdvancementsBackground(
                            GuiGraphics instance, ResourceLocation atlasLocation, int x, int y,
                            float uOffset, float vOffset, int width, int height,
                            int textureWidth, int textureHeight, Operation<Void> original) {
                        if (!this.rootNode.holder().id().equals(Subterrous.id("root"))) {
                            original.call(instance, atlasLocation, x, y, uOffset, vOffset,
                                    width, height, textureWidth, textureHeight);
                        }
                    }

                    @Inject(method = "drawContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/advancements/DisplayInfo;getBackground()Ljava/util/Optional;"))
                    private void subterrous$renderCustomAdvancementsBackground(
                            GuiGraphics guiGraphics, int x, int y, CallbackInfo ci) {
                        if (this.rootNode.holder().id().equals(Subterrous.id("root"))) {
                            int i = Mth.floor(this.scrollX);
                            int j = Mth.floor(this.scrollY);
                            SubterrousAdvancementsBackground.render(guiGraphics, i, j, minX, maxX, minY, maxY);
                        }
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("import net.minecraft.advancements.Advancement;"), result.source());
        assertTrue(result.source().contains("import org.spongepowered.asm.mixin.injection.Redirect;"), result.source());
        assertTrue(result.source().contains("private Advancement advancement;"), result.source());
        assertTrue(result.source().contains("@Redirect("), result.source());
        assertTrue(result.source().contains("instance.blit(atlasLocation"), result.source());
        assertTrue(result.source().contains("advancement.getId()"), result.source());
        assertFalse(result.source().contains("AdvancementNode"), result.source());
        assertFalse(result.source().contains("WrapOperation"), result.source());
        assertFalse(result.source().contains("WrapWithCondition"), result.source());
        assertFalse(result.source().contains("Operation<Void>"), result.source());
        assertFalse(result.source().contains("original.call"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_ADVANCEMENT_TAB_MIXIN")));
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
    }


}
