package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.Expression;
import org.eclipse.jdt.core.dom.FieldAccess;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Name;
import org.eclipse.jdt.core.dom.QualifiedName;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class DeferredRegisterRegistryRule {
    private static final String ID = "MC1211_FORGE1201_DEFERRED_REGISTER_BUILTIN_REGISTRY";
    private static final String DEFERRED_REGISTER =
            "net.neoforged.neoforge.registries.DeferredRegister";
    private static final String BUILT_IN_REGISTRIES =
            "net.minecraft.core.registries.BuiltInRegistries";
    private static final String FORGE_REGISTRIES = "net.minecraftforge.registries.ForgeRegistries";
    private static final String REGISTRIES = "net.minecraft.core.registries.Registries";
    private static final String FORGE_DEFERRED_REGISTER = "net.minecraftforge.registries.DeferredRegister";
    private static final Map<String, String> RESOURCE_KEY_TARGETS = Map.of(
            "GAME_EVENT", "GAME_EVENT"
    );
    private static final Set<String> SPECIALIZED_FACTORY_APIS = Set.of(
            "createBlocks", "createItems", "createEntities", "createDataComponents"
    );
    private static final Set<String> SPECIALIZED_REGISTER_TYPES = Set.of(
            "Blocks", "Items", "Entities", "DataComponents"
    );
    private static final Map<String, String> REGISTRY_TARGETS = Map.ofEntries(
            Map.entry("BLOCK", "BLOCKS"),
            Map.entry("FLUID", "FLUIDS"),
            Map.entry("ITEM", "ITEMS"),
            Map.entry("MOB_EFFECT", "MOB_EFFECTS"),
            Map.entry("SOUND_EVENT", "SOUND_EVENTS"),
            Map.entry("POTION", "POTIONS"),
            Map.entry("ENCHANTMENT", "ENCHANTMENTS"),
            Map.entry("ENTITY_TYPE", "ENTITY_TYPES"),
            Map.entry("BLOCK_ENTITY_TYPE", "BLOCK_ENTITY_TYPES"),
            Map.entry("PARTICLE_TYPE", "PARTICLE_TYPES"),
            Map.entry("MENU", "MENU_TYPES"),
            Map.entry("PAINTING_VARIANT", "PAINTING_VARIANTS"),
            Map.entry("RECIPE_TYPE", "RECIPE_TYPES"),
            Map.entry("RECIPE_SERIALIZER", "RECIPE_SERIALIZERS"),
            Map.entry("ATTRIBUTE", "ATTRIBUTES"),
            Map.entry("STAT_TYPE", "STAT_TYPES"),
            Map.entry("COMMAND_ARGUMENT_TYPE", "COMMAND_ARGUMENT_TYPES"),
            Map.entry("VILLAGER_PROFESSION", "VILLAGER_PROFESSIONS"),
            Map.entry("POINT_OF_INTEREST_TYPE", "POI_TYPES"),
            Map.entry("MEMORY_MODULE_TYPE", "MEMORY_MODULE_TYPES"),
            Map.entry("SENSOR_TYPE", "SENSOR_TYPES"),
            Map.entry("SCHEDULE", "SCHEDULES"),
            Map.entry("ACTIVITY", "ACTIVITIES"),
            Map.entry("WORLD_CARVER", "WORLD_CARVERS"),
            Map.entry("FEATURE", "FEATURES"),
            Map.entry("BLOCK_STATE_PROVIDER_TYPE", "BLOCK_STATE_PROVIDER_TYPES"),
            Map.entry("FOLIAGE_PLACER_TYPE", "FOLIAGE_PLACER_TYPES"),
            Map.entry("TREE_DECORATOR_TYPE", "TREE_DECORATOR_TYPES"),
            Map.entry("BIOME", "BIOMES"),
            Map.entry("CHUNK_STATUS", "CHUNK_STATUS")
    );

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of());
        }

        boolean hasDeferredRegisterImport = hasImport(unit, DEFERRED_REGISTER)
                || hasPackageWildcardImport(unit, "net.neoforged.neoforge.registries");
        boolean hasBuiltInRegistriesImport = hasImport(unit, BUILT_IN_REGISTRIES)
                || hasPackageWildcardImport(unit, "net.minecraft.core.registries");
        boolean hasForgeRegistriesImport = hasImport(unit, FORGE_REGISTRIES);
        boolean hasRegistriesImport = hasImport(unit, REGISTRIES);
        AST ast = unit.getAST();
        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        Set<ASTNode> replacedRegistryArguments = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        boolean[] usesForgeRegistries = {false};
        boolean[] usesRegistryKeys = {false};

        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(MethodInvocation node) {
                if (!isDeferredRegisterReceiver(node.getExpression(), hasDeferredRegisterImport)) {
                    return true;
                }

                String methodName = node.getName().getIdentifier();
                if (SPECIALIZED_FACTORY_APIS.contains(methodName)) {
                    addUnique(unresolved, "DeferredRegister." + methodName);
                    return true;
                }
                if (!methodName.equals("create") || node.arguments().size() != 2) {
                    return true;
                }

                Expression registryArgument = (Expression) node.arguments().get(0);
                String sourceRegistry = sourceRegistryField(registryArgument, hasBuiltInRegistriesImport);
                if (sourceRegistry == null) {
                    return true;
                }

                String targetRegistry = REGISTRY_TARGETS.get(sourceRegistry);
                String targetExpression;
                if (targetRegistry != null) {
                    targetExpression = "ForgeRegistries." + targetRegistry;
                    usesForgeRegistries[0] = true;
                } else {
                    String targetKey = RESOURCE_KEY_TARGETS.get(sourceRegistry);
                    if (targetKey == null) {
                        addUnique(unresolved, "BuiltInRegistries." + sourceRegistry);
                        return true;
                    }
                    targetExpression = "Registries." + targetKey;
                    usesRegistryKeys[0] = true;
                }

                rewrite.replace(registryArgument, ast.newName(targetExpression), null);
                replacedRegistryArguments.add(registryArgument);
                if (node.getExpression() instanceof Name receiver
                        && receiver.getFullyQualifiedName().equals(DEFERRED_REGISTER)) {
                    rewrite.replace(receiver, ast.newName(FORGE_DEFERRED_REGISTER), null);
                    applied.add(ID + " receiver: " + DEFERRED_REGISTER + " -> " + FORGE_DEFERRED_REGISTER);
                }
                int line = unit.getLineNumber(node.getStartPosition());
                applied.add(ID + " at line " + line + ": BuiltInRegistries." + sourceRegistry
                        + " -> " + targetExpression);
                return true;
            }

            @Override
            public boolean visit(org.eclipse.jdt.core.dom.SimpleType node) {
                String typeName = node.getName().getFullyQualifiedName();
                String specializedType = specializedRegisterType(typeName, hasDeferredRegisterImport);
                if (specializedType != null) {
                    addUnique(unresolved, specializedType);
                }
                return true;
            }
        });

        if (applied.isEmpty()) {
            return new Result(List.of(), List.copyOf(unresolved));
        }

        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        if (usesForgeRegistries[0] && !hasForgeRegistriesImport) {
            ImportDeclaration declaration = ast.newImportDeclaration();
            declaration.setName(ast.newName(FORGE_REGISTRIES));
            imports.insertLast(declaration, null);
        }
        if (usesRegistryKeys[0] && !hasRegistriesImport) {
            ImportDeclaration declaration = ast.newImportDeclaration();
            declaration.setName(ast.newName(REGISTRIES));
            imports.insertLast(declaration, null);
        }

        if (hasBuiltInRegistriesImport
                && !hasBuiltInRegistriesReferencesOutside(unit, replacedRegistryArguments)) {
            ImportDeclaration declaration = findImport(unit, BUILT_IN_REGISTRIES);
            if (declaration != null) {
                rewrite.remove(declaration, null);
            }
        }

        return new Result(List.copyOf(applied), List.copyOf(unresolved));
    }

    private static boolean isDeferredRegisterReceiver(Expression receiver, boolean hasImport) {
        if (!(receiver instanceof Name name)) {
            return false;
        }
        String value = name.getFullyQualifiedName();
        return value.equals(DEFERRED_REGISTER)
                || hasImport && value.equals("DeferredRegister");
    }

    private static String specializedRegisterType(String typeName, boolean hasDeferredRegisterImport) {
        String prefix = "DeferredRegister.";
        String fullyQualifiedPrefix = DEFERRED_REGISTER + ".";
        if (typeName.startsWith(fullyQualifiedPrefix)) {
            String nested = typeName.substring(fullyQualifiedPrefix.length());
            return SPECIALIZED_REGISTER_TYPES.contains(nested) ? DEFERRED_REGISTER + "." + nested : null;
        }
        if (hasDeferredRegisterImport && typeName.startsWith(prefix)) {
            String nested = typeName.substring(prefix.length());
            return SPECIALIZED_REGISTER_TYPES.contains(nested) ? DEFERRED_REGISTER + "." + nested : null;
        }
        return null;
    }

    private static boolean hasPackageWildcardImport(CompilationUnit unit, String packageName) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    private static String sourceRegistryField(Expression expression, boolean hasImport) {
        if (expression instanceof QualifiedName name) {
            String value = name.getFullyQualifiedName();
            String qualifiedPrefix = BUILT_IN_REGISTRIES + ".";
            String importedPrefix = "BuiltInRegistries.";
            if (value.startsWith(qualifiedPrefix)) {
                return value.substring(qualifiedPrefix.length());
            }
            if (hasImport && value.startsWith(importedPrefix)) {
                return value.substring(importedPrefix.length());
            }
        }
        if (expression instanceof FieldAccess access
                && access.getExpression() instanceof SimpleName owner
                && hasImport && owner.getIdentifier().equals("BuiltInRegistries")) {
            return access.getName().getIdentifier();
        }
        return null;
    }

    private static boolean hasBuiltInRegistriesReferencesOutside(
            CompilationUnit unit,
            Set<ASTNode> replacedRegistryArguments
    ) {
        boolean[] found = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("BuiltInRegistries") || isWithinImport(node)
                        || isWithinAny(node, replacedRegistryArguments)) {
                    return true;
                }
                found[0] = true;
                return false;
            }
        });
        return found[0];
    }

    private static boolean isWithinAny(ASTNode node, Set<ASTNode> roots) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (roots.contains(current)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWithinImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasImport(CompilationUnit unit, String expected) {
        return findImport(unit, expected) != null;
    }

    private static ImportDeclaration findImport(CompilationUnit unit, String expected) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isOnDemand() && !declaration.isStatic()
                    && declaration.getName().getFullyQualifiedName().equals(expected)) {
                return declaration;
            }
        }
        return null;
    }

    private static void addUnique(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
