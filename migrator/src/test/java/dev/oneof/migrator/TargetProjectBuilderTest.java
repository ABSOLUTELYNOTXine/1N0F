package dev.oneof.migrator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetProjectBuilderTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void buildsAndVerifiesTheTargetModJar() throws Exception {
        Path project = createTargetProject();
        Path javaHome = Files.createDirectory(temporaryDirectory.resolve("jdk-17-success"));
        TargetProjectBuilder builder = new TargetProjectBuilder(
                version -> Optional.of(new TargetProjectBuilder.JavaRuntime(javaHome, "17.0.15")),
                (target, selectedJava, log, timeout) -> {
                    assertEquals(project, target);
                    assertEquals(javaHome, selectedJava);
                    assertEquals(Duration.ofMinutes(2), timeout);
                    Files.writeString(log, "BUILD SUCCESSFUL", StandardCharsets.UTF_8);
                    Path libs = Files.createDirectories(target.resolve("build/libs"));
                    writeModJar(libs.resolve("example-forge-1.20.1.jar"));
                    return new TargetProjectBuilder.BuildExecution(0, false);
                },
                Duration.ofMinutes(2)
        );

        TargetBuildResult result = builder.build(project, 17);

        assertTrue(result.built());
        assertEquals(project.resolve("build/libs/example-forge-1.20.1.jar"), result.jarFile());
        assertTrue(Files.isRegularFile(result.buildLog()));
        assertTrue(Files.readString(project.resolve("1N0F-BUILD-REPORT.md")).contains("BUILT"));
        assertTrue(Files.readString(project.resolve("1N0F-BUILD-REPORT.md")).contains("META-INF/mods.toml"));
    }

    @Test
    void reportsMissingTargetJdkWithoutStartingGradle() throws Exception {
        Path project = createTargetProject();
        TargetProjectBuilder builder = new TargetProjectBuilder(
                version -> Optional.empty(),
                (target, javaHome, log, timeout) -> {
                    throw new AssertionError("Gradle must not run without the target JDK.");
                },
                Duration.ofSeconds(10)
        );

        TargetBuildResult result = builder.build(project, 17);

        assertFalse(result.built());
        assertTrue(result.message().contains("JDK 17 installation was not found"));
        assertTrue(Files.isRegularFile(result.buildLog()));
        assertTrue(Files.readString(project.resolve("1N0F-BUILD-REPORT.md")).contains("FAILED"));
    }

    @Test
    void retainsGradleLogWhenTargetCompilationFails() throws Exception {
        Path project = createTargetProject();
        Path javaHome = Files.createDirectory(temporaryDirectory.resolve("jdk-17-failure"));
        TargetProjectBuilder builder = new TargetProjectBuilder(
                version -> Optional.of(new TargetProjectBuilder.JavaRuntime(javaHome, "17.0.15")),
                (target, selectedJava, log, timeout) -> {
                    Files.writeString(log, "error: incompatible Minecraft API", StandardCharsets.UTF_8);
                    return new TargetProjectBuilder.BuildExecution(1, false);
                },
                Duration.ofSeconds(10)
        );

        TargetBuildResult result = builder.build(project, 17);

        assertFalse(result.built());
        assertTrue(Files.readString(result.buildLog()).contains("incompatible Minecraft API"));
        assertFalse(Files.exists(project.resolve("build/libs")));
        assertTrue(Files.readString(project.resolve("1N0F-BUILD-REPORT.md")).contains("exit code 1"));
    }

    @Test
    void rejectsArchivesThatAreNotMinecraftModJars() throws Exception {
        Path project = createTargetProject();
        Path javaHome = Files.createDirectory(temporaryDirectory.resolve("jdk-17-invalid"));
        TargetProjectBuilder builder = new TargetProjectBuilder(
                version -> Optional.of(new TargetProjectBuilder.JavaRuntime(javaHome, "17.0.15")),
                (target, selectedJava, log, timeout) -> {
                    Files.writeString(log, "BUILD SUCCESSFUL", StandardCharsets.UTF_8);
                    Path libs = Files.createDirectories(target.resolve("build/libs"));
                    try (ZipOutputStream archive = new ZipOutputStream(Files.newOutputStream(libs.resolve("not-mod.jar")))) {
                        archive.putNextEntry(new ZipEntry("plain.txt"));
                        archive.write("not a mod".getBytes(StandardCharsets.UTF_8));
                        archive.closeEntry();
                    }
                    return new TargetProjectBuilder.BuildExecution(0, false);
                },
                Duration.ofSeconds(10)
        );

        TargetBuildResult result = builder.build(project, 17);

        assertFalse(result.built());
        assertTrue(result.message().contains("expected exactly one mod JAR"));
        assertTrue(Files.readString(project.resolve("1N0F-BUILD-REPORT.md")).contains("FAILED"));
    }

    private Path createTargetProject() throws IOException {
        Path project = Files.createDirectory(temporaryDirectory.resolve("target-" + System.nanoTime()));
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'java' }");
        Files.writeString(project.resolve("gradlew"), "gradle");
        Files.writeString(project.resolve("gradlew.bat"), "gradle");
        return project;
    }

    private static void writeModJar(Path path) throws IOException {
        try (ZipOutputStream archive = new ZipOutputStream(Files.newOutputStream(path))) {
            archive.putNextEntry(new ZipEntry("META-INF/mods.toml"));
            archive.write("modLoader=\"javafml\"".getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
            archive.putNextEntry(new ZipEntry("example/ExampleMod.class"));
            archive.write(new byte[]{0, 1, 2});
            archive.closeEntry();
        }
    }
}
