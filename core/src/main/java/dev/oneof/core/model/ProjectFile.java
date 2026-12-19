package dev.oneof.core.model;

public record ProjectFile(
        String relativePath,
        FileKind kind,
        long sizeBytes,
        String sha256,
        String module,
        String sourceSet
) {
}
