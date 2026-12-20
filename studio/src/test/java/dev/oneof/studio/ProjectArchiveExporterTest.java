package dev.oneof.studio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProjectArchiveExporterTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void exportsProjectFilesAndReportUnderOneRootFolder() throws IOException {
        Path source = Files.createDirectory(temporaryDirectory.resolve("example-forge-copy"));
        Path javaFile = Files.createDirectories(source.resolve("src/main/java/example"))
                .resolve("ExampleMod.java");
        Files.writeString(javaFile, "package example; class ExampleMod {}");
        Files.writeString(source.resolve("build.gradle"), "plugins {}");
        Files.writeString(source.resolve("1N0F-MIGRATION-REPORT.md"), "# Migration report");
        Files.createDirectories(source.resolve("src/empty"));

        Path archive = temporaryDirectory.resolve("example-forge-copy.zip");
        ProjectArchiveExporter.export(source, archive, false);

        try (ZipFile zip = new ZipFile(archive.toFile())) {
            assertNotNull(zip.getEntry("example-forge-copy/"));
            assertNotNull(zip.getEntry("example-forge-copy/build.gradle"));
            assertNotNull(zip.getEntry("example-forge-copy/src/main/java/example/ExampleMod.java"));
            assertNotNull(zip.getEntry("example-forge-copy/1N0F-MIGRATION-REPORT.md"));
            assertNotNull(zip.getEntry("example-forge-copy/src/empty/"));
        }
        assertEquals("package example; class ExampleMod {}", Files.readString(javaFile));
    }

    @Test
    void neverWritesArchiveIntoTheProjectBeingExported() throws IOException {
        Path source = Files.createDirectory(temporaryDirectory.resolve("project"));
        Files.writeString(source.resolve("build.gradle"), "plugins {}");

        assertThrows(IOException.class, () ->
                ProjectArchiveExporter.export(source, source.resolve("inside.zip"), false));
        assertEquals("plugins {}", Files.readString(source.resolve("build.gradle")));
    }

    @Test
    void refusesExistingArchivesUnlessReplacementWasConfirmed() throws IOException {
        Path source = Files.createDirectory(temporaryDirectory.resolve("project"));
        Files.writeString(source.resolve("build.gradle"), "plugins {}");
        Path archive = temporaryDirectory.resolve("project.zip");
        Files.writeString(archive, "keep this");

        assertThrows(FileAlreadyExistsException.class, () ->
                ProjectArchiveExporter.export(source, archive, false));
        assertEquals("keep this", Files.readString(archive));

        ProjectArchiveExporter.export(source, archive, true);
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            assertNotNull(zip.getEntry("project/build.gradle"));
        }
    }
}
