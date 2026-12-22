package io.github.petrickfaria.skyisland;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

final class ExpansionPackets {
    private static final int PROTOCOL = 5;
    private static final SimpleChannel CHANNEL = ChannelBuilder
            .named(Identifier.fromNamespaceAndPath(SkyIsland.ID, "expansion"))
            .networkProtocolVersion(PROTOCOL).simpleChannel();

    private ExpansionPackets() {}

    static void register() {
        CHANNEL.messageBuilder(Preview.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Preview::encode).decoder(Preview::decode).consumerMainThread(Preview::receive).add();
        CHANNEL.messageBuilder(Decision.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Decision::encode).decoder(Decision::decode).consumerMainThread(Decision::receive).add();
        CHANNEL.build();
    }

    static void offer(ServerPlayer player, Preview preview) {
        CHANNEL.send(preview, PacketDistributor.PLAYER.with(player));
    }

    static void respond(Preview preview, boolean confirmed) {
        CHANNEL.send(new Decision(preview.menuId(), preview.revision(), confirmed), PacketDistributor.SERVER.noArg());
    }

    record Preview(int menuId, int revision, int level, int target, int currentDiameter, int targetDiameter,
                   int occupied, List<ExpansionObstacles.Row> rows) {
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

        void receive(CustomPayloadEvent.Context context) {
            if (FMLEnvironment.dist == Dist.CLIENT) ExpansionConfirmScreen.show(this);
        }
    }

    private record Decision(int menuId, int revision, boolean confirmed) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeVarInt(revision).writeBoolean(confirmed);
        }

        static Decision decode(FriendlyByteBuf buf) {
            return new Decision(buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        void receive(CustomPayloadEvent.Context context) {
            ServerPlayer player = context.getSender();
            if (player != null && player.containerMenu instanceof IslandMenu menu && menu.containerId == menuId) {
                menu.respondToExpansion(player, revision, confirmed);
            }
        }
    }
}
