package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.SymbolMapping;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaAstTransformerTest {
    @Test
    void rewritesOnlyExactImportsAndTheirAnnotationReferences() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge"),
                new EnvironmentDescriptor("1.20.1", "Forge"),
                21,
                17,
                List.of(new SymbolMapping(
                        "net.neoforged.fml.common.Mod",
                        "net.minecraftforge.fml.common.Mod",
                        "CONSERVATIVE",
                        "fixture"
                )),
                List.of()
        );
        String source = """
                package example;
                import net.neoforged.fml.common.Mod;
                @Mod("example")
                public final class Example {}
                """;

        var result = new JavaAstTransformer().transform(source, profile);

        assertTrue(result.source().contains("net.minecraftforge.fml.common.Mod"));
        assertTrue(result.source().contains("@Mod"));
        assertEquals(1, result.appliedMappings().size());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void targetLanguageCheckAcceptsCompatibleSyntaxAndRejectsJava21PatternSwitchForJava17() {
        String source = """
                package example;
                final class Example {
                    static String describe(Object value) {
                        return switch (value) {
                            case String text -> text;
                            default -> "other";
                        };
                    }
                }
                """;
        JavaAstTransformer transformer = new JavaAstTransformer();

        assertTrue(transformer.targetLanguageLevelErrors(source, 21).isEmpty());
        assertTrue(transformer.targetLanguageLevelErrors(source, 17).stream()
                .anyMatch(error -> error.contains("Line ")));
    }

    @Test
    void blocksUnmappedNeoForgeImportsWithoutChangingSource() {
        MigrationProfile profile = new MigrationProfile(
                "test",
                "test",
                new EnvironmentDescriptor("1.21.1", "NeoForge"),
                new EnvironmentDescriptor("1.20.1", "Forge"),
                21,
                17,
                List.of(),
                List.of()
        );
        String source = "package example; import net.neoforged.unknown.Api; class Example {}";

        var result = new JavaAstTransformer().transform(source, profile);

        assertEquals(source, result.source());
        assertEquals(List.of("net.neoforged.unknown.Api"), result.unresolvedImports());
        assertTrue(result.appliedMappings().isEmpty());
    }
}
