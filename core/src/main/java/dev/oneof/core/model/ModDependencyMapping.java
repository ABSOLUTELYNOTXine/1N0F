package dev.oneof.core.model;

public record ModDependencyMapping(
        String sourceModId,
        String sourceVersionRange,
        String targetModId,
        String targetVersionRange,
        boolean mandatory,
        String ordering,
        String side,
        String rationale
) {
    public ModDependencyMapping {
        ordering = ordering == null || ordering.isBlank() ? "NONE" : ordering.strip().toUpperCase();
        side = side == null || side.isBlank() ? "BOTH" : side.strip().toUpperCase();
        rationale = rationale == null ? "" : rationale.replaceAll("\\s+", " ").strip();
    }
}
