package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnusedStreamCodecRuleTest {
    @Test
    void removesUnusedNoteChannelInstrumentNetworkCodecButPreservesJsonCodec() {
        String source = """
                package net.hecco.subterrous.definition.data.note_channel_instrument;
                import com.mojang.serialization.Codec;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.network.codec.StreamCodec;

                record NoteChannelInstrument(String id) {
                    static final Codec<NoteChannelInstrument> CODEC = Codec.STRING.xmap(NoteChannelInstrument::new, NoteChannelInstrument::id);
                    static final StreamCodec<RegistryFriendlyByteBuf, NoteChannelInstrument> STREAM_CODEC =
                            ByteBufCodecs.fromCodecWithRegistries(CODEC);
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("Codec<NoteChannelInstrument> CODEC"));
        assertFalse(result.source().contains("STREAM_CODEC"));
        assertFalse(result.source().contains("RegistryFriendlyByteBuf"));
        assertFalse(result.source().contains("ByteBufCodecs"));
        assertFalse(result.source().contains("net.minecraft.network.codec.StreamCodec"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_UNUSED_STREAM_CODEC")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void removesUnusedCladdingResourceProviderNetworkCodecWithoutChangingItsCodec() {
        String source = """
                package net.hecco.subterrous.definition.client.cladding;
                import com.mojang.serialization.Codec;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.network.codec.StreamCodec;
                import net.minecraft.resources.ResourceLocation;

                record CladdingMaterialResourceProvider(ResourceLocation material, ResourceLocation palette) {
                    static final Codec<CladdingMaterialResourceProvider> CODEC = Codec.STRING.xmap(
                            value -> new CladdingMaterialResourceProvider(ResourceLocation.parse(value), ResourceLocation.parse(value)),
                            value -> value.material().toString());
                    static final StreamCodec<RegistryFriendlyByteBuf, CladdingMaterialResourceProvider> STREAM_CODEC =
                            ByteBufCodecs.fromCodecWithRegistries(CODEC);
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("Codec<CladdingMaterialResourceProvider> CODEC"));
        assertFalse(result.source().contains("STREAM_CODEC"));
        assertFalse(result.source().contains("RegistryFriendlyByteBuf"));
        assertFalse(result.source().contains("ByteBufCodecs"));
        assertFalse(result.source().contains("net.minecraft.network.codec.StreamCodec"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_UNUSED_STREAM_CODEC")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void preservesStreamCodecWhenItHasAnotherReferenceInsideTheClass() {
        String source = """
                package net.hecco.subterrous.definition.data.note_channel_instrument;
                import com.mojang.serialization.Codec;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.network.codec.StreamCodec;

                record NoteChannelInstrument(String id) {
                    static final Codec<NoteChannelInstrument> CODEC = Codec.STRING.xmap(NoteChannelInstrument::new, NoteChannelInstrument::id);
                    static final StreamCodec<RegistryFriendlyByteBuf, NoteChannelInstrument> STREAM_CODEC =
                            ByteBufCodecs.fromCodecWithRegistries(CODEC);
                    static Object codecReference() { return STREAM_CODEC; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("STREAM_CODEC"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("STREAM_CODEC is referenced elsewhere")));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(value -> value.startsWith("MC1211_FORGE1201_UNUSED_STREAM_CODEC")));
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
