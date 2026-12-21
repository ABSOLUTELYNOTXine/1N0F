package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.ForgeBuildProfile;
import dev.oneof.core.model.ManualGate;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.SymbolMapping;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaAstTransformerTest {
    @Test
    void convertsSynchedEntityDataBuilderToForge1201EntityData() {
        String source = """
                package example;
                import net.minecraft.network.syncher.EntityDataAccessor;
                import net.minecraft.network.syncher.SynchedEntityData;
                class Example {
                    static final EntityDataAccessor<Integer> DATA_A = null;
                    static final EntityDataAccessor<Boolean> DATA_B = null;
                    protected void defineSynchedData(SynchedEntityData.Builder builder) {
                        super.defineSynchedData(builder);
                        builder.define(DATA_A, 7);
                        builder.define(DATA_B, false);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(normalized.contains("protectedvoiddefineSynchedData()"), result.source());
        assertTrue(normalized.contains("super.defineSynchedData()"), result.source());
        assertTrue(normalized.contains("this.entityData.define(DATA_A,7)"), result.source());
        assertTrue(normalized.contains("this.entityData.define(DATA_B,false)"), result.source());
        assertFalse(result.source().contains("SynchedEntityData.Builder"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_SYNCHED_ENTITY_DATA_BUILDER")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void splitsFluentSynchedEntityDataBuilderDefinitionsIntoOrderedForgeCalls() {
        String source = """
                package example;
                import net.minecraft.network.syncher.EntityDataAccessor;
                import net.minecraft.network.syncher.SynchedEntityData;
                class Example {
                    static final EntityDataAccessor<Boolean> DATA_A = null;
                    static final EntityDataAccessor<Integer> DATA_B = null;
                    static final EntityDataAccessor<Float> DATA_C = null;
                    protected void defineSynchedData(SynchedEntityData.Builder builder) {
                        builder.define(DATA_A, false)
                                .define(DATA_B, 4)
                                .define(DATA_C, 1.5F);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(normalized.contains("{this.entityData.define(DATA_A,false);this.entityData.define(DATA_B,4);this.entityData.define(DATA_C,1.5F);}"), result.source());
        assertFalse(result.source().contains("SynchedEntityData.Builder"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void leavesUnsupportedSynchedEntityDataBuilderEscapesAsBlockers() {
        String source = """
                package example;
                import net.minecraft.network.syncher.SynchedEntityData;
                class Example {
                    private void register(SynchedEntityData.Builder builder) {
                    }
                    protected void defineSynchedData(SynchedEntityData.Builder builder) {
                        register(builder);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());

        assertEquals(source, result.source());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("builder escapes into an unsupported expression")));
    }

    @Test
    void removesSourceOnlyGenericCriterionArgumentForForge1201() {
        String source = """
                package example;
                import net.minecraft.advancements.Criterion;
                import net.minecraft.advancements.critereon.InventoryChangeTrigger;
                class Example {
                    private static Criterion<InventoryChangeTrigger.TriggerInstance> hasItem() {
                        return null;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());

        assertTrue(result.source().contains("Criterion hasItem()"), result.source());
        assertFalse(result.source().contains("Criterion<"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_CRITERION_GENERIC")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void restoresBulwarkItemTooltipOverrideToLevelParameter() {
        String source = """
                package example;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.TooltipFlag;
                import net.minecraft.world.level.Level;
                import java.util.List;
                class BulwarkItem extends Item {
                    BulwarkItem(Properties properties) { super(properties); }
                    @Override
                    public void appendHoverText(ItemStack stack, TooltipContext context,
                            List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
                        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(normalized.contains("appendHoverText(ItemStackstack,Levellevel,List<Component>tooltipComponents,TooltipFlagtooltipFlag)"), result.source());
        assertTrue(normalized.contains("super.appendHoverText(stack,level,tooltipComponents,tooltipFlag)"), result.source());
        assertFalse(result.source().contains("TooltipContext"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_ITEM_TOOLTIP_CONTEXT")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksTooltipContextWhenItIsUsedOutsideTheSuperPassThrough() {
        String source = """
                package example;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.TooltipFlag;
                import net.minecraft.world.level.Level;
                import java.util.List;
                class BulwarkItem extends Item {
                    BulwarkItem(Properties properties) { super(properties); }
                    @Override
                    public void appendHoverText(ItemStack stack, TooltipContext context,
                            List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
                        context.hashCode();
                        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());

        assertEquals(source, result.source());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("TooltipContext is used outside")));
    }

    @Test
    void adaptsItemInteractionResultUseItemOnToForgeUseAndReadsTheStackFromTheHand() {
        MigrationProfile profile = java21To17Profile();
        String source = """
                package example;
                import net.minecraft.world.InteractionHand;
                import net.minecraft.world.ItemInteractionResult;
                import net.minecraft.world.entity.player.Player;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.level.Level;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.state.BlockState;
                import net.minecraft.core.BlockPos;
                import net.minecraft.world.phys.BlockHitResult;
                class Example extends Block {
                    Example(Properties properties) { super(properties); }
                    @Override
                    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                            BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
                        if (stack.isEmpty()) {
                            return ItemInteractionResult.sidedSuccess(level.isClientSide);
                        }
                        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
                    }
                    private ItemInteractionResult helper() {
                        return ItemInteractionResult.SUCCESS;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(normalized.contains("public"));
        assertTrue(normalized.contains("InteractionResultuse(BlockStatestate,Levellevel,BlockPospos,Playerplayer,InteractionHandhand,BlockHitResulthitResult)"));
        assertTrue(normalized.contains("ItemStackstack=player.getItemInHand(hand)"));
        assertTrue(normalized.contains("super.use(state,level,pos,player,hand,hitResult)"));
        assertTrue(normalized.contains("InteractionResult.sidedSuccess(level.isClientSide)"));
        assertTrue(normalized.contains("InteractionResulthelper()"));
        assertTrue(normalized.contains("returnInteractionResult.SUCCESS"));
        assertTrue(result.source().contains("import net.minecraft.world.InteractionResult;"));
        assertFalse(result.source().contains("ItemInteractionResult"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_ITEM_INTERACTION_RESULT")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsUnsupportedItemInteractionResultSignaturesAsBlockersWithoutChangingSource() {
        MigrationProfile profile = java21To17Profile();
        String source = """
                package example;
                import net.minecraft.world.ItemInteractionResult;
                import net.minecraft.world.entity.player.Player;
                import net.minecraft.world.level.Level;
                import net.minecraft.world.level.block.state.BlockState;
                class Example {
                    protected ItemInteractionResult useItemOn(BlockState state, Level level, Player player) {
                        return ItemInteractionResult.SUCCESS;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("exact seven-parameter NeoForge signature")));
    }

    @Test
    void mapsVerifiedMinecraftBlockAndTreeSuperclassTypes() {
        MigrationProfile profile = targetTypeMappingProfile();
        String source = """
                package example;
                import net.minecraft.world.level.block.TransparentBlock;
                import net.minecraft.world.level.block.grower.TreeGrower;
                class Example extends TransparentBlock {
                    TreeGrower generator;
                    Example(Properties properties) { super(properties); }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraft.world.level.block.HalfTransparentBlock;"));
        assertTrue(result.source().contains("import net.minecraft.world.level.block.grower.AbstractTreeGrower;"));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsCrystalTorchBaseClassConstructorAndRemovesOnlyItsNullCodecOverride() {
        MigrationProfile profile = torchProfile();
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.core.BlockPos;
                import net.minecraft.core.particles.SimpleParticleType;
                import net.minecraft.util.RandomSource;
                import net.minecraft.world.level.Level;
                import net.minecraft.world.level.block.BaseTorchBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.state.BlockState;
                import java.util.function.Supplier;

                class CrystalTorchBlock extends BaseTorchBlock {
                    protected final Supplier<SimpleParticleType> flameParticle;
                    public CrystalTorchBlock(Supplier<SimpleParticleType> flameParticle, BlockBehaviour.Properties properties) {
                        super(properties);
                        this.flameParticle = flameParticle;
                    }
                    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
                    }
                    @Override
                    protected MapCodec<? extends CrystalTorchBlock> codec() {
                        return null;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(result.source().contains("import net.minecraft.world.level.block.TorchBlock;"), result.source());
        assertTrue(normalized.contains("extendsTorchBlock"));
        assertTrue(normalized.contains("super(properties,flameParticle.get())"));
        assertFalse(result.source().contains("BaseTorchBlock"));
        assertFalse(result.source().contains("MapCodec"));
        assertFalse(result.source().contains("codec()"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_BASE_TORCH_BLOCK")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void replacesTwoTextureWidgetSpritesWithFocusedAndUnfocusedResourceLocations() {
        String source = """
                package example;
                import net.minecraft.client.gui.components.WidgetSprites;
                import net.minecraft.resources.ResourceLocation;
                class StyledEditBox {
                    private static final WidgetSprites SPRITES = new WidgetSprites(
                            ResourceLocation.withDefaultNamespace("widget/text_field"),
                            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted"));
                    ResourceLocation renderSprite() {
                        return SPRITES.get(this.isActive(), this.isFocused());
                    }
                    boolean isActive() { return true; }
                    boolean isFocused() { return false; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, guiProfile());
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(result.source().contains("ResourceLocation SPRITE_UNFOCUSED"), result.source());
        assertTrue(result.source().contains("ResourceLocation SPRITE_FOCUSED"), result.source());
        assertTrue(normalized.contains("newResourceLocation(\"minecraft\",\"widget/text_field\")"), result.source());
        assertTrue(normalized.contains("newResourceLocation(\"minecraft\",\"widget/text_field_highlighted\")"), result.source());
        assertFalse(result.source().contains("withDefaultNamespace"));
        assertTrue(normalized.contains("this.isFocused()?SPRITE_FOCUSED:SPRITE_UNFOCUSED"), result.source());
        assertFalse(result.source().contains("WidgetSprites"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_GUI_WIDGET_SPRITES")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void convertsOnlyUnusedDeltaTrackerParameterToLegacyPartialTick() {
        String source = """
                package example;
                import net.minecraft.client.DeltaTracker;
                import net.minecraft.client.Minecraft;
                import net.minecraft.client.gui.Font;
                import net.minecraft.client.gui.GuiGraphics;
                class STBetaGui {
                    public static void render(Minecraft minecraft, Font font, GuiGraphics graphics,
                            DeltaTracker deltaTracker) {
                        graphics.drawString(font, "beta", 1, 1, 0xFFFFFF);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, guiProfile());

        String normalized = result.source().replaceAll("\\s+", "");
        assertTrue(normalized.contains("GuiGraphicsgraphics,floatdeltaTracker"), result.source());
        assertFalse(result.source().contains("DeltaTracker"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_UNUSED_DELTA_TRACKER")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksDeltaTrackerWhenTheParameterIsActuallyUsed() {
        String source = """
                package example;
                import net.minecraft.client.DeltaTracker;
                import net.minecraft.client.Minecraft;
                import net.minecraft.client.gui.Font;
                import net.minecraft.client.gui.GuiGraphics;
                class STBetaGui {
                    public static void render(Minecraft minecraft, Font font, GuiGraphics graphics,
                            DeltaTracker deltaTracker) {
                        deltaTracker.getGameTimeDeltaPartialTick(false);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, guiProfile());

        assertEquals(source, result.source());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("parameter is used")));
    }

    @Test
    void convertsSimpleRecordPatternInIfConditionToJava17InstanceofAndAccessorLocals() {
        MigrationProfile profile = java21To17Profile();
        String source = """
                package example;
                record Key(Item item, CladdingMaterial material) {}
                final class Example {
                    boolean matches(Object obj) {
                        if (obj instanceof Key(Item item1, CladdingMaterial material1)) {
                            return item1 != null && material1 != null;
                        }
                        return false;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("obj instanceof Key"));
        String normalized = result.source().replaceAll("\\s+", "");
        assertTrue(normalized.contains("Itemitem1=((Key)obj).item()"), result.source());
        assertTrue(normalized.contains("CladdingMaterialmaterial1=((Key)obj).material()"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_JAVA21_RECORD_PATTERN")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
        assertTrue(new JavaAstTransformer().targetLanguageLevelErrors(result.source(), 17).isEmpty());
    }

    @Test
    void convertsRecordPatternVariablesInsideShortCircuitAndExpressions() {
        MigrationProfile profile = java21To17Profile();
        String source = """
                package example;
                record ItemCount(ItemStack stack, int count) {}
                final class Example {
                    boolean same(Object obj, ItemStack stack, int count) {
                        return obj instanceof ItemCount(ItemStack stack1, int count1)
                                && ItemStack.isSameItemSameComponents(stack, stack1)
                                && count == count1;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("obj instanceof ItemCount"));
        String normalized = result.source().replaceAll("\\s+", "");
        assertTrue(normalized.contains("((ItemCount)obj).stack()"), result.source());
        assertTrue(normalized.contains("((ItemCount)obj).count()"));
        assertTrue(!result.source().contains("stack1"));
        assertTrue(!result.source().contains("count1"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_JAVA21_RECORD_PATTERN")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
        assertTrue(new JavaAstTransformer().targetLanguageLevelErrors(result.source(), 17).isEmpty());
    }

    @Test
    void leavesNestedRecordPatternsAsExplicitBlockers() {
        MigrationProfile profile = java21To17Profile();
        String source = """
                package example;
                record Inner(int value) {}
                record Outer(Inner inner) {}
                final class Example {
                    boolean matches(Object obj) {
                        return obj instanceof Outer(Inner(int value));
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("nested, unnamed, or non-type component patterns")));
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void rewritesOnlyExactImportsAndTheirAnnotationReferences() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "fixture"
                )),
                List.of()
        );
        String source = """
                package example;
                import net.neoforged.fml.common.Mod;
                @Mod("example")
                public final class Example {}
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("net.minecraftforge.fml.common.Mod"));
        assertTrue(result.source().contains("@Mod"));
        assertEquals(1, result.appliedMappings().size());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void targetLanguageCheckAcceptsCompatibleSyntaxAndRejectsJava21PatternSwitchForJava17() {
        String source = """
                package example;
                final class Example {
                    static String describe(Object value) {
                        return switch (value) {
                            case String text -> text;
                            default -> "other";
                        };
                    }
                }
                """;
        JavaAstTransformer transformer = new JavaAstTransformer();

        assertTrue(transformer.targetLanguageLevelErrors(source, 21).isEmpty());
        assertTrue(transformer.targetLanguageLevelErrors(source, 17).stream()
                .anyMatch(error -> error.contains("Line ")));
    }

    @Test
    void convertsOnlyConfirmedDyeColorArgumentsInBlockMapColorCalls() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.item.DyeColor;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.material.MapColor;

                final class Example {
                    BlockBehaviour.Properties constantColor() {
                        return BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS)
                                .mapColor(DyeColor.LIME);
                    }

                    BlockBehaviour.Properties loopColor() {
                        BlockBehaviour.Properties properties = null;
                        for (DyeColor color : DyeColor.values()) {
                            properties = BlockBehaviour.Properties.ofFullCopy(Blocks.CALCITE)
                                    .mapColor(color);
                        }
                        return properties;
                    }

                    BlockBehaviour.Properties existingMapColor() {
                        return BlockBehaviour.Properties.ofFullCopy(Blocks.STONE)
                                .mapColor(MapColor.COLOR_GRAY);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("mapColor(DyeColor.LIME.getMapColor())"));
        assertTrue(result.source().contains("mapColor(color.getMapColor())"));
        assertTrue(result.source().contains("mapColor(MapColor.COLOR_GRAY)"));
        assertEquals(2, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_DYE_COLOR_MAP_COLOR"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotApplyDyeColorMapColorRuleOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.item.DyeColor;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                final class Example {
                    BlockBehaviour.Properties create() {
                        return BlockBehaviour.Properties.ofFullCopy(Blocks.STONE)
                                .mapColor(DyeColor.LIME);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void doesNotRewriteAmbiguousDyeColorVariableNames() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.item.DyeColor;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.material.MapColor;
                final class Example {
                    void one() {
                        DyeColor color = DyeColor.LIME;
                    }
                    void two() {
                        MapColor color = MapColor.COLOR_GRAY;
                    }
                    BlockBehaviour.Properties create() {
                        return BlockBehaviour.Properties.copy(Blocks.STONE).mapColor(color);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void reordersDropExperienceBlockArgumentsOnlyForTheConfirmedTargetConstructor() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.valueproviders.UniformInt;
                import net.minecraft.world.level.block.*;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.item.DyeColor;

                final class Example {
                    Block first = new DropExperienceBlock(
                            UniformInt.of(3, 7),
                            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_ORE).mapColor(DyeColor.LIME).strength(3.0F, 3.0F)
                    );
                    Block second = new DropExperienceBlock(
                            UniformInt.of(4, 8),
                            BlockBehaviour.Properties.ofFullCopy(Blocks.DEEPSLATE_IRON_ORE).mapColor(DyeColor.LIME).strength(4.5F, 3.0F)
                    );
                    Object unrelated = new OtherBlock(
                            UniformInt.of(1, 2),
                            BlockBehaviour.Properties.ofFullCopy(Blocks.STONE)
                    );
                    Block unknownProperties = new DropExperienceBlock(
                            UniformInt.of(1, 2),
                            properties
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        int firstConstructor = result.source().indexOf("new DropExperienceBlock(");
        int firstProperties = result.source().indexOf("BlockBehaviour.Properties.copy", firstConstructor);
        int firstUniform = result.source().indexOf("UniformInt.of", firstConstructor);
        int secondConstructor = result.source().indexOf("new DropExperienceBlock(", firstConstructor + 1);
        int secondProperties = result.source().indexOf("BlockBehaviour.Properties.copy", secondConstructor);
        int secondUniform = result.source().indexOf("UniformInt.of", secondConstructor);
        assertTrue(firstProperties > firstConstructor && firstUniform > firstProperties);
        assertTrue(secondProperties > secondConstructor && secondUniform > secondProperties);
        int unrelatedConstructor = result.source().indexOf("new OtherBlock(");
        int unrelatedUniform = result.source().indexOf("UniformInt.of(1, 2)", unrelatedConstructor);
        int unrelatedProperties = result.source().indexOf("BlockBehaviour.Properties.copy(Blocks.STONE)", unrelatedConstructor);
        assertTrue(unrelatedUniform > unrelatedConstructor && unrelatedProperties > unrelatedUniform);

        int unknownConstructor = result.source().indexOf("new DropExperienceBlock(", secondConstructor + 1);
        int unknownUniform = result.source().indexOf("UniformInt.of(1, 2)", unknownConstructor);
        int unknownProperties = result.source().indexOf("properties", unknownConstructor);
        assertTrue(unknownUniform > unknownConstructor && unknownProperties > unknownUniform);
        assertTrue(result.source().contains("DyeColor.LIME.getMapColor()"));
        assertEquals(2, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_DYE_COLOR_MAP_COLOR"))
                .count());
        assertEquals(2, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_DROP_EXPERIENCE_BLOCK_CTOR_ORDER"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotReorderDropExperienceBlockOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.valueproviders.UniformInt;
                import net.minecraft.world.level.block.*;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                final class Example {
                    DropExperienceBlock block = new DropExperienceBlock(
                            UniformInt.of(3, 7),
                            BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_ORE)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void doesNotReorderDropExperienceBlockArgumentsWhenCommentsArePresent() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.valueproviders.UniformInt;
                import net.minecraft.world.level.block.*;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                final class Example {
                    DropExperienceBlock block = new DropExperienceBlock(
                            UniformInt.of(3, 7), // experience range
                            properties
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void convertsConfirmedColoredFallingBlockConstructorAndImportToSandBlock() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;

                final class Example {
                    ColoredFallingBlock block = new ColoredFallingBlock(
                            -9542316,
                            BlockBehaviour.Properties.copy(Blocks.GRAVEL)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraft.world.level.block.SandBlock;"));
        assertTrue(result.source().contains("new SandBlock("));
        assertTrue(result.source().contains("-9542316"));
        assertTrue(!result.source().contains("ColoredFallingBlock"));
        assertEquals(1, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_COLORED_FALLING_BLOCK_TO_SAND_BLOCK"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void convertsColorRgbaWrapperIntoTheSandBlockIntegerColor() {
        MigrationProfile profile = new MigrationProfile(
                "versioned-loader",
                "versioned-loader",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.ColorRGBA;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                final class Example {
                    ColoredFallingBlock block = new ColoredFallingBlock(
                            new ColorRGBA(-9542316),
                            BlockBehaviour.Properties.copy(Blocks.GRAVEL)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        String normalized = result.source().replaceAll("\\s+", " ");
        assertTrue(normalized.contains("new SandBlock( -9542316,"));
        assertTrue(!result.source().contains("ColorRGBA"));
        assertTrue(!result.source().contains("ColoredFallingBlock"));
        assertEquals(1, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_COLORED_FALLING_BLOCK_TO_SAND_BLOCK"))
                .count());
    }

    @Test
    void doesNotConvertColorRgbaWhenTheWrappedValueIsNotAnIntegerLiteral() {
        MigrationProfile profile = new MigrationProfile(
                "versioned-loader",
                "versioned-loader",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.ColorRGBA;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                final class Example {
                    ColoredFallingBlock create(int color, BlockBehaviour.Properties properties) {
                        return new ColoredFallingBlock(new ColorRGBA(color), properties);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void doesNotRemoveColorRgbaImportWhenOtherReferencesWouldRemain() {
        MigrationProfile profile = new MigrationProfile(
                "versioned-loader",
                "versioned-loader",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.ColorRGBA;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                final class Example {
                    ColorRGBA createColor(int color) {
                        return new ColorRGBA(color);
                    }
                    ColoredFallingBlock block = new ColoredFallingBlock(
                            new ColorRGBA(-9542316),
                            BlockBehaviour.Properties.copy(Blocks.GRAVEL)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void convertsColoredFallingBlockWhenItsTypeComesFromTheExactPackageWildcardImport() {
        MigrationProfile profile = new MigrationProfile(
                "versioned-loader",
                "versioned-loader",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.util.ColorRGBA;
                import net.minecraft.world.level.block.*;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                final class Example {
                    ColoredFallingBlock block = new ColoredFallingBlock(
                            new ColorRGBA(-9542316),
                            BlockBehaviour.Properties.copy(Blocks.GRAVEL)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraft.world.level.block.*;"));
        String normalized = result.source().replaceAll("\\s+", " ");
        assertTrue(normalized.contains("SandBlock block = new SandBlock( -9542316,"));
        assertTrue(!result.source().contains("ColorRGBA"));
        assertTrue(!result.source().contains("ColoredFallingBlock"));
        assertEquals(1, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_COLORED_FALLING_BLOCK_TO_SAND_BLOCK"))
                .count());
    }

    @Test
    void leavesColoredFallingBlockUnchangedWhenConstructorShapeIsNotConfirmed() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                final class Example {
                    ColoredFallingBlock create(int color, BlockBehaviour.Properties properties) {
                        return new ColoredFallingBlock(color, properties);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void doesNotConvertColoredFallingBlockWhenCommentWouldNeedToMove() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                final class Example {
                    ColoredFallingBlock block = new ColoredFallingBlock(
                            -9542316, // source dust color
                            BlockBehaviour.Properties.copy(Blocks.GRAVEL)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void doesNotConvertColoredFallingBlockOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.ColoredFallingBlock;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import net.minecraft.world.level.block.Blocks;
                final class Example {
                    ColoredFallingBlock block = new ColoredFallingBlock(
                            -9542316,
                            BlockBehaviour.Properties.copy(Blocks.GRAVEL)
                    );
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void convertsOnlyBlockBehaviourPropertiesOfFullCopyCallsForVersionedLoaderNames() {
        MigrationProfile profile = new MigrationProfile(
                "versioned-loader",
                "versioned-loader",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;

                final class Example {
                    BlockBehaviour.Properties first() {
                        return BlockBehaviour.Properties.ofFullCopy(Blocks.STONE).strength(1.0F);
                    }
                    BlockBehaviour.Properties second() {
                        return net.minecraft.world.level.block.state.BlockBehaviour.Properties
                                .ofFullCopy(Blocks.GRAVEL);
                    }
                    OtherProperties unrelated() {
                        return OtherProperties.ofFullCopy(Blocks.DIRT);
                    }
                    Object receiver() {
                        return builder.ofFullCopy(Blocks.SAND);
                    }
                    BlockBehaviour.Properties alreadyTarget() {
                        return BlockBehaviour.Properties.copy(Blocks.COBBLESTONE);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("BlockBehaviour.Properties.copy(Blocks.STONE)"));
        String normalized = result.source().replaceAll("\\s+", " ");
        assertTrue(normalized.contains(".copy(Blocks.GRAVEL)"));
        assertTrue(result.source().contains("OtherProperties.ofFullCopy(Blocks.DIRT)"));
        assertTrue(result.source().contains("builder.ofFullCopy(Blocks.SAND)"));
        assertTrue(result.source().contains("BlockBehaviour.Properties.copy(Blocks.COBBLESTONE)"));
        assertEquals(2, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_BLOCK_PROPERTIES_COPY_FACTORY"))
                .count());
    }

    @Test
    void leavesBlockPropertiesFactoryUnchangedOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                final class Example {
                    BlockBehaviour.Properties create() {
                        return BlockBehaviour.Properties.ofFullCopy(Blocks.STONE);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void doesNotMatchUnversionedLoaderNamesThatOnlyShareAPrefix() {
        MigrationProfile profile = new MigrationProfile(
                "invalid-prefix",
                "invalid-prefix",
                new EnvironmentDescriptor("1.21.1", "NeoForgeExperimental"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                final class Example {
                    BlockBehaviour.Properties create() {
                        return BlockBehaviour.Properties.ofFullCopy(Blocks.STONE);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void removesOnlyTheExactDiodeBlockCodecOverrideAndUnusedMapCodecImport() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.DiodeBlock;

                final class StochastorBlock extends DiodeBlock {
                    @Override
                    protected MapCodec<? extends DiodeBlock> codec() {
                        return simpleCodec(StochastorBlock::new);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(!result.source().contains("MapCodec"));
        assertTrue(!result.source().contains("codec()"));
        assertTrue(result.source().contains("class StochastorBlock extends DiodeBlock"));
        assertEquals(1, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains(
                        "MC1211_FORGE1201_REMOVE_UNSUPPORTED_DIODE_BLOCK_CODEC_OVERRIDE"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsSimilarDiodeCodecMethodsAndMapCodecReferencesUnchanged() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.DiodeBlock;

                final class OtherBlock extends Block {
                    @Override
                    protected MapCodec<? extends DiodeBlock> codec() {
                        return simpleCodec(OtherBlock::new);
                    }
                }

                final class WrongReturnType extends DiodeBlock {
                    @Override
                    protected MapCodec<? extends Block> codec() {
                        return simpleCodec(WrongReturnType::new);
                    }
                }

                final class DifferentFactory extends DiodeBlock {
                    @Override
                    protected MapCodec<? extends DiodeBlock> codec() {
                        return customCodec(DifferentFactory::new);
                    }
                }

                final class CommentedCodec extends DiodeBlock {
                    @Override
                    protected MapCodec<? extends DiodeBlock> codec() {
                        // This comment must not disappear.
                        return simpleCodec(CommentedCodec::new);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import com.mojang.serialization.MapCodec;"));
        assertTrue(result.source().contains("OtherBlock::new"));
        assertTrue(result.source().contains("WrongReturnType::new"));
        assertTrue(result.source().contains("customCodec(DifferentFactory::new)"));
        assertTrue(result.source().contains("This comment must not disappear."));
        assertTrue(result.source().contains("CommentedCodec::new"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.contains(
                        "MC1211_FORGE1201_REMOVE_UNSUPPORTED_DIODE_BLOCK_CODEC_OVERRIDE")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotRemoveDiodeBlockCodecOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import com.mojang.serialization.MapCodec;
                import net.minecraft.world.level.block.DiodeBlock;
                final class StochastorBlock extends DiodeBlock {
                    @Override
                    protected MapCodec<? extends DiodeBlock> codec() {
                        return simpleCodec(StochastorBlock::new);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void convertsOnlyTheTwoArgumentResourceLocationFactory() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.minecraft.resources.ResourceLocation;

                final class Example {
                    ResourceLocation mapped(String namespace, String path) {
                        return ResourceLocation.fromNamespaceAndPath(namespace, path);
                    }

                    ResourceLocation unchanged(String id) {
                        return ResourceLocation.tryParse(id);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("new ResourceLocation(namespace, path)"));
        assertTrue(result.source().contains("ResourceLocation.tryParse(id)"));
        assertEquals(1, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_RESOURCE_LOCATION_FACTORY"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void convertsFullyQualifiedResourceLocationFactoryCallsWithoutAddingImports() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;

                final class Example {
                    Object create() {
                        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("example", "test");
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "new net.minecraft.resources.ResourceLocation(\"example\", \"test\")"));
        assertTrue(!result.source().contains("import net.minecraft.resources.ResourceLocation;"));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotConvertResourceLocationFactoryOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.resources.ResourceLocation;
                final class Example {
                    ResourceLocation create() {
                        return ResourceLocation.fromNamespaceAndPath("example", "test");
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.appliedMappings().isEmpty());
    }

    @Test
    void adaptsSupportedNeoForgeModConstructorInjectionToForgeContext() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "Forge mod entrypoint annotation."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Compatible mod event bus interface."
                ),
                new SymbolMapping(
                        "net.neoforged.api.distmarker.Dist",
                        "net.minecraftforge.api.distmarker.Dist",
                        "CONSERVATIVE",
                        "Compatible physical distribution enum."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.api.distmarker.Dist;
                import net.neoforged.fml.common.Mod;

                @Mod("example")
                public final class Example {
                    private final IEventBus modBus;
                    private final Dist distribution;

                    public Example(IEventBus modBus, Dist distribution) {
                        this.modBus = modBus;
                        this.distribution = distribution;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.loading.FMLEnvironment;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.eventbus.api.IEventBus;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.api.distmarker.Dist;"));
        assertTrue(result.source().contains(
                "FMLJavaModLoadingContext oneofModContext"));
        assertTrue(result.source().contains(
                "IEventBus modBus = oneofModContext.getModEventBus();"));
        assertTrue(result.source().contains(
                "Dist distribution = FMLEnvironment.dist;"));
        assertTrue(result.source().contains("this.modBus = modBus;"));
        assertTrue(result.source().contains("this.distribution = distribution;"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_MOD_CONSTRUCTOR_CONTEXT")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsFullyQualifiedModConstructorInjectionTypesToTargetQualifiedLocals() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "Forge mod entrypoint annotation."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Compatible mod event bus interface."
                ),
                new SymbolMapping(
                        "net.neoforged.api.distmarker.Dist",
                        "net.minecraftforge.api.distmarker.Dist",
                        "CONSERVATIVE",
                        "Compatible physical distribution enum."
                )
        ));
        String source = """
                package example;
                import net.neoforged.fml.common.Mod;

                @Mod("example")
                public final class Example {
                    private final net.neoforged.bus.api.IEventBus modBus;
                    private final net.neoforged.api.distmarker.Dist distribution;

                    public Example(
                            net.neoforged.bus.api.IEventBus modBus,
                            net.neoforged.api.distmarker.Dist distribution
                    ) {
                        this.modBus = modBus;
                        this.distribution = distribution;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "net.minecraftforge.eventbus.api.IEventBus modBus = oneofModContext.getModEventBus();"));
        assertTrue(result.source().contains(
                "net.minecraftforge.api.distmarker.Dist distribution = FMLEnvironment.dist;"));
        assertFalse(result.source().contains("net.neoforged.bus.api.IEventBus"));
        assertFalse(result.source().contains("net.neoforged.api.distmarker.Dist"));
        assertTrue(result.source().contains(
                "FMLJavaModLoadingContext oneofModContext"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsExplicitSuperInvocationBeforeInjectedLocals() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "Forge mod entrypoint annotation."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Compatible mod event bus interface."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.fml.common.Mod;

                class Parent {
                    Parent() {
                    }
                }

                @Mod("example")
                public final class Example extends Parent {
                    private final IEventBus modBus;

                    public Example(IEventBus modBus) {
                        super();
                        this.modBus = modBus;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        int superIndex = result.source().indexOf("super();");
        int localIndex = result.source().indexOf("IEventBus modBus = oneofModContext.getModEventBus();");
        assertTrue(superIndex >= 0);
        assertTrue(localIndex > superIndex);
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksExplicitSuperInvocationThatDependsOnInjectedParameter() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "Forge mod entrypoint annotation."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Compatible mod event bus interface."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.fml.common.Mod;

                class Parent {
                    Parent(IEventBus bus) {
                    }
                }

                @Mod("example")
                public final class Example extends Parent {
                    public Example(IEventBus modBus) {
                        super(modBus);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("public Example(IEventBus modBus)"));
        assertFalse(result.source().contains("FMLJavaModLoadingContext"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("uses an injected parameter in an explicit this/super invocation")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void leavesUnsupportedModContainerConstructorInjectionUnchangedAndReportsBlocker() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.fml.common.Mod",
                "net.minecraftforge.fml.common.Mod",
                "CONSERVATIVE",
                "Forge mod entrypoint annotation."
        )));
        String source = """
                package example;
                import net.neoforged.fml.ModContainer;
                import net.neoforged.fml.common.Mod;

                @Mod("example")
                public final class Example {
                    public Example(ModContainer container) {
                        container.getModId();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("public Example(ModContainer container)"));
        assertFalse(result.source().contains("FMLJavaModLoadingContext"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("net.neoforged.fml.ModContainer")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsForgeConfigSpecGettersAndModLoadingContextRegistration() {
        String source = """
                package example;
                import net.neoforged.fml.ModContainer;
                import net.neoforged.fml.config.ModConfig;
                import net.neoforged.neoforge.common.ModConfigSpec;
                import java.util.HashMap;
                class ConfigValues {
                    static final HashMap<String, ModConfigSpec.BooleanValue> BOOL_CONFIGS = new HashMap<>();
                    static final HashMap<String, ModConfigSpec.IntValue> INT_CONFIGS = new HashMap<>();
                    static final HashMap<String, ModConfigSpec.DoubleValue> FLOAT_CONFIGS = new HashMap<>();
                    static boolean bool(String id) { return BOOL_CONFIGS.get(id).getAsBoolean(); }
                    static int integer(String id) { return INT_CONFIGS.get(id).getAsInt(); }
                    static double decimal(String id) { return FLOAT_CONFIGS.get(id).getAsDouble(); }
                    static void register(ModContainer container, ModConfigSpec common, ModConfigSpec client) {
                        container.registerConfig(ModConfig.Type.COMMON, common);
                        container.registerConfig(ModConfig.Type.CLIENT, client);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, configProfile());
        String normalized = result.source().replaceAll("\\s+", "");

        assertTrue(result.source().contains("import net.minecraftforge.common.ForgeConfigSpec;"));
        assertTrue(result.source().contains("import net.minecraftforge.fml.config.ModConfig;"));
        assertTrue(result.source().contains("import net.minecraftforge.fml.ModLoadingContext;"));
        assertTrue(result.source().contains("ForgeConfigSpec.BooleanValue"), result.source());
        assertTrue(result.source().contains("ForgeConfigSpec.IntValue"), result.source());
        assertTrue(result.source().contains("ForgeConfigSpec.DoubleValue"), result.source());
        assertTrue(normalized.contains("BOOL_CONFIGS.get(id).get()"));
        assertTrue(normalized.contains("INT_CONFIGS.get(id).get()"));
        assertTrue(normalized.contains("FLOAT_CONFIGS.get(id).get()"));
        assertTrue(normalized.contains("ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,common)"));
        assertTrue(normalized.contains("ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,client)"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsModContainerInjectionThroughForgeModLoadingContext() {
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.fml.ModContainer;
                import net.neoforged.fml.common.Mod;

                @Mod("example")
                public final class Example {
                    private final IEventBus eventBus;
                    private final ModContainer container;
                    public Example(IEventBus eventBus, ModContainer container) {
                        this.eventBus = eventBus;
                        this.container = container;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, configProfile());

        assertTrue(result.source().contains("import net.minecraftforge.fml.ModLoadingContext;"));
        assertTrue(result.source().contains("import net.minecraftforge.fml.ModContainer;"));
        assertTrue(result.source().contains("ModContainer container = ModLoadingContext.get().getActiveContainer();"));
        assertTrue(result.source().contains("FMLJavaModLoadingContext oneofModContext"));
        assertTrue(result.source().contains("IEventBus eventBus = oneofModContext.getModEventBus();"));
        assertFalse(result.source().contains("net.neoforged.fml.ModContainer"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void convertsDirectCancellableEventInterfaceToForgeCancelableAnnotation() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event base type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.Event;
                import net.neoforged.bus.api.ICancellableEvent;

                public final class ExampleEvent extends Event implements ICancellableEvent {
                    @Override
                    public void setCanceled(boolean canceled) {
                        ICancellableEvent.super.setCanceled(canceled);
                    }

                    public boolean canceled() {
                        return ICancellableEvent.super.isCanceled();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("@net.minecraftforge.eventbus.api.Cancelable"));
        assertTrue(result.source().contains("extends Event"));
        assertFalse(result.source().contains("implements ICancellableEvent"));
        assertFalse(result.source().contains("net.neoforged.bus.api.ICancellableEvent"));
        assertTrue(result.source().contains("super.setCanceled(canceled)"));
        assertTrue(result.source().contains("super.isCanceled()"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_CANCELLABLE_EVENT")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void convertsFullyQualifiedCancellableEventInterfaceWithoutAnImport() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.bus.api.Event",
                "net.minecraftforge.eventbus.api.Event",
                "CONSERVATIVE",
                "Event base type mapping."
        )));
        String source = """
                package example;

                public final class ExampleEvent
                        extends net.neoforged.bus.api.Event
                        implements net.neoforged.bus.api.ICancellableEvent {
                    @Override
                    public void setCanceled(boolean canceled) {
                        net.neoforged.bus.api.ICancellableEvent.super.setCanceled(canceled);
                    }

                    public boolean canceled() {
                        return net.neoforged.bus.api.ICancellableEvent.super.isCanceled();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("@net.minecraftforge.eventbus.api.Cancelable"));
        assertTrue(result.source().contains("extends net.minecraftforge.eventbus.api.Event"));
        assertFalse(result.source().contains("net.neoforged.bus.api.ICancellableEvent"));
        assertFalse(result.source().contains("implements "));
        assertTrue(result.source().contains("super.setCanceled(canceled)"));
        assertTrue(result.source().contains("super.isCanceled()"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_CANCELLABLE_EVENT")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksFullyQualifiedCancellableInterfaceUsesOutsideImplementsClauses() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.bus.api.Event",
                "net.minecraftforge.eventbus.api.Event",
                "CONSERVATIVE",
                "Event base type mapping."
        )));
        String source = """
                package example;

                final class ExampleEvent
                        extends net.neoforged.bus.api.Event
                        implements net.neoforged.bus.api.ICancellableEvent {
                }

                final class Example {
                    void inspect(net.neoforged.bus.api.ICancellableEvent event) {
                        event.isCanceled();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("implements net.neoforged.bus.api.ICancellableEvent"));
        assertTrue(result.source().contains("inspect(net.neoforged.bus.api.ICancellableEvent event)"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("ICancellableEvent is used outside a direct implements clause")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksCancellableInterfaceWhenEventBaseClassIsNotProven() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.neoforged.bus.api.ICancellableEvent;

                public final class Example implements ICancellableEvent {
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("implements ICancellableEvent"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("@Cancelable conversion requires a direct")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksOtherCancellableInterfaceTypeUsesBeforeChangingEventClass() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.bus.api.Event",
                "net.minecraftforge.eventbus.api.Event",
                "CONSERVATIVE",
                "Event base type mapping."
        )));
        String source = """
                package example;
                import net.neoforged.bus.api.Event;
                import net.neoforged.bus.api.ICancellableEvent;

                final class ExampleEvent extends Event implements ICancellableEvent {
                }

                final class Example {
                    void inspect(ICancellableEvent event) {
                        event.isCanceled();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("implements ICancellableEvent"));
        assertTrue(result.source().contains("inspect(ICancellableEvent event)"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("ICancellableEvent is used outside a direct implements clause")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void rewritesEventBusSubscriberNestedAnnotationAndGameBusConstantButKeepsRoutingGate() {
        MigrationProfile profile = new MigrationProfile(
                "event-bus-subscriber",
                "event-bus-subscriber",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping(
                                "net.neoforged.fml.common.EventBusSubscriber",
                                "net.minecraftforge.fml.common.Mod.EventBusSubscriber",
                                "CONSERVATIVE",
                                "Top-level NeoForge annotation to nested Forge annotation."
                        ),
                        new SymbolMapping(
                                "net.neoforged.fml.common.EventBusSubscriber.Bus",
                                "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus",
                                "CONSERVATIVE",
                                "Nested bus enum type mapping."
                        )
                ),
                List.of(new ManualGate(
                        "neoforge-event-bus-subscriber-routing",
                        "NeoForge automatic event subscriber routing",
                        "BLOCKED",
                        List.of("EventBusSubscriber"),
                        "NeoForge routes listeners per event type, while Forge chooses one bus per annotated class."
                ))
        );
        String source = """
                package example;
                import net.neoforged.fml.common.EventBusSubscriber;
                import net.neoforged.fml.common.EventBusSubscriber.Bus;

                @EventBusSubscriber(bus = Bus.GAME)
                final class Example {
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.common.Mod.EventBusSubscriber;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;"));
        assertTrue(result.source().contains("@EventBusSubscriber(bus = Bus.FORGE)"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_EVENT_BUS_SUBSCRIBER_BUS")));
        assertTrue(result.gateMatches().stream()
                .anyMatch(match -> match.contains("neoforge-event-bus-subscriber-routing")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsEventBusApiSemanticGateAndAdaptsValueReturningPostCalls() {
        MigrationProfile profile = new MigrationProfile(
                "eventbus-semantics",
                "eventbus-semantics",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping(
                                "net.neoforged.bus.api.IEventBus",
                                "net.minecraftforge.eventbus.api.IEventBus",
                                "CONSERVATIVE",
                                "Import path mapping only."
                        ),
                        new SymbolMapping(
                                "net.neoforged.bus.api.Event",
                                "net.minecraftforge.eventbus.api.Event",
                                "CONSERVATIVE",
                                "Base event type import mapping."
                        )
                ),
                List.of(new ManualGate(
                        "neoforge-eventbus-api-semantics",
                        "NeoForge EventBus API semantics",
                        "BLOCKED",
                        List.of("IEventBus"),
                        "post(event) and addListener overloads differ between the pinned Bus versions."
                ))
        );
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.Event;

                final class Example {
                    Event post(IEventBus bus, Event event) {
                        return bus.post(event);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "import net.minecraftforge.eventbus.api.IEventBus;"));
        assertTrue(result.source().contains("return bus.fire(event);"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_POST_RETURN")));
        assertTrue(result.gateMatches().stream()
                .anyMatch(match -> match.contains("neoforge-eventbus-api-semantics")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsOnlyVerifiedEventBusAddListenerOverloads() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.EventPriority",
                        "net.minecraftforge.eventbus.api.EventPriority",
                        "CONSERVATIVE",
                        "Event priority type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event base type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.EventPriority;

                final class Example {
                    static final class ExampleEvent extends net.neoforged.bus.api.Event {
                    }

                    static void onEvent(ExampleEvent event) {
                    }

                    void register(IEventBus bus) {
                        bus.addListener(ExampleEvent.class, Example::onEvent);
                        bus.addListener(EventPriority.HIGH, ExampleEvent.class, Example::onEvent);
                        bus.addListener(true, Example::onEvent);
                        bus.addListener(false, ExampleEvent.class, Example::onEvent);
                        bus.addListener(EventPriority.HIGH, true, Example::onEvent);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "EventPriority.NORMAL, false, ExampleEvent.class, Example::onEvent"));
        assertTrue(result.source().contains(
                "EventPriority.HIGH, false, ExampleEvent.class, Example::onEvent"));
        assertTrue(result.source().contains(
                "EventPriority.NORMAL, true, Example::onEvent"));
        assertTrue(result.source().contains(
                "EventPriority.NORMAL, false, ExampleEvent.class, Example::onEvent"));
        assertTrue(result.source().contains(
                "bus.addListener(EventPriority.HIGH, true, Example::onEvent);"));
        assertTrue(result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_ADD_LISTENER"))
                .count() == 4);
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsEventBusAddListenerCallsThroughUnqualifiedTypedFields() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.EventPriority",
                        "net.minecraftforge.eventbus.api.EventPriority",
                        "CONSERVATIVE",
                        "Event priority type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event base type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.EventPriority;
                import net.neoforged.bus.api.Event;

                final class Example {
                    private final IEventBus eventBus;

                    Example(IEventBus eventBus) {
                        this.eventBus = eventBus;
                    }

                    static final class ExampleEvent extends Event {
                    }

                    static void onEvent(ExampleEvent event) {
                    }

                    void register() {
                        eventBus.addListener(ExampleEvent.class, Example::onEvent);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("eventBus.addListener("));
        assertTrue(result.source().contains("EventPriority.NORMAL"));
        assertTrue(result.source().contains("false"));
        assertTrue(result.source().contains("ExampleEvent.class"));
        assertTrue(result.source().contains("Example::onEvent"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_ADD_LISTENER")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsEventBusAddListenerWithTypedEventClassParametersAndFields() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.EventPriority",
                        "net.minecraftforge.eventbus.api.EventPriority",
                        "CONSERVATIVE",
                        "Event priority type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event base type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.EventPriority;
                import net.neoforged.bus.api.Event;

                final class Example {
                    private final IEventBus bus;
                    private final Class<? extends Event> fieldEventType;

                    Example(IEventBus bus, Class<? extends Event> fieldEventType) {
                        this.bus = bus;
                        this.fieldEventType = fieldEventType;
                    }

                    static void onEvent(Event event) {
                    }

                    void register(Class<? extends Event> parameterEventType) {
                        bus.addListener(parameterEventType, Example::onEvent);
                        bus.addListener(fieldEventType, Example::onEvent);
                        bus.addListener(this.fieldEventType, Example::onEvent);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("EventPriority.NORMAL"));
        assertTrue(result.source().contains("false"));
        assertTrue(result.source().contains("parameterEventType"));
        assertTrue(result.source().contains("fieldEventType"));
        assertEquals(3, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_ADD_LISTENER"))
                .count());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotResolveShadowingOrLocalClassVariablesAsEventTypes() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event base type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.Event;

                final class Example {
                    private final IEventBus bus;
                    private final Class<? extends Event> eventType;

                    void onEvent(Event event) {
                    }

                    void register(Object eventType) {
                        bus.addListener(eventType, this::onEvent);
                    }

                    void registerLocal() {
                        Object eventType = null;
                        bus.addListener(eventType, this::onEvent);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("bus.addListener(eventType,"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_ADD_LISTENER")));
        assertEquals(2, result.unresolvedApis().stream()
                .filter(api -> api.contains("unverified two-argument overload"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotTreatShadowingNonEventBusParameterAsAnEventBusField() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.EventPriority",
                        "net.minecraftforge.eventbus.api.EventPriority",
                        "CONSERVATIVE",
                        "Event priority type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event base type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.Event;
                
                final class Example {
                    private final IEventBus eventBus;

                    static final class ExampleEvent extends Event {
                    }

                    static void onEvent(ExampleEvent event) {
                    }

                    void register(Object eventBus) {
                        eventBus.addListener(ExampleEvent.class, Example::onEvent);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "eventBus.addListener(ExampleEvent.class, Example::onEvent);"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_ADD_LISTENER")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksEventBusAddListenerWhenClassArgumentTypeCannotBeProven() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                final class Example {
                    void register(IEventBus bus, Class<?> eventClass, java.util.function.Consumer<?> listener) {
                        bus.addListener(eventClass, listener);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("bus.addListener(eventClass, listener);"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("unverified two-argument overload")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void leavesStatementOnlyEventBusPostCallsUnchanged() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.Event;

                final class Example {
                    void post(IEventBus bus, Event event) {
                        bus.post(event);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("bus.post(event);"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.contains("MC1211_FORGE1201_EVENTBUS_POST_RETURN")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsEventBusPostCallsOnExplicitlyTypedFields() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.Event;

                final class Example {
                    private final IEventBus bus;

                    Example(IEventBus bus) {
                        this.bus = bus;
                    }

                    Event post(Event event) {
                        return this.bus.post(event);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("return this.bus.fire(event);"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksUnsupportedPerPhaseEventBusPostOverload() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.IEventBus",
                        "net.minecraftforge.eventbus.api.IEventBus",
                        "CONSERVATIVE",
                        "Event bus type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Event type mapping."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.EventPriority",
                        "net.minecraftforge.eventbus.api.EventPriority",
                        "CONSERVATIVE",
                        "Event priority type mapping."
                )
        ));
        String source = """
                package example;
                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.bus.api.Event;
                import net.neoforged.bus.api.EventPriority;

                final class Example {
                    Event post(IEventBus bus, Event event) {
                        return bus.post(EventPriority.NORMAL, event);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("bus.post(EventPriority.NORMAL, event)"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("IEventBus.post(EventPriority, Event)")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void rewritesFullyQualifiedEventBusSubscriberAndGameBusReferences() {
        MigrationProfile profile = new MigrationProfile(
                "event-bus-subscriber-qualified",
                "event-bus-subscriber-qualified",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping(
                                "net.neoforged.fml.common.EventBusSubscriber",
                                "net.minecraftforge.fml.common.Mod.EventBusSubscriber",
                                "CONSERVATIVE",
                                "Top-level NeoForge annotation to nested Forge annotation."
                        ),
                        new SymbolMapping(
                                "net.neoforged.fml.common.EventBusSubscriber.Bus",
                                "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus",
                                "CONSERVATIVE",
                                "Nested bus enum type mapping."
                        )
                ),
                List.of(new ManualGate(
                        "neoforge-event-bus-subscriber-routing",
                        "NeoForge automatic event subscriber routing",
                        "BLOCKED",
                        List.of("EventBusSubscriber"),
                        "NeoForge routes listeners per event type, while Forge chooses one bus per annotated class."
                ))
        );
        String source = """
                package example;

                @net.neoforged.fml.common.EventBusSubscriber(
                        bus = net.neoforged.fml.common.EventBusSubscriber.Bus.GAME
                )
                final class Example {
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "@net.minecraftforge.fml.common.Mod.EventBusSubscriber"));
        assertTrue(result.source().contains(
                "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE"));
        assertFalse(result.source().contains("net.neoforged.fml.common.EventBusSubscriber"));
        assertTrue(result.gateMatches().stream()
                .anyMatch(match -> match.contains("neoforge-event-bus-subscriber-routing")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void mapsSharedPhysicalDistAndFmlEnvironmentTypes() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.api.distmarker.Dist",
                        "net.minecraftforge.api.distmarker.Dist",
                        "CONSERVATIVE",
                        "Shared physical distribution enum."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.loading.FMLEnvironment",
                        "net.minecraftforge.fml.loading.FMLEnvironment",
                        "CONSERVATIVE",
                        "Shared dist and production fields."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.loading.FMLPaths",
                        "net.minecraftforge.fml.loading.FMLPaths",
                        "CONSERVATIVE",
                        "Shared game and config directory paths."
                )
        ));
        String source = """
                package example;
                import net.neoforged.api.distmarker.Dist;
                import net.neoforged.fml.loading.FMLEnvironment;
                import net.neoforged.fml.loading.FMLPaths;

                final class Example {
                    boolean isClient() {
                        return FMLEnvironment.dist == Dist.CLIENT;
                    }

                    java.nio.file.Path configDirectory() {
                        return FMLPaths.CONFIGDIR.get();
                    }

                    boolean isProduction() {
                        return FMLEnvironment.production;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraftforge.api.distmarker.Dist;"));
        assertTrue(result.source().contains("import net.minecraftforge.fml.loading.FMLEnvironment;"));
        assertTrue(result.source().contains("import net.minecraftforge.fml.loading.FMLPaths;"));
        assertTrue(result.source().contains("FMLEnvironment.dist == Dist.CLIENT"));
        assertTrue(result.source().contains("FMLPaths.CONFIGDIR.get()"));
        assertTrue(result.source().contains("FMLEnvironment.production"));
        assertTrue(!result.source().contains("net.neoforged.api.distmarker.Dist"));
        assertTrue(!result.source().contains("net.neoforged.fml.loading.FMLEnvironment"));
        assertTrue(!result.source().contains("net.neoforged.fml.loading.FMLPaths"));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void mapsVerifiedFmlLifecycleEventsAndInterModCommsTypes() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.fml.InterModComms",
                        "net.minecraftforge.fml.InterModComms",
                        "CONSERVATIVE",
                        "Matching IMC sendTo, getMessages, and IMCMessage record accessors."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.event.lifecycle.FMLDedicatedServerSetupEvent",
                        "net.minecraftforge.fml.event.lifecycle.FMLDedicatedServerSetupEvent",
                        "CONSERVATIVE",
                        "Matching dedicated-server lifecycle event type and inherited enqueueWork API."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent",
                        "net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent",
                        "CONSERVATIVE",
                        "Matching load-complete lifecycle event type."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.event.lifecycle.InterModEnqueueEvent",
                        "net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent",
                        "CONSERVATIVE",
                        "Matching inter-mod enqueue event type and inherited parallel-dispatch API."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.event.lifecycle.InterModProcessEvent",
                        "net.minecraftforge.fml.event.lifecycle.InterModProcessEvent",
                        "CONSERVATIVE",
                        "Matching inter-mod process event type and inherited IMC stream API."
                )
        ));
        String source = """
                package example;
                import net.neoforged.fml.InterModComms;
                import net.neoforged.fml.event.lifecycle.FMLDedicatedServerSetupEvent;
                import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
                import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
                import net.neoforged.fml.event.lifecycle.InterModProcessEvent;
                import java.util.stream.Stream;

                final class Example {
                    void enqueue(InterModEnqueueEvent event) {
                        InterModComms.sendTo("target", "example", () -> "message");
                    }

                    Stream<InterModComms.IMCMessage> process(InterModProcessEvent event) {
                        return event.getIMCStream(method -> method.equals("example"));
                    }

                    void dedicatedSetup(FMLDedicatedServerSetupEvent event) {
                        event.enqueueWork(() -> {});
                    }

                    void loadingComplete(FMLLoadCompleteEvent event) {
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraftforge.fml.InterModComms;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.event.lifecycle.FMLDedicatedServerSetupEvent;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;"));
        assertTrue(result.source().contains("InterModComms.sendTo("));
        assertTrue(result.source().contains("event.getIMCStream("));
        assertTrue(result.source().contains("event.enqueueWork("));
        assertEquals(5, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("net.neoforged.fml"))
                .count());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsNeoForgePayloadRegistrationDetailsForSimpleChannelMigration() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
                import net.neoforged.neoforge.network.registration.PayloadRegistrar;

                final class Example {
                    void register(RegisterPayloadHandlersEvent event) {
                        PayloadRegistrar registrar = event.registrar("1");
                        registrar.playToClient(ClientPayload.TYPE, ClientPayload.STREAM_CODEC, ClientPayload::handle);
                        event.registrar("2")
                                .optional()
                                .executesOn(net.neoforged.neoforge.network.registration.HandlerThread.NETWORK)
                                .playToServer(ServerPayload.TYPE, ServerPayload.STREAM_CODEC, ServerPayload::handle);
                        var inferredRegistrar = event.registrar("3");
                        inferredRegistrar.playBidirectional(
                                BidirectionalPayload.TYPE,
                                BidirectionalPayload.STREAM_CODEC,
                                BidirectionalPayload::handle
                        );
                    }

                    void unrelated(Object registrar) {
                        registrar.playToClient(null, null, null);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertEquals(3, result.unresolvedApis().size());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("route=PLAY_CLIENTBOUND")
                        && api.contains("payloadType=ClientPayload.TYPE")
                        && api.contains("codec=ClientPayload.STREAM_CODEC")
                        && api.contains("handler=ClientPayload::handle")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("route=PLAY_SERVERBOUND")
                        && api.contains("payloadType=ServerPayload.TYPE")
                        && api.contains("handlerThread=net.neoforged.neoforge.network.registration.HandlerThread.NETWORK")
                        && api.contains("registrarOptions=optional")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("route=PLAY_BIDIRECTIONAL")
                        && api.contains("payloadType=BidirectionalPayload.TYPE")
                        && api.contains("handler=BidirectionalPayload::handle")));
        assertTrue(result.unresolvedApis().stream()
                .allMatch(api -> api.contains("SimpleChannel message ID")
                        && api.contains("FriendlyByteBuf encoder/decoder")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsBuiltinDataComponentReadsAndWritesOnTypedItemStacks() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.minecraft.core.component.DataComponentMap;
                import net.minecraft.core.component.DataComponentPatch;
                import net.minecraft.core.component.DataComponents;
                import net.minecraft.world.item.ItemStack;
                import static net.minecraft.core.component.DataComponents.CUSTOM_NAME;

                final class Example {
                    void inspect(ItemStack stack) {
                        stack.get(DataComponents.CUSTOM_NAME);
                        stack.getOrDefault(DataComponents.ENCHANTMENTS, null);
                        stack.has(DataComponents.CUSTOM_NAME);
                        stack.set(DataComponents.CUSTOM_NAME, null);
                        stack.remove(DataComponents.CUSTOM_NAME);
                        stack.get(CUSTOM_NAME);
                        stack.update(DataComponents.CUSTOM_NAME, null, value -> value);
                        stack.update(DataComponents.ENCHANTMENTS, null, null, (current, change) -> current);
                        DataComponentPatch patch = null;
                        DataComponentMap components = null;
                        stack.applyComponents(patch);
                        stack.applyComponents(components);
                        stack.applyComponentsAndValidate(patch);
                    }

                    void unrelated(Other other, DataComponentPatch patch) {
                        other.get(DataComponents.CUSTOM_NAME);
                        other.applyComponents(patch);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertEquals(11, result.unresolvedApis().size());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.get")
                        && api.contains("component=DataComponents.CUSTOM_NAME")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.getOrDefault")
                        && api.contains("component=DataComponents.ENCHANTMENTS")
                        && api.contains("defaultValue=null")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.has")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.set")
                        && api.contains("value=null")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.remove")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("component=CUSTOM_NAME")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.update")
                        && api.contains("component=DataComponents.CUSTOM_NAME")
                        && api.contains("defaultValue=null")
                        && api.contains("updater=value -> value")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.update")
                        && api.contains("component=DataComponents.ENCHANTMENTS")
                        && api.contains("defaultValue=null")
                        && api.contains("updateValue=null")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.applyComponents")
                        && api.contains("argument=patch")
                        && api.contains("acceptedTypes=DataComponentPatch or DataComponentMap")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.applyComponents")
                        && api.contains("argument=components")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.applyComponentsAndValidate")
                        && api.contains("acceptedTypes=DataComponentPatch")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsFullyQualifiedDataComponentsOnFullyQualifiedItemStackFieldsAndLocals() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;

                final class Example {
                    private final net.minecraft.world.item.ItemStack stored = null;

                    void inspectField() {
                        this.stored.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
                    }

                    void inspectLocal() {
                        net.minecraft.world.item.ItemStack local = null;
                        local.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, null);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertEquals(2, result.unresolvedApis().size());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.get")
                        && api.contains("DataComponents.CUSTOM_NAME")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.set")
                        && api.contains("DataComponents.CUSTOM_NAME")
                        && api.contains("value=null")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void inventoriesStaticWildcardDataComponentImportsOnTypedItemStacks() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.minecraft.world.item.ItemStack;
                import static net.minecraft.core.component.DataComponents.*;

                final class Example {
                    void inspect(ItemStack stack) {
                        stack.get(CUSTOM_NAME);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertEquals(1, result.unresolvedApis().size());
        assertTrue(result.unresolvedApis().get(0).contains("operation=ItemStack.get"));
        assertTrue(result.unresolvedApis().get(0).contains("component=CUSTOM_NAME"));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsCustomDataComponentRegistrationNamesAndPersistenceCodecs() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.neoforged.neoforge.registries.*;
                import net.minecraft.core.registries.Registries;

                final class Example {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");

                    static final Object ENERGY = COMPONENTS.registerComponentType(
                            "energy",
                            builder -> builder.persistent(ExtraCodecs.NON_NEGATIVE_INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    );
                    static final Object LOCAL_ONLY = COMPONENTS.registerComponentType(
                            "local_only",
                            builder -> builder.persistent(Codec.INT)
                    );

                    void inferredAndInline() {
                        var inferred = DeferredRegister.createDataComponents(
                                Registries.DATA_COMPONENT_TYPE, "example"
                        );
                        inferred.registerComponentType(
                                "inferred",
                                builder -> builder.persistent(Codec.LONG)
                        );
                        DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example")
                                .registerComponentType(
                                        "inline",
                                        builder -> builder.persistent(Codec.STRING)
                                );
                    }

                    void unrelated(Object registry) {
                        registry.registerComponentType("not_a_component", builder -> builder.persistent(Codec.INT));
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        List<String> registrations = result.unresolvedApis().stream()
                .filter(api -> api.contains("NeoForge DataComponentType registration"))
                .toList();
        assertEquals(4, registrations.size());
        assertTrue(registrations.stream()
                .anyMatch(api -> api.contains("id=\"energy\"")
                        && api.contains("persistentCodec=ExtraCodecs.NON_NEGATIVE_INT")
                        && api.contains("networkCodec=ByteBufCodecs.VAR_INT")));
        assertTrue(registrations.stream()
                .anyMatch(api -> api.contains("id=\"local_only\"")
                        && api.contains("persistentCodec=Codec.INT")
                        && api.contains("networkCodec=not declared")));
        assertTrue(registrations.stream()
                .anyMatch(api -> api.contains("id=\"inferred\"")
                        && api.contains("persistentCodec=Codec.LONG")));
        assertTrue(registrations.stream()
                .anyMatch(api -> api.contains("id=\"inline\"")
                        && api.contains("persistentCodec=Codec.STRING")));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("DeferredRegister.DataComponents")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void linksCustomDataComponentRegistrationsToItemStackReadWriteCallsites() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.world.item.ItemStack;
                import net.neoforged.neoforge.registries.DeferredHolder;
                import net.neoforged.neoforge.registries.DeferredRegister;
                import static example.TestMod.STORED_FLUID;

                public final class TestMod {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> STORED_FLUID =
                            COMPONENTS.registerComponentType(
                                    "stored_fluid",
                                    builder -> builder.persistent(Codec.INT)
                                            .networkSynchronized(ByteBufCodecs.VAR_INT)
                            );

                    void use(ItemStack stack) {
                        stack.get(STORED_FLUID);
                        stack.getOrDefault(STORED_FLUID, 0);
                        stack.set(STORED_FLUID, 5);
                        stack.remove(STORED_FLUID);
                        stack.update(STORED_FLUID, 0, current -> current + 1);

                        var local = COMPONENTS.registerComponentType(
                                "local_counter",
                                builder -> builder.persistent(Codec.LONG)
                        );
                        stack.set(local, 7L);
                    }
                }

                final class ExternalAccess {
                    void read(ItemStack stack) {
                        stack.get(TestMod.STORED_FLUID);
                    }

                    void unrelated(Other other) {
                        other.get(TestMod.STORED_FLUID);
                    }

                    void shadowedParameter(ItemStack stack, Object STORED_FLUID) {
                        stack.set(STORED_FLUID, 8);
                    }

                    void shadowedLocal(ItemStack stack) {
                        Object STORED_FLUID = new Object();
                        stack.set(STORED_FLUID, 9);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        List<String> registrations = result.unresolvedApis().stream()
                .filter(api -> api.contains("NeoForge DataComponentType registration"))
                .toList();
        List<String> accesses = result.unresolvedApis().stream()
                .filter(api -> api.contains("Minecraft Custom DataComponent access"))
                .toList();

        assertTrue(registrations.stream()
                .anyMatch(api -> api.contains("symbol=example.TestMod.STORED_FLUID")
                        && api.contains("id=\"stored_fluid\"")
                        && api.contains("persistentCodec=Codec.INT")
                        && api.contains("networkCodec=ByteBufCodecs.VAR_INT")));
        assertTrue(registrations.stream()
                .anyMatch(api -> api.contains("symbol=example.TestMod.local")
                        && api.contains("id=\"local_counter\"")
                        && api.contains("persistentCodec=Codec.LONG")));
        assertEquals(7, accesses.size());
        assertTrue(accesses.stream()
                .anyMatch(api -> api.contains("operation=ItemStack.get")
                        && api.contains("component=example.TestMod.STORED_FLUID")
                        && api.contains("registrationId=\"stored_fluid\"")));
        assertTrue(accesses.stream()
                .anyMatch(api -> api.contains("operation=ItemStack.getOrDefault")
                        && api.contains("defaultValue=0")));
        assertTrue(accesses.stream()
                .anyMatch(api -> api.contains("operation=ItemStack.set")
                        && api.contains("value=5")));
        assertTrue(accesses.stream()
                .anyMatch(api -> api.contains("operation=ItemStack.remove")));
        assertTrue(accesses.stream()
                .anyMatch(api -> api.contains("operation=ItemStack.update")
                        && api.contains("defaultValue=0")));
        assertTrue(accesses.stream()
                .anyMatch(api -> api.contains("registrationId=\"local_counter\"")
                        && api.contains("value=7L")));
        assertTrue(result.unresolvedApis().stream()
                .noneMatch(api -> api.contains("operation=Other.get")));
        assertEquals(2, result.unresolvedApis().stream()
                .filter(api -> api.contains("Custom DataComponent holder name STORED_FLUID is shadowed"))
                .count());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksShadowedDataComponentNamesFromStaticWildcardImports() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;
                import net.minecraft.world.item.ItemStack;
                import static net.minecraft.core.component.DataComponents.*;

                final class Example {
                    void inspect(ItemStack stack, Object CUSTOM_NAME) {
                        stack.get(CUSTOM_NAME);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("Data Component simple name CUSTOM_NAME is shadowed")));
        assertFalse(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("operation=ItemStack.get")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void mapsRegisterEventAndModBusBaseTypesWithoutChangingRegistrationCalls() {
        MigrationProfile profile = registryProfile(List.of(
                new SymbolMapping(
                        "net.neoforged.bus.api.Event",
                        "net.minecraftforge.eventbus.api.Event",
                        "CONSERVATIVE",
                        "Exact event base class."
                ),
                new SymbolMapping(
                        "net.neoforged.bus.api.EventPriority",
                        "net.minecraftforge.eventbus.api.EventPriority",
                        "CONSERVATIVE",
                        "Exact event priority enum."
                ),
                new SymbolMapping(
                        "net.neoforged.fml.event.IModBusEvent",
                        "net.minecraftforge.fml.event.IModBusEvent",
                        "CONSERVATIVE",
                        "Exact mod bus marker."
                ),
                new SymbolMapping(
                        "net.neoforged.neoforge.registries.RegisterEvent",
                        "net.minecraftforge.registries.RegisterEvent",
                        "CONSERVATIVE",
                        "Matching RegisterEvent overloads."
                )
        ));
        String source = """
                package example;
                import java.util.function.Supplier;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.resources.ResourceLocation;
                import net.minecraft.world.level.block.Block;
                import net.neoforged.bus.api.Event;
                import net.neoforged.bus.api.EventPriority;
                import net.neoforged.fml.event.IModBusEvent;
                import net.neoforged.neoforge.registries.RegisterEvent;

                final class Example extends Event implements IModBusEvent {
                    EventPriority priority() {
                        return EventPriority.HIGH;
                    }

                    void register(RegisterEvent event, Supplier<Block> block) {
                        event.register(
                                Registries.BLOCK,
                                ResourceLocation.fromNamespaceAndPath("example", "test"),
                                block
                        );
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "import net.minecraftforge.registries.RegisterEvent;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.event.IModBusEvent;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.eventbus.api.Event;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.eventbus.api.EventPriority;"));
        assertTrue(result.source().contains("event.register("));
        assertTrue(result.source().contains("Registries.BLOCK,"));
        assertTrue(result.source().contains(
                "new ResourceLocation(\"example\", \"test\")"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_RESOURCE_LOCATION_FACTORY")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void mapsExactVanillaDeferredRegistersToForgeRegistries() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.neoforge.registries.DeferredRegister",
                "net.minecraftforge.registries.DeferredRegister",
                "CONSERVATIVE",
                "Forge has the matching IForgeRegistry factory overload."
        )));
        String source = """
                package example;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class Example {
                    static final DeferredRegister<Block> BLOCKS =
                            DeferredRegister.create(BuiltInRegistries.BLOCK, "example");
                    static final DeferredRegister<Item> ITEMS =
                            DeferredRegister.create(BuiltInRegistries.ITEM, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "DeferredRegister.create(ForgeRegistries.BLOCKS, \"example\")"));
        assertTrue(result.source().contains(
                "DeferredRegister.create(ForgeRegistries.ITEMS, \"example\")"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.registries.ForgeRegistries;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.registries.DeferredRegister;"));
        assertTrue(!result.source().contains(
                "import net.minecraft.core.registries.BuiltInRegistries;"));
        assertEquals(2, result.appliedMappings().stream()
                .filter(mapping -> mapping.contains("MC1211_FORGE1201_DEFERRED_REGISTER_BUILTIN_REGISTRY"))
                .count());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void leavesResourceKeyDeferredRegisterFactoryCallsUntouched() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.neoforge.registries.DeferredRegister",
                "net.minecraftforge.registries.DeferredRegister",
                "CONSERVATIVE",
                "Forge retains the ResourceKey factory overload."
        )));
        String source = """
                package example;
                import net.minecraft.core.registries.Registries;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class Example {
                    static final DeferredRegister<Block> BLOCKS =
                            DeferredRegister.create(Registries.BLOCK, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("DeferredRegister.create(Registries.BLOCK, \"example\")"));
        assertTrue(!result.source().contains("ForgeRegistries."));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.contains("MC1211_FORGE1201_DEFERRED_REGISTER_BUILTIN_REGISTRY")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsBuiltInRegistriesWithoutVerifiedForgeRegistryEquivalents() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.neoforge.registries.DeferredRegister",
                "net.minecraftforge.registries.DeferredRegister",
                "CONSERVATIVE",
                "DeferredRegister type mapping."
        )));
        String source = """
                package example;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class Example {
                    static final DeferredRegister<GameEvent> EVENTS =
                            DeferredRegister.create(BuiltInRegistries.DEBUG_SUBSCRIPTION, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("BuiltInRegistries.DEBUG_SUBSCRIPTION"));
        assertTrue(result.unresolvedApis().contains("BuiltInRegistries.DEBUG_SUBSCRIPTION"));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(mapping -> mapping.contains("MC1211_FORGE1201_DEFERRED_REGISTER_BUILTIN_REGISTRY")));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void convertsGameEventRegistryInstanceToTheForgeResourceKeyOverload() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.neoforge.registries.DeferredRegister",
                "net.minecraftforge.registries.DeferredRegister",
                "CONSERVATIVE",
                "Forge retains the ResourceKey factory overload."
        )));
        String source = """
                package example;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class Example {
                    static final DeferredRegister<GameEvent> EVENTS =
                            DeferredRegister.create(BuiltInRegistries.GAME_EVENT, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "DeferredRegister.create(Registries.GAME_EVENT, \"example\")"));
        assertTrue(result.source().contains(
                "import net.minecraft.core.registries.Registries;"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.registries.DeferredRegister;"));
        assertTrue(!result.source().contains(
                "import net.minecraft.core.registries.BuiltInRegistries;"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void reportsSpecializedDeferredRegisterFactoriesAndTypesAsBlockers() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.neoforge.registries.DeferredRegister",
                "net.minecraftforge.registries.DeferredRegister",
                "CONSERVATIVE",
                "Only the generic DeferredRegister API is supported."
        )));
        String source = """
                package example;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class Example {
                    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.unresolvedApis().contains(
                "net.neoforged.neoforge.registries.DeferredRegister.Blocks"));
        assertTrue(result.unresolvedApis().contains("DeferredRegister.createBlocks"));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void recognizesBuiltInRegistriesThroughPackageWildcardImports() {
        MigrationProfile profile = registryProfile(List.of(new SymbolMapping(
                "net.neoforged.neoforge.registries.DeferredRegister",
                "net.minecraftforge.registries.DeferredRegister",
                "CONSERVATIVE",
                "Exact DeferredRegister type mapping."
        )));
        String source = """
                package example;
                import net.minecraft.core.registries.*;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class Example {
                    static final DeferredRegister<Block> BLOCKS =
                            DeferredRegister.create(BuiltInRegistries.BLOCK, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("ForgeRegistries.BLOCKS"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void supportsFullyQualifiedDeferredRegisterCallsWithoutImports() {
        MigrationProfile profile = registryProfile(List.of());
        String source = """
                package example;

                final class Example {
                    static final Object BLOCKS = net.neoforged.neoforge.registries.DeferredRegister.create(
                            net.minecraft.core.registries.BuiltInRegistries.BLOCK, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("ForgeRegistries.BLOCKS"));
        assertTrue(result.source().contains(
                "net.minecraftforge.registries.DeferredRegister.create"));
        assertTrue(result.source().contains(
                "import net.minecraftforge.registries.ForgeRegistries;"));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotApplyDeferredRegisterRegistryRuleOutsideThePinnedVersionDirection() {
        MigrationProfile profile = new MigrationProfile(
                "reverse",
                "reverse",
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                17,
                21,
                List.of(),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.neoforged.neoforge.registries.DeferredRegister;
                final class Example {
                    static final DeferredRegister<Block> BLOCKS =
                            DeferredRegister.create(BuiltInRegistries.BLOCK, "example");
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("DeferredRegister.create(BuiltInRegistries.BLOCK"));
        assertTrue(!result.source().contains("ForgeRegistries."));
        assertTrue(result.appliedMappings().isEmpty());
    }

    private static MigrationProfile java21To17Profile() {
        return new MigrationProfile(
                "java21-to-17-record-pattern",
                "Java 21 to Java 17 record pattern compatibility",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }

    private static MigrationProfile configProfile() {
        return new MigrationProfile(
                "config-adapter-test",
                "NeoForge config API to Forge config API",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping("net.neoforged.fml.common.Mod", "net.minecraftforge.fml.common.Mod",
                                "CONSERVATIVE", "Forge mod entrypoint."),
                        new SymbolMapping("net.neoforged.bus.api.IEventBus", "net.minecraftforge.eventbus.api.IEventBus",
                                "CONSERVATIVE", "Forge event bus."),
                        new SymbolMapping("net.neoforged.fml.ModContainer", "net.minecraftforge.fml.ModContainer",
                                "CONSERVATIVE", "Forge mod container."),
                        new SymbolMapping("net.neoforged.fml.config.ModConfig", "net.minecraftforge.fml.config.ModConfig",
                                "CONSERVATIVE", "Forge config type enum."),
                        new SymbolMapping("net.neoforged.neoforge.common.ModConfigSpec", "net.minecraftforge.common.ForgeConfigSpec",
                                "CONSERVATIVE", "Forge config spec.")
                ),
                List.of()
        );
    }

    private static MigrationProfile torchProfile() {
        return new MigrationProfile(
                "torch-adapter-test",
                "NeoForge torch API to Forge torch API",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.minecraft.world.level.block.BaseTorchBlock",
                        "net.minecraft.world.level.block.TorchBlock",
                        "CONSERVATIVE",
                        "Forge 1.20.1 TorchBlock takes the particle as a constructor argument."
                )),
                List.of()
        );
    }

    private static MigrationProfile guiProfile() {
        return new MigrationProfile(
                "gui-compat-test",
                "Minecraft 1.21.1 GUI compatibility",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }

    private static MigrationProfile targetTypeMappingProfile() {
        return new MigrationProfile(
                "verified-target-type-mappings",
                "Verified Minecraft target type mappings",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping(
                                "net.minecraft.world.level.block.grower.TreeGrower",
                                "net.minecraft.world.level.block.grower.AbstractTreeGrower",
                                "CONSERVATIVE",
                                "Minecraft 1.20.1 uses AbstractTreeGrower for the same growTree signature."
                        ),
                        new SymbolMapping(
                                "net.minecraft.world.level.block.TransparentBlock",
                                "net.minecraft.world.level.block.HalfTransparentBlock",
                                "CONSERVATIVE",
                                "Minecraft 1.20.1 exposes the half-transparent block base class under this name."
                        )
                ),
                List.of()
        );
    }

    private static MigrationProfile registryProfile(List<SymbolMapping> mappings) {
        return new MigrationProfile(
                "registry-test",
                "registry-test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                mappings,
                List.of()
        );
    }

    @Test
    void blocksUnmappedNeoForgeImportsWithoutChangingSource() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = "package example; import net.neoforged.unknown.Api; class Example {}";

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertEquals(List.of("net.neoforged.unknown.Api"), result.unresolvedImports());
        assertTrue(result.appliedMappings().isEmpty());
    }
    @Test
    void replacesSupportedNexusLibUtilityImportsWithGeneratedLocalAdaptersInNoLibraryMode() {
        String source = """
                package example;
                import net.hecco.nexuslib.lib.util.NLMath;
                import net.hecco.nexuslib.lib.util.NLParticleRenderTypes;
                class Example {
                    double smooth(float delta) {
                        return NLMath.berp(delta, 0.0F, 0.1F, 5.0F);
                    }
                    Object cloudRenderType() {
                        return NLParticleRenderTypes.PARTICLE_SHEET_CLOUD;
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertTrue(result.source().contains(
                "import dev.oneof.generated.compat.nexuslib.NLMath;"), result.source());
        assertTrue(result.source().contains(
                "import dev.oneof.generated.compat.nexuslib.NLParticleRenderTypes;"), result.source());
        assertFalse(result.source().contains("net.hecco.nexuslib"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("NO_LIB_NEXUSLIB_NLMATH_BERP")));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("NO_LIB_NEXUSLIB_PARTICLE_SHEET_CLOUD")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsUnknownNexusLibUtilityCallsAsNoLibraryBlockers() {
        String source = """
                package example;
                import net.hecco.nexuslib.lib.util.NLMath;
                class Example {
                    double unsupported(float value) {
                        return NLMath.ease(value);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertEquals(source, result.source());
        assertTrue(result.unresolvedImports().stream()
                .anyMatch(item -> item.contains("NLMath")
                        && item.contains("exact four-argument NLMath.berp")));
        assertTrue(result.appliedMappings().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }


    @Test
    void replacesSupportedNexusLibPlatformCallsWithLocalForgePlatform() {
        String source = """
                package example;
                import net.hecco.nexuslib.platform.NLServices;
                class Example {
                    boolean loaded(String modId) {
                        return NLServices.PLATFORM.isModLoaded(modId);
                    }
                    boolean development() {
                        return NLServices.PLATFORM.isDevelopmentEnvironment();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertTrue(result.source().contains(
                "import net.hecco.subterrous.platform.Services;"), result.source());
        assertFalse(result.source().contains("NLServices"), result.source());
        assertTrue(result.source().contains("Services.PLATFORM.isModLoaded(modId)"), result.source());
        assertTrue(result.source().contains("Services.PLATFORM.isDevelopmentEnvironment()"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("NO_LIB_NEXUSLIB_PLATFORM_IS_MOD_LOADED")));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains(
                        "NO_LIB_NEXUSLIB_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void keepsUnsupportedNexusLibPlatformCallsAsBlockersWhileAdaptingSupportedCalls() {
        String source = """
                package example;
                import net.hecco.nexuslib.platform.NLServices;
                class Example {
                    boolean loaded(String modId) {
                        return NLServices.PLATFORM.isModLoaded(modId);
                    }
                    boolean datagen() {
                        return NLServices.PLATFORM.isDatagen();
                    }
                    Object registry() {
                        return NLServices.REGISTRY.registerItem("subterrous", "example", () -> null);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertTrue(result.source().contains(
                "import net.hecco.nexuslib.platform.NLServices;"), result.source());
        assertTrue(result.source().contains(
                "import net.hecco.subterrous.platform.Services;"), result.source());
        assertTrue(result.source().contains("Services.PLATFORM.isModLoaded(modId)"), result.source());
        assertTrue(result.source().contains("NLServices.PLATFORM.isDatagen()"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("NO_LIB_NEXUSLIB_PLATFORM_IS_MOD_LOADED")));
        assertTrue(result.unresolvedImports().stream()
                .anyMatch(item -> item.contains("NLServices")
                        && item.contains("only partially supported")
                        && item.contains("isDatagen")));
        assertTrue(result.source().contains(
                "GeneratedNexusRegistry.registerItem(\"subterrous\", \"example\""), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("NO_LIB_NEXUSLIB_REGISTRY_DEFERRED_API")));
        assertTrue(result.parseErrors().isEmpty());
    }


    @Test
    void adaptsNeoForgePlatformHelperProductionCheckToForgeEnvironment() {
        MigrationProfile base = noExternalLibrariesProfile();
        MigrationProfile profile = new MigrationProfile(
                base.id(),
                base.name(),
                base.source(),
                base.target(),
                base.javaSource(),
                base.javaTarget(),
                List.of(new SymbolMapping(
                        "net.neoforged.fml.ModList",
                        "net.minecraftforge.fml.ModList",
                        "CONSERVATIVE",
                        "Both pinned loader APIs expose ModList.get().isLoaded(String)."
                )),
                base.manualGates(),
                base.projectLayout(),
                base.forgeBuild()
        );
        String source = """
                package net.hecco.subterrous.platform;
                import net.neoforged.fml.ModList;
                import net.neoforged.fml.loading.FMLLoader;
                public class NeoForgePlatformHelper {
                    public String getPlatformName() {
                        return "NeoForge";
                    }
                    public boolean isModLoaded(String modId) {
                        return ModList.get().isLoaded(modId);
                    }
                    public boolean isDevelopmentEnvironment() {
                        return !FMLLoader.isProduction();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraftforge.fml.ModList;"), result.source());
        assertTrue(result.source().contains(
                "import net.minecraftforge.fml.loading.FMLEnvironment;"), result.source());
        assertFalse(result.source().contains("FMLLoader"), result.source());
        assertTrue(result.source().contains("ModList.get().isLoaded(modId)"), result.source());
        assertTrue(result.source().contains("return \"Forge\";"), result.source());
        assertTrue(result.source().contains("return !FMLEnvironment.production;"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_NEOFORGE_PLATFORM_HELPER")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }


    @Test
    void adaptsNexusRegistryCallsAndBlockFamilyTypesToLocalForgeSupport() {
        String source = """
                package example;
                import net.hecco.nexuslib.platform.NLServices;
                import net.hecco.nexuslib.lib.blockFamilyCreator.BlockFamilyCreator;
                import net.hecco.nexuslib.lib.blockFamilyCreator.Mineables;
                import net.hecco.nexuslib.lib.blockFamilyCreator.MinMiningToolTier;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.state.BlockBehaviour;
                import java.util.function.Supplier;
                final class Example {
                    Supplier<Block> register() {
                        return NLServices.REGISTRY.registerBlock("example", "sample",
                                () -> new Block(BlockBehaviour.Properties.of()));
                    }
                    BlockFamilyCreator family() {
                        return new BlockFamilyCreator("example", "family",
                                () -> BlockBehaviour.Properties.of())
                                .block("", "", "family", Mineables.PICKAXE,
                                        MinMiningToolTier.IRON, true)
                                .stairs().slab();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertTrue(result.source().contains(
                "import dev.oneof.generated.compat.nexuslib.GeneratedNexusRegistry;"), result.source());
        assertTrue(result.source().contains(
                "import dev.oneof.generated.compat.nexuslib.BlockFamilyCreator;"), result.source());
        assertTrue(result.source().contains("GeneratedNexusRegistry.registerBlock("), result.source());
        assertTrue(result.source().contains("new BlockFamilyCreator("), result.source());
        assertFalse(result.source().contains("net.hecco.nexuslib"));
        assertTrue(result.appliedMappings().stream().anyMatch(mapping ->
                mapping.contains("NO_LIB_NEXUSLIB_REGISTRY_DEFERRED_API")));
        assertTrue(result.appliedMappings().stream().anyMatch(mapping ->
                mapping.contains("NO_LIB_NEXUSLIB_BLOCK_FAMILY")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsNexusClientHelpersButKeepsNetworkAsAnExplicitBlocker() {
        String source = """
                package example;
                import net.hecco.nexuslib.platform.NLServices;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.client.renderer.RenderType;
                final class Example {
                    void client(Block block) {
                        NLServices.client().setBlockRenderType(block, RenderType.cutout());
                    }
                    void network(Object payload) {
                        NLServices.NETWORK.sendToServer(payload);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertTrue(result.source().contains(
                "import dev.oneof.generated.compat.nexuslib.GeneratedNexusClient;"), result.source());
        assertTrue(result.source().contains(
                "GeneratedNexusClient.setBlockRenderType(block, RenderType.cutout())"), result.source());
        assertTrue(result.source().contains("NLServices.NETWORK.sendToServer(payload)"), result.source());
        assertTrue(result.appliedMappings().stream().anyMatch(mapping ->
                mapping.contains("NO_LIB_NEXUSLIB_CLIENT_HELPERS")));
        assertTrue(result.unresolvedImports().stream().anyMatch(item ->
                item.contains("NLServices") && item.contains("NETWORK.sendToServer")));
        assertTrue(result.parseErrors().isEmpty());
    }


    @Test
    void adaptsNexusCompatLifecycleAndPlatformRegistryServices() {
        String source = """
                package example;
                import net.hecco.nexuslib.lib.compat.CompatManager;
                import net.hecco.nexuslib.lib.compat.ModIntegration;
                import net.hecco.nexuslib.lib.compat.NLCompatAPI;
                import net.hecco.nexuslib.lib.featureReplacementRegistry.NLFeatureReplacementRegistry;
                import net.hecco.nexuslib.lib.paletteTemplateMatrixSpriteSource.PTMEvents;
                import net.hecco.nexuslib.lib.selectedItemNametagRegistry.NLSelectedItemNametagRegistry;
                import net.hecco.nexuslib.platform.NLServices;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.minecraft.resources.ResourceLocation;
                import java.util.function.BooleanSupplier;
                final class Example {
                    static final CompatManager MANAGER = NLCompatAPI.createCompatManager("example");
                    static void setup() {
                        if (NLServices.PLATFORM.isDatagen()) {
                            NLServices.REGISTRY.registerForHolder(
                                    "example", "effect", BuiltInRegistries.MOB_EFFECT, () -> null);
                        }
                        NLFeatureReplacementRegistry.registerConfiguredFeatureReplacement(
                                ResourceLocation.withDefaultNamespace("a"), () -> true,
                                ResourceLocation.withDefaultNamespace("b"));
                        PTMEvents.registerTemplateDiscoveryCondition((a, b, c, json) -> true);
                        NLSelectedItemNametagRegistry.getValues();
                    }
                    static void add(ModIntegration integration) {
                        MANAGER.addIntegration(integration);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertFalse(result.source().contains("net.hecco.nexuslib"), result.source());
        assertTrue(result.source().contains("GeneratedNexusPlatform.isDatagen()"), result.source());
        assertTrue(result.source().contains("GeneratedNexusRegistry.registerForHolder("), result.source());
        assertTrue(result.appliedMappings().stream().anyMatch(x -> x.contains("NO_LIB_NEXUSLIB_COMPAT_MANAGER")));
        assertTrue(result.appliedMappings().stream().anyMatch(x -> x.contains("NO_LIB_NEXUSLIB_FEATURE_REPLACEMENT")));
        assertTrue(result.appliedMappings().stream().anyMatch(x -> x.contains("NO_LIB_NEXUSLIB_PTM_EVENTS")));
        assertTrue(result.appliedMappings().stream().anyMatch(x -> x.contains("NO_LIB_NEXUSLIB_SELECTED_ITEM_NAMETAGS")));
        assertTrue(result.appliedMappings().stream().anyMatch(x -> x.contains("NO_LIB_NEXUSLIB_PLATFORM_IS_DATAGEN")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void mapsRecipeOutputToForge1201ConsumerSignature() {
        String source = """
                package example;
                import net.minecraft.data.recipes.RecipeOutput;
                final class Example {
                    void generate(RecipeOutput output) {
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, noExternalLibrariesProfile());

        assertTrue(result.source().contains("Consumer<FinishedRecipe>"), result.source());
        assertTrue(result.source().contains("import java.util.function.Consumer;"), result.source());
        assertTrue(result.source().contains("import net.minecraft.data.recipes.FinishedRecipe;"), result.source());
        assertFalse(result.source().contains("RecipeOutput"), result.source());
        assertTrue(result.appliedMappings().stream().anyMatch(x ->
                x.contains("MC1211_FORGE1201_RECIPE_OUTPUT_CONSUMER")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    private static MigrationProfile noExternalLibrariesProfile() {
        MigrationProfile base = java21To17Profile();
        ForgeBuildProfile build = new ForgeBuildProfile(
                "8.10",
                "[6.0,6.2)",
                "47.4.28",
                "official",
                "1.20.1",
                "[1.20.1,1.21)",
                "[47,)",
                "[47,)",
                "1.0.0-forge-1.20.1",
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                true,
                List.of()
        );
        return new MigrationProfile(
                base.id(),
                base.name(),
                base.source(),
                base.target(),
                base.javaSource(),
                base.javaTarget(),
                base.symbolMappings(),
                base.manualGates(),
                base.projectLayout(),
                build
        );
    }

    @Test
    void mapsNeoForge1211BlockSourceToForge1201Package() {
        MigrationProfile profile = new MigrationProfile(
                "block-source-package-test",
                "BlockSource package compatibility",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.minecraft.core.dispenser.BlockSource",
                        "net.minecraft.core.BlockSource",
                        "CONSERVATIVE",
                        "Forge 1.20.1 exposes BlockSource from net.minecraft.core."
                )),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.core.dispenser.BlockSource;
                final class Example {
                    private BlockSource source;
                    BlockSource source() { return source; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("import net.minecraft.core.BlockSource;"), result.source());
        assertFalse(result.source().contains("net.minecraft.core.dispenser.BlockSource"));
        assertTrue(result.source().contains("private BlockSource source;"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("net.minecraft.core.dispenser.BlockSource")
                        && mapping.contains("net.minecraft.core.BlockSource")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }


    @Test
    void mapsMinecraft1211BootstrapContextTo1201BootstapContext() {
        MigrationProfile profile = new MigrationProfile(
                "bootstrap-context-package-test",
                "BootstrapContext type-name compatibility",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.minecraft.data.worldgen.BootstrapContext",
                        "net.minecraft.data.worldgen.BootstapContext",
                        "CONSERVATIVE",
                        "Minecraft 1.20.1 names the matching registry bootstrap interface BootstapContext."
                )),
                List.of()
        );
        String source = """
                package example;
                import net.minecraft.data.worldgen.BootstrapContext;
                final class Example {
                    private BootstrapContext<String> context;
                    BootstrapContext<String> context() { return context; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains(
                "import net.minecraft.data.worldgen.BootstapContext;"), result.source());
        assertFalse(result.source().contains("net.minecraft.data.worldgen.BootstrapContext"));
        assertTrue(result.source().contains("private BootstapContext<String> context;"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("net.minecraft.data.worldgen.BootstrapContext")
                        && mapping.contains("net.minecraft.data.worldgen.BootstapContext")));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void adaptsBillowingPotionTooltipToForge1201PotionUtils() {
        String source = """
                package example;
                import net.minecraft.core.component.DataComponents;
                import net.minecraft.network.chat.Component;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.item.ItemStack;
                import net.minecraft.world.item.TooltipFlag;
                import net.minecraft.world.item.alchemy.Potion;
                import net.minecraft.world.item.alchemy.PotionContents;
                import java.util.List;
                import java.util.Objects;
                class BillowingPotionItem {
                    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                            List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
                        PotionContents potioncontents =
                                stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
                        Objects.requireNonNull(tooltipComponents);
                        potioncontents.addPotionTooltip(tooltipComponents::add, 0.5F, context.tickRate());
                    }
                    public Component getName(ItemStack stack) {
                        return Component.literal(Potion.getName(
                                (stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)).potion(), ""));
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());

        assertTrue(result.source().contains("import net.minecraft.world.item.alchemy.PotionUtils;"), result.source());
        assertFalse(result.source().contains("PotionContents"));
        assertFalse(result.source().contains("DataComponents"));
        assertTrue(result.source().contains("appendHoverText(ItemStack stack, Level level"), result.source());
        assertTrue(result.source().contains("PotionUtils.addPotionTooltip(stack, tooltipComponents, 0.5F)"), result.source());
        String normalized = result.source().replaceAll("\\s+", "");
        assertTrue(normalized.contains("Potion.getName(PotionUtils.getPotion(stack),\"\")"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.contains("MC1211_FORGE1201_BILLOWING_POTION_TOOLTIP")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void leavesNonMatchingBillowingPotionTooltipImplementationAsBlocker() {
        String source = """
                package example;
                class BillowingPotionItem {
                    void appendHoverText(Object stack, Object context, Object tooltipComponents, Object tooltipFlag) {
                        context.tickRate();
                    }
                    Object getName(Object stack) { return null; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, java21To17Profile());

        assertEquals(source, result.source());
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(api -> api.contains("BillowingPotionItem PotionContents API needs manual review")));
        assertTrue(result.parseErrors().isEmpty());
    }

}
