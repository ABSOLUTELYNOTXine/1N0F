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

Module discovery is conservative: nearest Gradle build file and conventional source-set layout are used. The scanner does not execute Gradle scripts.

## Java transformation
Eclipse JDT parses Java source into a compilation unit. ASTRewrite edits exact import declarations and corresponding unambiguous type/annotation references. It does not replace strings, comments, method bodies, or similarly named symbols globally.

The first profile only contains a small set of exact NeoForge/Forge import mappings. It does not transform Data Components, payload protocols, Gradle plugins, world generation, rendering APIs, mixins, access transformers, or arbitrary code.

## Migration output
The source project is copied to a temporary sibling staging directory. Transformations run against that copy. The output directory must not already exist and cannot overlap the source. If a blocker or transform failure occurs in strict mode, no output is committed.

## Studio
Studio is a local desktop client built on Swing and FlatLaf's macOS dark theme. It uses the same scanner and profile model as the CLI and never uploads project sources. The main project row provides Browse, Clear, Analyze, and Create copy. Browse and folder drag-and-drop begin analysis automatically; Clear resets the entire selected-project state. The four navigation destinations are Issues, Files, Compatibility, and Report. Rounded panels and scroll panes clip their children to the same rounded shape.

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
