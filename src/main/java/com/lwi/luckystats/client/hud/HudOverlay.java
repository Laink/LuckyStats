package com.lwi.luckystats.client.hud;

import com.lwi.luckystats.LuckyStatsMod;
import com.lwi.luckystats.client.ClientStatsCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

/**
 * Renders every {@link HudStat} the user has pinned to its anchored position.
 * Registered on the mod event bus via {@link RegisterGuiOverlaysEvent}.
 */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class HudOverlay {
    @SubscribeEvent
    public static void onRegister(RegisterGuiOverlaysEvent event) {
        IGuiOverlay overlay = (gui, g, partialTick, screenWidth, screenHeight) -> render(g, screenWidth, screenHeight, false);
        event.registerAboveAll("luckystats_hud", overlay);
    }

    /** Shared draw helper -- the HUD edit screen reuses this so previews match the live HUD. */
    public static void render(GuiGraphics g, int screenWidth, int screenHeight, boolean forceShowEmpty) {
        if (!forceShowEmpty && Minecraft.getInstance().options.hideGui) {
            return; // F1 -- match vanilla "hide HUD" behaviour.
        }
        if (!forceShowEmpty && Minecraft.getInstance().options.renderDebug) {
            return; // F3 debug screen open -> hide the Lucky Stats HUD entirely (shown again when F3 closes).
        }
        HudConfig cfg = HudConfig.get();
        if (!forceShowEmpty && (!cfg.globalEnabled || !cfg.anyEnabled())) {
            return;
        }
        CompoundTag data = ClientStatsCache.get();
        Font font = Minecraft.getInstance().font;
        for (Map.Entry<HudStat, HudStatConfig> e : cfg.entries()) {
            HudStatConfig c = e.getValue();
            if (!c.enabled) continue;
            String text;
            try {
                text = data != null ? e.getKey().formatter.apply(data) : (e.getKey().label + ": -");
            } catch (Throwable t) {
                text = e.getKey().label + ": ?";
            }
            if (text == null) continue; // stat hides itself (e.g. wand stats while never used)
            float sc = c.scale * cfg.globalScale;   // per-line scale x whole-HUD scale
            // Offsets are stored in 100%-scale units and multiplied by the global scale here, so the
            // whole LAYOUT scales around each anchor (line spacing grows with the text -- no overlap).
            int x = c.anchor.resolveX(screenWidth, Math.round(c.offsetX * cfg.globalScale));
            int y = c.anchor.resolveY(screenHeight, Math.round(c.offsetY * cfg.globalScale));
            int w = (int) Math.ceil(font.width(text) * sc);
            int h = (int) Math.ceil(font.lineHeight * sc);
            // Optional per-stat background for readability on bright scenes.
            if (c.background == 1) {
                g.fill(x - 2, y - 1, x + w + 2, y + h + 1, 0xAA000000);
            } else if (c.background == 2) {
                g.renderOutline(x - 2, y - 1, w + 4, h + 2, 0x88000000);
            }
            if (sc == 1.0f) {
                g.drawString(font, text, x, y, c.color, c.shadow);
            } else {
                g.pose().pushPose();
                g.pose().translate(x, y, 0);
                g.pose().scale(sc, sc, 1.0f);
                g.drawString(font, text, 0, 0, c.color, c.shadow);
                g.pose().popPose();
            }
        }
    }

    /** Bounding box (in screen px) of a pinned stat — used by the edit screen for hit-testing & outlines. */
    public static int[] bounds(HudStat stat, int screenW, int screenH) {
        HudStatConfig cfg = HudConfig.get().of(stat);
        if (!cfg.enabled) return null;
        CompoundTag data = ClientStatsCache.get();
        String text;
        try {
            text = data != null ? stat.formatter.apply(data) : stat.label + ": -";
        } catch (Throwable t) {
            text = stat.label;
        }
        if (text == null) return null; // stat is hiding itself
        Font font = Minecraft.getInstance().font;
        float gs = HudConfig.get().globalScale;
        float sc = cfg.scale * gs;
        int x = cfg.anchor.resolveX(screenW, Math.round(cfg.offsetX * gs));
        int y = cfg.anchor.resolveY(screenH, Math.round(cfg.offsetY * gs));
        int w = (int) Math.ceil(font.width(text) * sc);
        int h = (int) Math.ceil(font.lineHeight * sc);
        return new int[]{x, y, w, h};
    }
}
