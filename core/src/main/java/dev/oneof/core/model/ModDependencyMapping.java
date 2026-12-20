package dev.oneof.core.model;

import java.util.Locale;

public record ModDependencyMapping(
        String sourceModId,
        String sourceVersionRange,
        String targetModId,
        String targetVersionRange,
        Boolean mandatory,
        String ordering,
        String side,
        String rationale
) {
    public ModDependencyMapping {
        ordering = ordering == null || ordering.isBlank() ? "NONE" : ordering.strip().toUpperCase(Locale.ROOT);
        side = side == null || side.isBlank() ? "BOTH" : side.strip().toUpperCase();
        rationale = rationale == null ? "" : rationale.replaceAll("\\s+", " ").strip();
    }
}
