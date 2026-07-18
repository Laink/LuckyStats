package com.lwi.luckystats.client.hud;

import com.lwi.luckystats.client.ClientStatsCache;
import com.lwi.luckystats.net.NetworkHandler;
import com.lwi.luckystats.net.RequestStatsPacket;
import com.lwi.luckystats.util.PlayerStatsAccess;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * "Edit HUD" overlay. The side panel itself is draggable so it never permanently
 * covers a stat. Each row toggles pin/unpin (left checkbox area), cycles anchor
 * (right anchor label), or selects the stat (middle). Selected stat shows extra
 * options (colour, scale, shadow, background, reset). Click and drag any pinned
 * stat on the world side to reposition.
 */
public class HudEditScreen extends Screen {
    private static final int PANEL_W = 280;
    // 12 px rows (was 14): with the sister mods' contributed stats the list grew past what a
    // GUI-scale-3 screen can hold, so the rows are compacted and the panel height is dynamic.
    private static final int ROW_H = 12;
    /** The whole-HUD scale row sits between the header and the stat list. */
    private static final int GLOBAL_ROW_Y = 22;
    private static final int LIST_TOP = GLOBAL_ROW_Y + ROW_H + 4;
    private static final int CHECK_X = 6;
    private static final int LABEL_X = 26;
    private static final int ANCHOR_X = 190;

    /** Preferred order for the edit list: the rarity trio reads Chance -> Legendary -> Cursed (user
     *  request 2026-06-27); everything else keeps its natural order. Ids absent here (tool wand stats,
     *  future contributors) fall to the end in registration order (the sort below is stable).
     *  {@code luckytweaks_chance} is a sister-mod id -- harmless if Lucky Tweaks is absent (it simply
     *  won't be in the registry, so it never appears in this list). */
    private static final List<String> EDIT_ORDER = List.of(
            "day", "stage", "playtime", "invasions", "mob_kills",
            "total_broken", "avg_luck", "avg_luck_all",
            "luckytweaks_chance", "legendary_drops", "cursed");

    /** Stats shown in the panel right now; entries may hide themselves (e.g. tool stats until first use). */
    private List<HudStat> visibleStats() {
        CompoundTag data = ClientStatsCache.get();
        List<HudStat> list = new ArrayList<>(HudStat.values().length);
        for (HudStat s : HudStat.values()) {
            if (s.isHiddenInList(data)) {
                continue;
            }
            list.add(s);
        }
        // Apply the preferred display order; unlisted ids (index -1 -> MAX_VALUE) stay last, keeping
        // their registration order because List.sort is stable.
        list.sort(Comparator.comparingInt((HudStat s) -> {
            int idx = EDIT_ORDER.indexOf(s.id);
            return idx < 0 ? Integer.MAX_VALUE : idx;
        }));
        return list;
    }

    /** Bottom Y of the stat list given the current filter -- used to position the options block. */
    private int dynamicListBot() {
        return LIST_TOP + visibleStats().size() * ROW_H;
    }
    private static final int OPT_LABEL_X = 6;
    private static final int OPT_VALUE_X = 90;
    private static final int PANEL_HEADER_H = 18;
    private static final int GRID_SIZE = 10;

    /** Panel height for the CURRENTLY visible rows — hidden entries shrink it, and the options
     *  block is only reserved while a stat is selected (keeps the panel inside a GUI-scale-3 screen). */
    private int panelH() {
        return dynamicListBot() + (selected != null ? 8 + 14 + 6 * ROW_H + 6 : 8);
    }

    private static final int[] PRESET_COLORS = {
            0xFFFFFFFF, 0xFFFFD93D, 0xFFFF5555, 0xFF55FF55,
            0xFF55FFFF, 0xFFFF55FF, 0xFFFF9933, 0xFFAAAAAA
    };
    private static final float[] PRESET_SCALES = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};

    // Panel position (live-draggable; not persisted). Centred on the first init() call.
    private int panelX = 0;
    private int panelY = 0;
    private boolean panelPositioned = false;
    private boolean draggingPanel = false;
    private int panelDragMouseStartX;
    private int panelDragMouseStartY;
    private int panelDragStartX;
    private int panelDragStartY;

    @Nullable private HudStat selected;
    private boolean draggingStat;
    private int dragOriginMouseX;
    private int dragOriginMouseY;
    private int dragOriginalOffsetX;
    private int dragOriginalOffsetY;

    public HudEditScreen() {
        super(Component.translatable("gui.luckystats.hud.title"));
    }

    @Override
    protected void init() {
        NetworkHandler.CHANNEL.sendToServer(new RequestStatsPacket());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(this.width / 2 - 50, this.height - 26, 100, 20)
                .build());
        addRenderableWidget(Button.builder(Component.translatable("luckystats.hud_edit.reset_all"), b -> resetAll())
                .bounds(this.width / 2 + 60, this.height - 26, 100, 20)
                .build());
        if (!panelPositioned) {
            panelX = (this.width - PANEL_W) / 2;
            panelY = Math.max(0, (this.height - panelH()) / 2);
            panelPositioned = true;
        }
    }

    /** Wipe every stat config back to defaults and re-enable the global HUD. */
    private void resetAll() {
        for (HudStat s : HudStat.values()) {
            HudStatConfig c = HudConfig.get().of(s);
            c.enabled = false;
            c.anchor = Anchor.TOP_LEFT;
            c.offsetX = 0;
            c.offsetY = 0;
            c.color = 0xFFFFFFFF;
            c.scale = 1.0f;
            c.shadow = true;
            c.background = 0;
        }
        HudConfig.get().globalEnabled = true;
        HudConfig.get().globalScale = 1.0f;
        selected = null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        // Right side: dim the play area.
        g.fill(0, 0, this.width, this.height, 0x33000000);

        // Snap grid: subtle dotted look, brighter every 5th line for orientation.
        for (int x = 0; x < this.width; x += GRID_SIZE) {
            int color = (x % (5 * GRID_SIZE) == 0) ? 0x33FFFFFF : 0x18FFFFFF;
            g.fill(x, 0, x + 1, this.height, color);
        }
        for (int y = 0; y < this.height; y += GRID_SIZE) {
            int color = (y % (5 * GRID_SIZE) == 0) ? 0x33FFFFFF : 0x18FFFFFF;
            g.fill(0, y, this.width, y + 1, color);
        }

        // Anchor markers (9 crosses) on the world side, regardless of panel position.
        for (Anchor a : Anchor.values()) {
            int ax = a.resolveX(this.width, 0);
            int ay = a.resolveY(this.height, 0);
            g.fill(ax - 4, ay, ax + 5, ay + 1, 0x90FFD93D);
            g.fill(ax, ay - 4, ax + 1, ay + 5, 0x90FFD93D);
        }

        // Live HUD preview on the right side -- under the panel so the panel can dim it.
        HudOverlay.render(g, this.width, this.height, true);

        // Outline + drag coords for the selected pinned stat.
        if (selected != null && HudConfig.get().of(selected).enabled) {
            int[] bb = HudOverlay.bounds(selected, this.width, this.height);
            if (bb != null) {
                g.renderOutline(bb[0] - 2, bb[1] - 2, bb[2] + 4, bb[3] + 4, 0xFFFFD93D);
            }
        }
        if (draggingStat && selected != null) {
            HudStatConfig cfg = HudConfig.get().of(selected);
            String coords = "(" + cfg.offsetX + ", " + cfg.offsetY + ")";
            g.drawString(this.font, coords, mouseX + 10, mouseY + 10, 0xFFFFD93D, true);
        }

        // ---- Draggable panel ----
        int px = panelX;
        int py = panelY;
        // Panel background.
        g.fill(px, py, px + PANEL_W, py + panelH(), 0xEE0F0F0F);
        // Header bar (drag handle).
        g.fill(px, py, px + PANEL_W, py + PANEL_HEADER_H, 0xFF252525);
        g.drawString(this.font, "≡  " + this.title.getString(), px + 8, py + 6, 0xFFFFD93D, true);
        // Global HUD on/off badge (top-right of header).
        boolean ge = HudConfig.get().globalEnabled;
        String globalLabel = ge ? "[HUD: ON]" : "[HUD: OFF]";
        g.drawString(this.font, globalLabel, px + PANEL_W - 60, py + 6, ge ? 0xFF80FF80 : 0xFFFF8080, true);

        // ---- Whole-HUD scale row (applies on top of each line's own scale) ----
        int gy = py + GLOBAL_ROW_Y;
        g.drawString(this.font, net.minecraft.client.resources.language.I18n.get("luckystats.hud_edit.scale"),
                px + CHECK_X, gy + 2, 0xFFAAAAAA, false);
        g.drawString(this.font, "[" + Math.round(HudConfig.get().globalScale * 100) + "%]",
                px + OPT_VALUE_X, gy + 2, 0xFFFFFFFF, false);
        g.fill(px, py + LIST_TOP - 3, px + PANEL_W, py + LIST_TOP - 2, 0xFF333333);

        // ---- Stat list ----
        List<HudStat> visible = visibleStats();
        int y = py + LIST_TOP;
        for (HudStat stat : visible) {
            HudStatConfig cfg = HudConfig.get().of(stat);
            boolean isSel = stat == selected;
            if (isSel) g.fill(px, y - 1, px + PANEL_W, y + ROW_H - 1, 0x33FFD93D);
            g.drawString(this.font, cfg.enabled ? "[x]" : "[ ]", px + CHECK_X, y + 3, 0xFFCCCCCC, false);
            g.drawString(this.font, com.lwi.luckystats.client.LuckyStatsScreen.tr(stat.label),
                    px + LABEL_X, y + 3, isSel ? 0xFFFFD93D : 0xFFFFFFFF, false);
            g.drawString(this.font, positionLabel(stat, cfg), px + ANCHOR_X, y + 3,
                    cfg.enabled ? 0xFF80B0FF : 0xFF666666, false);
            y += ROW_H;
        }

        // ---- Options block ----
        if (selected != null) {
            int oy = py + dynamicListBot() + 8;
            g.fill(px, oy - 4, px + PANEL_W, oy - 3, 0xFF333333);
            HudStatConfig cfg = HudConfig.get().of(selected);
            g.drawString(this.font, net.minecraft.client.resources.language.I18n.get("luckystats.hud_edit.options",
                    com.lwi.luckystats.client.LuckyStatsScreen.tr(selected.label)), px + OPT_LABEL_X, oy, 0xFFFFD93D, false);
            oy += 14;
            if (cfg.enabled) {
                drawOptionLine(g, px, oy, "luckystats.opt.anchor", cfg.anchor.label());            oy += ROW_H;
                drawOptionLine(g, px, oy, "luckystats.opt.color", colorName(cfg.color), cfg.color); oy += ROW_H;
                drawOptionLine(g, px, oy, "luckystats.opt.scale", Math.round(cfg.scale * 100) + "%"); oy += ROW_H;
                drawOptionLine(g, px, oy, "luckystats.opt.shadow", cfg.shadow ? "[x]" : "[ ]");    oy += ROW_H;
                drawOptionLine(g, px, oy, "luckystats.opt.background", bgName(cfg.background));    oy += ROW_H;
                drawOptionLine(g, px, oy, "luckystats.opt.reset", com.lwi.luckystats.client.LuckyStatsScreen.tr("luckystats.opt.click"));
            } else {
                g.drawString(this.font, net.minecraft.client.resources.language.I18n.get("luckystats.hud_edit.not_pinned"),
                        px + OPT_LABEL_X, oy, 0xFF888888, false);
            }
        }

        // Hint at the bottom of the screen.
        String hint = net.minecraft.client.resources.language.I18n.get("luckystats.hud_edit.hint");
        if (!ge) hint = net.minecraft.client.resources.language.I18n.get("luckystats.hud_edit.hint_off");
        g.drawString(this.font, hint, 6, this.height - 10, 0xFFAAAAAA, true);

        super.render(g, mouseX, mouseY, partialTicks);
    }

    private void drawOptionLine(GuiGraphics g, int px, int y, String label, String value) {
        drawOptionLine(g, px, y, label, value, 0xFFFFFFFF);
    }

    private void drawOptionLine(GuiGraphics g, int px, int y, String label, String value, int valueColor) {
        g.drawString(this.font, com.lwi.luckystats.client.LuckyStatsScreen.tr(label) + ":", px + OPT_LABEL_X, y, 0xFFAAAAAA, false);
        g.drawString(this.font, "[" + value + "]", px + OPT_VALUE_X, y, valueColor, false);
    }

    private boolean pointInPanel(double mx, double my) {
        return mx >= panelX && mx < panelX + PANEL_W && my >= panelY && my < panelY + panelH();
    }

    private boolean pointInHeader(double mx, double my) {
        return mx >= panelX && mx < panelX + PANEL_W && my >= panelY && my < panelY + PANEL_HEADER_H;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);

        // ---- Drag the panel itself (header bar) ----
        if (pointInHeader(mouseX, mouseY)) {
            // Global toggle (top-right of header).
            int badgeX = panelX + PANEL_W - 60;
            if (mouseX >= badgeX) {
                HudConfig.get().globalEnabled = !HudConfig.get().globalEnabled;
                return true;
            }
            draggingPanel = true;
            panelDragMouseStartX = (int) mouseX;
            panelDragMouseStartY = (int) mouseY;
            panelDragStartX = panelX;
            panelDragStartY = panelY;
            return true;
        }

        // ---- Panel interior clicks ----
        if (pointInPanel(mouseX, mouseY)) {
            int localX = (int) mouseX - panelX;
            int localY = (int) mouseY - panelY;
            List<HudStat> visible = visibleStats();
            int listBot = LIST_TOP + visible.size() * ROW_H;
            // Whole-HUD scale row (between the header and the list).
            if (localY >= GLOBAL_ROW_Y && localY < LIST_TOP - 3) {
                HudConfig.get().globalScale = nextScale(HudConfig.get().globalScale);
                return true;
            }
            // Stat list rows.
            if (localY >= LIST_TOP && localY < listBot) {
                int rowIndex = (localY - LIST_TOP) / ROW_H;
                if (rowIndex < 0 || rowIndex >= visible.size()) return false;
                HudStat stat = visible.get(rowIndex);
                HudStatConfig cfg = HudConfig.get().of(stat);
                if (localX < LABEL_X) {
                    if (!cfg.enabled) enableWithAutoPosition(stat);
                    else cfg.enabled = false;
                } else if (cfg.enabled && localX >= ANCHOR_X) {
                    cycleAnchorToDefaultOffset(stat);
                } else {
                    selected = stat;
                }
                return true;
            }
            // Per-stat option rows.
            if (selected != null) {
                HudStatConfig cfg = HudConfig.get().of(selected);
                if (cfg.enabled) {
                    int oy0 = listBot + 8 + 14;
                    int row = (localY - oy0) / ROW_H;
                    if (row == 0) cycleAnchorToDefaultOffset(selected);
                    else if (row == 1) cycleColor(cfg);
                    else if (row == 2) cycleScale(cfg);
                    else if (row == 3) cfg.shadow = !cfg.shadow;
                    else if (row == 4) cfg.background = (cfg.background + 1) % 3;
                    else if (row == 5) resetSelected();
                    if (row >= 0 && row <= 5) return true;
                }
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        // ---- World side: try to grab a pinned stat for dragging ----
        HudStat hit = findStatAt((int) mouseX, (int) mouseY);
        if (hit != null) {
            selected = hit;
            HudStatConfig cfg = HudConfig.get().of(hit);
            draggingStat = true;
            dragOriginMouseX = (int) mouseX;
            dragOriginMouseY = (int) mouseY;
            dragOriginalOffsetX = cfg.offsetX;
            dragOriginalOffsetY = cfg.offsetY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (draggingPanel) {
            panelX = panelDragStartX + ((int) mouseX - panelDragMouseStartX);
            panelY = panelDragStartY + ((int) mouseY - panelDragMouseStartY);
            // Keep panel mostly on screen.
            panelX = Math.max(-PANEL_W + 40, Math.min(this.width - 40, panelX));
            panelY = Math.max(0, Math.min(this.height - PANEL_HEADER_H, panelY));
            return true;
        }
        if (draggingStat && selected != null) {
            HudStatConfig cfg = HudConfig.get().of(selected);
            float gs = globalScale();
            int anchorX = cfg.anchor.resolveX(this.width, 0);
            int anchorY = cfg.anchor.resolveY(this.height, 0);
            // Work in SCREEN space (offsets are stored in 100%-scale units, x globalScale at render).
            int wantedSx = anchorX + Math.round(dragOriginalOffsetX * gs) + ((int) mouseX - dragOriginMouseX);
            int wantedSy = anchorY + Math.round(dragOriginalOffsetY * gs) + ((int) mouseY - dragOriginMouseY);
            // Default: snap the SCREEN position to the GRID_SIZE grid. Hold Shift to disable
            // snap for pixel-perfect placement.
            if (!hasShiftDown()) {
                wantedSx = Math.round(wantedSx / (float) GRID_SIZE) * GRID_SIZE;
                wantedSy = Math.round(wantedSy / (float) GRID_SIZE) * GRID_SIZE;
            }
            int wantedX = Math.round((wantedSx - anchorX) / gs);
            int wantedY = Math.round((wantedSy - anchorY) / gs);
            int curX = cfg.offsetX;
            int curY = cfg.offsetY;
            // Try full diagonal move first; fall back to single-axis moves so the user can
            // slide along the edge of an obstacle instead of getting stuck completely.
            cfg.offsetX = wantedX; cfg.offsetY = wantedY;
            if (overlapsAnotherStat()) {
                cfg.offsetX = wantedX; cfg.offsetY = curY;
                if (overlapsAnotherStat()) {
                    cfg.offsetX = curX; cfg.offsetY = wantedY;
                    if (overlapsAnotherStat()) {
                        cfg.offsetX = curX; cfg.offsetY = curY;
                    }
                }
            }
            clampToScreen(cfg);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    /** True if the currently-selected stat's bounding box overlaps any OTHER enabled stat. */
    private boolean overlapsAnotherStat() {
        if (selected == null) return false;
        int[] sb = HudOverlay.bounds(selected, this.width, this.height);
        if (sb == null) return false;
        for (HudStat other : HudStat.values()) {
            if (other == selected) continue;
            HudStatConfig oc = HudConfig.get().of(other);
            if (!oc.enabled) continue;
            int[] ob = HudOverlay.bounds(other, this.width, this.height);
            if (ob == null) continue;
            if (sb[0] < ob[0] + ob[2] && ob[0] < sb[0] + sb[2]
                    && sb[1] < ob[1] + ob[3] && ob[1] < sb[1] + sb[3]) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingStat && selected != null) {
            HudStatConfig cfg = HudConfig.get().of(selected);
            // Snap-to-anchor when close to it, then re-clamp so the snap can't push the
            // outline off-screen (which used to happen at left/top edges).
            if (Math.abs(cfg.offsetX) < 8) cfg.offsetX = 0;
            if (Math.abs(cfg.offsetY) < 8) cfg.offsetY = 0;
            clampToScreen(cfg);
        }
        draggingStat = false;
        draggingPanel = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** Keep the WHOLE text (plus a 2 px buffer for the selection outline) inside the screen. */
    private void clampToScreen(HudStatConfig cfg) {
        if (selected == null) return;
        int[] bb = HudOverlay.bounds(selected, this.width, this.height);
        if (bb == null) return;
        int sw = bb[2], sh = bb[3];
        int anchorX = cfg.anchor.resolveX(this.width, 0);
        int anchorY = cfg.anchor.resolveY(this.height, 0);
        int minSx = 2;
        int maxSx = this.width - sw - 2;
        int minSy = 2;
        int maxSy = this.height - sh - 2;
        // If the text itself is wider than the screen (very large scale), prefer top-left bound.
        if (maxSx < minSx) maxSx = minSx;
        if (maxSy < minSy) maxSy = minSy;
        int clampedSx = Math.max(minSx, Math.min(maxSx, bb[0]));
        int clampedSy = Math.max(minSy, Math.min(maxSy, bb[1]));
        float gs = globalScale();
        cfg.offsetX = Math.round((clampedSx - anchorX) / gs);
        cfg.offsetY = Math.round((clampedSy - anchorY) / gs);
    }

    /** The whole-HUD scale, guarded against a broken config value. */
    private static float globalScale() {
        float gs = HudConfig.get().globalScale;
        return gs > 0.01f ? gs : 1.0f;
    }

    @Nullable
    private HudStat findStatAt(int x, int y) {
        for (HudStat stat : HudStat.values()) {
            int[] bb = HudOverlay.bounds(stat, this.width, this.height);
            if (bb == null) continue;
            if (x >= bb[0] && x <= bb[0] + bb[2] && y >= bb[1] && y <= bb[1] + bb[3]) {
                return stat;
            }
        }
        return null;
    }

    /** Place a freshly-pinned stat in the first vertically-free slot at TOP_LEFT, aligned to grid. */
    private void enableWithAutoPosition(HudStat stat) {
        HudStatConfig cfg = HudConfig.get().of(stat);
        cfg.enabled = true;
        cfg.anchor = Anchor.TOP_LEFT;
        cfg.offsetX = GRID_SIZE;
        selected = stat; // overlapsAnotherStat() uses `selected` for its bounding box
        // Step = smallest multiple of GRID_SIZE that fits a row of text at this scale (100%-scale
        // units, like the offsets -- the global scale multiplies both at render).
        int rawStep = (int) Math.ceil(this.font.lineHeight * cfg.scale);
        int step = ((rawStep + GRID_SIZE - 1) / GRID_SIZE) * GRID_SIZE;
        int y = GRID_SIZE;
        for (int i = 0; i < 50; i++) {
            cfg.offsetY = y;
            if (!overlapsAnotherStat()) break;
            y += step;
        }
        clampToScreen(cfg);
    }

    /** The default offset (x, y) placing this stat neatly at its anchor corner (5 px margins). */
    private int[] defaultOffsetForAnchor(HudStat stat, HudStatConfig cfg) {
        CompoundTag data = ClientStatsCache.get();
        String text;
        try {
            text = data != null ? stat.formatter.apply(data) : stat.label + ": -";
        } catch (Throwable t) {
            text = stat.label;
        }
        // 100%-scale units on purpose: the render multiplies offsets AND text size by the global
        // scale, so margins computed at 100% keep their proportions at any HUD scale.
        int tw = (int) Math.ceil(this.font.width(text) * cfg.scale);
        int th = (int) Math.ceil(this.font.lineHeight * cfg.scale);
        Anchor a = cfg.anchor;
        int ox;
        int oy;
        if (a.xFrac < 0.4) ox = 5;
        else if (a.xFrac > 0.6) ox = -tw - 5;
        else ox = -tw / 2;
        if (a.yFrac < 0.4) oy = 5;
        else if (a.yFrac > 0.6) oy = -th - 5;
        else oy = -th / 2;
        return new int[]{ox, oy};
    }

    /** Compute a sensible default offset so the text is on-screen near the anchor corner. */
    private void setDefaultOffsetForAnchor(HudStat stat, HudStatConfig cfg) {
        int[] def = defaultOffsetForAnchor(stat, cfg);
        cfg.offsetX = def[0];
        cfg.offsetY = def[1];
    }

    /**
     * List label for a stat's position: the anchor's name while the stat sits ON a predefined spot
     * (exactly at the anchor point, or at that anchor's default 5 px placement), "Custom" once it
     * was dragged anywhere else. Shown for unpinned stats too (their stored/default position).
     */
    private String positionLabel(HudStat stat, HudStatConfig cfg) {
        if (cfg.offsetX == 0 && cfg.offsetY == 0) {
            return cfg.anchor.label();
        }
        int[] def = defaultOffsetForAnchor(stat, cfg);
        if (cfg.offsetX == def[0] && cfg.offsetY == def[1]) {
            return cfg.anchor.label();
        }
        return net.minecraft.client.resources.language.I18n.get("luckystats.hud_edit.custom");
    }

    private static float nextScale(float current) {
        int idx = -1;
        for (int i = 0; i < PRESET_SCALES.length; i++) {
            if (Math.abs(PRESET_SCALES[i] - current) < 0.01f) { idx = i; break; }
        }
        return PRESET_SCALES[(idx + 1) % PRESET_SCALES.length];
    }

    /** Cycling anchor TELEPORTS the stat to its new anchor's default offset (intuitive). */
    private void cycleAnchorToDefaultOffset(HudStat stat) {
        HudStatConfig cfg = HudConfig.get().of(stat);
        cfg.anchor = cfg.anchor.next();
        setDefaultOffsetForAnchor(stat, cfg);
    }

    private void cycleColor(HudStatConfig cfg) {
        int idx = 0;
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            if (PRESET_COLORS[i] == cfg.color) { idx = i; break; }
        }
        cfg.color = PRESET_COLORS[(idx + 1) % PRESET_COLORS.length];
    }

    private void cycleScale(HudStatConfig cfg) {
        int idx = 1;
        for (int i = 0; i < PRESET_SCALES.length; i++) {
            if (Math.abs(PRESET_SCALES[i] - cfg.scale) < 0.01f) { idx = i; break; }
        }
        cfg.scale = PRESET_SCALES[(idx + 1) % PRESET_SCALES.length];
    }

    private void resetSelected() {
        if (selected == null) return;
        HudStatConfig cfg = HudConfig.get().of(selected);
        cfg.anchor = Anchor.TOP_LEFT;
        cfg.offsetX = 5;
        cfg.offsetY = 5;
        cfg.color = 0xFFFFFFFF;
        cfg.scale = 1.0f;
        cfg.shadow = true;
        cfg.background = 0;
    }

    private static String colorName(int c) {
        String key = switch (c) {
            case 0xFFFFFFFF -> "luckystats.color.white";
            case 0xFFFFD93D -> "luckystats.color.gold";
            case 0xFFFF5555 -> "luckystats.color.red";
            case 0xFF55FF55 -> "luckystats.color.green";
            case 0xFF55FFFF -> "luckystats.color.cyan";
            case 0xFFFF55FF -> "luckystats.color.pink";
            case 0xFFFF9933 -> "luckystats.color.orange";
            case 0xFFAAAAAA -> "luckystats.color.gray";
            default -> "luckystats.hud_edit.custom";
        };
        return net.minecraft.client.resources.language.I18n.get(key);
    }

    private static String bgName(int b) {
        return net.minecraft.client.resources.language.I18n.get(switch (b) {
            case 1 -> "luckystats.bg.box";
            case 2 -> "luckystats.bg.outline";
            default -> "luckystats.bg.none";
        });
    }

    @Override
    public void onClose() {
        HudConfig.get().save();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
