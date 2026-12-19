# Validation policy

1N0F separates structural, compile-time, runtime, and behavior validation.

## Current checks

The foundation implementation can:
- enumerate files and source sets;
- calculate SHA-256 for files;
- recognize Gradle modules and project metadata;
- parse Java source with Eclipse JDT;
- apply exact profile mappings;
- report unresolved NeoForge imports;
- detect configured manual gates;
- verify that the source tree was not used as the output destination;
- produce a migration report.

## Required before a profile can be called production-ready

| Area | Required evidence |
|---|---|
| Build system | Target Forge Gradle configuration and dependency resolution |
| Metadata | Correct mod metadata, loader ranges and Java requirement |
| Registries | Expected registration IDs and counts |
| Serialization | Save/load compatibility for all changed persistent data |
| Networking | Packet direction, codec, thread and payload compatibility |
| World generation | Biome, feature, placement, structure and codec checks |
| Resources | Models, textures, language, recipes, loot, tags and advancements |
| Mixins | Target signatures, refmaps and injection-point tests |
| Client | Startup and rendering smoke tests |
| Dedicated server | Startup and server-side behavior |
| Gameplay | Project-specific regression tests and representative worlds |

A build passing is only BUILT. It does not automatically produce RUNTIME_CHECKED or PARITY_VALIDATED.

## Strict mode

Strict migration refuses to create output when:
- an unresolved source-loader import is found;
- a configured blocked/manual gate is found;
- Java parsing fails;
- project source and output paths overlap;
- the output directory already exists.

The explicit allow-manual-gates option creates an auditable working copy but labels unresolved gates. It never upgrades the result's validation level.
