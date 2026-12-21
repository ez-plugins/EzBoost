package com.skyblockexp.ezboost.gameplay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

public record GameplaySettings(int maxMultiplier, boolean additive, boolean extendTokens,
        int maxRemaining, double magnetRadius, int pulseTicks, int repairAmount,
        double treasureChance, Material treasureMaterial, int phoenixSeconds,
        int nightStart, int nightEnd, List<String> ores, List<String> crops,
        List<String> autoActivate, boolean dailyEnabled, String dailyBoost, long dailyInterval,
        boolean eventsEnabled, int eventMaxSeconds, List<String> eventWorlds,
        Map<String, List<String>> categories, List<String> lootMaterials, int streakKills, int streakTimeout,
        Map<String, TokenUpgrade> tokenUpgrades, int expiryWarningSeconds) {

    public record TokenUpgrade(String target, int count) {}

    public static GameplaySettings read(ConfigurationSection c) {
        Map<String, List<String>> categories = new LinkedHashMap<>();
        ConfigurationSection section = c.getConfigurationSection("categories");
        if (section != null) {
            for (String name : section.getKeys(false)) {
                categories.put(name, List.copyOf(section.getStringList(name)));
            }
        }
        Material treasure = Material.matchMaterial(c.getString("treasure-material", "DIAMOND"));
        if (treasure == null || !treasure.isItem() || treasure.isAir()) treasure = Material.DIAMOND;
        Map<String, TokenUpgrade> upgrades = new LinkedHashMap<>();
        ConfigurationSection recipes = c.getConfigurationSection("token-upgrades");
        if (recipes != null) for (String source : recipes.getKeys(false)) {
            String target = recipes.getString(source + ".target", "");
            if (!target.isBlank()) upgrades.put(source.toLowerCase(Locale.ROOT), new TokenUpgrade(
                    target.toLowerCase(Locale.ROOT), bound(recipes.getInt(source + ".count", 3), 2, 64)));
        }
        return new GameplaySettings(
                bound(c.getInt("max-multiplier", 5), 2, 20),
                "ADD".equalsIgnoreCase(c.getString("event-stacking", "MAX")),
                c.getBoolean("extend-tokens", true), bound(c.getInt("max-remaining-seconds", 3600), 5, 86400),
                Math.max(1, Math.min(16, c.getDouble("magnet-radius", 5))),
                bound(c.getInt("pulse-ticks", 40), 20, 1200),
                bound(c.getInt("repair-per-pulse", 1), 1, 100),
                Math.max(0, Math.min(1, c.getDouble("treasure-chance", 0.05))),
                treasure, bound(c.getInt("phoenix-regeneration-seconds", 5), 1, 60),
                bound(c.getInt("night-start", 13000), 0, 23999),
                bound(c.getInt("night-end", 23000), 0, 23999),
                upper(c.getStringList("ores")), upper(c.getStringList("crops")),
                List.copyOf(c.getStringList("auto-activate")), c.getBoolean("daily.enabled", true),
                c.getString("daily.boost", "vote_reward"),
                Math.max(60, c.getLong("daily.interval-seconds", 86400)),
                c.getBoolean("events.enabled", true), bound(c.getInt("events.max-duration-seconds", 86400), 5, 604800),
                List.copyOf(c.getStringList("events.worlds")), java.util.Collections.unmodifiableMap(categories),
                upper(c.getStringList("loot-materials")), bound(c.getInt("streak-kills", 5), 2, 100),
                bound(c.getInt("streak-timeout-seconds", 30), 1, 3600),
                java.util.Collections.unmodifiableMap(upgrades), bound(c.getInt("expiry-warning-seconds", 15), 0, 3600));
    }

    private static int bound(int n, int min, int max) { return Math.max(min, Math.min(max, n)); }
    private static List<String> upper(List<String> values) {
        List<String> result = new ArrayList<>();
        for (String value : values) result.add(value.toUpperCase(Locale.ROOT));
        return List.copyOf(result);
    }
}
