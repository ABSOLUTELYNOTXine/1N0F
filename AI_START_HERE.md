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
6. Unknown source-loader APIs and configured manual gates must block strict migration.
7. Every rule needs a stable ID, exact preconditions, a transformation, postconditions, and tests.
8. Every transform must be attributable in the report to a rule and source file.
9. A successful compilation is not proof of gameplay parity.
10. Do not claim 100% automatic portability for arbitrary mods. The measurable objective is zero silent failures and complete, auditable accounting of supported and unsupported changes.
11. Preserve the user's existing XineMain.png unchanged. Do not use it as a profile picture, logo, or packaged Studio asset.
12. Keep Studio as one focused desktop workspace, not a dashboard or wizard. Use a macOS-first visual language with FlatLaf's macOS dark theme, the Onyx graphite palette, clear typography, and restrained semantic color. Only buttons may have rounded corners. Panels, logo backplates, text fields, tables, scroll panes, split panes, and progress indicators must remain square. Keep the native window frame of the host operating system; do not draw fake macOS traffic lights on Windows.
13. Keep the project row compact: project path, Browse, conditional Clear, and one primary Port to Forge button. Do not show persistent source/target version labels, output previews, metric cards, or generic onboarding copy in the main window.
14. Choosing or dropping a project folder only selects it. Port to Forge performs project preflight, scanning, planning, and strict migration in one operation; Enter in the path field triggers the same operation. Do not expose a separate Analyze or Create copy step. The output is created beside the source in a new non-existing folder, adding a numeric suffix when needed. Do not show a permanent output preview. Clear is visible only when a path is selected. Disable project controls during migration.
15. Studio is a single-workspace flow, not a multi-tab dashboard. Show only the findings relevant to the completed port attempt and the generated output actions. Do not expose a general file inventory or profile-wide compatibility catalogue in the main Studio workflow.
16. Show findings as a compact issue list. Allow opening the affected source file and copying its path. Keep issue names readable and concise; detailed explanations belong in the generated migration report, not a permanent split inspector. Never claim validation that was not performed.
17. Keep the empty workspace to one direct folder drop affordance. After selection, show Ready to port; while work runs, show Porting project…. Do not add cards, metrics, tutorials, output descriptions, or promotional content.
18. The source project is the primary migration input. Do not add a separate JAR workflow unless it materially advances source-project migration.
19. Keep source formatting stable. AST rewriting should edit only the required syntax nodes.
20. Tests must cover scanner exclusions, module/source-set detection, known Java mappings, unknown import blockers, strict-mode behavior, source immutability, output reporting, collision-safe Studio output naming, rejection of non-Gradle/non-NeoForge folders, safe ZIP export contents and overwrite handling, and square non-button surfaces.
21. Before using Subterrous as a migration benchmark, read docs/REFERENCE_CASES.md. Subterrous-PORT is a mixed source/reference/target workspace and an explicitly partial port. Never scan or migrate its repository root as if it were a clean NeoForge source tree. Keep source roots, excluded loader modules and the existing Forge target source set distinct.
22. The scanner classifies Gradle modules only from explicit loader plugin IDs. Unknown or conflicting markers remain UNKNOWN.
23. Role-based project layouts select source modules, excluded loader modules, and reference target modules through the profile. Never copy a pre-existing target source set as source. Merge only declared source sets and generated resource roots, detect case-insensitive output collisions, preserve original build and loader metadata as manual inputs until transformed, and block unclassified source modules.
24. Version-gated API rules must match the exact profile direction while accepting the profile's full versioned loader labels, not just shortened labels used in examples. Positive integration tests must prove that each supported rule actually appears in the generated migration report.
25. Resources declared by `manualResourcePaths` must be preserved as manual inputs and block strict migration until target schema/loader-specific transformations exist. Never copy unvalidated data packs, mixin configurations, or access transformers into target runtime resources.
26. Treat Gradle's conventional root `buildSrc` as BUILD_LOGIC, never as a loader module or mod source. Keep it separate from the generated Forge source set unless a dedicated build-logic migration rule is available.
27. Gradle classification is path-aware: only Gradle scripts and root/module-level gradle.properties are build inputs. OptiFine and other resource .properties files must stay under runtime assets unless their profile says otherwise.
28. A ForgeBuildProfile is the only source of target Forge build versions and approved dependencies. Generate new settings/build files and mods.toml from that profile; preserve unapproved source Maven coordinates and external mod IDs as blockers. A generated build skeleton is not a compiled or runtime-validated mod.
29. Windows reference CI must run the generated Gradle wrapper against the generated target project (at least help) before claiming that the target build model configures.
30. The Forge build generator may read Gradle properties only from selected source modules or exact paths explicitly listed in `ForgeBuildProfile.metadataPropertyPaths`. A reference-only root build is never a trusted metadata source by default. Conflicting property values block generated build metadata; never choose one silently.
31. Source Maven dependencies may be resolved from exact quoted/named Gradle coordinates or fixed-version libraries and bundles in selected `gradle/libs.versions.toml` catalogs. `ForgeBuildProfile.dependencyMappings` is an exact source-coordinate to target-coordinate allow-list; generated output and the dependency report must retain both coordinates and the mapping rationale. Dynamic/ranged versions, unknown aliases, and unapproved coordinates remain blockers. This static inventory is not a resolved Gradle graph and does not prove transitive/variant/platform compatibility.
32. External NeoForge mod dependencies in `neoforge.mods.toml` are separate from Maven artifacts. A profile may map only an exact `(source modId, source versionRange)` to a target Forge `modId` and version range, with explicit `mandatory`, `ordering`, `side`, and rationale. Mismatched ranges and unknown mod IDs remain blockers; do not infer an equivalent Forge mod from a similar name.
33. `DeferredRegisterRegistryRule` is pinned to 1.21.1 NeoForge → 1.20.1 Forge. Generic `DeferredRegister.create(BuiltInRegistries.X, modId)` calls may map only to verified Forge registries; `GAME_EVENT` uses `Registries.GAME_EVENT`. Keep existing `Registries.X` ResourceKey calls unchanged. Unknown registry fields and specialized `DeferredRegister.Blocks/Items/Entities/DataComponents` APIs must remain blockers until dedicated adapters exist.
34. `ResourceLocationFactoryRule` converts only the exact two-argument `ResourceLocation.fromNamespaceAndPath(namespace, path)` form to the 1.20.1 constructor; unrelated factories/parsers remain untouched.
35. `EventBusSubscriberRule` may map NeoForge's top-level annotation and `Bus.GAME` enum to Forge's nested `Mod.EventBusSubscriber` and `Bus.FORGE`. The profile must retain the `neoforge-event-bus-subscriber-routing` manual gate because NeoForge routes per event type (`IModBusEvent`) while Forge 1.20.1 selects one bus per subscriber class. Do not report these classes as semantically ported until each handler's bus is checked.
36. Exact FML type mappings may include shared `FMLEnvironment`, `FMLPaths`, and `Dist` surfaces. Do not add a blanket `FMLLoader` or `FMLJavaModLoadingContext` mapping: the 1.21.1 source and 1.20.1 target APIs differ. `ModConstructorContextRule` adapts public `@Mod` constructors whose complete injection list consists only of `IEventBus` and/or `Dist`: it replaces the parameter list with `FMLJavaModLoadingContext` and restores local variables from `getModEventBus()` and `FMLEnvironment.dist`. This is tested for imported and fully-qualified parameter types. `ModContainer`, `FMLModContainer`, annotated/varargs parameters, duplicate injection types, and other constructor injection shapes remain blockers; explicit `this(...)`/`super(...)` calls that reference injected parameters are also blocked.
37. Do not treat the `IEventBus` import mapping as proof of API compatibility. NeoForge Bus 8.0.2 `post(event)` returns the event, while Forge EventBus 6.2.33 `post(event)` returns `boolean` and `fire(event)` returns the event. `EventBusPostReturnRule` changes only value-used one-argument calls on proven typed receivers; statement-only `post` calls remain unchanged. `EventBusAddListenerRule` adapts four verified overloads by inserting `EventPriority.NORMAL` and/or `false`. It accepts `Class<? extends Event>` parameters and fields, while `Class<?>`, local/ambiguous references, unknown booleans/priorities, per-phase post and unverified overloads remain blockers. The `neoforge-eventbus-api-semantics` gate must remain.
38. FML lifecycle mappings may include `FMLDedicatedServerSetupEvent`, `FMLLoadCompleteEvent`, `InterModEnqueueEvent`, `InterModProcessEvent`, and `InterModComms` only for the pinned 1.21.1 NeoForge → 1.20.1 Forge profile. Their mod-facing event types, inherited `enqueueWork`/IMC stream methods, `InterModComms.sendTo`/`getMessages`, and `IMCMessage` record accessors were checked against both versions. Do not map `ParallelDispatchEvent` or `ModLifecycleEvent` wholesale yet: their constructors differ (`DeferredWorkQueue` on the source, `ModLoadingStage` on the target), so explicit inheritance/constructor use needs a dedicated adapter. Type mapping does not validate runtime lifecycle scheduling or side behavior.
39. `CancellableEventRule` adapts `net.neoforged.bus.api.ICancellableEvent` when used directly in `implements` on a class that directly extends NeoForge `Event`. It accepts an explicit import or a fully-qualified interface reference, replaces the interface with Forge `@Cancelable`, and converts supported `ICancellableEvent.super.setCanceled/isCanceled` calls into inherited `super` calls. If the interface is also used as a parameter, field, generic bound or other type, the source does not directly extend Event, or an unsupported qualified super call exists, leave the source unchanged and report a blocker. Wildcard imports are not used to infer this adapter. This does not establish cancellation parity for custom event hierarchies or runtime dispatch.
40. `NetworkPayloadRule` is a report-only analyzer for NeoForge 1.21.1. For proven `PayloadRegistrar` calls it records payload type, `StreamCodec`, handler, play/configuration/all-phase direction, explicit `executesOn(...)` choice, and `optional()`/`versioned()` modifiers. It does not rewrite packet classes. Forge 1.20.1 requires explicit stable `SimpleChannel` message IDs, `FriendlyByteBuf` encoders/decoders, `NetworkDirection`, version predicates, packet distribution and handler scheduling. Keep `neoforge-payload-networking` blocked until each message's serialization and runtime behavior has a dedicated transformation and target test.
41. `DataComponentUsageRule` is a report-only analyzer for the pinned NeoForge 1.21.1 profile. It recognizes built-in `ItemStack.get`, `getOrDefault`, `set`, `remove`, and `has` calls when the receiver is proven to be an `ItemStack` (imported or fully-qualified) and the component argument is a `DataComponents` field or explicitly static-imported field. Each blocker retains the operation, component expression and setter value/default where applicable. Do not replace these calls with generic NBT access: a target adapter must define a stable per-component key, codec/type validation, absence/default behavior, copying and synchronization semantics. Custom component registrations and accesses remain blocked until a dedicated model is implemented.
42. `DataComponentRegistrationRule` inventories `registerComponentType` calls only when the receiver is proven to be `DeferredRegister.DataComponents`, either through an explicit/wildcard import or a fully-qualified type, or through `DeferredRegister.createDataComponents(...)`. It supports typed parameters, fields and locals, inferred `var` locals initialized from that factory, and direct factory chains. For lambda builders it records the registration ID, `.persistent(...)` codec and `.networkSynchronized(...)` codec. It does not generate target NBT helpers: registration definitions must be reconciled with all reads/writes, storage keys, copying and packet behavior before a component adapter can be considered safe. Unverified receiver types and non-lambda builder expressions remain unresolved.

## Current implementation map

- core: shared models and profile loading
- scanner: filesystem inventory, Gradle module/source-set discovery, and explicit plugin-ID loader-role classification
- migrator: Eclipse JDT AST transformations, profile-driven module selection/assembly, version-gated registry/ResourceLocation/event subscriber adapters, FML type mappings, and staged project output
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
