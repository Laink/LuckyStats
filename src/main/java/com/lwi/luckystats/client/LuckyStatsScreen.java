package com.lwi.luckystats.client;

import com.lwi.luckystats.client.hud.HudEditScreen;
import com.lwi.luckystats.net.NetworkHandler;
import com.lwi.luckystats.net.RequestStatsPacket;
import com.lwi.luckystats.util.PlayerStatsAccess;
import com.lwi.luckystats.util.StatsCollector;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pause-menu Lucky Stats screen. Fires a {@link RequestStatsPacket} on open and renders the response. */
public class LuckyStatsScreen extends Screen {
    private static final Component TITLE = Component.translatable("gui.luckystats.stats.title");
    private static final int LABEL_COLOR = 0xAAAAAA;
    private static final int VALUE_COLOR = 0xFFFFFF;
    private static final int SECTION_COLOR = 0xFFD93D;
    private static final int TOP_BLOCKS_SHOWN = 6;

    public LuckyStatsScreen() {
        super(TITLE);
    }

    @Override
    protected void init() {
        NetworkHandler.CHANNEL.sendToServer(new RequestStatsPacket());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(this.width / 2 - 50, this.height - 28, 100, 20)
                .build());
        addRenderableWidget(Button.builder(Component.translatable("gui.luckystats.hud.button"),
                        b -> this.minecraft.setScreen(new HudEditScreen()))
                .bounds(this.width / 2 - 160, this.height - 28, 100, 20)
                .build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        renderBackground(g);
        g.drawCenteredString(this.font, TITLE.copy().withStyle(ChatFormatting.BOLD), this.width / 2, 16, 0xFFFFFFFF);

        CompoundTag data = ClientStatsCache.get();
        if (data == null) {
            g.drawCenteredString(this.font, Component.translatable("gui.luckystats.stats.loading"),
                    this.width / 2, this.height / 2, LABEL_COLOR);
            super.render(g, mouseX, mouseY, partialTicks);
            return;
        }

        int leftX = this.width / 2 - 220;
        int rightX = this.width / 2 + 30;
        int y;

        // ---- Left column: World + Combat ----
        y = 40;
        drawSection(g, leftX, y, "luckystats.screen.world"); y += 14;
        y = drawLine(g, leftX, y, "luckystats.stat.day", data.getLong(StatsCollector.D_DAY)
                + ", " + StatsCollector.formatMcTime(data.getLong(StatsCollector.D_TIME)));
        y = drawLine(g, leftX, y, "luckystats.stat.stage", capitalize(data.getString(StatsCollector.D_STAGE)));
        y = drawLine(g, leftX, y, "luckystats.stat.playtime", formatPlaytime(data.getLong(PlayerStatsAccess.K_PLAYTIME_TICKS)));
        y = drawLine(g, leftX, y, "luckystats.stat.invasions", String.valueOf(data.getInt(PlayerStatsAccess.K_INVASIONS)));
        y += 12;
        drawSection(g, leftX, y, "luckystats.screen.combat"); y += 14;
        y = drawLine(g, leftX, y, "luckystats.stat.mob_kills", String.valueOf(data.getInt(StatsCollector.D_MOB_KILLS)));
        // ---- Contributed sections (other mods, via LuckyStatsClientApi) ----
        // Merge by title so several mods can add rows to ONE section (e.g. Optional Suffering's "Luck"
        // total/malus + Lucky XP's merchant temp/perm bonus land under a single "Luck" header rather
        // than two). First-seen title order is preserved.
        // Group the contributing sections by title (first-seen title order), then within each title sort
        // the contributors by their 'order' so a summary row (Lucky Tweaks' Total chance, high order)
        // renders below the rows it sums (malus / temporary / permanent).
        java.util.LinkedHashMap<String, java.util.List<ScreenSections.Section>> byTitle = new java.util.LinkedHashMap<>();
        for (ScreenSections.Section section : ScreenSections.all()) {
            byTitle.computeIfAbsent(section.title(), k -> new java.util.ArrayList<>()).add(section);
        }
        for (java.util.Map.Entry<String, java.util.List<ScreenSections.Section>> e : byTitle.entrySet()) {
            java.util.List<ScreenSections.Section> secs = new java.util.ArrayList<>(e.getValue());
            secs.sort(java.util.Comparator.comparingInt(ScreenSections.Section::order));
            java.util.List<ScreenSections.Row> rows = new java.util.ArrayList<>();
            for (ScreenSections.Section s : secs) {
                try {
                    java.util.List<ScreenSections.Row> r = s.rows().apply(data);
                    if (r != null) rows.addAll(r);
                } catch (Throwable t) {
                    // a broken provider must not break the rest of the screen
                }
            }
            if (rows.isEmpty()) continue;
            y += 12;
            drawSection(g, leftX, y, e.getKey()); y += 14;
            for (ScreenSections.Row row : rows) {
                y = drawLine(g, leftX, y, row.label(), row.value());
            }
        }

        // ---- Right column: Lucky Blocks ----
        y = 40;
        drawSection(g, rightX, y, "luckystats.screen.blocks_broken"); y += 14;
        CompoundTag broken = data.getCompound(PlayerStatsAccess.K_LUCKY_BLOCKS_BROKEN);
        int total = 0;
        List<TypeCount> entries = new ArrayList<>();
        for (String key : broken.getAllKeys()) {
            int n = broken.getInt(key);
            total += n;
            entries.add(new TypeCount(key, n));
        }
        entries.sort(Comparator.comparingInt((TypeCount tc) -> tc.count).reversed());

        int legendary = data.getInt(PlayerStatsAccess.K_LEGENDARY);
        int cursed = data.getInt(PlayerStatsAccess.K_CURSED_BREAKS);
        double recentPct = PlayerStatsAccess.recentLuckPercent(data);
        double allTimePct = PlayerStatsAccess.allTimeLuckPercent(data);
        String recentStr = recentPct >= 0 ? String.format("%.1f%%", recentPct) : "-";
        String allTimeStr = allTimePct >= 0 ? String.format("%.1f%%", allTimePct) : "-";
        // Right-column values use a wider offset (150) because two of these labels are long;
        // we apply it to every row in this column so the values still line up.
        final int RIGHT_OFFSET = 150;
        y = drawLine(g, rightX, y, "luckystats.stat.total_broken", String.valueOf(total), RIGHT_OFFSET);
        y = drawLine(g, rightX, y, net.minecraft.client.resources.language.I18n.get(
                "luckystats.screen.avg_luck_recent", PlayerStatsAccess.LUCK_PCT_WINDOW), recentStr, RIGHT_OFFSET);
        y = drawLine(g, rightX, y, "luckystats.stat.avg_luck_all", allTimeStr, RIGHT_OFFSET);
        y = drawLine(g, rightX, y, "luckystats.stat.legendary", String.valueOf(legendary), RIGHT_OFFSET);
        y = drawLine(g, rightX, y, "luckystats.stat.cursed", String.valueOf(cursed), RIGHT_OFFSET);
        y += 6;

        if (!entries.isEmpty()) {
            g.drawString(this.font, Component.literal(tr("luckystats.screen.by_type"))
                    .withStyle(ChatFormatting.GRAY), rightX, y, LABEL_COLOR, false);
            y += 14;
            int shown = 0;
            for (TypeCount tc : entries) {
                if (shown >= TOP_BLOCKS_SHOWN) break;
                ResourceLocation rl = ResourceLocation.tryParse(tc.id);
                Block block = rl != null ? ForgeRegistries.BLOCKS.getValue(rl) : null;
                if (block != null && block != Blocks.AIR) {
                    g.renderItem(new ItemStack(block), rightX, y - 4);
                }
                g.drawString(this.font, shortName(tc.id), rightX + 22, y, LABEL_COLOR, false);
                g.drawString(this.font, String.valueOf(tc.count), rightX + 170, y, VALUE_COLOR, false);
                y += 18;
                shown++;
            }
            if (entries.size() > TOP_BLOCKS_SHOWN) {
                g.drawString(this.font, net.minecraft.client.resources.language.I18n.get(
                        "luckystats.screen.more", entries.size() - TOP_BLOCKS_SHOWN), rightX + 22, y, LABEL_COLOR, false);
            }
        }

        super.render(g, mouseX, mouseY, partialTicks);
    }

    /**
     * Resolve a translation key through the language table WITHOUT {@code String.format}: contributed
     * titles/labels may be plain text (backwards compatible — an unknown key comes back verbatim) and
     * values may contain a literal '%' that would blow up a formatter. Providers register KEYS, each
     * defined in its own mod's lang file, so same-key sections still merge across languages.
     */
    public static String tr(String s) {
        return net.minecraft.locale.Language.getInstance().getOrDefault(s);
    }

    private void drawSection(GuiGraphics g, int x, int y, String text) {
        g.drawString(this.font, Component.literal(tr(text)).withStyle(ChatFormatting.BOLD), x, y, SECTION_COLOR, false);
    }

    private int drawLine(GuiGraphics g, int x, int y, String label, String value) {
        return drawLine(g, x, y, label, value, 110);
    }

    private int drawLine(GuiGraphics g, int x, int y, String label, String value, int valueOffset) {
        g.drawString(this.font, tr(label), x, y, LABEL_COLOR, false);
        g.drawString(this.font, tr(value), x + valueOffset, y, VALUE_COLOR, false);
        return y + 11;
    }

    private static String shortName(String fullId) {
        int colon = fullId.indexOf(':');
        String path = colon >= 0 ? fullId.substring(colon + 1) : fullId;
        // Trim noisy suffixes that don't fit the column.
        if (path.length() > 22) {
            path = path.substring(0, 21) + "…";
        }
        return path;
    }

    private static String capitalize(@Nullable String s) {
        if (s == null || s.isEmpty()) return "?";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String formatPlaytime(long ticks) {
        long sec = ticks / 20;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        return h > 0 ? (h + "h " + m + "m " + (sec % 60) + "s") : (m + "m " + (sec % 60) + "s");
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record TypeCount(String id, int count) {}
}
