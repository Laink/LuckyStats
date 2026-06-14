package com.lwi.luckystats.net;

import com.lwi.luckystats.util.StatsCollector;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/** Client -> server : "send me my current stats". Empty payload; the server replies with a {@link StatsDataPacket}. */
public class RequestStatsPacket {
    public RequestStatsPacket() {}

    public static RequestStatsPacket decode(FriendlyByteBuf buf) {
        return new RequestStatsPacket();
    }

    public void encode(FriendlyByteBuf buf) {}

    public static void handle(RequestStatsPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) {
                return;
            }
            CompoundTag payload = StatsCollector.collect(player);
            NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StatsDataPacket(payload));
        });
        ctx.setPacketHandled(true);
    }
}
