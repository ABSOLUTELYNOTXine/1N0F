package dev.oneof.migrator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class TargetProjectBuilder {
    private static final Duration DEFAULT_TIMEOUT = Duration.ofMinutes(30);
    private final JavaRuntimeLocator javaRuntimeLocator;
    private final GradleRunner gradleRunner;
    private final Duration timeout;

    public TargetProjectBuilder() {
        this(TargetProjectBuilder::locateJavaRuntime, TargetProjectBuilder::runGradle, DEFAULT_TIMEOUT);
    }

    TargetProjectBuilder(
            JavaRuntimeLocator javaRuntimeLocator,
            GradleRunner gradleRunner,
            Duration timeout
    ) {
        this.javaRuntimeLocator = javaRuntimeLocator;
        this.gradleRunner = gradleRunner;
        this.timeout = timeout;
    }

    public TargetBuildResult build(Path targetProject, int javaTarget) throws IOException {
        Path root = targetProject.toAbsolutePath().normalize();
        Path log = root.resolve("1N0F-BUILD.log");
        Path report = root.resolve("1N0F-BUILD-REPORT.md");
        String runtimeVersion = "";
        try {
            if (!Files.isDirectory(root) || !Files.isRegularFile(root.resolve("build.gradle"))) {
                return failed(log, report, runtimeVersion,
                        "The migrated output does not contain a generated Forge build.gradle file.");
            }
            if (!Files.isRegularFile(wrapperPath(root))) {
                return failed(log, report, runtimeVersion,
                        "The migrated output does not contain its Gradle wrapper script.");
            }

            Optional<JavaRuntime> runtime = javaRuntimeLocator.locate(javaTarget);
            if (runtime.isEmpty()) {
                return failed(log, report, runtimeVersion,
                        "A JDK " + javaTarget + " installation was not found. Set JAVA_HOME_" + javaTarget
                                + ", JAVA" + javaTarget + "_HOME, or JAVA_HOME to a matching JDK.");
            }

            JavaRuntime java = runtime.get();
            runtimeVersion = java.version();
            BuildExecution execution;
            try {
                execution = gradleRunner.run(root, java.home(), log, timeout);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return failed(log, report, runtimeVersion,
                        "The target Gradle build was interrupted. The partial build log was preserved.");
            }

            if (execution.timedOut()) {
                return failed(log, report, runtimeVersion,
                        "The target Gradle build exceeded the timeout of " + timeout.toMinutes()
                                + " minutes. The partial build log was preserved.");
            }
            if (execution.exitCode() != 0) {
                return failed(log, report, runtimeVersion,
                        "Gradle clean build failed with exit code " + execution.exitCode()
                                + ". See 1N0F-BUILD.log for the compiler and ForgeGradle diagnostics.");
            }

            List<Path> candidates = findCandidateJars(root.resolve("build/libs"));
            List<Path> verified = new ArrayList<>();
            for (Path candidate : candidates) {
                if (isValidModJar(candidate)) {
                    verified.add(candidate);
                }
            }
            if (verified.size() != 1) {
                return failed(log, report, runtimeVersion,
                        "Gradle completed, but expected exactly one mod JAR containing META-INF/mods.toml "
                                + "and compiled class files; found " + verified.size() + ".");
            }

            Path jar = verified.getFirst();
            String message = "Forge mod JAR built and verified. Reobfuscated archive: " + jar;
            writeReport(report, true, runtimeVersion, jar, message);
            return new TargetBuildResult(TargetBuildResult.Status.BUILT, jar, log, runtimeVersion, message);
        } catch (IOException exception) {
            String message = "Target JAR build could not be completed: " + exception.getMessage();
            writeFailureArtifacts(log, report, runtimeVersion, message);
            throw exception;
        }
    }

    private static TargetBuildResult failed(
            Path log,
            Path report,
            String javaVersion,
            String message
    ) throws IOException {
        writeFailureArtifacts(log, report, javaVersion, message);
        return TargetBuildResult.failed(log, javaVersion, message);
    }

    private static void writeFailureArtifacts(
            Path log,
            Path report,
            String javaVersion,
            String message
    ) throws IOException {
        if (log.getParent() != null) Files.createDirectories(log.getParent());
        if (!Files.exists(log)) {
            Files.writeString(log, message + System.lineSeparator(), StandardCharsets.UTF_8);
        }
        writeReport(report, false, javaVersion, null, message);
    }

    private static void writeReport(
            Path report,
            boolean built,
            String javaVersion,
            Path jar,
            String message
    ) throws IOException {
        StringBuilder content = new StringBuilder("# 1N0F Target JAR Build\n\n");
        content.append("Result: **").append(built ? "BUILT" : "FAILED").append("**\n\n");
        content.append("Target Java: ").append(javaVersion.isBlank() ? "not found" : javaVersion).append("\n\n");
        content.append("Command: Gradle clean build --no-daemon --stacktrace\n\n");
        if (jar != null) {
            content.append("Mod JAR: ").append(jar).append("\n\n");
            content.append("Archive validation: META-INF/mods.toml and compiled .class entries found.\n\n");
        }
        content.append(message).append("\n");
        Files.writeString(report, content, StandardCharsets.UTF_8);
    }

    private static List<Path> findCandidateJars(Path libraries) throws IOException {
        if (!Files.isDirectory(libraries)) return List.of();
        try (var files = Files.list(libraries)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar"))
                    .filter(path -> !path.getFileName().toString().toLowerCase(java.util.Locale.ROOT)
                            .matches(".*-(sources|javadoc|dev|universal)\\.jar$"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        }
    }

    private static boolean isValidModJar(Path jar) {
        try (ZipFile archive = new ZipFile(jar.toFile())) {
            boolean metadata = archive.getEntry("META-INF/mods.toml") != null;
            boolean classes = archive.stream().map(ZipEntry::getName).anyMatch(name -> name.endsWith(".class"));
            return metadata && classes;
        } catch (IOException exception) {
            return false;
        }
    }

    private static Path wrapperPath(Path root) {
        return isWindows() ? root.resolve("gradlew.bat") : root.resolve("gradlew");
    }

    private static BuildExecution runGradle(
            Path project,
            Path javaHome,
            Path log,
            Duration timeout
    ) throws IOException, InterruptedException {
        Files.createDirectories(log.getParent());
        List<String> command = isWindows()
                ? List.of("cmd.exe", "/c", "gradlew.bat", "--no-daemon", "clean", "build", "--stacktrace")
                : List.of("sh", "./gradlew", "--no-daemon", "clean", "build", "--stacktrace");
        ProcessBuilder processBuilder = new ProcessBuilder(command)
                .directory(project.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile());
        var environment = processBuilder.environment();
        environment.put("JAVA_HOME", javaHome.toString());
        String bin = javaHome.resolve("bin").toString();
        String path = environment.getOrDefault("PATH", "");
        environment.put("PATH", bin + java.io.File.pathSeparator + path);

        Process process = processBuilder.start();
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            process.waitFor(10, TimeUnit.SECONDS);
            return new BuildExecution(-1, true);
        }
        return new BuildExecution(process.exitValue(), false);
    }

    private static Optional<JavaRuntime> locateJavaRuntime(int javaTarget) throws IOException {
        List<Path> candidates = new ArrayList<>();
        String[] variables = {
                "JAVA_HOME_" + javaTarget + "_X64",
                "JAVA_HOME_" + javaTarget,
                "JAVA" + javaTarget + "_HOME",
                "JDK" + javaTarget + "_HOME",
                "JAVA_HOME"
        };
        for (String variable : variables) {
            String value = System.getenv(variable);
            if (value != null && !value.isBlank()) candidates.add(Path.of(value));
        }
        String current = System.getProperty("java.home");
        if (current != null && !current.isBlank()) candidates.add(Path.of(current));

        for (Path candidate : candidates) {
            Optional<JavaRuntime> runtime = inspectJavaHome(candidate, javaTarget);
            if (runtime.isPresent()) return runtime;
        }
        return Optional.empty();
    }

    private static Optional<JavaRuntime> inspectJavaHome(Path candidate, int javaTarget) throws IOException {
        Path home = candidate.toAbsolutePath().normalize();
        if (home.getFileName() != null && home.getFileName().toString().equalsIgnoreCase("jre")) {
            home = home.getParent();
        }
        Path release = home.resolve("release");
        Path javac = home.resolve("bin").resolve(isWindows() ? "javac.exe" : "javac");
        if (!Files.isRegularFile(release) || !Files.isRegularFile(javac)) return Optional.empty();

        Properties properties = new Properties();
        try (var input = Files.newInputStream(release)) {
            properties.load(input);
        }
        String version = properties.getProperty("JAVA_VERSION", "").replace("\"", "").strip();
        if (version.isBlank() || !(version.equals(Integer.toString(javaTarget))
                || version.startsWith(javaTarget + "."))) {
            return Optional.empty();
        }
        return Optional.of(new JavaRuntime(home, version));
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    @FunctionalInterface
    interface JavaRuntimeLocator {
        Optional<JavaRuntime> locate(int javaTarget) throws IOException;
    }

    @FunctionalInterface
    interface GradleRunner {
        BuildExecution run(Path project, Path javaHome, Path log, Duration timeout)
                throws IOException, InterruptedException;
    }

    record JavaRuntime(Path home, String version) {
    }

    record BuildExecution(int exitCode, boolean timedOut) {
    }
}
