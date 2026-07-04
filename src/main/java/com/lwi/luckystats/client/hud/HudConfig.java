package com.lwi.luckystats.client.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client-side singleton holding the user's HUD layout. Persisted as JSON at
 * {@code config/luckystats_hud.json} (with {@code config/luckytools_hud.json} read once as a migration fallback). Each {@link HudStat} maps to its own
 * {@link HudStatConfig} (anchor + offset + visibility + style).
 */
public final class HudConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("luckystats_hud");
    private static final String FILE_NAME = "luckystats_hud.json";
    private static HudConfig INSTANCE;

    // LinkedHashMap (registry order), not EnumMap: HudStat is an open registry other mods add to.
    private final LinkedHashMap<HudStat, HudStatConfig> stats = new LinkedHashMap<>();
    public boolean globalEnabled = true;
    /** Multiplier applied on top of every stat's own scale (whole-HUD text size). */
    public float globalScale = 1.0f;
    /** Layout entries whose stat id is not currently registered (their contributor mod is absent or
     *  failed setup). Preserved verbatim across load/save so a temporarily-missing mod's pinned
     *  stats are never destroyed (audit 2026-06-12). */
    private final java.util.LinkedHashMap<String, JsonObject> orphanedStats = new java.util.LinkedHashMap<>();

    private HudConfig() {
        for (HudStat s : HudStat.values()) {
            stats.put(s, new HudStatConfig());
        }
    }

    public static HudConfig get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public HudStatConfig of(HudStat stat) {
        return stats.computeIfAbsent(stat, s -> new HudStatConfig());
    }

    public boolean anyEnabled() {
        for (HudStatConfig c : stats.values()) {
            if (c.enabled) return true;
        }
        return false;
    }

    public Iterable<Map.Entry<HudStat, HudStatConfig>> entries() {
        return stats.entrySet();
    }

    // ---- Persistence ----

    private static Path configPath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(FILE_NAME);
    }

    /** Pre-extraction layout file (when Lucky Stats lived inside Lucky Tools). Read once as a fallback. */
    private static Path legacyConfigPath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("luckytools_hud.json");
    }

    private static HudConfig load() {
        HudConfig cfg = new HudConfig();
        Path p = configPath();
        if (!Files.isRegularFile(p)) {
            // Migration: fall back to the legacy Lucky Tools layout (same stat ids), which the
            // next save() rewrites under the new name. The legacy file is left untouched.
            p = legacyConfigPath();
        }
        if (!Files.isRegularFile(p)) {
            return cfg;
        }
        try {
            String json = Files.readString(p);
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) return cfg;
            JsonObject obj = root.getAsJsonObject();
            JsonObject statsObj = obj.has("stats") && obj.get("stats").isJsonObject()
                    ? obj.getAsJsonObject("stats") : null;
            if (statsObj == null) return cfg;
            for (HudStat s : HudStat.values()) {
                if (!statsObj.has(s.id) || !statsObj.get(s.id).isJsonObject()) continue;
                JsonObject so = statsObj.getAsJsonObject(s.id);
                HudStatConfig c = cfg.of(s);
                if (so.has("enabled")) c.enabled = so.get("enabled").getAsBoolean();
                if (so.has("anchor")) {
                    try {
                        c.anchor = Anchor.valueOf(so.get("anchor").getAsString());
                    } catch (Throwable ignored) { /* fall back to default */ }
                }
                if (so.has("x")) c.offsetX = so.get("x").getAsInt();
                if (so.has("y")) c.offsetY = so.get("y").getAsInt();
                if (so.has("shadow")) c.shadow = so.get("shadow").getAsBoolean();
                if (so.has("color")) c.color = so.get("color").getAsInt();
                if (so.has("scale")) c.scale = so.get("scale").getAsFloat();
                if (so.has("background")) c.background = so.get("background").getAsInt();
            }
            // Preserve entries from absent contributors instead of dropping them at the next save.
            for (String key : statsObj.keySet()) {
                if (HudStat.byId(key) == null && statsObj.get(key).isJsonObject()) {
                    cfg.orphanedStats.put(key, statsObj.getAsJsonObject(key));
                }
            }
            if (obj.has("globalEnabled")) cfg.globalEnabled = obj.get("globalEnabled").getAsBoolean();
            if (obj.has("globalScale")) cfg.globalScale = obj.get("globalScale").getAsFloat();
        } catch (Throwable t) {
            LOGGER.warn("Failed to load HUD config: {}", t.toString());
        }
        return cfg;
    }

    public void save() {
        Path p = configPath();
        try {
            Files.createDirectories(p.getParent());
            JsonObject root = new JsonObject();
            JsonObject statsObj = new JsonObject();
            for (Map.Entry<HudStat, HudStatConfig> e : stats.entrySet()) {
                HudStatConfig c = e.getValue();
                JsonObject so = new JsonObject();
                so.addProperty("enabled", c.enabled);
                so.addProperty("anchor", c.anchor.name());
                so.addProperty("x", c.offsetX);
                so.addProperty("y", c.offsetY);
                so.addProperty("shadow", c.shadow);
                so.addProperty("color", c.color);
                so.addProperty("scale", c.scale);
                so.addProperty("background", c.background);
                statsObj.add(e.getKey().id, so);
            }
            for (Map.Entry<String, JsonObject> e : orphanedStats.entrySet()) {
                if (!statsObj.has(e.getKey())) {
                    statsObj.add(e.getKey(), e.getValue());
                }
            }
            root.add("stats", statsObj);
            root.addProperty("globalEnabled", globalEnabled);
            root.addProperty("globalScale", globalScale);
            Files.writeString(p, root.toString());
        } catch (IOException t) {
            LOGGER.warn("Failed to save HUD config: {}", t.toString());
        }
    }
}
