package dev.oneof.generated.compat.nexuslib.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureElement;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class NLCompatAPI {
    private static final Map<String, CompatManager> MANAGERS = new HashMap<>();
    public static final Set<ResourceLocation> DISABLED_CACHE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final Map<FeatureElement, ResourceLocation> ID_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private NLCompatAPI() {
    }

    public static CompatManager createCompatManager(String modId) {
        CompatManager manager = new CompatManager(modId);
        MANAGERS.put(modId, manager);
        return manager;
    }

    public static Map<String, CompatManager> getManagers() {
        return MANAGERS;
    }

    public static ResourceLocation getId(FeatureElement element) {
        ResourceLocation cached = ID_CACHE.get(element);
        if (cached != null) return cached;
        ResourceLocation resolved = resolveId(element);
        if (resolved != null) ID_CACHE.put(element, resolved);
        return resolved;
    }

    public static ResourceLocation resolveId(FeatureElement element) {
        if (element instanceof Item item) return BuiltInRegistries.ITEM.getKey(item);
        if (element instanceof Block block) return BuiltInRegistries.BLOCK.getKey(block);
        return null;
    }

    public static void onCommonSetup() {
        for (CompatManager manager : MANAGERS.values()) {
            for (ModIntegration integration : manager.INTEGRATIONS) {
                integration.onCommonSetup();
            }
        }
    }
}
