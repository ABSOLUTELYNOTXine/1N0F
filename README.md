# 1N0F

**1N0F** is a local-first migration workbench for Minecraft projects. Its first profile targets **Minecraft 1.21.1 NeoForge → Minecraft 1.20.1 Forge**.

The project is split into one shared engine, a CLI, and a desktop Studio. The CLI and Studio use the same scanner and migration services. The desktop application does not contain a second, divergent implementation.

> **Current status: foundation release.** Project scanning, module inventory, conservative Java import migration, a local CLI, and a desktop workspace are implemented. This is not a universal or behavior-preserving automatic porter yet. Build scripts, data components, networking payloads, world generation, mixins, and runtime behavior require explicit profile rules and validation before they can be considered portable.

## Design principles

- **No silent failures.** Unknown source-loader imports and configured manual gates are reported as blockers.
- **No source mutation.** A migration is written to a new output directory through a staging directory. The source project is never edited in place.
- **AST transformations only.** Java changes use Eclipse JDT and ASTRewrite; no global regular-expression replacement.
- **Traceable changes.** Every changed file and applied symbol mapping is recorded in the migration report.
- **Conservative by default.** Unsupported APIs stop strict migration instead of being replaced with stubs.
- **One engine.** CLI and Studio share the same project scanner and migration service.
- **Local-first.** Project contents are scanned on the machine where 1N0F runs.

## Repository layout

| Path | Responsibility |
|---|---|
| core/ | Project model, profiles, migration findings and report types |
| scanner/ | Safe project inventory, source-set and module detection |
| migrator/ | AST-based Java transformations, planning and staged output |
| cli/ | Command-line interface |
| studio/ | Desktop Studio |
| profiles/ | Versioned source-to-target migration profiles |
| docs/ | Normative standard and architecture |
| test-projects/ | Small fixture projects for regression tests |
| assets/brand/ | 1N0F identity artwork |

## Requirements

- Java 21
- Gradle 8.10.2 or newer

The engine itself runs on Java 21. A migration profile may target Java 17; the target runtime version is metadata for the migrated project and does not change the JVM running 1N0F.

## Build and test

    .\gradlew.bat clean test build

## CLI

List bundled profile information:

    .\gradlew.bat :cli:run --args="profiles"

Scan a project:

    .\gradlew.bat :cli:run --args="scan /path/to/mod-project"

Create a conservative migration plan:

    .\gradlew.bat :cli:run --args="plan /path/to/mod-project --profile profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json"

Run a migration into a new directory:

    .\gradlew.bat :cli:run --args="migrate /path/to/mod-project --profile profiles/mc-1.21.1-neoforge-to-1.20.1-forge/profile.json --output /path/to/mod-project-1.20.1"

Strict mode is the default. If unsupported NeoForge imports or configured manual gates are found, migration stops before creating an output directory. --allow-manual-gates allows a staged copy to be produced with unresolved items recorded in 1N0F-MIGRATION-REPORT.md; it does not claim those items are ported.

## Desktop Studio

Build locally:

    .\gradlew.bat :studio:installDist
    .\studio\build\install\studio\bin\studio.bat

Download the GitHub Actions artifact named `1N0F-distributions` and extract it. The portable archive has this layout:

```text
1N0F/
  studio/
    bin/studio.bat
  cli/
    bin/cli.bat
```

Launch Studio from the extracted root:

    .\studio\bin\studio.bat

Launch the CLI:

    .\cli\bin/cli.bat profiles

Studio uses a macOS-inspired Onyx desktop workspace and shows its active profile, Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge, in the title bar. Drop a source folder or choose it with Browse, confirm the previewed destination, then press Port to Forge. That single action validates the Gradle/NeoForge project markers, scans, plans, and attempts a strict migration; there is no separate Analyze or Create copy step. Folders without a Gradle build or recognizable NeoForge marker are rejected before a copy can be created. The output is created beside the source in a new folder, with a numeric suffix when a previous output already exists. Blockers are shown with their source location and next action. Successful copies expose Open output, Open report, and Copy report, and state that build/game tests have not run. Only buttons have rounded corners; all other interface surfaces are square. The source folder is never modified. A compiled JAR is not a substitute for source code and is not a separate migration mode.

## First profile limits

The first profile includes a small, exact list of conservative NeoForge-to-Forge Java import mappings. It does not pretend that matching package names solve the migration. Data Components, payload networking, Gradle plugin configuration, data generation, rendering, mixins, and game behavior remain gated until dedicated rules and tests exist.

See the standard, architecture, rule format, and validation policy in docs/.

## Brand

The 1N0F mark is a geometric X using a restrained gradient based on IntelliJ IDEA syntax colors. Studio uses a macOS-inspired Onyx interface with restrained semantic colors for actions, warnings, blockers, and file categories; the logo gradient remains exclusive to the X mark. The repository's original XineMain.png is left untouched and is not used as an avatar or packaged application asset.
