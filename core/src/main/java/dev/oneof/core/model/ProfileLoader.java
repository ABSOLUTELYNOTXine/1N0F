package dev.oneof.core.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;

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
        validateProjectLayout(profile.projectLayout());
    }

    private static void validateProjectLayout(ProjectLayoutProfile layout) {
        if (!layout.roleBased()) {
            return;
        }
        if (layout.sourceModuleRoles().isEmpty()) {
            throw new IllegalArgumentException("Role-based project layout requires at least one source module role");
        }

        EnumSet<ModuleRole> source = enumSet(layout.sourceModuleRoles());
        EnumSet<ModuleRole> required = enumSet(layout.requiredSourceModuleRoles());
        EnumSet<ModuleRole> excluded = enumSet(layout.excludedModuleRoles());
        EnumSet<ModuleRole> reference = enumSet(layout.referenceModuleRoles());

        if (!source.containsAll(required)) {
            throw new IllegalArgumentException("Required source module roles must be included in source module roles");
        }
        if (!java.util.Collections.disjoint(source, excluded)
                || !java.util.Collections.disjoint(source, reference)
                || !java.util.Collections.disjoint(excluded, reference)) {
            throw new IllegalArgumentException("Source, excluded and reference module roles must be disjoint");
        }
        if (layout.sourceSets().stream().anyMatch(value -> value == null || !value.matches("[A-Za-z0-9_-]+"))) {
            throw new IllegalArgumentException("Source set names must be simple Gradle source-set identifiers");
        }
        layout.generatedResourceRoots().forEach(ProfileLoader::validateRelativeDirectory);
        layout.manualResourcePaths().forEach(ProfileLoader::validateRelativeDirectory);
        validateRelativeDirectory(layout.javaDestination());
        validateRelativeDirectory(layout.resourceDestination());
    }

    private static EnumSet<ModuleRole> enumSet(List<ModuleRole> roles) {
        return roles.isEmpty() ? EnumSet.noneOf(ModuleRole.class) : EnumSet.copyOf(roles);
    }

    private static void validateRelativeDirectory(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Project layout paths must be non-empty relative directories");
        }
        try {
            Path path = Path.of(value).normalize();
            if (path.isAbsolute() || path.startsWith("..") || value.indexOf(':') >= 0) {
                throw new IllegalArgumentException("Project layout paths must be safe relative directories");
            }
            for (Path component : path) {
                if (component.toString().equals("..")) {
                    throw new IllegalArgumentException("Project layout paths cannot traverse parent directories");
                }
            }
        } catch (InvalidPathException exception) {
            throw new IllegalArgumentException("Invalid project layout path: " + value, exception);
        }
    }
}
