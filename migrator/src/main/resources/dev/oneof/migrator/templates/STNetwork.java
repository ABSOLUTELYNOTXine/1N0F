package net.hecco.subterrous.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.hecco.subterrous.Subterrous;
import net.hecco.subterrous.definition.data.note_channel_instrument.NoteChannelInstrument;
import net.hecco.subterrous.definition.networking.c2s.BulwarkBashPayload;
import net.hecco.subterrous.definition.networking.c2s.MiasmerDancePayload;
import net.hecco.subterrous.definition.networking.c2s.PingInventoryNodesPayload;
import net.hecco.subterrous.definition.networking.c2s.RequestLedgerRefreshPayload;
import net.hecco.subterrous.definition.networking.c2s.STC2SPackets;
import net.hecco.subterrous.definition.networking.c2s.StartMiningEntityPayload;
import net.hecco.subterrous.definition.networking.c2s.StopMiningEntityPayload;
import net.hecco.subterrous.definition.networking.definition_sync.CladdingMaterialsSyncPayload;
import net.hecco.subterrous.definition.networking.definition_sync.NoteChannelInstrumentsSyncPayload;
import net.hecco.subterrous.definition.networking.s2c.BulwarkBashReturnPayload;
import net.hecco.subterrous.definition.networking.s2c.EntityMiningStatePayload;
import net.hecco.subterrous.definition.networking.s2c.OpenLedgerDataPayload;
import net.hecco.subterrous.definition.networking.s2c.STS2CPackets;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.Map;
import java.util.HashMap;
import java.util.function.BiConsumer;

public final class STNetwork {
    private static final String PROTOCOL_VERSION = "1";
    private static final int MAX_COLLECTION_SIZE = 4096;
    private static final Gson GSON = new Gson();
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Subterrous.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int nextMessageId;
    private static boolean registered;

    private STNetwork() {
    }

    public static synchronized void registerMessages() {
        if (registered) {
            return;
        }

        registerMessage(
                CladdingMaterialsSyncPayload.class,
                NetworkDirection.PLAY_TO_CLIENT,
                CladdingMaterialsSyncPayload::encode,
                CladdingMaterialsSyncPayload::decode,
                (payload, context) -> enqueueClient(context, () -> STS2CPackets.claddingMaterialsSync(payload))
        );
        registerMessage(
                NoteChannelInstrumentsSyncPayload.class,
                NetworkDirection.PLAY_TO_CLIENT,
                NoteChannelInstrumentsSyncPayload::encode,
                NoteChannelInstrumentsSyncPayload::decode,
                (payload, context) -> enqueueClient(context, () -> STS2CPackets.noteChannelInstrumentsSync(payload))
        );
        registerMessage(
                OpenLedgerDataPayload.class,
                NetworkDirection.PLAY_TO_CLIENT,
                OpenLedgerDataPayload::encode,
                OpenLedgerDataPayload::decode,
                (payload, context) -> enqueueClient(context, () -> STS2CPackets.openLedgerData(payload))
        );
        registerMessage(
                BulwarkBashReturnPayload.class,
                NetworkDirection.PLAY_TO_CLIENT,
                BulwarkBashReturnPayload::encode,
                BulwarkBashReturnPayload::decode,
                (payload, context) -> enqueueClient(context, () -> STS2CPackets.bulwarkBash(payload))
        );
        registerMessage(
                EntityMiningStatePayload.class,
                NetworkDirection.PLAY_TO_CLIENT,
                EntityMiningStatePayload::encode,
                EntityMiningStatePayload::decode,
                (payload, context) -> enqueueClient(context, () -> STS2CPackets.entityMiningState(payload))
        );

        registerMessage(
                PingInventoryNodesPayload.class,
                NetworkDirection.PLAY_TO_SERVER,
                PingInventoryNodesPayload::encode,
                PingInventoryNodesPayload::decode,
                (payload, context) -> enqueueServer(context, player -> STC2SPackets.pingInventoryNodes(payload, player))
        );
        registerMessage(
                RequestLedgerRefreshPayload.class,
                NetworkDirection.PLAY_TO_SERVER,
                RequestLedgerRefreshPayload::encode,
                RequestLedgerRefreshPayload::decode,
                (payload, context) -> enqueueServer(context, player -> STC2SPackets.requestLedgerRefresh(payload, player))
        );
        registerMessage(
                MiasmerDancePayload.class,
                NetworkDirection.PLAY_TO_SERVER,
                MiasmerDancePayload::encode,
                MiasmerDancePayload::decode,
                (payload, context) -> enqueueServer(context, player -> STC2SPackets.miasmerDance(payload, player))
        );
        registerMessage(
                BulwarkBashPayload.class,
                NetworkDirection.PLAY_TO_SERVER,
                BulwarkBashPayload::encode,
                BulwarkBashPayload::decode,
                (payload, context) -> enqueueServer(context, player -> STC2SPackets.bulwarkBash(payload, player))
        );
        registerMessage(
                StartMiningEntityPayload.class,
                NetworkDirection.PLAY_TO_SERVER,
                StartMiningEntityPayload::encode,
                StartMiningEntityPayload::decode,
                (payload, context) -> enqueueServer(context, player -> STC2SPackets.startMiningEntity(payload, player))
        );
        registerMessage(
                StopMiningEntityPayload.class,
                NetworkDirection.PLAY_TO_SERVER,
                StopMiningEntityPayload::encode,
                StopMiningEntityPayload::decode,
                (payload, context) -> enqueueServer(context, player -> STC2SPackets.stopMiningEntity(payload, player))
        );
        registered = true;
    }

    private static <T> void registerMessage(
            Class<T> messageType,
            NetworkDirection direction,
            BiConsumer<T, FriendlyByteBuf> encoder,
            java.util.function.Function<FriendlyByteBuf, T> decoder,
            BiConsumer<T, java.util.function.Supplier<NetworkEvent.Context>> handler
    ) {
        CHANNEL.messageBuilder(messageType, nextMessageId++, direction)
                .encoder(encoder)
                .decoder(decoder)
                .consumerNetworkThread(handler)
                .add();
    }

    private static void enqueueClient(
            java.util.function.Supplier<NetworkEvent.Context> contextSupplier,
            Runnable handler
    ) {
        NetworkEvent.Context current = contextSupplier.get();
        current.enqueueWork(handler);
        current.setPacketHandled(true);
    }

    private static void enqueueServer(
            java.util.function.Supplier<NetworkEvent.Context> contextSupplier,
            java.util.function.Consumer<ServerPlayer> handler
    ) {
        NetworkEvent.Context current = contextSupplier.get();
        current.enqueueWork(() -> {
            ServerPlayer sender = current.getSender();
            if (sender != null) {
                handler.accept(sender);
            }
        });
        current.setPacketHandled(true);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToTrackingChunk(ServerLevel level, net.minecraft.core.BlockPos position, Object message) {
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(level.getChunkAt(position)), message);
    }

    public static void sendToAllInChunk(ServerLevel level, net.minecraft.core.BlockPos position, Object message) {
        sendToTrackingChunk(level, position, message);
    }

    public static void writeOptionalGlobalPos(FriendlyByteBuf buffer, Optional<GlobalPos> value) {
        buffer.writeBoolean(value.isPresent());
        value.ifPresent(pos -> writeCodec(buffer, GlobalPos.CODEC, pos));
    }

    public static Optional<GlobalPos> readOptionalGlobalPos(FriendlyByteBuf buffer) {
        return buffer.readBoolean()
                ? Optional.of(readCodec(buffer, GlobalPos.CODEC))
                : Optional.empty();
    }

    public static void writeHand(FriendlyByteBuf buffer, InteractionHand hand) {
        buffer.writeVarInt(hand == null ? 0 : hand == InteractionHand.MAIN_HAND ? 1 : 2);
    }

    public static InteractionHand readHand(FriendlyByteBuf buffer) {
        return switch (buffer.readVarInt()) {
            case 0 -> null;
            case 1 -> InteractionHand.MAIN_HAND;
            case 2 -> InteractionHand.OFF_HAND;
            default -> throw new IllegalArgumentException("Invalid Subterrous interaction hand id.");
        };
    }

    public static void writeInstrumentMap(
            FriendlyByteBuf buffer,
            Map<ResourceLocation, NoteChannelInstrument> instruments
    ) {
        buffer.writeVarInt(instruments.size());
        for (Map.Entry<ResourceLocation, NoteChannelInstrument> entry : instruments.entrySet()) {
            writeCodec(buffer, ResourceLocation.CODEC, entry.getKey());
            writeCodec(buffer, NoteChannelInstrument.CODEC, entry.getValue());
        }
    }

    public static Map<ResourceLocation, NoteChannelInstrument> readInstrumentMap(FriendlyByteBuf buffer) {
        int size = readBoundedCount(buffer, MAX_COLLECTION_SIZE);
        Map<ResourceLocation, NoteChannelInstrument> instruments = new HashMap<>(size);
        for (int i = 0; i < size; i++) {
            ResourceLocation id = readCodec(buffer, ResourceLocation.CODEC);
            NoteChannelInstrument instrument = readCodec(buffer, NoteChannelInstrument.CODEC);
            instruments.put(id, instrument);
        }
        return instruments;
    }

    public static int readBoundedCount(FriendlyByteBuf buffer, int maximum) {
        int count = buffer.readVarInt();
        if (count < 0 || count > Math.min(maximum, MAX_COLLECTION_SIZE)) {
            throw new IllegalArgumentException("Invalid Subterrous packet collection size: " + count);
        }
        return count;
    }

    public static <T> void writeCodec(FriendlyByteBuf buffer, Codec<T> codec, T value) {
        JsonElement encoded = codec.encodeStart(JsonOps.INSTANCE, value)
                .result()
                .orElseThrow(() -> new IllegalArgumentException("Could not encode a Subterrous packet value."));
        buffer.writeUtf(GSON.toJson(encoded), 1_048_576);
    }

    public static <T> T readCodec(FriendlyByteBuf buffer, Codec<T> codec) {
        JsonElement encoded = JsonParser.parseString(buffer.readUtf(1_048_576));
        return codec.parse(JsonOps.INSTANCE, encoded)
                .result()
                .orElseThrow(() -> new IllegalArgumentException("Could not decode a Subterrous packet value."));
    }
}
