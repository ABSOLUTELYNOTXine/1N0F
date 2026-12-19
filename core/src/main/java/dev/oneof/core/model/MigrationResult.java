package dev.oneof.core.model;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

public record MigrationResult(
        String profileId,
        Path source,
        Path output,
        Instant createdAt,
        boolean strict,
        List<TransformationRecord> transformations,
        List<MigrationFinding> findings
) {
    public MigrationResult {
        transformations = List.copyOf(transformations);
        findings = List.copyOf(findings);
    }
}
