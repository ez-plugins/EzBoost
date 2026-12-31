package com.skyblockexp.ezboost.config;

import com.skyblockexp.ezboost.boost.BoostCommands;
import com.skyblockexp.ezboost.boost.BoostDefinition;
import com.skyblockexp.ezboost.boost.BoostEffect;
import com.skyblockexp.ezboost.boost.CustomBoostEffect;
import com.skyblockexp.ezboost.boost.BoostManager;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import com.skyblockexp.ezboost.config.MultiFileConfigLoader;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class EzBoostConfig {
    private static final Material DEFAULT_ICON = Material.NETHER_STAR;
    private static final double MIN_REVIVE_HEARTS = 0.5D;
    private static final double MAX_REVIVE_HEARTS = 20.0D;
    private final JavaPlugin plugin;
    private final Logger logger;
    private Settings settings;
    private int topSize = 10;
    private Limits limits;
    private WorldSettings worldSettings;
    private EconomySettings economySettings;
    private GuiSettings guiSettings;
    private Map<String, BoostDefinition> boosts = new LinkedHashMap<>();
    private ConfigurationSection rawBoosts;
    // Holds worldgroup definitions (group name -> list of world names)
    private Map<String, List<String>> worldGroups = new HashMap<>();
    // Holds boost overrides ("regions"/"worlds"/"worldgroups" -> name -> boostKey -> override section)
    private Map<String, Object> boostOverrides = new HashMap<>();

    public EzBoostConfig(JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.logger = plugin.getLogger();
        reload();
    }

    public void reload() {
        // Load and merge all config files
        FileConfiguration config = new MultiFileConfigLoader(
                plugin,
                "settings.yml",
                "limits.yml",
                "worlds.yml",
                "economy.yml",
                "gui.yml",
                "boosts.yml"
        ).loadMerged();
        settings = new Settings(
                config.getBoolean("settings.replace-active-boost", false),
                config.getBoolean("settings.refund-on-fail", true),
                config.getBoolean("settings.keep-boost-on-death", true),
                config.getBoolean("settings.reapply-on-join", true),
                config.getBoolean("settings.send-expired-message", true),
            config.getBoolean("settings.cooldown-per-boost-type", true),
            config.getBoolean("settings.cooldown-per-effect", false)
        );
        topSize = config.getInt("top.size", 10);
        limits = new Limits(
                config.getInt("limits.duration-min", 5),
                config.getInt("limits.duration-max", 3600),
                config.getInt("limits.amplifier-min", 0),
                config.getInt("limits.amplifier-max", 5)
        );
        worldSettings = new WorldSettings(
                config.getStringList("worlds.allow-list"),
                config.getStringList("worlds.deny-list")
        );
        economySettings = new EconomySettings(
            config.getBoolean("economy.enabled", true),
            config.getBoolean("economy.vault", true),
            config.getString("economy.provider-currency", null),
            // Number formatting options (grouping, separators, decimal places)
            config.getBoolean("economy.format.grouping", true),
            config.getString("economy.format.grouping-separator", ","),
            config.getString("economy.format.decimal-separator", "."),
            config.getInt("economy.format.decimal-places", 2)
        );
        guiSettings = loadGuiSettings(config.getConfigurationSection("gui"));
        rawBoosts = config.getConfigurationSection("boosts");
        boosts = loadBoosts(rawBoosts);

        // Load worldgroups (if present)
        worldGroups.clear();
        ConfigurationSection worldGroupsSection = config.getConfigurationSection("worldgroups");
        if (worldGroupsSection != null) {
            for (String group : worldGroupsSection.getKeys(false)) {
                worldGroups.put(group.toLowerCase(Locale.ROOT), worldGroupsSection.getStringList(group));
            }
        }

        // Load boost overrides (if present)
        boostOverrides.clear();
        ConfigurationSection overridesSection = config.getConfigurationSection("overrides");
        if (overridesSection != null) {
            for (String type : List.of("regions", "worlds", "worldgroups")) {
                ConfigurationSection typeSection = overridesSection.getConfigurationSection(type);
                if (typeSection == null) continue;
                Map<String, Object> typeMap = new HashMap<>();
                for (String name : typeSection.getKeys(false)) {
                    typeMap.put(name.toLowerCase(Locale.ROOT), typeSection.getConfigurationSection(name));
                }
                boostOverrides.put(type, typeMap);
            }
        }
    }

    /**
     * Adds a new boost to the configuration and saves it to boosts.yml.
     * @param boost The BoostDefinition to add
     * @return true if added successfully, false if key already exists
     */
    public boolean addBoost(BoostDefinition boost) {
        String key = boost.key().toLowerCase(Locale.ROOT);
        if (boosts.containsKey(key)) {
            return false;
        }
        boosts.put(key, boost);
        saveBoostToFile(boost);
        return true;
    }

    private void saveBoostToFile(BoostDefinition boost) {
        File boostsFile = new File(plugin.getDataFolder(), "boosts.yml");
        FileConfiguration boostsConfig = YamlConfiguration.loadConfiguration(boostsFile);

        String key = boost.key();
        ConfigurationSection boostSection = boostsConfig.createSection("boosts." + key);
        boostSection.set("display-name", boost.displayName());
        boostSection.set("icon", boost.icon().name());
        List<Map<String, Object>> effectsList = new ArrayList<>();
        for (BoostEffect effect : boost.effects()) {
            Map<String, Object> effectMap = new HashMap<>();
            if (effect.type() != null) {
                effectMap.put("type", effect.type().getKey().getKey());
            } else if (effect.customName() != null) {
                effectMap.put("type", effect.customName());
            }
            effectMap.put("amplifier", effect.amplifier());
            effectsList.add(effectMap);
        }
        boostSection.set("effects", effectsList);
        boostSection.set("commands.enable", boost.commands().enable());
        boostSection.set("commands.disable", boost.commands().disable());
        boostSection.set("commands.toggle", boost.commands().toggle());
        boostSection.set("duration", boost.durationSeconds());
        boostSection.set("cooldown", boost.cooldownSeconds());
        boostSection.set("cost", boost.cost());
        boostSection.set("permission", boost.permission());
        boostSection.set("enabled", boost.enabled());
        boostSection.set("revive-enabled", boost.reviveEnabled());
        boostSection.set("revive-hearts", boost.reviveHearts());

        try {
            boostsConfig.save(boostsFile);
        } catch (IOException e) {
            logger.severe("Failed to save boost to boosts.yml: " + e.getMessage());
        }
    }

    /**
     * Returns the effective BoostDefinition for a player in a given world/region, considering region, world, and worldgroup overrides.
     * If an override is present for the region, it is used. Otherwise, world/group/global is checked.
     *
     * @param boostKey The boost key
     * @param worldName The world name
     * @param regionName The WorldGuard region name (null if not in a region)
     * @return The effective BoostDefinition, or null if not found
     */
    public BoostDefinition getEffectiveBoost(String boostKey, String worldName, String regionName) {
        String key = boostKey.toLowerCase(Locale.ROOT);
        BoostDefinition base = boosts.get(key);
        if (base == null) return null;

        // 1. Check region override (highest priority)
        if (regionName != null) {
            Map<String, Object> regionsMap = (Map<String, Object>) boostOverrides.get("regions");
            if (regionsMap != null) {
                ConfigurationSection regionSection = (ConfigurationSection) regionsMap.get(regionName.toLowerCase(Locale.ROOT));
                if (regionSection != null) {
                    ConfigurationSection boostOverride = regionSection.getConfigurationSection(key);
                    if (boostOverride != null) {
                        return mergeBoostOverride(base, boostOverride);
                    }
                }
            }
        }

        // 2. Check world override
        Map<String, Object> worldsMap = (Map<String, Object>) boostOverrides.get("worlds");
        if (worldsMap != null) {
            ConfigurationSection worldSection = (ConfigurationSection) worldsMap.get(worldName.toLowerCase(Locale.ROOT));
            if (worldSection != null) {
                ConfigurationSection boostOverride = worldSection.getConfigurationSection(key);
                if (boostOverride != null) {
                    return mergeBoostOverride(base, boostOverride);
                }
            }
        }

        // 3. Check worldgroup override
        Map<String, Object> groupsMap = (Map<String, Object>) boostOverrides.get("worldgroups");
        if (groupsMap != null) {
            for (Map.Entry<String, List<String>> entry : worldGroups.entrySet()) {
                if (entry.getValue().stream().anyMatch(w -> w.equalsIgnoreCase(worldName))) {
                    ConfigurationSection groupSection = (ConfigurationSection) groupsMap.get(entry.getKey());
                    if (groupSection != null) {
                        ConfigurationSection boostOverride = groupSection.getConfigurationSection(key);
                        if (boostOverride != null) {
                            return mergeBoostOverride(base, boostOverride);
                        }
                    }
                }
            }
        }
        // 4. No override, return base
        return base;
    }

    // Backwards compatibility: world-only version (no region)
    public BoostDefinition getEffectiveBoost(String boostKey, String worldName) {
        return getEffectiveBoost(boostKey, worldName, null);
    }

    /**
     * Merges a boost override section into a base BoostDefinition, replacing only fields present in the override.
     */
    private BoostDefinition mergeBoostOverride(BoostDefinition base, ConfigurationSection override) {
        String displayName = override.contains("display-name") ? override.getString("display-name") : base.displayName();
        Material icon = override.contains("icon") ? resolveMaterial(override.getString("icon"), base.icon()) : base.icon();
        List<BoostEffect> effects = base.effects();
        if (override.contains("effects")) {
            List<Map<?, ?>> effectsConfig = override.getMapList("effects");
            List<BoostEffect> newEffects = new ArrayList<>();
            for (Map<?, ?> entry : effectsConfig) {
                if (entry == null) continue;
                String typeName = Objects.toString(entry.get("type"), "");
                  PotionEffectType type = resolveEffect(typeName);
                if (type == null) continue;
                int amplifier = readInt(entry.get("amplifier"), 0);
                amplifier = clamp(amplifier, limits.amplifierMin(), limits.amplifierMax());
                newEffects.add(new BoostEffect(type, amplifier, null));
            }
            if (!newEffects.isEmpty()) effects = newEffects;
        }
        BoostCommands commands = base.commands();
        if (override.contains("commands")) {
            commands = readBoostCommands(override.getConfigurationSection("commands"));
        }
        int duration = override.contains("duration") ? clamp(override.getInt("duration"), limits.durationMin(), limits.durationMax()) : base.durationSeconds();
        int cooldown = override.contains("cooldown") ? override.getInt("cooldown") : base.cooldownSeconds();
        double cost = override.contains("cost") ? override.getDouble("cost") : base.cost();
        String permission = override.contains("permission") ? override.getString("permission") : base.permission();
        boolean enabled = override.contains("enabled") ? override.getBoolean("enabled") : base.enabled();
        boolean reviveEnabled = override.contains("revive-enabled") ? override.getBoolean("revive-enabled") : base.reviveEnabled();
        double reviveHearts = base.reviveHearts();
        if (override.contains("revive-hearts")) {
            reviveHearts = clamp(override.getDouble("revive-hearts"), MIN_REVIVE_HEARTS, MAX_REVIVE_HEARTS);
        }
        return new BoostDefinition(
                base.key(),
                displayName,
                icon,
                effects,
                commands,
                duration,
                cooldown,
                cost,
                permission,
                enabled,
                reviveEnabled,
                reviveHearts
        );
    }

    public int topSize() {
        return topSize;
    }

    public Settings settings() {
        return settings;
    }

    public Limits limits() {
        return limits;
    }

    public WorldSettings worldSettings() {
        return worldSettings;
    }

    public EconomySettings economySettings() {
        return economySettings;
    }

    public GuiSettings guiSettings() {
        return guiSettings;
    }

    /**
     * Finds an available slot in the GUI for auto-assignment.
     * @return an available slot index, or -1 if none found
     */
    public int findAvailableSlot() {
        if (guiSettings == null) return -1;

        Map<String, Integer> assignedSlots = guiSettings.slots();
        boolean[] occupied = new boolean[guiSettings.size()];
        int maxUsedSlot = 9; // Default to 9 so we skip the first row if empty

        // 1. Mark occupied slots and find the highest one used
        for (Integer slot : assignedSlots.values()) {
            if (slot != null && slot >= 0 && slot < guiSettings.size()) {
                occupied[slot] = true;
                if (slot > maxUsedSlot) {
                    maxUsedSlot = slot;
                }
            }
        }

        // 2. Start looking immediately AFTER the last used slot
        for (int i = maxUsedSlot + 1; i < guiSettings.size(); i++) {
            if (!occupied[i]) {
                return i; // Returns 23 in your case
            }
        }

        // 3. Fallback: If the end is full, search from the start (skipping row 1)
        for (int i = 10; i <= maxUsedSlot; i++) {
            if (!occupied[i]) {
                return i;
            }
        }

        return -1;
    }

    /**
     * Saves a GUI slot for a boost key to the gui.yml configuration file.
     */
    public void saveGuiSlot(String boostKey, int slot) {
        try {
            File guiFile = new File(plugin.getDataFolder(), "gui.yml");
            FileConfiguration guiConfig = YamlConfiguration.loadConfiguration(guiFile);

            // Ensure gui section exists
            if (!guiConfig.contains("gui")) {
                guiConfig.createSection("gui");
            }

            // Ensure slots section exists
            ConfigurationSection guiSection = guiConfig.getConfigurationSection("gui");
            if (guiSection == null) {
                guiSection = guiConfig.createSection("gui");
            }

            if (!guiSection.contains("slots")) {
                guiSection.createSection("slots");
            }

            ConfigurationSection slotsSection = guiSection.getConfigurationSection("slots");
            if (slotsSection == null) {
                slotsSection = guiSection.createSection("slots");
            }

            // Set the slot
            slotsSection.set(boostKey, slot);

            // Save the file
            guiConfig.save(guiFile);

            // Reload GUI settings
            ConfigurationSection guiConfigSection = guiConfig.getConfigurationSection("gui");
            if (guiConfigSection != null) {
                guiSettings = loadGuiSettings(guiConfigSection);
            }

            logger.info("Saved GUI slot " + slot + " for boost '" + boostKey + "'");
        } catch (Exception e) {
            logger.severe("Failed to save GUI slot for boost '" + boostKey + "': " + e.getMessage());
        }
    }

    public Map<String, BoostDefinition> boosts() {
        return boosts;
    }

    public List<String> inspectBoosts(BoostManager manager) {
        return com.skyblockexp.ezboost.diagnostics.BoostDiagnostics.inspect(rawBoosts, limits, name -> {
            if (name.isBlank()) return false;
            try {
                PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)));
                if (type != null || PotionEffectType.getByName(name.toUpperCase(Locale.ROOT)) != null) return true;
            } catch (IllegalArgumentException ignored) {
                // Custom effect names may not be valid Minecraft keys.
            }
            return manager.getCustomEffect(name) != null;
        }, name -> Material.matchMaterial(name.toUpperCase(Locale.ROOT)) != null);
    }

    private GuiSettings loadGuiSettings(ConfigurationSection section) {
        if (section == null) {
            return GuiSettings.disabled();
        }
        boolean enabled = section.getBoolean("enabled", true);
        String title = section.getString("title", "EzBoost");
        int size = Math.max(9, Math.min(54, section.getInt("size", 45)));
        boolean closeOnClick = section.getBoolean("close-on-click", true);
        ConfigurationSection fillerSection = section.getConfigurationSection("filler");
        FillerItem filler = null;
        if (fillerSection != null) {
            Material material = resolveMaterial(fillerSection.getString("material"), Material.BLACK_STAINED_GLASS_PANE);
            String name = fillerSection.getString("name", " ");
            List<String> lore = fillerSection.getStringList("lore");
            filler = new FillerItem(material, name, lore);
        }
        List<String> loreLines = section.getStringList("lore");
        boolean showEffects = section.getBoolean("show-effects", false);
        Map<String, String> status = new HashMap<>();
        ConfigurationSection statusSection = section.getConfigurationSection("status");
        if (statusSection != null) {
            for (String key : statusSection.getKeys(false)) {
                status.put(key.toLowerCase(Locale.ROOT), statusSection.getString(key, ""));
            }
        }
        Map<String, Integer> slots = new HashMap<>();
        ConfigurationSection slotsSection = section.getConfigurationSection("slots");
        if (slotsSection != null) {
            for (String key : slotsSection.getKeys(false)) {
                slots.put(key.toLowerCase(Locale.ROOT), slotsSection.getInt(key));
            }
        }
        return new GuiSettings(enabled, title, size, closeOnClick, filler, loreLines, status, slots, showEffects);
    }

    private Map<String, BoostDefinition> loadBoosts(ConfigurationSection boostsSection) {
        if (boostsSection == null) {
            return Collections.emptyMap();
        }
        Map<String, BoostDefinition> loaded = new LinkedHashMap<>();
        // Get BoostManager instance for custom effect lookup
        BoostManager boostManager = com.skyblockexp.ezboost.api.EzBoostAPI.getBoostManager();
        for (String key : boostsSection.getKeys(false)) {
            ConfigurationSection boostSection = boostsSection.getConfigurationSection(key);
            if (boostSection == null) {
                continue;
            }
            String normalizedKey = key.toLowerCase(Locale.ROOT);
            String displayName = boostSection.getString("display-name", normalizedKey);
            Material icon = resolveMaterial(boostSection.getString("icon"), DEFAULT_ICON);
            List<Map<?, ?>> effectsConfig = boostSection.getMapList("effects");
            List<BoostEffect> effects = new ArrayList<>();
            for (Map<?, ?> entry : effectsConfig) {
                if (entry == null) {
                    continue;
                }
                String typeName = Objects.toString(entry.get("type"), "");
                  PotionEffectType type = resolveEffect(typeName);
                if (type != null) {
                    int amplifier = readInt(entry.get("amplifier"), 0);
                    amplifier = clamp(amplifier, limits.amplifierMin(), limits.amplifierMax());
                    effects.add(new BoostEffect(type, amplifier, null));
                } else if (boostManager != null) {
                    CustomBoostEffect custom = boostManager.getCustomEffect(typeName);
                    if (custom != null) {
                        // Store a BoostEffect with null PotionEffectType and use amplifier as parameter
                        int amplifier = readInt(entry.get("amplifier"), 0);
                        effects.add(new BoostEffect(null, amplifier, typeName));
                        // Optionally, you could wrap or store custom effect info elsewhere for richer support
                    } else {
                        // Custom effect not registered yet - store it anyway for later validation
                        int amplifier = readInt(entry.get("amplifier"), 0);
                        effects.add(new BoostEffect(null, amplifier, typeName));
                        logger.info("EzBoost: Custom effect type '" + typeName + "' for boost " + normalizedKey + " will be validated when boost is applied.");
                    }
                } else {
                    // No BoostManager available - store custom effect anyway
                    int amplifier = readInt(entry.get("amplifier"), 0);
                    effects.add(new BoostEffect(null, amplifier, typeName));
                    logger.info("EzBoost: Custom effect type '" + typeName + "' for boost " + normalizedKey + " will be validated when boost is applied.");
                }
            }
            if (effects.isEmpty()) {
                logger.warning("EzBoost: Boost " + normalizedKey + " has no valid effects and will be skipped.");
                continue;
            }
            BoostCommands commands = readBoostCommands(boostSection);
            int duration = boostSection.getInt("duration", 60);
            duration = clamp(duration, limits.durationMin(), limits.durationMax());
            int cooldown = boostSection.getInt("cooldown", 0);
            double cost = boostSection.getDouble("cost", 0.0);
            String permission = boostSection.getString("permission", null);
            boolean enabled = boostSection.getBoolean("enabled", true);
            boolean reviveEnabled = boostSection.getBoolean("revive-enabled", false);
            double reviveHearts = clamp(boostSection.getDouble("revive-hearts", BoostDefinition.DEFAULT_REVIVE_HEARTS), MIN_REVIVE_HEARTS, MAX_REVIVE_HEARTS);
            loaded.put(normalizedKey, new BoostDefinition(
                    normalizedKey,
                    displayName,
                    icon,
                    effects,
                    commands,
                    duration,
                    cooldown,
                    cost,
                    permission,
                    enabled,
                    reviveEnabled,
                    reviveHearts
            ));
        }
        return loaded;
    }

    private BoostCommands readBoostCommands(ConfigurationSection boostSection) {
        List<String> enable = boostSection.getStringList("commands.enable");
        List<String> disable = boostSection.getStringList("commands.disable");
        List<String> toggle = boostSection.getStringList("commands.toggle");
        if (boostSection.isList("commands")) {
            toggle = boostSection.getStringList("commands");
        }
        return new BoostCommands(enable, disable, toggle);
    }
    /**
     * Returns the world group name for a given world, or null if not found.
     */
    public String getWorldGroup(String worldName) {
        for (Map.Entry<String, List<String>> entry : worldGroups.entrySet()) {
            if (entry.getValue().stream().anyMatch(w -> w.equalsIgnoreCase(worldName))) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static PotionEffectType resolveEffect(String name) {
        if (name == null || name.isBlank()) return null;
        try {
            PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)));
            return type != null ? type : PotionEffectType.getByName(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private Material resolveMaterial(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material material = Material.matchMaterial(name.toUpperCase(Locale.ROOT));
        if (material == null) {
            logger.warning("EzBoost: Invalid material '" + name + "', using " + fallback + ".");
            return fallback;
        }
        return material;
    }

    private int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    private double clamp(double value, double min, double max) {
        return Math.min(Math.max(value, min), max);
    }

    private int readInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public record Settings(boolean replaceActiveBoost,
                           boolean refundOnFail,
                           boolean keepBoostOnDeath,
                           boolean reapplyOnJoin,
                           boolean sendExpiredMessage,
                           boolean cooldownPerBoostType,
                           boolean cooldownPerEffect) {
    }

    public record Limits(int durationMin, int durationMax, int amplifierMin, int amplifierMax) {
    }

    public record WorldSettings(List<String> allowList, List<String> denyList) {
        public boolean isAllowed(String worldName) {
            String normalized = worldName.toLowerCase(Locale.ROOT);
            if (!allowList.isEmpty()) {
                boolean allowed = allowList.stream()
                        .map(name -> name.toLowerCase(Locale.ROOT))
                        .anyMatch(name -> name.equals(normalized));
                if (!allowed) {
                    return false;
                }
            }
            return denyList.stream()
                    .map(name -> name.toLowerCase(Locale.ROOT))
                    .noneMatch(name -> name.equals(normalized));
        }
    }

    public record EconomySettings(boolean enabled,
                                   boolean vaultEnabled,
                                   String providerCurrency,
                                   boolean groupingEnabled,
                                   String groupingSeparator,
                                   String decimalSeparator,
                                   int decimalPlaces) {
    }

    public record FillerItem(Material material, String name, List<String> lore) {
    }

    public record GuiSettings(boolean enabled,
                              String title,
                              int size,
                              boolean closeOnClick,
                              FillerItem filler,
                              List<String> loreLines,
                              Map<String, String> statusLabels,
                              Map<String, Integer> slots,
                              boolean showEffects) {
        public static GuiSettings disabled() {
            return new GuiSettings(false, "EzBoost", 9, true, null, List.of(), Map.of(), Map.of(), false);
        }

        public String status(String key, String fallback) {
            return statusLabels.getOrDefault(key, fallback);
        }
    }
}
