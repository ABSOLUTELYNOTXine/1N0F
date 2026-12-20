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
        List<String> metadataPropertyPaths,
        List<String> dependencyCatalogPaths,
        List<DependencyMapping> dependencyMappings,
        List<ModDependencyMapping> modDependencyMappings,
        boolean noExternalLibraries,
        List<String> excludedSourceDependencyCoordinates
) {
    public ForgeBuildProfile {
        modVersionOverride = modVersionOverride == null ? "" : modVersionOverride.strip();
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        metadataPropertyPaths = metadataPropertyPaths == null
                ? List.of() : List.copyOf(metadataPropertyPaths);
        dependencyCatalogPaths = dependencyCatalogPaths == null
                ? List.of() : List.copyOf(dependencyCatalogPaths);
        dependencyMappings = dependencyMappings == null ? List.of() : List.copyOf(dependencyMappings);
        modDependencyMappings = modDependencyMappings == null ? List.of() : List.copyOf(modDependencyMappings);
        excludedSourceDependencyCoordinates = excludedSourceDependencyCoordinates == null
                ? List.of() : List.copyOf(excludedSourceDependencyCoordinates);
    }

    public ForgeBuildProfile(
            String gradleVersion, String forgeGradlePluginVersion, String forgeVersion,
            String mappingChannel, String mappingVersion, String minecraftVersionRange,
            String forgeVersionRange, String loaderVersionRange, String modVersionOverride,
            List<ForgeDependency> dependencies, List<String> metadataPropertyPaths,
            List<String> dependencyCatalogPaths, List<DependencyMapping> dependencyMappings,
            List<ModDependencyMapping> modDependencyMappings
    ) {
        this(gradleVersion, forgeGradlePluginVersion, forgeVersion, mappingChannel, mappingVersion,
                minecraftVersionRange, forgeVersionRange, loaderVersionRange, modVersionOverride,
                dependencies, metadataPropertyPaths, dependencyCatalogPaths, dependencyMappings,
                modDependencyMappings, false, List.of());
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
            List<ForgeDependency> dependencies,
            List<String> metadataPropertyPaths,
            List<String> dependencyCatalogPaths,
            List<DependencyMapping> dependencyMappings
    ) {
        this(gradleVersion, forgeGradlePluginVersion, forgeVersion, mappingChannel, mappingVersion,
                minecraftVersionRange, forgeVersionRange, loaderVersionRange, modVersionOverride,
                dependencies, metadataPropertyPaths, dependencyCatalogPaths, dependencyMappings, List.of());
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
            List<ForgeDependency> dependencies,
            List<String> metadataPropertyPaths,
            List<String> dependencyCatalogPaths
    ) {
        this(gradleVersion, forgeGradlePluginVersion, forgeVersion, mappingChannel, mappingVersion,
                minecraftVersionRange, forgeVersionRange, loaderVersionRange,
                modVersionOverride, dependencies, metadataPropertyPaths, dependencyCatalogPaths, List.of(), List.of());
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
            List<ForgeDependency> dependencies,
            List<String> metadataPropertyPaths
    ) {
        this(gradleVersion, forgeGradlePluginVersion, forgeVersion, mappingChannel, mappingVersion,
                minecraftVersionRange, forgeVersionRange, loaderVersionRange, modVersionOverride,
                dependencies, metadataPropertyPaths, List.of(), List.of(), List.of());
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
                dependencies, List.of(), List.of(), List.of(), List.of());
    }

}
