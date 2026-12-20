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
        if (!layout.roleBased()) {
            List<SelectedFile> files = snapshot.files().stream()
                    .map(file -> new SelectedFile(file, file.relativePath()))
                    .toList();
            return new Selection(files, List.of(), List.of(), List.of());
        }

        List<MigrationFinding> findings = new ArrayList<>();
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
            if (module == null || !layout.sourceModuleRoles().contains(module.role())) {
                continue;
            }

            String destination = destinationFor(file, module, layout, findings);
            if (destination == null) {
                continue;
            }
            String collisionKey = destination.toLowerCase(Locale.ROOT);
            SelectedFile candidate = new SelectedFile(file, destination);
            SelectedFile previous = destinations.putIfAbsent(collisionKey, candidate);
            if (previous != null && !previous.sourceFile().sha256().equals(file.sha256())) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_OUTPUT_COLLISION",
                        "Two selected source files map to the same target path with different contents.",
                        file.relativePath(),
                        previous.sourceFile().relativePath() + " -> " + previous.outputPath()
                ));
            }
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

    private static String destinationFor(
            ProjectFile file,
            ModuleModel module,
            ProjectLayoutProfile layout,
            List<MigrationFinding> findings
    ) {
        String moduleRelative = relativeToModule(file.relativePath(), module.relativeRoot());
        if (moduleRelative == null || moduleRelative.isBlank()) {
            return null;
        }

        if (module.buildFiles().contains(file.relativePath())
                || moduleRelative.equals("gradle.properties")) {
            return join("1N0F-MANUAL-INPUTS/build", safeModuleName(module), fileName(moduleRelative));
        }

        String lower = moduleRelative.toLowerCase(Locale.ROOT);
        if (lower.endsWith("meta-inf/neoforge.mods.toml")) {
            return join("1N0F-MANUAL-INPUTS/metadata", safeModuleName(module), "META-INF/neoforge.mods.toml");
        }

        if (file.kind() == FileKind.JAVA || file.kind() == FileKind.KOTLIN) {
            for (String sourceSet : layout.sourceSets()) {
                String prefix = "src/" + sourceSet + "/java/";
                if (moduleRelative.startsWith(prefix)) {
                    return join(layout.javaDestination(), moduleRelative.substring(prefix.length()));
                }
            }
        }

        for (String sourceSet : layout.sourceSets()) {
            String prefix = "src/" + sourceSet + "/resources/";
            if (moduleRelative.startsWith(prefix)) {
                return join(layout.resourceDestination(), moduleRelative.substring(prefix.length()));
            }
        }

        for (String generatedRoot : layout.generatedResourceRoots()) {
            String prefix = normalizeRelativeDirectory(generatedRoot) + "/";
            if (moduleRelative.startsWith(prefix)) {
                String relative = moduleRelative.substring(prefix.length());
                if (file.kind() == FileKind.JAVA || file.kind() == FileKind.KOTLIN) {
                    findings.add(finding(
                            MigrationFinding.Severity.BLOCKER,
                            "GENERATED_SOURCE_NOT_SUPPORTED",
                            "Generated Java/Kotlin sources require an explicit source-generation migration rule.",
                            file.relativePath(),
                            generatedRoot
                    ));
                    return null;
                }
                return join(layout.resourceDestination(), relative);
            }
        }
        return null;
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

    private static String fileName(String path) {
        int separator = path.lastIndexOf('/');
        return separator < 0 ? path : path.substring(separator + 1);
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

    public record SelectedFile(ProjectFile sourceFile, String outputPath) {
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
