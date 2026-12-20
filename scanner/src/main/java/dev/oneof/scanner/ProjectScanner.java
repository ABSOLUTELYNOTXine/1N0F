package dev.oneof.scanner;

import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.ModuleModel;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.core.model.ModuleRole;
import dev.oneof.core.model.ScanIssue;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ProjectScanner {
    private static final Pattern VERSION_CATALOG_PLUGIN_ALIAS = Pattern.compile("\\blibs\\.plugins\\.([A-Za-z0-9_-]+)\\b");
    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of(
            ".git", ".gradle", ".idea", ".vscode", "build", "out", "target",
            "bin", "node_modules", "run", "logs", "cache"
    );

    public ProjectSnapshot scan(Path projectRoot) throws IOException {
        Path root = projectRoot.toRealPath();
        if (!Files.isDirectory(root)) {
            throw new IOException("Project path is not a directory: " + root);
        }

        List<ProjectFile> files = new ArrayList<>();
        List<ScanIssue> issues = new ArrayList<>();
        Map<String, ModuleBuilder> modules = new LinkedHashMap<>();

        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                if (!directory.equals(root) && EXCLUDED_DIRECTORIES.contains(directory.getFileName().toString())) {
                    issues.add(new ScanIssue(
                            ScanIssue.Severity.INFO,
                            "DIRECTORY_EXCLUDED",
                            "Excluded generated output or local cache directory.",
                            relative(root, directory)
                    ));
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                String relative = relative(root, file);
                if (attributes.isSymbolicLink()) {
                    issues.add(new ScanIssue(
                            ScanIssue.Severity.WARNING,
                            "SYMLINK_SKIPPED",
                            "Symbolic links are not followed or copied by the scanner.",
                            relative
                    ));
                    return FileVisitResult.CONTINUE;
                }
                if (!attributes.isRegularFile()) {
                    return FileVisitResult.CONTINUE;
                }

                String moduleRoot = findModuleRoot(root, file.getParent());
                String moduleName = moduleName(root, moduleRoot);
                String sourceSet = sourceSet(root, file);
                String moduleKey = moduleRoot;
                ModuleBuilder module = modules.computeIfAbsent(moduleKey, ignored -> new ModuleBuilder(moduleName, moduleRoot));

                if (isBuildFile(file)) {
                    module.buildFiles.add(relative);
                    module.observeBuildFile(
                            Files.readString(file, java.nio.charset.StandardCharsets.UTF_8),
                            root
                    );
                }

                String sourceRoot = sourceRoot(root, file);
                if (sourceRoot != null) {
                    module.sourceRoots.add(sourceRoot);
                }
                String resourceRoot = resourceRoot(root, file);
                if (resourceRoot != null) {
                    module.resourceRoots.add(resourceRoot);
                }

                files.add(new ProjectFile(
                        relative,
                        classify(file, relative),
                        attributes.size(),
                        sha256(file),
                        moduleName,
                        sourceSet
                ));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exception) {
                issues.add(new ScanIssue(
                        ScanIssue.Severity.WARNING,
                        "FILE_UNREADABLE",
                        exception.getMessage() == null ? "File could not be read." : exception.getMessage(),
                        relative(root, file)
                ));
                return FileVisitResult.CONTINUE;
            }
        });

        if (modules.isEmpty()) {
            modules.put(".", new ModuleBuilder(root.getFileName().toString(), "."));
        }

        files.sort(Comparator.comparing(ProjectFile::relativePath));
        List<ModuleModel> moduleModels = modules.values().stream()
                .sorted(Comparator.comparing(builder -> builder.name))
                .map(ModuleBuilder::build)
                .toList();

        if (files.isEmpty()) {
            issues.add(new ScanIssue(
                    ScanIssue.Severity.WARNING,
                    "EMPTY_PROJECT",
                    "No regular project files were found within the scan boundary.",
                    ""
            ));
        }

        return new ProjectSnapshot(root, Instant.now(), files, moduleModels, issues);
    }

    private static String relative(Path root, Path path) {
        if (root.equals(path)) {
            return ".";
        }
        return root.relativize(path).toString().replace('\\', '/');
    }

    private static boolean isBuildFile(Path file) {
        String name = file.getFileName().toString();
        return name.equals("build.gradle") || name.equals("build.gradle.kts");
    }

    private static String findModuleRoot(Path root, Path directory) {
        Path current = directory;
        while (current != null && current.startsWith(root)) {
            if (Files.isRegularFile(current.resolve("build.gradle"))
                    || Files.isRegularFile(current.resolve("build.gradle.kts"))) {
                return relative(root, current);
            }
            if (current.getFileName() != null && current.getFileName().toString().equals("src")) {
                Path candidate = current.getParent();
                if (candidate != null && candidate.startsWith(root)) {
                    return relative(root, candidate);
                }
            }
            if (current.equals(root)) {
                break;
            }
            current = current.getParent();
        }
        return ".";
    }

    private static ModuleRole detectModuleRole(String buildConfiguration, Path moduleRoot) throws IOException {
        if (isGradleBuildLogicModule(moduleRoot)) {
            return ModuleRole.BUILD_LOGIC;
        }
        String normalized = (buildConfiguration + "\n" + resolveVersionCatalogPluginIds(buildConfiguration, moduleRoot))
                .toLowerCase(Locale.ROOT);
        boolean common = normalized.contains("multiloader-common");
        boolean fabric = normalized.contains("fabric-loom") || normalized.contains("net.fabricmc.fabric-loom");
        boolean neoforge = normalized.contains("net.neoforged.moddev")
                || normalized.contains("net.neoforged.gradle")
                || normalized.contains("net.neoforged:neoforge");
        boolean forge = normalized.contains("net.minecraftforge.gradle")
                || normalized.contains("forgegradle")
                || normalized.contains("net.minecraftforge:forge");

        if (common) {
            return fabric || forge ? ModuleRole.UNKNOWN : ModuleRole.COMMON;
        }

        int matches = (fabric ? 1 : 0) + (neoforge ? 1 : 0) + (forge ? 1 : 0);
        if (matches != 1) {
            return ModuleRole.UNKNOWN;
        }
        if (fabric) {
            return ModuleRole.FABRIC;
        }
        return neoforge ? ModuleRole.NEOFORGE : ModuleRole.FORGE;
    }

    private static boolean isGradleBuildLogicModule(Path moduleRoot) {
        Path name = moduleRoot.getFileName();
        Path parent = moduleRoot.getParent();
        if (name == null || parent == null || !name.toString().equalsIgnoreCase("buildSrc")) {
            return false;
        }
        return Files.isRegularFile(parent.resolve("settings.gradle"))
                || Files.isRegularFile(parent.resolve("settings.gradle.kts"))
                || Files.isRegularFile(parent.resolve("build.gradle"))
                || Files.isRegularFile(parent.resolve("build.gradle.kts"));
    }

    private static String resolveVersionCatalogPluginIds(String buildConfiguration, Path moduleRoot) throws IOException {
        Set<String> aliases = new LinkedHashSet<>();
        Matcher matcher = VERSION_CATALOG_PLUGIN_ALIAS.matcher(buildConfiguration);
        while (matcher.find()) {
            aliases.add(matcher.group(1));
        }
        if (aliases.isEmpty()) {
            return "";
        }

        Path catalogPath = findVersionCatalog(moduleRoot);
        if (catalogPath == null) {
            return "";
        }

        TomlParseResult catalog = Toml.parse(catalogPath);
        if (catalog.hasErrors()) {
            return "";
        }
        TomlTable plugins = catalog.getTable("plugins");
        if (plugins == null) {
            return "";
        }

        StringBuilder pluginIds = new StringBuilder();
        for (String alias : aliases) {
            TomlTable plugin = plugins.getTable(alias);
            if (plugin == null) {
                continue;
            }
            String id = plugin.getString("id");
            if (id != null && !id.isBlank()) {
                pluginIds.append('\n').append(id);
            }
        }
        return pluginIds.toString();
    }

    private static Path findVersionCatalog(Path moduleRoot) {
        Path current = moduleRoot;
        while (current != null) {
            Path candidate = current.resolve("gradle").resolve("libs.versions.toml");
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return null;
    }

    private static String moduleName(Path root, String moduleRoot) {
        if (moduleRoot.equals(".")) {
            return root.getFileName() == null ? "project" : root.getFileName().toString();
        }
        return Path.of(moduleRoot).getFileName().toString();
    }

    private static String sourceSet(Path root, Path file) {
        Path relative = root.relativize(file);
        for (int index = 0; index + 2 < relative.getNameCount(); index++) {
            if (relative.getName(index).toString().equals("src")) {
                String candidate = relative.getName(index + 1).toString();
                String rootKind = relative.getName(index + 2).toString();
                if (rootKind.equals("java") || rootKind.equals("resources")) {
                    return candidate;
                }
            }
        }
        return "";
    }

    private static String sourceRoot(Path root, Path file) {
        Path relative = root.relativize(file);
        for (int index = 0; index + 2 < relative.getNameCount(); index++) {
            if (relative.getName(index).toString().equals("src")
                    && relative.getName(index + 2).toString().equals("java")) {
                return relative.subpath(0, index + 3).toString().replace('\\', '/');
            }
        }
        return null;
    }

    private static String resourceRoot(Path root, Path file) {
        Path relative = root.relativize(file);
        for (int index = 0; index + 2 < relative.getNameCount(); index++) {
            if (relative.getName(index).toString().equals("src")
                    && relative.getName(index + 2).toString().equals("resources")) {
                return relative.subpath(0, index + 3).toString().replace('\\', '/');
            }
        }
        return null;
    }

    private static FileKind classify(Path file, String relative) {
        String name = file.getFileName().toString().toLowerCase();
        String normalized = relative.toLowerCase().replace('\\', '/');
        if (normalized.endsWith("/meta-inf/accesstransformer.cfg")
                || normalized.equals("meta-inf/accesstransformer.cfg")) {
            return FileKind.ACCESS_TRANSFORMER;
        }
        if (name.endsWith(".json") && (name.contains("mixin") || name.contains("mixins"))) {
            return FileKind.MIXIN_CONFIG;
        }
        boolean resourcePath = normalized.contains("/resources/") || normalized.startsWith("resources/");
        boolean gradleScript = name.endsWith(".gradle") || name.endsWith(".gradle.kts");
        boolean moduleGradleProperties = name.equals("gradle.properties")
                && (normalized.indexOf('/') < 0 || normalized.indexOf('/') == normalized.lastIndexOf('/'));
        if (!resourcePath && (gradleScript || moduleGradleProperties)) return FileKind.GRADLE;
        if (name.endsWith(".java")) return FileKind.JAVA;
        if (name.endsWith(".kt") || name.endsWith(".kts")) return FileKind.KOTLIN;
        if (name.endsWith(".toml")) return FileKind.TOML;
        if (name.endsWith(".json")) return FileKind.JSON;
        if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")
                || name.endsWith(".webp") || name.endsWith(".tga")) return FileKind.TEXTURE;
        if (name.endsWith(".nbt") || name.endsWith(".snbt")) return FileKind.NBT;
        if (name.endsWith(".jar") || name.endsWith(".zip") || name.endsWith(".class")
                || name.endsWith(".dat") || name.endsWith(".bin")) return FileKind.BINARY;
        if (normalized.contains("/resources/") || normalized.startsWith("resources/")) return FileKind.RESOURCE;
        return FileKind.OTHER;
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(file)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    if (read > 0) digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable in this Java runtime.", exception);
        }
    }

    private static final class ModuleBuilder {
        private final String name;
        private final String root;
        private final Set<String> sourceRoots = new LinkedHashSet<>();
        private final Set<String> resourceRoots = new LinkedHashSet<>();
        private final Set<String> buildFiles = new LinkedHashSet<>();
        private ModuleRole role = ModuleRole.UNKNOWN;
        private boolean roleConflict;

        private ModuleBuilder(String name, String root) {
            this.name = name;
            this.root = root;
        }

        private void observeBuildFile(String contents, Path projectRoot) throws IOException {
            ModuleRole detected = detectModuleRole(contents, projectRoot.resolve(root));
            if (detected == ModuleRole.UNKNOWN || roleConflict) {
                return;
            }
            if (role == ModuleRole.UNKNOWN) {
                role = detected;
            } else if (role != detected) {
                role = ModuleRole.UNKNOWN;
                roleConflict = true;
            }
        }

        private ModuleModel build() {
            return new ModuleModel(
                    name,
                    root,
                    sourceRoots.stream().sorted().toList(),
                    resourceRoots.stream().sorted().toList(),
                    buildFiles.stream().sorted().toList(),
                    role
            );
        }
    }
}
