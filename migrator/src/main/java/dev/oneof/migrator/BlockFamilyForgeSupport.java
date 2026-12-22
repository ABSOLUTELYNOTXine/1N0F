package dev.oneof.migrator;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

final class BlockFamilyForgeSupport {
    static final String MAPPING_PREFIX = "MC1211_FORGE1201_BLOCK_FAMILY_SUPPORT";

    static final String BLOCK_FAMILY_PATH =
            "src/main/java/net/hecco/subterrous/registry/STBlockFamilyCreator.java";
    static final String MINEABLES_PATH =
            "src/main/java/net/hecco/subterrous/registry/Mineables.java";
    static final String MINING_TIER_PATH =
            "src/main/java/net/hecco/subterrous/registry/MinMiningToolTier.java";
    static final String REGISTRIES_PATH =
            "src/main/java/net/hecco/subterrous/registry/STRegistries.java";

    private static final Map<String, String> TEMPLATES = Map.of(
            BLOCK_FAMILY_PATH, "/dev/oneof/migrator/templates/STBlockFamilyCreator.java",
            MINEABLES_PATH, "/dev/oneof/migrator/templates/Mineables.java",
            MINING_TIER_PATH, "/dev/oneof/migrator/templates/MinMiningToolTier.java",
            REGISTRIES_PATH, "/dev/oneof/migrator/templates/STRegistries.java"
    );

    private BlockFamilyForgeSupport() {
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
            throw new IllegalArgumentException("Unknown block-family support path: " + outputPath);
        }
        try (InputStream input = BlockFamilyForgeSupport.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing block-family support template: " + resource);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read block-family support template: " + resource, exception);
        }
    }

    static String mapping(String outputPath) {
        return MAPPING_PREFIX + " generated " + outputPath;
    }
}
