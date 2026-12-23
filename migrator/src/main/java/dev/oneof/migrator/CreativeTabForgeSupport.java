package dev.oneof.migrator;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

final class CreativeTabForgeSupport {
    static final String MAPPING_PREFIX = "MC1211_FORGE1201_NEXUSLIB_CREATIVE_TAB_ADDITIONS";

    static final String ADDITION_TYPE_PATH =
            "src/main/java/net/hecco/subterrous/registry/STItemGroupAdditionType.java";
    static final String ADDITION_PATH =
            "src/main/java/net/hecco/subterrous/registry/STItemGroupAddition.java";
    static final String SUPPORT_PATH =
            "src/main/java/net/hecco/subterrous/registry/STItemGroupSupport.java";

    private static final Map<String, String> TEMPLATES = Map.of(
            ADDITION_TYPE_PATH, "/dev/oneof/migrator/templates/STItemGroupAdditionType.java",
            ADDITION_PATH, "/dev/oneof/migrator/templates/STItemGroupAddition.java",
            SUPPORT_PATH, "/dev/oneof/migrator/templates/STItemGroupSupport.java"
    );

    private CreativeTabForgeSupport() {
    }

    static Set<String> outputPaths() {
        return TEMPLATES.keySet();
    }

    static boolean supports(String outputPath) {
        return TEMPLATES.containsKey(outputPath);
    }

    static String source(String outputPath) {
        String resource = TEMPLATES.get(outputPath);
        if (resource == null) {
            throw new IllegalArgumentException("Unknown creative-tab support path: " + outputPath);
        }
        try (InputStream input = CreativeTabForgeSupport.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing Forge creative-tab support template: " + resource);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read Forge creative-tab support template: " + resource,
                    exception);
        }
    }

    static String mapping(String outputPath) {
        return MAPPING_PREFIX + " generated " + outputPath;
    }
}
