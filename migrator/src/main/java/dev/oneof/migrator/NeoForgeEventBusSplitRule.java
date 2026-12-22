package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.MemberValuePair;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.NormalAnnotation;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.Type;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class NeoForgeEventBusSplitRule {
    private static final String SOURCE_CLASS = "NeoForgeEvents";
    private static final String GENERATED_CLASS = "SubterrousModBusEvents";
    private static final String TARGET_ANNOTATION =
            "net.minecraftforge.fml.common.Mod.EventBusSubscriber";
    private static final String TARGET_BUS_FORGE =
            "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE";
    private static final String TARGET_BUS_MOD =
            "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD";
    private static final Set<String> MOD_BUS_EVENT_TYPES = Set.of(
            "RegisterSpawnPlacementsEvent",
            "EntityAttributeModificationEvent",
            "ModConfigEvent.Loading",
            "ModConfigEvent.Reloading"
    );

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || unit.getPackage() == null
                || !unit.getPackage().getName().getFullyQualifiedName().equals("net.hecco.subterrous")) {
            return new Result(List.of(), List.of());
        }

        List<TypeDeclaration> owners = new ArrayList<>();
        for (Object value : unit.types()) {
            if (value instanceof TypeDeclaration type
                    && type.getName().getIdentifier().equals(SOURCE_CLASS)) {
                owners.add(type);
            }
        }
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (owners.size() != 1) {
            return blocked("NeoForgeEvents declaration is not unique");
        }
        TypeDeclaration owner = owners.getFirst();
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof TypeDeclaration nested
                    && nested.getName().getIdentifier().equals(GENERATED_CLASS)) {
                return blocked("the target mod-bus subscriber class already exists");
            }
        }

        List<MethodDeclaration> move = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (!(value instanceof MethodDeclaration method)) {
                continue;
            }
            List<String> eventTypes = eventParameterTypes(method);
            if (eventTypes.stream().noneMatch(MOD_BUS_EVENT_TYPES::contains)) {
                continue;
            }
            if (method.parameters().size() != 1 || eventTypes.size() != 1
                    || !isStatic(method) || !hasSubscribeEvent(method)) {
                unresolved.add("NeoForge mod-bus event handler " + method.getName().getIdentifier()
                        + " has an unverified signature or is not a static @SubscribeEvent method.");
                continue;
            }
            move.add(method);
        }
        if (!unresolved.isEmpty()) {
            return new Result(List.of(), unresolved);
        }
        if (move.isEmpty()) {
            return new Result(List.of(), List.of());
        }

        NormalAnnotation subscriber = findSubscriberAnnotation(owner);
        if (subscriber == null) {
            return blocked("NeoForgeEvents has no supported @EventBusSubscriber annotation");
        }
        if (!ensureBus(rewrite, subscriber, TARGET_BUS_FORGE)) {
            return blocked("NeoForgeEvents already declares a non-FORGE subscriber bus");
        }

        AST ast = unit.getAST();
        TypeDeclaration generated = ast.newTypeDeclaration();
        generated.setName(ast.newSimpleName(GENERATED_CLASS));
        generated.modifiers().add(subscriberAnnotation(ast, TARGET_BUS_MOD));
        generated.modifiers().add(ast.newModifier(Modifier.ModifierKeyword.PUBLIC_KEYWORD));
        generated.modifiers().add(ast.newModifier(Modifier.ModifierKeyword.STATIC_KEYWORD));
        generated.modifiers().add(ast.newModifier(Modifier.ModifierKeyword.FINAL_KEYWORD));

        ListRewrite originalMethods = rewrite.getListRewrite(owner, TypeDeclaration.BODY_DECLARATIONS_PROPERTY);
        for (MethodDeclaration method : move) {
            MethodDeclaration copy = (MethodDeclaration) ASTNode.copySubtree(ast, method);
            applyImportedTypeMappings(copy, unit, profile);
            generated.bodyDeclarations().add(copy);
            originalMethods.remove(method, null);
        }
        rewrite.getListRewrite(owner, TypeDeclaration.BODY_DECLARATIONS_PROPERTY)
                .insertLast(generated, null);

        return new Result(List.of(
                "MC1211_FORGE1201_EVENT_BUS_ROUTING: moved " + move.size()
                        + " verified Mod-bus handlers from NeoForgeEvents into "
                        + GENERATED_CLASS + "; retained game handlers on the Forge bus"
        ), List.of());
    }

    private static void applyImportedTypeMappings(
            MethodDeclaration method,
            CompilationUnit unit,
            MigrationProfile profile
    ) {
        java.util.Map<String, String> simpleNames = new java.util.HashMap<>();
        java.util.Set<String> ambiguous = new java.util.HashSet<>();
        java.util.Set<String> imported = new java.util.HashSet<>();
        for (Object value : unit.imports()) {
            if (value instanceof org.eclipse.jdt.core.dom.ImportDeclaration declaration
                    && !declaration.isOnDemand() && !declaration.isStatic()) {
                imported.add(declaration.getName().getFullyQualifiedName());
            }
        }
        for (dev.oneof.core.model.SymbolMapping mapping : profile.symbolMappings()) {
            if (!imported.contains(mapping.source())) {
                continue;
            }
            String sourceSimple = simpleName(mapping.source());
            String targetSimple = simpleName(mapping.target());
            String previous = simpleNames.putIfAbsent(sourceSimple, targetSimple);
            if (previous != null && !previous.equals(targetSimple)) {
                ambiguous.add(sourceSimple);
            }
        }
        ambiguous.forEach(simpleNames::remove);
        method.accept(new ASTVisitor() {
            @Override
            public boolean visit(org.eclipse.jdt.core.dom.SimpleType type) {
                String sourceName = type.getName().getFullyQualifiedName();
                String targetName = simpleNames.get(sourceName);
                if (targetName != null && !targetName.equals(sourceName)) {
                    type.setName(type.getAST().newName(targetName));
                }
                return true;
            }
        });
    }

    private static String simpleName(String qualifiedName) {
        int separator = qualifiedName.lastIndexOf('.');
        return separator < 0 ? qualifiedName : qualifiedName.substring(separator + 1);
    }

    private static List<String> eventParameterTypes(MethodDeclaration method) {
        List<String> result = new ArrayList<>();
        for (Object value : method.parameters()) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
            String typeName = parameter.getType().toString();
            if (MOD_BUS_EVENT_TYPES.contains(typeName)) {
                result.add(typeName);
            }
        }
        return result;
    }

    private static boolean isStatic(MethodDeclaration method) {
        return method.modifiers().stream()
                .anyMatch(value -> value instanceof Modifier modifier
                        && modifier.getKeyword() == Modifier.ModifierKeyword.STATIC_KEYWORD);
    }

    private static boolean hasSubscribeEvent(MethodDeclaration method) {
        return method.modifiers().stream().anyMatch(value ->
                value instanceof org.eclipse.jdt.core.dom.Annotation annotation
                        && annotation.getTypeName().getFullyQualifiedName().equals("SubscribeEvent"));
    }

    private static NormalAnnotation findSubscriberAnnotation(TypeDeclaration owner) {
        for (Object value : owner.modifiers()) {
            if (value instanceof NormalAnnotation annotation
                    && (annotation.getTypeName().getFullyQualifiedName().equals("EventBusSubscriber")
                    || annotation.getTypeName().getFullyQualifiedName().equals(TARGET_ANNOTATION))) {
                return annotation;
            }
        }
        return null;
    }

    private static boolean ensureBus(ASTRewrite rewrite, NormalAnnotation annotation, String bus) {
        for (Object value : annotation.values()) {
            if (value instanceof MemberValuePair pair
                    && pair.getName().getIdentifier().equals("bus")) {
                return pair.getValue().toString().equals(bus)
                        || pair.getValue().toString().equals("EventBusSubscriber.Bus.FORGE");
            }
        }
        MemberValuePair pair = annotation.getAST().newMemberValuePair();
        pair.setName(annotation.getAST().newSimpleName("bus"));
        pair.setValue(annotation.getAST().newName(bus));
        rewrite.getListRewrite(annotation, NormalAnnotation.VALUES_PROPERTY).insertLast(pair, null);
        return true;
    }

    private static NormalAnnotation subscriberAnnotation(AST ast, String bus) {
        NormalAnnotation annotation = ast.newNormalAnnotation();
        annotation.setTypeName(ast.newName(TARGET_ANNOTATION));

        MemberValuePair modId = ast.newMemberValuePair();
        modId.setName(ast.newSimpleName("modid"));
        modId.setValue(ast.newName("net.hecco.subterrous.Subterrous.MOD_ID"));
        annotation.values().add(modId);

        MemberValuePair busPair = ast.newMemberValuePair();
        busPair.setName(ast.newSimpleName("bus"));
        busPair.setValue(ast.newName(bus));
        annotation.values().add(busPair);
        return annotation;
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of("NeoForge event-bus routing needs manual review: " + reason));
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
