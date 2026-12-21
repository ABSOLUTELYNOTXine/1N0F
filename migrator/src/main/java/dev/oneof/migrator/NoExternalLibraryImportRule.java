package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.ParameterizedType;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.List;

final class NoExternalLibraryImportRule {
    private static final String NEXUS_LIBRARY_PREFIX = "net.hecco.nexuslib.";
    private static final String NL_MATH_IMPORT = "net.hecco.nexuslib.lib.util.NLMath";
    private static final String NL_PARTICLE_RENDER_TYPES_IMPORT =
            "net.hecco.nexuslib.lib.util.NLParticleRenderTypes";
    private static final String NL_MATH_TARGET =
            "dev.oneof.generated.compat.nexuslib.NLMath";
    private static final String NL_PARTICLE_RENDER_TYPES_TARGET =
            "dev.oneof.generated.compat.nexuslib.NLParticleRenderTypes";
    private static final String NL_SERVICES_IMPORT = "net.hecco.nexuslib.platform.NLServices";
    private static final String SERVICES_TARGET = "net.hecco.subterrous.platform.Services";
    private static final String GENERATED_REGISTRY_TARGET = "dev.oneof.generated.compat.nexuslib.GeneratedNexusRegistry";
    private static final String GENERATED_CLIENT_TARGET = "dev.oneof.generated.compat.nexuslib.GeneratedNexusClient";
    private static final String GENERATED_PLATFORM_TARGET = "dev.oneof.generated.compat.nexuslib.GeneratedNexusPlatform";
    private static final String GENERATED_NEXUS_PACKAGE = "dev.oneof.generated.compat.nexuslib.";

    static final String NL_MATH_MAPPING =
            "NO_LIB_NEXUSLIB_NLMATH_BERP";
    static final String NL_PARTICLE_RENDER_TYPES_MAPPING =
            "NO_LIB_NEXUSLIB_PARTICLE_SHEET_CLOUD";
    static final String NL_PLATFORM_IS_MOD_LOADED_MAPPING =
            "NO_LIB_NEXUSLIB_PLATFORM_IS_MOD_LOADED";
    static final String NL_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT_MAPPING =
            "NO_LIB_NEXUSLIB_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT";
    static final String NL_REGISTRY_MAPPING = "NO_LIB_NEXUSLIB_REGISTRY_DEFERRED_API";
    static final String NL_CLIENT_MAPPING = "NO_LIB_NEXUSLIB_CLIENT_HELPERS";
    static final String NL_PLATFORM_CLIENT_MAPPING = "NO_LIB_NEXUSLIB_PLATFORM_IS_CLIENT_SIDE";
    static final String NL_PLATFORM_DATAGEN_MAPPING = "NO_LIB_NEXUSLIB_PLATFORM_IS_DATAGEN";
    static final String BLOCK_FAMILY_MAPPING = "NO_LIB_NEXUSLIB_BLOCK_FAMILY";
    static final String ITEM_GROUP_MAPPING = "NO_LIB_NEXUSLIB_ITEM_GROUP_ADDITION";
    static final String REGISTRY_HELPER_TYPE_MAPPING = "NO_LIB_NEXUSLIB_REGISTRY_HELPER_TYPE";
    static final String COMPAT_MANAGER_MAPPING = "NO_LIB_NEXUSLIB_COMPAT_MANAGER";
    static final String FEATURE_REPLACEMENT_MAPPING = "NO_LIB_NEXUSLIB_FEATURE_REPLACEMENT";
    static final String PTM_EVENTS_MAPPING = "NO_LIB_NEXUSLIB_PTM_EVENTS";
    static final String SELECTED_ITEM_NAMETAGS_MAPPING = "NO_LIB_NEXUSLIB_SELECTED_ITEM_NAMETAGS";
    static final String RECIPE_OUTPUT_MAPPING = "MC1211_FORGE1201_RECIPE_OUTPUT_CONSUMER";
    static final String NL_REGISTRY_MAPPING = "NO_LIB_NEXUSLIB_REGISTRY_DEFERRED_API";
    static final String NL_CLIENT_MAPPING = "NO_LIB_NEXUSLIB_CLIENT_HELPERS";
    static final String NL_PLATFORM_CLIENT_MAPPING = "NO_LIB_NEXUSLIB_PLATFORM_IS_CLIENT_SIDE";
    static final String BLOCK_FAMILY_MAPPING = "NO_LIB_NEXUSLIB_BLOCK_FAMILY";
    static final String ITEM_GROUP_MAPPING = "NO_LIB_NEXUSLIB_ITEM_GROUP_ADDITION";
    static final String REGISTRY_HELPER_TYPE_MAPPING = "NO_LIB_NEXUSLIB_REGISTRY_HELPER_TYPE";
    static final String NL_MATH_OUTPUT_PATH =
            "src/main/java/dev/oneof/generated/compat/nexuslib/NLMath.java";
    static final String NL_PARTICLE_RENDER_TYPES_OUTPUT_PATH =
            "src/main/java/dev/oneof/generated/compat/nexuslib/NLParticleRenderTypes.java";

    record Result(
            List<String> unresolvedImports,
            List<String> appliedMappings,
            List<String> handledImports
    ) {
        Result {
            unresolvedImports = List.copyOf(unresolvedImports);
            appliedMappings = List.copyOf(appliedMappings);
            handledImports = List.copyOf(handledImports);
        }
    }

    Result apply(CompilationUnit unit, MigrationProfile profile, ASTRewrite rewrite) {
        if (profile.forgeBuild() == null || !profile.forgeBuild().noExternalLibraries()) {
            return new Result(List.of(), List.of(), List.of());
        }

        List<String> unresolved = new ArrayList<>();
        List<String> applied = new ArrayList<>();
        List<String> handled = new ArrayList<>();
        AST ast = unit.getAST();

        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            String importedName = declaration.getName().getFullyQualifiedName();
            if (!importedName.startsWith(NEXUS_LIBRARY_PREFIX)) {
                continue;
            }

            if (declaration.isOnDemand() || declaration.isStatic()) {
                addUnique(unresolved, importedName
                        + " is not an exact type import and cannot be replaced by a verified local adapter.");
                continue;
            }

            if (importedName.equals(NL_MATH_IMPORT)) {
                String problem = validateNlMathUsage(unit);
                if (problem != null) {
                    addUnique(unresolved, importedName + " requires manual replacement: " + problem);
                    continue;
                }
                rewrite.set(
                        declaration,
                        ImportDeclaration.NAME_PROPERTY,
                        ast.newName(NL_MATH_TARGET),
                        null
                );
                applied.add(NL_MATH_MAPPING
                        + " -> generated local implementation of the used berp(float, float, float, float) helper");
                handled.add(importedName);
                continue;
            }

            if (importedName.equals(NL_PARTICLE_RENDER_TYPES_IMPORT)) {
                String problem = validateNlParticleRenderTypesUsage(unit);
                if (problem != null) {
                    addUnique(unresolved, importedName + " requires manual replacement: " + problem);
                    continue;
                }
                rewrite.set(
                        declaration,
                        ImportDeclaration.NAME_PROPERTY,
                        ast.newName(NL_PARTICLE_RENDER_TYPES_TARGET),
                        null
                );
                applied.add(NL_PARTICLE_RENDER_TYPES_MAPPING
                        + " -> generated local translucent cloud particle render type");
                handled.add(importedName);
                continue;
            }

            if (importedName.equals(NL_SERVICES_IMPORT)) {
                applyNlServicesPlatformUsage(
                        unit, declaration, ast, rewrite, applied, unresolved, handled);
                continue;
            }

            String localTarget = generatedTypeTarget(importedName);
            if (localTarget != null) {
                rewrite.set(declaration, ImportDeclaration.NAME_PROPERTY, ast.newName(localTarget), null);
                if (importedName.startsWith("net.hecco.nexuslib.lib.blockFamilyCreator.")) {
                    addUnique(applied, BLOCK_FAMILY_MAPPING + " -> generated Forge block-family implementation");
                } else if (importedName.startsWith("net.hecco.nexuslib.lib.util.ItemGroupAddition")) {
                    addUnique(applied, ITEM_GROUP_MAPPING + " -> local creative tab addition value types");
                } else if (importedName.equals("net.hecco.nexuslib.platform.services.NLRegistryHelper")) {
                    addUnique(applied, REGISTRY_HELPER_TYPE_MAPPING + " -> local block-entity supplier interface");
                } else if (importedName.startsWith("net.hecco.nexuslib.lib.compat.")) {
                    addUnique(applied, COMPAT_MANAGER_MAPPING + " -> local optional integration lifecycle and content manager");
                } else if (importedName.equals("net.hecco.nexuslib.lib.featureReplacementRegistry.NLFeatureReplacementRegistry")) {
                    addUnique(applied, FEATURE_REPLACEMENT_MAPPING + " -> local feature replacement registry");
                } else if (importedName.equals("net.hecco.nexuslib.lib.paletteTemplateMatrixSpriteSource.PTMEvents")) {
                    addUnique(applied, PTM_EVENTS_MAPPING + " -> local palette/template discovery callback registry");
                } else if (importedName.equals("net.hecco.nexuslib.lib.selectedItemNametagRegistry.NLSelectedItemNametagRegistry")) {
                    addUnique(applied, SELECTED_ITEM_NAMETAGS_MAPPING + " -> local selected-item nametag registry");
                } else {
                    addUnique(applied, "NO_LIB_NEXUSLIB_TYPE_" + simpleName(importedName).toUpperCase()
                            + " -> " + localTarget);
                }
                handled.add(importedName);
                continue;
            }

            addUnique(unresolved, importedName
                    + " has no verified no-library replacement in the selected migration profile.");
        }

        adaptRecipeOutput(unit, ast, rewrite, applied, handled);
        return new Result(unresolved, applied, handled);
    }

    private static void adaptRecipeOutput(
            CompilationUnit unit,
            AST ast,
            ASTRewrite rewrite,
            List<String> applied,
            List<String> handled
    ) {
        ImportDeclaration recipeOutputImport = null;
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName()
                    .equals("net.minecraft.data.recipes.RecipeOutput")) {
                recipeOutputImport = declaration;
                break;
            }
        }
        if (recipeOutputImport == null) {
            return;
        }

        List<SimpleType> references = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleType node) {
                String name = node.getName().getFullyQualifiedName();
                if (name.equals("RecipeOutput") || name.equals("net.minecraft.data.recipes.RecipeOutput")) {
                    references.add(node);
                }
                return true;
            }
        });
        if (references.isEmpty()) {
            rewrite.remove(recipeOutputImport, null);
            handled.add("net.minecraft.data.recipes.RecipeOutput");
            return;
        }

        for (SimpleType reference : references) {
            ParameterizedType replacement = ast.newParameterizedType(
                    ast.newSimpleType(ast.newName("Consumer")));
            replacement.typeArguments().add(ast.newSimpleType(ast.newName("FinishedRecipe")));
            rewrite.replace(reference, replacement, null);
        }
        rewrite.remove(recipeOutputImport, null);
        ensureImport(unit, rewrite, ast, "java.util.function.Consumer");
        ensureImport(unit, rewrite, ast, "net.minecraft.data.recipes.FinishedRecipe");
        addUnique(applied, RECIPE_OUTPUT_MAPPING
                + " -> Consumer<FinishedRecipe> for Forge 1.20.1 recipe builder output");
        handled.add("net.minecraft.data.recipes.RecipeOutput");
    }

    private static String generatedTypeTarget(String importedName) {
        return switch (importedName) {
            case "net.hecco.nexuslib.lib.blockFamilyCreator.BlockFamilyCreator" -> GENERATED_NEXUS_PACKAGE + "BlockFamilyCreator";
            case "net.hecco.nexuslib.lib.blockFamilyCreator.Mineables" -> GENERATED_NEXUS_PACKAGE + "Mineables";
            case "net.hecco.nexuslib.lib.blockFamilyCreator.MinMiningToolTier" -> GENERATED_NEXUS_PACKAGE + "MinMiningToolTier";
            case "net.hecco.nexuslib.lib.publicBlocks.PublicDoorBlock" -> GENERATED_NEXUS_PACKAGE + "publicBlocks.PublicDoorBlock";
            case "net.hecco.nexuslib.lib.publicBlocks.PublicStairBlock" -> GENERATED_NEXUS_PACKAGE + "publicBlocks.PublicStairBlock";
            case "net.hecco.nexuslib.lib.util.ItemGroupAddition" -> GENERATED_NEXUS_PACKAGE + "ItemGroupAddition";
            case "net.hecco.nexuslib.lib.util.ItemGroupAdditionType" -> GENERATED_NEXUS_PACKAGE + "ItemGroupAdditionType";
            case "net.hecco.nexuslib.platform.services.NLRegistryHelper" -> GENERATED_NEXUS_PACKAGE + "NLRegistryHelper";
            case "net.hecco.nexuslib.lib.compat.CompatManager" -> GENERATED_NEXUS_PACKAGE + "compat.CompatManager";
            case "net.hecco.nexuslib.lib.compat.ModIntegration" -> GENERATED_NEXUS_PACKAGE + "compat.ModIntegration";
            case "net.hecco.nexuslib.lib.compat.NLCompatAPI" -> GENERATED_NEXUS_PACKAGE + "compat.NLCompatAPI";
            case "net.hecco.nexuslib.lib.featureReplacementRegistry.NLFeatureReplacementRegistry" -> GENERATED_NEXUS_PACKAGE + "features.NLFeatureReplacementRegistry";
            case "net.hecco.nexuslib.lib.paletteTemplateMatrixSpriteSource.PTMEvents" -> GENERATED_NEXUS_PACKAGE + "ptm.PTMEvents";
            case "net.hecco.nexuslib.lib.selectedItemNametagRegistry.NLSelectedItemNametagRegistry" -> GENERATED_NEXUS_PACKAGE + "nametag.NLSelectedItemNametagRegistry";
            default -> null;
        };
    }

    private static String simpleName(String name) {
        int separator = name.lastIndexOf('.');
        return separator < 0 ? name : name.substring(separator + 1);
    }

    static String nlMathSource() {
        return """
                package dev.oneof.generated.compat.nexuslib;

                public final class NLMath {
                    private NLMath() {
                    }

                    public static double berp(float delta, float start, float end, float easing) {
                        double wave = Math.sin(Math.PI * delta);
                        double exponent = Math.max(easing / 10.0F, 0.0F);
                        return start + end * Math.pow(wave, exponent);
                    }
                }
                """;
    }

    static String nlParticleRenderTypesSource() {
        return """
                package dev.oneof.generated.compat.nexuslib;

                import com.mojang.blaze3d.systems.RenderSystem;
                import com.mojang.blaze3d.vertex.BufferBuilder;
                import com.mojang.blaze3d.vertex.BufferUploader;
                import com.mojang.blaze3d.vertex.DefaultVertexFormat;
                import com.mojang.blaze3d.vertex.Tesselator;
                import com.mojang.blaze3d.vertex.VertexFormat;
                import net.minecraft.client.particle.ParticleRenderType;
                import net.minecraft.client.renderer.texture.TextureAtlas;
                import net.minecraft.client.renderer.texture.TextureManager;

                public final class NLParticleRenderTypes {
                    public static final ParticleRenderType PARTICLE_SHEET_CLOUD = new ParticleRenderType() {
                        @Override
                        public void begin(BufferBuilder builder, TextureManager textureManager) {
                            RenderSystem.depthMask(true);
                            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
                            RenderSystem.enableBlend();
                            RenderSystem.defaultBlendFunc();
                            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                        }

                        @Override
                        public void end(Tesselator tesselator) {
                            BufferUploader.drawWithShader(tesselator.end());
                        }

                        @Override
                        public String toString() {
                            return "1N0F_PARTICLE_SHEET_CLOUD";
                        }
                    };

                    private NLParticleRenderTypes() {
                    }
                }
                """;
    }

    private static void applyNlServicesPlatformUsage(
            CompilationUnit unit,
            ImportDeclaration declaration,
            AST ast,
            ASTRewrite rewrite,
            List<String> applied,
            List<String> unresolved,
            List<String> handled
    ) {
        List<MethodInvocation> registryCalls = new ArrayList<>();
        List<MethodInvocation> platformCalls = new ArrayList<>();
        List<MethodInvocation> clientCalls = new ArrayList<>();
        List<String> unsupportedCalls = new ArrayList<>();
        List<SimpleName> serviceReferences = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                String receiver = node.getExpression() == null ? "" : node.getExpression().toString();
                if (receiver.equals("NLServices.REGISTRY")) {
                    if (isSupportedRegistryCall(node)) registryCalls.add(node);
                    else addUnique(unsupportedCalls, "NLServices.REGISTRY." + node.getName().getIdentifier()
                            + " at line " + unit.getLineNumber(node.getStartPosition()));
                    return true;
                }
                if (receiver.equals("NLServices.PLATFORM")) {
                    String method = node.getName().getIdentifier();
                    if ((method.equals("isModLoaded") && node.arguments().size() == 1)
                            || (method.equals("isDevelopmentEnvironment") && node.arguments().isEmpty())
                            || (method.equals("isClientSide") && node.arguments().isEmpty())
                            || (method.equals("isDatagen") && node.arguments().isEmpty())) {
                        platformCalls.add(node);
                    } else {
                        addUnique(unsupportedCalls, "NLServices.PLATFORM." + method
                                + " at line " + unit.getLineNumber(node.getStartPosition()));
                    }
                    return true;
                }
                if (node.getExpression() instanceof MethodInvocation client
                        && client.getName().getIdentifier().equals("client")
                        && client.getExpression() != null
                        && client.getExpression().toString().equals("NLServices")
                        && client.arguments().isEmpty()
                        && isSupportedClientCall(node)) {
                    clientCalls.add(node);
                    return true;
                }
                if (receiver.startsWith("NLServices.")) {
                    addUnique(unsupportedCalls, receiver + "." + node.getName().getIdentifier()
                            + " at line " + unit.getLineNumber(node.getStartPosition()));
                }
                return true;
            }

            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals("NLServices") && !isInsideImport(node)) {
                    serviceReferences.add(node);
                }
                return true;
            }
        });

        for (MethodInvocation call : registryCalls) {
            rewrite.set(call, MethodInvocation.EXPRESSION_PROPERTY, ast.newName("GeneratedNexusRegistry"), null);
        }
        if (!registryCalls.isEmpty()) {
            addUnique(applied, NL_REGISTRY_MAPPING + " -> Forge DeferredRegister adapters for "
                    + registryCalls.stream().map(call -> call.getName().getIdentifier()).distinct().sorted().toList());
            ensureImport(unit, rewrite, ast, GENERATED_REGISTRY_TARGET);
        }

        for (MethodInvocation call : platformCalls) {
            String method = call.getName().getIdentifier();
            if (method.equals("isModLoaded") || method.equals("isDevelopmentEnvironment")) {
                rewrite.set(call, MethodInvocation.EXPRESSION_PROPERTY, ast.newName("Services.PLATFORM"), null);
                addUnique(applied, method.equals("isModLoaded")
                        ? NL_PLATFORM_IS_MOD_LOADED_MAPPING + " -> Services.PLATFORM.isModLoaded(String)"
                        : NL_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT_MAPPING + " -> Services.PLATFORM.isDevelopmentEnvironment()");
                ensureImport(unit, rewrite, ast, SERVICES_TARGET);
            } else {
                rewrite.set(call, MethodInvocation.EXPRESSION_PROPERTY, ast.newName("GeneratedNexusPlatform"), null);
                addUnique(applied, method.equals("isDatagen")
                        ? NL_PLATFORM_DATAGEN_MAPPING + " -> false, matching the NeoForge platform implementation"
                        : NL_PLATFORM_CLIENT_MAPPING + " -> Forge FMLEnvironment.dist client-side check");
                ensureImport(unit, rewrite, ast, GENERATED_PLATFORM_TARGET);
            }
        }

        for (MethodInvocation call : clientCalls) {
            rewrite.set(call, MethodInvocation.EXPRESSION_PROPERTY, ast.newName("GeneratedNexusClient"), null);
        }
        if (!clientCalls.isEmpty()) {
            addUnique(applied, NL_CLIENT_MAPPING + " -> Forge render-layer, model-predicate and particle-provider hooks");
            ensureImport(unit, rewrite, ast, GENERATED_CLIENT_TARGET);
        }

        int handledCount = registryCalls.size() + platformCalls.size() + clientCalls.size();
        int unhandledReferences = Math.max(0, serviceReferences.size() - handledCount);
        if (unhandledReferences == 0) {
            rewrite.remove(declaration, null);
        } else {
            addUnique(unresolved, NL_SERVICES_IMPORT
                    + " is only partially supported. Adapted calls: " + handledCount
                    + "; unsupported references: " + String.join(", ", unsupportedCalls)
                    + ". NETWORK payload migration, registerForHolder, Data Component registration and datagen remain separate adapters.");
        }
        handled.add(NL_SERVICES_IMPORT);
    }

    private static boolean isSupportedRegistryCall(MethodInvocation call) {
        String name = call.getName().getIdentifier();
        int args = call.arguments().size();
        return switch (name) {
            case "register" -> args == 4;
            case "registerBlock" -> args == 3 || args == 4;
            case "registerBlockNoItem", "registerItem", "registerEntityType" -> args == 3;
            case "registerBlockEntityType" -> args == 3;
            case "registerForHolder" -> args == 4;
            case "registerBuiltInDatapack", "registerBuiltInResourcepack" -> args == 6;
            case "createBlockEntity" -> args == 2;
            case "registerPoiType" -> args == 5;
            case "registerCriterionTriggerType" -> args == 3;
            case "registerCommandArgumentType" -> args == 4;
            case "registerDefaultAttributes" -> args == 2;
            case "registerParticleType" -> args == 2;
            case "registerRecipeSerializer" -> args == 3;
            case "registerStructureType", "registerStructurePiece" -> args == 3;
            case "addItemsToItemGroup" -> args == 2;
            default -> false;
        };
    }

    private static boolean isSupportedClientCall(MethodInvocation call) {
        return switch (call.getName().getIdentifier()) {
            case "setBlockRenderType" -> call.arguments().size() == 2;
            case "registerItemModelPredicate" -> call.arguments().size() == 3;
            case "registerParticle" -> call.arguments().size() == 2;
            default -> false;
        };
    }

    private static boolean hasImport(CompilationUnit unit, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static void ensurePlatformImport(CompilationUnit unit, ASTRewrite rewrite, AST ast) {
        ensureImport(unit, rewrite, ast, SERVICES_TARGET);
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, AST ast, String importName) {
        if (hasImport(unit, importName)) return;
        ImportDeclaration added = ast.newImportDeclaration();
        added.setName(ast.newName(importName));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(added, null);
    }

    private static String validateNlMathUsage(CompilationUnit unit) {
        List<String> unsupported = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("NLMath") || isInsideImport(node)) {
                    return true;
                }
                ASTNode parent = node.getParent();
                if (parent instanceof MethodInvocation invocation
                        && invocation.getExpression() == node
                        && invocation.getName().getIdentifier().equals("berp")
                        && invocation.arguments().size() == 4) {
                    return true;
                }
                unsupported.add("NLMath is referenced outside an exact four-argument NLMath.berp call");
                return true;
            }
        });
        return unsupported.isEmpty() ? null : unsupported.getFirst();
    }

    private static String validateNlParticleRenderTypesUsage(CompilationUnit unit) {
        List<String> unsupported = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("NLParticleRenderTypes") || isInsideImport(node)) {
                    return true;
                }
                ASTNode parent = node.getParent();
                if (parent instanceof QualifiedName qualified
                        && qualified.getQualifier() == node
                        && qualified.getName().getIdentifier().equals("PARTICLE_SHEET_CLOUD")) {
                    return true;
                }
                if (parent instanceof FieldAccess fieldAccess
                        && fieldAccess.getExpression() == node
                        && fieldAccess.getName().getIdentifier().equals("PARTICLE_SHEET_CLOUD")) {
                    return true;
                }
                unsupported.add("NLParticleRenderTypes is referenced outside PARTICLE_SHEET_CLOUD");
                return true;
            }
        });
        return unsupported.isEmpty() ? null : unsupported.getFirst();
    }

    private static boolean isInsideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }
}
