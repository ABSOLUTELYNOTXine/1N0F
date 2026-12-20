package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.ManualGate;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.MigrationFinding;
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
                new EnvironmentDescriptor("1.21.1", "NeoForge"),
                new EnvironmentDescriptor("1.20.1", "Forge"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "Test import mapping"
                )),
                List.of(new ManualGate(
                        "data-components",
                        "Data Components",
                        "BLOCKED",
                        List.of("DataComponentType"),
                        "Requires manual semantic migration."
                ))
        );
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
