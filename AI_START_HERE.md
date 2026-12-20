# AI_START_HERE

## Project identity

1N0F is a local-first, rules-driven migration standard and workbench. Initial migration direction:

- Source: Minecraft 1.21.1, NeoForge 21.1.x, Java 21
- Target: Minecraft 1.20.1, Forge 47.x, Java 17

The exact Forge patch is selected per project profile. Do not invent version compatibility. Keep migration versions in profiles and technical documentation; do not expose them as decorative text in the Studio's main header.

## Mandatory working rules

1. Read docs/STANDARD.md and docs/ARCHITECTURE.md before changing the migration engine.
2. Keep CLI and Studio on the same engine services.
3. Do not mutate a source project. All transformations go into a fresh staging/output directory.
4. Never use global regex replacements for Java source transformations. Use AST parsers and explicit rules.
5. Never create placeholder classes, fake adapters, empty methods, or temporary compatibility shims to make a build pass.
6. Unknown API imports and configured manual gates must block strict migration.
7. Every rule needs a stable ID, exact preconditions, a transformation, postconditions, and tests.
8. Every transform must be attributable in the report to a rule and source file.
9. A successful compilation is not proof of gameplay parity.
10. Do not claim 100% automatic portability for arbitrary mods. The measurable objective is zero silent failures and complete, auditable accounting of supported and unsupported changes.
11. Preserve the user's existing XineMain.png unchanged. Do not use it as a profile picture, logo, or packaged Studio asset.
12. Keep Studio as one focused desktop workspace, not a dashboard or wizard. Use a macOS-first visual language with FlatLaf's macOS dark theme, the Onyx graphite palette, clear typography, restrained semantic color, and consistent rounded surfaces. Rounded panels and scroll panes must clip their children to the same rounded shape. Keep the native window frame of the host operating system; do not draw fake macOS traffic lights on Windows.
13. Keep the project row compact: project path, Browse, Clear, Analyze, and Create copy. Do not add a large Project heading, instructions, setup steps, or onboarding copy. Do not display source/target version strings in the main application chrome.
14. Selecting a project folder through Browse starts analysis automatically. Dropping one project folder on the application also starts analysis; Enter in the path field analyzes the entered path. Analyze reruns analysis. Clear resets the path, findings, file inventory, metrics, report, and selected-project state. Disable project controls during background analysis.
15. Keep four navigation destinations in the same layout positions: Issues, Files, Compatibility, Report. Issues shows findings, Files shows the inventory, Compatibility explains automatic conversions and manual conversions, and Report shows the current report. Do not use vague Rules labels for the compatibility page.
16. Every finding shown in Studio must explain what was found, why it matters, and the next concrete step. Make findings and file rows selectable, add live filtering, opening and copying actions, and never claim validation that was not performed.
17. Empty states must not become guides. Use only a quiet status such as No project selected, No issues found, or No report. No action buttons or step-by-step instructions in empty states.
18. The source project is the primary migration input. Do not add a separate JAR workflow unless it materially advances source-project migration.
19. Keep source formatting stable. AST rewriting should edit only the required syntax nodes.
20. Tests must cover scanner exclusions, module/source-set detection, known Java mappings, unknown import blockers, strict-mode behavior, source immutability, output reporting, and rounded surface clipping.

## Current implementation map

- core: shared models and profile loading
- scanner: filesystem inventory and Gradle module/source-set discovery
- migrator: Eclipse JDT AST import/type/annotation rewriting and staged project output
- cli: scan, plan, migrate, profiles
- studio: Swing + FlatLaf macOS-style desktop workbench

## Definition of done for a migration

A migration is not complete merely because a transformed copy exists. It must have:
- a complete source inventory;
- no unresolved source-loader imports;
- no unreviewed manual gates;
- explicit build-system and resource migration results;
- a successful target build;
- client and dedicated-server startup checks;
- world-generation, registry, networking, resource and gameplay validation;
- an auditable report of every rule and test.

The UI and reports must use the exact completion levels defined in docs/STANDARD.md. If a behavior has no verified transformation rule and test, mark it unsupported or manual.
