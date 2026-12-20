package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataComponentProjectLinkRuleTest {
    private MigrationProfile profile() {
        return new MigrationProfile(
                "component-link-test",
                "component-link-test",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }

    @Test
    void linksCustomComponentRegistrationToQualifiedAndStaticImportedAccessAcrossFiles() {
        String registration = """
                package example.content;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.neoforged.neoforge.registries.DeferredRegister;

                public final class ModComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    public static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy",
                            builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    );
                }
                """;
        String qualifiedAccess = """
                package example.items;
                import example.content.ModComponents;
                import net.minecraft.world.item.ItemStack;

                final class EnergyReader {
                    void read(ItemStack stack) {
                        stack.get(ModComponents.ENERGY);
                    }
                }
                """;
        String staticImportedAccess = """
                package example.blocks;
                import static example.content.ModComponents.ENERGY;
                import net.minecraft.world.item.ItemStack;

                final class EnergyWriter {
                    void write(ItemStack stack) {
                        stack.set(ENERGY, 42);
                    }
                }
                """;

        List<MigrationFinding> findings = new DataComponentProjectLinkRule().analyze(List.of(
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/content/ModComponents.java", registration),
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/items/EnergyReader.java", qualifiedAccess),
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/blocks/EnergyWriter.java", staticImportedAccess)
        ), profile());

        MigrationFinding linked = findings.stream()
                .filter(finding -> finding.code().equals("DATA_COMPONENT_PROJECT_LINKED"))
                .findFirst()
                .orElseThrow();
        assertEquals(1, findings.size());
        assertEquals("src/main/java/example/content/ModComponents.java", linked.relativePath());
        assertTrue(linked.symbol().contains("example.content.ModComponents.ENERGY"));
        assertTrue(linked.symbol().contains("energy"));
        assertTrue(linked.message().contains("persistence codec=Codec.INT"));
        assertTrue(linked.message().contains("network codec=ByteBufCodecs.VAR_INT"));
        assertTrue(linked.message().contains("Linked ItemStack access sites (2)"));
        assertTrue(linked.message().contains("EnergyReader.java"));
        assertTrue(linked.message().contains("EnergyWriter.java"));
        assertTrue(linked.message().contains("ItemStack.get"));
        assertTrue(linked.message().contains("ItemStack.set"));
    }

    @Test
    void treatsFullyConvertedSameFileComponentAccessAsHandled() {
        String source = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.world.item.ItemStack;
                import net.neoforged.neoforge.registries.DeferredRegister;

                final class SameFileComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT));

                    void read(ItemStack stack) {
                        stack.get(ENERGY);
                        stack.set(ENERGY, 17);
                    }
                }
                """;

        List<MigrationFinding> findings = new DataComponentProjectLinkRule().analyze(List.of(
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/content/SameFileComponents.java", source)
        ), profile());

        assertTrue(findings.isEmpty(), findings.toString());
    }

    @Test
    void reportsAmbiguousStaticWildcardComponentReferencesInsteadOfGuessing() {
        String firstRegistration = """
                package example.first;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.neoforged.neoforge.registries.DeferredRegister;
                public final class FirstComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "first");
                    public static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.INT));
                }
                """;
        String secondRegistration = """
                package example.second;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.neoforged.neoforge.registries.DeferredRegister;
                public final class SecondComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "second");
                    public static final DataComponentType<Long> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.LONG));
                }
                """;
        String ambiguousAccess = """
                package example.items;
                import static example.first.FirstComponents.*;
                import static example.second.SecondComponents.*;
                import net.minecraft.world.item.ItemStack;
                final class EnergyReader {
                    void read(ItemStack stack) {
                        stack.get(ENERGY);
                    }
                }
                """;

        List<MigrationFinding> findings = new DataComponentProjectLinkRule().analyze(List.of(
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/first/FirstComponents.java", firstRegistration),
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/second/SecondComponents.java", secondRegistration),
                new DataComponentProjectLinkRule.SourceFile(
                        "src/main/java/example/items/EnergyReader.java", ambiguousAccess)
        ), profile());

        assertTrue(findings.stream().anyMatch(finding ->
                finding.code().equals("DATA_COMPONENT_ACCESS_AMBIGUOUS")
                        && finding.message().contains("FirstComponents.ENERGY")
                        && finding.message().contains("SecondComponents.ENERGY")));
    }
}
