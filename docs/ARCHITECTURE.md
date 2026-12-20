# Architecture

## Dependency direction
core contains shared models and profile loading. scanner depends on core. migrator depends on core and scanner. CLI and Studio depend on the same services. No engine module depends on the UI.

    Studio (Swing) ─┐
                    ├── shared engine services
    CLI ────────────┘          |
                       +-------+-------+
                       |               |
                     core           scanner
                                       |
                                    migrator

## Core
Typed records describe project files, module/source-set membership, findings, profiles, mappings, and migration reports. Profile JSON is loaded through Jackson.

## Scanner
The scanner uses Java NIO file-tree traversal without following symbolic links. It excludes build caches and VCS internals from the scan boundary, but inventories ordinary source, resource, metadata, binary, and unknown files. SHA-256 is streamed from disk.

Module discovery is conservative: nearest Gradle build file and conventional source-set layout are used. File-kind detection reserves GRADLE for .gradle/.gradle.kts scripts and root/module-level gradle.properties; resource .properties files remain resources. The scanner reads Gradle build files as text but does not execute scripts. Explicit plugin IDs classify a module as COMMON, NEOFORGE, FORGE or FABRIC; the conventional Gradle `buildSrc` directory is classified separately as BUILD_LOGIC; conflicting or unrecognized loader markers remain UNKNOWN. Directory names are never treated as proof of loader identity.

For role-based profiles, `ProjectLayoutSelector` selects source modules by their detected role, excludes explicitly named loader modules, and records existing target modules as references. It merges selected Java source sets and approved resources into the target source tree, includes generated resource roots declared by the profile, and preserves original loader metadata and build scripts under `1N0F-MANUAL-INPUTS`. Profile-declared `manualResourcePaths` (currently data-pack resources, mixin configurations and the access transformer) are preserved separately and add blockers until dedicated target-schema rules exist. These manual resources do not also receive a duplicate `RESOURCE_NOT_TRANSFORMED` warning. Unknown source modules and destination collisions are also blockers. It never copies an existing target source tree into the new source set.

## Java transformation
Eclipse JDT parses Java source into a compilation unit. ASTRewrite edits exact import declarations and corresponding unambiguous type/annotation references. It does not replace strings, comments, method bodies, or similarly named symbols globally.

The transformer parses source using the profile's declared source Java level and performs a second syntax check using the target Java level. Syntax unavailable at the target level is a blocker tied to the source file and line. This is a syntax compatibility check, not a source downleveling transformation.

The first profile contains exact NeoForge/Forge import mappings and a growing set of narrow, version-gated Java transformations. The original five rules are:

- `DyeColorMapColorRule` changes only confirmed `BlockBehaviour.Properties.mapColor(DyeColor)` arguments to `getMapColor()`. It requires explicit type evidence from an import or fully-qualified enum constant, and ambiguous variable names are left unchanged.
- `DropExperienceBlockConstructorRule` swaps the exact two-argument `DropExperienceBlock` form only when the first argument is `UniformInt.of(min, max)` and the second is a `BlockBehaviour.Properties` factory chain. Calls with comments inside the constructor are left untouched so their placement is preserved.
- `ColoredFallingBlockSandBlockRule` replaces `ColoredFallingBlock` with `SandBlock` only when every type reference is understood and every constructor has either an integer-literal color or an imported `ColorRGBA(integerLiteral)` wrapper plus a `BlockBehaviour.Properties` factory chain. It supports an exact package wildcard import, removes `ColorRGBA` only when no other references remain, and leaves comments, variable colors, or unrelated uses untouched.
- `DiodeBlockCodecRule` removes only the exact protected `MapCodec<? extends DiodeBlock> codec()` override from a `DiodeBlock` subclass when its body is a single `simpleCodec(CurrentClass::new)` return. Similar methods, other return types, non-Diode subclasses, and methods containing comments remain untouched; the `MapCodec` import is removed only when no other references remain.

All rules are limited to Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge. `DeferredRegisterRegistryRule` adapts generic `DeferredRegister.create(BuiltInRegistries.X, modId)` calls to verified Forge 1.20.1 `ForgeRegistries` fields. `GAME_EVENT` is converted to the Forge-compatible `Registries.GAME_EVENT` ResourceKey overload; existing `create(Registries.X, modId)` calls are left intact. Unknown source registry fields are API blockers. NeoForge's specialized `DeferredRegister.Blocks`, `Items`, `Entities`, and `DataComponents` types/factories remain blockers because they have no safe one-to-one target equivalent.

`ResourceLocationFactoryRule` converts only the exact two-argument `ResourceLocation.fromNamespaceAndPath(namespace, path)` call to `new ResourceLocation(namespace, path)`. It supports imported and fully-qualified receivers and leaves unrelated methods such as `tryParse` unchanged.

`EventBusSubscriberRule` maps the top-level NeoForge `EventBusSubscriber` annotation and nested `Bus` type to Forge's `Mod.EventBusSubscriber`; it rewrites the deprecated NeoForge `Bus.GAME` constant to Forge's `Bus.FORGE` so the target source remains syntactically valid. This is deliberately paired with a manual gate. NeoForge 1.21.1 automatically routes each annotated handler according to whether its event type implements `IModBusEvent`, allowing mod-bus and game-bus listeners in one class. Forge 1.20.1 selects a single bus for the entire subscriber class. A successful name rewrite is therefore not proof of equivalent routing; every such class must be reviewed, and mixed subscribers may need to be split.

The profile maps the shared type surfaces `FMLEnvironment` (`dist`, `production`), `FMLPaths` (shared path enum constants and accessors), and `Dist`. It also maps `FMLDedicatedServerSetupEvent`, `FMLLoadCompleteEvent`, `InterModEnqueueEvent`, `InterModProcessEvent`, and `InterModComms` after checking the pinned source and target APIs: event types, inherited `enqueueWork` and IMC stream methods, `sendTo`/`getMessages`, and `IMCMessage` record accessors. `ParallelDispatchEvent` and `ModLifecycleEvent` remain unmapped because their constructors differ: NeoForge 1.21.1 accepts `DeferredWorkQueue`, while Forge 1.20.1 accepts `ModLoadingStage`. Their inheritance and constructor forms need a dedicated adapter. These type mappings do not claim runtime lifecycle scheduling or sided-behavior parity. `FMLLoader` and `FMLJavaModLoadingContext` are not mapped wholesale because their source/target APIs differ. `ModConstructorContextRule` adapts public `@Mod` constructors only when every injected parameter is a supported `IEventBus` and/or `Dist`, replacing them with a target `FMLJavaModLoadingContext` and recreating locals. Imported and fully-qualified forms are covered. Unsupported `ModContainer`/`FMLModContainer`, annotated, varargs, duplicate and unknown injection parameters remain blockers. Explicit `this(...)`/`super(...)` invocations remain first; locals are inserted after them only when their arguments do not reference removed parameters.

The `IEventBus` import mapping is not a semantic API match by itself. The pinned NeoForge branch identifies Bus 8.0.2, while the Forge 1.20.1 target build identifies EventBus 6.2.33. In the source API `IEventBus.post(event)` returns the event; in the target API `post(event)` returns `boolean` (the target also provides `fire(event)` returning the event). `EventBusPostReturnRule` safely converts only one-argument `post(event)` invocations whose returned value is used and whose receiver is an explicitly typed `IEventBus` method parameter or a proven typed field referenced as `this.field` or an unqualified field name when no local/parameter shadows it. Calls used only as statements remain `post(event)`. `EventBusAddListenerRule` adapts four verified shapes: `(Class<T>, Consumer<T>)`, `(EventPriority, Class<T>, Consumer<T>)`, `(boolean, Consumer<T>)`, and `(boolean, Class<T>, Consumer<T>)`, inserting `EventPriority.NORMAL` and/or `false` to match Forge 6.2.33. For Class arguments, it also accepts parameters and fields explicitly typed `Class<? extends Event>`; field references may use `this.field` or an unqualified name when no parameter/local shadows it. Existing `(EventPriority, boolean, Consumer<T>)` and `(EventPriority, boolean, Class<T>, Consumer<T>)` shapes are left unchanged when their argument types are explicit. `Class<?>`, local/ambiguous Class variables, unknown boolean/priority expressions, other overload forms, phase-post calls, and unrecognized receivers remain manual blockers under `neoforge-eventbus-api-semantics`. The receiver analysis deliberately rejects shadowed names and does not infer a field from an unrelated local variable. `SubscribeEvent`'s `priority` and `receiveCanceled` members were checked independently and match. This gate is separate from the `EventBusSubscriber` routing gate, which covers automatic per-handler mod/game-bus assignment.

Loader matching accepts the production profile labels `NeoForge 21.1.x` and `Forge 47.x`. All transformations run through the same ASTRewrite transaction; postconditions and blockers remain separate. Unit tests cover positive cases, unsupported direction, ResourceKey calls, wildcard imports, fully-qualified receivers, nested annotation imports, manual gates, constructor injection forms, the EventBus API semantics gate, unqualified typed-field receivers, and parameter-shadowing cases.

These rules do not transform Data Components, payload protocols, constructor-injected mod contexts, full event routing, Gradle plugins, world generation, rendering APIs, mixins, access transformers, or arbitrary code.

## Target build model
A profile may declare a ForgeBuildProfile with an exact Gradle wrapper version, ForgeGradle plugin selector, Forge version, mappings, Minecraft/Forge/loader ranges, mod version override, explicitly approved dependencies, and exact `metadataPropertyPaths`. ForgeBuildGenerator reads selected source NeoForge metadata plus selected source Gradle properties and only the extra property paths explicitly whitelisted by the profile. This allows a paired reference workspace to expose truly shared metadata without implicitly trusting every reference file. Conflicting values for the same property produce a blocker and suppress build generation. The generator resolves declared placeholders and emits a new Forge settings.gradle, build.gradle, gradle.properties, wrapper, and META-INF/mods.toml. It does not copy an existing target build file as the generated build.

Source dependency inventory is static and deliberately non-executing. It recognizes quoted Maven coordinates, Groovy named coordinates, and library/bundle aliases from selected Gradle version catalogs when each resolves to a fixed version. A profile can approve an identical target coordinate through `dependencies` or map one exact source tuple to a different target tuple through `dependencyMappings`. Every mapping records source coordinate, target coordinate, configuration, optional HTTPS repository and rationale; generated Forge dependencies use only the approved target coordinates. Unknown aliases, dynamic/ranged versions, unapproved coordinates and conflicting catalog declarations remain blockers.

External mod dependencies declared in NeoForge `mods.toml` metadata use a separate exact mapping model. A profile may map `(source modId, source versionRange)` to a Forge target mod ID and target version range, while explicitly supplying `mandatory`, `ordering`, and `side`. The generator adds only exact matches to target `mods.toml`; a missing mapping or a different source range remains a blocker. Maven artifact mappings never imply mod-ID mappings.

This is not yet the fully resolved Gradle dependency graph. The engine does not currently resolve project dependencies, platforms/BOM constraints, Gradle variants and attributes, transitive components, capabilities, or external mod artifact availability/compatibility. Those forms remain review/blocker territory until a dedicated model and validation path exists. No source Gradle build script is executed to discover dependencies. The generated project is a target build skeleton, not proof that dependencies resolve, Java compiles, a JAR is produced, or the mod runs. CI must invoke the generated wrapper separately before claiming that the Gradle model configures.

## Migration output
The source project is copied to a temporary sibling staging directory. Transformations run against that copy. The output directory must not already exist and cannot overlap the source. If a blocker or transform failure occurs in strict mode, no output is committed.

## Studio
Studio is a local desktop client built on Swing and FlatLaf's macOS dark theme. It uses the shared ProjectMigrationService and never uploads project sources. The project row provides Browse, conditional Clear, and Port to Forge; the window does not display permanent profile strings or an output-path preview. Choosing or dropping a folder only selects it. Port to Forge verifies a Gradle build and recognizable NeoForge marker, then runs scanning, planning, and strict migration in one background operation. A non-matching folder is rejected before output is created. Output is created beside the source using a collision-safe new folder name. If strict migration is blocked, Studio shows a full-width issue list and exposes no download action. If a copy is created, the result workspace shows Download ZIP and Open folder; the ZIP contains the generated source project and migration report under one root folder. The archive is not a compiled mod JAR. The Studio has no separate Analyze/Create copy steps, file-inventory dashboard, profile-wide compatibility tab, or verbose technical inspector. Only buttons use rounded corners; all other surfaces remain square.

## Extension points
Future engine work should add typed rule providers for:
- Gradle and dependency graphs;
- registries and event lifecycle;
- networking and serialization;
- data components and NBT/capabilities;
- rendering and client setup;
- world generation and codecs;
- mixins/access transformers;
- JSON, TOML, tags, recipes, loot tables, advancements and resource-pack schemas.

Each provider must expose preconditions, transformation, postconditions, and fixtures.
