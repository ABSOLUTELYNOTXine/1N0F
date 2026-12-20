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
12. Keep Studio as one focused desktop workspace, not a dashboard or wizard. Use a macOS-first visual language with FlatLaf's macOS dark theme, the Onyx graphite palette, clear typography, and restrained semantic color. Only buttons may have rounded corners. Panels, logo backplates, text fields, tables, scroll panes, split panes, and progress indicators must remain square. Keep the native window frame of the host operating system; do not draw fake macOS traffic lights on Windows.
13. Keep the project row compact: project path, Browse, conditional Clear, and one primary Port to Forge button. Show the exact active source and target profile in the title bar because users must know what kind of source project the app accepts. Do not add metric cards, decorative dashboard sections, or generic onboarding copy.
14. Choosing or dropping a project folder only selects it. Port to Forge performs project preflight, scanning, planning, and strict migration in one operation; Enter in the path field triggers the same operation. Do not expose a separate Analyze or Create copy step. The output is created beside the source in a new non-existing folder, adding a numeric suffix when needed. Show the output-folder name before the action and state that the original remains unchanged. Clear is visible only when a path is selected. Disable project controls during migration.
15. Studio is a single-workspace flow, not a multi-tab dashboard. Show only the findings relevant to the completed port attempt and the generated output actions. Do not expose a general file inventory or profile-wide compatibility catalogue in the main Studio workflow.
16. Every finding shown in Studio must explain what was found, why it matters, and the next concrete step. Make findings selectable, allow opening the affected source file and copying its path, keep finding text readable without truncation, and never claim validation that was not performed.
17. The empty workspace must show a direct source-folder drop affordance, the accepted input type (Gradle source project, not JAR), and one short statement that unsupported changes are reported rather than guessed. Browse remains in the project row and must not be repeated in the empty state. After selection, show a quiet Ready to port state; while work runs, show Porting project…. Do not add cards, metrics, tutorials, or promotional content.
18. The source project is the primary migration input. Do not add a separate JAR workflow unless it materially advances source-project migration.
19. Keep source formatting stable. AST rewriting should edit only the required syntax nodes.
20. Tests must cover scanner exclusions, module/source-set detection, known Java mappings, unknown import blockers, strict-mode behavior, source immutability, output reporting, collision-safe Studio output naming, rejection of non-Gradle/non-NeoForge folders, and square non-button surfaces.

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
