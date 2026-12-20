package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.SymbolMapping;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
                List.of(new SymbolMapping(
                        "net.neoforged.neoforge.registries.DeferredRegister",
                        "net.minecraftforge.registries.DeferredRegister",
                        "CONSERVATIVE",
                        "Verified deferred register type."
                )),
                List.of()
        );
    }

    @Test
    void convertsQualifiedAndStaticImportedCustomComponentAccessAcrossFiles() {
        String registration = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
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
        String registrationPath = "src/main/java/example/content/ModComponents.java";
        String readerPath = "src/main/java/example/items/EnergyReader.java";
        String writerPath = "src/main/java/example/blocks/EnergyWriter.java";

        DataComponentProjectLinkRule.Analysis analysis = new DataComponentProjectLinkRule().analyzeProject(List.of(
                new DataComponentProjectLinkRule.SourceFile(registrationPath, registration),
                new DataComponentProjectLinkRule.SourceFile(readerPath, qualifiedAccess),
                new DataComponentProjectLinkRule.SourceFile(writerPath, staticImportedAccess)
        ), profile());

        assertTrue(analysis.findings().isEmpty(), analysis.findings().toString());
        assertEquals(1, analysis.convertedRegistrationKeys().size());
        assertTrue(analysis.convertedRegistrationKeys().contains("example.content.ModComponents#ENERGY"));

        JavaAstTransformer transformer = new JavaAstTransformer();
        JavaAstTransformer.TransformResult transformedRegistration =
                transformer.transform(registration, profile(), registrationPath, analysis);
        JavaAstTransformer.TransformResult transformedReader =
                transformer.transform(qualifiedAccess, profile(), readerPath, analysis);
        JavaAstTransformer.TransformResult transformedWriter =
                transformer.transform(staticImportedAccess, profile(), writerPath, analysis);

        assertTrue(transformedRegistration.parseErrors().isEmpty(), transformedRegistration.parseErrors().toString());
        assertTrue(transformedRegistration.unresolvedApis().isEmpty(), transformedRegistration.unresolvedApis().toString());
        assertTrue(transformedRegistration.source().contains("oneof.generated.DataComponentNbt.Key<Integer>"));
        assertFalse(transformedRegistration.source().contains("registerComponentType"));
        assertTrue(transformedReader.source().contains(
                "oneof.generated.DataComponentNbt.get(stack, ModComponents.ENERGY)"));
        assertTrue(transformedWriter.source().contains(
                "oneof.generated.DataComponentNbt.set(stack, ENERGY, 42)"));
        assertTrue(transformedReader.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX)));
        assertTrue(transformedWriter.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(DataComponentNbtSupport.MAPPING_PREFIX)));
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
    @Test
    void refusesProjectWideConversionWhenAnExternalComponentReferenceIsShadowed() {
        String registration = """
                package example.content;
                import com.mojang.serialization.Codec;
                import net.minecraft.core.component.DataComponentType;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.world.item.ItemStack;
                import net.neoforged.neoforge.registries.DeferredRegister;
                public final class ModComponents {
                    private static final DeferredRegister.DataComponents COMPONENTS =
                            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, "example");
                    public static final DataComponentType<Integer> ENERGY = COMPONENTS.registerComponentType(
                            "energy", builder -> builder.persistent(Codec.INT)
                                    .networkSynchronized(ByteBufCodecs.VAR_INT));
                    void read(ItemStack stack) {
                        stack.get(ENERGY);
                    }
                }
                """;
        String shadowedAccess = """
                package example.items;
                import static example.content.ModComponents.ENERGY;
                import net.minecraft.world.item.ItemStack;
                final class ShadowedReader {
                    void read(ItemStack stack, Object ENERGY) {
                        stack.get(ENERGY);
                    }
                }
                """;
        String registrationPath = "src/main/java/example/content/ModComponents.java";
        String readerPath = "src/main/java/example/items/ShadowedReader.java";

        DataComponentProjectLinkRule.Analysis analysis = new DataComponentProjectLinkRule().analyzeProject(List.of(
                new DataComponentProjectLinkRule.SourceFile(registrationPath, registration),
                new DataComponentProjectLinkRule.SourceFile(readerPath, shadowedAccess)
        ), profile());

        assertTrue(analysis.findings().stream().anyMatch(finding ->
                finding.code().equals("DATA_COMPONENT_ACCESS_SHADOWED")));
        assertTrue(analysis.convertedRegistrationKeys().isEmpty());

        JavaAstTransformer transformer = new JavaAstTransformer();
        JavaAstTransformer.TransformResult transformedRegistration =
                transformer.transform(registration, profile(), registrationPath, analysis);
        JavaAstTransformer.TransformResult transformedReader =
                transformer.transform(shadowedAccess, profile(), readerPath, analysis);

        assertTrue(transformedRegistration.source().contains("DataComponentType<Integer> ENERGY"));
        assertTrue(transformedRegistration.source().contains("registerComponentType"));
        assertTrue(transformedRegistration.source().contains("stack.get(ENERGY)"));
        assertFalse(transformedRegistration.source().contains("oneof.generated.DataComponentNbt"));
        assertTrue(transformedReader.source().contains("stack.get(ENERGY)"));
        assertFalse(transformedReader.source().contains("oneof.generated.DataComponentNbt"));
    }

}
