package dev.oneof.core.model;

import java.util.List;

public record MigrationProfile(
        String id,
        String name,
        EnvironmentDescriptor source,
        EnvironmentDescriptor target,
        int javaSource,
        int javaTarget,
        List<SymbolMapping> symbolMappings,
        List<ManualGate> manualGates,
        ProjectLayoutProfile projectLayout,
        ForgeBuildProfile forgeBuild
) {
    public MigrationProfile {
        symbolMappings = symbolMappings == null ? List.of() : List.copyOf(symbolMappings);
        manualGates = manualGates == null ? List.of() : List.copyOf(manualGates);
        projectLayout = projectLayout == null ? ProjectLayoutProfile.singleProject() : projectLayout;
    }

    public MigrationProfile(
            String id,
            String name,
            EnvironmentDescriptor source,
            EnvironmentDescriptor target,
            int javaSource,
            int javaTarget,
            List<SymbolMapping> symbolMappings,
            List<ManualGate> manualGates,
            ProjectLayoutProfile projectLayout
    ) {
        this(id, name, source, target, javaSource, javaTarget, symbolMappings, manualGates,
                projectLayout, null);
    }

    public MigrationProfile(
            String id,
            String name,
            EnvironmentDescriptor source,
            EnvironmentDescriptor target,
            int javaSource,
            int javaTarget,
            List<SymbolMapping> symbolMappings,
            List<ManualGate> manualGates
    ) {
        this(id, name, source, target, javaSource, javaTarget, symbolMappings, manualGates,
                ProjectLayoutProfile.singleProject(), null);
    }
}
