package dev.oneof.core.model;

import java.util.List;

public record ProjectLayoutProfile(
        boolean roleBased,
        List<ModuleRole> sourceModuleRoles,
        List<ModuleRole> requiredSourceModuleRoles,
        List<ModuleRole> excludedModuleRoles,
        List<ModuleRole> referenceModuleRoles,
        List<String> sourceSets,
        List<String> generatedResourceRoots,
        String javaDestination,
        String resourceDestination,
        List<String> manualResourcePaths
) {
    public ProjectLayoutProfile {
        sourceModuleRoles = sourceModuleRoles == null ? List.of() : List.copyOf(sourceModuleRoles);
        requiredSourceModuleRoles = requiredSourceModuleRoles == null
                ? sourceModuleRoles : List.copyOf(requiredSourceModuleRoles);
        excludedModuleRoles = excludedModuleRoles == null ? List.of() : List.copyOf(excludedModuleRoles);
        referenceModuleRoles = referenceModuleRoles == null ? List.of() : List.copyOf(referenceModuleRoles);
        sourceSets = sourceSets == null || sourceSets.isEmpty() ? List.of("main") : List.copyOf(sourceSets);
        generatedResourceRoots = generatedResourceRoots == null
                ? List.of() : List.copyOf(generatedResourceRoots);
        javaDestination = javaDestination == null || javaDestination.isBlank()
                ? "src/main/java" : javaDestination;
        resourceDestination = resourceDestination == null || resourceDestination.isBlank()
                ? "src/main/resources" : resourceDestination;
        manualResourcePaths = manualResourcePaths == null ? List.of() : List.copyOf(manualResourcePaths);
    }

    public ProjectLayoutProfile(
            boolean roleBased,
            List<ModuleRole> sourceModuleRoles,
            List<ModuleRole> requiredSourceModuleRoles,
            List<ModuleRole> excludedModuleRoles,
            List<ModuleRole> referenceModuleRoles,
            List<String> sourceSets,
            List<String> generatedResourceRoots,
            String javaDestination,
            String resourceDestination
    ) {
        this(roleBased, sourceModuleRoles, requiredSourceModuleRoles, excludedModuleRoles, referenceModuleRoles,
                sourceSets, generatedResourceRoots, javaDestination, resourceDestination, List.of());
    }

    public ProjectLayoutProfile(
            boolean roleBased,
            List<ModuleRole> sourceModuleRoles,
            List<ModuleRole> excludedModuleRoles,
            List<ModuleRole> referenceModuleRoles,
            List<String> sourceSets,
            List<String> generatedResourceRoots,
            String javaDestination,
            String resourceDestination
    ) {
        this(roleBased, sourceModuleRoles, sourceModuleRoles, excludedModuleRoles, referenceModuleRoles,
                sourceSets, generatedResourceRoots, javaDestination, resourceDestination, List.of());
    }

    public static ProjectLayoutProfile singleProject() {
        return new ProjectLayoutProfile(
                false,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of("main"),
                List.of(),
                "src/main/java",
                "src/main/resources",
                List.of()
        );
    }
}
