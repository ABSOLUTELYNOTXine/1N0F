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
        side = side == null || side.isBlank() ? "BOTH" : side.strip().toUpperCase(Locale.ROOT);
        if (mandatory == null) {
            throw new IllegalArgumentException("External mod dependency mappings must explicitly declare mandatory");
        }
        rationale = rationale == null ? "" : rationale.replaceAll("\\s+", " ").strip();
    }
}
