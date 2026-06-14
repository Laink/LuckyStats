package com.lwi.luckystats.net;

import com.lwi.luckystats.LuckyStatsMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** SimpleChannel + packet registrations for the Lucky Stats request/response cycle. */
public final class NetworkHandler {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(LuckyStatsMod.MODID, "main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
    );

    private NetworkHandler() {}

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(RequestStatsPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .decoder(RequestStatsPacket::decode)
                .encoder(RequestStatsPacket::encode)
                .consumerMainThread(RequestStatsPacket::handle)
                .add();
        CHANNEL.messageBuilder(StatsDataPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(StatsDataPacket::decode)
                .encoder(StatsDataPacket::encode)
                .consumerMainThread(StatsDataPacket::handle)
                .add();
    }
}
