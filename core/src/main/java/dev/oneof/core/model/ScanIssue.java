package dev.oneof.core.model;

public record ScanIssue(Severity severity, String code, String message, String relativePath) {
    public enum Severity {
        INFO,
        WARNING,
        ERROR
    }
}
