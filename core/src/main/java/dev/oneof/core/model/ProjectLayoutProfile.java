package dev.oneof.core.model;

import java.util.List;

public record ProjectLayoutProfile(
        boolean roleBased,
        List<ModuleRole> sourceModuleRoles,
        List<ModuleRole> excludedModuleRoles,
        List<ModuleRole> referenceModuleRoles,
        List<String> sourceSets,
        List<String> generatedResourceRoots,
        String javaDestination,
        String resourceDestination
) {
    public ProjectLayoutProfile {
        sourceModuleRoles = sourceModuleRoles == null ? List.of() : List.copyOf(sourceModuleRoles);
        excludedModuleRoles = excludedModuleRoles == null ? List.of() : List.copyOf(excludedModuleRoles);
        referenceModuleRoles = referenceModuleRoles == null ? List.of() : List.copyOf(referenceModuleRoles);
        sourceSets = sourceSets == null || sourceSets.isEmpty() ? List.of("main") : List.copyOf(sourceSets);
        generatedResourceRoots = generatedResourceRoots == null
                ? List.of() : List.copyOf(generatedResourceRoots);
        javaDestination = javaDestination == null || javaDestination.isBlank()
                ? "src/main/java" : javaDestination;
        resourceDestination = resourceDestination == null || resourceDestination.isBlank()
                ? "src/main/resources" : resourceDestination;
    }

    public static ProjectLayoutProfile singleProject() {
        return new ProjectLayoutProfile(
                false,
                List.of(),
                List.of(),
                List.of(),
                List.of("main"),
                List.of(),
                "src/main/java",
                "src/main/resources"
        );
    }
}
