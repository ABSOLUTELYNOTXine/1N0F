package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.ASTNode;
import org.eclipse.jdt.core.dom.BodyDeclaration;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FieldDeclaration;
import org.eclipse.jdt.core.dom.ImportDeclaration;
import org.eclipse.jdt.core.dom.RecordDeclaration;
import org.eclipse.jdt.core.dom.TypeDeclaration;
import org.eclipse.jdt.core.dom.VariableDeclarationFragment;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;
import org.eclipse.jdt.core.dom.rewrite.ListRewrite;
import org.eclipse.jdt.core.JavaCore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class NetworkPayloadForgeRule {
    private static final Map<String, PayloadAdapter> ADAPTERS = Map.ofEntries(
            Map.entry("MiasmerDancePayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeUUID(this.miasmer());
                        STNetwork.writeCodec(buf, GlobalPos.CODEC, this.jukeboxPos());
                    }
                    public static MiasmerDancePayload decode(FriendlyByteBuf buf) {
                        return new MiasmerDancePayload(buf.readUUID(),
                                STNetwork.readCodec(buf, GlobalPos.CODEC));
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_MIASMER_DANCE")),
            Map.entry("BulwarkBashPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeItem(this.stack());
                        STNetwork.writeHand(buf, this.hand());
                    }
                    public static BulwarkBashPayload decode(FriendlyByteBuf buf) {
                        return new BulwarkBashPayload(buf.readItem(), STNetwork.readHand(buf));
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_BULWARK_BASH")),
            Map.entry("PingInventoryNodesPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeItem(this.ledger());
                        buf.writeVarInt(this.stack().size());
                        for (ItemStack item : this.stack()) {
                            buf.writeItem(item);
                        }
                        STNetwork.writeOptionalGlobalPos(buf, this.lecternPos());
                        buf.writeBoolean(this.cancelling());
                    }
                    public static PingInventoryNodesPayload decode(FriendlyByteBuf buf) {
                        ItemStack ledger = buf.readItem();
                        int size = STNetwork.readBoundedCount(buf, 4096);
                        java.util.List<ItemStack> stacks = new java.util.ArrayList<>(size);
                        for (int i = 0; i < size; i++) {
                            stacks.add(buf.readItem());
                        }
                        return new PingInventoryNodesPayload(ledger, stacks,
                                STNetwork.readOptionalGlobalPos(buf), buf.readBoolean());
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_PING_INVENTORY_NODES")),
            Map.entry("RequestLedgerRefreshPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeItem(this.ledger());
                        STNetwork.writeOptionalGlobalPos(buf, this.lecternPos());
                    }
                    public static RequestLedgerRefreshPayload decode(FriendlyByteBuf buf) {
                        return new RequestLedgerRefreshPayload(buf.readItem(),
                                STNetwork.readOptionalGlobalPos(buf));
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_REQUEST_LEDGER_REFRESH")),
            Map.entry("StartMiningEntityPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeVarInt(this.entityId());
                    }
                    public static StartMiningEntityPayload decode(FriendlyByteBuf buf) {
                        return new StartMiningEntityPayload(buf.readVarInt());
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_START_MINING_ENTITY")),
            Map.entry("StopMiningEntityPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                    }
                    public static StopMiningEntityPayload decode(FriendlyByteBuf buf) {
                        return new StopMiningEntityPayload();
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_STOP_MINING_ENTITY")),
            Map.entry("BulwarkBashReturnPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeUtf(this.playerUUID());
                        STNetwork.writeHand(buf, this.hand());
                        buf.writeVarInt(this.targets().size());
                        for (Integer target : this.targets()) {
                            buf.writeVarInt(target);
                        }
                    }
                    public static BulwarkBashReturnPayload decode(FriendlyByteBuf buf) {
                        String playerUUID = buf.readUtf();
                        net.minecraft.world.InteractionHand hand = STNetwork.readHand(buf);
                        int size = STNetwork.readBoundedCount(buf, 4096);
                        java.util.List<Integer> targets = new java.util.ArrayList<>(size);
                        for (int i = 0; i < size; i++) {
                            targets.add(buf.readVarInt());
                        }
                        return new BulwarkBashReturnPayload(playerUUID, hand, targets);
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_BULWARK_BASH_RETURN")),
            Map.entry("EntityMiningStatePayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeVarInt(this.playerId());
                        buf.writeVarInt(this.entityId());
                        buf.writeVarInt(this.state());
                    }
                    public static EntityMiningStatePayload decode(FriendlyByteBuf buf) {
                        return new EntityMiningStatePayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_ENTITY_MINING_STATE")),
            Map.entry("OpenLedgerDataPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeItem(this.ledger());
                        buf.writeVarInt(this.stacks().size());
                        for (oshi.util.tuples.Pair<ItemStack, Integer> item : this.stacks()) {
                            buf.writeItem(item.getA());
                            buf.writeVarInt(item.getB());
                        }
                        buf.writeVarInt(this.containers().size());
                        for (Block block : this.containers()) {
                            STNetwork.writeCodec(buf, BlockState.CODEC, block.defaultBlockState());
                        }
                        STNetwork.writeOptionalGlobalPos(buf, this.lecternPos());
                    }
                    public static OpenLedgerDataPayload decode(FriendlyByteBuf buf) {
                        ItemStack ledger = buf.readItem();
                        int size = STNetwork.readBoundedCount(buf, 4096);
                        java.util.List<oshi.util.tuples.Pair<ItemStack, Integer>> stacks = new java.util.ArrayList<>(size);
                        for (int i = 0; i < size; i++) {
                            stacks.add(new oshi.util.tuples.Pair<>(buf.readItem(), buf.readVarInt()));
                        }
                        int blockCount = STNetwork.readBoundedCount(buf, 4096);
                        java.util.List<Block> blocks = new java.util.ArrayList<>(blockCount);
                        for (int i = 0; i < blockCount; i++) {
                            blocks.add(STNetwork.readCodec(buf, BlockState.CODEC).getBlock());
                        }
                        return new OpenLedgerDataPayload(ledger, stacks, blocks,
                                STNetwork.readOptionalGlobalPos(buf));
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_OPEN_LEDGER_DATA")),
            Map.entry("CladdingMaterialsSyncPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        buf.writeVarInt(this.materials().size());
                        for (java.util.Map.Entry<ResourceLocation, CladdingMaterial> entry : this.materials().entrySet()) {
                            STNetwork.writeCodec(buf, ResourceLocation.CODEC, entry.getKey());
                            STNetwork.writeCodec(buf, CladdingMaterial.CODEC, entry.getValue());
                        }
                    }
                    public static CladdingMaterialsSyncPayload decode(FriendlyByteBuf buf) {
                        int size = STNetwork.readBoundedCount(buf, 4096);
                        java.util.Map<ResourceLocation, CladdingMaterial> materials = new java.util.HashMap<>(size);
                        for (int i = 0; i < size; i++) {
                            ResourceLocation id = STNetwork.readCodec(buf, ResourceLocation.CODEC);
                            CladdingMaterial material = STNetwork.readCodec(buf, CladdingMaterial.CODEC);
                            materials.put(id, material);
                        }
                        return new CladdingMaterialsSyncPayload(materials);
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_CLADDING_MATERIALS_SYNC")),
            Map.entry("NoteChannelInstrumentsSyncPayload", new PayloadAdapter(
                    """
                    public void encode(FriendlyByteBuf buf) {
                        STNetwork.writeInstrumentMap(buf, this.instruments());
                        STNetwork.writeInstrumentMap(buf, this.tagInstruments());
                    }
                    public static NoteChannelInstrumentsSyncPayload decode(FriendlyByteBuf buf) {
                        return new NoteChannelInstrumentsSyncPayload(
                                STNetwork.readInstrumentMap(buf), STNetwork.readInstrumentMap(buf));
                    }
                    """,
                    "MC1211_FORGE1201_SIMPLE_CHANNEL_NOTE_CHANNEL_INSTRUMENTS_SYNC"))
    );

    Result apply(CompilationUnit unit, ASTRewrite rewrite, MigrationProfile profile, String relativePath) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || relativePath == null || !relativePath.contains("/definition/networking/")) {
            return new Result(List.of(), List.of(), false);
        }

        List<RecordDeclaration> records = new ArrayList<>();
        unit.accept(new org.eclipse.jdt.core.dom.ASTVisitor() {
            @Override
            public boolean visit(RecordDeclaration node) {
                if (ADAPTERS.containsKey(node.getName().getIdentifier())) {
                    records.add(node);
                }
                return true;
            }
        });
        if (records.isEmpty()) {
            return new Result(List.of(), List.of(), false);
        }
        if (records.size() != 1) {
            return new Result(List.of(), List.of("A networking source file contains multiple recognized payload records."), false);
        }

        RecordDeclaration record = records.getFirst();
        PayloadAdapter adapter = ADAPTERS.get(record.getName().getIdentifier());
        AST ast = unit.getAST();

        RecordDeclaration migratedRecord = (RecordDeclaration) ASTNode.copySubtree(ast, record);
        for (Object value : new ArrayList<>(migratedRecord.superInterfaceTypes())) {
            if (value.toString().equals("CustomPacketPayload")) {
                migratedRecord.superInterfaceTypes().remove(value);
            }
        }

        for (Object value : new ArrayList<>(migratedRecord.bodyDeclarations())) {
            if (value instanceof FieldDeclaration field) {
                boolean payloadField = false;
                for (Object fragmentValue : field.fragments()) {
                    VariableDeclarationFragment fragment = (VariableDeclarationFragment) fragmentValue;
                    String fieldName = fragment.getName().getIdentifier();
                    if (fieldName.equals("ID") || fieldName.equals("CODEC")) {
                        payloadField = true;
                        break;
                    }
                }
                if (payloadField) {
                    migratedRecord.bodyDeclarations().remove(field);
                }
            } else if (value instanceof org.eclipse.jdt.core.dom.MethodDeclaration method
                    && Set.of("type", "encode", "decode").contains(method.getName().getIdentifier())) {
                migratedRecord.bodyDeclarations().remove(method);
            }
        }

        List<org.eclipse.jdt.core.dom.MethodDeclaration> methods = parseMethods(adapter.methods());
        for (org.eclipse.jdt.core.dom.MethodDeclaration method : methods) {
            org.eclipse.jdt.core.dom.MethodDeclaration copy =
                    (org.eclipse.jdt.core.dom.MethodDeclaration) ASTNode.copySubtree(ast, method);
            migratedRecord.bodyDeclarations().add(copy);
        }
        migratedRecord.accept(new org.eclipse.jdt.core.dom.ASTVisitor() {
            @Override
            public void preVisit(ASTNode node) {
                node.setSourceRange(-1, 0);
            }
        });
        rewrite.replace(record, migratedRecord, null);

        removeImport(unit, rewrite, "net.minecraft.network.RegistryFriendlyByteBuf");
        removeImport(unit, rewrite, "net.minecraft.network.codec.StreamCodec");
        removeImport(unit, rewrite, "net.minecraft.network.codec.ByteBufCodecs");
        removeImport(unit, rewrite, "net.minecraft.network.protocol.common.custom.CustomPacketPayload");
        removeImport(unit, rewrite, "net.minecraft.core.UUIDUtil");
        removeImport(unit, rewrite, "com.mojang.serialization.Codec");
        ensureImport(unit, rewrite, "net.minecraft.network.FriendlyByteBuf");
        ensureImport(unit, rewrite, "net.hecco.subterrous.network.STNetwork");
        ensureImport(unit, rewrite, "net.minecraft.world.item.ItemStack");
        if (record.getName().getIdentifier().equals("OpenLedgerDataPayload")) {
            ensureImport(unit, rewrite, "net.minecraft.world.level.block.Block");
            ensureImport(unit, rewrite, "net.minecraft.world.level.block.state.BlockState");
        }
        if (record.getName().getIdentifier().equals("CladdingMaterialsSyncPayload")
                || record.getName().getIdentifier().equals("NoteChannelInstrumentsSyncPayload")) {
            ensureImport(unit, rewrite, "net.minecraft.resources.ResourceLocation");
        }

        return new Result(List.of(adapter.mappingPrefix() + ": replaced NeoForge StreamCodec/CustomPacketPayload with Forge FriendlyByteBuf encoder and decoder"), List.of(), true);
    }

    private static List<org.eclipse.jdt.core.dom.MethodDeclaration> parseMethods(String methodsSource) {
        String source = "class GeneratedPayloadMethods {\n" + methodsSource + "\n}";
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setSource(source.toCharArray());
        Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions("21", options);
        parser.setCompilerOptions(options);
        CompilationUnit unit = (CompilationUnit) parser.createAST(null);
        TypeDeclaration owner = (TypeDeclaration) unit.types().get(0);
        return owner.bodyDeclarations().stream()
                .filter(org.eclipse.jdt.core.dom.MethodDeclaration.class::isInstance)
                .map(org.eclipse.jdt.core.dom.MethodDeclaration.class::cast)
                .toList();
    }

    private static void ensureImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) return;
        }
        ImportDeclaration declaration = unit.getAST().newImportDeclaration();
        declaration.setName(unit.getAST().newName(name));
        rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY).insertLast(declaration, null);
    }

    private static void removeImport(CompilationUnit unit, ASTRewrite rewrite, String name) {
        ListRewrite imports = rewrite.getListRewrite(unit, CompilationUnit.IMPORTS_PROPERTY);
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            if (!declaration.isStatic() && !declaration.isOnDemand()
                    && declaration.getName().getFullyQualifiedName().equals(name)) {
                imports.remove(declaration, null);
            }
        }
    }

    private record PayloadAdapter(String methods, String mappingPrefix) {
    }

    record Result(List<String> appliedMappings, List<String> unresolvedApis, boolean generatedSupportRequired) {
        Result {
            appliedMappings = List.copyOf(appliedMappings);
            unresolvedApis = List.copyOf(unresolvedApis);
        }
    }
}
