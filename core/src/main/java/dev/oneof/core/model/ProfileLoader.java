package dev.oneof.core.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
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
        MigrationProfile profile;
        try {
            profile = mapper.readValue(input, MigrationProfile.class);
        } catch (ValueInstantiationException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IllegalArgumentException invalidValue) {
                throw invalidValue;
            }
            throw new IllegalArgumentException("Profile contains values that cannot be deserialized", exception);
        }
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
        validateForgeBuild(profile);
    }

    private static void validateForgeBuild(MigrationProfile profile) {
        ForgeBuildProfile build = profile.forgeBuild();
        if (build == null) {
            return;
        }
        if (!profile.target().loader().toLowerCase(java.util.Locale.ROOT).startsWith("forge")) {
            throw new IllegalArgumentException("A Forge build profile can only target Forge");
        }
        requireToken(build.gradleVersion(), "Gradle version");
        requireToken(build.forgeGradlePluginVersion(), "ForgeGradle plugin version");
        requireToken(build.forgeVersion(), "Forge version");
        requireToken(build.mappingChannel(), "Mapping channel");
        requireToken(build.mappingVersion(), "Mapping version");
        requireToken(build.minecraftVersionRange(), "Minecraft version range");
        requireToken(build.forgeVersionRange(), "Forge version range");
        requireToken(build.loaderVersionRange(), "Loader version range");

        if (!build.gradleVersion().matches("[0-9]+(?:\\.[0-9]+){1,2}")) {
            throw new IllegalArgumentException("Gradle version must be a numeric release version");
        }
        if (!build.forgeVersion().matches("[0-9]+(?:\\.[0-9]+){1,3}")) {
            throw new IllegalArgumentException("Forge version must be a numeric release version");
        }
        if (!build.mappingChannel().matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Mapping channel contains unsupported characters");
        }
        if (!build.modVersionOverride().isEmpty()
                && !build.modVersionOverride().matches("[A-Za-z0-9.+_-]+")) {
            throw new IllegalArgumentException("Target mod version override contains unsupported characters");
        }

        for (String propertyPath : build.metadataPropertyPaths()) {
            validateMetadataPropertyPath(propertyPath);
        }
        for (String catalogPath : build.dependencyCatalogPaths()) {
            validateDependencyCatalogPath(catalogPath);
        }

        if (build.noExternalLibraries()
                && (!build.dependencies().isEmpty()
                || !build.dependencyMappings().isEmpty()
                || !build.modDependencyMappings().isEmpty())) {
            throw new IllegalArgumentException(
                    "A no-external-libraries profile cannot declare target Maven or external mod dependencies");
        }
        for (String coordinate : build.excludedSourceDependencyCoordinates()) {
            String[] parts = coordinate == null ? new String[0] : coordinate.split(":", -1);
            if (parts.length != 3 || !parts[0].matches("[A-Za-z0-9_.-]+")
                    || !parts[1].matches("[A-Za-z0-9_.-]+") || !isFixedDependencyVersion(parts[2])) {
                throw new IllegalArgumentException(
                        "Excluded source dependencies must be exact fixed group:artifact:version coordinates");
            }
        }
        if (build.excludedSourceDependencyCoordinates().stream().distinct().count()
                != build.excludedSourceDependencyCoordinates().size()) {
            throw new IllegalArgumentException("Excluded source dependency coordinates must be unique");
        }

        for (ForgeDependency dependency : build.dependencies()) {
            requireToken(dependency.groupId(), "Dependency group");
            requireToken(dependency.artifactId(), "Dependency artifact");
            requireToken(dependency.version(), "Dependency version");
            if (!dependency.groupId().matches("[A-Za-z0-9_.-]+")
                    || !dependency.artifactId().matches("[A-Za-z0-9_.-]+")) {
                throw new IllegalArgumentException("Dependency coordinates contain unsupported characters");
            }
            if (!isFixedDependencyVersion(dependency.version())) {
                throw new IllegalArgumentException("Target dependencies must use fixed non-snapshot versions");
            }
            if (!dependency.configuration().matches("[A-Za-z][A-Za-z0-9]*")) {
                throw new IllegalArgumentException("Dependency configuration is not a valid Gradle configuration name");
            }
            if (!dependency.repositoryUrl().isBlank() && !isSafeHttpsUrl(dependency.repositoryUrl())) {
                throw new IllegalArgumentException("Dependency repositories must use a valid HTTPS URL without embedded credentials");
            }
        }

        Set<String> mappedSourceCoordinates = new HashSet<>();
        for (DependencyMapping mapping : build.dependencyMappings()) {
            requireToken(mapping.sourceGroupId(), "Mapped source dependency group");
            requireToken(mapping.sourceArtifactId(), "Mapped source dependency artifact");
            requireToken(mapping.sourceVersion(), "Mapped source dependency version");
            requireToken(mapping.targetGroupId(), "Mapped target dependency group");
            requireToken(mapping.targetArtifactId(), "Mapped target dependency artifact");
            requireToken(mapping.targetVersion(), "Mapped target dependency version");
            if (!mapping.sourceGroupId().matches("[A-Za-z0-9_.-]+")
                    || !mapping.targetGroupId().matches("[A-Za-z0-9_.-]+")
                    || !mapping.sourceArtifactId().matches("[A-Za-z0-9_.-]+")
                    || !mapping.targetArtifactId().matches("[A-Za-z0-9_.-]+")) {
                throw new IllegalArgumentException("Dependency mapping coordinates contain unsupported characters");
            }
            if (!isFixedDependencyVersion(mapping.sourceVersion())
                    || !isFixedDependencyVersion(mapping.targetVersion())) {
                throw new IllegalArgumentException("Dependency mappings require fixed source and target versions");
            }
            if (!mapping.configuration().isBlank()
                    && !mapping.configuration().matches("[A-Za-z][A-Za-z0-9]*")) {
                throw new IllegalArgumentException("Mapped target dependency configuration is invalid");
            }
            if (!mapping.repositoryUrl().isBlank() && !isSafeHttpsUrl(mapping.repositoryUrl())) {
                throw new IllegalArgumentException("Mapped dependency repositories must use a valid HTTPS URL without embedded credentials");
            }
            if (!mappedSourceCoordinates.add(mapping.sourceCoordinate())) {
                throw new IllegalArgumentException(
                        "A source Maven coordinate cannot have more than one target dependency mapping: "
                                + mapping.sourceCoordinate());
            }
        }

        Set<String> mappedSourceModDependencies = new HashSet<>();
        for (ModDependencyMapping mapping : build.modDependencyMappings()) {
            requireToken(mapping.sourceModId(), "Source mod dependency id");
            requireToken(mapping.sourceVersionRange(), "Source mod dependency version range");
            requireToken(mapping.targetModId(), "Target mod dependency id");
            requireToken(mapping.targetVersionRange(), "Target mod dependency version range");
            if (mapping.mandatory() == null) {
                throw new IllegalArgumentException("Mod dependency mappings must explicitly declare mandatory");
            }
            if (!mapping.sourceModId().matches("[a-z0-9_-]{1,64}")
                    || !mapping.targetModId().matches("[a-z0-9_]{1,64}")) {
                throw new IllegalArgumentException("Mod dependency mapping contains an invalid mod id");
            }
            if (!isSafeModVersionRange(mapping.sourceVersionRange())
                    || !isSafeModVersionRange(mapping.targetVersionRange())) {
                throw new IllegalArgumentException("Mod dependency mappings require safe, explicit version ranges");
            }
            if (!mapping.ordering().matches("NONE|BEFORE|AFTER")) {
                throw new IllegalArgumentException("Mod dependency ordering must be NONE, BEFORE, or AFTER");
            }
            if (!mapping.side().matches("BOTH|CLIENT|SERVER")) {
                throw new IllegalArgumentException("Mod dependency side must be BOTH, CLIENT, or SERVER");
            }
            String source = mapping.sourceModId() + "|" + mapping.sourceVersionRange();
            if (!mappedSourceModDependencies.add(source)) {
                throw new IllegalArgumentException(
                        "A source mod dependency cannot have more than one target mapping: " + source);
            }
        }
    }

    private static boolean isSafeModVersionRange(String value) {
        return value != null && value.matches("[A-Za-z0-9_.+,()\\[\\]-]+");
    }

    private static boolean isFixedDependencyVersion(String value) {
        return value != null && value.matches("[A-Za-z0-9][A-Za-z0-9._-]*")
                && !value.toLowerCase(java.util.Locale.ROOT).startsWith("latest")
                && !value.toLowerCase(java.util.Locale.ROOT).endsWith("-snapshot");
    }

    private static boolean isSafeHttpsUrl(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && uri.getUserInfo() == null
                    && uri.getRawAuthority() != null
                    && value.chars().noneMatch(Character::isISOControl);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static void validateDependencyCatalogPath(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Dependency catalog paths must be non-empty relative paths");
        }
        try {
            String normalized = value.replace('\\', '/');
            Path path = Path.of(normalized).normalize();
            if (path.isAbsolute() || path.startsWith("..") || normalized.indexOf(':') >= 0
                    || !(normalized.equals("gradle/libs.versions.toml")
                    || normalized.endsWith("/gradle/libs.versions.toml"))
                    || !path.toString().replace('\\', '/').equals(normalized)) {
                throw new IllegalArgumentException(
                        "Dependency catalog paths must be normalized relative gradle/libs.versions.toml paths");
            }
        } catch (InvalidPathException exception) {
            throw new IllegalArgumentException("Invalid dependency catalog path: " + value, exception);
        }
    }

    private static void validateMetadataPropertyPath(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Metadata property paths must be non-empty relative paths");
        }
        try {
            String normalized = value.replace('\\', '/');
            Path path = Path.of(normalized).normalize();
            if (path.isAbsolute() || path.startsWith("..") || normalized.indexOf(':') >= 0
                    || !(normalized.equals("gradle.properties") || normalized.endsWith("/gradle.properties"))
                    || !path.toString().replace('\\', '/').equals(normalized)) {
                throw new IllegalArgumentException(
                        "Metadata property paths must be normalized relative Gradle properties paths");
            }
        } catch (InvalidPathException exception) {
            throw new IllegalArgumentException("Invalid metadata property path: " + value, exception);
        }
    }

    private static void requireToken(String value, String label) {
        if (value == null || value.isBlank()
                || value.contains("\n") || value.contains("\r")
                || value.contains("'") || value.contains("\"")) {
            throw new IllegalArgumentException(label + " is required and must be a single safe token");
        }
    }

    private static void validateProjectLayout(ProjectLayoutProfile layout) {
        layout.excludedOptionalSourcePaths().forEach(ProfileLoader::validateRelativeDirectory);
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
