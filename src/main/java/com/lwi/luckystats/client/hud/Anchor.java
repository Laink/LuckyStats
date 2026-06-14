package com.lwi.luckystats.client.hud;

/**
 * 9-corner / edge / centre anchor system, similar to Inventory HUD+. A pinned stat
 * stores its anchor and an offset (in pixels) from that anchor point. Stays glued to
 * the same screen position regardless of resize.
 */
public enum Anchor {
    TOP_LEFT(0.0, 0.0),
    TOP_CENTER(0.5, 0.0),
    TOP_RIGHT(1.0, 0.0),
    MID_LEFT(0.0, 0.5),
    MID_CENTER(0.5, 0.5),
    MID_RIGHT(1.0, 0.5),
    BOT_LEFT(0.0, 1.0),
    BOT_CENTER(0.5, 1.0),
    BOT_RIGHT(1.0, 1.0);

    public final double xFrac;
    public final double yFrac;

    Anchor(double xFrac, double yFrac) {
        this.xFrac = xFrac;
        this.yFrac = yFrac;
    }

    public int resolveX(int screenWidth, int offsetX) {
        return (int) Math.round(xFrac * screenWidth) + offsetX;
    }

    public int resolveY(int screenHeight, int offsetY) {
        return (int) Math.round(yFrac * screenHeight) + offsetY;
    }

    /** Display label like "Top-Left", "Mid-Center", etc. */
    public String label() {
        return switch (this) {
            case TOP_LEFT -> "Top-Left";
            case TOP_CENTER -> "Top-Center";
            case TOP_RIGHT -> "Top-Right";
            case MID_LEFT -> "Mid-Left";
            case MID_CENTER -> "Mid-Center";
            case MID_RIGHT -> "Mid-Right";
            case BOT_LEFT -> "Bot-Left";
            case BOT_CENTER -> "Bot-Center";
            case BOT_RIGHT -> "Bot-Right";
        };
    }

    public Anchor next() {
        Anchor[] all = values();
        return all[(this.ordinal() + 1) % all.length];
    }
}
