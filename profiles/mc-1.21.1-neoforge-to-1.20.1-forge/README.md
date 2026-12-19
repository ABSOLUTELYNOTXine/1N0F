# Minecraft 1.21.1 NeoForge → Minecraft 1.20.1 Forge

This is the initial profile and is intentionally narrow.

The profile currently contains exact Java import mappings for a small group of common loader types. It does not attempt to rewrite Gradle plugins, dependency declarations, NeoForge networking payloads, Data Components, world generation, rendering, mixins, access transformers, or generated resource schemas.

Do not interpret the mappings as proof that a complete class or mod behavior is equivalent. Each mapped API still requires a target compile and the relevant runtime checks.
