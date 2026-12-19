package dev.oneof.core.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ProfileLoader {
    private final ObjectMapper mapper;

    public ProfileLoader() {
        mapper = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
    }

    public MigrationProfile load(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return load(input);
        }
    }

    public MigrationProfile load(InputStream input) throws IOException {
        MigrationProfile profile = mapper.readValue(input, MigrationProfile.class);
        validate(profile);
        return profile;
    }

    private static void validate(MigrationProfile profile) {
        if (profile.id() == null || profile.id().isBlank()) {
            throw new IllegalArgumentException("Profile id is required");
        }
        if (profile.source() == null || profile.target() == null) {
            throw new IllegalArgumentException("Profile source and target are required");
        }
        if (profile.javaSource() < profile.javaTarget()) {
            throw new IllegalArgumentException("Target Java level cannot exceed source Java level");
        }
        for (SymbolMapping mapping : profile.symbolMappings()) {
            if (mapping.source() == null || mapping.target() == null
                    || mapping.source().isBlank() || mapping.target().isBlank()) {
                throw new IllegalArgumentException("Symbol mappings require non-empty source and target names");
            }
        }
        for (ManualGate gate : profile.manualGates()) {
            if (gate.id() == null || gate.id().isBlank() || gate.identifiers().isEmpty()) {
                throw new IllegalArgumentException("Manual gates require an id and at least one AST identifier");
            }
        }
    }
}
