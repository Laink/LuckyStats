package com.lwi.luckystats.net;

import com.lwi.luckystats.client.ClientStatsCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client : the full stats payload (per-player persistent + derived) that the screen renders. */
public class StatsDataPacket {
    public final CompoundTag payload;

    public StatsDataPacket(CompoundTag payload) {
        this.payload = payload;
    }

    public static StatsDataPacket decode(FriendlyByteBuf buf) {
        return new StatsDataPacket(buf.readNbt());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeNbt(payload);
    }

    public static void handle(StatsDataPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientStatsCache.set(pkt.payload)));
        ctx.setPacketHandled(true);
    }
}
