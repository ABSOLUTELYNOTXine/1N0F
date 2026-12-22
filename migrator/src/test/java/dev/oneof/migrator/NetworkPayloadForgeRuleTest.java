package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkPayloadForgeRuleTest {
    @Test
    void convertsMiasmerDancePayloadToFriendlyByteBufSerialization() {
        String source = """
                package net.hecco.subterrous.definition.networking.c2s;

                import net.hecco.subterrous.registry.misc.STMessages;
                import net.minecraft.core.GlobalPos;
                import net.minecraft.core.UUIDUtil;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.StreamCodec;
                import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
                import java.util.UUID;

                public record MiasmerDancePayload(UUID miasmer, GlobalPos jukeboxPos) implements CustomPacketPayload {
                    public static final Type<MiasmerDancePayload> ID = new Type<>(STMessages.MIASMER_DANCE);
                    public static final StreamCodec<RegistryFriendlyByteBuf, MiasmerDancePayload> CODEC =
                            StreamCodec.ofMember(MiasmerDancePayload::encode, MiasmerDancePayload::decode);
                    private static void encode(MiasmerDancePayload payload, RegistryFriendlyByteBuf buf) {
                        buf.writeJsonWithCodec(UUIDUtil.CODEC, payload.miasmer);
                        buf.writeJsonWithCodec(GlobalPos.CODEC, payload.jukeboxPos);
                    }
                    private static MiasmerDancePayload decode(RegistryFriendlyByteBuf buf) {
                        return new MiasmerDancePayload(buf.readJsonWithCodec(UUIDUtil.CODEC),
                                buf.readJsonWithCodec(GlobalPos.CODEC));
                    }
                    public Type<? extends CustomPacketPayload> type() { return ID; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile(),
                "common/src/main/java/net/hecco/subterrous/definition/networking/c2s/MiasmerDancePayload.java",
                DataComponentProjectLinkRule.Analysis.empty());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.source().contains("void encode(FriendlyByteBuf buf)"), result.source());
        assertTrue(result.source().contains("STNetwork.writeCodec(buf, GlobalPos.CODEC, this.jukeboxPos())"), result.source());
        assertTrue(result.source().contains("MiasmerDancePayload decode(FriendlyByteBuf buf)"), result.source());
        assertTrue(result.source().contains("buf.writeUUID(this.miasmer())"), result.source());
        assertFalse(result.source().contains("CustomPacketPayload"), result.source());
        assertFalse(result.source().contains("StreamCodec"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(NetworkForgeSupport.MAPPING_PREFIX)));
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
    }

    @Test
    void appliesPingPayloadRewriteInIsolation() throws Exception {
        String source = """
                package net.hecco.subterrous.definition.networking.c2s;
                import net.hecco.subterrous.registry.misc.STMessages;
                import net.minecraft.core.GlobalPos;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.network.codec.StreamCodec;
                import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
                import net.minecraft.world.item.ItemStack;
                import java.util.List;
                import java.util.Optional;

                public record PingInventoryNodesPayload(ItemStack ledger, List<ItemStack> stack,
                        Optional<GlobalPos> lecternPos, boolean cancelling) implements CustomPacketPayload {
                    public static final Type<PingInventoryNodesPayload> ID =
                            new Type<>(STMessages.PING_INVENTORY_NODES);
                    public static final StreamCodec<RegistryFriendlyByteBuf, PingInventoryNodesPayload> CODEC =
                            StreamCodec.composite(
                                    ItemStack.STREAM_CODEC, PingInventoryNodesPayload::ledger,
                                    ItemStack.OPTIONAL_LIST_STREAM_CODEC, PingInventoryNodesPayload::stack,
                                    ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), PingInventoryNodesPayload::lecternPos,
                                    ByteBufCodecs.BOOL, PingInventoryNodesPayload::cancelling,
                                    PingInventoryNodesPayload::new);
                    public Type<? extends CustomPacketPayload> type() { return ID; }
                }
                """;
        var options = org.eclipse.jdt.core.JavaCore.getOptions();
        org.eclipse.jdt.core.JavaCore.setComplianceOptions("21", options);
        var parser = org.eclipse.jdt.core.dom.ASTParser.newParser(org.eclipse.jdt.core.dom.AST.getJLSLatest());
        parser.setKind(org.eclipse.jdt.core.dom.ASTParser.K_COMPILATION_UNIT);
        parser.setSource(source.toCharArray());
        parser.setCompilerOptions(options);
        var unit = (org.eclipse.jdt.core.dom.CompilationUnit) parser.createAST(null);
        var rewrite = org.eclipse.jdt.core.dom.rewrite.ASTRewrite.create(unit.getAST());

        var transformed = new NetworkPayloadForgeRule().apply(
                unit, rewrite, profile(),
                "common/src/main/java/net/hecco/subterrous/definition/networking/c2s/PingInventoryNodesPayload.java");
        assertTrue(transformed.unresolvedApis().isEmpty(), transformed.unresolvedApis().toString());

        var record = (org.eclipse.jdt.core.dom.RecordDeclaration) unit.types().get(0);
        var rangeDescriptions = new java.util.ArrayList<String>();
        for (Object value : record.superInterfaceTypes()) {
            var node = (org.eclipse.jdt.core.dom.ASTNode) value;
            rangeDescriptions.add("interface " + value + " @" + node.getStartPosition()
                    + "+" + node.getLength());
        }
        for (Object value : record.bodyDeclarations()) {
            var node = (org.eclipse.jdt.core.dom.ASTNode) value;
            rangeDescriptions.add(node.getClass().getSimpleName() + " @" + node.getStartPosition()
                    + "+" + node.getLength());
        }
        String ranges = String.join(", ", rangeDescriptions);
        var document = new org.eclipse.jface.text.Document(source);
        try {
            var edits = rewrite.rewriteAST(document, options);
            edits.apply(document);
        } catch (RuntimeException exception) {
            throw new AssertionError("Ping record source ranges: " + ranges, exception);
        }
        assertTrue(document.get().contains("void encode(FriendlyByteBuf buf)"), document.get());
        assertTrue(document.get().contains("PingInventoryNodesPayload decode(FriendlyByteBuf buf)"), document.get());
    }

    @Test
    void convertsPingInventoryNodesPayloadWithoutOverlappingAstEdits() {
        String source = """
                package net.hecco.subterrous.definition.networking.c2s;

                import net.hecco.subterrous.registry.misc.STMessages;
                import net.minecraft.core.GlobalPos;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.ByteBufCodecs;
                import net.minecraft.network.codec.StreamCodec;
                import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
                import net.minecraft.world.item.ItemStack;
                import java.util.List;
                import java.util.Optional;

                public record PingInventoryNodesPayload(ItemStack ledger, List<ItemStack> stack,
                        Optional<GlobalPos> lecternPos, boolean cancelling) implements CustomPacketPayload {
                    public static final Type<PingInventoryNodesPayload> ID =
                            new Type<>(STMessages.PING_INVENTORY_NODES);
                    public static final StreamCodec<RegistryFriendlyByteBuf, PingInventoryNodesPayload> CODEC =
                            StreamCodec.composite(
                                    ItemStack.STREAM_CODEC, PingInventoryNodesPayload::ledger,
                                    ItemStack.OPTIONAL_LIST_STREAM_CODEC, PingInventoryNodesPayload::stack,
                                    ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), PingInventoryNodesPayload::lecternPos,
                                    ByteBufCodecs.BOOL, PingInventoryNodesPayload::cancelling,
                                    PingInventoryNodesPayload::new
                            );
                    public Type<? extends CustomPacketPayload> type() { return ID; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile(),
                "common/src/main/java/net/hecco/subterrous/definition/networking/c2s/PingInventoryNodesPayload.java",
                DataComponentProjectLinkRule.Analysis.empty());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors() + "\\n" + result.source());
        assertTrue(result.source().contains("void encode(FriendlyByteBuf buf)"), result.source());
        assertTrue(result.source().contains("buf.writeVarInt(this.stack().size())"), result.source());
        assertTrue(result.source().contains("STNetwork.writeOptionalGlobalPos(buf, this.lecternPos())"), result.source());
        assertTrue(result.source().contains("buf.writeBoolean(this.cancelling())"), result.source());
        assertTrue(result.source().contains("PingInventoryNodesPayload decode(FriendlyByteBuf buf)"), result.source());
        assertTrue(result.source().contains("new PingInventoryNodesPayload(ledger, stacks"), result.source());
        assertFalse(result.source().contains("StreamCodec"), result.source());
        assertFalse(result.source().contains("CustomPacketPayload"), result.source());
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
        assertTrue(result.unresolvedImports().isEmpty(), result.unresolvedImports().toString());
    }

    @Test
    void convertsCollectionAndRegistryBackedSyncPayloadsWithoutDroppingTheirFields() {
        String source = """
                package net.hecco.subterrous.definition.networking.definition_sync;

                import net.hecco.subterrous.definition.data.cladding_material.CladdingMaterial;
                import net.hecco.subterrous.registry.misc.STMessages;
                import net.minecraft.network.RegistryFriendlyByteBuf;
                import net.minecraft.network.codec.StreamCodec;
                import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
                import net.minecraft.resources.ResourceLocation;
                import java.util.HashMap;
                import java.util.Map;

                public record CladdingMaterialsSyncPayload(Map<ResourceLocation, CladdingMaterial> materials)
                        implements CustomPacketPayload {
                    public static final CustomPacketPayload.Type<CladdingMaterialsSyncPayload> ID =
                            new CustomPacketPayload.Type<>(STMessages.CLADDING_MATERIALS_SYNC);
                    public static final StreamCodec<RegistryFriendlyByteBuf, CladdingMaterialsSyncPayload> CODEC =
                            StreamCodec.ofMember(CladdingMaterialsSyncPayload::encode, CladdingMaterialsSyncPayload::decode);
                    private static void encode(CladdingMaterialsSyncPayload payload, RegistryFriendlyByteBuf buf) {
                        buf.writeVarInt(payload.materials.size());
                    }
                    private static CladdingMaterialsSyncPayload decode(RegistryFriendlyByteBuf buf) {
                        return new CladdingMaterialsSyncPayload(new HashMap<>());
                    }
                    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return ID; }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile(),
                "common/src/main/java/net/hecco/subterrous/definition/networking/definition_sync/CladdingMaterialsSyncPayload.java",
                DataComponentProjectLinkRule.Analysis.empty());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.source().contains("STNetwork.writeCodec(buf, CladdingMaterial.CODEC, entry.getValue())"), result.source());
        assertTrue(result.source().contains("STNetwork.readCodec(buf, CladdingMaterial.CODEC)"), result.source());
        assertTrue(result.source().contains("materials.put(id, material)"), result.source());
        assertFalse(result.source().contains("CustomPacketPayload"), result.source());
        assertFalse(result.source().contains("StreamCodec"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(NetworkForgeSupport.MAPPING_PREFIX)));
    }

    @Test
    void replacesNeoForgePayloadRegistrarLifecycleWithOneForgeBootstrap() {
        String source = """
                package net.hecco.subterrous;

                import net.neoforged.bus.api.IEventBus;
                import net.neoforged.fml.ModContainer;
                import net.neoforged.fml.common.Mod;
                import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
                import net.neoforged.neoforge.network.registration.PayloadRegistrar;

                @Mod(Subterrous.MOD_ID)
                public class SubterrousNeoforge {
                    public SubterrousNeoforge(IEventBus eventBus, ModContainer container) {
                        Subterrous.init();
                        eventBus.addListener(this::payloadHandlersSetup);
                    }

                    public void payloadHandlersSetup(RegisterPayloadHandlersEvent event) {
                        PayloadRegistrar registrar = event.registrar(Subterrous.MOD_ID);
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile(),
                "neoforge/src/main/java/net/hecco/subterrous/SubterrousNeoforge.java",
                DataComponentProjectLinkRule.Analysis.empty());

        assertTrue(result.parseErrors().isEmpty(), result.parseErrors().toString());
        assertTrue(result.source().contains("STNetwork.registerMessages()"), result.source());
        assertFalse(result.source().contains("payloadHandlersSetup"), result.source());
        assertFalse(result.source().contains("RegisterPayloadHandlersEvent"), result.source());
        assertFalse(result.source().contains("PayloadRegistrar"), result.source());
        assertTrue(result.appliedMappings().stream()
                .anyMatch(mapping -> mapping.startsWith(NetworkForgeSupport.MAPPING_PREFIX)));
        assertTrue(result.unresolvedApis().isEmpty(), result.unresolvedApis().toString());
    }

    private static MigrationProfile profile() {
        return new MigrationProfile(
                "mc-1.21.1-neoforge-to-1.20.1-forge",
                "Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(new dev.oneof.core.model.SymbolMapping(
                        "net.neoforged.fml.ModContainer",
                        "net.minecraftforge.fml.ModContainer",
                        "CONSERVATIVE",
                        "Forge mod container constructor injection."
                )),
                List.of()
        );
    }

    @Test
    void generatesForge1201SimpleChannelUsingTheTargetNetworkApi() {
        String source = NetworkForgeSupport.source();

        assertTrue(source.contains("NetworkRegistry.newSimpleChannel"), source);
        assertTrue(source.contains("NetworkEvent.Context"), source);
        assertTrue(source.contains("NetworkDirection direction"), source);
        assertTrue(source.contains("BiConsumer<T, java.util.function.Supplier<NetworkEvent.Context>> handler"), source);
        assertTrue(source.contains("CHANNEL.sendToServer(message)"), source);
        assertTrue(source.contains("PacketDistributor.PLAYER.with(() -> player)"), source);
        assertTrue(source.contains("CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(level.getChunkAt(position)), message)"), source);
        assertFalse(source.contains("ChannelBuilder"), source);
        assertFalse(source.contains("CustomPayloadEvent"), source);
        assertFalse(source.contains("CHANNEL.build()"), source);
    }


}
