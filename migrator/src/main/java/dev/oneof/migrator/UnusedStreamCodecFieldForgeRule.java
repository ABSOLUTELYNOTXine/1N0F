package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.ASTVisitor;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.RecordDeclaration;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.SimpleName;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class UnusedStreamCodecFieldForgeRule {
    private static final Set<String> VERIFIED_OWNERS = Set.of(
            "NoteChannelInstrument",
            "CladdingMaterialResourceProvider"
    );
    private static final Set<String> STREAM_CODEC_IMPORTS = Set.of(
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

        List<Owner> owners = new ArrayList<>();
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration node) {
                if (VERIFIED_OWNERS.contains(node.getName().getIdentifier())) {
                    owners.add(new Owner(node.getName().getIdentifier(), node.bodyDeclarations()));
                }
                return true;
            }

            @Override
            public boolean visit(RecordDeclaration node) {
                if (VERIFIED_OWNERS.contains(node.getName().getIdentifier())) {
                    owners.add(new Owner(node.getName().getIdentifier(), node.bodyDeclarations()));
                }
                return true;
            }
        });
        if (owners.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (owners.size() != 1) {
            return blocked("the source file contains multiple verified owner declarations");
        }

        Owner owner = owners.getFirst();
        List<FieldDeclaration> codecFields = new ArrayList<>();
        for (Object value : owner.bodyDeclarations()) {
            if (!(value instanceof FieldDeclaration field)
                    || !field.getType().toString().contains("StreamCodec")) {
                continue;
            }
            for (Object fragmentValue : field.fragments()) {
                VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                if (fragment.getName().getIdentifier().equals("STREAM_CODEC")) {
                    codecFields.add(field);
                }
            }
        }
        if (codecFields.isEmpty()) {
            return new Result(List.of(), List.of());
        }
        if (codecFields.size() != 1) {
            return blocked("the owner contains multiple STREAM_CODEC field declarations");
        }

        FieldDeclaration field = codecFields.getFirst();
        boolean[] externalReference = {false};
        unit.accept(new ASTVisitor() {
            @Override
            public boolean visit(SimpleName node) {
                if (!node.getIdentifier().equals("STREAM_CODEC")) {
                    return true;
                }
                for (ASTNode current = node; current != null; current = current.getParent()) {
                    if (current == field) {
                        return true;
                    }
                }
                externalReference[0] = true;
                return false;
            }
        });
        if (externalReference[0]) {
            return blocked("STREAM_CODEC is referenced outside its declaration in the source file");
        }

        rewrite.remove(field, null);
        removeUnusedImports(unit, rewrite);

        return new Result(
                List.of("MC1211_FORGE1201_UNUSED_STREAM_CODEC at line "
                        + unit.getLineNumber(field.getStartPosition())
                        + ": removed unused " + owner.name()
                        + ".STREAM_CODEC while preserving the Mojang persistent Codec"),
                List.of()
        );
    }

    private record Owner(String name, List<?> bodyDeclarations) {
    }

    private static void removeUnusedImports(CompilationUnit unit, ASTRewrite rewrite) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && STREAM_CODEC_IMPORTS.contains(declaration.getName().getFullyQualifiedName())) {
                imports.remove(declaration, null);
            }
        }
    }

    private static Result blocked(String reason) {
        return new Result(List.of(), List.of(
                "Unused StreamCodec compatibility needs manual review: " + reason));
    }
}
