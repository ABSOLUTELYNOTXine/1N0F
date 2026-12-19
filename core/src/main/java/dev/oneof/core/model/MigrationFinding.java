package dev.oneof.core.model;

public record MigrationFinding(
        Severity severity,
        String code,
        String message,
        String relativePath,
        String symbol
) {
    public enum Severity {
        INFO,
        WARNING,
        BLOCKER
    }
}
