package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.ForgeBuildProfile;
import dev.oneof.core.model.DependencyMapping;
import dev.oneof.core.model.ModDependencyMapping;
import dev.oneof.core.model.ManualGate;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.ModuleRole;
import dev.oneof.core.model.ProjectLayoutProfile;
import dev.oneof.core.model.ForgeDependency;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.SymbolMapping;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectMigrationServiceTest {
    @TempDir
    Path temporaryDirectory;

    private MigrationProfile profile() {
        return new MigrationProfile(
                "test-profile",
                "Test profile",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(
                        new SymbolMapping(
                                "net.neoforged.fml.common.Mod",
                                "net.minecraftforge.fml.common.Mod",
                                "CONSERVATIVE",
                                "Test import mapping"
                        ),
                        new SymbolMapping(
                                "net.neoforged.neoforge.registries.DeferredRegister",
                                "net.minecraftforge.registries.DeferredRegister",
                                "CONSERVATIVE",
                                "Verified Data Components holder migration."
                        )
                ),
                List.of(new ManualGate(
                        "minecraft-data-components",
                        "Minecraft Data Components",
                        "BLOCKED",
                        List.of("DataComponentType", "DataComponents", "DataComponentPatch"),
                        "Requires a verified component adapter."
                ))
        );
    }

    private MigrationProfile multiModuleProfile() {
        return new MigrationProfile(
                "mixed-layout-profile",
                "Mixed layout profile",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "Test import mapping"
                )),
                List.of(),
                new ProjectLayoutProfile(
                        true,
                        List.of(ModuleRole.COMMON, ModuleRole.NEOFORGE),
                        List.of(ModuleRole.NEOFORGE),
                        List.of(ModuleRole.FABRIC),
                        List.of(ModuleRole.FORGE, ModuleRole.BUILD_LOGIC),
                        List.of("main"),
                        List.of("src/main/generated", "src/generated/resources"),
                        "src/main/java",
                        "src/main/resources",
                        List.of("data", "META-INF/accesstransformer.cfg", "subterrous.mixins.json",
                                "subterrous.neoforge.mixins.json")
                )
        );
    }

    private MigrationProfile noExternalLibraryProfile(List<String> optionalPaths, List<String> excludedCoordinates) {
        MigrationProfile base = multiModuleProfile();
        ForgeBuildProfile sourceBuild = multiModuleForgeProfile().forgeBuild();
        ProjectLayoutProfile sourceLayout = base.projectLayout();
        ProjectLayoutProfile layout = new ProjectLayoutProfile(
                sourceLayout.roleBased(),
                sourceLayout.sourceModuleRoles(),
                sourceLayout.requiredSourceModuleRoles(),
                sourceLayout.excludedModuleRoles(),
                sourceLayout.referenceModuleRoles(),
                sourceLayout.sourceSets(),
                sourceLayout.generatedResourceRoots(),
                sourceLayout.javaDestination(),
                sourceLayout.resourceDestination(),
                sourceLayout.manualResourcePaths(),
                optionalPaths
        );
        ForgeBuildProfile build = new ForgeBuildProfile(
                sourceBuild.gradleVersion(),
                sourceBuild.forgeGradlePluginVersion(),
                sourceBuild.forgeVersion(),
                sourceBuild.mappingChannel(),
                sourceBuild.mappingVersion(),
                sourceBuild.minecraftVersionRange(),
                sourceBuild.forgeVersionRange(),
                sourceBuild.loaderVersionRange(),
                sourceBuild.modVersionOverride(),
                List.of(),
                sourceBuild.metadataPropertyPaths(),
                sourceBuild.dependencyCatalogPaths(),
                List.of(),
                List.of(),
                true,
                excludedCoordinates
        );
        return new MigrationProfile(
                base.id(), base.name(), base.source(), base.target(),
                base.javaSource(), base.javaTarget(), base.symbolMappings(), base.manualGates(),
                layout, build
        );
    }

    private MigrationProfile multiModuleForgeProfile() {
        return multiModuleForgeProfile(List.of("gradle.properties"));
    }

    private MigrationProfile multiModuleForgeProfile(List<String> metadataPropertyPaths) {
        return multiModuleForgeProfile(metadataPropertyPaths, List.of());
    }

    private MigrationProfile multiModuleForgeProfile(
            List<String> metadataPropertyPaths,
            List<String> dependencyCatalogPaths
    ) {
        return multiModuleForgeProfile(metadataPropertyPaths, dependencyCatalogPaths, List.of());
    }

    private MigrationProfile multiModuleForgeProfile(
            List<String> metadataPropertyPaths,
            List<String> dependencyCatalogPaths,
            List<DependencyMapping> dependencyMappings
    ) {
        return multiModuleForgeProfile(metadataPropertyPaths, dependencyCatalogPaths, dependencyMappings, List.of());
    }

    private MigrationProfile multiModuleForgeProfile(
            List<String> metadataPropertyPaths,
            List<String> dependencyCatalogPaths,
            List<DependencyMapping> dependencyMappings,
            List<ModDependencyMapping> modDependencyMappings
    ) {
        MigrationProfile base = multiModuleProfile();
        return new MigrationProfile(
                base.id(),
                base.name(),
                base.source(),
                base.target(),
                base.javaSource(),
                base.javaTarget(),
                base.symbolMappings(),
                base.manualGates(),
                base.projectLayout(),
                new ForgeBuildProfile(
                        "8.10",
                        "[6.0,6.2)",
                        "47.4.28",
                        "official",
                        "1.20.1",
                        "[1.20.1,1.21)",
                        "[47,)",
                        "[47,)",
                        "1.0.0-forge-1.20.1",
                        List.of(),
                        metadataPropertyPaths,
                        dependencyCatalogPaths,
                        dependencyMappings,
                        modDependencyMappings
                )
        );
    }

    @Test
    void generatesAForgeBuildSkeletonAndTargetMetadataFromTheProfile() throws Exception {
        Path source = createMixedLoaderProject();
        Path output = temporaryDirectory.resolve("forge-build-output");
        MigrationProfile profile = multiModuleForgeProfile();

        var plan = new ProjectMigrationService().plan(source, profile);
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_MOD_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("source-addon")));
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("build-logic-only")));

        new ProjectMigrationService().migrate(source, output, profile, true);

        assertTrue(Files.exists(output.resolve("settings.gradle")));
        assertTrue(Files.exists(output.resolve("gradle.properties")));
        assertTrue(Files.exists(output.resolve("build.gradle")));
        assertTrue(Files.exists(output.resolve("gradle/wrapper/gradle-wrapper.properties")));
        assertTrue(Files.exists(output.resolve("gradle/wrapper/gradle-wrapper.jar")));
        assertTrue(Files.exists(output.resolve("gradlew")));
        assertTrue(Files.exists(output.resolve("gradlew.bat")));
        assertTrue(Files.exists(output.resolve("src/main/resources/META-INF/mods.toml")));
        assertTrue(Files.exists(output.resolve("1N0F-DEPENDENCIES.md")));

        String build = Files.readString(output.resolve("build.gradle"));
        assertTrue(build.contains("net.minecraftforge.gradle"));
        assertTrue(build.contains("${minecraft_version}-${forge_version}"));
        assertTrue(build.contains("JavaLanguageVersion.of(17)"));
        String buildProperties = Files.readString(output.resolve("gradle.properties"));
        assertTrue(buildProperties.contains("forge_version=47.4.28"));
        assertFalse(build.contains("net.neoforged.moddev"));

        String metadata = Files.readString(output.resolve("src/main/resources/META-INF/mods.toml"));
        assertTrue(metadata.contains("modId=\"testmod\""));
        assertTrue(metadata.contains("modId=\"forge\""));
        assertTrue(metadata.contains("modId=\"minecraft\""));
        assertFalse(metadata.contains("modId=\"source-addon\""));

        String report = Files.readString(output.resolve("1N0F-MIGRATION-REPORT.md"));
        assertTrue(report.contains("Target Forge build model"));
        assertTrue(report.contains("SOURCE_MOD_DEPENDENCY_REQUIRES_TARGET_MAPPING"));
        assertTrue(Files.exists(output.resolve("1N0F-MANUAL-INPUTS/build/common/build.gradle")));
        assertTrue(Files.exists(output.resolve("1N0F-MANUAL-INPUTS/build/buildSrc/build.gradle")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/build/buildSrc/src/main/java/example/BuildLogic.java")));
        assertFalse(Files.readString(output.resolve("1N0F-DEPENDENCIES.md")).contains("build-logic-only"));
        assertTrue(Files.readString(source.resolve("neoforge/build.gradle")).contains("net.neoforged.moddev"));
    }

    @Test
    void resolvesGradleVersionCatalogAliasesAndBundlesWithoutExecutingGradle() throws Exception {
        Path source = createMixedLoaderProject();
        MigrationProfile profile = multiModuleForgeProfile();
        ProjectMigrationService service = new ProjectMigrationService();

        var plan = service.plan(source, profile);

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("org.example:core:1.4.0")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("org.example:logging:2.3.1")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("org.example:utils:3.2.0")));
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_DECLARATION_REQUIRES_REVIEW")
                        && item.relativePath().equals("common/build.gradle")));

        Path output = temporaryDirectory.resolve("version-catalog-output");
        service.migrate(source, output, profile, true);

        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/build/common/gradle/libs.versions.toml")));
        String dependencyReport = Files.readString(output.resolve("1N0F-DEPENDENCIES.md"));
        assertTrue(dependencyReport.contains("org.example:core:1.4.0"));
        assertTrue(dependencyReport.contains("org.example:logging:2.3.1"));
        assertTrue(dependencyReport.contains("org.example:utils:3.2.0"));
    }

    @Test
    void mapsAnExactSourceDependencyToItsApprovedForgeCoordinate() throws Exception {
        Path source = createMixedLoaderProject();
        DependencyMapping mapping = new DependencyMapping(
                "org.example",
                "core",
                "1.4.0",
                "com.example.forge",
                "core-forge",
                "2.1.0",
                "",
                "https://repo.example.org/releases",
                "The source artifact is replaced by its Forge-compatible distribution."
        );
        MigrationProfile profile = multiModuleForgeProfile(
                List.of("gradle.properties"), List.of(), List.of(mapping));
        ProjectMigrationService service = new ProjectMigrationService();

        var plan = service.plan(source, profile);

        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("org.example:core:1.4.0")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("org.example:logging:2.3.1")));

        Path output = temporaryDirectory.resolve("mapped-dependency-output");
        service.migrate(source, output, profile, true);

        String build = Files.readString(output.resolve("build.gradle"));
        assertTrue(build.contains("com.example.forge:core-forge:2.1.0"));
        assertFalse(build.contains("org.example:core:1.4.0"));
        assertTrue(build.contains("https://repo.example.org/releases"));

        String dependencyReport = Files.readString(output.resolve("1N0F-DEPENDENCIES.md"));
        assertTrue(dependencyReport.contains(
                "org.example:core:1.4.0 -> com.example.forge:core-forge:2.1.0 [PROFILE_MAPPING]"));
        assertTrue(dependencyReport.contains(
                "The source artifact is replaced by its Forge-compatible distribution."));
    }

    @Test
    void mapsCurseMavenDependenciesToForgeDeobfuscatedTargetArtifacts() throws Exception {
        Path source = createMixedLoaderProject();
        Path commonBuild = source.resolve("common/build.gradle");
        Files.writeString(commonBuild, Files.readString(commonBuild)
                + "\ndependencies { compileOnlyApi('curse.maven:jei-238222:7420587') }\n");

        DependencyMapping mapping = new DependencyMapping(
                "curse.maven",
                "jei-238222",
                "7420587",
                "curse.maven",
                "jei-238222",
                "7391695",
                "compileOnly",
                "https://cursemaven.com",
                "JEI 1.20.1 Forge 15.20.0.129 target artifact."
        );
        MigrationProfile profile = multiModuleForgeProfile(
                List.of("gradle.properties"), List.of(), List.of(mapping));
        ProjectMigrationService service = new ProjectMigrationService();

        var plan = service.plan(source, profile);
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("curse.maven:jei-238222:7420587")));

        Path output = temporaryDirectory.resolve("cursemaven-target-output");
        service.migrate(source, output, profile, true);

        String build = Files.readString(output.resolve("build.gradle"));
        assertTrue(build.contains("compileOnly fg.deobf(\"curse.maven:jei-238222:7391695\")"), build);
        assertTrue(build.contains("https://cursemaven.com"), build);
        assertFalse(build.contains("7420587"), build);

        String dependencyReport = Files.readString(output.resolve("1N0F-DEPENDENCIES.md"));
        assertTrue(dependencyReport.contains(
                "curse.maven:jei-238222:7420587 -> curse.maven:jei-238222:7391695 [PROFILE_MAPPING]"));
    }

    @Test
    void noLibraryProfileExcludesOptionalIntegrationsButDoesNotHideCoreLibraryImports() throws Exception {
        Path source = createMixedLoaderProject();
        Path jeiSource = source.resolve("common/src/main/java/example/compat/jei/JeiIntegration.java");
        Path sodiumSource = source.resolve("neoforge/src/main/java/example/mixin/sodium/SodiumIntegration.java");
        Path nexusSource = source.resolve("common/src/main/java/example/NexusLibUsage.java");
        Files.createDirectories(jeiSource.getParent());
        Files.createDirectories(sodiumSource.getParent());
        Files.createDirectories(nexusSource.getParent());
        Files.writeString(jeiSource, "package example.compat.jei; final class JeiIntegration {}");
        Files.writeString(sodiumSource, "package example.mixin.sodium; final class SodiumIntegration {}");
        Files.writeString(nexusSource, """
                package example;
                import net.hecco.nexuslib.platform.NLServices;
                final class NexusLibUsage {
                    Object services() { return NLServices.PLATFORM; }
                }
                """);

        Files.writeString(source.resolve("common/build.gradle"),
                Files.readString(source.resolve("common/build.gradle"))
                        + "\ndependencies { compileOnlyApi('curse.maven:jei-238222:7420587') }\n");
        Files.writeString(source.resolve("neoforge/build.gradle"),
                Files.readString(source.resolve("neoforge/build.gradle"))
                        + "\ndependencies { compileOnly('curse.maven:sodium-394468:6382651') }\n");

        MigrationProfile noLib = noExternalLibraryProfile(
                List.of(
                        "common/src/main/java/example/compat/jei",
                        "neoforge/src/main/java/example/mixin/sodium"
                ),
                List.of("curse.maven:jei-238222:7420587", "curse.maven:sodium-394468:6382651")
        );

        ProjectMigrationService service = new ProjectMigrationService();
        MigrationPlan plan = service.plan(source, noLib);

        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && (item.symbol().contains("jei-238222") || item.symbol().contains("sodium-394468"))));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("OPTIONAL_SOURCE_LIBRARY_EXCLUDED")
                        && item.symbol().contains("jei-238222")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("OPTIONAL_SOURCE_LIBRARY_EXCLUDED")
                        && item.symbol().contains("sodium-394468")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("OPTIONAL_INTEGRATION_EXCLUDED")
                        && item.relativePath().endsWith("JeiIntegration.java")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("OPTIONAL_INTEGRATION_EXCLUDED")
                        && item.relativePath().endsWith("SodiumIntegration.java")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("UNKNOWN_SOURCE_IMPORT")
                        && item.symbol().contains("net.hecco.nexuslib.platform.NLServices")));

        Path output = temporaryDirectory.resolve("no-library-output");
        service.migrate(source, output, noLib, true);
        String build = Files.readString(output.resolve("build.gradle"));
        assertFalse(build.contains("curse.maven"));
        assertFalse(Files.exists(output.resolve("src/main/java/example/compat/jei/JeiIntegration.java")));
        assertFalse(Files.exists(output.resolve("src/main/java/example/mixin/sodium/SodiumIntegration.java")));
        String dependencies = Files.readString(output.resolve("1N0F-DEPENDENCIES.md"));
        assertTrue(dependencies.contains("NO_LIB_POLICY"));
        assertTrue(dependencies.contains(
                "curse.maven:jei-238222:7420587 -> EXCLUDED [NO_LIB_POLICY]"));
        assertTrue(dependencies.contains(
                "curse.maven:sodium-394468:6382651 -> EXCLUDED [NO_LIB_POLICY]"));
    }

    @Test
    void mapsAnExactExternalModIdAndVersionRangeIntoForgeModsToml() throws Exception {
        Path source = createMixedLoaderProject();
        ModDependencyMapping mapping = new ModDependencyMapping(
                "source-addon",
                "[1,)",
                "forge_addon",
                "[2,)",
                false,
                "AFTER",
                "CLIENT",
                "Forge-compatible optional client-side replacement."
        );
        MigrationProfile profile = multiModuleForgeProfile(
                List.of("gradle.properties"),
                List.of(),
                List.of(),
                List.of(mapping));
        ProjectMigrationService service = new ProjectMigrationService();

        var plan = service.plan(source, profile);

        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_MOD_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("source-addon")));
        Path output = temporaryDirectory.resolve("mapped-external-mod-output");
        service.migrate(source, output, profile, true);

        String metadata = Files.readString(output.resolve("src/main/resources/META-INF/mods.toml"));
        assertTrue(metadata.contains("modId=\"forge_addon\""));
        assertTrue(metadata.contains("mandatory=false"));
        assertTrue(metadata.contains("versionRange=\"[2,)\""));
        assertTrue(metadata.contains("ordering=\"AFTER\""));
        assertTrue(metadata.contains("side=\"CLIENT\""));

        String report = Files.readString(output.resolve("1N0F-DEPENDENCIES.md"));
        assertTrue(report.contains("source-addon@[1,) -> forge_addon@[2,)"));
        assertTrue(report.contains("Forge-compatible optional client-side replacement."));
    }

    @Test
    void externalModDependencyMappingRequiresAnExactSourceVersionRange() throws Exception {
        Path source = createMixedLoaderProject();
        ModDependencyMapping mapping = new ModDependencyMapping(
                "source-addon",
                "[2,)",
                "forge_addon",
                "[2,)",
                false,
                "AFTER",
                "CLIENT",
                "Range-specific Forge replacement."
        );
        MigrationProfile profile = multiModuleForgeProfile(
                List.of("gradle.properties"),
                List.of(),
                List.of(),
                List.of(mapping));
        ProjectMigrationService service = new ProjectMigrationService();

        var plan = service.plan(source, profile);

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_MOD_DEPENDENCY_VERSION_RANGE_UNMAPPED")
                        && item.symbol().contains("source-addon ([1,)")));
        Path output = temporaryDirectory.resolve("unmapped-external-mod-range");
        service.migrate(source, output, profile, true);
        String metadata = Files.readString(output.resolve("src/main/resources/META-INF/mods.toml"));
        assertFalse(metadata.contains("forge_addon"));
        assertTrue(Files.readString(output.resolve("1N0F-MIGRATION-REPORT.md"))
                .contains("SOURCE_MOD_DEPENDENCY_VERSION_RANGE_UNMAPPED"));
    }

    @Test
    void unresolvedAndDynamicVersionCatalogAliasesRemainExplicitBlockers() throws Exception {
        Path source = createMixedLoaderProject();
        Path catalog = source.resolve("common/gradle/libs.versions.toml");
        Files.writeString(catalog, """
                [libraries]
                dynamic = { module = "org.example:dynamic", version = "1.+" }
                """);
        Path buildFile = source.resolve("common/build.gradle");
        Files.writeString(buildFile, """
                plugins { id 'multiloader-common'; id 'net.neoforged.moddev' }
                dependencies {
                    implementation(libs.dynamic)
                    runtimeOnly(libs.missing.entry)
                }
                """);

        var plan = new ProjectMigrationService().plan(source, multiModuleForgeProfile());

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_VERSION_CATALOG_ALIAS_UNRESOLVED")
                        && item.symbol().equals("libs.dynamic")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_VERSION_CATALOG_ALIAS_UNRESOLVED")
                        && item.symbol().equals("libs.missing.entry")));
    }

    @Test
    void readsReferenceCatalogOnlyWhenTheProfileWhitelistsIt() throws Exception {
        Path source = createMixedLoaderProject();
        Path referenceCatalog = source.resolve("gradle/libs.versions.toml");
        Files.createDirectories(referenceCatalog.getParent());
        Files.writeString(referenceCatalog, """
                [libraries]
                reference-only = "org.example:reference:9.9.9"
                """);
        Files.writeString(source.resolve("common/build.gradle"), """
                plugins { id 'multiloader-common'; id 'net.neoforged.moddev' }
                dependencies { implementation(libs.reference.only) }
                """);

        MigrationProfile withoutPermission = multiModuleForgeProfile();
        var blocked = new ProjectMigrationService().plan(source, withoutPermission);
        assertTrue(blocked.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_VERSION_CATALOG_ALIAS_UNRESOLVED")
                        && item.symbol().equals("libs.reference.only")));

        MigrationProfile withPermission = multiModuleForgeProfile(
                List.of("gradle.properties"),
                List.of("gradle/libs.versions.toml"));
        var allowed = new ProjectMigrationService().plan(source, withPermission);
        assertTrue(allowed.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING")
                        && item.symbol().contains("org.example:reference:9.9.9")));

        Path output = temporaryDirectory.resolve("whitelisted-catalog-output");
        new ProjectMigrationService().migrate(source, output, withPermission, true);
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/build/catalogs/gradle/libs.versions.toml")));
    }

    @Test
    void doesNotTrustReferenceRootGradlePropertiesWithoutExplicitProfilePermission() throws Exception {
        Path source = createMixedLoaderProject();
        MigrationProfile profile = multiModuleForgeProfile(List.of());

        var plan = new ProjectMigrationService().plan(source, profile);

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("FORGE_BUILD_MOD_ID_INVALID")));
        assertTrue(plan.blockerCount() > 0);
        Path output = temporaryDirectory.resolve("untrusted-reference-properties");
        new ProjectMigrationService().migrate(source, output, profile, true);
        assertFalse(Files.exists(output.resolve("build.gradle")));
        assertTrue(Files.readString(output.resolve("1N0F-MIGRATION-REPORT.md"))
                .contains("required source metadata could not be resolved"));
    }

    @Test
    void blocksConflictingMetadataPropertyValuesInsteadOfChoosingOne() throws Exception {
        Path source = createMixedLoaderProject();
        Files.writeString(source.resolve("neoforge/gradle.properties"), "mod_name=NeoForge Source Name\n");
        MigrationProfile profile = multiModuleForgeProfile();

        var plan = new ProjectMigrationService().plan(source, profile);

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_BUILD_PROPERTY_CONFLICT")
                        && item.symbol().startsWith("mod_name")));
        Path output = temporaryDirectory.resolve("conflicting-source-properties");
        new ProjectMigrationService().migrate(source, output, profile, true);
        assertFalse(Files.exists(output.resolve("build.gradle")));
        assertTrue(Files.readString(output.resolve("1N0F-MIGRATION-REPORT.md"))
                .contains("required source metadata could not be resolved"));
    }

    @Test
    void generatesSingleProjectForgeBuildAndPreservesOriginalGradleInputs() throws Exception {
        Path source = temporaryDirectory.resolve("single-neoforge");
        Files.createDirectories(source.resolve("src/main/java/example"));
        Files.createDirectories(source.resolve("src/main/resources/META-INF"));
        Files.createDirectories(source.resolve("src/main/resources/assets/example/config"));
        Files.createDirectories(source.resolve("gradle/wrapper"));
        Files.createDirectories(source.resolve("buildSrc/src/main/java/example"));
        Files.writeString(source.resolve("gradle/libs.versions.toml"), """
                [versions]
                core = "1.0.0"

                [libraries]
                single-core = { module = "org.example:single-core", version.ref = "core" }
                """);

        String originalBuild = """
                plugins {
                    id 'net.neoforged.moddev'
                }
                dependencies {
                    implementation(libs.single.core)
                }
                """;
        String originalSettings = "rootProject.name = 'SingleNeoForge'";
        String originalProperties = """
                mod_id=singlemod
                mod_name=Single Mod
                mod_version=1.2.3
                mod_group_id=example.single
                mod_license=MIT
                mod_authors=Test Author
                mod_description=A single module test
                minecraft_version=1.21.1
                minecraft_version_range=[1.21.1,1.22)
                """;
        String originalWrapperProperties = "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.8-bin.zip\n";
        Files.writeString(source.resolve("build.gradle"), originalBuild);
        Files.writeString(source.resolve("settings.gradle"), originalSettings);
        Files.writeString(source.resolve("gradle.properties"), originalProperties);
        Files.writeString(source.resolve("gradle/wrapper/gradle-wrapper.properties"), originalWrapperProperties);
        Files.writeString(source.resolve("gradlew"), "original unix wrapper");
        Files.writeString(source.resolve("gradlew.bat"), "original windows wrapper");
        Files.writeString(source.resolve("buildSrc/build.gradle"), "plugins { id 'java' }");
        Files.writeString(source.resolve("buildSrc/src/main/java/example/BuildLogic.java"),
                "package example; final class BuildLogic {}");
        Files.writeString(source.resolve("src/main/java/example/Example.java"),
                "package example; public final class Example {}");
        Files.writeString(source.resolve("src/main/resources/assets/example/config/build.gradle"),
                "resource-build-script=true");
        Files.writeString(source.resolve("src/main/resources/assets/example/config/gradle.properties"),
                "resource-properties=true");
        Files.writeString(source.resolve("src/main/resources/META-INF/neoforge.mods.toml"), """
                modLoader = "javafml"
                loaderVersion = "[21,)"
                license = "${license}"

                [[mods]]
                modId = "${mod_id}"
                version = "${version}"
                displayName = "${mod_name}"
                authors = "${mod_author}"
                description = "${description}"

                [[dependencies.${mod_id}]]
                modId = "minecraft"
                mandatory = true
                versionRange = "${minecraft_version_range}"
                ordering = "NONE"
                side = "BOTH"
                """);

        MigrationProfile base = profile();
        MigrationProfile singleProjectProfile = new MigrationProfile(
                base.id(),
                base.name(),
                base.source(),
                base.target(),
                base.javaSource(),
                base.javaTarget(),
                base.symbolMappings(),
                base.manualGates(),
                base.projectLayout(),
                new ForgeBuildProfile(
                        "8.10",
                        "[6.0,6.2)",
                        "47.4.28",
                        "official",
                        "1.20.1",
                        "[1.20.1,1.21)",
                        "[47,)",
                        "[47,)",
                        "",
                        List.of(new ForgeDependency(
                                "org.example", "single-core", "1.0.0", "implementation", "")),
                        List.of()
                )
        );

        ProjectMigrationService service = new ProjectMigrationService();
        var plan = service.plan(source, singleProjectProfile);
        assertEquals(0, plan.blockerCount());

        Path output = temporaryDirectory.resolve("single-forge-output");
        service.migrate(source, output, singleProjectProfile, false);

        assertTrue(Files.readString(output.resolve("build.gradle")).contains("net.minecraftforge.gradle"));
        assertFalse(Files.readString(output.resolve("build.gradle")).contains("net.neoforged.moddev"));
        assertTrue(Files.readString(output.resolve("settings.gradle")).contains("singlemod-forge-1.20.1"));
        assertTrue(Files.readString(output.resolve("gradle.properties")).contains("forge_version=47.4.28"));
        assertTrue(Files.readString(output.resolve("gradle/wrapper/gradle-wrapper.properties"))
                .contains("gradle-8.10-bin.zip"));
        assertTrue(Files.exists(output.resolve("gradle/wrapper/gradle-wrapper.jar")));
        assertTrue(Files.exists(output.resolve("gradlew.bat")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/build/root/gradle/libs.versions.toml")));
        assertTrue(Files.readString(output.resolve("build.gradle"))
                .contains("org.example:single-core:1.0.0"));
        assertTrue(Files.readString(output.resolve("1N0F-DEPENDENCIES.md"))
                .contains("org.example:single-core:1.0.0"));
        assertEquals("resource-build-script=true", Files.readString(
                output.resolve("src/main/resources/assets/example/config/build.gradle")));
        assertEquals("resource-properties=true", Files.readString(
                output.resolve("src/main/resources/assets/example/config/gradle.properties")));

        assertEquals(originalBuild, Files.readString(
                output.resolve("1N0F-MANUAL-INPUTS/build/root/build.gradle")));
        assertEquals(originalSettings, Files.readString(
                output.resolve("1N0F-MANUAL-INPUTS/build/root/settings.gradle")));
        assertEquals(originalProperties, Files.readString(
                output.resolve("1N0F-MANUAL-INPUTS/build/root/gradle.properties")));
        assertEquals(originalWrapperProperties, Files.readString(
                output.resolve("1N0F-MANUAL-INPUTS/build/root/gradle/wrapper/gradle-wrapper.properties")));
        assertEquals("original windows wrapper", Files.readString(
                output.resolve("1N0F-MANUAL-INPUTS/build/root/gradlew.bat")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/build/root/buildSrc/src/main/java/example/BuildLogic.java")));
        assertFalse(Files.exists(output.resolve("buildSrc/src/main/java/example/BuildLogic.java")));

        assertEquals(originalBuild, Files.readString(source.resolve("build.gradle")));
        assertEquals(originalProperties, Files.readString(source.resolve("gradle.properties")));
        String manifest = Files.readString(output.resolve("1N0F-SOURCE-MANIFEST.md"));
        assertTrue(manifest.contains(
                "build.gradle -> 1N0F-MANUAL-INPUTS/build/root/build.gradle"));
        String report = Files.readString(output.resolve("1N0F-MIGRATION-REPORT.md"));
        assertTrue(report.contains("Original source Gradle files and build logic are preserved"));
    }

    @Test
    void roleBasedPlanUsesCommonAndNeoForgeButIgnoresFabricAndExistingForgeReference() throws Exception {
        Path source = createMixedLoaderProject();

        var plan = new ProjectMigrationService().plan(source, multiModuleProfile());

        assertEquals(2, plan.javaFiles());
        assertEquals(1, plan.candidateFiles());
        assertEquals(1, plan.knownMappings());
        assertTrue(plan.findings().stream().anyMatch(item -> item.code().equals("NEOFORGE_METADATA")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_BUILD_MODEL_REQUIRED")
                        && item.relativePath().equals("common/build.gradle")));
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_BUILD_MODEL_REQUIRED")
                        && item.relativePath().contains("optifine/connected.properties")));
        assertFalse(plan.findings().stream().anyMatch(item -> item.symbol().contains("FabricOnly")));
        assertFalse(plan.findings().stream().anyMatch(item -> item.symbol().contains("ForgeReferenceOnly")));
    }

    @Test
    void roleBasedAssemblyMergesOnlySelectedSourcesAndPreservesManualBuildInputs() throws Exception {
        Path source = createMixedLoaderProject();
        Path output = temporaryDirectory.resolve("assembled");

        new ProjectMigrationService().migrate(source, output, multiModuleProfile(), true);

        assertTrue(Files.exists(output.resolve("src/main/java/example/CommonContent.java")));
        assertTrue(Files.exists(output.resolve("src/main/java/example/NeoForgeAdapter.java")));
        assertTrue(Files.readString(output.resolve("src/main/java/example/NeoForgeAdapter.java"))
                .contains("net.minecraftforge.fml.common.Mod"));
        assertFalse(Files.exists(output.resolve("src/main/java/example/FabricOnly.java")));
        assertFalse(Files.exists(output.resolve("src/main/java/example/ForgeReferenceOnly.java")));
        assertFalse(Files.exists(output.resolve("src/main/java/example/BuildLogic.java")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/build/buildSrc/src/main/java/example/BuildLogic.java")));
        assertTrue(Files.readString(output.resolve("1N0F-SOURCE-MANIFEST.md")).contains("buildSrc [BUILD_LOGIC]"));
        assertTrue(Files.exists(output.resolve("src/main/resources/assets/example/models/block/stone.json")));
        assertTrue(Files.exists(output.resolve("src/main/resources/assets/example/blockstates/generated.json")));
        assertTrue(Files.exists(output.resolve(
                "src/main/resources/assets/example/optifine/connected.properties")));
        assertFalse(Files.exists(output.resolve(
                "src/main/resources/data/example/worldgen/configured_feature/test.json")));
        assertFalse(Files.exists(output.resolve("src/main/resources/subterrous.mixins.json")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/resources/data/example/worldgen/configured_feature/test.json")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/resources/subterrous.mixins.json")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/resources/META-INF/accesstransformer.cfg")));
        String manifest = Files.readString(output.resolve("1N0F-SOURCE-MANIFEST.md"));
        assertTrue(manifest.contains("- Manual resource files: 3"));
        var plan = new ProjectMigrationService().plan(source, multiModuleProfile());
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("RESOURCE_SCHEMA_MIGRATION_REQUIRED")
                        && item.symbol().startsWith("data/")));
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("RESOURCE_NOT_TRANSFORMED")
                        && item.relativePath().contains("/data/")));
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("UNCLASSIFIED_MODULE_SOURCE")
                        && item.relativePath().equals("buildSrc")));
        assertTrue(Files.exists(output.resolve("1N0F-MANUAL-INPUTS/build/common/build.gradle")));
        assertTrue(Files.exists(output.resolve("1N0F-MANUAL-INPUTS/build/neoforge/build.gradle")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/metadata/neoforge/META-INF/neoforge.mods.toml")));
        assertTrue(Files.exists(output.resolve("1N0F-SOURCE-MANIFEST.md")));
        assertTrue(Files.readString(source.resolve("neoforge/src/main/java/example/NeoForgeAdapter.java"))
                .contains("net.neoforged.fml.common.Mod"));
    }

    @Test
    void migratesVerifiedBlockTagDirectoriesAndLeavesItemTagsManual() throws Exception {
        Path source = createMixedLoaderProject();
        Path blockTag = source.resolve(
                "common/src/main/generated/data/example/tags/block/ores.json");
        Path itemTag = source.resolve(
                "common/src/main/resources/data/example/tags/item/optional_items.json");
        Files.createDirectories(blockTag.getParent());
        Files.createDirectories(itemTag.getParent());
        Files.writeString(blockTag, """
                {
                  "replace": false,
                  "values": [
                    "minecraft:stone",
                    "#c:ores",
                    {
                      "id": "optionalmod:optional_block",
                      "required": false
                    }
                  ]
                }
                """);
        Files.writeString(itemTag, """
                {
                  "values": [
                    "example:item"
                  ]
                }
                """);

        ProjectMigrationService service = new ProjectMigrationService();
        MigrationPlan plan = service.plan(source, multiModuleProfile());
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("RESOURCE_SCHEMA_MIGRATION_REQUIRED")
                        && item.relativePath().equals("src/main/generated/data/example/tags/block/ores.json")));
        assertFalse(plan.findings().stream().anyMatch(item ->
                item.code().equals("RESOURCE_NOT_TRANSFORMED")
                        && item.relativePath().equals("common/src/main/generated/data/example/tags/block/ores.json")));
        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("RESOURCE_SCHEMA_MIGRATION_REQUIRED")
                        && item.relativePath().equals("src/main/resources/data/example/tags/item/optional_items.json")));

        Path output = temporaryDirectory.resolve("tag-directory-migration");
        service.migrate(source, output, multiModuleProfile(), true);

        assertTrue(Files.exists(output.resolve("src/main/resources/data/example/tags/blocks/ores.json")));
        assertFalse(Files.exists(output.resolve("src/main/resources/data/example/tags/blocks/optional_items.json")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/resources/data/example/tags/item/optional_items.json")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/resources/data/example/worldgen/configured_feature/test.json")));
    }

    @Test
    void preservesMalformedAndUnsupportedBlockTagFilesAsManualInputs() throws Exception {
        Path source = createMixedLoaderProject();
        Path malformedTag = source.resolve(
                "common/src/main/generated/data/example/tags/block/broken.json");
        Path unsupportedTag = source.resolve(
                "common/src/main/generated/data/example/tags/block/unsupported.json");
        Files.createDirectories(malformedTag.getParent());
        Files.createDirectories(unsupportedTag.getParent());
        Files.writeString(malformedTag, """
                {
                  "values": [
                    {
                      "id": "example:optional_block",
                      "required": "sometimes"
                    }
                  ]
                }
                """);
        Files.writeString(unsupportedTag, """
                {
                  "values": ["example:block"],
                  "remove": ["example:legacy_block"]
                }
                """);

        ProjectMigrationService service = new ProjectMigrationService();
        MigrationPlan plan = service.plan(source, multiModuleProfile());
        List<MigrationFinding> findings = plan.findings().stream()
                .filter(item -> item.code().equals("RESOURCE_SCHEMA_MIGRATION_REQUIRED")
                        && (item.relativePath().equals("src/main/generated/data/example/tags/block/broken.json")
                        || item.relativePath().equals("src/main/generated/data/example/tags/block/unsupported.json")))
                .toList();
        assertEquals(2, findings.size());
        assertTrue(findings.stream().anyMatch(item -> item.message().contains("required")));
        assertTrue(findings.stream().anyMatch(item -> item.message().contains("remove")));

        Path output = temporaryDirectory.resolve("unsupported-tag-inputs");
        service.migrate(source, output, multiModuleProfile(), true);

        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/generated/data/example/tags/block/broken.json")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/resources/common/src/main/generated/data/example/tags/block/unsupported.json")));
        assertFalse(Files.exists(output.resolve("src/main/resources/data/example/tags/blocks/broken.json")));
        assertFalse(Files.exists(output.resolve("src/main/resources/data/example/tags/blocks/unsupported.json")));
    }

    @Test
    void preservesUnsupportedSelectedSourceAndNonResourceFilesInsteadOfDroppingThem() throws Exception {
        Path source = createMixedLoaderProject();
        Path kotlin = source.resolve("common/src/main/kotlin/example/Extra.kt");
        Path config = source.resolve("common/config/subterrous-extra.json");
        Files.createDirectories(kotlin.getParent());
        Files.createDirectories(config.getParent());
        Files.writeString(kotlin, "package example; class Extra");
        Files.writeString(config, "{\"setting\":true}");

        var plan = new ProjectMigrationService().plan(source, multiModuleProfile());

        assertTrue(plan.findings().stream().anyMatch(item -> item.code().equals("KOTLIN_SOURCE_NOT_SUPPORTED")));
        assertTrue(plan.findings().stream().anyMatch(item -> item.code().equals("SOURCE_FILE_PRESERVED_FOR_REVIEW")));

        Path output = temporaryDirectory.resolve("preserved-inputs");
        new ProjectMigrationService().migrate(source, output, multiModuleProfile(), true);

        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/source/common/src/main/kotlin/example/Extra.kt")));
        assertTrue(Files.exists(output.resolve(
                "1N0F-MANUAL-INPUTS/source/common/config/subterrous-extra.json")));
        assertTrue(Files.readString(output.resolve(
                "1N0F-MANUAL-INPUTS/source/common/src/main/kotlin/example/Extra.kt")).contains("class Extra"));
    }

    @Test
    void blocksDifferentFilesThatMergeToTheSameTargetPath() throws Exception {
        Path source = createMixedLoaderProject();
        Path common = source.resolve("common/src/main/java/example/Collision.java");
        Path neo = source.resolve("neoforge/src/main/java/example/Collision.java");
        Files.createDirectories(common.getParent());
        Files.createDirectories(neo.getParent());
        Files.writeString(common, "package example; final class Collision { int value = 1; }");
        Files.writeString(neo, "package example; final class Collision { int value = 2; }");

        var plan = new ProjectMigrationService().plan(source, multiModuleProfile());

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("SOURCE_OUTPUT_COLLISION") && item.relativePath().contains("Collision.java")));
    }

    @Test
    void roleBasedSelectionBlocksUnclassifiedModulesWithSourceCode() throws Exception {
        Path source = createMixedLoaderProject();
        Path unknown = source.resolve("mystery/src/main/java/example/Mystery.java");
        Files.createDirectories(unknown.getParent());
        writeModule(source, "mystery", "plugins { id 'java' }");
        Files.writeString(unknown, "package example; final class Mystery {}");

        var plan = new ProjectMigrationService().plan(source, multiModuleProfile());

        assertTrue(plan.findings().stream().anyMatch(item ->
                item.code().equals("UNCLASSIFIED_MODULE_SOURCE") && item.relativePath().equals("mystery")));
    }

    private Path createMixedLoaderProject() throws Exception {
        Path project = temporaryDirectory.resolve("mixed-subterrous");
        Files.createDirectories(project);
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'net.minecraftforge.gradle' }");
        Files.writeString(project.resolve("settings.gradle"), "rootProject.name = 'ReferenceForge'");
        Files.writeString(project.resolve("gradle.properties"), """
                mod_id=testmod
                mod_name=Test Mod
                mod_version=1.2.3
                mod_group_id=example.subterrous
                mod_license=MIT
                mod_authors=Test Author
                mod_description=A test mod
                """);
        writeModule(project, "buildSrc",
                "plugins { id 'java' }\ndependencies { implementation 'org.example:build-logic-only:1.0' }");
        writeModule(project, "common", """
                plugins { id 'multiloader-common'; id 'net.neoforged.moddev' }
                dependencies {
                    implementation(
                        libs.example.core
                    )
                    api(libs.bundles.example.utilities)
                }
                """);
        Path commonCatalog = project.resolve("common/gradle/libs.versions.toml");
        Files.createDirectories(commonCatalog.getParent());
        Files.writeString(commonCatalog, """
                [versions]
                core = "1.4.0"
                utilities = "3.2.0"

                [libraries]
                example-core = { module = "org.example:core", version.ref = "core" }
                example-logging = { group = "org.example", name = "logging", version = { strictly = "2.3.1" } }
                example-utils = { module = "org.example:utils", version.ref = "utilities" }

                [bundles]
                example-utilities = ["example-logging", "example-utils"]
                """);
        writeModule(project, "neoforge", "plugins { id 'multiloader-loader'; id 'net.neoforged.moddev' }");
        writeModule(project, "fabric", "plugins { id 'multiloader-loader'; id 'fabric-loom' }");

        Path commonJava = project.resolve("common/src/main/java/example/CommonContent.java");
        Path neoJava = project.resolve("neoforge/src/main/java/example/NeoForgeAdapter.java");
        Path fabricJava = project.resolve("fabric/src/main/java/example/FabricOnly.java");
        Path referenceJava = project.resolve("src/main/java/example/ForgeReferenceOnly.java");
        Path buildLogicJava = project.resolve("buildSrc/src/main/java/example/BuildLogic.java");
        Files.createDirectories(commonJava.getParent());
        Files.createDirectories(neoJava.getParent());
        Files.createDirectories(fabricJava.getParent());
        Files.createDirectories(referenceJava.getParent());
        Files.createDirectories(buildLogicJava.getParent());
        Files.writeString(buildLogicJava, "package example; final class BuildLogic {}");
        Files.writeString(commonJava, "package example; final class CommonContent {}");
        Files.writeString(neoJava,
                "package example; import net.neoforged.fml.common.Mod; @Mod(\"test\") final class NeoForgeAdapter {}");
        Files.writeString(fabricJava,
                "package example; import net.neoforged.fabric.Unsupported; final class FabricOnly {}");
        Files.writeString(referenceJava,
                "package example; import net.neoforged.reference.Unsupported; final class ForgeReferenceOnly {}");

        Path resource = project.resolve("common/src/main/resources/assets/example/models/block/stone.json");
        Path generated = project.resolve("common/src/main/generated/assets/example/blockstates/generated.json");
        Path optifineProperties = project.resolve(
                "common/src/main/resources/assets/example/optifine/connected.properties");
        Files.createDirectories(resource.getParent());
        Files.createDirectories(generated.getParent());
        Files.createDirectories(optifineProperties.getParent());
        Files.writeString(resource, "{\"parent\":\"block/cube_all\"}");
        Files.writeString(generated, "{\"variants\":{}}");
        Files.writeString(optifineProperties, "matchBlocks=example:stone");
        Path dataResource = project.resolve("common/src/main/resources/data/example/worldgen/configured_feature/test.json");
        Files.createDirectories(dataResource.getParent());
        Files.writeString(dataResource, "{\"type\":\"example:ore\"}");
        Path mixinConfig = project.resolve("common/src/main/resources/subterrous.mixins.json");
        Files.writeString(mixinConfig, "{\"required\":true}");
        Path accessTransformer = project.resolve("common/src/main/resources/META-INF/accesstransformer.cfg");
        Files.createDirectories(accessTransformer.getParent());
        Files.writeString(accessTransformer, "public net.minecraft.Example");

        Path metadata = project.resolve("neoforge/src/main/resources/META-INF/neoforge.mods.toml");
        Files.createDirectories(metadata.getParent());
        Files.writeString(metadata, """
                modLoader = "javafml"
                loaderVersion = "[21,)"
                license = "${license}"

                [[mods]]
                modId = "${mod_id}"
                version = "${version}"
                displayName = "${mod_name}"
                authors = "${mod_author}"
                description = "${description}"

                [[dependencies.testmod]]
                modId = "neoforge"
                mandatory = true
                versionRange = "[21,)"
                ordering = "NONE"
                side = "BOTH"

                [[dependencies.testmod]]
                modId = "minecraft"
                mandatory = true
                versionRange = "[1.21.1,1.22)"
                ordering = "NONE"
                side = "BOTH"

                [[dependencies.testmod]]
                modId = "source-addon"
                mandatory = true
                versionRange = "[1,)"
                ordering = "NONE"
                side = "BOTH"
                """);
        return project;
    }

    private static void writeModule(Path project, String name, String buildScript) throws Exception {
        Path module = project.resolve(name);
        Files.createDirectories(module);
        Files.writeString(module.resolve("build.gradle"), buildScript);
    }

    @Test
    void migratesCustomDataComponentRegistrationAndUsageAcrossJavaFiles() throws Exception {
        Path source = temporaryDirectory.resolve("component-link-project");
        Files.createDirectories(source.resolve("src/main/java/example/content"));
        Files.createDirectories(source.resolve("src/main/java/example/items"));
        String originalRegistration = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.neoforged.neoforge.registries.DeferredRegister;
                public final class ModComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    public static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT));
                }
                """;
        String originalReader = """
                package example.items;
                import example.content.ModComponents;
                import net.minecraft.world.item.ItemStack;
                final class EnergyReader {
                    void read(ItemStack stack) {
                        stack.get(ModComponents.ENERGY);
                    }
                }
                """;
        Path registrationPath = source.resolve("src/main/java/example/content/ModComponents.java");
        Path readerPath = source.resolve("src/main/java/example/items/EnergyReader.java");
        Files.writeString(registrationPath, originalRegistration);
        Files.writeString(readerPath, originalReader);

        ProjectMigrationService service = new ProjectMigrationService();
        MigrationPlan plan = service.plan(source, profile());

        assertFalse(plan.findings().stream().anyMatch(finding ->
                finding.code().equals("DATA_COMPONENT_PROJECT_LINKED")));
        assertEquals(0, plan.blockerCount());

        Path output = temporaryDirectory.resolve("component-link-output");
        var result = service.migrate(source, output, profile(), false);
        String transformedRegistration = Files.readString(
                output.resolve("src/main/java/example/content/ModComponents.java"));
        String transformedReader = Files.readString(
                output.resolve("src/main/java/example/items/EnergyReader.java"));

        assertTrue(transformedRegistration.contains("oneof.generated.DataComponentNbt.Key<Integer>"));
        assertFalse(transformedRegistration.contains("registerComponentType"));
        assertTrue(transformedReader.contains(
                "oneof.generated.DataComponentNbt.get(stack, ModComponents.ENERGY)"));
        assertTrue(Files.exists(output.resolve(DataComponentNbtSupport.OUTPUT_PATH)));
        assertEquals(originalRegistration, Files.readString(registrationPath));
        assertEquals(originalReader, Files.readString(readerPath));
        assertTrue(result.transformations().stream().anyMatch(item ->
                item.relativePath().endsWith("ModComponents.java")));
        assertTrue(result.transformations().stream().anyMatch(item ->
                item.relativePath().endsWith("EnergyReader.java")));
        assertTrue(result.transformations().stream().anyMatch(item ->
                item.relativePath().equals(DataComponentNbtSupport.OUTPUT_PATH)));
    }

    @Test
    void planFindsKnownMappingAndStrictMigrationPreservesSource() throws Exception {
        Path source = temporaryDirectory.resolve("source");
        Path javaFile = source.resolve("src/main/java/example/Example.java");
        Files.createDirectories(javaFile.getParent());
        String original = """
                package example;
                import net.neoforged.fml.common.Mod;
                @Mod("example")
                public final class Example {
                }
                """;
        Files.writeString(javaFile, original);

        ProjectMigrationService service = new ProjectMigrationService();
        var plan = service.plan(source, profile());

        assertEquals(1, plan.candidateFiles());
        assertEquals(1, plan.knownMappings());
        assertEquals(0, plan.blockerCount());
        assertTrue(plan.findings().stream().anyMatch(finding ->
                finding.code().equals("ADAPTIVE_MODEL_TRAINING")));
        assertTrue(plan.findings().stream().anyMatch(finding ->
                finding.code().equals("ADAPTIVE_CPU_BUDGET")));

        Path output = temporaryDirectory.resolve("ported");
        var result = service.migrate(source, output, profile(), false);
        String transformed = Files.readString(output.resolve("src/main/java/example/Example.java"));

        assertTrue(transformed.contains("net.minecraftforge.fml.common.Mod"));
        assertEquals(original, Files.readString(javaFile));
        assertEquals(1, result.transformations().size());
        assertTrue(Files.exists(output.resolve("1N0F-MIGRATION-REPORT.md")));
    }

    @Test
    void strictModeBlocksJavaSyntaxThatTargetRuntimeCannotCompile() throws Exception {
        Path source = temporaryDirectory.resolve("java21-source");
        Path javaFile = source.resolve("src/main/java/example/PatternSwitch.java");
        Files.createDirectories(javaFile.getParent());
        Files.writeString(javaFile, """
                package example;
                final class PatternSwitch {
                    static String describe(Object value) {
                        return switch (value) {
                            case String text -> text;
                            default -> "other";
                        };
                    }
                }
                """);

        ProjectMigrationService service = new ProjectMigrationService();
        var plan = service.plan(source, profile());

        var finding = plan.findings().stream()
                .filter(item -> item.code().equals("JAVA_TARGET_LANGUAGE_LEVEL"))
                .findFirst()
                .orElseThrow();
        assertEquals(MigrationFinding.Severity.BLOCKER, finding.severity());
        assertTrue(finding.relativePath().endsWith("PatternSwitch.java"));
        assertTrue(finding.message().contains("Line "));

        Path output = temporaryDirectory.resolve("java21-output");
        assertThrows(MigrationBlockedException.class, () ->
                service.migrate(source, output, profile(), false));
        assertFalse(Files.exists(output));
    }

    @Test
    void strictModeBlocksUnknownNeoForgeImports() throws Exception {
        Path source = temporaryDirectory.resolve("blocked-source");
        Path javaFile = source.resolve("src/main/java/example/Unsupported.java");
        Files.createDirectories(javaFile.getParent());
        Files.writeString(javaFile, """
                package example;
                import net.neoforged.neoforge.client.ClientHooks;
                public final class Unsupported {}
                """);

        ProjectMigrationService service = new ProjectMigrationService();
        var plan = service.plan(source, profile());

        assertEquals(1, plan.blockerCount());
        assertThrows(MigrationBlockedException.class, () ->
                service.migrate(source, temporaryDirectory.resolve("blocked-output"), profile(), false));
        assertFalse(Files.exists(temporaryDirectory.resolve("blocked-output")));
    }

    @Test
    void configuredManualGateBlocksStrictMode() throws Exception {
        Path source = temporaryDirectory.resolve("gate-source");
        Path javaFile = source.resolve("src/main/java/example/Components.java");
        Files.createDirectories(javaFile.getParent());
        Files.writeString(javaFile, """
                package example;
                class Components {
                    DataComponentType<?> value;
                }
                """);

        var plan = new ProjectMigrationService().plan(source, profile());

        assertEquals(1, plan.blockerCount());
        assertTrue(plan.findings().getFirst().code().equals("MANUAL_GATE"));
    }
}
