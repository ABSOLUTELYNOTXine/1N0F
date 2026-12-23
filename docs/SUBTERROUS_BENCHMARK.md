# Subterrous Forge 1.20.1 benchmark

Last reviewed: 2026-12-23

This benchmark records the actual end-to-end result for the Subterrous migration profile:

- Source: Minecraft 1.21.1 / NeoForge 21.1.x.
- Target: Minecraft 1.20.1 / Forge 47.x.
- Java target: 17.
- Benchmark repository: `ABSOLUTELYNOTXine/Subterrous-PORT`.
- Migration branch: `migration/subterrous-scope-and-diagnostics`.

## Latest verified result

[1N0F CI #590](https://github.com/ABSOLUTELYNOTXine/1N0F/actions/runs/51262481484) completed the engine build and engine test stages successfully. The migration-evidence artifact from that run reports a different result for the generated Subterrous source set:

| Check | Result |
| --- | ---: |
| Generated Java compiler result | **FAILED** |
| Compiler diagnostics | **1,591** |
| Affected Java files | **216** |
| Generated Forge JAR | **Not produced** |

The workflow's diagnostic-collection step can complete successfully even when the captured Javac result is failed. A green workflow conclusion therefore proves the engine's own checks passed; it does not prove that the generated Subterrous project compiled.

## Improvements verified by the benchmark

### `MC1211_FORGE1201_GLOBAL_POS_FACTORY`

The rule rewrites only a recognized `new GlobalPos(ResourceKey<Level>, BlockPos)` construction to the public `GlobalPos.of(...)` factory. It leaves an unrelated same-named class untouched and reports unsupported constructor arity for manual review.

- CI #585: five reported constructor diagnostics removed.
- Test coverage: imported type, multiple call sites, unrelated same-named type, and unsupported arity.

### `MC1211_FORGE1201_REMOVE_BLOCK_MAPCODEC`

The rule is deliberately restricted to reviewed benign block classes:

- `GlassBulbBlock`
- `RootFruitBlock`
- `BuddingCitrineBlock`
- `BuddingAmetrineBlock`

It removes only the exact `static final MapCodec<T> CODEC = simpleCodec(T::new)` field and matching public zero-argument `codec()` getter. It does not remove custom codec implementations, annotated/documented members, or members on unreviewed Block subclasses. An import is removed only when no other AST reference still needs it.

- CI #590: one additional codec-related diagnostic removed.
- Test coverage: exact pattern, unrelated non-Block class, unsupported pattern, shared import retention, and unreviewed Block subclass.

## Next benchmark requirements

1. Keep engine unit tests and generated-project compilation as separately visible outcomes.
2. Group remaining diagnostics by API family and source feature before adding rules.
3. Add one narrowly scoped transformation with positive and negative tests for every supported pattern.
4. Re-run the generated project benchmark and compare diagnostic count and affected files.
5. Do not claim end-to-end completion or a Forge JAR until the generated project compiles and the JAR is actually present.

The manually maintained Forge port is tracked separately in [Subterrous-PORT](https://github.com/ABSOLUTELYNOTXine/Subterrous-PORT). Passing that repository's build does not change the generated-project benchmark result above.
