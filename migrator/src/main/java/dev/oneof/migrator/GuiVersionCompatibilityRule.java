package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.ClassInstanceCreation;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ConditionalExpression;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.MethodDeclaration;
import org.eclipse.jdt.core.dom.MethodInvocation;
import org.eclipse.jdt.core.dom.Modifier;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.SimpleType;
import org.eclipse.jdt.core.dom.SingleVariableDeclaration;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;

final class GuiVersionCompatibilityRule {
    private static final String ID = "MC1211_FORGE1201_GUI_WIDGET_SPRITES";
    private static final String WIDGET_SPRITES = "net.minecraft.client.gui.components.WidgetSprites";
    private static final String DELTA_TRACKER = "net.minecraft.client.DeltaTracker";
    private static final String RESOURCE_LOCATION = "net.minecraft.resources.ResourceLocation";

    record Result(List<String> appliedMappings, List<String> unresolvedApis) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)) {
            return new Result(List.of(), List.of());
        }
        List<String> applied = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        if (hasImport(unit, WIDGET_SPRITES)) {
            adaptWidgetSprites(unit, rewrite, applied, blockers);
        }
        if (hasImport(unit, DELTA_TRACKER)) {
            adaptUnusedDeltaTracker(unit, rewrite, applied, blockers);
        }
        return new Result(applied, blockers);
    }

    private static void adaptWidgetSprites(
            CompilationUnit unit,
            ASTRewrite rewrite,
            List<String> applied,
            List<String> blockers
    ) {
        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("StyledEditBox")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.size() != 1) {
            blockers.add("WidgetSprites import requires exactly one StyledEditBox declaration in this compilation unit.");
            return;
        }

        TypeDeclaration owner = owners.getFirst();
        List<FieldDeclaration> fields = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (value instanceof FieldDeclaration field
                    && field.getType().toString().equals("WidgetSprites")
                    && field.fragments().stream().anyMatch(fragment ->
                    fragment instanceof VariableDeclarationFragment declaration
                            && declaration.getName().getIdentifier().equals("SPRITES"))) {
                fields.add(field);
            }
        }
        if (fields.size() != 1) {
            blockers.add("StyledEditBox.WidgetSprites must be declared by exactly one SPRITES field.");
            return;
        }

        FieldDeclaration sourceField = fields.getFirst();
        VariableDeclarationFragment fragment = null;
        for (Object value : sourceField.fragments()) {
            if (value instanceof VariableDeclarationFragment declaration
                    && declaration.getName().getIdentifier().equals("SPRITES")) {
                fragment = declaration;
                break;
            }
        }
        if (fragment == null) {
            blockers.add("StyledEditBox SPRITES field has no declaration fragment.");
            return;
        }
        if (!(fragment.getInitializer() instanceof ClassInstanceCreation creation)
                || !creation.getType().toString().equals("WidgetSprites")
                || creation.arguments().size() != 2
                || !isDefaultWidgetTexture(creation.arguments().get(0), "widget/text_field")
                || !isDefaultWidgetTexture(creation.arguments().get(1), "widget/text_field_highlighted")) {
            blockers.add("StyledEditBox SPRITES initializer is not the verified two-texture unfocused/focused WidgetSprites constructor.");
            return;
        }

        List<MethodInvocation> lookups = new ArrayList<>();
        int[] spriteReferences = {0};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals("SPRITES")) {
                    spriteReferences[0]++;
                }
                return true;
            }

            @Override
            public boolean visit(MethodInvocation node) {
                if (node.getExpression() instanceof SimpleName receiver
                        && receiver.getIdentifier().equals("SPRITES")
                        && node.getName().getIdentifier().equals("get")) {
                    lookups.add(node);
                }
                return true;
            }
        });
        if (lookups.size() != 1 || spriteReferences[0] != 2) {
            blockers.add("StyledEditBox SPRITES must have one declaration and one get(active, focused) use only.");
            return;
        }

        MethodInvocation lookup = lookups.getFirst();
        if (lookup.arguments().size() != 2
                || !isThisBooleanGetter(lookup.arguments().get(0), "isActive")
                || !isThisBooleanGetter(lookup.arguments().get(1), "isFocused")) {
            blockers.add("StyledEditBox SPRITES lookup must use this.isActive() and this.isFocused().");
            return;
        }

        AST ast = unit.getAST();
        ListRewrite bodyDeclarations = rewrite.getListRewrite(owner, TypeDeclaration.BODY_DECLARATIONS_PROPERTY);
        bodyDeclarations.remove(sourceField, null);
        bodyDeclarations.insertLast(resourceField(ast, sourceField, "SPRITE_UNFOCUSED", "widget/text_field"), null);
        bodyDeclarations.insertLast(resourceField(ast, sourceField, "SPRITE_FOCUSED", "widget/text_field_highlighted"), null);

        ConditionalExpression spriteSelection = ast.newConditionalExpression();
        spriteSelection.setExpression((org.eclipse.jdt.core.dom.Expression)
                ASTNode.copySubtree(ast, (ASTNode) lookup.arguments().get(1)));
        spriteSelection.setThenExpression(ast.newSimpleName("SPRITE_FOCUSED"));
        spriteSelection.setElseExpression(ast.newSimpleName("SPRITE_UNFOCUSED"));
        rewrite.replace(lookup, spriteSelection, null);
        removeImport(unit, rewrite, WIDGET_SPRITES);
        ensureImport(unit, rewrite, RESOURCE_LOCATION);

        applied.add(ID + ": two-texture focused/unfocused WidgetSprites converted to explicit ResourceLocation selection");
    }

    private static FieldDeclaration resourceField(
            AST ast,
            FieldDeclaration source,
            String fieldName,
            String texturePath
    ) {
        VariableDeclarationFragment fragment = ast.newVariableDeclarationFragment();
        fragment.setName(ast.newSimpleName(fieldName));
        ClassInstanceCreation initializer = ast.newClassInstanceCreation();
        initializer.setType(ast.newSimpleType(ast.newSimpleName("ResourceLocation")));
        org.eclipse.jdt.core.dom.StringLiteral namespace = ast.newStringLiteral();
        namespace.setLiteralValue("minecraft");
        org.eclipse.jdt.core.dom.StringLiteral path = ast.newStringLiteral();
        path.setLiteralValue(texturePath);
        initializer.arguments().add(namespace);
        initializer.arguments().add(path);
        fragment.setInitializer(initializer);
        FieldDeclaration field = ast.newFieldDeclaration(fragment);
        field.setType(ast.newSimpleType(ast.newSimpleName("ResourceLocation")));
        for (Object modifier : source.modifiers()) {
            if (modifier instanceof Modifier) {
                field.modifiers().add(ASTNode.copySubtree(ast, (ASTNode) modifier));
            }
        }
        return field;
    }

    private static boolean isDefaultWidgetTexture(Object expression, String texturePath) {
        if (!(expression instanceof MethodInvocation invocation)
                || !invocation.getName().getIdentifier().equals("withDefaultNamespace")
                || invocation.arguments().size() != 1
                || !(invocation.getExpression() instanceof SimpleName receiver)
                || !receiver.getIdentifier().equals("ResourceLocation")) {
            return false;
        }
        return invocation.arguments().get(0) instanceof org.eclipse.jdt.core.dom.StringLiteral literal
                && literal.getLiteralValue().equals(texturePath);
    }

    private static boolean isThisBooleanGetter(Object expression, String getter) {
        return expression instanceof MethodInvocation invocation
                && invocation.getName().getIdentifier().equals(getter)
                && invocation.arguments().isEmpty()
                && invocation.getExpression() instanceof org.eclipse.jdt.core.dom.ThisExpression;
    }

    private static void adaptUnusedDeltaTracker(
            CompilationUnit unit,
            ASTRewrite rewrite,
            List<String> applied,
            List<String> blockers
    ) {
        List<TypeDeclaration> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (node.getName().getIdentifier().equals("STBetaGui")) {
                    owners.add(node);
                }
                return true;
            }
        });
        if (owners.size() != 1) {
            blockers.add("DeltaTracker import is only supported in the single STBetaGui render helper.");
            return;
        }

        List<MethodDeclaration> methods = new ArrayList<>();
        for (MethodDeclaration method : owners.getFirst().getMethods()) {
            if (method.getName().getIdentifier().equals("render")) {
                methods.add(method);
            }
        }
        if (methods.size() != 1) {
            blockers.add("STBetaGui must contain exactly one render method for the unused DeltaTracker parameter adapter.");
            return;
        }

        MethodDeclaration method = methods.getFirst();
        if (method.getBody() == null || method.parameters().size() != 4
                || !method.getReturnType2().toString().equals("void")
                || !method.modifiers().stream().anyMatch(value ->
                value instanceof Modifier modifier && modifier.isStatic())) {
            blockers.add("STBetaGui.render must be a static four-parameter method with a body.");
            return;
        }
        Object last = method.parameters().get(3);
        if (!(last instanceof SingleVariableDeclaration parameter)
                || !parameter.getType().toString().equals("DeltaTracker")) {
            blockers.add("STBetaGui.render final parameter must be DeltaTracker.");
            return;
        }

        String parameterName = parameter.getName().getIdentifier();
        int[] references = {0};
        method.getBody().accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (node.getIdentifier().equals(parameterName)) {
                    references[0]++;
                }
                return true;
            }
        });
        if (references[0] != 0) {
            blockers.add("STBetaGui.render DeltaTracker parameter is used and cannot be replaced by a legacy partial-tick float.");
            return;
        }

        rewrite.set(parameter, SingleVariableDeclaration.TYPE_PROPERTY,
                unit.getAST().newPrimitiveType(org.eclipse.jdt.core.dom.PrimitiveType.FLOAT), null);
        removeImport(unit, rewrite, DELTA_TRACKER);
        applied.add("MC1211_FORGE1201_UNUSED_DELTA_TRACKER: STBetaGui.render unused DeltaTracker parameter converted to target float partialTick");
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

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        if (hasImport(unit, name)) return;
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                rewrite.remove(declaration, null);
                return;
            }
        }
    }
}
