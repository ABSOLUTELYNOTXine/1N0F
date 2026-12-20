package dev.oneof.studio;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.UIManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudioWorkflowTest {
    @Test
    void outputFolderUsesProjectNameBesideSource(@TempDir Path temporaryDirectory) throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("ExampleMod"));

        assertEquals(
                temporaryDirectory.resolve("ExampleMod-forge-copy"),
                StudioApplication.nextOutputPath(project)
        );
    }

    @Test
    void outputFolderNeverReusesAnExistingCopy(@TempDir Path temporaryDirectory) throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("ExampleMod"));
        Files.createDirectory(temporaryDirectory.resolve("ExampleMod-forge-copy"));
        Files.createDirectory(temporaryDirectory.resolve("ExampleMod-forge-copy-2"));

        assertEquals(
                temporaryDirectory.resolve("ExampleMod-forge-copy-3"),
                StudioApplication.nextOutputPath(project)
        );
    }

    @Test
    void projectMustContainAGradleBuild(@TempDir Path temporaryDirectory) throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("NotAMod"));
        Files.writeString(project.resolve("notes.txt"), "A random folder.");

        IOException failure = assertThrows(
                IOException.class,
                () -> StudioApplication.validateNeoForgeProject(project)
        );

        assertTrue(failure.getMessage().contains("Gradle build file"));
    }

    @Test
    void projectMustContainRecognizableNeoForgeSource(@TempDir Path temporaryDirectory) throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("ForgeOrJavaProject"));
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'java' }");
        Files.createDirectories(project.resolve("src/main/resources/META-INF"));
        Files.writeString(project.resolve("src/main/resources/META-INF/mods.toml"), "modLoader=\"javafml\"");

        IOException failure = assertThrows(
                IOException.class,
                () -> StudioApplication.validateNeoForgeProject(project)
        );

        assertTrue(failure.getMessage().contains("NeoForge projects"));
    }

    @Test
    void acceptsNeoForgeMarkerInAJavaSourceFile(@TempDir Path temporaryDirectory) throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("ExampleMod"));
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'java' }");
        Path source = project.resolve("src/main/java/example/ExampleMod.java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "import net.neoforged.fml.common.Mod;");

        assertDoesNotThrow(() -> StudioApplication.validateNeoForgeProject(project));
    }

    @Test
    void acceptsNeoForgeVersionCatalogForMultiModuleProject(@TempDir Path temporaryDirectory) throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("MultiModuleMod"));
        Files.writeString(project.resolve("settings.gradle"), "include 'mod'");
        Path module = Files.createDirectories(project.resolve("mod"));
        Files.writeString(module.resolve("build.gradle.kts"), "plugins { alias(libs.plugins.moddev) }");
        Path catalog = Files.createDirectories(project.resolve("gradle"));
        Files.writeString(catalog.resolve("libs.versions.toml"),
                "[plugins]\nmoddev = { id = \"net.neoforged.moddev\", version = \"2.0.0\" }");

        assertDoesNotThrow(() -> StudioApplication.validateNeoForgeProject(project));
    }

    @Test
    void onlyButtonsKeepRoundedCorners() {
        FlatMacDarkLaf.setup();
        StudioApplication.configureTheme();

        assertEquals(0, UIManager.getInt("Component.arc"));
        assertEquals(0, UIManager.getInt("TextComponent.arc"));
        assertEquals(0, UIManager.getInt("ProgressBar.arc"));
        assertEquals(0, UIManager.getInt("ScrollBar.thumbArc"));
        assertEquals(12, UIManager.getInt("Button.arc"));
    }
}
