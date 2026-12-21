package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexusUtilityForgeRuleTest {
    @Test
    void convertsVerifiedNexusMathParticleAndPlatformUtilities() {
        String source = """
                package example;
                import net.hecco.nexuslib.lib.util.NLMath;
                import net.hecco.nexuslib.lib.util.NLParticleRenderTypes;
                import net.hecco.nexuslib.platform.NLServices;

                final class Example {
                    double ease(float delta, float start, float end, float easing) {
                        return NLMath.berp(delta, start, end, easing);
                    }

                    Object renderType() {
                        return NLParticleRenderTypes.PARTICLE_SHEET_CLOUD;
                    }

                    boolean loaded() {
                        return NLServices.PLATFORM.isModLoaded("other_mod");
                    }

                    boolean development() {
                        return NLServices.PLATFORM.isDevelopmentEnvironment();
                    }

                    boolean client() {
                        return NLServices.PLATFORM.isClientSide();
                    }

                    boolean datagen() {
                        return NLServices.PLATFORM.isDatagen();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("STMath.berp(delta, start, end, easing)"));
        assertTrue(result.source().contains("ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT"));
        assertTrue(result.source().contains("ModList.get().isLoaded(\"other_mod\")"));
        assertTrue(result.source().contains("!FMLEnvironment.production"));
        assertTrue(result.source().contains("FMLEnvironment.dist == Dist.CLIENT"));
        assertTrue(result.source().contains("DatagenModLoader.isRunningDataGen()"));
        assertTrue(result.source().contains("import net.hecco.subterrous.util.STMath;"));
        assertTrue(result.source().contains("import net.minecraft.client.particle.ParticleRenderType;"));
        assertFalse(result.source().contains("net.hecco.nexuslib"));
        assertTrue(result.appliedMappings().stream().anyMatch(value ->
                value.startsWith(NexusUtilityForgeRule.ST_MATH_MAPPING_PREFIX)));
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void retainsNexusServicesImportWhenUnconvertedNetworkCallsRemain() {
        String source = """
                package example;
                import net.hecco.nexuslib.platform.NLServices;

                final class Example {
                    void send(Object packet) {
                        NLServices.NETWORK.sendToServer(packet);
                    }

                    boolean loaded() {
                        return NLServices.PLATFORM.isModLoaded("other_mod");
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("NLServices.NETWORK.sendToServer(packet)"));
        assertTrue(result.source().contains("ModList.get().isLoaded(\"other_mod\")"));
        assertTrue(result.source().contains("import net.hecco.nexuslib.platform.NLServices;"));
        assertTrue(result.unresolvedImports().contains("net.hecco.nexuslib.platform.NLServices"));
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void doesNotGuessUnknownNexusMathMethodsOrPlatformOperations() {
        String source = """
                package example;
                import net.hecco.nexuslib.lib.util.NLMath;
                import net.hecco.nexuslib.platform.NLServices;

                final class Example {
                    double ease(float value) {
                        return NLMath.unknown(value);
                    }

                    boolean client() {
                        return NLServices.PLATFORM.unknown();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("NLMath.unknown(value)"));
        assertTrue(result.source().contains("NLServices.PLATFORM.unknown()"));
        assertTrue(result.unresolvedImports().contains("net.hecco.nexuslib.lib.util.NLMath"));
        assertTrue(result.unresolvedImports().contains("net.hecco.nexuslib.platform.NLServices"));
    }

    private static MigrationProfile profile() {
        return new MigrationProfile(
                "mc-1.21.1-neoforge-to-1.20.1-forge",
                "Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }
}
