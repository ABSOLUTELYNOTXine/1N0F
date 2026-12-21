package dev.oneof.generated.compat.nexuslib.compat;

import dev.oneof.generated.compat.nexuslib.GeneratedNexusPlatform;
import dev.oneof.generated.compat.nexuslib.GeneratedNexusRegistry;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class CompatManager {
    protected final String modId;
    protected final List<ModIntegration> INTEGRATIONS = new ArrayList<>();
    public final Map<ResourceLocation, ModIntegration> CONTENT_ID_TO_INTEGRATION = new HashMap<>();
    public final Map<Supplier<?>, ModIntegration> CONTENT_TO_INTEGRATION = new HashMap<>();

    protected CompatManager(String modId) {
        this.modId = modId;
    }

    public void addIntegration(ModIntegration integration) {
        INTEGRATIONS.add(integration);
    }

    public List<ModIntegration> getIntegrations() {
        return INTEGRATIONS;
    }

    public void registerCompatContent() {
        for (ModIntegration integration : INTEGRATIONS) {
            integration.registerContent();
            List<String> dependencies = integration.modIds();
            boolean allLoaded = !dependencies.isEmpty()
                    && dependencies.stream().allMatch(GeneratedNexusPlatform::isModLoaded);
            if (integration.shouldCreateDatapack() && allLoaded) {
                StringBuilder id = new StringBuilder();
                for (String dependency : dependencies) {
                    id.append(dependency).append('_');
                }
                id.append("dat");
                String displayName = integration.getDatapackName() == null
                        ? id.toString()
                        : integration.getDatapackName();
                GeneratedNexusRegistry.registerBuiltInDatapack(
                        modId, id.toString(), displayName, true, true);
            }
        }

        for (Map.Entry<ResourceLocation, ModIntegration> entry : CONTENT_ID_TO_INTEGRATION.entrySet()) {
            boolean allLoaded = entry.getValue().modIds().stream()
                    .allMatch(GeneratedNexusPlatform::isModLoaded);
            if (!(allLoaded || GeneratedNexusPlatform.isDatagen())) {
                NLCompatAPI.DISABLED_CACHE.add(entry.getKey());
            }
        }
    }
}
