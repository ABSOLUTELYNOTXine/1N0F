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
        List<ManualGate> manualGates
) {
    public MigrationProfile {
        symbolMappings = List.copyOf(symbolMappings);
        manualGates = List.copyOf(manualGates);
    }
}
