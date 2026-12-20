package dev.oneof.migrator;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.MigrationResult;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.core.model.TransformationRecord;
import dev.oneof.scanner.ProjectScanner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

public final class ProjectMigrationService {
    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of(
            ".git", ".gradle", ".idea", ".vscode", "build", "out", "target",
            "bin", "node_modules", "run", "logs", "cache"
    );

    private final ProjectScanner scanner;
    private final JavaAstTransformer transformer;

    public ProjectMigrationService() {
        this(new ProjectScanner(), new JavaAstTransformer());
    }

    public ProjectMigrationService(ProjectScanner scanner, JavaAstTransformer transformer) {
        this.scanner = scanner;
        this.transformer = transformer;
    }

    public MigrationPlan plan(Path source, MigrationProfile profile) throws IOException {
        return plan(scanner.scan(source), profile);
    }

    public MigrationPlan plan(ProjectSnapshot snapshot, MigrationProfile profile) throws IOException {
        List<MigrationFinding> findings = new ArrayList<>();
        int candidateFiles = 0;
        int knownMappings = 0;

        for (ProjectFile file : snapshot.files()) {
            Path filePath = snapshot.root().resolve(file.relativePath());
            if (file.kind() == FileKind.JAVA) {
                String source = Files.readString(filePath, StandardCharsets.UTF_8);
                JavaAstTransformer.TransformResult result = transformer.transform(source, profile);
                if (!result.parseErrors().isEmpty()) {
                    result.parseErrors().forEach(error -> findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "JAVA_PARSE_ERROR",
                            error,
                            file.relativePath(),
                            ""
                    )));
                }
                if (result.parseErrors().isEmpty()) {
                    transformer.targetLanguageLevelErrors(source, profile.javaTarget()).forEach(error ->
                            findings.add(new MigrationFinding(
                                    MigrationFinding.Severity.BLOCKER,
                                    "JAVA_TARGET_LANGUAGE_LEVEL",
                                    "Source syntax is not supported by target Java " + profile.javaTarget() + ": " + error,
                                    file.relativePath(),
                                    profile.javaSource() + " -> " + profile.javaTarget()
                            )));
                }
                if (!result.unresolvedImports().isEmpty()) {
                    result.unresolvedImports().forEach(symbol -> findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "UNKNOWN_SOURCE_IMPORT",
                            "No exact rule exists for this source-loader import.",
                            file.relativePath(),
                            symbol
                    )));
                }
                if (!result.gateMatches().isEmpty()) {
                    result.gateMatches().forEach(match -> findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "MANUAL_GATE",
                            match,
                            file.relativePath(),
                            ""
                    )));
                }
                if (result.changed()) {
                    candidateFiles++;
                    knownMappings += result.appliedMappings().size();
                }
            } else if (file.kind() == FileKind.KOTLIN) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.WARNING,
                        "KOTLIN_NOT_TRANSFORMED",
                        "Kotlin source is inventoried but has no AST transformation provider in this release.",
                        file.relativePath(),
                        ""
                ));
            } else if (file.kind() == FileKind.JSON || file.kind() == FileKind.MIXIN_CONFIG
                    || file.kind() == FileKind.NBT || file.kind() == FileKind.ACCESS_TRANSFORMER) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.WARNING,
                        "RESOURCE_NOT_TRANSFORMED",
                        "This resource is inventoried and copied unchanged; schema/signature compatibility needs a dedicated validator.",
                        file.relativePath(),
                        ""
                ));
            } else if (file.kind() == FileKind.TOML && file.relativePath().toLowerCase().contains("neoforge.mods.toml")) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.BLOCKER,
                        "NEOFORGE_METADATA",
                        "NeoForge mod metadata requires a dedicated target metadata rule.",
                        file.relativePath(),
                        "neoforge.mods.toml"
                ));
            } else if (file.kind() == FileKind.GRADLE) {
                String content = Files.readString(filePath, StandardCharsets.UTF_8);
                if (content.contains("net.neoforged.moddev") || content.contains("net.neoforged.gradle")
                        || content.contains("net.neoforged:neoforge")) {
                    findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "NEOFORGE_GRADLE_PLUGIN",
                            "NeoForge Gradle plugin configuration requires a target Forge build-model transformation.",
                            file.relativePath(),
                            "net.neoforged"
                    ));
                } else if (file.relativePath().endsWith("build.gradle")
                        || file.relativePath().endsWith("build.gradle.kts")) {
                    findings.add(new MigrationFinding(
                            MigrationFinding.Severity.WARNING,
                            "BUILD_CONFIGURATION_NOT_TRANSFORMED",
                            "Build configuration is inventoried but is not rewritten by this profile release.",
                            file.relativePath(),
                            ""
                    ));
                }
            }
        }

        findings.sort(Comparator
                .comparing((MigrationFinding finding) -> -finding.severity().ordinal())
                .thenComparing(MigrationFinding::relativePath)
                .thenComparing(MigrationFinding::code));

        return new MigrationPlan(
                profile.id(),
                profile.name(),
                snapshot.files().size(),
                Math.toIntExact(snapshot.javaFileCount()),
                candidateFiles,
                knownMappings,
                findings
        );
    }

    public MigrationResult migrate(
            Path source,
            Path requestedOutput,
            MigrationProfile profile,
            boolean allowManualGates
    ) throws IOException {
        Path sourceRoot = source.toRealPath();
        Path output = requestedOutput.toAbsolutePath().normalize();
        validatePaths(sourceRoot, output);

        ProjectSnapshot snapshot = scanner.scan(sourceRoot);
        MigrationPlan plan = plan(snapshot, profile);
        if (!allowManualGates && plan.blockerCount() > 0) {
            throw new MigrationBlockedException(plan);
        }

        Path parent = output.getParent();
        if (parent == null) {
            throw new IOException("Output directory must have a parent directory.");
        }
        Files.createDirectories(parent);
        if (Files.exists(output)) {
            throw new IOException("Output already exists; 1N0F never overwrites an existing directory: " + output);
        }

        Path staging = Files.createTempDirectory(parent, ".1n0f-stage-");
        List<TransformationRecord> transformations = new ArrayList<>();
        List<MigrationFinding> findings = new ArrayList<>(plan.findings());

        try {
            copyProject(sourceRoot, staging);
            for (ProjectFile file : snapshot.files()) {
                if (file.kind() != FileKind.JAVA) {
                    continue;
                }
                Path stagedFile = staging.resolve(file.relativePath());
                String before = Files.readString(stagedFile, StandardCharsets.UTF_8);
                JavaAstTransformer.TransformResult result = transformer.transform(before, profile);
                if (!result.parseErrors().isEmpty()) {
                    throw new IOException("Java AST changed between planning and transformation: " + file.relativePath());
                }
                if (!result.appliedMappings().isEmpty()) {
                    Files.writeString(stagedFile, result.source(), StandardCharsets.UTF_8);
                    transformations.add(new TransformationRecord(
                            file.relativePath(),
                            result.appliedMappings().size(),
                            result.appliedMappings(),
                            file.sha256(),
                            sha256(stagedFile)
                    ));
                }
            }

            MigrationResult result = new MigrationResult(
                    profile.id(),
                    sourceRoot,
                    output,
                    Instant.now(),
                    !allowManualGates,
                    transformations,
                    findings
            );
            writeReport(staging.resolve("1N0F-MIGRATION-REPORT.md"), result, plan);
            moveStaging(staging, output);
            return result;
        } catch (Exception exception) {
            deleteTree(staging);
            if (exception instanceof IOException ioException) {
                throw ioException;
            }
            throw new IOException("Migration staging failed; no output was committed.", exception);
        }
    }

    private static void validatePaths(Path source, Path output) throws IOException {
        if (output.equals(source) || output.startsWith(source) || source.startsWith(output)) {
            throw new IOException("Source and output paths must not overlap.");
        }
        if (Files.exists(output)) {
            throw new IOException("Output already exists: " + output);
        }
    }

    private static void copyProject(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
                if (!directory.equals(source) && EXCLUDED_DIRECTORIES.contains(directory.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Path destination = target.resolve(source.relativize(directory).toString());
                Files.createDirectories(destination);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (attributes.isRegularFile() && !attributes.isSymbolicLink()) {
                    Path destination = target.resolve(source.relativize(file).toString());
                    Files.createDirectories(destination.getParent());
                    Files.copy(file, destination, StandardCopyOption.COPY_ATTRIBUTES);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void writeReport(Path reportPath, MigrationResult result, MigrationPlan plan) throws IOException {
        StringBuilder report = new StringBuilder();
        report.append("# 1N0F Migration Report\n\n");
        report.append("- Profile: ").append(result.profileId()).append('\n');
        report.append("- Source: ").append(result.source()).append('\n');
        report.append("- Output: ").append(result.output()).append('\n');
        report.append("- Created: ").append(result.createdAt()).append('\n');
        report.append("- Mode: ").append(result.strict() ? "strict" : "manual gates allowed").append('\n');
        report.append("- Scanned files: ").append(plan.scannedFiles()).append('\n');
        report.append("- Java files: ").append(plan.javaFiles()).append('\n');
        report.append("- Changed files: ").append(result.transformations().size()).append('\n');
        report.append("- Applied mappings: ").append(result.transformations().stream().mapToInt(TransformationRecord::mappingCount).sum()).append("\n\n");
        report.append("## Transformations\n\n");
        if (result.transformations().isEmpty()) {
            report.append("No Java transformations were applied.\n\n");
        } else {
            for (TransformationRecord transformation : result.transformations()) {
                report.append("### ").append(transformation.relativePath()).append('\n');
                report.append("- Before SHA-256: ").append(transformation.beforeSha256()).append('\n');
                report.append("- After SHA-256: ").append(transformation.afterSha256()).append('\n');
                for (String mapping : transformation.mappings()) {
                    report.append("- ").append(mapping).append('\n');
                }
                report.append('\n');
            }
        }
        report.append("## Findings\n\n");
        if (result.findings().isEmpty()) {
            report.append("No configured blockers or warnings were found. This is not a runtime parity claim.\n");
        } else {
            for (MigrationFinding finding : result.findings()) {
                report.append("- **").append(finding.severity()).append(" / ").append(finding.code()).append("**");
                if (!finding.relativePath().isBlank()) {
                    report.append(" — ").append(finding.relativePath());
                }
                report.append(": ").append(finding.message());
                if (!finding.symbol().isBlank()) {
                    report.append(" (").append(finding.symbol()).append(')');
                }
                report.append('\n');
            }
        }
        Files.writeString(reportPath, report.toString(), StandardCharsets.UTF_8);
    }

    private static void moveStaging(Path staging, Path output) throws IOException {
        try {
            Files.move(staging, output, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(staging, output);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException exception) throws IOException {
                if (exception != null) {
                    throw exception;
                }
                Files.deleteIfExists(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (var input = Files.newInputStream(file)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    if (read > 0) digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
