package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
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

    static final String NL_MATH_MAPPING =
            "NO_LIB_NEXUSLIB_NLMATH_BERP";
    static final String NL_PARTICLE_RENDER_TYPES_MAPPING =
            "NO_LIB_NEXUSLIB_PARTICLE_SHEET_CLOUD";
    static final String NL_PLATFORM_IS_MOD_LOADED_MAPPING =
            "NO_LIB_NEXUSLIB_PLATFORM_IS_MOD_LOADED";
    static final String NL_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT_MAPPING =
            "NO_LIB_NEXUSLIB_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT";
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

            addUnique(unresolved, importedName
                    + " has no verified no-library replacement in the selected migration profile.");
        }

        return new Result(unresolved, applied, handled);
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
        List<MethodInvocation> supportedCalls = new ArrayList<>();
        List<SimpleName> serviceReferences = new ArrayList<>();
        List<String> unsupportedCalls = new ArrayList<>();
        List<String> otherServiceCalls = new ArrayList<>();

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() == null) {
                    return true;
                }
                String receiver = node.getExpression().toString();
                if (!receiver.equals("NLServices.PLATFORM")) {
                    if (receiver.startsWith("NLServices.")) {
                        addUnique(otherServiceCalls, receiver + "." + node.getName().getIdentifier()
                                + " at line " + unit.getLineNumber(node.getStartPosition()));
                    }
                    return true;
                }
                String method = node.getName().getIdentifier();
                if (method.equals("isModLoaded") && node.arguments().size() == 1) {
                    supportedCalls.add(node);
                } else if (method.equals("isDevelopmentEnvironment") && node.arguments().isEmpty()) {
                    supportedCalls.add(node);
                } else {
                    addUnique(unsupportedCalls, "NLServices.PLATFORM." + method + " at line "
                            + unit.getLineNumber(node.getStartPosition()));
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

        for (MethodInvocation call : supportedCalls) {
            String method = call.getName().getIdentifier();
            rewrite.set(
                    call,
                    MethodInvocation.EXPRESSION_PROPERTY,
                    ast.newName("Services.PLATFORM"),
                    null
            );
            if (method.equals("isModLoaded")) {
                addUnique(applied, NL_PLATFORM_IS_MOD_LOADED_MAPPING
                        + " -> Services.PLATFORM.isModLoaded(String)");
            } else {
                addUnique(applied, NL_PLATFORM_IS_DEVELOPMENT_ENVIRONMENT_MAPPING
                        + " -> Services.PLATFORM.isDevelopmentEnvironment()");
            }
        }

        int unhandledReferences = serviceReferences.size() - supportedCalls.size();
        if (unhandledReferences < 0) {
            unhandledReferences = serviceReferences.size();
        }
        if (unhandledReferences == 0) {
            boolean targetImportAlreadyExists = hasImport(unit, SERVICES_TARGET);
            if (supportedCalls.isEmpty() || targetImportAlreadyExists) {
                rewrite.remove(declaration, null);
            } else {
                rewrite.set(
                        declaration,
                        ImportDeclaration.NAME_PROPERTY,
                        ast.newName(SERVICES_TARGET),
                        null
                );
            }
        } else {
            if (!supportedCalls.isEmpty()) {
                ensurePlatformImport(unit, rewrite, ast);
            }
            List<String> reasons = new ArrayList<>(unsupportedCalls);
            reasons.addAll(otherServiceCalls);
            int detailedReferences = unsupportedCalls.size() + otherServiceCalls.size();
            if (unhandledReferences > detailedReferences) {
                reasons.add("other NLServices fields or methods (" + (unhandledReferences - detailedReferences)
                        + " unclassified references)");
            }
            addUnique(unresolved, NL_SERVICES_IMPORT
                    + " is only partially supported. Replaced calls: " + supportedCalls.size()
                    + "; unsupported references: " + String.join(", ", reasons)
                    + ". NLServices.REGISTRY, NETWORK, client(), datagen and other platform methods need dedicated adapters.");
        }
        handled.add(NL_SERVICES_IMPORT);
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
        if (hasImport(unit, SERVICES_TARGET)) {
            return;
        }
        ImportDeclaration declaration = ast.newImportDeclaration();
        declaration.setName(ast.newName(SERVICES_TARGET));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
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
