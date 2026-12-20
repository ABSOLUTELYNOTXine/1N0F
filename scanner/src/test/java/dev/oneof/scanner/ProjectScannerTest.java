package dev.oneof.scanner;

import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.core.model.ModuleRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectScannerTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void inventoriesFilesAndFindsModulesAndSourceSets() throws Exception {
        Path project = temporaryDirectory.resolve("sample");
        Path source = project.resolve("common/src/main/java/example/Example.java");
        Path resource = project.resolve("common/src/main/resources/data/example/test.json");
        Files.createDirectories(source.getParent());
        Files.createDirectories(resource.getParent());
        Files.writeString(project.resolve("settings.gradle"), "include 'common'");
        Files.writeString(project.resolve("common/build.gradle"), "plugins { id 'java' }");
        Files.writeString(source, "package example; public class Example {}");
        Files.writeString(resource, "{\"ok\":true}");
        Files.writeString(project.resolve("notes.unknown"), "keep me");
        Files.createDirectories(project.resolve("common/build/generated"));
        Files.writeString(project.resolve("common/build/generated/ignored.java"), "ignored");

        ProjectSnapshot snapshot = new ProjectScanner().scan(project);

        assertEquals(5, snapshot.files().size());
        assertEquals(1, snapshot.javaFileCount());
        assertTrue(snapshot.files().stream().anyMatch(file -> file.kind() == FileKind.OTHER));
        assertTrue(snapshot.modules().stream().anyMatch(module -> module.name().equals("common")));
        assertTrue(snapshot.modules().stream().anyMatch(module -> module.sourceRoots().contains("common/src/main/java")));
        assertFalse(snapshot.files().stream().anyMatch(file -> file.relativePath().contains("generated")));
    }

    @Test
    void detectsLoaderRolesFromGradlePluginIdsAndDoesNotGuessFromFolderNames() throws Exception {
        Path project = temporaryDirectory.resolve("mixed-loader");
        writeModule(project, "common",
                "plugins { id 'multiloader-common'; id 'net.neoforged.moddev' }");
        writeModule(project, "neoforge",
                "plugins { id 'multiloader-loader'; id 'net.neoforged.moddev' }");
        writeModule(project, "fabric",
                "plugins { id 'multiloader-loader'; id 'fabric-loom' }");
        writeModule(project, "forge-target",
                "plugins { id 'net.minecraftforge.gradle' }");
        writeModule(project, "looks-like-fabric",
                "plugins { id 'java' }");

        ProjectSnapshot snapshot = new ProjectScanner().scan(project);

        assertEquals(ModuleRole.COMMON, roleOf(snapshot, "common"));
        assertEquals(ModuleRole.NEOFORGE, roleOf(snapshot, "neoforge"));
        assertEquals(ModuleRole.FABRIC, roleOf(snapshot, "fabric"));
        assertEquals(ModuleRole.FORGE, roleOf(snapshot, "forge-target"));
        assertEquals(ModuleRole.UNKNOWN, roleOf(snapshot, "looks-like-fabric"));
    }

    private static void writeModule(Path project, String name, String buildScript) throws Exception {
        Path module = project.resolve(name);
        Path javaFile = module.resolve("src/main/java/example/" + name.replace('-', '_') + ".java");
        Files.createDirectories(javaFile.getParent());
        Files.writeString(module.resolve("build.gradle"), buildScript);
        Files.writeString(javaFile, "package example; final class " + name.replace('-', '_') + " {}");
    }

    private static ModuleRole roleOf(ProjectSnapshot snapshot, String root) {
        return snapshot.modules().stream()
                .filter(module -> module.relativeRoot().equals(root))
                .findFirst()
                .orElseThrow()
                .role();
    }

    @Test
    void classifiesGradleBuildSrcAsBuildLogicInsteadOfAnUnknownModModule() throws Exception {
        Path project = temporaryDirectory.resolve("build-logic-project");
        Files.createDirectories(project);
        Files.writeString(project.resolve("settings.gradle"), "rootProject.name = 'BuildLogicProject'");
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'net.minecraftforge.gradle' }");
        writeModule(project, "buildSrc", "plugins { id 'java' }");

        ProjectSnapshot snapshot = new ProjectScanner().scan(project);

        assertEquals(ModuleRole.FORGE, roleOf(snapshot, "."));
        assertEquals(ModuleRole.BUILD_LOGIC, roleOf(snapshot, "buildSrc"));
    }

    @Test
    void resolvesLoaderRoleFromGradleVersionCatalogPluginAlias() throws Exception {
        Path project = temporaryDirectory.resolve("catalog-project");
        Path catalog = project.resolve("gradle/libs.versions.toml");
        Files.createDirectories(catalog.getParent());
        Files.writeString(catalog, """
                [plugins]
                moddev = { id = "net.neoforged.moddev", version = "2.0.0" }
                fabric-loom = { id = "fabric-loom", version = "1.8.0" }
                """);

        Path neoModule = project.resolve("neoforge");
        Path neoJava = neoModule.resolve("src/main/java/example/NeoMod.java");
        Files.createDirectories(neoJava.getParent());
        Files.writeString(neoModule.resolve("build.gradle.kts"), """
                plugins {
                    alias(libs.plugins.moddev)
                }
                """);
        Files.writeString(neoJava, "package example; final class NeoMod {}");

        Path unusedModule = project.resolve("java-only");
        Path javaFile = unusedModule.resolve("src/main/java/example/PlainJava.java");
        Files.createDirectories(javaFile.getParent());
        Files.writeString(unusedModule.resolve("build.gradle.kts"), """
                plugins {
                    id("java")
                }
                """);
        Files.writeString(javaFile, "package example; final class PlainJava {}");

        ProjectSnapshot snapshot = new ProjectScanner().scan(project);

        assertEquals(ModuleRole.NEOFORGE, roleOf(snapshot, "neoforge"));
        assertEquals(ModuleRole.UNKNOWN, roleOf(snapshot, "java-only"));
    }

    @Test
    void representsTheRootGradleModuleWithDotAndTheProjectFolderName() throws Exception {
        Path project = temporaryDirectory.resolve("root-forge");
        Path javaFile = project.resolve("src/main/java/example/Root.java");
        Files.createDirectories(javaFile.getParent());
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'net.minecraftforge.gradle' }");
        Files.writeString(javaFile, "package example; final class Root {}");

        ProjectSnapshot snapshot = new ProjectScanner().scan(project);

        var rootModule = snapshot.modules().stream()
                .filter(module -> module.relativeRoot().equals("."))
                .findFirst()
                .orElseThrow();
        assertEquals("root-forge", rootModule.name());
        assertEquals(ModuleRole.FORGE, rootModule.role());
    }

    @Test
    void classifiesGradlePropertiesSeparatelyFromResourcePropertiesFiles() throws Exception {
        Path project = temporaryDirectory.resolve("property-classification");
        Path gradleFile = project.resolve("build.gradle");
        Path gradleProperties = project.resolve("gradle.properties");
        Path resourceProperties = project.resolve(
                "src/main/resources/assets/example/optifine/connected.properties");
        Path resourceNamedGradleProperties = project.resolve(
                "src/main/resources/assets/example/config/gradle.properties");
        Files.createDirectories(resourceProperties.getParent());
        Files.createDirectories(resourceNamedGradleProperties.getParent());
        Files.writeString(gradleFile, "plugins { id 'java' }");
        Files.writeString(gradleProperties, "org.gradle.jvmargs=-Xmx2G");
        Files.writeString(resourceProperties, "matchBlocks=example:stone");
        Files.writeString(resourceNamedGradleProperties, "resource=true");

        ProjectSnapshot snapshot = new ProjectScanner().scan(project);

        assertEquals(FileKind.GRADLE, kindOf(snapshot, "gradle.properties"));
        assertEquals(FileKind.RESOURCE, kindOf(
                snapshot, "src/main/resources/assets/example/optifine/connected.properties"));
        assertEquals(FileKind.RESOURCE, kindOf(
                snapshot, "src/main/resources/assets/example/config/gradle.properties"));
        var module = snapshot.modules().stream()
                .filter(value -> value.relativeRoot().equals("."))
                .findFirst()
                .orElseThrow();
        assertTrue(module.buildFiles().contains("build.gradle"));
        assertFalse(module.buildFiles().contains(
                "src/main/resources/assets/example/optifine/connected.properties"));
    }

    private static FileKind kindOf(ProjectSnapshot snapshot, String relativePath) {
        return snapshot.files().stream()
                .filter(file -> file.relativePath().equals(relativePath))
                .findFirst()
                .orElseThrow()
                .kind();
    }

    @Test
    void hashesFilesDeterministically() throws Exception {
        Path project = temporaryDirectory.resolve("hash-project");
        Files.createDirectories(project);
        Files.writeString(project.resolve("data.txt"), "1N0F");

        ProjectSnapshot first = new ProjectScanner().scan(project);
        ProjectSnapshot second = new ProjectScanner().scan(project);

        assertEquals(first.files().getFirst().sha256(), second.files().getFirst().sha256());
        assertEquals(64, first.files().getFirst().sha256().length());
    }
}
