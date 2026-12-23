package io.github.petrickfaria.skyisland;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

final class ExpansionPackets {
    private ExpansionPackets() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("5");
        registrar.playToClient(Preview.TYPE, Preview.CODEC);
        registrar.playToServer(Decision.TYPE, Decision.CODEC, Decision::receive);
    }

    static void offer(ServerPlayer player, Preview preview) {
        PacketDistributor.sendToPlayer(player, preview);
    }

    record Preview(int menuId, int revision, int level, int target, int currentDiameter, int targetDiameter,
                   int occupied, List<ExpansionObstacles.Row> rows) implements CustomPacketPayload {
        static final Type<Preview> TYPE = new Type<>(Identifier.fromNamespaceAndPath(SkyIsland.ID, "expansion_preview"));
        static final StreamCodec<RegistryFriendlyByteBuf, Preview> CODEC = StreamCodec.ofMember(Preview::encode, Preview::decode);

        @Override public Type<Preview> type() { return TYPE; }

        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeVarInt(revision).writeVarInt(level).writeVarInt(target)
                    .writeVarInt(currentDiameter).writeVarInt(targetDiameter).writeVarInt(occupied);
            buf.writeVarInt(rows.size());
            for (var row : rows) {
                buf.writeUtf(row.description());
                buf.writeBoolean(row.entity());
                buf.writeVarInt(row.count());
            }
        }

        static Preview decode(FriendlyByteBuf buf) {
            int menuId = buf.readVarInt();
            int revision = buf.readVarInt();
            int level = buf.readVarInt();
            int target = buf.readVarInt();
            int currentDiameter = buf.readVarInt();
            int targetDiameter = buf.readVarInt();
            int occupied = buf.readVarInt();
            int size = buf.readVarInt();
            if (size < 0 || size > buf.readableBytes() / 3) throw new IllegalArgumentException("Invalid obstacle count");
            var rows = new java.util.ArrayList<ExpansionObstacles.Row>(size);
            for (int i = 0; i < size; i++) {
                rows.add(new ExpansionObstacles.Row(buf.readUtf(), buf.readBoolean(), buf.readVarInt()));
            }
            return new Preview(menuId, revision, level, target, currentDiameter, targetDiameter, occupied, List.copyOf(rows));
        }

    }

    record Decision(int menuId, int revision, boolean confirmed) implements CustomPacketPayload {
        static final Type<Decision> TYPE = new Type<>(Identifier.fromNamespaceAndPath(SkyIsland.ID, "expansion_decision"));
        static final StreamCodec<RegistryFriendlyByteBuf, Decision> CODEC = StreamCodec.ofMember(Decision::encode, Decision::decode);

        @Override public Type<Decision> type() { return TYPE; }

        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeVarInt(revision).writeBoolean(confirmed);
        }

        static Decision decode(FriendlyByteBuf buf) {
            return new Decision(buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        void receive(IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof IslandMenu menu
                    && menu.containerId == menuId) {
                menu.respondToExpansion(player, revision, confirmed);
            }
        }
    }
}
