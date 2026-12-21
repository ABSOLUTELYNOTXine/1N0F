# Reference case: Subterrous Forge 1.20.1

Status: **partial port reference, not a completed migration**.

This case is the first large, real-world reference project for the initial profile:

- Source: Minecraft 1.21.1, NeoForge 21.1.x, Java 21
- Target: Minecraft 1.20.1, Forge 47.4.28, Java 17
- Reference repository: https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT
- Pinned reference commit: `bd31289d91aa5f88d515562ecbe543268111ed0b`
- Verified target build: [GitHub Actions run #62](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/actions/runs/50550728925), successful at the pinned commit.

The reference is deliberately large: the pinned repository tree contains 7,676 entries, 468 Java files, 5,340 JSON files and 1,027 PNG files. Those totals describe the entire mixed workspace, not the subset that should be ported.

## 1. This repository is a paired reference workspace

Do **not** treat the repository root as a normal NeoForge source project.

The root is already a Forge 1.20.1 target project. The original multi-loader implementation is retained beside it as reference material. The root `settings.gradle` includes only the target project; the original `common`, `neoforge` and `fabric` modules are not compiled by the root target.

| Path | Role | Port treatment |
|---|---|---|
| `common/src/main/java` | Original shared implementation, 386 Java files | Source candidate |
| `neoforge/src/main/java` | Original NeoForge adapter, 29 Java files | Source candidate |
| `fabric/src/main/java` | Original Fabric adapter, 39 Java files | Exclude for a Forge target |
| `src/main/java` | Existing Forge 1.20.1 result, 14 Java files | Reference target; never treat as source |
| `build.gradle`, `gradle.properties`, `settings.gradle` | Existing Forge target build | Target-build reference |
| `src/main/resources/META-INF/mods.toml` | Existing Forge target metadata | Target metadata reference |
| `neoforge/src/main/resources/META-INF/neoforge.mods.toml` | Original loader metadata | Source metadata; transform, do not copy unchanged |
| `common/src/main/resources/assets` | Shared assets | Resource source |
| `common/src/main/generated/assets` | Generated shared assets | Resource source, with provenance retained |
| `neoforge/src/main/resources/assets` | NeoForge-side assets | Resource source where relevant |
| `common/src/main/resources/data` | Original data resources, 191 files | Preserved under `1N0F-MANUAL-INPUTS` with a blocker until data-pack schema rules are available |
| `common/build.gradle`, `neoforge/build.gradle`, `fabric/build.gradle` | Original multi-loader build configuration | Build-model inputs, not target build files |

The scanner can identify the four mod-loader roles from the actual Gradle plugin IDs: The conventional root buildSrc folder is kept separate as BUILD_LOGIC. `multiloader-common` marks `common` as COMMON (even though that build also uses ModDevGradle), `net.neoforged.moddev` marks `neoforge` as NEOFORGE, `fabric-loom` marks `fabric` as FABRIC, and `net.minecraftforge.gradle` marks the root target as FORGE. These are read as text; Gradle scripts are not executed during scanning. The conventional root `buildSrc` directory is classified as BUILD_LOGIC and kept separate from mod source modules. Unknown or conflicting loader markers remain UNKNOWN.

The initial profile requires `NEOFORGE`, optionally includes `COMMON` when present, excludes `FABRIC`, and marks `FORGE` plus `BUILD_LOGIC` as reference-only. The selector merges the selected `main` Java/resource roots, includes configured generated assets, preserves source build scripts and NeoForge metadata under `1N0F-MANUAL-INPUTS`, and blocks unknown modules or conflicting destination paths. Profile-declared manual resource roots (191 data files, mixin configurations, and the access transformer) are also preserved outside target resources and block strict migration. Target Forge build generation and metadata conversion remain separate blockers. The selected `common` and `neoforge` Java roots contain 415 files (386 + 29); the 39-file Fabric adapter and the 14-file root Forge reference are excluded. Windows CI verifies the exact 415-file output, module manifest, exclusions, manual data-resource handling, source immutability, and applied API-rule IDs. The profile preserves both OptiFine .properties files as regular assets rather than Gradle inputs. This proves source selection and assembly, not a completed Forge build or runtime port.

The 1N0F Windows reference run #137 on 2026-12-20 completed successfully. It generated a new Forge build skeleton from the source NeoForge metadata and explicitly profile-whitelisted shared metadata properties. `gradle.properties` is permitted by this profile only for metadata resolution; the root Forge build scripts, wrapper and target source remain reference-only. Other reference property files are not trusted by default, and conflicting selected property values block generation. It selected 415 Java files, applied 115 mappings across 11 Java files, and preserved the existing root Forge target as reference-only. The migration report confirms all five configured API rule IDs, including the exact `DiodeBlock.codec()` removal. The generated model contains a ForgeGradle build script, Gradle 8.10 wrapper, Java 17 toolchain, Forge 47.4.28 coordinates, official 1.20.1 mappings, and a target mods.toml. The report still contains 2343 schema-sensitive resource blockers, 46 manual API gates, 43 unknown NeoForge imports, 7 unapproved Maven coordinates, 1 unmapped external mod ID, and 2 Java target-language blockers. These are migration findings, not build failures hidden by the generator. The generated wrapper's `gradlew.bat help --no-daemon --stacktrace` check also passed under Java 17. This validates Gradle project configuration only. The 1N0F workflow now also attempts `gradlew.bat compileJava` against the complete generated Subterrous Java source set and uploads both the full compiler log and a concise status artifact. This compile step is deliberately non-blocking while the known API/dependency blockers remain; a failed diagnostic compile is not counted as BUILT. Until that step passes, the generated Subterrous Java source is not considered compiled into a mod JAR. No client, server, world-generation, or gameplay runtime result is claimed.

The later 1N0F Windows PR run #441 on 2026-12-20 used branch commit `1b54dc3d8d59ea5319c4228575e2d53f2ebb3fb7`. The migrator's own `:build test`, bundled-profile check, scanner/planner check, pinned Subterrous source assembly, generated ForgeGradle wrapper `help`, and the standalone Data Component NBT adapter fixture all passed. Full target `compileJava` still failed: javac emitted 500 diagnostics (the configured `-Xmaxerrs 500` cap) across 106 Java files, so 500 is a lower bound, not a complete error total. Compared with run #433, the `NeoForgePlatformHelper.java` errors disappeared and the `Subterrous.java` diagnostic count fell from 7 to 6; the overall cap was still reached. The dominant unresolved families remain the post-1.20.1 Data Components/StreamCodec APIs, NexusLib registry/network/compat/client services, MixinExtras, and NeoForge event/worldgen APIs. The no-library platform adapter covers only `NLServices.PLATFORM.isModLoaded(String)` and `isDevelopmentEnvironment()`; all other service surfaces remain blockers. The JAR build was skipped because full compilation failed, and no mod JAR was produced by this run. No client/server startup or gameplay parity is claimed.

The later Windows PR run #443 on 2026-12-20 (commit `b49313aa6d71c315aeefd02092cb624015805135`) again passed the migrator unit tests, bundled profile, scanner/planner, source assembly, ForgeGradle `help`, and standalone NBT helper fixture. Full `compileJava` still failed. Raising javac's error cap from 500 to 2,000 produced 2,000 diagnostics across 231 Java files; the cap was reached, so this is still a lower bound. The largest reported file counts were `STItemGroups.java` (326), `STBlocks.java` (162), and `STItems.java` (113). Major unresolved dependency families include missing 1.20.5+ Data Components/StreamCodec classes, NexusLib platform/registry/compat APIs, MixinExtras and NeoForge event/worldgen classes. The run did not produce a mod JAR; the JAR step was skipped after compile failure. The next CI pass raises javac's diagnostic cap to 10,000 and includes a more precise inventory of remaining NLServices member calls.

## 2. What is verified, and what is not

The target build workflow runs on Windows, sets up Java 17, and successfully executes the Forge 1.20.1 build at the pinned commit.

The repository's own README and PORTING_PLAN explicitly describe the current result as incomplete. The verified scope is the No-Lib Forge foundation and an initial decorative/resource block subset. The plan still lists substantial unported areas, including custom block entities, most items and entities, recipes, biome definitions, configured and placed features, structures, redstone devices, client effects, GUI and compatibility integrations.

Therefore:

- `BUILT` is supported for the pinned target commit.
- `RUNTIME_CHECKED` is not established by that build alone.
- `PARITY_VALIDATED` is not established.
- The reference must never be reported as a complete Subterrous port.

## 3. Observed port decisions

The following examples are grounded in actual commits in the reference repository. They are examples to study, not blanket rewrite permissions.

| Area | Observed target decision | Reference commit |
|---|---|---|
| Registries | A local Forge `DeferredRegister` layer replaces the source-side loader/library registration surface | [b2bbc7f](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/b2bbc7fffca0233c04741ddd1ce74f8d5f912784) |
| Networking | NeoForge payload infrastructure is replaced by a Forge 1.20.1 `SimpleChannel` transport with explicit message IDs, directions, codecs and distributors | [372d885](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/372d885a15a0cea50db8a4fb7b449b82ef59cf09) |
| Item persistence | Newer item data is given an explicit ItemStack NBT helper layer | [bb14513](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/bb14513f47dba242ac820faf110716d408a30367) |
| Shared library removal | A local block-family builder recreates the subset of helper behavior used by the port | [70f3f02](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/70f3f0213832ea68e38360c1e68f9e19c6c2e4f9) |
| API differences | A ResourceLocation factory call is replaced with the target-version constructor | [012ace3](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/012ace3f5c284f03db237dd3114416aa9db9482d) |
| API differences | DyeColor is converted to its MapColor where the target API expects MapColor | [95bc0b8](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/95bc0b87addbd047c27c6c191123d7f7c7f5c759) |
| API differences | Implemented: `DyeColorMapColorRule` changes confirmed `BlockBehaviour.Properties.mapColor(DyeColor)` arguments using `getMapColor()`; all other argument types remain unchanged | [95bc0b8](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/95bc0b87addbd047c27c6c191123d7f7c7f5c759) |
| Constructors | Implemented: `DropExperienceBlockConstructorRule` swaps only the verified `UniformInt.of(...), BlockBehaviour.Properties...` argument pair for the pinned Forge target signature | [42d83c7](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/42d83c7fc9ba42e4aad7911ac46120bc2a8abcf3) |
| Falling blocks | Implemented: `ColoredFallingBlockSandBlockRule` updates the confirmed integer or `ColorRGBA(int)` color plus `BlockBehaviour.Properties` constructor to Forge 1.20.1 `SandBlock`, including wildcard imports and safe removal of the no-longer-used wrapper import | [42d83c7](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/42d83c7fc9ba42e4aad7911ac46120bc2a8abcf3) |
| Block properties | Implemented: `BlockPropertiesCopyRule` converts the exact `BlockBehaviour.Properties.ofFullCopy(...)` factory to Forge 1.20.1 `copy(...)`, without touching unrelated receivers | [source/target `STBlocks.java`](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/tree/bd31289d91aa5f88d515562ecbe543268111ed0b) |
| Block interaction | The newer `useWithoutItem` override and calls are adapted to the older hand-aware `use` API | [1f47aa3](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/1f47aa3d67aa87a7a1fa7f4bd3f60e8e1c700ec2) |
| Constructors | Falling-block and experience-drop block implementations are changed to target-version classes and constructor signatures | [42d83c7](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/42d83c7fc9ba42e4aad7911ac46120bc2a8abcf3) |
| Block codecs | A `MapCodec` override unsupported by the target block API is removed from a block subclass | [bf0cd48](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/bf0cd4835801e3bee3cf6a7761d6f1dbd8390c5b) |
| World generation | An ore feature and its placements are introduced with a Forge biome modifier rather than copying the loader-specific modifier unchanged | [bd31289](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT/commit/bd31289d91aa5f88d515562ecbe543268111ed0b) |

These examples show why one global import map is insufficient. Some changes are exact syntax rewrites; others replace a subsystem, alter serialization, change runtime semantics, or require target-specific resources.

A reference commit is evidence of a human decision, not proof that the same transformation is safe for every project. Each generalized rule still needs narrow preconditions, explicit postconditions, fixture coverage and target-version tests.

## 4. Required engine milestones

1. **Project layout model.** Identify source modules, loader adapters, generated roots, resource roots and any existing target/reference roots. For this case, select `common` plus `neoforge`, exclude `fabric`, and keep the root Forge source set as comparison evidence.
2. **Collision-safe source assembly.** Merge selected source roots into the target layout. Detect conflicting relative paths and fail rather than silently choose a winner. Preserve provenance for every copied or merged file.
3. **Build-model conversion.** Produce a ForgeGradle 6 / Forge 47.4.28 / Java 17 build from the source project model. Do not copy the root target build blindly or retain the original ModDevGradle configuration.
4. **Metadata and resource migration.** Convert loader metadata and validate resources by schema. Keep assets, generated assets, mixin configuration, data resources and access transformers as distinct categories.
5. **Versioned API transformations.** Implement tested AST and semantic rules for the observed API changes. Unknown or ambiguous code remains blocked.
6. **Subsystem adapters.** Add explicit, testable adapters for registries, networking, item persistence, world generation and other subsystems. Do not generate placeholder classes or silently drop behavior.
7. **Build and validation pipeline.** Run the target Gradle build, retain complete logs, and report build failures by file and diagnostic. Client/server startup and parity remain separate validation levels.

## 5. Acceptance gate

A future 1N0F release may claim a successful Subterrous migration only when the generated project:

- uses only the selected shared and NeoForge source roots, with Fabric excluded;
- contains no accidental copy of the pre-existing root Forge target as source;
- has a generated, internally consistent Forge 1.20.1 build and target metadata;
- accounts for every source file as transformed, copied with verified compatibility, intentionally excluded by a named rule, or blocked with a precise reason;
- has no placeholder implementations or silent behavior deletion;
- passes the target build on Windows with Java 17 and Forge 47.4.28;
- reports client/server startup and gameplay parity only when those checks have actually run.

The benchmark is intentionally not a promise that the first release will port every subsystem. It is a way to measure real progress without confusing a copied project, a compiling JAR, a launched game and a behaviorally complete port.
