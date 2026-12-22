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
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationStatement;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class NeoForgeEventBusSplitRule {
    private static final String TARGET_ANNOTATION =
            "net.minecraftforge.fml.common.Mod.EventBusSubscriber";
    private static final String TARGET_BUS_FORGE =
            "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE";
    private static final String TARGET_BUS_MOD =
            "net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD";
    private static final List<SplitSpec> SPECS = List.of(
            new SplitSpec(
                    "NeoForgeEvents",
                    "SubterrousModBusEvents",
                    Set.of(
                            "RegisterSpawnPlacementsEvent",
                            "EntityAttributeModificationEvent",
                            "ModConfigEvent.Loading",
                            "ModConfigEvent.Reloading"
                    )
            ),
            new SplitSpec(
                    "NeoForgeClientEvents",
                    "SubterrousClientModBusEvents",
                    Set.of(
                            "FMLClientSetupEvent",
                            "RegisterParticleProvidersEvent",
                            "EntityRenderersEvent.RegisterRenderers",
                            "EntityRenderersEvent.RegisterLayerDefinitions",
                            "RegisterColorHandlersEvent.Block",
                            "RegisterColorHandlersEvent.Item"
                    )
            )
    );

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || unit.getPackage() == null
                || !unit.getPackage().getName().getFullyQualifiedName().equals("net.hecco.subterrous")) {
            return new Result(List.of(), List.of());
        }

        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        for (SplitSpec spec : SPECS) {
            TypeDeclaration owner = findTopLevelType(unit, spec.sourceClass());
            if (owner == null) {
                continue;
            }
            SplitResult split = splitOwner(unit, rewrite, profile, owner, spec);
            applied.addAll(split.appliedMappings());
            unresolved.addAll(split.unresolvedApis());
        }

        TypeDeclaration clientEvents = findTopLevelType(unit, "NeoForgeClientEvents");
        if (clientEvents != null) {
            NoOpHandlerResult noOp = removeNoOpAttributeTooltipHandler(unit, rewrite, clientEvents);
            applied.addAll(noOp.appliedMappings());
            unresolved.addAll(noOp.unresolvedApis());
        }
        return new Result(applied, unresolved);
    }

    private static SplitResult splitOwner(
            CompilationUnit unit,
            ASTRewrite rewrite,
            MigrationProfile profile,
            TypeDeclaration owner,
            SplitSpec spec
    ) {
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof TypeDeclaration nested
                    && nested.getName().getIdentifier().equals(spec.generatedClass())) {
                return blocked(spec.sourceClass() + " already contains " + spec.generatedClass());
            }
        }

        List<MethodDeclaration> move = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (!(value instanceof MethodDeclaration method)) {
                continue;
            }
            List<String> eventTypes = eventParameterTypes(method, spec.modBusEventTypes());
            if (eventTypes.isEmpty()) {
                continue;
            }
            if (method.parameters().size() != 1 || eventTypes.size() != 1
                    || !isStatic(method) || !hasSubscribeEvent(method)) {
                unresolved.add("NeoForge Mod-bus event handler " + spec.sourceClass() + "."
                        + method.getName().getIdentifier()
                        + " has an unverified signature or is not a static @SubscribeEvent method.");
                continue;
            }
            move.add(method);
        }
        if (!unresolved.isEmpty()) {
            return new SplitResult(List.of(), unresolved);
        }
        if (move.isEmpty()) {
            return new SplitResult(List.of(), List.of());
        }

        NormalAnnotation subscriber = findSubscriberAnnotation(owner);
        if (subscriber == null) {
            return blocked(spec.sourceClass() + " has no supported @EventBusSubscriber annotation");
        }
        if (!ensureBus(rewrite, subscriber, TARGET_BUS_FORGE)) {
            return blocked(spec.sourceClass() + " already declares a non-FORGE subscriber bus");
        }

        AST ast = unit.getAST();
        TypeDeclaration generated = ast.newTypeDeclaration();
        generated.setName(ast.newSimpleName(spec.generatedClass()));
        generated.modifiers().add(copySubscriberAnnotation(ast, subscriber, TARGET_BUS_MOD));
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

        return new SplitResult(List.of(
                "MC1211_FORGE1201_EVENT_BUS_ROUTING: moved " + move.size()
                        + " verified Mod-bus handlers from " + spec.sourceClass()
                        + " into " + spec.generatedClass()
                        + "; retained game handlers on the Forge bus"
        ), List.of());
    }

    private static NoOpHandlerResult removeNoOpAttributeTooltipHandler(
            CompilationUnit unit,
            ASTRewrite rewrite,
            TypeDeclaration owner
    ) {
        List<MethodDeclaration> candidates = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (!(value instanceof MethodDeclaration method)
                    || !method.getName().getIdentifier().equals("onDisplayTooltip")
                    || method.parameters().size() != 1
                    || !((SingleVariableDeclaration) method.parameters().get(0))
                    .getType().toString().equals("AddAttributeTooltipsEvent")
                    || method.getBody() == null) {
                continue;
            }
            boolean onlyLocalDeclarations = method.getBody().statements().stream()
                    .allMatch(VariableDeclarationStatement.class::isInstance);
            boolean isVoid = method.getReturnType2() != null
                    && method.getReturnType2().isPrimitiveType()
                    && method.getReturnType2().toString().equals("void");
            if (onlyLocalDeclarations && isVoid && hasSubscribeEvent(method) && isStatic(method)) {
                candidates.add(method);
            }
        }
        if (candidates.isEmpty()) {
            return new NoOpHandlerResult(List.of(), List.of());
        }
        if (candidates.size() != 1) {
            return new NoOpHandlerResult(List.of(), List.of(
                    "NeoForge AddAttributeTooltipsEvent handler is ambiguous; manual review required."
            ));
        }
        rewrite.getListRewrite(owner, TypeDeclaration.BODY_DECLARATIONS_PROPERTY)
                .remove(candidates.getFirst(), null);
        return new NoOpHandlerResult(List.of(
                "MC1211_FORGE1201_REMOVE_EMPTY_ATTRIBUTE_TOOLTIP_HANDLER: removed the no-op "
                        + "AddAttributeTooltipsEvent subscriber; its body contained only unused local reads "
                        + "and Forge 1.20.1 has no matching event"
        ), List.of());
    }

    private static TypeDeclaration findTopLevelType(CompilationUnit unit, String name) {
        for (Object value : unit.types()) {
            if (value instanceof TypeDeclaration type && type.getName().getIdentifier().equals(name)) {
                return type;
            }
        }
        return null;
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

    private static List<String> eventParameterTypes(MethodDeclaration method, Set<String> acceptedTypes) {
        List<String> result = new ArrayList<>();
        for (Object value : method.parameters()) {
            SingleVariableDeclaration parameter = (SingleVariableDeclaration) value;
            String typeName = parameter.getType().toString();
            if (acceptedTypes.contains(typeName)) {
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
            if (value instanceof MemberValuePair pair && pair.getName().getIdentifier().equals("bus")) {
                String current = pair.getValue().toString();
                return current.equals(bus) || current.endsWith(".Bus.FORGE") || current.endsWith("Bus.FORGE");
            }
        }
        MemberValuePair pair = annotation.getAST().newMemberValuePair();
        pair.setName(annotation.getAST().newSimpleName("bus"));
        pair.setValue(annotation.getAST().newName(bus));
        rewrite.getListRewrite(annotation, NormalAnnotation.VALUES_PROPERTY).insertLast(pair, null);
        return true;
    }

    private static NormalAnnotation copySubscriberAnnotation(AST ast, NormalAnnotation original, String bus) {
        NormalAnnotation annotation = (NormalAnnotation) ASTNode.copySubtree(ast, original);
        annotation.setTypeName(ast.newName(TARGET_ANNOTATION));
        boolean busFound = false;
        for (Object value : annotation.values()) {
            if (value instanceof MemberValuePair pair && pair.getName().getIdentifier().equals("bus")) {
                pair.setValue(ast.newName(bus));
                busFound = true;
            }
        }
        if (!busFound) {
            MemberValuePair pair = ast.newMemberValuePair();
            pair.setName(ast.newSimpleName("bus"));
            pair.setValue(ast.newName(bus));
            annotation.values().add(pair);
        }
        return annotation;
    }

    private static SplitResult blocked(String reason) {
        return new SplitResult(List.of(), List.of("NeoForge event-bus routing needs manual review: " + reason));
    }

    private record SplitSpec(String sourceClass, String generatedClass, Set<String> modBusEventTypes) {
    }

    private record SplitResult(List<String> appliedMappings, List<String> unresolvedApis) {
        private SplitResult {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    private record NoOpHandlerResult(List<String> appliedMappings, List<String> unresolvedApis) {
        private NoOpHandlerResult {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
