package dev.oneof.core.model;

import java.util.List;

public record ForgeBuildProfile(
        String gradleVersion,
        String forgeGradlePluginVersion,
        String forgeVersion,
        String mappingChannel,
        String mappingVersion,
        String minecraftVersionRange,
        String forgeVersionRange,
        String loaderVersionRange,
        String modVersionOverride,
        List<ForgeDependency> dependencies,
        List<String> metadataPropertyPaths
) {
    public ForgeBuildProfile {
        modVersionOverride = modVersionOverride == null ? "" : modVersionOverride.strip();
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        metadataPropertyPaths = metadataPropertyPaths == null
                ? List.of() : List.copyOf(metadataPropertyPaths);
    }

    public ForgeBuildProfile(
            String gradleVersion,
            String forgeGradlePluginVersion,
            String forgeVersion,
            String mappingChannel,
            String mappingVersion,
            String minecraftVersionRange,
            String forgeVersionRange,
            String loaderVersionRange,
            String modVersionOverride,
            List<ForgeDependency> dependencies
    ) {
        this(gradleVersion, forgeGradlePluginVersion, forgeVersion, mappingChannel, mappingVersion,
                minecraftVersionRange, forgeVersionRange, loaderVersionRange, modVersionOverride,
                dependencies, List.of());
    }
}
