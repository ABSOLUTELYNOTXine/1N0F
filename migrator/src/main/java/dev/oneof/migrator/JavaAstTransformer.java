package dev.oneof.migrator;

import dev.oneof.core.model.ManualGate;
import dev.oneof.core.model.MigrationProfile;
import dev.oneof.core.model.SymbolMapping;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MarkerAnnotation;
import org.eclipse.jdt.core.dom.NormalAnnotation;
import org.eclipse.jdt.core.dom.NameQualifiedType;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SingleMemberAnnotation;
import org.eclipse.jface.text.Document;
import org.eclipse.text.edits.TextEdit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class JavaAstTransformer {
    public TransformResult transform(String source, MigrationProfile profile) {
        return transform(source, profile, "", DataComponentProjectLinkRule.Analysis.empty());
    }

    TransformResult transform(
            String source,
            MigrationProfile profile,
            String relativePath,
            DataComponentProjectLinkRule.Analysis projectComponents
    ) {
        Map<String, String> mappings = new HashMap<>();
        for (SymbolMapping mapping : profile.symbolMappings()) {
            mappings.put(mapping.source(), mapping.target());
        }

        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setSource(source.toCharArray());
        Map<String, String> compilerOptions = JavaCore.getOptions();
        JavaCore.setComplianceOptions(Integer.toString(profile.javaSource()), compilerOptions);
        parser.setCompilerOptions(compilerOptions);

        CompilationUnit unit = (CompilationUnit) parser.createAST(null);
        List<String> parseErrors = new ArrayList<>();
        for (IProblem problem : unit.getProblems()) {
            if (problem.isError()) {
                parseErrors.add("Line " + problem.getSourceLineNumber() + ": " + problem.getMessage());
            }
        }
        if (!parseErrors.isEmpty()) {
            return new TransformResult(source, List.of(), List.of(), List.of(), List.of(), parseErrors);
        }

        List<String> unresolvedImports = new ArrayList<>();
        List<String> unresolvedApis = new ArrayList<>();
        List<String> appliedMappings = new ArrayList<>();
        Set<String> handledSourceNames = new HashSet<>();
        Map<String, String> simpleNameMappings = new HashMap<>();
        Set<String> ambiguousSimpleNames = new HashSet<>();
        AST ast = unit.getAST();
        ASTRewrite rewrite = ASTRewrite.create(ast);
        CancellableEventRule.Result cancellableEventResult =
                new CancellableEventRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(cancellableEventResult.appliedMappings());
        unresolvedApis.addAll(cancellableEventResult.unresolvedApis());
        handledSourceNames.addAll(cancellableEventResult.handledImports());
        if (profile.javaTarget() < 21) {
            RecordPatternJava17Rule.Result recordPatternResult =
                    new RecordPatternJava17Rule().apply(unit, rewrite);
            appliedMappings.addAll(recordPatternResult.appliedMappings());
            unresolvedApis.addAll(recordPatternResult.unresolvedApis());
        }
        ItemInteractionResultForgeRule.Result itemInteractionResult =
                new ItemInteractionResultForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(itemInteractionResult.appliedMappings());
        unresolvedApis.addAll(itemInteractionResult.unresolvedApis());
        BaseTorchBlockForgeRule.Result baseTorchResult =
                new BaseTorchBlockForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(baseTorchResult.appliedMappings());
        unresolvedApis.addAll(baseTorchResult.unresolvedApis());
        GlobalPosFactoryForgeRule.Result globalPosFactoryResult =
                new GlobalPosFactoryForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(globalPosFactoryResult.appliedMappings());
        unresolvedApis.addAll(globalPosFactoryResult.unresolvedApis());
        NeoForgeConfigForgeRule.Result configResult =
                new NeoForgeConfigForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(configResult.appliedMappings());
        unresolvedApis.addAll(configResult.unresolvedApis());
        GuiVersionCompatibilityRule.Result guiResult =
                new GuiVersionCompatibilityRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(guiResult.appliedMappings());
        unresolvedApis.addAll(guiResult.unresolvedApis());
        AdvancementTabForgeRule.Result advancementTabResult =
                new AdvancementTabForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(advancementTabResult.appliedMappings());
        unresolvedApis.addAll(advancementTabResult.unresolvedApis());
        SynchedEntityDataBuilderForgeRule.Result syncedDataResult =
                new SynchedEntityDataBuilderForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(syncedDataResult.appliedMappings());
        unresolvedApis.addAll(syncedDataResult.unresolvedApis());
        CriterionGenericTypeForgeRule.Result criterionResult =
                new CriterionGenericTypeForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(criterionResult.appliedMappings());
        unresolvedApis.addAll(criterionResult.unresolvedApis());
        UnusedStreamCodecFieldForgeRule.Result unusedCodecFieldResult =
                new UnusedStreamCodecFieldForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(unusedCodecFieldResult.appliedMappings());
        unresolvedApis.addAll(unusedCodecFieldResult.unresolvedApis());
        RedriftFogForgeRule.Result redriftFogResult =
                new RedriftFogForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(redriftFogResult.appliedMappings());
        unresolvedApis.addAll(redriftFogResult.unresolvedApis());
        BillowingPotionItemForgeRule.Result billowingPotionResult =
                new BillowingPotionItemForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(billowingPotionResult.appliedMappings());
        unresolvedApis.addAll(billowingPotionResult.unresolvedApis());
        PotionContentsFactoryForgeRule.Result potionContentsFactoryResult =
                new PotionContentsFactoryForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(potionContentsFactoryResult.appliedMappings());
        unresolvedApis.addAll(potionContentsFactoryResult.unresolvedApis());
        LedgerNetworkForgeRule.Result ledgerNetworkResult =
                new LedgerNetworkForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(ledgerNetworkResult.appliedMappings());
        unresolvedApis.addAll(ledgerNetworkResult.unresolvedApis());
        RecipeOutputForgeRule.Result recipeOutputResult =
                new RecipeOutputForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(recipeOutputResult.appliedMappings());
        unresolvedApis.addAll(recipeOutputResult.unresolvedApis());
        ItemTooltipContextForgeRule.Result tooltipContextResult =
                new ItemTooltipContextForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(tooltipContextResult.appliedMappings());
        unresolvedApis.addAll(tooltipContextResult.unresolvedApis());
        appliedMappings.addAll(new DyeColorMapColorRule().apply(unit, rewrite, profile));
        appliedMappings.addAll(new DropExperienceBlockConstructorRule().apply(unit, rewrite, profile));
        appliedMappings.addAll(new ColoredFallingBlockSandBlockRule().apply(unit, rewrite, profile));
        appliedMappings.addAll(new BlockPropertiesCopyRule().apply(unit, rewrite, profile));
        appliedMappings.addAll(new DiodeBlockCodecRule().apply(unit, rewrite, profile));
        BlockCodecForgeRule.Result blockCodecResult =
                new BlockCodecForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(blockCodecResult.appliedMappings());
        unresolvedApis.addAll(blockCodecResult.unresolvedApis());
        DeferredRegisterRegistryRule.Result registryResult =
                new DeferredRegisterRegistryRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(registryResult.appliedMappings());
        appliedMappings.addAll(new ResourceLocationFactoryRule().apply(unit, rewrite, profile));
        NeoForgeEventBusSplitRule.Result eventBusSplitResult =
                new NeoForgeEventBusSplitRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(eventBusSplitResult.appliedMappings());
        unresolvedApis.addAll(eventBusSplitResult.unresolvedApis());
        appliedMappings.addAll(new EventBusSubscriberRule().apply(unit, rewrite, profile));
        EventBusPostReturnRule.Result eventBusPostResult =
                new EventBusPostReturnRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(eventBusPostResult.appliedMappings());
        unresolvedApis.addAll(eventBusPostResult.unresolvedApis());
        EventBusAddListenerRule.Result eventBusListenerResult =
                new EventBusAddListenerRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(eventBusListenerResult.appliedMappings());
        unresolvedApis.addAll(eventBusListenerResult.unresolvedApis());
        NetworkPayloadForgeRule.Result networkPayloadForgeResult =
                new NetworkPayloadForgeRule().apply(unit, rewrite, profile, relativePath);
        appliedMappings.addAll(networkPayloadForgeResult.appliedMappings());
        unresolvedApis.addAll(networkPayloadForgeResult.unresolvedApis());
        NetworkEntrypointForgeRule.Result networkEntrypointResult =
                new NetworkEntrypointForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(networkEntrypointResult.appliedMappings());
        unresolvedApis.addAll(networkEntrypointResult.unresolvedApis());
        if (networkEntrypointResult.appliedMappings().isEmpty()) {
            NetworkPayloadRule.Result networkPayloadResult =
                    new NetworkPayloadRule().apply(unit, profile);
            unresolvedApis.addAll(networkPayloadResult.unresolvedApis());
        }
        DataComponentRegistrationRule.Result dataComponentRegistrationResult =
                new DataComponentRegistrationRule().apply(unit, profile);
        unresolvedApis.addAll(dataComponentRegistrationResult.unresolvedApis());

        Map<String, DataComponentRegistrationRule.Registration> registrationsByKey = new java.util.LinkedHashMap<>();
        for (DataComponentRegistrationRule.Registration registration : dataComponentRegistrationResult.registrations()) {
            registrationsByKey.put(DataComponentNbtSupport.registrationKey(registration), registration);
        }
        for (DataComponentRegistrationRule.Registration registration : projectComponents.registrations()) {
            registrationsByKey.putIfAbsent(DataComponentNbtSupport.registrationKey(registration), registration);
        }
        List<DataComponentRegistrationRule.Registration> registrationsForUsage =
                List.copyOf(registrationsByKey.values());

        DataComponentUsageRule.Result dataComponentInventory =
                new DataComponentUsageRule().apply(
                        unit, profile, registrationsForUsage,
                        billowingPotionResult.handledComponentAccessPositions());
        List<DataComponentUsageRule.CustomAccess> linkedOwnerAccesses =
                projectComponents.accessesByOwnerSource().get(relativePath);
        if (linkedOwnerAccesses == null || linkedOwnerAccesses.isEmpty()) {
            linkedOwnerAccesses = dataComponentInventory.customAccesses();
        }
        List<DataComponentRegistrationRule.Registration> registrationsForNbt =
                dataComponentRegistrationResult.registrations();
        if (!projectComponents.registrations().isEmpty()) {
            registrationsForNbt = registrationsForNbt.stream()
                    .filter(registration -> projectComponents.convertedRegistrationKeys()
                            .contains(DataComponentNbtSupport.registrationKey(registration)))
                    .toList();
        }
        DataComponentNbtRule.Result dataComponentNbtResult = new DataComponentNbtRule().apply(
                unit, profile, registrationsForNbt,
                linkedOwnerAccesses, dataComponentInventory.unresolvedApis(), rewrite);
        appliedMappings.addAll(dataComponentNbtResult.appliedMappings());
        unresolvedApis.addAll(dataComponentNbtResult.unresolvedApis());
        for (String unresolved : registryResult.unresolvedApis()) {
            if (!dataComponentNbtResult.specializedApisHandled()
                    || !(unresolved.equals("DeferredRegister.createDataComponents")
                    || unresolved.endsWith(".DeferredRegister.DataComponents"))) {
                addUnique(unresolvedApis, unresolved);
            }
        }

        Set<String> convertedRegistrationKeys = new java.util.HashSet<>(
                projectComponents.convertedRegistrationKeys());
        convertedRegistrationKeys.addAll(dataComponentNbtResult.convertedRegistrationKeys());
        DataComponentUsageRule.Result dataComponentResult =
                new DataComponentUsageRule().apply(
                        unit, profile, registrationsForUsage, rewrite, convertedRegistrationKeys,
                        billowingPotionResult.handledComponentAccessPositions());
        if (dataComponentResult.convertedAccesses() > 0) {
            appliedMappings.add(DataComponentNbtSupport.MAPPING_PREFIX
                    + " ItemStack access sites=" + dataComponentResult.convertedAccesses());
        }
        if (dataComponentResult.convertedBuiltInAccesses() > 0) {
            appliedMappings.add("MC1211_FORGE1201_BUILTIN_CUSTOM_NAME"
                    + " ItemStack access sites=" + dataComponentResult.convertedBuiltInAccesses());
        }
        unresolvedApis.addAll(dataComponentResult.unresolvedApis());
        BlockFamilyForgeRule.Result blockFamilyResult =
                new BlockFamilyForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(blockFamilyResult.appliedMappings());
        unresolvedApis.addAll(blockFamilyResult.unresolvedApis());

        ModConstructorContextRule.Result constructorResult =
                new ModConstructorContextRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(constructorResult.appliedMappings());
        unresolvedApis.addAll(constructorResult.unresolvedApis());

        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            String importedName = declaration.getName().getFullyQualifiedName();
            if (handledSourceNames.contains(importedName)) {
                continue;
            }
            if (declaration.isOnDemand() && !declaration.isStatic()) {
                String targetPackage = mappings.get(importedName);
                if (targetPackage != null) {
                    rewrite.set(declaration, ImportDeclaration.NAME_PROPERTY, ast.newName(targetPackage), null);
                    handledSourceNames.add(importedName);
                    addMapping(appliedMappings, importedName + ".*", targetPackage + ".*");
                } else if (importedName.startsWith("net.neoforged.")) {
                    addUnique(unresolvedImports, importedName);
                }
                continue;
            }
            if (declaration.isStatic()) {
                if (importedName.startsWith("net.neoforged.")) {
                    addUnique(unresolvedImports, importedName);
                }
                continue;
            }
            String targetName = mappings.get(importedName);
            if (targetName == null) {
                if (importedName.startsWith("net.neoforged.")) {
                    unresolvedImports.add(importedName);
                }
                continue;
            }

            rewrite.set(declaration, ImportDeclaration.NAME_PROPERTY, ast.newName(targetName), null);
            appliedMappings.add(importedName + " -> " + targetName);

            String sourceSimpleName = simpleName(importedName);
            String targetSimpleName = simpleName(targetName);
            String previous = simpleNameMappings.putIfAbsent(sourceSimpleName, targetSimpleName);
            if (previous != null && !previous.equals(targetSimpleName)) {
                ambiguousSimpleNames.add(sourceSimpleName);
            }
        }

        ambiguousSimpleNames.forEach(simpleNameMappings::remove);

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                String typeName = node.getName().getFullyQualifiedName();
                String targetName = mappings.get(typeName);
                if (targetName != null) {
                    rewrite.set(node, SimpleType.NAME_PROPERTY, ast.newName(targetName), null);
                    addMapping(appliedMappings, typeName, targetName);
                    return true;
                }
                if (typeName.startsWith("net.neoforged.") && !handledSourceNames.contains(typeName)) {
                    addUnique(unresolvedImports, typeName);
                }
                String targetSimpleName = simpleNameMappings.get(typeName);
                if (targetSimpleName == null) {
                    int separator = typeName.indexOf('.');
                    if (separator > 0) {
                        String sourcePrefix = typeName.substring(0, separator);
                        String mappedPrefix = simpleNameMappings.get(sourcePrefix);
                        if (mappedPrefix != null) {
                            targetSimpleName = mappedPrefix + typeName.substring(separator);
                        }
                    }
                }
                if (targetSimpleName != null && !targetSimpleName.equals(typeName)) {
                    rewrite.set(node, SimpleType.NAME_PROPERTY, ast.newName(targetSimpleName), null);
                    addMapping(appliedMappings, typeName, targetSimpleName);
                }
                return true;
            }

            @Override
            public boolean visit(NameQualifiedType node) {
                String sourceName = node.getQualifier().getFullyQualifiedName();
                String targetName = simpleNameMappings.get(sourceName);
                if (targetName != null && !targetName.equals(sourceName)) {
                    rewrite.set(node, NameQualifiedType.QUALIFIER_PROPERTY,
                            ast.newName(targetName), null);
                    addMapping(appliedMappings, sourceName, targetName);
                }
                return true;
            }

            @Override
            public boolean visit(MarkerAnnotation node) {
                rewriteAnnotationName(node.getTypeName(), mappings, simpleNameMappings, rewrite, ast, appliedMappings, unresolvedImports);
                return true;
            }

            @Override
            public boolean visit(NormalAnnotation node) {
                rewriteAnnotationName(node.getTypeName(), mappings, simpleNameMappings, rewrite, ast, appliedMappings, unresolvedImports);
                return true;
            }

            @Override
            public boolean visit(SingleMemberAnnotation node) {
                rewriteAnnotationName(node.getTypeName(), mappings, simpleNameMappings, rewrite, ast, appliedMappings, unresolvedImports);
                return true;
            }
        });

        CreativeTabForgeRule.Result creativeTabResult =
                new CreativeTabForgeRule().apply(unit, rewrite, profile);
        appliedMappings.addAll(creativeTabResult.appliedMappings());
        unresolvedImports.addAll(creativeTabResult.unresolvedImports());

        Set<String> resolvedPlatformImports = new HashSet<>(blockFamilyResult.resolvedImports());
        resolvedPlatformImports.addAll(ledgerNetworkResult.resolvedImports());
        resolvedPlatformImports.addAll(creativeTabResult.resolvedImports());
        NexusUtilityForgeRule.Result nexusUtilityResult =
                new NexusUtilityForgeRule().apply(
                        unit, rewrite, profile, resolvedPlatformImports);
        appliedMappings.addAll(nexusUtilityResult.appliedMappings());
        nexusUtilityResult.unresolvedImports().forEach(value -> addUnique(unresolvedImports, value));

        Set<String> resolvedSpecializedImports = new HashSet<>(nexusUtilityResult.resolvedImports());
        resolvedSpecializedImports.addAll(blockFamilyResult.resolvedImports());
        resolvedSpecializedImports.addAll(ledgerNetworkResult.resolvedImports());
        resolvedSpecializedImports.addAll(creativeTabResult.resolvedImports());
        NoExternalLibraryImportRule.Result noExternalLibraryResult =
                new NoExternalLibraryImportRule().apply(unit, profile, resolvedSpecializedImports);
        for (String unresolvedImport : noExternalLibraryResult.unresolvedImports()) {
            if (!unresolvedImports.contains(unresolvedImport)) {
                unresolvedImports.add(unresolvedImport);
            }
        }

        List<String> gateMatches = new ArrayList<>();
        Set<String> identifiers = new HashSet<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                identifiers.add(node.getIdentifier());
                return true;
            }
        });
        boolean billowingPotionComponentsCovered =
                !billowingPotionResult.handledComponentAccessPositions().isEmpty();
        boolean customNameComponentsCovered =
                dataComponentResult.convertedBuiltInAccesses() > 0
                        && dataComponentResult.allCustomNameReferencesHandled()
                        && dataComponentResult.unresolvedApis().isEmpty();
        boolean customDataComponentGateCovered = dataComponentNbtResult.specializedApisHandled()
                && dataComponentRegistrationResult.unresolvedApis().isEmpty()
                && dataComponentInventory.unresolvedApis().isEmpty()
                && dataComponentNbtResult.unresolvedApis().isEmpty()
                && dataComponentResult.unresolvedApis().isEmpty();
        boolean nexusServicesImportResolved = resolvedSpecializedImports.contains(
                "net.hecco.nexuslib.platform.NLServices");
        for (ManualGate gate : profile.manualGates()) {
            for (String identifier : gate.identifiers()) {
                if (gate.id().equals("nexuslib-core-registries-and-compatibility")
                        && identifier.equals("NLServices")
                        && nexusServicesImportResolved) {
                    continue;
                }
                if (gate.id().equals("minecraft-data-components")) {
                    if (identifier.equals("DataComponentType") && customDataComponentGateCovered) {
                        continue;
                    }
                    if (identifier.equals("DataComponents")
                            && (customDataComponentGateCovered
                            || billowingPotionComponentsCovered
                            || customNameComponentsCovered)) {
                        continue;
                    }
                }
                if (identifiers.contains(identifier)) {
                    gateMatches.add(gate.id() + ": " + gate.title() + " (" + identifier + ")");
                }
            }
        }

        if (appliedMappings.isEmpty()) {
            return new TransformResult(source, List.of(), unresolvedImports, unresolvedApis, gateMatches, List.of());
        }

        try {
            Document document = new Document(source);
            TextEdit edits = rewrite.rewriteAST(document, compilerOptions);
            edits.apply(document);
            String transformed = document.get();
            return new TransformResult(
                    transformed, appliedMappings, unresolvedImports, unresolvedApis, gateMatches, List.of());
        } catch (Exception exception) {
            String stack = java.util.Arrays.stream(exception.getStackTrace())
                    .limit(12)
                    .map(frame -> frame.getClassName() + "." + frame.getMethodName()
                            + ":" + frame.getLineNumber())
                    .collect(java.util.stream.Collectors.joining(" <- "));
            String diagnostic = "AST rewrite failed: " + exception.getClass().getName()
                    + ": " + exception.getMessage() + (stack.isEmpty() ? "" : " [" + stack + "]");
            return new TransformResult(
                    source,
                    List.of(),
                    unresolvedImports,
                    unresolvedApis,
                    gateMatches,
                    List.of(diagnostic)
            );
        }
    }

    public List<String> targetLanguageLevelErrors(String source, int javaLevel) {
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setSource(source.toCharArray());
        Map<String, String> compilerOptions = JavaCore.getOptions();
        JavaCore.setComplianceOptions(Integer.toString(javaLevel), compilerOptions);
        parser.setCompilerOptions(compilerOptions);

        CompilationUnit unit = (CompilationUnit) parser.createAST(null);
        List<String> errors = new ArrayList<>();
        for (IProblem problem : unit.getProblems()) {
            if (problem.isError()) {
                errors.add("Line " + problem.getSourceLineNumber() + ": " + problem.getMessage());
            }
        }
        return List.copyOf(errors);
    }

    private static void rewriteAnnotationName(
            org.eclipse.jdt.core.dom.Name annotationName,
            Map<String, String> mappings,
            Map<String, String> simpleNameMappings,
            ASTRewrite rewrite,
            AST ast,
            List<String> appliedMappings,
            List<String> unresolvedImports
    ) {
        String currentName = annotationName.getFullyQualifiedName();
        String targetName = mappings.get(currentName);
        if (targetName != null) {
            rewrite.replace(annotationName, ast.newName(targetName), null);
            addMapping(appliedMappings, currentName, targetName);
            return;
        }
        if (currentName.startsWith("net.neoforged.")) {
            addUnique(unresolvedImports, currentName);
        }
        String simpleTarget = simpleNameMappings.get(currentName);
        if (simpleTarget != null && !simpleTarget.equals(currentName)) {
            rewrite.replace(annotationName, ast.newSimpleName(simpleTarget), null);
            addMapping(appliedMappings, currentName, simpleTarget);
        }
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    private static void addMapping(List<String> mappings, String source, String target) {
        String value = source + " -> " + target;
        if (!mappings.contains(value)) {
            mappings.add(value);
        }
    }

    private static String simpleName(String qualifiedName) {
        int separator = qualifiedName.lastIndexOf('.');
        return separator < 0 ? qualifiedName : qualifiedName.substring(separator + 1);
    }

    public record TransformResult(
            String source,
            List<String> appliedMappings,
            List<String> unresolvedImports,
            List<String> unresolvedApis,
            List<String> gateMatches,
            List<String> parseErrors
    ) {
        public TransformResult {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedImports = List.copyOf(unresolvedImports);
            unresolvedApis = List.copyOf(unresolvedApis);
            gateMatches = List.copyOf(gateMatches);
            parseErrors = List.copyOf(parseErrors);
        }

        public boolean changed() {
            return !appliedMappings.isEmpty() && !source.isEmpty();
        }
    }
}
