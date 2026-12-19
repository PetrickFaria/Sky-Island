package io.github.petrickfaria.skyisland;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

final class ExpansionPackets {
    private static final String PROTOCOL = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(SkyIsland.ID, "expansion"), () -> PROTOCOL,
            PROTOCOL::equals, PROTOCOL::equals);

    private ExpansionPackets() {}

    static void register() {
        CHANNEL.registerMessage(0, Preview.class, Preview::encode, Preview::decode, Preview::receive,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Decision.class, Decision::encode, Decision::decode, Decision::receive,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    static void offer(ServerPlayer player, Preview preview) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), preview);
    }

    static void respond(Preview preview, boolean confirmed) {
        CHANNEL.sendToServer(new Decision(preview.menuId(), preview.revision(), confirmed));
    }

    record Preview(int menuId, int revision, int level, int target, int currentDiameter, int targetDiameter,
                   int occupied, List<ExpansionObstacles.Row> rows) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeVarInt(revision).writeVarInt(level).writeVarInt(target)
                    .writeVarInt(currentDiameter).writeVarInt(targetDiameter).writeVarInt(occupied);
            buf.writeCollection(rows, (out, row) -> {
                out.writeUtf(row.description());
                out.writeBoolean(row.entity());
                out.writeVarInt(row.count());
            });
        }

        static Preview decode(FriendlyByteBuf buf) {
            return new Preview(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(),
                    buf.readList(in -> new ExpansionObstacles.Row(in.readUtf(), in.readBoolean(), in.readVarInt())));
        }

        void receive(Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ExpansionConfirmScreen.show(this)));
            context.get().setPacketHandled(true);
        }
    }

    private record Decision(int menuId, int revision, boolean confirmed) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeVarInt(revision).writeBoolean(confirmed);
        }

        static Decision decode(FriendlyByteBuf buf) {
            return new Decision(buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        void receive(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player != null && player.containerMenu instanceof IslandMenu menu && menu.containerId == menuId) {
                    menu.respondToExpansion(player, revision, confirmed);
                }
            });
            ctx.setPacketHandled(true);
        }
    }
}
