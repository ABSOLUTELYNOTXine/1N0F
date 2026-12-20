# AI_START_HERE

## Project identity
1N0F is a local-first, rules-driven migration standard and workbench. Initial migration direction:

- Source: Minecraft 1.21.1, NeoForge 21.1.x, Java 21
- Target: Minecraft 1.20.1, Forge 47.x, Java 17

The exact Forge patch is selected per project profile. Do not invent version compatibility.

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
12. Keep Studio as one justified project workspace, not a dashboard. Use iOS-like alignment, spacing, segmented navigation, rounded controls and graphite Onyx surfaces. Use semantic system colors, with no blue or violet decorative accents. The only multicolor gradient is the standalone X logo, based on IntelliJ IDEA syntax colors.
13. The first-run interface must guide a non-programmer through three visible steps: choose the folder containing the mod's files, check the project, and create a separate Forge copy. Empty states need actionable buttons. Avoid unexplained technical language in navigation and status labels. Do not assume users know terms like source set, blocker, or migration profile.
14. Every finding shown in Studio must be understandable without loader jargon: explain what was found, why it matters, and the next concrete step. Make findings and file rows selectable, add live filtering, opening and copying actions, and never claim validation that was not performed.
15. The source project is the primary migration input. Do not add a separate JAR workflow unless it materially advances source-project migration.
16. Keep source formatting stable. AST rewriting should edit only the required syntax nodes.
17. Tests must cover scanner exclusions, module/source-set detection, known Java mappings, unknown import blockers, strict-mode behavior, source immutability, and output reporting.

## Current implementation map
- core: shared models and profile loading
- scanner: filesystem inventory and Gradle module/source-set discovery
- migrator: Eclipse JDT AST import/type/annotation rewriting and staged project output
- cli: scan, plan, migrate, profiles
- studio: Swing + FlatLaf desktop workbench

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
