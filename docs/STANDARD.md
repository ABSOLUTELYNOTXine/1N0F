# 1N0F Standard

Status: initial specification, version 0.1.

This document defines the minimum contract for a trustworthy migration. It is normative for the engine, CLI, Studio, profiles, and reports.

## 1. Scope

A migration profile describes one source environment and one target environment. The first profile is Minecraft 1.21.1 NeoForge 21.1.x to Minecraft 1.20.1 Forge 47.x.

1N0F does not assume that a source project is a single-loader Gradle module. A project may contain common code, multiple loader modules, generated source, data-generation output, resource packs, mixins, access transformers, and external libraries.

## 2. Core invariants

- Source files are immutable during scan, plan, and migration.
- The scanner accounts for every regular file within its declared scan boundary, including files it does not understand.
- Symbol rewrites are exact and rule-backed.
- Java source rewriting operates on syntax trees, never text-wide substitutions.
- An unknown source-loader API is a blocker in strict mode.
- A configured manual gate is a blocker in strict mode.
- No rule may silently discard a file, resource, registration, dependency, or behavior.
- Every changed file is listed in the report with the rule IDs and mappings applied.
- A migration output is created transactionally from a staging directory. Existing destinations are never overwritten.
- A build result and a runtime/parity result are separate validation levels.
- Build metadata may use only selected source Gradle properties and profile-whitelisted property paths; conflicting values are blockers, never last-write-wins.
- Maven dependency declarations may enter the target build only through an exact profile approval or an exact source-to-target mapping. Dynamic versions and unresolved aliases/coordinates are blockers; static inventory must not be described as a resolved transitive dependency graph.
- External mod metadata dependencies require a separate exact mapping by source mod ID and source version range. Target mod ID, version range, mandatory status, ordering and side must be explicit; never derive these values from Maven artifact mappings or similar names.
- Event subscriber annotation/import conversion is not proof of bus-semantic equivalence. If source and target choose event buses differently, retain a manual blocker until each handler's target bus is verified.

## 3. Project model

The scanner records:
- canonical project root and scan timestamp;
- relative file path, file kind, size and SHA-256;
- nearest Gradle module;
- source set, when recognizable;
- module build files, Java roots and resource roots;
- module loader role derived from explicit Gradle plugin IDs, or UNKNOWN when no unambiguous marker exists;
- GRADLE file kind is path-aware: Gradle scripts and root/module-level gradle.properties only; resource .properties files remain resources;
- Gradle's conventional `buildSrc` directory is classified separately as BUILD_LOGIC, not as a mod loader module.
- profile-selected source, excluded and reference module roles, source sets, generated resource roots, manual resource paths, and output-root mappings; required roles must be a subset of selected source roles; optional source roles may be absent.
- scan warnings, ignored directories and symbolic links skipped.

Known project structures include single-module Gradle, multi-module Gradle, common/loader split projects, source sets such as main, client, common, neoforge, forge, and fabric, generated source, resource packs, and data-generation outputs.

The scanner must preserve unknown files in the inventory. Unknown file types are classified as OTHER, not omitted.

## 4. Rule lifecycle

Every rule has:
- stable ID and semantic version;
- source and target profile IDs;
- exact preconditions;
- AST/resource/build-model match strategy;
- transformation;
- postconditions;
- tests and fixtures;
- severity and confidence classification;
- explanation and provenance.

Allowed classifications:
- CONSERVATIVE: exact, narrow transform with a deterministic postcondition. Still requires tests.
- CONDITIONAL: safe only when explicit project preconditions are met.
- MANUAL: requires a human-designed adapter or semantic decision.
- BLOCKED: the engine must stop strict migration when the condition is present.

A rule cannot be labeled verified solely because its output compiles.

## 5. Migration transaction

1. Scan source.
2. Build project/module/source-set model.
3. Resolve selected profile.
4. Create a plan and list every blocker/warning.
5. In strict mode, refuse output when blockers exist.
6. Create a temporary staging directory next to the requested destination.
7. Copy project content without following symlinks or copying generated build caches.
8. Apply transformations to the staging copy only.
9. Run postconditions and write a report.
10. Atomically move staging to the new destination where the filesystem supports it.

The source path and output path must not overlap. Existing output is never replaced.

## 6. Unknowns and failure behavior

Unknown mappings are not guessed. The tool must report:
- the source file;
- exact unresolved symbol/import;
- selected profile;
- why no rule matched;
- the next required rule or manual adapter category.

A transformation error leaves the source untouched and removes the incomplete staging directory. A partial output is never presented as a completed migration.

## 7. Completion levels

- SCANNED: inventory is complete within the scan boundary.
- PLANNED: rules were matched and blockers were reported.
- TRANSFORMED: a staged copy was created and transformations passed postconditions.
- BUILT: the target project built successfully in its declared environment.
- RUNTIME_CHECKED: client and dedicated server launched and required smoke checks passed.
- PARITY_VALIDATED: project-specific tests demonstrate the required behavior and data parity.

The UI and reports must use these exact levels. Never collapse them into one green success indicator.

## 8. Validation requirements

Each profile declares build, resource, metadata, registry, serialization, networking, world-generation, client, dedicated-server, and gameplay checks. Unsupported checks remain visible as not validated.

See VALIDATION.md.
