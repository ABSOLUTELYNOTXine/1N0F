package dev.oneof.migrator;

import dev.oneof.core.model.FileKind;
import dev.oneof.core.model.DependencyMapping;
import dev.oneof.core.model.ForgeBuildProfile;
import dev.oneof.core.model.ForgeDependency;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.ModDependencyMapping;
import dev.oneof.core.model.ModuleModel;
import dev.oneof.core.model.ModuleRole;
import dev.oneof.core.model.ProjectFile;
import dev.oneof.core.model.ProjectSnapshot;
import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ForgeBuildGenerator {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z0-9_.-]+)}");
    private static final Pattern QUOTED_COORDINATE =
            Pattern.compile("['\\\"]([A-Za-z0-9_.-]+):([A-Za-z0-9_.-]+):([^'\\\"]+)['\\\"]");
    private static final Pattern NAMED_COORDINATE = Pattern.compile(
            "\\b([A-Za-z][A-Za-z0-9]*)\\s+group\\s*:\\s*['\\\"]([^'\\\"]+)['\\\"]"
                    + "\\s*,\\s*name\\s*:\\s*['\\\"]([^'\\\"]+)['\\\"]"
                    + "\\s*,\\s*version\\s*:\\s*['\\\"]([^'\\\"]+)['\\\"]"
    );
    private static final Pattern CATALOG_DEPENDENCY = Pattern.compile(
            "\\b(implementation|api|compileOnlyApi|compileOnly|runtimeOnly|annotationProcessor|"
                    + "modImplementation|modCompileOnly|modApi|testImplementation)\\s*\\(?\\s*"
                    + "(?:rootProject\\.)?libs\\.([A-Za-z0-9_.-]+)"
    );

    public BuildPlan plan(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            MigrationProfile profile
    ) throws IOException {
        ForgeBuildProfile build = profile.forgeBuild();
        if (build == null) {
            return BuildPlan.disabled();
        }

        List<MigrationFinding> findings = new ArrayList<>();
        Properties properties = readProjectProperties(snapshot, selection, build, findings);
        if (findings.stream().anyMatch(item -> item.code().equals("METADATA_PROPERTY_PATH_INVALID")
                || item.code().equals("SOURCE_BUILD_PROPERTY_CONFLICT"))) {
            return new BuildPlan(true, false, "", List.of(), List.of(), List.of(), findings);
        }
        ProjectFile metadataFile = selection.files().stream()
                .map(ProjectLayoutSelector.SelectedFile::sourceFile)
                .filter(file -> file.kind() == FileKind.TOML
                        && file.relativePath().toLowerCase(java.util.Locale.ROOT).endsWith("neoforge.mods.toml"))
                .findFirst()
                .orElse(null);

        if (metadataFile == null) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "FORGE_BUILD_METADATA_SOURCE_MISSING",
                    "The selected source modules do not contain a NeoForge mod metadata file from which Forge mods.toml can be generated.",
                    "",
                    "neoforge.mods.toml"
            ));
            return new BuildPlan(true, false, "", List.of(), List.of(), List.of(), findings);
        }

        String rawMetadata = Files.readString(snapshot.root().resolve(metadataFile.relativePath()), StandardCharsets.UTF_8);
        TomlParseResult parsed = Toml.parse(resolvePlaceholders(rawMetadata, properties));
        if (parsed.hasErrors()) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "FORGE_BUILD_METADATA_PARSE_ERROR",
                    "NeoForge metadata could not be resolved into valid TOML before Forge metadata generation: "
                            + parsed.errors().stream().map(Object::toString).limit(4).toList(),
                    metadataFile.relativePath(),
                    ""
            ));
            return new BuildPlan(true, false, "", List.of(), List.of(), List.of(), findings);
        }

        TomlArray sourceMods = parsed.getArray("mods");
        if (sourceMods == null || sourceMods.size() == 0) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "FORGE_BUILD_MOD_ENTRY_MISSING",
                    "The source metadata has no [[mods]] table.",
                    metadataFile.relativePath(),
                    "mods"
            ));
            return new BuildPlan(true, false, "", List.of(), List.of(), List.of(), findings);
        }

        List<ModMetadata> mods = new ArrayList<>();
        Set<String> uniqueModIds = new LinkedHashSet<>();
        for (int index = 0; index < sourceMods.size(); index++) {
            TomlTable sourceMod = sourceMods.getTable(index);
            String modId = resolvedValue(sourceMod.getString("modId"), properties, "mod_id");
            String version = build.modVersionOverride().isBlank()
                    ? resolvedValue(sourceMod.getString("version"), properties, "mod_version")
                    : build.modVersionOverride();
            String displayName = resolvedValue(sourceMod.getString("displayName"), properties, "mod_name");
            String license = resolvedValue(parsed.getString("license"), properties, "mod_license");
            String authors = resolvedValue(sourceMod.getString("authors"), properties, "mod_authors");
            String description = resolvedValue(sourceMod.getString("description"), properties, "mod_description");

            if (!validModId(modId)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "FORGE_BUILD_MOD_ID_INVALID",
                        "A source mod id is missing or is not a valid lower-case Minecraft mod identifier.",
                        metadataFile.relativePath(),
                        String.valueOf(modId)
                ));
                continue;
            }
            if (!uniqueModIds.add(modId)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "FORGE_BUILD_MOD_ID_DUPLICATE",
                        "The source metadata declares the same mod id more than once.",
                        metadataFile.relativePath(),
                        modId
                ));
                continue;
            }

            addMissingMetadataFinding(findings, metadataFile.relativePath(), modId, "version", version);
            addMissingMetadataFinding(findings, metadataFile.relativePath(), modId, "displayName", displayName);
            addMissingMetadataFinding(findings, metadataFile.relativePath(), modId, "license", license);
            addMissingMetadataFinding(findings, metadataFile.relativePath(), modId, "authors", authors);
            addMissingMetadataFinding(findings, metadataFile.relativePath(), modId, "description", description);

            List<ModDependencyMapping> mappedModDependencies = collectSourceModDependencyMappings(
                    parsed, modId, metadataFile.relativePath(), build, findings);
            if (isComplete(version, displayName, license, authors, description)) {
                mods.add(new ModMetadata(
                        modId, version, displayName, license, authors, description, mappedModDependencies));
            }
        }

        boolean invalidModMetadata = findings.stream().anyMatch(item ->
                item.code().equals("FORGE_BUILD_METADATA_INCOMPLETE")
                        || item.code().equals("FORGE_BUILD_MOD_ID_INVALID")
                        || item.code().equals("FORGE_BUILD_MOD_ID_DUPLICATE"));
        if (mods.isEmpty() || invalidModMetadata) {
            return new BuildPlan(true, false, "", mods, List.of(), List.of(), findings);
        }

        boolean targetMetadataCollision = selection.files().stream()
                .anyMatch(selected -> selected.outputPath().equals("src/main/resources/META-INF/mods.toml"));
        if (targetMetadataCollision) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "FORGE_BUILD_OUTPUT_PATH_COLLISION",
                    "A selected source resource already occupies META-INF/mods.toml; generated target metadata cannot safely replace it.",
                    "src/main/resources/META-INF/mods.toml",
                    "mods.toml"
            ));
            return new BuildPlan(true, false, "", mods, List.of(), List.of(), findings);
        }

        String group = firstNonBlank(properties.getProperty("mod_group_id"), properties.getProperty("group"),
                mods.getFirst().modId());
        if (!group.matches("[A-Za-z0-9_.-]+")) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "FORGE_BUILD_GROUP_INVALID",
                    "The source group id contains characters that cannot be represented safely in the generated Gradle build.",
                    metadataFile.relativePath(),
                    group
            ));
            return new BuildPlan(true, false, group, mods, List.of(), List.of(), findings);
        }

        List<SourceDependency> sourceDependencies = collectSourceDependencies(snapshot, selection, build, findings);
        List<ForgeDependency> approvedDependencies = approvedTargetDependencies(sourceDependencies, build);
        return new BuildPlan(true, true, group, mods, sourceDependencies, approvedDependencies, findings);
    }

    public void generate(Path targetRoot, MigrationProfile profile, BuildPlan plan) throws IOException {
        if (!plan.configured() || !plan.metadataReady()) {
            return;
        }
        ForgeBuildProfile build = profile.forgeBuild();
        ModMetadata primary = plan.mods().getFirst();
        String modIds = plan.mods().stream()
                .map(mod -> "                \"" + mod.modId() + "\" {\n"
                        + "                    source sourceSets.main\n"
                        + "                }")
                .collect(java.util.stream.Collectors.joining("\n"));
        String dependencyLines = plan.approvedDependencies().stream()
                .map(dependency -> "    " + dependency.configuration() + " "
                        + targetDependencyNotation(dependency))
                .collect(java.util.stream.Collectors.joining("\n"));
        String extraRepositories = plan.approvedDependencies().stream()
                .map(ForgeDependency::repositoryUrl)
                .filter(url -> !url.isBlank())
                .distinct()
                .map(url -> "    maven { url = '" + escapeGroovySingleQuoted(url) + "' }")
                .collect(java.util.stream.Collectors.joining("\n"));

        writeNewFile(targetRoot, "settings.gradle", settingsFile(primary, profile));
        writeNewFile(targetRoot, "gradle.properties", propertiesFile(primary, plan, profile));
        writeNewFile(targetRoot, "build.gradle",
                buildFile(profile, modIds, dependencyLines, extraRepositories));
        writeNewFile(targetRoot, "gradle/wrapper/gradle-wrapper.properties",
                wrapperProperties(build.gradleVersion()));
        copyResource("/gradle-wrapper/gradle-wrapper.jar",
                targetRoot.resolve("gradle/wrapper/gradle-wrapper.jar"));
        copyResource("/gradle-wrapper/gradlew", targetRoot.resolve("gradlew"));
        copyResource("/gradle-wrapper/gradlew.bat", targetRoot.resolve("gradlew.bat"));
        setExecutable(targetRoot.resolve("gradlew"));
        writeNewFile(targetRoot, "src/main/resources/META-INF/mods.toml",
                modsToml(plan.mods(), build));
        writeNewFile(targetRoot, "1N0F-DEPENDENCIES.md", dependencyReport(plan));
    }

    private static Properties readProjectProperties(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            ForgeBuildProfile build,
            List<MigrationFinding> findings
    ) throws IOException {
        Map<String, ProjectFile> candidates = new LinkedHashMap<>();
        Map<String, ProjectFile> snapshotFiles = new LinkedHashMap<>();
        snapshot.files().forEach(file -> snapshotFiles.put(file.relativePath(), file));

        for (String configuredPath : build.metadataPropertyPaths()) {
            ProjectFile file = snapshotFiles.get(configuredPath);
            if (file == null || file.kind() != FileKind.GRADLE
                    || isBuildLogicInput(snapshot, configuredPath)
                    || !Files.isRegularFile(snapshot.root().resolve(configuredPath),
                    java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "METADATA_PROPERTY_PATH_INVALID",
                        "A profile-declared metadata property input is missing, is not a Gradle properties file, or belongs to build logic.",
                        configuredPath,
                        "gradle.properties"
                ));
                continue;
            }
            candidates.putIfAbsent(configuredPath, file);
        }

        selection.files().stream()
                .map(ProjectLayoutSelector.SelectedFile::sourceFile)
                .filter(file -> file.kind() == FileKind.GRADLE)
                .filter(file -> file.relativePath().equals("gradle.properties")
                        || file.relativePath().endsWith("/gradle.properties"))
                .filter(file -> !isBuildLogicInput(snapshot, file.relativePath()))
                .sorted(java.util.Comparator.comparing(ProjectFile::relativePath))
                .forEach(file -> candidates.putIfAbsent(file.relativePath(), file));

        Properties properties = new Properties();
        Map<String, String> propertySources = new LinkedHashMap<>();
        Set<String> reportedConflicts = new LinkedHashSet<>();
        for (Map.Entry<String, ProjectFile> candidate : candidates.entrySet()) {
            Path path = snapshot.root().resolve(candidate.getKey()).normalize();
            if (!path.startsWith(snapshot.root())
                    || !Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "METADATA_PROPERTY_PATH_INVALID",
                        "A metadata property input could not be read as a regular file inside the source project.",
                        candidate.getKey(),
                        "gradle.properties"
                ));
                continue;
            }
            Properties next = new Properties();
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                next.load(reader);
            }
            for (String key : next.stringPropertyNames()) {
                String value = next.getProperty(key);
                String previous = properties.getProperty(key);
                if (previous == null) {
                    properties.setProperty(key, value);
                    propertySources.put(key, candidate.getKey());
                } else if (!previous.equals(value) && reportedConflicts.add(key)) {
                    findings.add(finding(
                            MigrationFinding.Severity.BLOCKER,
                            "SOURCE_BUILD_PROPERTY_CONFLICT",
                            "Selected source build files define the same metadata property with different values; the generator will not guess which value is authoritative.",
                            candidate.getKey(),
                            key + " also declared in " + propertySources.get(key)
                    ));
                }
            }
        }
        return properties;
    }

    private static String resolvePlaceholders(String source, Properties properties) {
        Matcher matcher = PLACEHOLDER.matcher(source);
        StringBuffer resolved = new StringBuffer();
        while (matcher.find()) {
            String replacement = propertyValue(properties, matcher.group(1));
            if (replacement == null) {
                replacement = matcher.group(0);
            }
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(resolved);
        return resolved.toString();
    }

    private static String resolvedValue(String value, Properties properties, String fallbackKey) {
        if (value == null || value.isBlank()) {
            return firstNonBlank(propertyValue(properties, fallbackKey));
        }
        String resolved = resolvePlaceholders(value, properties);
        if (PLACEHOLDER.matcher(resolved).find()) {
            return firstNonBlank(propertyValue(properties, fallbackKey));
        }
        return resolved.strip();
    }

    private static String propertyValue(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value != null && !value.isBlank()) {
            return value.strip();
        }
        String alias = switch (key) {
            case "license" -> "mod_license";
            case "mod_author" -> "mod_authors";
            case "description" -> "mod_description";
            case "version" -> "mod_version";
            default -> "";
        };
        return alias.isBlank() ? null : firstNonBlank(properties.getProperty(alias));
    }

    private static void addMissingMetadataFinding(
            List<MigrationFinding> findings,
            String path,
            String modId,
            String field,
            String value
    ) {
        if (value == null || value.isBlank() || PLACEHOLDER.matcher(value).find()) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "FORGE_BUILD_METADATA_INCOMPLETE",
                    "The Forge build generator could not resolve a required mod metadata field.",
                    path,
                    modId + ":" + field
            ));
        }
    }

    private static boolean isComplete(String... values) {
        for (String value : values) {
            if (value == null || value.isBlank() || PLACEHOLDER.matcher(value).find()) {
                return false;
            }
        }
        return true;
    }

    private static boolean validModId(String value) {
        return value != null && value.matches("[a-z0-9_]{1,64}");
    }

    private static List<ModDependencyMapping> collectSourceModDependencyMappings(
            TomlParseResult parsed,
            String ownerModId,
            String metadataPath,
            ForgeBuildProfile build,
            List<MigrationFinding> findings
    ) {
        TomlTable dependenciesTable = parsed.getTable("dependencies");
        TomlArray dependencies = dependenciesTable == null ? null : dependenciesTable.getArray(ownerModId);
        if (dependencies == null) {
            return List.of();
        }

        Map<String, ModDependencyMapping> configuredMappings = new LinkedHashMap<>();
        for (ModDependencyMapping mapping : build.modDependencyMappings()) {
            String key = mapping.sourceModId() + "|" + mapping.sourceVersionRange();
            ModDependencyMapping previous = configuredMappings.putIfAbsent(key, mapping);
            if (previous != null && !previous.equals(mapping)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_MOD_DEPENDENCY_MAPPING_AMBIGUOUS",
                        "More than one target mapping was configured for the same source mod id and version range.",
                        "profile",
                        key
                ));
            }
        }

        Map<String, ModDependencyMapping> resolved = new LinkedHashMap<>();
        for (int index = 0; index < dependencies.size(); index++) {
            TomlTable dependency = dependencies.getTable(index);
            if (dependency == null) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_MOD_DEPENDENCY_INVALID",
                        "A NeoForge mod dependency entry is not a valid TOML table.",
                        metadataPath,
                        ownerModId
                ));
                continue;
            }
            String dependencyId = dependency.getString("modId");
            String sourceRange = dependency.getString("versionRange");
            if (dependencyId == null || dependencyId.isBlank()) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_MOD_DEPENDENCY_ID_MISSING",
                        "A NeoForge mod dependency does not declare a modId.",
                        metadataPath,
                        ownerModId
                ));
                continue;
            }
            if (dependencyId.equals("minecraft") || dependencyId.equals("neoforge")
                    || dependencyId.equals("forge")) {
                continue;
            }

            String key = dependencyId + "|" + String.valueOf(sourceRange);
            ModDependencyMapping mapping = configuredMappings.get(key);
            if (mapping == null) {
                boolean knownId = build.modDependencyMappings().stream()
                        .anyMatch(candidate -> candidate.sourceModId().equals(dependencyId));
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        knownId ? "SOURCE_MOD_DEPENDENCY_VERSION_RANGE_UNMAPPED"
                                : "SOURCE_MOD_DEPENDENCY_REQUIRES_TARGET_MAPPING",
                        knownId
                                ? "A target mapping exists for this source mod id, but not for the exact source version range."
                                : "The NeoForge mod dependency has not been mapped to a verified Forge-compatible mod and version range.",
                        metadataPath,
                        ownerModId + " -> " + dependencyId + " (" + sourceRange + ")"
                ));
                continue;
            }
            resolved.putIfAbsent(key, mapping);
        }
        return List.copyOf(resolved.values());
    }

    private static List<SourceDependency> collectSourceDependencies(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            ForgeBuildProfile build,
            List<MigrationFinding> findings
    ) throws IOException {
        Map<String, SourceDependency> found = new LinkedHashMap<>();
        Set<String> allowed = new LinkedHashSet<>();
        build.dependencies().forEach(dependency -> allowed.add(dependency.groupId() + ":"
                + dependency.artifactId() + ":" + dependency.version()));
        if (build.noExternalLibraries()) {
            allowed.addAll(build.excludedSourceDependencyCoordinates());
        }
        Map<String, DependencyMapping> mappings = new LinkedHashMap<>();
        for (DependencyMapping mapping : build.dependencyMappings()) {
            DependencyMapping previous = mappings.putIfAbsent(mapping.sourceCoordinate(), mapping);
            if (previous != null && !previous.equals(mapping)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_DEPENDENCY_MAPPING_AMBIGUOUS",
                        "More than one target mapping was provided for the same source Maven coordinate.",
                        "profile",
                        mapping.sourceCoordinate()
                ));
            }
            allowed.add(mapping.sourceCoordinate());
        }
        VersionCatalogModel catalogs = readVersionCatalogs(snapshot, selection, build, findings);

        for (ProjectLayoutSelector.SelectedFile selected : selection.files()) {
            ProjectFile file = selected.sourceFile();
            if (file.kind() != FileKind.GRADLE || !isGradleScript(file.relativePath())
                    || isBuildLogicInput(snapshot, file.relativePath())) {
                continue;
            }
            String content = Files.readString(snapshot.root().resolve(file.relativePath()), StandardCharsets.UTF_8);
            for (String declaration : dependencyDeclarations(content)) {
                collectQuotedDependencies(declaration, file.relativePath(), build, allowed, found, findings);
                collectNamedDependency(declaration, file.relativePath(), build, allowed, found, findings);
                collectCatalogDependencies(declaration, file.relativePath(), build, catalogs, allowed, found, findings);
                if (isDependencyDeclaration(declaration) && !containsRecognizedDependency(declaration)) {
                    findings.add(finding(
                            MigrationFinding.Severity.BLOCKER,
                            "SOURCE_DEPENDENCY_DECLARATION_REQUIRES_REVIEW",
                            "A source build dependency declaration could not be converted into a verified target coordinate.",
                            file.relativePath(),
                            declaration.strip()
                    ));
                }
            }
        }
        return List.copyOf(found.values());
    }

    private static List<ForgeDependency> approvedTargetDependencies(
            List<SourceDependency> sourceDependencies,
            ForgeBuildProfile build
    ) {
        if (build.noExternalLibraries()) {
            return List.of();
        }
        Map<String, ForgeDependency> approved = new LinkedHashMap<>();
        for (ForgeDependency dependency : build.dependencies()) {
            String key = dependency.configuration() + "|" + dependency.groupId() + ":"
                    + dependency.artifactId() + ":" + dependency.version() + "|" + dependency.repositoryUrl();
            approved.putIfAbsent(key, dependency);
        }

        Map<String, DependencyMapping> mappings = new LinkedHashMap<>();
        build.dependencyMappings().forEach(mapping -> mappings.putIfAbsent(mapping.sourceCoordinate(), mapping));
        for (SourceDependency source : sourceDependencies) {
            DependencyMapping mapping = mappings.get(source.coordinate());
            if (mapping == null) {
                continue;
            }
            ForgeDependency target = mapping.targetDependency(source.configuration());
            String key = target.configuration() + "|" + mapping.targetCoordinate() + "|" + target.repositoryUrl();
            approved.putIfAbsent(key, target);
        }
        return List.copyOf(approved.values());
    }

    private static List<String> dependencyDeclarations(String buildScript) {
        List<String> declarations = new ArrayList<>();
        StringBuilder current = null;
        int parenthesisDepth = 0;

        for (String line : buildScript.split("\\R")) {
            if (current == null) {
                if (!isDependencyDeclaration(line)) {
                    continue;
                }
                current = new StringBuilder(line.strip());
                parenthesisDepth = parenthesisBalance(line);
            } else {
                current.append(' ').append(line.strip());
                parenthesisDepth += parenthesisBalance(line);
            }

            if (parenthesisDepth <= 0) {
                declarations.add(current.toString());
                current = null;
                parenthesisDepth = 0;
            }
        }
        if (current != null) {
            declarations.add(current.toString());
        }
        return List.copyOf(declarations);
    }

    private static int parenthesisBalance(String line) {
        int balance = 0;
        char quote = 0;
        boolean escaped = false;
        for (int index = 0; index < line.length(); index++) {
            char character = line.charAt(index);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == quote) {
                    quote = 0;
                }
                continue;
            }
            if (character == '/' && index + 1 < line.length() && line.charAt(index + 1) == '/') {
                break;
            }
            if (character == '\'' || character == '"') {
                quote = character;
            } else if (character == '(') {
                balance++;
            } else if (character == ')') {
                balance--;
            }
        }
        return balance;
    }

    private static VersionCatalogModel readVersionCatalogs(
            ProjectSnapshot snapshot,
            ProjectLayoutSelector.Selection selection,
            ForgeBuildProfile build,
            List<MigrationFinding> findings
    ) throws IOException {
        VersionCatalogModel model = new VersionCatalogModel();
        Map<String, ProjectFile> files = new LinkedHashMap<>();
        snapshot.files().forEach(file -> files.put(file.relativePath(), file));
        Set<String> paths = new LinkedHashSet<>();

        for (ProjectLayoutSelector.SelectedFile selected : selection.files()) {
            String candidate = selected.sourceFile().relativePath();
            if (isVersionCatalogPath(candidate)
                    && !isBuildLogicInput(snapshot, candidate)
                    && files.containsKey(candidate)) {
                paths.add(candidate);
            }
        }
        paths.addAll(build.dependencyCatalogPaths());

        for (String catalogPath : paths) {
            ProjectFile file = files.get(catalogPath);
            Path absolute = snapshot.root().resolve(catalogPath).normalize();
            if (!isVersionCatalogPath(catalogPath)
                    || file == null || file.kind() != FileKind.TOML
                    || isBuildLogicInput(snapshot, catalogPath)
                    || !absolute.startsWith(snapshot.root())
                    || !Files.isRegularFile(absolute, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_VERSION_CATALOG_INPUT_INVALID",
                        "A selected Gradle version catalog is missing, outside the project, or is not a regular TOML file.",
                        catalogPath,
                        "gradle/libs.versions.toml"
                ));
                model.invalidCatalogPaths.add(catalogPath);
                continue;
            }

            TomlParseResult parsed = Toml.parse(absolute);
            if (parsed.hasErrors()) {
                findings.add(finding(
                        MigrationFinding.Severity.BLOCKER,
                        "SOURCE_VERSION_CATALOG_PARSE_ERROR",
                        "The selected Gradle version catalog contains TOML errors and cannot be used to resolve dependency aliases: "
                                + parsed.errors().stream().map(Object::toString).limit(4).toList(),
                        catalogPath,
                        "gradle/libs.versions.toml"
                ));
                model.invalidCatalogPaths.add(catalogPath);
                continue;
            }

            TomlTable versions = parsed.getTable("versions");
            TomlTable libraries = parsed.getTable("libraries");
            TomlTable bundles = parsed.getTable("bundles");
            if (libraries != null) {
                for (String alias : libraries.keySet()) {
                    String normalizedAlias = normalizeCatalogAlias(alias);
                    CatalogLibrary library = readCatalogLibrary(alias, libraries, versions);
                    CatalogLibrary previous = model.libraries.putIfAbsent(normalizedAlias, library);
                    if (previous != null && !previous.equals(library)) {
                        model.ambiguousLibraries.add(normalizedAlias);
                    }
                }
            }
            if (bundles != null) {
                for (String alias : bundles.keySet()) {
                    String normalizedAlias = normalizeCatalogAlias(alias);
                    List<String> members = new ArrayList<>();
                    TomlArray values = bundles.getArray(alias);
                    if (values != null) {
                        for (int index = 0; index < values.size(); index++) {
                            String member = values.getString(index);
                            if (member != null && !member.isBlank()) {
                                members.add(normalizeCatalogAlias(member));
                            }
                        }
                    }
                    List<String> previous = model.bundles.putIfAbsent(normalizedAlias, List.copyOf(members));
                    if (previous != null && !previous.equals(members)) {
                        model.ambiguousBundles.add(normalizedAlias);
                    }
                }
            }
        }
        return model;
    }

    private static boolean isVersionCatalogPath(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String normalized = value.replace('\\', '/');
        try {
            Path path = Path.of(normalized).normalize();
            return !path.isAbsolute()
                    && !path.startsWith("..")
                    && normalized.equals(path.toString().replace('\\', '/'))
                    && (normalized.equals("gradle/libs.versions.toml")
                    || normalized.endsWith("/gradle/libs.versions.toml"));
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static CatalogLibrary readCatalogLibrary(
            String alias,
            TomlTable libraries,
            TomlTable versions
    ) {
        if (libraries.isString(alias)) {
            return catalogLibraryFromCoordinate(
                    libraries.getString(alias), "catalog shorthand has no exact version");
        }
        TomlTable entry = libraries.getTable(alias);
        if (entry == null) {
            return new CatalogLibrary("", "catalog entry is not a string or library table");
        }

        String module = entry.getString("module");
        String group = entry.getString("group");
        String artifact = entry.getString("name");
        if (module == null || module.isBlank()) {
            module = group != null && !group.isBlank()
                    && artifact != null && !artifact.isBlank()
                    ? group + ":" + artifact : null;
        }
        if (module == null || module.isBlank()) {
            return new CatalogLibrary("", "catalog entry has no module or group/name coordinate");
        }
        String[] parts = module.split(":", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return new CatalogLibrary("", "catalog module must contain exactly group:artifact");
        }

        String version = null;
        if (entry.isString("version")) {
            version = entry.getString("version");
        }
        if (version == null) {
            String versionRef = entry.getString("version.ref");
            if (versionRef != null && versions != null) {
                version = exactVersionValue(versions, versionRef);
                if (version == null) {
                    return new CatalogLibrary("", "version.ref does not resolve to an exact version");
                }
            }
        }
        if (version == null) {
            TomlTable versionTable = entry.getTable("version");
            if (versionTable != null) {
                version = firstNonBlank(
                        versionTable.getString("strictly"),
                        versionTable.getString("require")
                );
                if (version == null) {
                    return new CatalogLibrary("", "version constraint is not an exact strictly/require value");
                }
            }
        }
        if (!isExactCatalogVersion(version)) {
            return new CatalogLibrary("", "catalog version is missing or is dynamic/ranged");
        }
        return new CatalogLibrary(parts[0] + ":" + parts[1] + ":" + version, "");
    }

    private static String exactVersionValue(TomlTable versions, String alias) {
        if (versions.isString(alias)) {
            String value = versions.getString(alias);
            return isExactCatalogVersion(value) ? value : null;
        }
        TomlTable version = versions.getTable(alias);
        if (version == null) {
            return null;
        }
        String value = firstNonBlank(version.getString("strictly"), version.getString("require"));
        return isExactCatalogVersion(value) ? value : null;
    }

    private static CatalogLibrary catalogLibraryFromCoordinate(String coordinate, String missingReason) {
        if (coordinate == null) {
            return new CatalogLibrary("", missingReason);
        }
        String[] parts = coordinate.strip().split(":", -1);
        if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank()
                || !isExactCatalogVersion(parts[2])) {
            return new CatalogLibrary("", "catalog shorthand must be an exact group:artifact:version coordinate");
        }
        return new CatalogLibrary(String.join(":", parts), "");
    }

    private static boolean isExactCatalogVersion(String version) {
        return version != null && version.matches("[A-Za-z0-9][A-Za-z0-9._-]*")
                && !version.toLowerCase(java.util.Locale.ROOT).startsWith("latest");
    }

    private static void collectCatalogDependencies(
            String line,
            String sourcePath,
            ForgeBuildProfile build,
            VersionCatalogModel catalogs,
            Set<String> allowed,
            Map<String, SourceDependency> found,
            List<MigrationFinding> findings
    ) {
        Matcher matcher = CATALOG_DEPENDENCY.matcher(line);
        while (matcher.find()) {
            String configuration = matcher.group(1);
            String accessor = matcher.group(2);
            if (accessor.startsWith("bundles.")) {
                String bundleName = accessor.substring("bundles.".length());
                String bundleAlias = normalizeCatalogAlias(bundleName);
                if (catalogs.ambiguousBundles.contains(bundleAlias)) {
                    findings.add(finding(
                            MigrationFinding.Severity.BLOCKER,
                            "SOURCE_VERSION_CATALOG_BUNDLE_AMBIGUOUS",
                            "More than one selected version catalog declares this bundle accessor differently.",
                            sourcePath,
                            "libs.bundles." + bundleName
                    ));
                    continue;
                }
                List<String> members = catalogs.bundles.get(bundleAlias);
                if (members == null || members.isEmpty()) {
                    findings.add(finding(
                            MigrationFinding.Severity.BLOCKER,
                            "SOURCE_VERSION_CATALOG_BUNDLE_UNRESOLVED",
                            "The Gradle bundle accessor does not resolve to a bundle in the selected version catalogs.",
                            sourcePath,
                            "libs.bundles." + bundleName
                    ));
                    continue;
                }
                for (String member : members) {
                    addCatalogLibraryDependency(configuration, member, "libs.bundles." + bundleName,
                            sourcePath, build, catalogs, allowed, found, findings);
                }
            } else {
                addCatalogLibraryDependency(configuration, normalizeCatalogAlias(accessor),
                        "libs." + accessor, sourcePath, build, catalogs, allowed, found, findings);
            }
        }
    }

    private static void addCatalogLibraryDependency(
            String configuration,
            String alias,
            String sourceReference,
            String sourcePath,
            ForgeBuildProfile build,
            VersionCatalogModel catalogs,
            Set<String> allowed,
            Map<String, SourceDependency> found,
            List<MigrationFinding> findings
    ) {
        if (catalogs.ambiguousLibraries.contains(alias)) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "SOURCE_VERSION_CATALOG_ALIAS_AMBIGUOUS",
                    "More than one selected version catalog declares this library accessor differently.",
                    sourcePath,
                    sourceReference
            ));
            return;
        }
        CatalogLibrary library = catalogs.libraries.get(alias);
        if (library == null || !library.problem().isBlank()) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "SOURCE_VERSION_CATALOG_ALIAS_UNRESOLVED",
                    library == null
                            ? "The Gradle library accessor does not resolve to a selected version catalog entry."
                            : "The Gradle library accessor does not resolve to a fixed Maven coordinate: " + library.problem(),
                    sourcePath,
                    sourceReference
            ));
            return;
        }
        String[] coordinate = library.coordinate().split(":", -1);
        addSourceDependency(configuration, coordinate[0], coordinate[1], coordinate[2],
                sourcePath + " via " + sourceReference, build, allowed, found, findings);
    }

    private static String normalizeCatalogAlias(String alias) {
        return alias.replaceAll("[-_.]+", ".");
    }

    private static boolean containsRecognizedDependency(String line) {
        return containsRecognizedCoordinate(line) || CATALOG_DEPENDENCY.matcher(line).find();
    }

    private static void collectQuotedDependencies(
            String line,
            String sourcePath,
            ForgeBuildProfile build,
            Set<String> allowed,
            Map<String, SourceDependency> found,
            List<MigrationFinding> findings
    ) {
        Matcher matcher = QUOTED_COORDINATE.matcher(line);
        while (matcher.find()) {
            addSourceDependency(configurationBefore(line, matcher.start()),
                    matcher.group(1), matcher.group(2), matcher.group(3),
                    sourcePath, build, allowed, found, findings);
        }
    }

    private static void collectNamedDependency(
            String line,
            String sourcePath,
            ForgeBuildProfile build,
            Set<String> allowed,
            Map<String, SourceDependency> found,
            List<MigrationFinding> findings
    ) {
        Matcher matcher = NAMED_COORDINATE.matcher(line);
        if (matcher.find()) {
            addSourceDependency(matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4),
                    sourcePath, build, allowed, found, findings);
        }
    }

    private static void addSourceDependency(
            String configuration,
            String group,
            String artifact,
            String version,
            String sourcePath,
            ForgeBuildProfile build,
            Set<String> allowed,
            Map<String, SourceDependency> found,
            List<MigrationFinding> findings
    ) {
        String coordinate = group + ":" + artifact + ":" + version;
        if (build.noExternalLibraries()
                && build.excludedSourceDependencyCoordinates().contains(coordinate)) {
            String key = sourcePath + "|" + configuration + "|" + coordinate;
            found.putIfAbsent(key, new SourceDependency(
                    configuration, coordinate, sourcePath, "", "NO_LIB_OPTIONAL_EXCLUDED",
                    "The optional integration source files are excluded by this no-library profile."
            ));
            findings.add(finding(
                    MigrationFinding.Severity.WARNING,
                    "OPTIONAL_SOURCE_LIBRARY_EXCLUDED",
                    "This optional source dependency is omitted because its integration is excluded from the no-library Forge target.",
                    sourcePath,
                    coordinate
            ));
            return;
        }
        DependencyMapping mapping = build.dependencyMappings().stream()
                .filter(candidate -> candidate.sourceCoordinate().equals(coordinate))
                .findFirst()
                .orElse(null);
        boolean exactProfileApproval = build.dependencies().stream().anyMatch(dependency ->
                (dependency.groupId() + ":" + dependency.artifactId() + ":" + dependency.version())
                        .equals(coordinate));
        String targetCoordinate = mapping != null
                ? mapping.targetCoordinate()
                : exactProfileApproval ? coordinate : "";
        String resolution = mapping != null
                ? "PROFILE_MAPPING" : exactProfileApproval ? "PROFILE_APPROVED" : "UNMAPPED";
        String rationale = mapping == null ? "" : mapping.rationale();
        String key = sourcePath + "|" + configuration + "|" + coordinate;
        found.putIfAbsent(key, new SourceDependency(
                configuration, coordinate, sourcePath, targetCoordinate, resolution, rationale));
        if (!allowed.contains(coordinate)) {
            findings.add(finding(
                    MigrationFinding.Severity.BLOCKER,
                    "SOURCE_DEPENDENCY_REQUIRES_TARGET_MAPPING",
                    "This source dependency has not been approved or mapped to a target Forge coordinate.",
                    sourcePath,
                    configuration + " " + coordinate
            ));
        }
    }

    private static String configurationBefore(String line, int coordinateStart) {
        String prefix = line.substring(0, coordinateStart);
        Matcher matcher = Pattern.compile("([A-Za-z][A-Za-z0-9]*)\\s*\\(?\\s*$").matcher(prefix);
        return matcher.find() ? matcher.group(1) : "unknown";
    }

    private static boolean isDependencyDeclaration(String line) {
        return Pattern.compile("\\b(implementation|api|compileOnlyApi|compileOnly|runtimeOnly|"
                + "annotationProcessor|modImplementation|modCompileOnly|modApi|testImplementation)\\b")
                .matcher(line).find();
    }

    private static boolean containsRecognizedCoordinate(String line) {
        return QUOTED_COORDINATE.matcher(line).find() || NAMED_COORDINATE.matcher(line).find();
    }

    private static boolean isBuildLogicInput(ProjectSnapshot snapshot, String relativePath) {
        String normalized = relativePath.replace('\\', '/');
        return snapshot.modules().stream()
                .filter(module -> module.role() == ModuleRole.BUILD_LOGIC)
                .anyMatch(module -> {
                    String root = module.relativeRoot() == null
                            ? "" : module.relativeRoot().replace('\\', '/');
                    return !root.isBlank() && (normalized.equals(root) || normalized.startsWith(root + "/"));
                });
    }

    private static boolean isGradleScript(String path) {
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith("build.gradle") || lower.endsWith("build.gradle.kts");
    }

    private static String propertiesFile(ModMetadata primary, BuildPlan plan, MigrationProfile profile) {
        ForgeBuildProfile build = profile.forgeBuild();
        StringBuilder content = new StringBuilder();
        content.append("org.gradle.jvmargs=-Xmx3G -Dfile.encoding=UTF-8\n");
        content.append("org.gradle.daemon=false\n\n");
        content.append("mod_id=").append(primary.modId()).append('\n');
        content.append("mod_name=").append(escapeProperty(primary.displayName())).append('\n');
        content.append("mod_version=").append(escapeProperty(primary.version())).append('\n');
        content.append("mod_group_id=").append(escapeProperty(plan.groupId())).append('\n');
        content.append("mod_license=").append(escapeProperty(primary.license())).append('\n');
        content.append("mod_authors=").append(escapeProperty(primary.authors())).append('\n');
        content.append("mod_description=").append(escapeProperty(primary.description())).append("\n\n");
        content.append("minecraft_version=").append(profile.target().minecraft()).append('\n');
        content.append("minecraft_version_range=").append(build.minecraftVersionRange()).append('\n');
        content.append("forge_version=").append(build.forgeVersion()).append('\n');
        content.append("forge_version_range=").append(build.forgeVersionRange()).append('\n');
        content.append("loader_version_range=").append(build.loaderVersionRange()).append('\n');
        content.append("mapping_channel=").append(build.mappingChannel()).append('\n');
        content.append("mapping_version=").append(build.mappingVersion()).append('\n');
        return content.toString();
    }

    private static String targetDependencyNotation(ForgeDependency dependency) {
        String coordinate = dependency.groupId() + ":" + dependency.artifactId() + ":" + dependency.version();
        String quoted = "\"" + coordinate + "\"";
        return dependency.groupId().equals("curse.maven")
                ? "fg.deobf(" + quoted + ")"
                : quoted;
    }

    private static String buildFile(
            MigrationProfile profile,
            String modIds,
            String dependencyLines,
            String extraRepositories
    ) {
        ForgeBuildProfile build = profile.forgeBuild();
        StringBuilder output = new StringBuilder();
        output.append("plugins {\n")
                .append("    id 'net.minecraftforge.gradle' version '")
                .append(escapeGroovySingleQuoted(build.forgeGradlePluginVersion())).append("'\n")
                .append("}\n\n");
        output.append("group = mod_group_id\n");
        output.append("version = mod_version\n\n");
        output.append("base {\n")
                .append("    archivesName = \"${mod_id}-forge-${minecraft_version}\"\n")
                .append("}\n\n");
        output.append("java {\n")
                .append("    toolchain {\n")
                .append("        languageVersion = JavaLanguageVersion.of(").append(profile.javaTarget()).append(")\n")
                .append("    }\n")
                .append("}\n\n");
        output.append("minecraft {\n")
                .append("    mappings channel: mapping_channel, version: mapping_version\n")
                .append("    copyIdeResources = true\n\n")
                .append("    runs {\n")
                .append("        client {\n")
                .append("            workingDirectory project.file('run')\n")
                .append("            property 'forge.logging.console.level', 'info'\n")
                .append("            mods {\n").append(modIds).append("\n")
                .append("            }\n")
                .append("        }\n\n")
                .append("        server {\n")
                .append("            workingDirectory project.file('run')\n")
                .append("            property 'forge.logging.console.level', 'info'\n")
                .append("            args '--nogui'\n")
                .append("            mods {\n").append(modIds).append("\n")
                .append("            }\n")
                .append("        }\n")
                .append("    }\n")
                .append("}\n\n");
        output.append("repositories {\n")
                .append("    mavenCentral()\n");
        if (!extraRepositories.isBlank()) {
            output.append(extraRepositories).append('\n');
        }
        output.append("}\n\n");
        output.append("dependencies {\n")
                .append("    minecraft \"net.minecraftforge:forge:${minecraft_version}-${forge_version}\"\n");
        if (!dependencyLines.isBlank()) {
            output.append(dependencyLines).append('\n');
        }
        output.append("}\n\n");
        output.append("tasks.named('jar').configure {\n")
                .append("    manifest {\n")
                .append("        attributes([\n")
                .append("            'Specification-Title'     : mod_name,\n")
                .append("            'Specification-Vendor'    : mod_authors,\n")
                .append("            'Specification-Version'   : '1',\n")
                .append("            'Implementation-Title'    : project.name,\n")
                .append("            'Implementation-Version'  : project.version,\n")
                .append("            'Implementation-Vendor'   : mod_authors\n")
                .append("        ])\n")
                .append("    }\n")
                .append("    finalizedBy 'reobfJar'\n")
                .append("}\n");
        return output.toString();
    }

    private static String settingsFile(ModMetadata primary, MigrationProfile profile) {
        return """
                pluginManagement {
                    repositories {
                        gradlePluginPortal()
                        maven {
                            name = 'MinecraftForge'
                            url = 'https://maven.minecraftforge.net/'
                        }
                        mavenCentral()
                    }
                }

                rootProject.name = '%s-forge-%s'
                """.formatted(primary.modId(), profile.target().minecraft());
    }

    private static String modsToml(List<ModMetadata> mods, ForgeBuildProfile build) {
        StringBuilder output = new StringBuilder();
        output.append("modLoader=\"javafml\"\n");
        output.append("loaderVersion=\"").append(tomlString(build.loaderVersionRange())).append("\"\n");
        output.append("license=\"").append(tomlString(mods.getFirst().license())).append("\"\n\n");
        for (ModMetadata mod : mods) {
            output.append("[[mods]]\n");
            output.append("modId=\"").append(tomlString(mod.modId())).append("\"\n");
            output.append("version=\"").append(tomlString(mod.version())).append("\"\n");
            output.append("displayName=\"").append(tomlString(mod.displayName())).append("\"\n");
            output.append("authors=\"").append(tomlString(mod.authors())).append("\"\n");
            output.append("description=\"").append(tomlString(mod.description())).append("\"\n\n");
            appendTargetDependency(output, mod.modId(), "forge", build.forgeVersionRange());
            appendTargetDependency(output, mod.modId(), "minecraft", build.minecraftVersionRange());
            for (ModDependencyMapping dependency : mod.externalDependencies()) {
                appendTargetDependency(output, mod.modId(), dependency);
            }
        }
        return output.toString();
    }

    private static void appendTargetDependency(StringBuilder output, String owner, String dependency, String range) {
        output.append("[[dependencies.").append(owner).append("]]\n");
        output.append("modId=\"").append(dependency).append("\"\n");
        output.append("mandatory=true\n");
        output.append("versionRange=\"").append(tomlString(range)).append("\"\n");
        output.append("ordering=\"NONE\"\n");
        output.append("side=\"BOTH\"\n\n");
    }

    private static void appendTargetDependency(
            StringBuilder output,
            String owner,
            ModDependencyMapping dependency
    ) {
        output.append("[[dependencies.").append(owner).append("]]\n");
        output.append("modId=\"").append(tomlString(dependency.targetModId())).append("\"\n");
        output.append("mandatory=").append(dependency.mandatory()).append('\n');
        output.append("versionRange=\"").append(tomlString(dependency.targetVersionRange())).append("\"\n");
        output.append("ordering=\"").append(dependency.ordering()).append("\"\n");
        output.append("side=\"").append(dependency.side()).append("\"\n\n");
    }

    private static String wrapperProperties(String version) {
        return "distributionBase=GRADLE_USER_HOME\n"
                + "distributionPath=wrapper/dists\n"
                + "distributionUrl=https\\://services.gradle.org/distributions/gradle-" + version + "-bin.zip\n"
                + "networkTimeout=10000\n"
                + "validateDistributionUrl=true\n"
                + "zipStoreBase=GRADLE_USER_HOME\n"
                + "zipStorePath=wrapper/dists\n";
    }

    private static String dependencyReport(BuildPlan plan) {
        StringBuilder report = new StringBuilder("# 1N0F Dependency Mapping Report\n\n");
        report.append("Source dependency declarations are never copied into the Forge build unless the profile explicitly approves the exact coordinate or maps that exact source coordinate to a target Forge coordinate.\n\n");
        if (plan.sourceDependencies().isEmpty()) {
            report.append("No Maven coordinates were detected in selected source build files.\n");
        } else {
            for (SourceDependency dependency : plan.sourceDependencies()) {
                report.append("- ").append(dependency.coordinate());
                if (dependency.resolution().equals("NO_LIB_OPTIONAL_EXCLUDED")) {
                    report.append(" -> EXCLUDED [NO_LIB_POLICY]");
                } else if (dependency.targetCoordinate().isBlank()) {
                    report.append(" -> UNMAPPED");
                } else {
                    report.append(" -> ").append(dependency.targetCoordinate())
                            .append(" [").append(dependency.resolution()).append(']');
                }
                report.append(" (").append(dependency.configuration()).append(") from ")
                        .append(dependency.sourcePath()).append('\n');
                if (!dependency.rationale().isBlank()) {
                    report.append("  - ").append(dependency.rationale()).append('\n');
                }
            }
        }
        report.append("\n## Profile-approved target dependencies\n\n");
        if (plan.approvedDependencies().isEmpty()) {
            report.append("- None\n");
        } else {
            plan.approvedDependencies().forEach(value -> report.append("- ")
                    .append(value.groupId()).append(':').append(value.artifactId()).append(':')
                    .append(value.version()).append(" (").append(value.configuration()).append(")\n"));
        }
        report.append("\n## External mod dependency mappings\n\n");
        boolean hasModMappings = plan.mods().stream().anyMatch(mod -> !mod.externalDependencies().isEmpty());
        if (!hasModMappings) {
            report.append("- None\n");
        } else {
            for (ModMetadata mod : plan.mods()) {
                for (ModDependencyMapping dependency : mod.externalDependencies()) {
                    report.append("- ").append(mod.modId()).append(": ")
                            .append(dependency.sourceModId()).append("@").append(dependency.sourceVersionRange())
                            .append(" -> ").append(dependency.targetModId()).append("@")
                            .append(dependency.targetVersionRange())
                            .append(" (mandatory=").append(dependency.mandatory())
                            .append(", ordering=").append(dependency.ordering())
                            .append(", side=").append(dependency.side()).append(")\n");
                    if (!dependency.rationale().isBlank()) {
                        report.append("  - ").append(dependency.rationale()).append('\n');
                    }
                }
            }
        }
        report.append("\nUnmapped mod IDs and unapproved Maven coordinates remain migration blockers.\n");
        if (plan.approvedDependencies().isEmpty()) {
            report.append("No external library coordinates are added to the generated Forge build.\n");
        }
        return report.toString();
    }

    private static void writeNewFile(Path root, String relative, String content) throws IOException {
        Path destination = root.resolve(relative).normalize();
        if (!destination.startsWith(root) || Files.exists(destination)) {
            throw new IOException("Generated build path is unsafe or already exists: " + relative);
        }
        Files.createDirectories(destination.getParent());
        Files.writeString(destination, content, StandardCharsets.UTF_8);
    }

    private static void copyResource(String resourceName, Path target) throws IOException {
        try (InputStream input = ForgeBuildGenerator.class.getResourceAsStream(resourceName)) {
            if (input == null) {
                throw new IOException("Bundled Gradle wrapper resource is missing: " + resourceName);
            }
            Files.createDirectories(target.getParent());
            Files.copy(input, target);
        }
    }

    private static void setExecutable(Path script) {
        try {
            Files.setPosixFilePermissions(script, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_READ,
                    PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_READ,
                    PosixFilePermission.OTHERS_EXECUTE
            ));
        } catch (UnsupportedOperationException | IOException exception) {
            script.toFile().setExecutable(true, false);
        }
    }

    private static String escapeProperty(String value) {
        return value.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String tomlString(String value) {
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\t", "\\t")
                .replace("\n", "\\n")
                .replace("\f", "\\f")
                .replace("\r", "\\r");
    }

    private static String escapeGroovySingleQuoted(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return "";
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

    public record BuildPlan(
            boolean configured,
            boolean metadataReady,
            String groupId,
            List<ModMetadata> mods,
            List<SourceDependency> sourceDependencies,
            List<ForgeDependency> approvedDependencies,
            List<MigrationFinding> findings
    ) {
        public BuildPlan {
            mods = List.copyOf(mods);
            sourceDependencies = List.copyOf(sourceDependencies);
            approvedDependencies = List.copyOf(approvedDependencies);
            findings = List.copyOf(findings);
        }

        private static BuildPlan disabled() {
            return new BuildPlan(false, false, "", List.of(), List.of(), List.of(), List.of());
        }

        public long blockerCount() {
            return findings.stream()
                    .filter(item -> item.severity() == MigrationFinding.Severity.BLOCKER)
                    .count();
        }
    }

    public record ModMetadata(
            String modId,
            String version,
            String displayName,
            String license,
            String authors,
            String description,
            List<ModDependencyMapping> externalDependencies
    ) {
        public ModMetadata {
            externalDependencies = externalDependencies == null
                    ? List.of() : List.copyOf(externalDependencies);
        }
    }

    public record SourceDependency(
            String configuration,
            String coordinate,
            String sourcePath,
            String targetCoordinate,
            String resolution,
            String rationale
    ) {
        public SourceDependency {
            targetCoordinate = targetCoordinate == null ? "" : targetCoordinate;
            resolution = resolution == null ? "UNMAPPED" : resolution;
            rationale = rationale == null ? "" : rationale;
        }
    }

    private record CatalogLibrary(String coordinate, String problem) {
    }

    private static final class VersionCatalogModel {
        private final Map<String, CatalogLibrary> libraries = new LinkedHashMap<>();
        private final Map<String, List<String>> bundles = new LinkedHashMap<>();
        private final Set<String> ambiguousLibraries = new LinkedHashSet<>();
        private final Set<String> ambiguousBundles = new LinkedHashSet<>();
        private final Set<String> invalidCatalogPaths = new LinkedHashSet<>();
    }
}
