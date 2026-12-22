package net.hecco.subterrous.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

public class STBlockFamilyCreator {
    public static final Map<String, STBlockFamilyCreator> BLOCK_FAMILIES = new HashMap<>();
    public static final Map<String, Supplier<Block>> BLOCKS = new HashMap<>();
    public static final Map<Supplier<Block>, STBlockFamilyCreator> BLOCK_TO_BLOCK_FAMILY = new HashMap<>();

    public final Map<Supplier<Block>, Supplier<Block>> VARIANT_TO_BASE_BLOCK = new HashMap<>();
    public final Map<Supplier<Block>, String> BLOCK_TO_RECIPE_GROUP = new HashMap<>();
    public final List<Supplier<Block>> STAIRS = new ArrayList<>();
    public final List<Supplier<Block>> SLABS = new ArrayList<>();
    public final List<Supplier<Block>> WALLS = new ArrayList<>();
    public final List<Supplier<Block>> FENCES = new ArrayList<>();
    public final List<Supplier<Block>> WOODEN_FENCES = new ArrayList<>();
    public final List<Supplier<Block>> FENCE_GATES = new ArrayList<>();
    public final List<Supplier<Block>> DOORS = new ArrayList<>();
    public final List<Supplier<Block>> WOODEN_DOORS = new ArrayList<>();
    public final List<Supplier<Block>> TRAPDOORS = new ArrayList<>();
    public final List<Supplier<Block>> WOODEN_TRAPDOORS = new ArrayList<>();
    public final List<Supplier<Block>> PRESSURE_PLATES = new ArrayList<>();
    public final List<Supplier<Block>> WOODEN_PRESSURE_PLATES = new ArrayList<>();
    public final List<Supplier<Block>> STONE_PRESSURE_PLATES = new ArrayList<>();
    public final List<Supplier<Block>> BUTTONS = new ArrayList<>();
    public final List<Supplier<Block>> WOODEN_BUTTONS = new ArrayList<>();
    public final List<Supplier<Block>> STONE_BUTTONS = new ArrayList<>();
    public final List<Supplier<Block>> LOGS = new ArrayList<>();
    public final Map<Supplier<Block>, Supplier<Block>> LOGS_TO_WOODS = new HashMap<>();
    public final List<Supplier<Block>> LEAVES = new ArrayList<>();
    public final List<Supplier<Block>> FLOWERS = new ArrayList<>();
    public final List<Supplier<Block>> SAPLINGS = new ArrayList<>();
    public final List<Supplier<Block>> FLOWER_POTS = new ArrayList<>();
    public final List<Supplier<Block>> PLANKS = new ArrayList<>();
    public final List<TagKey<Block>> FLAMMABLE_LOG_TAGS = new ArrayList<>();
    public final List<TagKey<Item>> FLAMMABLE_LOG_ITEM_TAGS = new ArrayList<>();
    public final List<TagKey<Block>> LOG_TAGS = new ArrayList<>();
    public final List<TagKey<Item>> LOG_ITEM_TAGS = new ArrayList<>();
    public final List<Supplier<Block>> OVERWORLD_NATURAL_LOGS = new ArrayList<>();
    public final Map<Supplier<Block>, Supplier<Block>> STRIPPABLE = new HashMap<>();
    public final List<Supplier<Block>> FOLIAGE_TINTED = new ArrayList<>();
    public final List<Supplier<Block>> CUBE = new ArrayList<>();
    public final List<Supplier<Block>> DEFAULT_MODEL = new ArrayList<>();
    public final List<Supplier<Block>> PICKAXE_MINEABLE = new ArrayList<>();
    public final List<Supplier<Block>> AXE_MINEABLE = new ArrayList<>();
    public final List<Supplier<Block>> SHOVEL_MINEABLE = new ArrayList<>();
    public final List<Supplier<Block>> HOE_MINEABLE = new ArrayList<>();
    public final List<Supplier<Block>> NEEDS_STONE_TOOL = new ArrayList<>();
    public final List<Supplier<Block>> NEEDS_IRON_TOOL = new ArrayList<>();
    public final List<Supplier<Block>> NEEDS_DIAMOND_TOOL = new ArrayList<>();
    public final Map<String, Supplier<Block>> blockFamilyBlocks = new HashMap<>();

    protected final String modId;
    protected final String name;
    protected String prefix = "";
    protected String suffix = "";
    protected Mineables mineables = Mineables.NONE;
    protected MinMiningToolTier minMiningToolTier = MinMiningToolTier.NONE;
    protected Supplier<BlockBehaviour.Properties> properties;
    protected Supplier<Block> currentBlock;
    protected boolean generateModel = true;
    protected String currentRecipeGroup = "";

    public STBlockFamilyCreator(String modId, String name, Supplier<BlockBehaviour.Properties> defaultProperties) {
        this.modId = Objects.requireNonNull(modId, "modId");
        this.name = Objects.requireNonNull(name, "name");
        this.properties = Objects.requireNonNull(defaultProperties, "defaultProperties");
        BLOCK_FAMILIES.put(name, this);
    }

    public boolean isOfMod(String value) {
        return Objects.equals(modId, value);
    }

    public Supplier<Block> registerBlock(String id, Supplier<Block> block) {
        Supplier<Block> registered = STRegistries.registerBlock(id, block);
        recordBlock(id, registered, true);
        return registered;
    }

    public Supplier<Block> registerBlock(
            String id,
            Mineables mineable,
            MinMiningToolTier minimumTier,
            Supplier<Block> block
    ) {
        Mineables previousMineable = this.mineables;
        MinMiningToolTier previousTier = this.minMiningToolTier;
        this.mineables = mineable;
        this.minMiningToolTier = minimumTier;
        Supplier<Block> registered = registerBlock(id, block);
        this.mineables = previousMineable;
        this.minMiningToolTier = previousTier;
        return registered;
    }

    private void recordBlock(String id, Supplier<Block> block, boolean itemBlock) {
        BLOCKS.put(id, block);
        BLOCK_TO_BLOCK_FAMILY.put(block, this);
        blockFamilyBlocks.put(id, block);

        switch (mineables) {
            case PICKAXE -> PICKAXE_MINEABLE.add(block);
            case AXE -> AXE_MINEABLE.add(block);
            case SHOVEL -> SHOVEL_MINEABLE.add(block);
            case HOE -> HOE_MINEABLE.add(block);
            case NONE -> {
            }
        }

        switch (minMiningToolTier) {
            case STONE -> NEEDS_STONE_TOOL.add(block);
            case IRON -> NEEDS_IRON_TOOL.add(block);
            case DIAMOND -> NEEDS_DIAMOND_TOOL.add(block);
            case NONE -> {
            }
        }

        if (currentBlock != null && block != currentBlock) {
            VARIANT_TO_BASE_BLOCK.put(block, currentBlock);
        }
        BLOCK_TO_RECIPE_GROUP.put(block, currentRecipeGroup);
    }

    public STBlockFamilyCreator block(
            String prefix,
            String suffix,
            String baseBlockId,
            Mineables mineable,
            MinMiningToolTier minimumTier,
            boolean generateModel
    ) {
        this.mineables = mineable;
        this.minMiningToolTier = minimumTier;
        this.generateModel = generateModel;
        createBlockType(prefix, suffix, baseBlockId);
        return this;
    }

    public STBlockFamilyCreator block(
            String prefix,
            String suffix,
            String baseBlockId,
            Mineables mineable,
            boolean generateModel
    ) {
        return block(prefix, suffix, baseBlockId, mineable, MinMiningToolTier.NONE, generateModel);
    }

    public STBlockFamilyCreator block(String prefix, String suffix, String baseBlockId, boolean generateModel) {
        this.generateModel = generateModel;
        createBlockType(prefix, suffix, baseBlockId);
        return this;
    }

    public STBlockFamilyCreator planks() {
        Supplier<Block> block = createBlockType("", "planks", name);
        updateAffixes("", "");
        PLANKS.add(block);
        AXE_MINEABLE.add(block);
        return this;
    }

    protected Supplier<Block> createBlockType(String blockPrefix, String blockSuffix, String blockName) {
        String id = (blockPrefix.isEmpty() ? "" : blockPrefix + "_")
                + blockName
                + (blockSuffix.isEmpty() ? "" : "_" + blockSuffix);
        Supplier<Block> block = registerBlock(id, () -> new Block(properties.get()));
        this.prefix = blockPrefix.isEmpty() ? "" : blockPrefix + "_";
        this.suffix = normalizeSuffix(blockSuffix);
        this.currentBlock = block;
        if (generateModel) {
            CUBE.add(block);
        }
        return block;
    }

    private static String normalizeSuffix(String value) {
        if (value.isEmpty()) {
            return "";
        }
        String normalized = value.endsWith("s") ? value.substring(0, value.length() - 1) : value;
        return "_" + normalized;
    }

    public STBlockFamilyCreator updateAffixes(String blockPrefix, String blockSuffix) {
        this.prefix = blockPrefix.isEmpty() ? "" : blockPrefix + "_";
        this.suffix = normalizeSuffix(blockSuffix);
        return this;
    }

    public STBlockFamilyCreator setRecipeGroup(String group) {
        currentRecipeGroup = group;
        return this;
    }

    public STBlockFamilyCreator resetRecipeGroup() {
        currentRecipeGroup = "";
        return this;
    }

    public STBlockFamilyCreator updateProperties(
            Supplier<BlockBehaviour.Properties> newProperties,
            Mineables newMineable,
            MinMiningToolTier newMinimumTier
    ) {
        properties = newProperties;
        mineables = newMineable;
        minMiningToolTier = newMinimumTier;
        return this;
    }

    public STBlockFamilyCreator stairs() {
        Supplier<Block> block = registerBlock(prefix + name + suffix + "_stairs",
                () -> new StairBlock(currentBlock.get().defaultBlockState(), properties.get()));
        STAIRS.add(block);
        if (generateModel) DEFAULT_MODEL.add(block);
        return this;
    }

    public STBlockFamilyCreator slab() {
        Supplier<Block> block = registerBlock(prefix + name + suffix + "_slab",
                () -> new SlabBlock(properties.get()));
        SLABS.add(block);
        if (generateModel) DEFAULT_MODEL.add(block);
        return this;
    }

    public STBlockFamilyCreator wall() {
        Supplier<Block> block = registerBlock(prefix + name + suffix + "_wall",
                () -> new WallBlock(properties.get()));
        WALLS.add(block);
        if (generateModel) DEFAULT_MODEL.add(block);
        return this;
    }

    public STBlockFamilyCreator fence(boolean wooden) {
        Supplier<Block> block = registerBlock(name + "_fence", () -> new FenceBlock(properties.get()));
        (wooden ? WOODEN_FENCES : FENCES).add(block);
        return this;
    }

    public STBlockFamilyCreator fenceGate(WoodType woodType) {
        Supplier<Block> block = registerBlock(name + "_fence_gate",
                () -> new FenceGateBlock(properties.get(), woodType));
        FENCE_GATES.add(block);
        return this;
    }

    public STBlockFamilyCreator logs(
            boolean burnable,
            boolean overworld,
            boolean woodSuffix,
            boolean generateLogModels,
            boolean generateStrippedModels
    ) {
        Supplier<Block> log = registerBlock(name + "_log", () -> new RotatedPillarBlock(properties.get()));
        Supplier<Block> strippedLog = registerBlock("stripped_" + name + "_log",
                () -> new RotatedPillarBlock(properties.get()));
        String woodName = name + (woodSuffix ? "_wood" : "");
        Supplier<Block> wood = registerBlock(woodName, () -> new RotatedPillarBlock(properties.get()));
        Supplier<Block> strippedWood = registerBlock("stripped_" + woodName,
                () -> new RotatedPillarBlock(properties.get()));

        TagKey<Block> blockTag = TagKey.create(Registries.BLOCK, new ResourceLocation(modId, name + "_logs"));
        TagKey<Item> itemTag = TagKey.create(Registries.ITEM, new ResourceLocation(modId, name + "_logs"));
        (burnable ? FLAMMABLE_LOG_TAGS : LOG_TAGS).add(blockTag);
        (burnable ? FLAMMABLE_LOG_ITEM_TAGS : LOG_ITEM_TAGS).add(itemTag);

        if (overworld) OVERWORLD_NATURAL_LOGS.add(log);
        LOGS.add(log);
        LOGS_TO_WOODS.put(log, wood);
        LOGS_TO_WOODS.put(strippedLog, strippedWood);
        STRIPPABLE.put(wood, strippedWood);
        STRIPPABLE.put(log, strippedLog);
        if (generateLogModels) {
            DEFAULT_MODEL.add(log);
            DEFAULT_MODEL.add(wood);
        }
        if (generateStrippedModels) {
            DEFAULT_MODEL.add(strippedLog);
            DEFAULT_MODEL.add(strippedWood);
        }
        return this;
    }

    public STBlockFamilyCreator door(BlockSetType blockSetType, boolean wooden) {
        Supplier<Block> block = registerBlock(name + "_door",
                () -> new DoorBlock(properties.get(), blockSetType));
        (wooden ? WOODEN_DOORS : DOORS).add(block);
        return this;
    }

    public STBlockFamilyCreator trapdoor(BlockSetType blockSetType, boolean wooden) {
        Supplier<Block> block = registerBlock(name + "_trapdoor",
                () -> new TrapDoorBlock(properties.get().noOcclusion(), blockSetType));
        (wooden ? WOODEN_TRAPDOORS : TRAPDOORS).add(block);
        return this;
    }

    public STBlockFamilyCreator pressurePlate(BlockSetType blockSetType, boolean wooden, boolean stone) {
        Supplier<Block> block = registerBlock(name + "_pressure_plate", () -> new PressurePlateBlock(
                stone ? PressurePlateBlock.Sensitivity.MOBS : PressurePlateBlock.Sensitivity.EVERYTHING,
                properties.get().forceSolidOn().noCollission().strength(0.5F).pushReaction(PushReaction.DESTROY),
                blockSetType
        ));
        if (wooden) WOODEN_PRESSURE_PLATES.add(block);
        else if (stone) STONE_PRESSURE_PLATES.add(block);
        else PRESSURE_PLATES.add(block);
        return this;
    }

    public STBlockFamilyCreator button(BlockSetType blockSetType, boolean wooden, boolean stone, int pressTicks) {
        Supplier<Block> block = registerBlock(name + "_button", () -> new ButtonBlock(
                properties.get().noCollission().strength(0.5F).pushReaction(PushReaction.DESTROY),
                blockSetType,
                pressTicks,
                wooden
        ));
        if (wooden) WOODEN_BUTTONS.add(block);
        else if (stone) STONE_BUTTONS.add(block);
        else BUTTONS.add(block);
        return this;
    }

    public STBlockFamilyCreator leaves(SoundType sounds, boolean tint) {
        Supplier<Block> block = registerBlock(name + "_leaves", Mineables.HOE, MinMiningToolTier.NONE,
                () -> new LeavesBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LEAVES).sound(sounds)));
        LEAVES.add(block);
        if (tint) FOLIAGE_TINTED.add(block);
        return this;
    }

    public STBlockFamilyCreator leaves(
            SoundType sounds,
            MapColor mapColor,
            String leafName,
            boolean flowering,
            boolean tint
    ) {
        Supplier<Block> block = registerBlock(leafName + "_" + name + "_leaves",
                Mineables.HOE,
                MinMiningToolTier.NONE,
                () -> new LeavesBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LEAVES)
                        .sound(sounds).mapColor(mapColor)));
        LEAVES.add(block);
        if (flowering) FLOWERS.add(block);
        if (tint) FOLIAGE_TINTED.add(block);
        return this;
    }

    public STBlockFamilyCreator addExistingBlock(Supplier<Block> block) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block.get()).getPath();
        BLOCKS.put(id, block);
        blockFamilyBlocks.put(id, block);
        VARIANT_TO_BASE_BLOCK.put(block, currentBlock);
        return this;
    }

    public STBlockFamilyCreator addExistingBlock(
            String id,
            Supplier<Block> block,
            Mineables mineable,
            MinMiningToolTier minimumTier,
            Function<STBlockFamilyCreator, List<List<Supplier<Block>>>> tags
    ) {
        BLOCKS.put(id, block);
        BLOCK_TO_BLOCK_FAMILY.put(block, this);
        blockFamilyBlocks.put(id, block);

        switch (mineable) {
            case PICKAXE -> PICKAXE_MINEABLE.add(block);
            case AXE -> AXE_MINEABLE.add(block);
            case SHOVEL -> SHOVEL_MINEABLE.add(block);
            case HOE -> HOE_MINEABLE.add(block);
            case NONE -> {
            }
        }

        switch (minimumTier) {
            case STONE -> NEEDS_STONE_TOOL.add(block);
            case IRON -> NEEDS_IRON_TOOL.add(block);
            case DIAMOND -> NEEDS_DIAMOND_TOOL.add(block);
            case NONE -> {
            }
        }

        for (List<Supplier<Block>> tag : tags.apply(this)) {
            tag.add(block);
        }

        if (currentBlock != null) {
            VARIANT_TO_BASE_BLOCK.put(block, currentBlock);
        }
        BLOCK_TO_RECIPE_GROUP.put(block, currentRecipeGroup);
        return this;
    }

    public Supplier<Block> getBlock(String id) {
        return BLOCKS.get(id);
    }
}
