package dev.oneof.migrator;

import dev.oneof.migrator.DataComponentRegistrationRule.Registration;

import java.util.List;

final class DataComponentNbtSupport {
    private static final List<String> SUPPORTED_CODEC_PAIRS = List.of(
            "Codec.BOOL|ByteBufCodecs.BOOL",
            "Codec.BYTE|ByteBufCodecs.BYTE",
            "Codec.SHORT|ByteBufCodecs.SHORT",
            "Codec.INT|ByteBufCodecs.INT",
            "Codec.INT|ByteBufCodecs.VAR_INT",
            "Codec.LONG|ByteBufCodecs.VAR_LONG",
            "Codec.FLOAT|ByteBufCodecs.FLOAT",
            "Codec.DOUBLE|ByteBufCodecs.DOUBLE",
            "Codec.STRING|ByteBufCodecs.STRING_UTF8"
    );
    static final String HELPER = "oneof.generated.DataComponentNbt";
    static final String OUTPUT_PATH = "src/main/java/oneof/generated/DataComponentNbt.java";
    static final String MAPPING_PREFIX = "MC1211_FORGE1201_CUSTOM_DATA_COMPONENT_NBT";

    private DataComponentNbtSupport() {
    }

    static String registrationKey(Registration registration) {
        return registration.ownerTypeName() + "#" + registration.fieldName();
    }

    static boolean supports(Registration registration) {
        return registration != null
                && registration.field()
                && !registration.fieldName().isBlank()
                && SUPPORTED_CODEC_PAIRS.contains(
                        registration.persistentCodec() + "|" + registration.networkCodec());
    }

    static String supportedCodecPairsDescription() {
        return String.join("; ", SUPPORTED_CODEC_PAIRS.stream()
                .map(pair -> pair.replace("|", " + "))
                .toList());
    }

    static String source() {
        try (java.io.InputStream input = DataComponentNbtSupport.class.getResourceAsStream(
                "/dev/oneof/migrator/templates/DataComponentNbt.java")) {
            if (input == null) {
                throw new IllegalStateException("Missing Data Component NBT helper template resource.");
            }
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not read Data Component NBT helper template.", exception);
        }
    }
}
