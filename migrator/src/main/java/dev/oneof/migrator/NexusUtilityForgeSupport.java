package dev.oneof.migrator;

final class NexusUtilityForgeSupport {
    static final String ST_MATH_OUTPUT_PATH = "src/main/java/net/hecco/subterrous/util/STMath.java";
    static final String ST_MATH_MAPPING = "MC1211_FORGE1201_NEXUSLIB_MATH_HELPER";

    private NexusUtilityForgeSupport() {
    }

    static String stMathSource() {
        try (java.io.InputStream input = NexusUtilityForgeSupport.class.getResourceAsStream(
                "/dev/oneof/migrator/templates/STMath.java")) {
            if (input == null) {
                throw new IllegalStateException("Missing Forge STMath support template.");
            }
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not read Forge STMath support template.", exception);
        }
    }
}
