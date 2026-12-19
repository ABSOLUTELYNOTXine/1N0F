package dev.oneof.core.model;

import java.util.List;

public record TransformationRecord(
        String relativePath,
        int mappingCount,
        List<String> mappings,
        String beforeSha256,
        String afterSha256
) {
    public TransformationRecord {
        mappings = List.copyOf(mappings);
    }
}
