package dev.oneof.migrator;

final class NetworkForgeSupport {
    static final String OUTPUT_PATH = "src/main/java/net/hecco/subterrous/network/STNetwork.java";
    static final String MAPPING_PREFIX = "MC1211_FORGE1201_SIMPLE_CHANNEL";

    private NetworkForgeSupport() {
    }

    static String source() {
        try (java.io.InputStream input = NetworkForgeSupport.class.getResourceAsStream(
                "/dev/oneof/migrator/templates/STNetwork.java")) {
            if (input == null) {
                throw new IllegalStateException("Missing Forge SimpleChannel support template.");
            }
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not read Forge SimpleChannel support template.", exception);
        }
    }
}
