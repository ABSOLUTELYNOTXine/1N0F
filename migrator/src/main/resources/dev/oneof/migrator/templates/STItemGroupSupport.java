package net.hecco.subterrous.registry;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.MutableHashedLinkedMap;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

import java.util.ArrayList;

public final class STItemGroupSupport {
    private static final Logger LOGGER = LogUtils.getLogger();

    private STItemGroupSupport() {
    }

    public static void addItemsToItemGroup(
            ResourceKey<CreativeModeTab> tab,
            ArrayList<STItemGroupAddition> additions
    ) {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(
                (BuildCreativeModeTabContentsEvent event) -> {
                    if (!event.getTabKey().equals(tab)) {
                        return;
                    }

                    MutableHashedLinkedMap<ItemStack, CreativeModeTab.TabVisibility> entries =
                            event.getEntries();
                    CreativeModeTab.TabVisibility visibility =
                            CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS;

                    for (STItemGroupAddition addition : additions) {
                        if (addition.type() == STItemGroupAdditionType.ADD_LAST) {
                            event.accept(addition.stack().copy(), visibility);
                            continue;
                        }

                        if (addition.origin().isEmpty()) {
                            LOGGER.warn(
                                    "Skipping creative-tab item {} for {}: {} requires an origin item.",
                                    addition.stack(),
                                    tab.location(),
                                    addition.type()
                            );
                            continue;
                        }

                        ItemStack origin = addition.origin().get().asItem().getDefaultInstance();
                        if (!entries.contains(origin)) {
                            LOGGER.warn(
                                    "Skipping creative-tab item {} for {}: origin item {} was not found.",
                                    addition.stack(),
                                    tab.location(),
                                    origin
                            );
                            continue;
                        }

                        ItemStack stack = addition.stack().copy();
                        switch (addition.type()) {
                            case ADD_AFTER -> entries.putAfter(origin, stack, visibility);
                            case ADD_BEFORE -> entries.putBefore(origin, stack, visibility);
                            case ADD_LAST -> event.accept(stack, visibility);
                        }
                    }
                }
        );
    }
}
