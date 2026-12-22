package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.AbstractTypeDeclaration;
import org.eclipse.jdt.core.dom.RecordDeclaration;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class UnusedStreamCodecRule {
    private static final String ID = "MC1211_FORGE1201_UNUSED_STREAM_CODEC";
    private static final Map<String, String> TARGET_PACKAGES = Map.of(
            "NoteChannelInstrument", "net.hecco.subterrous.definition.data.note_channel_instrument",
            "CladdingMaterialResourceProvider", "net.hecco.subterrous.definition.client.cladding"
    );
    private static final Set<String> NETWORK_CODEC_IMPORTS = Set.of(
            "net.minecraft.network.RegistryFriendlyByteBuf",
            "net.minecraft.network.codec.ByteBufCodecs",
            "net.minecraft.network.codec.StreamCodec"
    );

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

        String packageName = unit.getPackage() == null
                ? ""
                : unit.getPackage().getName().getFullyQualifiedName();
        List<String> applied = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();

        for (Map.Entry<String, String> target : TARGET_PACKAGES.entrySet()) {
            if (!target.getValue().equals(packageName)) {
                continue;
            }

            List<AbstractTypeDeclaration> owners = new ArrayList<>();
            unit.accept(new ASTVisitor() {
                @Override
                public boolean visit(TypeDeclaration node) {
                    if (node.getName().getIdentifier().equals(target.getKey())) {
                        owners.add(node);
                    }
                    return true;
                }

                @Override
                public boolean visit(RecordDeclaration node) {
                    if (node.getName().getIdentifier().equals(target.getKey())) {
                        owners.add(node);
                    }
                    return true;
                }
            });
            if (owners.isEmpty()) {
                continue;
            }
            if (owners.size() != 1) {
                unresolved.add(ID + ": " + target.getKey()
                        + " has multiple type declarations; the unused stream codec was not removed.");
                continue;
            }

            List<FieldDeclaration> fields = new ArrayList<>();
            for (Object value : owners.getFirst().bodyDeclarations()) {
                if (!(value instanceof FieldDeclaration field)) {
                    continue;
                }
                boolean ownsStreamCodec = field.fragments().stream().anyMatch(fragment ->
                        ((org.eclipse.jdt.core.dom.VariableDeclarationFragment) fragment)
                                .getName().getIdentifier().equals("STREAM_CODEC"));
                if (ownsStreamCodec && field.getType().toString().contains("StreamCodec")) {
                    fields.add(field);
                }
            }
            if (fields.isEmpty()) {
                continue;
            }
            if (fields.size() != 1) {
                unresolved.add(ID + ": " + target.getKey()
                        + " has multiple STREAM_CODEC declarations; none were removed.");
                continue;
            }

            FieldDeclaration field = fields.getFirst();
            boolean[] hasExternalUse = {false};
            unit.accept(new ASTVisitor() {
                @Override
                public boolean visit(SimpleName node) {
                    if (!node.getIdentifier().equals("STREAM_CODEC") || isInsideImport(node)) {
                        return true;
                    }
                    for (ASTNode current = node; current != null; current = current.getParent()) {
                        if (current == field) {
                            return true;
                        }
                    }
                    hasExternalUse[0] = true;
                    return false;
                }
            });
            if (hasExternalUse[0]) {
                unresolved.add(ID + ": " + target.getKey()
                        + ".STREAM_CODEC is referenced elsewhere in the compilation unit; the field was preserved.");
                continue;
            }

            rewrite.remove(field, null);
            removeUnusedImports(unit, rewrite, field);
            applied.add(ID + " " + target.getKey()
                    + ": removed the unused registry-aware STREAM_CODEC field; JSON Codec remains unchanged");
        }

        return new Result(applied, unresolved);
    }

    private static void removeUnusedImports(
            CompilationUnit unit,
            ASTRewrite rewrite,
            FieldDeclaration removedField
    ) {
        for (String importName : NETWORK_CODEC_IMPORTS) {
            String simpleName = importName.substring(importName.lastIndexOf('.') + 1);
            boolean[] usedOutsideRemovedField = {false};
            unit.accept(new ASTVisitor() {
                @Override
                public boolean visit(SimpleName node) {
                    if (!node.getIdentifier().equals(simpleName) || isInsideImport(node)) {
                        return true;
                    }
                    for (ASTNode current = node; current != null; current = current.getParent()) {
                        if (current == removedField) {
                            return true;
                        }
                    }
                    usedOutsideRemovedField[0] = true;
                    return false;
                }
            });
            if (usedOutsideRemovedField[0]) {
                continue;
            }

            ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
            for (Object value : unit.imports()) {
                ImportDeclaration declaration = (ImportDeclaration) value;
                if (!declaration.isStatic() && !declaration.isOnDemand()
                        && declaration.getName().getFullyQualifiedName().equals(importName)) {
                    imports.remove(declaration, null);
                }
            }
        }
    }

    private static boolean isInsideImport(ASTNode node) {
        for (ASTNode current = node; current != null; current = current.getParent()) {
            if (current instanceof ImportDeclaration) {
                return true;
            }
        }
        return false;
    }
}
