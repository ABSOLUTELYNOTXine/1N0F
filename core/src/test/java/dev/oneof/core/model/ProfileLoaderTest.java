package dev.oneof.core.model;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileLoaderTest {
    @Test
    void loadsTheBundledMinecraftMigrationProfile() throws IOException {
        String relativePath = "profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json";
        Path current = Path.of("").toAbsolutePath();
        Path bundledProfile = null;
        for (int depth = 0; depth < 5 && current != null; depth++, current = current.getParent()) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                bundledProfile = candidate;
                break;
            }
        }
        if (bundledProfile == null) {
            throw new IOException("Could not locate bundled profile from the test working directory.");
        }
        try (var input = Files.newInputStream(bundledProfile)) {
            MigrationProfile profile = assertDoesNotThrow(() -> new ProfileLoader().load(input));
            assertTrue(profile.forgeBuild().noExternalLibraries());
            assertTrue(profile.forgeBuild().excludedSourceDependencyCoordinates().contains(
                    "curse.maven:jei-238222:7420587"));
            assertTrue(profile.projectLayout().excludedOptionalSourcePaths().contains(
                    "common/src/main/java/net/hecco/subterrous/definition/compat/jei"));
            assertTrue(profile.projectLayout().excludedOptionalSourcePaths().contains(
                    "neoforge/src/main/java/net/hecco/subterrous/mixin/sodium"));
            assertTrue(profile.manualGates().stream().anyMatch(gate ->
                    gate.id().equals("minecraft-1.21.1-component-map-and-buffer-codecs")
                            && gate.identifiers().contains("DataComponentMap")));
            assertTrue(profile.manualGates().stream().anyMatch(gate ->
                    gate.id().equals("mixinextras-runtime")
                            && gate.identifiers().contains("WrapOperation")));
            assertTrue(profile.manualGates().stream().anyMatch(gate ->
                    gate.id().equals("nexuslib-core-registries-and-compatibility")
                            && gate.identifiers().contains("NLServices")));
            assertTrue(profile.manualGates().stream().anyMatch(gate ->
                    gate.id().equals("minecraft-1.21.1-api-surface")
                            && gate.identifiers().contains("ColorParticleOption")));
        }
    }

    @Test
    void rejectsTargetMavenDependenciesInNoExternalLibrariesProfiles() {
        String json = withDependencies("""
                [{
                  "groupId": "org.example",
                  "artifactId": "unwanted-library",
                  "version": "1.0.0",
                  "configuration": "implementation"
                }]
                """).replace(
                "\"forgeBuild\": {",
                "\"forgeBuild\": { \"noExternalLibraries\": true,");
        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsUnsafeOptionalIntegrationSourcePaths() {
        String json = profile("gradle.properties").replace(
                "\"forgeBuild\": {",
                "\"projectLayout\": {\"roleBased\": true, \"sourceModuleRoles\":[\"COMMON\"], "
                        + "\"excludedOptionalSourcePaths\":[\"../outside\"]},\n"
                        + "\"forgeBuild\": {");
        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void acceptsNormalizedRelativeGradlePropertiesPaths() {
        String json = profile("shared/gradle.properties");

        assertDoesNotThrow(() -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsMetadataPropertyPathsThatTraverseOutsideTheProject() {
        String json = profile("../gradle.properties");

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsMetadataPropertyPathsThatAreNotGradlePropertiesFiles() {
        String json = profile("build.gradle");

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void acceptsNormalizedRelativeVersionCatalogPaths() {
        String json = profile("shared/gradle.properties", "shared/gradle/libs.versions.toml");

        assertDoesNotThrow(() -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsVersionCatalogPathsThatTraverseOutsideTheProject() {
        String json = profile("gradle.properties", "../gradle/libs.versions.toml");

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsPathsThatAreNotGradleVersionCatalogFiles() {
        String json = profile("gradle.properties", "gradle/catalog.toml");

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void acceptsAnExactSourceToTargetDependencyMapping() {
        String json = withMappings("""
                [{
                  "sourceGroupId": "org.example",
                  "sourceArtifactId": "legacy-core",
                  "sourceVersion": "1.4.0",
                  "targetGroupId": "com.example.forge",
                  "targetArtifactId": "core-forge",
                  "targetVersion": "2.1.0",
                  "configuration": "implementation",
                  "repositoryUrl": "https://repo.example.org/releases",
                  "rationale": "Forge-compatible replacement"
                }]
                """);

        assertDoesNotThrow(() -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsDynamicDependencyMappingVersions() {
        String json = withMappings("""
                [{
                  "sourceGroupId": "org.example",
                  "sourceArtifactId": "legacy-core",
                  "sourceVersion": "1.+",
                  "targetGroupId": "com.example.forge",
                  "targetArtifactId": "core-forge",
                  "targetVersion": "2.1.0"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsMoreThanOneMappingForTheSameSourceCoordinate() {
        String json = withMappings("""
                [
                  {
                    "sourceGroupId": "org.example",
                    "sourceArtifactId": "legacy-core",
                    "sourceVersion": "1.4.0",
                    "targetGroupId": "com.example.forge",
                    "targetArtifactId": "core-forge",
                    "targetVersion": "2.1.0"
                  },
                  {
                    "sourceGroupId": "org.example",
                    "sourceArtifactId": "legacy-core",
                    "sourceVersion": "1.4.0",
                    "targetGroupId": "com.example.forge",
                    "targetArtifactId": "core-forge-alt",
                    "targetVersion": "2.2.0"
                  }
                ]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsSnapshotVersionsInTargetDependencyMappings() {
        String json = withMappings("""
                [{
                  "sourceGroupId": "org.example",
                  "sourceArtifactId": "legacy-core",
                  "sourceVersion": "1.4.0",
                  "targetGroupId": "com.example.forge",
                  "targetArtifactId": "core-forge",
                  "targetVersion": "2.1.0-SNAPSHOT"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsMappedRepositoryUrlsWithoutAnHttpsHost() {
        String json = withMappings("""
                [{
                  "sourceGroupId": "org.example",
                  "sourceArtifactId": "legacy-core",
                  "sourceVersion": "1.4.0",
                  "targetGroupId": "com.example.forge",
                  "targetArtifactId": "core-forge",
                  "targetVersion": "2.1.0",
                  "repositoryUrl": "https:///releases"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsMappedRepositoryUrlsWithEmbeddedCredentials() {
        String json = withMappings("""
                [{
                  "sourceGroupId": "org.example",
                  "sourceArtifactId": "legacy-core",
                  "sourceVersion": "1.4.0",
                  "targetGroupId": "com.example.forge",
                  "targetArtifactId": "core-forge",
                  "targetVersion": "2.1.0",
                  "repositoryUrl": "https://user:secret@repo.example.org/releases"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsDynamicTargetVersionsInApprovedDependencies() {
        String json = withDependencies("""
                [{
                  "groupId": "org.example",
                  "artifactId": "dynamic-core",
                  "version": "1.+",
                  "configuration": "implementation"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsInvalidTargetDependencyCoordinates() {
        String json = withDependencies("""
                [{
                  "groupId": "org.example;plugins",
                  "artifactId": "bad-core",
                  "version": "1.0.0",
                  "configuration": "implementation"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void acceptsAnExactExternalModDependencyMapping() {
        String json = withModMappings("""
                [{
                  "sourceModId": "source-addon",
                  "sourceVersionRange": "[1,)",
                  "targetModId": "forge_addon",
                  "targetVersionRange": "[2,)",
                  "mandatory": false,
                  "ordering": "AFTER",
                  "side": "CLIENT",
                  "rationale": "Forge-compatible optional client-side replacement"
                }]
                """);

        assertDoesNotThrow(() -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsExternalModDependencyMappingWithoutExplicitMandatoryValue() {
        String json = withModMappings("""
                [{
                  "sourceModId": "source-addon",
                  "sourceVersionRange": "[1,)",
                  "targetModId": "forge_addon",
                  "targetVersionRange": "[2,)",
                  "ordering": "AFTER",
                  "side": "CLIENT"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsUnsupportedExternalModDependencySide() {
        String json = withModMappings("""
                [{
                  "sourceModId": "source-addon",
                  "sourceVersionRange": "[1,)",
                  "targetModId": "forge_addon",
                  "targetVersionRange": "[2,)",
                  "mandatory": true,
                  "ordering": "AFTER",
                  "side": "ALL"
                }]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsDuplicateSourceModIdAndVersionRangeMappings() {
        String json = withModMappings("""
                [
                  {
                    "sourceModId": "source-addon",
                    "sourceVersionRange": "[1,)",
                    "targetModId": "forge_addon",
                    "targetVersionRange": "[2,)",
                    "mandatory": true,
                    "ordering": "NONE",
                    "side": "BOTH"
                  },
                  {
                    "sourceModId": "source-addon",
                    "sourceVersionRange": "[1,)",
                    "targetModId": "forge_addon_alt",
                    "targetVersionRange": "[3,)",
                    "mandatory": true,
                    "ordering": "NONE",
                    "side": "BOTH"
                  }
                ]
                """);

        assertThrows(IllegalArgumentException.class, () -> new ProfileLoader().load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    private static String withMappings(String mappings) {
        return profile("gradle.properties").replace(
                "\"dependencyMappings\": []",
                "\"dependencyMappings\": " + mappings);
    }

    private static String withModMappings(String mappings) {
        return profile("gradle.properties").replace(
                "\"modDependencyMappings\": []",
                "\"modDependencyMappings\": " + mappings);
    }

    private static String withDependencies(String dependencies) {
        return profile("gradle.properties").replace(
                "\"dependencies\": []",
                "\"dependencies\": " + dependencies);
    }

    private static String profile(String metadataPropertyPath) {
        return profile(metadataPropertyPath, "");
    }

    private static String profile(String metadataPropertyPath, String dependencyCatalogPath) {
        return """
                {
                  "id": "metadata-path-test",
                  "name": "Metadata path test",
                  "source": {
                    "minecraft": "1.21.1",
                    "loader": "NeoForge 21.1.x"
                  },
                  "target": {
                    "minecraft": "1.20.1",
                    "loader": "Forge 47.x"
                  },
                  "javaSource": 21,
                  "javaTarget": 17,
                  "forgeBuild": {
                    "gradleVersion": "8.10",
                    "forgeGradlePluginVersion": "[6.0,6.2)",
                    "forgeVersion": "47.4.28",
                    "mappingChannel": "official",
                    "mappingVersion": "1.20.1",
                    "minecraftVersionRange": "[1.20.1,1.21)",
                    "forgeVersionRange": "[47,)",
                    "loaderVersionRange": "[47,)",
                    "dependencies": [],
                    "metadataPropertyPaths": ["%s"],
                    "dependencyCatalogPaths": [%s],
                    "dependencyMappings": [],
                    "modDependencyMappings": []
                  }
                }
                """.formatted(metadataPropertyPath,
                dependencyCatalogPath.isBlank() ? "" : "\"" + dependencyCatalogPath + "\"");
    }
}
