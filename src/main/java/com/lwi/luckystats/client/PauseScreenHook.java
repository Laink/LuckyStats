package com.lwi.luckystats.client;

import com.lwi.luckystats.LuckyStatsMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Injects a "Lucky Stats" button into the pause menu (top-left corner). */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID, value = Dist.CLIENT)
public class PauseScreenHook {

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen)) {
            return;
        }
        Button button = Button.builder(
                Component.translatable("gui.luckystats.stats.button"),
                b -> Minecraft.getInstance().setScreen(new LuckyStatsScreen())
        ).bounds(5, 5, 100, 20).build();
        event.addListener(button);
    }
}
