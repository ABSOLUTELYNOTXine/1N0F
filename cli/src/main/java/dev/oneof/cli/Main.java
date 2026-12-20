package dev.oneof.cli;

import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationPlan;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.ProfileLoader;
import dev.oneof.core.model.ProjectSnapshot;
import dev.oneof.migrator.MigrationBlockedException;
import dev.oneof.migrator.ProjectMigrationService;
import dev.oneof.scanner.ProjectScanner;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(
        name = "1n0f",
        mixinStandardHelpOptions = true,
        version = "1N0F 0.1.0",
        description = "Local-first Minecraft project migration workbench."
)
public final class Main implements Runnable {
    public static void main(String[] args) {
        CommandLine commandLine = new CommandLine(new Main());
        commandLine.addSubcommand(new ScanCommand());
        commandLine.addSubcommand(new PlanCommand());
        commandLine.addSubcommand(new MigrateCommand());
        commandLine.addSubcommand(new ProfilesCommand());
        System.exit(commandLine.execute(args));
    }

    @Override
    public void run() {
        CommandLine.usage(this, System.out);
    }

    private static Path resolveExistingPath(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        if (Files.isRegularFile(absolute) || Files.isDirectory(absolute)) {
            return absolute;
        }
        if (!path.isAbsolute()) {
            Path directory = Path.of("").toAbsolutePath().normalize();
            while (directory != null) {
                Path candidate = directory.resolve(path).normalize();
                if (Files.exists(candidate)) {
                    return candidate;
                }
                directory = directory.getParent();
            }
        }
        return absolute;
    }

    private static MigrationProfile loadProfile(Path path) throws Exception {
        return new ProfileLoader().load(resolveExistingPath(path));
    }

    private static Path resolveProject(Path path) {
        Path resolved = resolveExistingPath(path);
        if (!Files.isDirectory(resolved)) {
            throw new IllegalArgumentException("Project directory does not exist: " + resolved);
        }
        return resolved;
    }

    private static void printPlan(MigrationPlan plan) {
        System.out.println();
        System.out.println("PROFILE   " + plan.profileName());
        System.out.println("FILES     " + plan.scannedFiles());
        System.out.println("JAVA      " + plan.javaFiles());
        System.out.println("CANDIDATE " + plan.candidateFiles());
        System.out.println("MAPPINGS  " + plan.knownMappings());
        System.out.println("BLOCKERS  " + plan.blockerCount());
        System.out.println("WARNINGS  " + plan.warningCount());
        for (MigrationFinding finding : plan.findings()) {
            String path = finding.relativePath().isBlank() ? "" : " [" + finding.relativePath() + "]";
            String symbol = finding.symbol().isBlank() ? "" : " :: " + finding.symbol();
            System.out.println(finding.severity() + " " + finding.code() + path + " - " + finding.message() + symbol);
        }
    }

    @Command(name = "scan", description = "Inventory a local project without modifying it.")
    static final class ScanCommand implements Callable<Integer> {
        @Parameters(index = "0", paramLabel = "PROJECT")
        private Path project;

        @Override
        public Integer call() throws Exception {
            ProjectSnapshot snapshot = new ProjectScanner().scan(resolveProject(project));
            System.out.println("PROJECT   " + snapshot.root());
            System.out.println("FILES     " + snapshot.files().size());
            System.out.println("MODULES   " + snapshot.modules().size());
            System.out.println("JAVA      " + snapshot.javaFileCount());
            System.out.println("ISSUES    " + snapshot.issues().size());
            snapshot.countsByKind().entrySet().stream()
                    .sorted(java.util.Map.Entry.comparingByKey())
                    .forEach(entry -> System.out.println("  " + entry.getKey() + ": " + entry.getValue()));
            for (var module : snapshot.modules()) {
                System.out.println("MODULE    " + module.name() + " [" + module.role() + "] (" + module.relativeRoot() + ")");
                module.sourceRoots().forEach(root -> System.out.println("  JAVA    " + root));
                module.resourceRoots().forEach(root -> System.out.println("  RESOURCE " + root));
            }
            return 0;
        }
    }

    @Command(name = "plan", description = "Analyze a project against a migration profile.")
    static final class PlanCommand implements Callable<Integer> {
        @Parameters(index = "0", paramLabel = "PROJECT")
        private Path project;

        @Option(names = "--profile", required = true, paramLabel = "FILE")
        private Path profilePath;

        @Override
        public Integer call() throws Exception {
            MigrationPlan plan = new ProjectMigrationService().plan(resolveProject(project), loadProfile(profilePath));
            printPlan(plan);
            return plan.blockerCount() == 0 ? 0 : 3;
        }
    }

    @Command(name = "migrate", description = "Create a new transformed copy; the source project is never modified.")
    static final class MigrateCommand implements Callable<Integer> {
        @Parameters(index = "0", paramLabel = "PROJECT")
        private Path project;

        @Option(names = "--profile", required = true, paramLabel = "FILE")
        private Path profilePath;

        @Option(names = "--output", required = true, paramLabel = "DIRECTORY")
        private Path output;

        @Option(names = "--allow-manual-gates", description = "Create a report-marked working copy despite manual blockers.")
        private boolean allowManualGates;

        @Override
        public Integer call() throws Exception {
            MigrationProfile profile = loadProfile(profilePath);
            try {
                ProjectMigrationService service = new ProjectMigrationService();
                var result = service.migrate(project, output, profile, allowManualGates);
                System.out.println("OUTPUT       " + result.output());
                System.out.println("CHANGED      " + result.transformations().size());
                System.out.println("FINDINGS     " + result.findings().size());
                System.out.println("MIGRATION    " + result.output().resolve("1N0F-MIGRATION-REPORT.md"));
                if (profile.forgeBuild() == null) {
                    System.err.println("JAR NOT BUILT  The selected profile does not define a target Forge build.");
                    return 4;
                }

                var build = service.build(result.output(), profile);
                System.out.println("BUILD LOG    " + build.buildLog());
                System.out.println("BUILD REPORT " + result.output().resolve("1N0F-BUILD-REPORT.md"));
                if (!build.built()) {
                    System.err.println("BUILD FAILED  " + build.message());
                    return 4;
                }
                System.out.println("JAR          " + build.jarFile());
                System.out.println("LEVEL        JAR_BUILT - in-game/runtime parity is not implied");
                return 0;
            } catch (MigrationBlockedException exception) {
                printPlan(exception.plan());
                System.err.println("No output directory was created. Resolve the blockers or explicitly use --allow-manual-gates.");
                return 3;
            }
        }
    }

    @Command(name = "profiles", description = "Show the initial migration profile.")
    static final class ProfilesCommand implements Callable<Integer> {
        @Override
        public Integer call() {
            System.out.println("mc-1.21.1-neoforge-to-1.20.1-forge");
            System.out.println("Minecraft 1.21.1 NeoForge 21.1.x -> Minecraft 1.20.1 Forge 47.x");
            System.out.println("Profile file: profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json");
            return 0;
        }
    }
}
