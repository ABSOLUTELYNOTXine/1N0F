# Minecraft 1.21.1 NeoForge → Minecraft 1.20.1 Forge

This profile is a conservative migration benchmark for the Subterrous multi-module project. It selects the common and NeoForge source modules, keeps the Forge/build-logic modules as reference inputs, excludes the Fabric module, and generates a Java 17 / Forge 47.4.28 target project. The no-external-library policy is intentional: the generated Forge build must not silently add NexusLib, MixinExtras, or optional source-loader dependencies.

## Automated coverage

The migration pipeline currently performs and tests these operations:

- Selects and assembles the multi-module source tree into a single Forge project, preserving source build logic and unhandled resources as review inputs.
- Applies version-scoped Java AST mappings for verified import, event-bus, registry, block-family, configuration, resource-location, networking and selected Minecraft API patterns.
- Splits verified NeoForge mod-bus and game-bus handlers where Forge's class-level subscriber routing requires it.
- Rewrites only the supported networking calls into the local Forge SimpleChannel adapter. It does not claim general payload codec or thread-scheduling parity.
- Converts a narrow set of direct custom DataComponent registrations to typed NBT keys when the registration, primitive codec pair and every linked ItemStack access pass cross-file validation. The generated helper and its supported call forms are compiled against Forge 1.20.1 in CI.
- Reports unresolved imports, unsupported APIs, optional exclusions and profile manual gates as migration blockers.

A successful engine test or source assembly is not a successful mod build.

## Current manual gates

The profile deliberately blocks unsupported areas instead of guessing at equivalent APIs:

- **Data Components:** the scalar NBT adapter does not cover DataComponentMap, DataComponentPatch application, built-in DataComponents, registry-aware buffers, or arbitrary codecs.
- **Networking:** NeoForge CustomPacketPayload / PayloadRegistrar / StreamCodec registration needs explicit FriendlyByteBuf encoders/decoders, stable SimpleChannel IDs, directions, version acceptance and execution-thread review.
- **NexusLib:** only a subset of platform, network and block-family calls has a local adapter. Compatibility managers, public block bases, item nametags, post-process shader hooks, palette sprite sources and several loader-agnostic registries remain unimplemented.
- **MixinExtras:** WrapOperation, ModifyExpressionValue, WrapWithCondition, Local, Share and Operation call sites need a reviewed Mixin/Forge alternative or an explicitly approved target dependency.
- **Minecraft 1.21.1 API drift:** component-related classes, particle/potion types, criterion generics, GlobalPos construction, WoodType properties, fire flammability registration and other signature differences need version-specific implementations.
- **Event bus semantics:** subscriber routing and the differing IEventBus contracts are only adapted for the verified call shapes. Other usages remain manual review.
- **Runtime parity:** client/server launch, world generation, saved-world migration, packet behavior, rendering and mixin behavior are not established by compilation.

These gates appear in the generated migration report against the source files that use the affected identifiers. They do not mean those features have been ported.

## Latest benchmark evidence

Windows GitHub Actions CI **#570** (2026-12-23) used Java 21 for the migration engine and Java 17 / Forge 47.4.28 for the generated target:

- Engine build and tests: passed.
- Bundled profile and project scanner/planner checks: passed.
- Multi-module Subterrous source assembly: passed.
- Generated ForgeGradle configuration: passed.
- Narrow Data Component NBT helper/callsite compile fixture: passed.
- Generated Subterrous Java compilation: **failed**, with **1,891 compiler diagnostics across 216 Java source files**.
- Forge mod JAR: **not built**; the JAR step was skipped because the generated source set remains blocked.
- The migration report contains **217 manual-gate findings**, including 23 component-map/buffer-codec, 45 MixinExtras, 53 NexusLib and 49 Minecraft API-surface matches.

The CI workflow is intentionally allowed to publish diagnostic artifacts after the generated project fails so the missing work can be inspected. Its overall green status means the migration engine and evidence workflow completed; it is not a claim that Subterrous was ported or that a runnable JAR exists.

## Expected next work

Resolve the four newly explicit compatibility groups and the remaining Forge 1.20.1 API diagnostics in small, source-backed vertical slices. After each slice, rerun the generated target compile. Do not remove manual gates or skip source files merely to obtain a green build. A JAR can be claimed only after the full generated source set compiles, a single valid mod archive is verified, and runtime checks are completed.
