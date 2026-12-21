package dev.oneof.migrator;

import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.ModuleModel;
import dev.oneof.core.model.ModuleRole;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectLayoutProfile;
import dev.oneof.core.model.ProjectSnapshot;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ProjectLayoutSelector {
    public Selection select(ProjectSnapshot snapshot, ProjectLayoutProfile layout) {
        List<MigrationFinding> findings = new ArrayList<>();
        if (!layout.roleBased()) {
            List<SelectedFile> files = new ArrayList<>();
            for (ProjectFile file : snapshot.files()) {
                if (isExcludedOptionalSource(file.relativePath(), layout)) {
                    findings.add(optionalIntegrationFinding(file.relativePath()));
                    continue;
                }
                files.add(new SelectedFile(file, file.relativePath(), file.kind() == FileKind.JAVA));
            }
            return new Selection(files, List.of(), List.of(), findings);
        }

        List<ModuleModel> sourceModules = snapshot.modules().stream()
                .filter(module -> layout.sourceModuleRoles().contains(module.role()))
                .sorted(Comparator.comparing(ModuleModel::relativeRoot))
                .toList();
        List<String> omittedModules = new ArrayList<>();
        Set<ModuleRole> foundRoles = new HashSet<>();
        sourceModules.forEach(module -> foundRoles.add(module.role()));

        for (ModuleRole requiredRole : layout.requiredSourceModuleRoles()) {
            if (!foundRoles.contains(requiredRole)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_MODULE_ROLE_MISSING",
                        "The profile requires a source module with role " + requiredRole + ".",
                        "",
                        requiredRole.name()
                ));
            }
        }

        for (ModuleModel module : snapshot.modules()) {
            if (layout.excludedModuleRoles().contains(module.role())
                    || layout.referenceModuleRoles().contains(module.role())) {
                omittedModules.add(module.name() + " [" + module.role() + "] (" + module.relativeRoot() + ")");
                continue;
            }
            if (!layout.sourceModuleRoles().contains(module.role()) && hasRelevantSource(snapshot, module)) {
                String code = module.role() == ModuleRole.UNKNOWN
                        ? "UNCLASSIFIED_MODULE_SOURCE" : "UNCONFIGURED_MODULE_ROLE_SOURCE";
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        code,
                        "This module contains source or resources but its role is not selected, excluded, or marked as reference.",
                        module.relativeRoot(),
                        module.role().name()
                ));
            }
        }

        Map<String, SelectedFile> destinations = new LinkedHashMap<>();
        for (ProjectFile file : snapshot.files()) {
            ModuleModel module = moduleFor(file.relativePath(), snapshot.modules());
            if (module == null) {
                continue;
            }
            if (!layout.sourceModuleRoles().contains(module.role())) {
                if (module.role() == ModuleRole.BUILD_LOGIC
                        && layout.referenceModuleRoles().contains(ModuleRole.BUILD_LOGIC)) {
                    String moduleRelative = relativeToModule(file.relativePath(), module.relativeRoot());
                    if (moduleRelative != null && !moduleRelative.isBlank()) {
                        addDestination(
                                destinations,
                                file,
                                new Destination(
                                        join("1N0F-MANUAL-INPUTS/build", safeModuleName(module), moduleRelative),
                                        false
                                ),
                                findings
                        );
                    }
                }
                continue;
            }

            if (isExcludedOptionalSource(file.relativePath(), layout)) {
                findings.add(optionalIntegrationFinding(file.relativePath()));
                continue;
            }

            Destination destination = destinationFor(file, module, layout, findings, snapshot.root());
            if (destination == null) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_FILE_NOT_ACCOUNTED_FOR",
                        "The selected file could not be assigned to a target path or a manual-input path.",
                        file.relativePath(),
                        module.role().name()
                ));
                continue;
            }
            addDestination(destinations, file, destination, findings);
        }

        if (destinations.isEmpty()) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "NO_SOURCE_FILES_SELECTED",
                    "The profile selected no source files from the detected modules.",
                    "",
                    ""
            ));
        }

        List<SelectedFile> selected = destinations.values().stream()
                .sorted(Comparator.comparing(SelectedFile::outputPath))
                .toList();
        return new Selection(selected, sourceModules, omittedModules.stream().sorted().toList(), findings);
    }

    private static boolean isExcludedOptionalSource(String relativePath, ProjectLayoutProfile layout) {
        String candidate = relativePath.replace('\\', '/');
        return layout.excludedOptionalSourcePaths().stream()
                .map(path -> path.replace('\\', '/'))
                .anyMatch(path -> candidate.equals(path) || candidate.startsWith(path + "/"));
    }

    private static MigrationFinding optionalIntegrationFinding(String relativePath) {
        return finding(
                MigrationFinding.Severity.WARNING,
                "OPTIONAL_INTEGRATION_EXCLUDED",
                "This optional source integration is excluded by the no-library target profile; its dependency is not added to the Forge build.",
                relativePath,
                ""
        );
    }

    private static void addDestination(
            Map<String, SelectedFile> destinations,
            ProjectFile file,
            Destination destination,
            List<MigrationFinding> findings
    ) {
        String collisionKey = destination.path().toLowerCase(Locale.ROOT);
        SelectedFile candidate = new SelectedFile(file, destination.path(), destination.transformJava());
        SelectedFile previous = destinations.putIfAbsent(collisionKey, candidate);
        if (previous == null) {
            return;
        }
        if (!previous.sourceFile().sha256().equals(file.sha256())) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "SOURCE_OUTPUT_COLLISION",
                    "Two selected source files map to the same target path with different contents.",
                    file.relativePath(),
                    previous.sourceFile().relativePath() + " -> " + previous.outputPath()
            ));
        } else {
            findings.add(finding(
                    MigrationFinding.Severity.INFO,
                    "IDENTICAL_SOURCE_COLLISION_DEDUPED",
                    "An identical file from another selected module maps to the same target path and is represented once.",
                    file.relativePath(),
                    previous.sourceFile().relativePath() + " -> " + previous.outputPath()
            ));
        }
    }

    private static Destination destinationFor(
            ProjectFile file,
            ModuleModel module,
            ProjectLayoutProfile layout,
            List<MigrationFinding> findings,
            Path sourceRoot
    ) {
        String moduleRelative = relativeToModule(file.relativePath(), module.relativeRoot());
        if (moduleRelative == null || moduleRelative.isBlank()) {
            return null;
        }

        if (module.buildFiles().contains(file.relativePath())
                || moduleRelative.equals("gradle.properties")
                || moduleRelative.equals("gradle")
                || moduleRelative.startsWith("gradle/")) {
            return new Destination(
                    join("1N0F-MANUAL-INPUTS/build", safeModuleName(module), moduleRelative),
                    false
            );
        }

        String lower = moduleRelative.toLowerCase(Locale.ROOT);
        if (lower.endsWith("meta-inf/neoforge.mods.toml")) {
            return new Destination(
                    join("1N0F-MANUAL-INPUTS/metadata", safeModuleName(module), "META-INF/neoforge.mods.toml"),
                    false
            );
        }

        for (String generatedRoot : layout.generatedResourceRoots()) {
            String prefix = normalizeRelativeDirectory(generatedRoot) + "/";
            if (moduleRelative.startsWith(prefix)) {
                String relative = moduleRelative.substring(prefix.length());
                if (file.kind() == FileKind.JAVA || file.kind() == FileKind.KOTLIN) {
                    findings.add(finding(
                            MigrationFinding.Severity.BLOCKER,
                            "GENERATED_SOURCE_NOT_SUPPORTED",
                            "Generated Java/Kotlin sources are preserved as manual inputs because their generator is not migrated.",
                            file.relativePath(),
                            generatedRoot
                    ));
                    return manualInput(module, moduleRelative);
                }
                if (isManualResourcePath(relative, layout.manualResourcePaths())) {
                    if (file.kind() == FileKind.JSON) {
                        DataPackTagResourceRule.Result tagResult = DataPackTagResourceRule.inspect(
                                relative, sourceRoot.resolve(file.relativePath()).normalize());
                        if (tagResult.supported()) {
                            return new Destination(join(layout.resourceDestination(), tagResult.targetRelativePath()), false);
                        }
                        if (tagResult.recognized()) {
                            return preserveManualResource(
                                    module, moduleRelative, relative, tagResult.reason(), findings);
                        }
                    }
                    return preserveManualResource(module, moduleRelative, relative, findings);
                }
                return new Destination(join(layout.resourceDestination(), relative), false);
            }
        }

        if (file.kind() == FileKind.KOTLIN) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "KOTLIN_SOURCE_NOT_SUPPORTED",
                    "Kotlin source is preserved separately because no Kotlin source transformer or Kotlin Forge build support is configured.",
                    file.relativePath(),
                    ""
            ));
            return manualInput(module, moduleRelative);
        }

        if (file.kind() == FileKind.JAVA) {
            for (String sourceSet : layout.sourceSets()) {
                String prefix = "src/" + sourceSet + "/java/";
                if (moduleRelative.startsWith(prefix)) {
                    return new Destination(
                            join(layout.javaDestination(), moduleRelative.substring(prefix.length())),
                            true
                    );
                }
            }

            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "UNSELECTED_JAVA_SOURCE_SET",
                    "Java source is outside the source sets selected by this profile and has been preserved as a manual input.",
                    file.relativePath(),
                    ""
            ));
            return manualInput(module, moduleRelative);
        }

        for (String sourceSet : layout.sourceSets()) {
            String prefix = "src/" + sourceSet + "/resources/";
            if (moduleRelative.startsWith(prefix)) {
                String relative = moduleRelative.substring(prefix.length());
                if (isManualResourcePath(relative, layout.manualResourcePaths())) {
                    if (file.kind() == FileKind.JSON) {
                        DataPackTagResourceRule.Result tagResult = DataPackTagResourceRule.inspect(
                                relative, sourceRoot.resolve(file.relativePath()).normalize());
                        if (tagResult.supported()) {
                            return new Destination(join(layout.resourceDestination(), tagResult.targetRelativePath()), false);
                        }
                        if (tagResult.recognized()) {
                            return preserveManualResource(
                                    module, moduleRelative, relative, tagResult.reason(), findings);
                        }
                    }
                    return preserveManualResource(module, moduleRelative, relative, findings);
                }
                return new Destination(join(layout.resourceDestination(), relative), false);
            }
        }

        if (moduleRelative.startsWith("src/")) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "UNSELECTED_RESOURCE_SOURCE_SET",
                    "Resource files are outside the source sets selected by this profile and have been preserved as manual inputs.",
                    file.relativePath(),
                    ""
            ));
            return manualInput(module, moduleRelative);
        }

        findings.add(finding(
                MigrationFinding.Severity.WARNING,
                "SOURCE_FILE_PRESERVED_FOR_REVIEW",
                "This selected module file is outside the target source/resource roots and was preserved as a manual input.",
                moduleRelative,
                module.role().name()
        ));
        return manualInput(module, moduleRelative);
    }

    private static boolean isManualResourcePath(String relativePath, List<String> configuredPaths) {
        String candidate = relativePath.replace('\\', '/');
        return configuredPaths.stream()
                .map(value -> value.replace('\\', '/'))
                .anyMatch(configured -> candidate.equals(configured) || candidate.startsWith(configured + "/"));
    }

    private static Destination preserveManualResource(
            ModuleModel module,
            String moduleRelative,
            String resourceRelative,
            List<MigrationFinding> findings
    ) {
        return preserveManualResource(
                module, moduleRelative, resourceRelative,
                "This resource is preserved in manual inputs because the target resource schema or loader integration has not been validated.",
                findings
        );
    }

    private static Destination preserveManualResource(
            ModuleModel module,
            String moduleRelative,
            String resourceRelative,
            String reason,
            List<MigrationFinding> findings
    ) {
        findings.add(finding(
                MigrationFinding.Severity.BLOCKER,
                "RESOURCE_SCHEMA_MIGRATION_REQUIRED",
                reason,
                moduleRelative,
                resourceRelative
        ));
        return new Destination(
                join("1N0F-MANUAL-INPUTS/resources", safeModuleName(module), moduleRelative),
                false
        );
    }

    private static Destination manualInput(ModuleModel module, String moduleRelative) {
        String path = join("1N0F-MANUAL-INPUTS/source", safeModuleName(module), moduleRelative);
        return new Destination(path, false);
    }

    private static boolean hasRelevantSource(ProjectSnapshot snapshot, ModuleModel module) {
        String root = normalizeModuleRoot(module.relativeRoot());
        for (ProjectFile file : snapshot.files()) {
            ModuleModel owner = moduleFor(file.relativePath(), snapshot.modules());
            if (owner == null || !root.equals(normalizeModuleRoot(owner.relativeRoot()))) {
                continue;
            }
            String relative = relativeToModule(file.relativePath(), module.relativeRoot());
            if (relative == null) {
                continue;
            }
            if (file.kind() == FileKind.JAVA || file.kind() == FileKind.KOTLIN
                    || relative.startsWith("src/")) {
                return true;
            }
        }
        return false;
    }

    private static ModuleModel moduleFor(String filePath, List<ModuleModel> modules) {
        return modules.stream()
                .filter(module -> {
                    String root = normalizeModuleRoot(module.relativeRoot());
                    return root.isEmpty() || filePath.equals(root) || filePath.startsWith(root + "/");
                })
                .max(Comparator.comparingInt(module -> normalizeModuleRoot(module.relativeRoot()).length()))
                .orElse(null);
    }

    private static String relativeToModule(String filePath, String moduleRoot) {
        String root = normalizeModuleRoot(moduleRoot);
        if (root.isEmpty()) {
            return filePath;
        }
        if (!filePath.startsWith(root + "/")) {
            return null;
        }
        return filePath.substring(root.length() + 1);
    }

    private static String normalizeModuleRoot(String value) {
        return value == null || value.equals(".") ? "" : value.replace('\\', '/');
    }

    private static String normalizeRelativeDirectory(String value) {
        return Path.of(value).normalize().toString().replace('\\', '/');
    }

    private static String safeModuleName(ModuleModel module) {
        String root = normalizeModuleRoot(module.relativeRoot());
        return root.isEmpty() ? module.name() : root.replace('/', '_');
    }

    private static String join(String first, String second) {
        return normalizeRelativeDirectory(first + "/" + second);
    }

    private static String join(String first, String second, String third) {
        return normalizeRelativeDirectory(first + "/" + second + "/" + third);
    }

    private static MigrationFinding finding(
            MigrationFinding.Severity severity,
            String code,
            String message,
            String path,
            String symbol
    ) {
        return new MigrationFinding(severity, code, message, path, symbol);
    }

    private record Destination(String path, boolean transformJava) {
    }

    public record SelectedFile(ProjectFile sourceFile, String outputPath, boolean transformJava) {
        public SelectedFile(ProjectFile sourceFile, String outputPath) {
            this(sourceFile, outputPath, sourceFile.kind() == FileKind.JAVA);
        }
    }

    public record Selection(
            List<SelectedFile> files,
            List<ModuleModel> sourceModules,
            List<String> omittedModules,
            List<MigrationFinding> findings
    ) {
        public Selection {
            files = List.copyOf(files);
            sourceModules = List.copyOf(sourceModules);
            omittedModules = List.copyOf(omittedModules);
            findings = List.copyOf(findings);
        }
    }
}
