package dev.oneof.migrator;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.MigrationResult;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.core.model.ProjectLayoutProfile;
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
    private final ProjectLayoutSelector layoutSelector = new ProjectLayoutSelector();
    private final ForgeBuildGenerator forgeBuildGenerator = new ForgeBuildGenerator();
    private final AdaptiveMigrationPlanner adaptivePlanner = new AdaptiveMigrationPlanner();
    private final TargetProjectBuilder targetProjectBuilder;

    public ProjectMigrationService() {
        this(new ProjectScanner(), new JavaAstTransformer(), new TargetProjectBuilder());
    }

    public ProjectMigrationService(ProjectScanner scanner, JavaAstTransformer transformer) {
        this(scanner, transformer, new TargetProjectBuilder());
    }

    ProjectMigrationService(
            ProjectScanner scanner,
            JavaAstTransformer transformer,
            TargetProjectBuilder targetProjectBuilder
    ) {
        this.scanner = scanner;
        this.transformer = transformer;
        this.targetProjectBuilder = targetProjectBuilder;
    }

    public TargetBuildResult build(Path migratedProject, MigrationProfile profile) throws IOException {
        if (profile.forgeBuild() == null) {
            return TargetBuildResult.failed(
                    migratedProject.resolve("1N0F-BUILD.log"),
                    "",
                    "The selected profile does not define a target Forge build."
            );
        }
        return targetProjectBuilder.build(migratedProject, profile.javaTarget());
    }

    public MigrationPlan plan(Path source, MigrationProfile profile) throws IOException {
        return plan(scanner.scan(source), profile);
    }

    public MigrationPlan plan(ProjectSnapshot snapshot, MigrationProfile profile) throws IOException {
        ProjectLayoutSelector.Selection selection = layoutSelector.select(snapshot, profile.projectLayout());
        if (!profile.projectLayout().roleBased() && profile.forgeBuild() != null) {
            selection = preserveSingleProjectBuildInputs(selection);
        }
        selection = preserveDependencyCatalogInputs(snapshot, selection, profile);
        ForgeBuildGenerator.BuildPlan buildPlan = forgeBuildGenerator.plan(snapshot, selection, profile);
        DataComponentProjectLinkRule.Analysis dataComponentAnalysis =
                analyzeDataComponents(snapshot, selection, profile);
        AdaptiveMigrationPlanner.Plan adaptivePlan =
                adaptivePlanner.plan(snapshot, selection, profile, buildPlan, dataComponentAnalysis);
        return plan(snapshot, profile, selection, buildPlan, dataComponentAnalysis, adaptivePlan);
    }

    private DataComponentProjectLinkRule.Analysis analyzeDataComponents(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            MigrationProfile profile
    ) throws IOException {
        List<DataComponentProjectLinkRule.SourceFile> sources = new ArrayList<>();
        for (ProjectLayoutSelector.SelectedFile selectedFile : selection.files()) {
            String outputPath = selectedFile.outputPath();
            boolean manualInput = outputPath.startsWith("1N0F-MANUAL-INPUTS/");
            boolean manualBuildOrMetadata = outputPath.startsWith("1N0F-MANUAL-INPUTS/build/")
                    || outputPath.startsWith("1N0F-MANUAL-INPUTS/metadata/");
            if (manualInput && !manualBuildOrMetadata) {
                continue;
            }
            ProjectFile file = selectedFile.sourceFile();
            if (file.kind() == FileKind.JAVA && selectedFile.transformJava()) {
                String source = Files.readString(snapshot.root().resolve(file.relativePath()), StandardCharsets.UTF_8);
                sources.add(new DataComponentProjectLinkRule.SourceFile(file.relativePath(), source));
            }
        }
        return new DataComponentProjectLinkRule().analyzeProject(sources, profile);
    }

    private MigrationPlan plan(
            ProjectSnapshot snapshot,
            MigrationProfile profile,
            ProjectLayoutSelector.Selection selection,
            ForgeBuildGenerator.BuildPlan buildPlan,
            DataComponentProjectLinkRule.Analysis dataComponentAnalysis,
            AdaptiveMigrationPlanner.Plan adaptivePlan
    ) throws IOException {
        List<MigrationFinding> findings = new ArrayList<>(selection.findings());
        findings.addAll(buildPlan.findings());
        findings.addAll(adaptivePlan.findings());
        int candidateFiles = 0;
        int knownMappings = 0;
        int selectedJavaFiles = 0;
        for (ProjectLayoutSelector.SelectedFile selectedFile : selection.files()) {
            String outputPath = selectedFile.outputPath();
            boolean manualInput = outputPath.startsWith("1N0F-MANUAL-INPUTS/");
            boolean manualBuildOrMetadata = outputPath.startsWith("1N0F-MANUAL-INPUTS/build/")
                    || outputPath.startsWith("1N0F-MANUAL-INPUTS/metadata/");
            if (manualInput && !manualBuildOrMetadata) {
                continue;
            }
            ProjectFile file = selectedFile.sourceFile();
            Path filePath = snapshot.root().resolve(file.relativePath());
            if (file.kind() == FileKind.JAVA && selectedFile.transformJava()) {
                selectedJavaFiles++;
                String source = Files.readString(filePath, StandardCharsets.UTF_8);
                JavaAstTransformer.TransformResult result =
                        transformer.transform(source, profile, file.relativePath(), dataComponentAnalysis);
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
                    transformer.targetLanguageLevelErrors(result.source(), profile.javaTarget()).forEach(error ->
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
                if (!result.unresolvedApis().isEmpty()) {
                    result.unresolvedApis().forEach(symbol -> findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "UNKNOWN_SOURCE_API",
                            "No verified target API mapping exists for this source-loader registry.",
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
                if (profile.forgeBuild() == null) {
                    findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "NEOFORGE_METADATA",
                            "NeoForge mod metadata requires a dedicated target metadata rule.",
                            file.relativePath(),
                            "neoforge.mods.toml"
                    ));
                }
            } else if (file.kind() == FileKind.GRADLE) {
                if (profile.projectLayout().roleBased() && profile.forgeBuild() == null) {
                    findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "SOURCE_BUILD_MODEL_REQUIRED",
                            "The source module build file is retained as migration input, but a Forge target build profile is not configured.",
                            file.relativePath(),
                            file.kind().name()
                    ));
                    continue;
                }
                if (profile.forgeBuild() != null) {
                    continue;
                }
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

        findings.addAll(dataComponentAnalysis.findings());

        findings.sort(Comparator
                .comparing((MigrationFinding finding) -> -finding.severity().ordinal())
                .thenComparing(MigrationFinding::relativePath)
                .thenComparing(MigrationFinding::code));

        return new MigrationPlan(
                profile.id(),
                profile.name(),
                snapshot.files().size(),
                selectedJavaFiles,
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
        ProjectLayoutSelector.Selection selection = layoutSelector.select(snapshot, profile.projectLayout());
        if (!profile.projectLayout().roleBased() && profile.forgeBuild() != null) {
            selection = preserveSingleProjectBuildInputs(selection);
        }
        selection = preserveDependencyCatalogInputs(snapshot, selection, profile);
        ForgeBuildGenerator.BuildPlan buildPlan = forgeBuildGenerator.plan(snapshot, selection, profile);
        DataComponentProjectLinkRule.Analysis dataComponentAnalysis =
                analyzeDataComponents(snapshot, selection, profile);
        AdaptiveMigrationPlanner.Plan adaptivePlan =
                adaptivePlanner.plan(snapshot, selection, profile, buildPlan, dataComponentAnalysis);
        MigrationPlan plan = plan(snapshot, profile, selection, buildPlan, dataComponentAnalysis, adaptivePlan);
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
            if (profile.projectLayout().roleBased() || profile.forgeBuild() != null) {
                copySelectedFiles(sourceRoot, staging, selection);
            } else {
                copyProject(sourceRoot, staging);
            }
            boolean generatedDataComponentHelper = transformJavaFilesInParallel(
                    sourceRoot, staging, selection, profile, dataComponentAnalysis, adaptivePlan, transformations);

            if (generatedDataComponentHelper) {
                Path helperPath = staging.resolve(DataComponentNbtSupport.OUTPUT_PATH);
                if (Files.exists(helperPath)) {
                    throw new IOException("Generated custom Data Component helper would overwrite an existing source file: "
                            + DataComponentNbtSupport.OUTPUT_PATH);
                }
                Files.createDirectories(helperPath.getParent());
                Files.writeString(helperPath, DataComponentNbtSupport.source(), StandardCharsets.UTF_8);
                transformations.add(new TransformationRecord(
                        DataComponentNbtSupport.OUTPUT_PATH,
                        1,
                        List.of("MC1211_FORGE1201_CUSTOM_DATA_COMPONENT_NBT_HELPER"),
                        "",
                        sha256(helperPath)
                ));
            }

            if (hasAppliedMapping(transformations, NoExternalLibraryImportRule.NL_MATH_MAPPING)) {
                writeGeneratedSupportFile(
                        staging,
                        NoExternalLibraryImportRule.NL_MATH_OUTPUT_PATH,
                        NoExternalLibraryImportRule.nlMathSource(),
                        NoExternalLibraryImportRule.NL_MATH_MAPPING,
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, NoExternalLibraryImportRule.NL_PARTICLE_RENDER_TYPES_MAPPING)) {
                writeGeneratedSupportFile(
                        staging,
                        NoExternalLibraryImportRule.NL_PARTICLE_RENDER_TYPES_OUTPUT_PATH,
                        NoExternalLibraryImportRule.nlParticleRenderTypesSource(),
                        NoExternalLibraryImportRule.NL_PARTICLE_RENDER_TYPES_MAPPING,
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_REGISTRY_DEFERRED_API")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/GeneratedNexusRegistry.java",
                        readSupportSource("/compat/nexuslib/GeneratedNexusRegistry.java"),
                        "NO_LIB_NEXUSLIB_REGISTRY_DEFERRED_API",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_CLIENT_HELPERS")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/GeneratedNexusClient.java",
                        readSupportSource("/compat/nexuslib/GeneratedNexusClient.java"),
                        "NO_LIB_NEXUSLIB_CLIENT_HELPERS",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_PLATFORM_IS_CLIENT_SIDE")
                    || hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_PLATFORM_IS_DATAGEN")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/GeneratedNexusPlatform.java",
                        readSupportSource("/compat/nexuslib/GeneratedNexusPlatform.java"),
                        "NO_LIB_NEXUSLIB_PLATFORM_SUPPORT",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_BLOCK_FAMILY")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/BlockFamilyCreator.java",
                        readSupportSource("/compat/nexuslib/BlockFamilyCreator.java"),
                        "NO_LIB_NEXUSLIB_BLOCK_FAMILY",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_BLOCK_FAMILY")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/Mineables.java",
                        readSupportSource("/compat/nexuslib/Mineables.java"),
                        "NO_LIB_NEXUSLIB_BLOCK_FAMILY",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_BLOCK_FAMILY")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/MinMiningToolTier.java",
                        readSupportSource("/compat/nexuslib/MinMiningToolTier.java"),
                        "NO_LIB_NEXUSLIB_BLOCK_FAMILY",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_ITEM_GROUP_ADDITION")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/ItemGroupAddition.java",
                        readSupportSource("/compat/nexuslib/ItemGroupAddition.java"),
                        "NO_LIB_NEXUSLIB_ITEM_GROUP_ADDITION",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_ITEM_GROUP_ADDITION")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/ItemGroupAdditionType.java",
                        readSupportSource("/compat/nexuslib/ItemGroupAdditionType.java"),
                        "NO_LIB_NEXUSLIB_ITEM_GROUP_ADDITION",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_REGISTRY_HELPER_TYPE")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/NLRegistryHelper.java",
                        readSupportSource("/compat/nexuslib/NLRegistryHelper.java"),
                        "NO_LIB_NEXUSLIB_REGISTRY_HELPER_TYPE",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_TYPE_PUBLICDOORBLOCK")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/publicBlocks/PublicDoorBlock.java",
                        readSupportSource("/compat/nexuslib/publicBlocks/PublicDoorBlock.java"),
                        "NO_LIB_NEXUSLIB_TYPE_PUBLICDOORBLOCK",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_TYPE_PUBLICSTAIRBLOCK")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/publicBlocks/PublicStairBlock.java",
                        readSupportSource("/compat/nexuslib/publicBlocks/PublicStairBlock.java"),
                        "NO_LIB_NEXUSLIB_TYPE_PUBLICSTAIRBLOCK",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_COMPAT_MANAGER")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/compat/CompatManager.java",
                        readSupportSource("/compat/nexuslib/compat/CompatManager.java"),
                        "NO_LIB_NEXUSLIB_COMPAT_MANAGER",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_COMPAT_MANAGER")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/compat/ModIntegration.java",
                        readSupportSource("/compat/nexuslib/compat/ModIntegration.java"),
                        "NO_LIB_NEXUSLIB_COMPAT_MANAGER",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_COMPAT_MANAGER")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/compat/NLCompatAPI.java",
                        readSupportSource("/compat/nexuslib/compat/NLCompatAPI.java"),
                        "NO_LIB_NEXUSLIB_COMPAT_MANAGER",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_FEATURE_REPLACEMENT")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/features/NLFeatureReplacementRegistry.java",
                        readSupportSource("/compat/nexuslib/features/NLFeatureReplacementRegistry.java"),
                        "NO_LIB_NEXUSLIB_FEATURE_REPLACEMENT",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_PTM_EVENTS")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/ptm/PTMEvents.java",
                        readSupportSource("/compat/nexuslib/ptm/PTMEvents.java"),
                        "NO_LIB_NEXUSLIB_PTM_EVENTS",
                        transformations
                );
            }

            if (hasAppliedMapping(transformations, "NO_LIB_NEXUSLIB_SELECTED_ITEM_NAMETAGS")) {
                writeGeneratedSupportFile(
                        staging,
                        "src/main/java/dev/oneof/generated/compat/nexuslib/nametag/NLSelectedItemNametagRegistry.java",
                        readSupportSource("/compat/nexuslib/nametag/NLSelectedItemNametagRegistry.java"),
                        "NO_LIB_NEXUSLIB_SELECTED_ITEM_NAMETAGS",
                        transformations
                );
            }

            if (buildPlan.configured() && buildPlan.metadataReady()) {
                forgeBuildGenerator.generate(staging, profile, buildPlan);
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
            writeReport(staging.resolve("1N0F-MIGRATION-REPORT.md"), result, plan, selection, buildPlan);
            writeSourceManifest(staging.resolve("1N0F-SOURCE-MANIFEST.md"), snapshot, selection);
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

    private boolean transformJavaFilesInParallel(
            Path sourceRoot,
            Path staging,
            ProjectLayoutSelector.Selection selection,
            MigrationProfile profile,
            DataComponentProjectLinkRule.Analysis dataComponentAnalysis,
            AdaptiveMigrationPlanner.Plan adaptivePlan,
            List<TransformationRecord> transformations
    ) throws IOException {
        List<ProjectLayoutSelector.SelectedFile> javaFiles = selection.files().stream()
                .filter(selected -> selected.sourceFile().kind() == FileKind.JAVA && selected.transformJava())
                .toList();
        if (javaFiles.isEmpty()) return false;

        int workers = Math.max(1, Math.min(adaptivePlan.workers(), javaFiles.size()));
        java.util.concurrent.atomic.AtomicInteger threadNumber = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(
                workers,
                task -> {
                    Thread thread = new Thread(task, "1N0F-Port-" + threadNumber.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                }
        );
        List<java.util.concurrent.Future<TransformationOutcome>> futures = new ArrayList<>();
        try {
            for (ProjectLayoutSelector.SelectedFile selected : javaFiles) {
                futures.add(executor.submit(() -> transformJavaFile(
                        sourceRoot, staging, selected, profile, dataComponentAnalysis)));
            }
            executor.shutdown();
            boolean generatedHelper = false;
            for (java.util.concurrent.Future<TransformationOutcome> future : futures) {
                TransformationOutcome outcome;
                try {
                    outcome = future.get();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Java transformation was interrupted; staged output will be discarded.", exception);
                } catch (java.util.concurrent.ExecutionException exception) {
                    Throwable cause = exception.getCause();
                    if (cause instanceof IOException ioException) throw ioException;
                    if (cause instanceof RuntimeException runtimeException) throw runtimeException;
                    throw new IOException("Parallel Java transformation failed.", cause);
                }
                if (outcome.transformation() != null) transformations.add(outcome.transformation());
                generatedHelper |= outcome.generatedDataComponentHelper();
            }
            return generatedHelper;
        } finally {
            executor.shutdownNow();
        }
    }

    private TransformationOutcome transformJavaFile(
            Path sourceRoot,
            Path staging,
            ProjectLayoutSelector.SelectedFile selectedFile,
            MigrationProfile profile,
            DataComponentProjectLinkRule.Analysis dataComponentAnalysis
    ) throws IOException {
        ProjectFile file = selectedFile.sourceFile();
        Path sourceFile = sourceRoot.resolve(file.relativePath());
        Path stagedFile = resolveOutputPath(staging, selectedFile.outputPath());
        String before = Files.readString(sourceFile, StandardCharsets.UTF_8);
        JavaAstTransformer.TransformResult result =
                transformer.transform(before, profile, file.relativePath(), dataComponentAnalysis);
        if (!result.parseErrors().isEmpty()) {
            throw new IOException("Java AST changed between planning and transformation: " + file.relativePath());
        }
        if (result.appliedMappings().isEmpty()) return new TransformationOutcome(null, false);
        Files.writeString(stagedFile, result.source(), StandardCharsets.UTF_8);
        TransformationRecord record = new TransformationRecord(
                file.relativePath(),
                result.appliedMappings().size(),
                result.appliedMappings(),
                file.sha256(),
                sha256(stagedFile)
        );
        boolean generatedHelper = result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX));
        return new TransformationOutcome(record, generatedHelper);
    }

    private record TransformationOutcome(TransformationRecord transformation, boolean generatedDataComponentHelper) {
    }

    private static boolean hasAppliedMapping(List<TransformationRecord> transformations, String mappingPrefix) {
        return transformations.stream()
                .flatMap(record -> record.mappings().stream())
                .anyMatch(mapping -> mapping.startsWith(mappingPrefix));
    }

    private static String readSupportSource(String resourcePath) throws IOException {
        try (var stream = ProjectMigrationService.class.getResourceAsStream(resourcePath)) {
            if (stream == null) throw new IOException("Missing bundled support source: " + resourcePath);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void writeGeneratedSupportFile(
            Path staging,
            String relativePath,
            String source,
            String mapping,
            List<TransformationRecord> transformations
    ) throws IOException {
        Path helperPath = staging.resolve(relativePath);
        if (Files.exists(helperPath)) {
            throw new IOException("Generated no-library adapter would overwrite an existing source file: "
                    + relativePath);
        }
        Files.createDirectories(helperPath.getParent());
        Files.writeString(helperPath, source, StandardCharsets.UTF_8);
        transformations.add(new TransformationRecord(
                relativePath,
                1,
                List.of(mapping),
                "",
                sha256(helperPath)
        ));
    }

    private static void validatePaths(Path source, Path output) throws IOException {
        if (output.equals(source) || output.startsWith(source) || source.startsWith(output)) {
            throw new IOException("Source and output paths must not overlap.");
        }
        if (Files.exists(output)) {
            throw new IOException("Output already exists: " + output);
        }
    }

    private static ProjectLayoutSelector.Selection preserveDependencyCatalogInputs(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            MigrationProfile profile
    ) {
        if (profile.forgeBuild() == null || profile.forgeBuild().dependencyCatalogPaths().isEmpty()) {
            return selection;
        }
        List<ProjectLayoutSelector.SelectedFile> files = new ArrayList<>(selection.files());
        List<MigrationFinding> findings = new ArrayList<>(selection.findings());
        for (String configuredPath : profile.forgeBuild().dependencyCatalogPaths()) {
            String normalized = configuredPath == null ? "" : configuredPath.replace('\\', '/');
            Path relativePath;
            try {
                relativePath = Path.of(normalized).normalize();
            } catch (RuntimeException exception) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_VERSION_CATALOG_INPUT_INVALID",
                        "The profile-declared version catalog path is invalid.",
                        normalized,
                        "gradle/libs.versions.toml"
                ));
                continue;
            }
            String normalizedPath = relativePath.toString().replace('\\', '/');
            boolean validPath = !relativePath.isAbsolute()
                    && !relativePath.startsWith("..")
                    && normalized.equals(normalizedPath)
                    && (normalized.equals("gradle/libs.versions.toml")
                    || normalized.endsWith("/gradle/libs.versions.toml"));
            if (!validPath) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_VERSION_CATALOG_INPUT_INVALID",
                        "The profile-declared version catalog path must be a normalized relative gradle/libs.versions.toml path.",
                        normalized,
                        "gradle/libs.versions.toml"
                ));
                continue;
            }
            ProjectFile sourceFile = snapshot.files().stream()
                    .filter(file -> file.relativePath().equals(normalized))
                    .findFirst()
                    .orElse(null);
            if (sourceFile == null || sourceFile.kind() != FileKind.TOML) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_VERSION_CATALOG_INPUT_INVALID",
                        "The profile-declared version catalog does not exist in the scanned project as a TOML file.",
                        normalized,
                        "gradle/libs.versions.toml"
                ));
                continue;
            }

            int existingIndex = -1;
            for (int index = 0; index < files.size(); index++) {
                if (files.get(index).sourceFile().relativePath().equals(normalized)) {
                    existingIndex = index;
                    break;
                }
            }
            String outputPath = "1N0F-MANUAL-INPUTS/build/catalogs/" + normalized;
            ProjectLayoutSelector.SelectedFile manualFile =
                    new ProjectLayoutSelector.SelectedFile(sourceFile, outputPath, false);
            if (existingIndex >= 0) {
                files.set(existingIndex, manualFile);
            } else {
                files.add(manualFile);
            }
        }
        return new ProjectLayoutSelector.Selection(
                files,
                selection.sourceModules(),
                selection.omittedModules(),
                findings
        );
    }

    private static ProjectLayoutSelector.Selection preserveSingleProjectBuildInputs(
            ProjectLayoutSelector.Selection selection
    ) {
        List<ProjectLayoutSelector.SelectedFile> files = selection.files().stream()
                .map(selected -> {
                    String sourcePath = selected.sourceFile().relativePath().replace('\\', '/');
                    if (!isBuildModelInput(sourcePath)) {
                        return selected;
                    }
                    return new ProjectLayoutSelector.SelectedFile(
                            selected.sourceFile(),
                            "1N0F-MANUAL-INPUTS/build/root/" + sourcePath,
                            false
                    );
                })
                .toList();
        return new ProjectLayoutSelector.Selection(
                files,
                selection.sourceModules(),
                selection.omittedModules(),
                selection.findings()
        );
    }

    private static boolean isBuildModelInput(String relativePath) {
        String normalized = relativePath.replace('\\', '/');
        String lower = normalized.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("resources/") || lower.contains("/resources/")) {
            return false;
        }
        if (lower.equals("buildsrc") || lower.startsWith("buildsrc/")) {
            return true;
        }
        if (lower.equals("gradle") || lower.startsWith("gradle/") || lower.contains("/gradle/")) {
            return true;
        }
        String name = lower.substring(lower.lastIndexOf('/') + 1);
        if (name.equals("build.gradle") || name.equals("build.gradle.kts")
                || name.equals("settings.gradle") || name.equals("settings.gradle.kts")
                || name.equals("gradle.properties")) {
            return true;
        }
        return !lower.contains("/") && (name.equals("gradlew") || name.equals("gradlew.bat"));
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

    private static void writeReport(
            Path reportPath,
            MigrationResult result,
            MigrationPlan plan,
            ProjectLayoutSelector.Selection selection,
            ForgeBuildGenerator.BuildPlan buildPlan
    ) throws IOException {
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
        report.append("## Target Forge build model\n\n");
        if (!buildPlan.configured()) {
            report.append("No Forge build profile is configured; no target Gradle build files were generated.\n\n");
        } else if (!buildPlan.metadataReady()) {
            report.append("The Forge build profile is configured, but required source metadata could not be resolved; the target build files were not generated.\n\n");
        } else {
            report.append("ForgeGradle build files and target mods.toml were generated from the profile.\n");
            report.append("- Generated wrapper, settings.gradle, build.gradle, gradle.properties and META-INF/mods.toml.\n");
            if (selection.files().stream().anyMatch(
                    item -> item.outputPath().startsWith("1N0F-MANUAL-INPUTS/build/"))) {
                report.append("- Original source Gradle files and build logic are preserved under 1N0F-MANUAL-INPUTS/build/.\n");
            }
            report.append("- External source dependencies still require explicit target approval when listed as blockers.\n\n");
        }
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
        report.append("## Selected source layout\n\n");
        if (selection.sourceModules().isEmpty()) {
            report.append("Single-project layout: original relative paths were preserved.\n\n");
        } else {
            report.append("Source modules:\n");
            for (var module : selection.sourceModules()) {
                report.append("- ").append(module.name()).append(" [").append(module.role())
                        .append("] (").append(module.relativeRoot()).append(")\n");
            }
            report.append("\nReference and excluded modules:\n");
            if (selection.omittedModules().isEmpty()) {
                report.append("- None\n");
            } else {
                selection.omittedModules().forEach(module -> report.append("- ").append(module).append('\n'));
            }
            report.append("\nSelected files: ").append(selection.files().size()).append("\n\n");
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

    private static void copySelectedFiles(
            Path sourceRoot,
            Path staging,
            ProjectLayoutSelector.Selection selection
    ) throws IOException {
        for (ProjectLayoutSelector.SelectedFile selectedFile : selection.files()) {
            Path source = sourceRoot.resolve(selectedFile.sourceFile().relativePath()).normalize();
            Path destination = resolveOutputPath(staging, selectedFile.outputPath());
            if (!source.startsWith(sourceRoot)
                    || !Files.isRegularFile(source, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Selected source file is missing or unsafe: "
                        + selectedFile.sourceFile().relativePath());
            }
            Files.createDirectories(destination.getParent());
            Files.copy(source, destination, StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    private static Path resolveOutputPath(Path staging, String relativePath) throws IOException {
        Path destination = staging.resolve(relativePath).normalize();
        if (!destination.startsWith(staging) || destination.equals(staging)) {
            throw new IOException("Project layout produced an unsafe output path: " + relativePath);
        }
        return destination;
    }

    private static void writeSourceManifest(
            Path manifestPath,
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection
    ) throws IOException {
        StringBuilder manifest = new StringBuilder();
        manifest.append("# 1N0F Source Manifest\n\n");
        long targetJavaFiles = selection.files().stream()
                .filter(ProjectLayoutSelector.SelectedFile::transformJava)
                .count();
        long manualInputFiles = selection.files().stream()
                .filter(item -> item.outputPath().startsWith("1N0F-MANUAL-INPUTS/"))
                .count();
        long manualResourceFiles = selection.files().stream()
                .filter(item -> item.outputPath().startsWith("1N0F-MANUAL-INPUTS/resources/"))
                .count();
        long targetResourceFiles = selection.files().size() - targetJavaFiles - manualInputFiles;
        manifest.append("- Scanned files: ").append(snapshot.files().size()).append('\n');
        manifest.append("- Selected files: ").append(selection.files().size()).append('\n');
        manifest.append("- Target Java files: ").append(targetJavaFiles).append('\n');
        manifest.append("- Target resource files: ").append(targetResourceFiles).append('\n');
        manifest.append("- Manual input files: ").append(manualInputFiles).append('\n');
        manifest.append("- Manual resource files: ").append(manualResourceFiles).append("\n\n");
        manifest.append("## Source modules\n\n");
        if (selection.sourceModules().isEmpty()) {
            manifest.append("- Single-project input\n");
        } else {
            for (var module : selection.sourceModules()) {
                manifest.append("- ").append(module.relativeRoot()).append(" [").append(module.role()).append("]\n");
            }
        }
        manifest.append("\n## Reference and excluded modules\n\n");
        if (selection.omittedModules().isEmpty()) {
            manifest.append("- None\n");
        } else {
            selection.omittedModules().forEach(module -> manifest.append("- ").append(module).append('\n'));
        }
        manifest.append("\n## File mapping\n\n");
        for (ProjectLayoutSelector.SelectedFile item : selection.files()) {
            manifest.append("- ").append(item.sourceFile().relativePath()).append(" -> ")
                    .append(item.outputPath()).append(" [").append(item.sourceFile().sha256()).append("]\n");
        }
        Files.writeString(manifestPath, manifest.toString(), StandardCharsets.UTF_8);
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
