package dev.oneof.core.model;

import java.util.List;

public record ModuleModel(
        String name,
        String relativeRoot,
        List<String> sourceRoots,
        List<String> resourceRoots,
        List<String> buildFiles,
        ModuleRole role
) {
    public ModuleModel {
        sourceRoots = List.copyOf(sourceRoots);
        resourceRoots = List.copyOf(resourceRoots);
        buildFiles = List.copyOf(buildFiles);
    }
}
