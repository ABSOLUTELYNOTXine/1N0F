package dev.oneof.studio;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.UIManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
