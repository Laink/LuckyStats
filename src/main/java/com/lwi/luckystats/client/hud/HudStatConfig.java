package com.lwi.luckystats.client.hud;

/** Per-stat HUD config: pinned or not, anchor + offset, draw shadow. Mutable (edit screen tweaks it live). */
public class HudStatConfig {
    public boolean enabled = false;
    public Anchor anchor = Anchor.TOP_LEFT;
    public int offsetX = 0;
    public int offsetY = 0;
    public boolean shadow = true;
    public int color = 0xFFFFFFFF; // ARGB
    public float scale = 1.0f;
    public int background = 0; // 0 = none, 1 = dark box, 2 = subtle outline

    public HudStatConfig() {}

    public HudStatConfig(boolean enabled, Anchor anchor, int offsetX, int offsetY) {
        this.enabled = enabled;
        this.anchor = anchor;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
    }
}
