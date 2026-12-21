# Roadmap

## 0.1 Foundation

- [x] Repository architecture and standard
- [x] Safe filesystem scanner
- [x] Module and source-set inventory
- [x] Versioned first migration profile
- [x] Exact Java AST import/type/annotation rewrites
- [x] Unknown import and manual-gate blockers
- [x] Transactional output directory
- [x] CLI
- [x] Desktop Studio shell with a functional scanner
- [x] Windows CI

## 0.2 Build model

- [x] Gradle module loader-role detection from explicit plugin IDs
- [x] Separate Gradle `buildSrc` build logic from mod source modules
- [x] Profile-driven source-module and source-set selection
- [x] Collision-safe assembly of common plus selected loader source roots
- [x] Preserve profile-declared schema-sensitive resource roots as manual inputs with strict-mode blockers
- [ ] Gradle Tooling API project model
- [x] Static source dependency inventory, fixed-version version-catalog aliases/bundles, and exact profile-driven source-to-target Maven mappings
- [ ] Resolved Gradle dependency graph with transitive components, variants, attributes and platform constraints
- [x] Profile-driven ForgeGradle project skeleton generation and wrapper provisioning
- [x] Basic NeoForge mod metadata to Forge mods.toml generation
- [x] Target ForgeGradle configuration check through the generated wrapper (`help` on the pinned Windows reference case); target compilation remains separate
- [x] Exact profile-driven external NeoForge mod ID/version-range mappings into Forge `mods.toml`
- [ ] Full NeoForge dependency graph conversion, external mod artifact availability, optional dependency coverage and source-to-target artifact resolution
- [x] Java source syntax compatibility analysis against the target language level
- [x] Java 21 simple record patterns to Java 17 for direct if-blocks and short-circuit && expressions
- [ ] General Java pattern scope and nested/guarded record-pattern conversion

## 0.7.1 Torch and interaction result adapters

- [x] Adapt exact ItemInteractionResult useItemOn override and remaining same-file helper return/static references
- [x] Adapt CrystalTorchBlock to Forge 1.20.1 TorchBlock constructor and remove exact null codec override
- [ ] Re-run full Subterrous Forge compile and resolve remaining independent API families

## 0.3 Minecraft API rules

- [x] DyeColor to MapColor for confirmed block-property mapColor calls
- [x] Exact Minecraft 1.21.1 `BootstrapContext` to 1.20.1 `BootstapContext` type-name mapping; other worldgen API compatibility remains separate
- [x] DropExperienceBlock constructor argument order for the exact target-version signature
- [x] ColoredFallingBlock to SandBlock for the confirmed color/properties constructor
- [x] BlockBehaviour.Properties.ofFullCopy to copy for confirmed receivers
- [x] Remove the exact unsupported DiodeBlock MapCodec codec() override for the pinned 1.20.1 Forge target
- [x] Generic `DeferredRegister.create(BuiltInRegistries.X, modId)` mappings for verified Forge registries, including the `GAME_EVENT` ResourceKey overload
- [ ] Specialized `DeferredRegister.Blocks`, `Items`, `Entities` and `DataComponents` APIs
- [x] Exact two-argument `ResourceLocation.fromNamespaceAndPath` to constructor adaptation
- [x] `RegisterEvent`, shared FML `FMLEnvironment`/`FMLPaths`/`Dist` type mappings
- [x] Partial `EventBusSubscriber` nested-annotation and `GAME`→`FORGE` conversion with an explicit manual routing blocker
- [x] Version-specific manual gate for NeoForge Bus 8.0.2 vs Forge EventBus 6.2.33 (`IEventBus.post` return type and `addListener` overloads)
- [x] Narrow AST adapter for value-returning `IEventBus.post(event)` on explicitly typed parameters and proven field receivers (`this.field` or unqualified, unshadowed field; `fire(event)` target)
- [x] Conservative adapters for four verified `IEventBus.addListener` call shapes with explicit `Class`/boolean/priority evidence; supports `Class<? extends Event>` parameters and fields, including `this.field`, and blocks `Class<?>`, local and shadowed variables
- [ ] Per-phase `IEventBus.post`, local/ambiguous `Class` variables, unknown boolean/priority expressions, and remaining `addListener` overloads
- [ ] Per-handler `IModBusEvent` routing equivalence and mixed subscriber splitting
- [x] Supported `@Mod` constructor injection (`IEventBus` and/or `Dist`) adapted to Forge 1.20.1 `FMLJavaModLoadingContext`, including imported and fully-qualified parameter forms
- [ ] `ModContainer`/`FMLModContainer` and other unsupported constructor injection shapes
- [x] Exact FML lifecycle and sided event type mappings for dedicated-server setup, load complete, IMC enqueue/process, plus `InterModComms` API mappings
- [x] Narrow direct `Event implements ICancellableEvent` to Forge `@Cancelable` adapter, including imported and fully-qualified interface references, both inherited cancellation super calls, and blockers for other type usages
- [ ] `ParallelDispatchEvent`/`ModLifecycleEvent` constructor adaptation and runtime lifecycle/sided behavior validation
- [ ] Cancellable event custom/inherited base-class hierarchy and other `ICancellableEvent` type usages
- [x] Payload registration inventory reports message type, codec, handler, phase/direction, handler-thread choice, and optional/versioned registrar modifiers
- [ ] Networking and payload conversion
- [x] Built-in ItemStack DataComponents read/write/update and bulk patch callsite inventory with receiver checks and value/default reporting
- [x] Custom DataComponentType registration inventory with registration IDs, persistence codecs and network codecs
- [x] Project-wide cross-file links from custom DataComponent registrations to ItemStack access sites, with ambiguity blockers
- [ ] Data Components to target persistence/synchronization model (primitive NBT adapter covers an exact scalar codec allow-list; share-tag parity, bulk patch semantics and runtime behavior remain unverified)
- [ ] Rendering and model layer
- [ ] Worldgen codecs and datapack schema
- [ ] Mixin and access-transformer validation

## 0.3.1 Synched entity data

- [x] Adapt exact 1.21.1 SynchedEntityData.Builder override to Forge 1.20.1 parameterless defineSynchedData
- [x] Convert direct definitions and super calls
- [x] Split fluent builder define chains in source order
- [ ] Verify remaining entity data serializers and runtime synchronization behavior

## 0.3.2 Tooltip and criterion compatibility

- [x] Convert the exact BulwarkItem TooltipContext pass-through to Forge Level
- [x] Remove the source-only Criterion<T> type argument for the explicit Minecraft Criterion import
- [ ] Confirm full target compile no longer reports these API mismatches

## 0.4 Resource pipeline

- [ ] JSON schema-aware transformations
- [ ] Datapack/resource-pack inventory and validation
- [ ] Generated resource provenance
- [ ] Structure/NBT compatibility inspection

## 0.5 Verification

- [ ] Build execution profiles and isolated worktrees
- [ ] Dedicated-server startup checks
- [ ] Client startup checks
- [ ] GameTest integration
- [ ] Registry and worldgen parity manifests
- [ ] Validation dashboard and signed reports

## 0.7 Config API and constructor context

- [x] Exact target mappings for ModContainer, ModConfig and ModConfigSpec
- [x] Profile-gated ModContainer constructor restoration through ModLoadingContext
- [x] Proven boolean, integer and decimal config getters to ConfigValue.get()
- [x] Proven ModContainer.registerConfig calls redirected to ModLoadingContext
- [ ] Re-run full Subterrous Forge compile after the config adapter
- [ ] Runtime-check common/client config loading and restart semantics

## 0.7.2 GUI compatibility

- [x] Port the two-texture StyledEditBox WidgetSprites selection to explicit ResourceLocations
- [x] Convert the unused STBetaGui DeltaTracker parameter to legacy partialTick float
- [ ] Build and runtime-check the ledger screen and GUI helper on Forge 1.20.1

## 0.7.3 ForgeGradle external dependencies

- [x] Exact 1.21.1 NeoForge `BlockSource` to Forge 1.20.1 `net.minecraft.core.BlockSource` package mapping
- [x] Generate exact profile-approved Curse Maven coordinates through ForgeGradle fg.deobf
- [x] Pin the Subterrous JEI target dependency to a Minecraft 1.20.1 Forge artifact, not the source 1.21.1 file ID
- [ ] Verify JEI 1.20.1 API compatibility of the migrated plugin source

## 0.6 Adaptive planning and execution

- [x] Fixed 128-feature project representation and evidence-gated strategy ranking
- [x] Two-hidden-layer 64/64 feed-forward model with deterministic local bootstrap training
- [x] Expert-fixture corpus and training-loss regression visibility
- [x] Neural strategy recommendations integrated into normal migration findings
- [x] Parallel Java AST transformation using all detected logical processors by default, with an explicit worker cap
- [ ] Collect verified BUILT/RUNTIME_CHECKED/PARITY_VALIDATED experiences locally
- [ ] Train and evaluate against a held-out corpus of real migration outcomes
- [ ] Let strategy providers consume planner ordering and project-specific execution plans
- [ ] Persist versioned model weights and training provenance

## 0.9 Target JAR as the migration output

- [x] Exact no-library `NLServices.PLATFORM.isModLoaded` and `isDevelopmentEnvironment` calls mapped to selected common `Services.PLATFORM`; remaining NLServices services remain blockers until separately adapted
- [x] Exact `NeoForgePlatformHelper` adaptation for the ModList package and FMLLoader production check; full-project compile remains blocked by unrelated APIs
- [ ] No-library Forge `DeferredRegister` adapter for the verified NexusLib registry method subset and generated block-family/item-group support, pending full target compile
- [ ] No-library Forge client service adapter for render-layer, item predicate and particle-provider registrations, pending full target compile
- [x] Generate the no-external-libraries target profile and optional integration exclusions
- [x] Keep unreplaced NexusLib API calls as explicit blockers
- [x] Add a CI stage that runs Gradle clean build and validates the reobfuscated mod archive
- [x] Add automatic target JDK discovery, Gradle clean build, and JAR validation to the shared build service
- [x] Invoke the target JAR build automatically from CLI and Studio
- [ ] Pass the full Subterrous compile and produce a verified Forge mod JAR
- [ ] Run client/server startup and gameplay regression checks

## 1.0

A profile is release-ready only when its documented feature coverage is backed by fixtures, target builds, runtime tests, and project-specific regression evidence.

## Subterrous reference gate

- [x] Document the pinned mixed source/target workspace and verified partial-build baseline
- [x] Recognize the actual source roots and exclude the Fabric adapter and existing Forge target
- [x] Assemble selected Java/resource roots with collision detection, provenance, and manual handling of schema-sensitive resources
- [x] Generate the Forge 1.20.1 build model from the profile and verify its wrapper configuration
- [ ] Port the supported API and subsystem slices through tested rules
- [ ] Compile the generated output on Windows with Java 17 and Forge 47.4.28
- [ ] Run client/server and project-specific parity checks before claiming runtime or gameplay completion

The reference is a partial port. Passing its current build is not a complete-port acceptance result.

- [ ] Verify local no-library optional compat manager, feature replacement, PTM and selected-item nametag hooks against runtime behavior
- [ ] Verify `registerForHolder` and optional datapack integration on Forge 1.20.1
- [ ] Complete source-wide `RecipeOutput` to `Consumer<FinishedRecipe>` migration with full compile coverage
