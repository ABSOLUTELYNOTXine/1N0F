package dev.oneof.migrator;

import dev.oneof.migrator.DataComponentRegistrationRule.Registration;

final class DataComponentNbtSupport {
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
                && registration.persistentCodec().equals("Codec.INT")
                && registration.networkCodec().equals("ByteBufCodecs.VAR_INT");
    }

    static String source() {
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
