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

- [ ] Gradle Tooling API project model
- [ ] Dependency graph with source/target coordinates
- [ ] ForgeGradle and ModDevGradle profile rules
- [ ] mods.toml and manifest transformation
- [ ] Java language-level compatibility analysis

## 0.3 Minecraft API rules

- [ ] Registries and deferred registers
- [ ] Event lifecycle and sided setup
- [ ] Networking and payload conversion
- [ ] Data Components to target persistence/synchronization model
- [ ] Rendering and model layer
- [ ] Worldgen codecs and datapack schema
- [ ] Mixin and access-transformer validation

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

## 1.0

A profile is release-ready only when its documented feature coverage is backed by fixtures, target builds, runtime tests, and project-specific regression evidence.
