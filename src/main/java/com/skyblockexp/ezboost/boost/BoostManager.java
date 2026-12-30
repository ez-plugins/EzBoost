package com.skyblockexp.ezboost.boost;

import java.util.ArrayList;

import com.skyblockexp.ezboost.config.EzBoostConfig;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.economy.EconomyService;
import com.skyblockexp.ezboost.event.BoostEndEvent;
import com.skyblockexp.ezboost.event.BoostStartEvent;
import com.skyblockexp.ezboost.storage.BoostLeaderboard;
import com.skyblockexp.ezboost.storage.EzBoostRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import com.skyblockexp.ezboost.FoliaScheduler;

import java.util.concurrent.ConcurrentMap;
import java.util.Collections;
import com.skyblockexp.ezboost.boost.CustomBoostEffect;
import com.skyblockexp.ezboost.economy.CurrencyFormatter;

public final class BoostManager {
    private com.skyblockexp.ezboost.gameplay.GameplayBoosts gameplay;

    public void setGameplay(com.skyblockexp.ezboost.gameplay.GameplayBoosts gameplay) {
        this.gameplay = gameplay;
    }

    public com.skyblockexp.ezboost.gameplay.GameplayBoosts gameplay() {
        return gameplay;
    }

    public void autoActivate(Player player) {
        if (gameplay == null || getActiveBoostKey(player) != null) return;
        for (String key : gameplay.settings().autoActivate()) {
            if (activate(player, key, ActivationSource.AUTO)) return;
        }
    }
    private static final String GLOBAL_COOLDOWN_KEY = "global";
    private static final int DURATION_SLACK_TICKS = 40;
    private final JavaPlugin plugin;
    private EzBoostConfig config;
    private Messages messages;
    private EconomyService economyService;
    private final EzBoostRepository storage;
    private BoostLeaderboard leaderboard;
    private final Logger logger;
    private final Map<UUID, BoostState> states = new ConcurrentHashMap<>();
    private final Map<UUID, FoliaScheduler.TaskHandle> expiryTasks = new ConcurrentHashMap<>();
    private final Map<UUID, FoliaScheduler.TaskHandle> actionbarTasks = new ConcurrentHashMap<>();
    private CurrencyFormatter currencyFormatter;
    /** Runs storage writes. The plugin supplies a single background thread; the default runs inline. */
    private Executor storageExecutor = Runnable::run;
    private String storageDescription = "data.yml (file)";
    /** Potion effects this manager applied, used to tell them apart from beacon and potion effects. */
    private final Map<UUID, Map<PotionEffectType, AppliedEffect>> appliedEffects = new ConcurrentHashMap<>();
    /** Players whose disable commands already ran because they quit. */
    private final Set<UUID> commandsSuspended = ConcurrentHashMap.newKeySet();

    private record AppliedEffect(int durationTicks, int appliedAtTick) {}

    // Custom effect registry
    private final ConcurrentMap<String, CustomBoostEffect> customEffects = new ConcurrentHashMap<>();
    /**
     * Register a custom boost effect from another plugin.
     * @param effect CustomBoostEffect implementation
     * @return true if registered, false if name already exists
     */
    public boolean registerCustomEffect(CustomBoostEffect effect) {
        Objects.requireNonNull(effect, "effect");
        String name = effect.getName().toLowerCase(Locale.ROOT);
        if (customEffects.containsKey(name)) {
            return false;
        }
        customEffects.put(name, effect);
        logger.info("Registered custom boost effect: " + name);
        return true;
    }

    /**
     * Adds a new boost dynamically and persists it to config.
     * @param boost The BoostDefinition to add
     * @return true if added successfully, false if key already exists
     */
    public boolean addBoost(BoostDefinition boost) {
        return config.addBoost(boost);
    }

    /**
     * Get a registered custom effect by name.
     */
    public CustomBoostEffect getCustomEffect(String name) {
        return customEffects.get(name.toLowerCase(Locale.ROOT));
    }

    /**
     * List all registered custom effects.
     */
    public Map<String, CustomBoostEffect> getCustomEffects() {
        return Collections.unmodifiableMap(customEffects);
    }

    public BoostManager(JavaPlugin plugin,
            EzBoostConfig config,
            Messages messages,
            EconomyService economyService,
            EzBoostRepository storage) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.config = config; // Allow null initially
        this.messages = Objects.requireNonNull(messages, "messages");
        this.economyService = Objects.requireNonNull(economyService, "economyService");
        this.storage = Objects.requireNonNull(storage, "storage");
        this.logger = plugin.getLogger();
        this.currencyFormatter = new CurrencyFormatter(config);
    }

    // Info accessors used by admin commands
    public List<String> diagnostics(Player player) {
        if (config == null) return List.of("Configuration is not loaded. Check the server log.");
        List<String> issues = new ArrayList<>(config.inspectBoosts(this));
        if (player != null && !player.hasPermission("ezboost.use")) {
            issues.add(player.getName() + ": grant ezboost.use to allow boost access.");
        }
        for (BoostDefinition boost : config.boosts().values()) {
            if (!boost.enabled()) continue;
            if (boost.cost() > 0) {
                if (!config.economySettings().enabled()) {
                    issues.add(boost.key() + ": cost is set but economy is disabled. Enable economy in economy.yml or set cost to 0.");
                } else if (!config.economySettings().vaultEnabled()) {
                    issues.add(boost.key() + ": Vault integration is disabled. Enable economy.vault or set cost to 0.");
                } else if (!economyService.isAvailable()) {
                    issues.add(boost.key() + ": Vault economy unavailable. Install Vault and an economy provider, then reload.");
                }
            }
            if (player != null && boost.permission() != null && !boost.permission().isBlank()
                    && !player.hasPermission(boost.permission())) {
                issues.add(player.getName() + ": lacks " + boost.permission() + " for " + boost.key()
                        + ". Grant the permission if access is intended.");
            }
        }
        return issues;
    }

    public int totalBoostCount() {
        return config == null ? 0 : config.boosts().size();
    }

    /** Number of players listed by {@code /boost top}. */
    public int topSize() {
        return config == null || config.topSize() < 1 ? 10 : config.topSize();
    }

    /** Sets the storage backend name shown by the about commands. */
    public void setStorageDescription(String storageDescription) {
        this.storageDescription = Objects.requireNonNull(storageDescription, "storageDescription");
    }

    public String storageDescription() {
        return storageDescription;
    }

    public boolean replaceActiveBoostEnabled() {
        return config != null && config.settings().replaceActiveBoost();
    }

    public boolean refundOnFailEnabled() {
        return config != null && config.settings().refundOnFail();
    }

    public boolean keepBoostOnDeathEnabled() {
        return config != null && config.settings().keepBoostOnDeath();
    }

    public boolean reapplyOnJoinEnabled() {
        return config != null && config.settings().reapplyOnJoin();
    }

    public boolean sendExpiredMessageEnabled() {
        return config != null && config.settings().sendExpiredMessage();
    }

    public boolean cooldownPerBoostTypeEnabled() {
        return config != null && config.settings().cooldownPerBoostType();
    }

    public boolean economyEnabledInConfig() {
        return config != null && config.economySettings() != null && config.economySettings().enabled();
    }

    public boolean vaultHookAvailable() {
        return economyService != null && economyService.isAvailable();
    }

    public int limitsDurationMin() {
        return config == null ? 0 : config.limits().durationMin();
    }

    public int limitsDurationMax() {
        return config == null ? 0 : config.limits().durationMax();
    }

    public int limitsAmplifierMin() {
        return config == null ? 0 : config.limits().amplifierMin();
    }

    public int limitsAmplifierMax() {
        return config == null ? 0 : config.limits().amplifierMax();
    }

    public void loadStates() {
        states.clear();
        states.putAll(storage.load());
        for (Player player : Bukkit.getOnlinePlayers()) {
            handleJoin(player);
        }
    }

    /** Saves every loaded player on the calling thread. Used on shutdown. */
    public void saveStates() {
        storage.save(states);
    }

    /** Sets where storage writes run. A single thread keeps them in order. */
    public void setStorageExecutor(Executor storageExecutor) {
        this.storageExecutor = Objects.requireNonNull(storageExecutor, "storageExecutor");
    }

    private void savePlayer(UUID uuid) {
        BoostState state = states.get(uuid);
        if (state == null) return;
        BoostState snapshot = state.copy();
        storageExecutor.execute(() -> storage.saveState(uuid, snapshot));
    }

    /** Runs disable commands for online players when the server or plugin shuts down. */
    public void shutdown() {
        // Folia cannot schedule commands once the plugin is disabling.
        if (FoliaScheduler.FOLIA) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            suspendCommands(player);
        }
    }

    public void reload(EzBoostConfig config, Messages messages, EconomyService economyService) {
        this.config = config;
        this.messages = messages;
        this.economyService = economyService;
        this.currencyFormatter = new CurrencyFormatter(config);
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshPlayer(player);
        }
    }


    /**
     * Returns the effective BoostDefinition for a player in their current world, considering overrides.
     */
    public Optional<BoostDefinition> getBoost(String key, Player player) {
        if (key == null || player == null) {
            return Optional.empty();
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition def = config.getEffectiveBoost(key, player.getWorld().getName(), region);
        return Optional.ofNullable(def);
    }


    /**
     * Returns the effective boost map for a player in their current world, considering overrides.
     */
    public Map<String, BoostDefinition> getBoosts(Player player) {
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        Map<String, BoostDefinition> result = new HashMap<>();
        for (String key : config.boosts().keySet()) {
            BoostDefinition def = config.getEffectiveBoost(key, player.getWorld().getName(), region);
            if (def != null) {
                result.put(key, def);
            }
        }
        return result;
    }

    public boolean isActive(Player player, String boostKey) {
        BoostState state = states.get(player.getUniqueId());
        return state != null && boostKey.equalsIgnoreCase(state.activeBoostKey()) && state.endTimestamp() > System.currentTimeMillis();
    }

    /**
     * Returns the active boost key for the player, or {@code null} if no boost is currently active.
     */
    public String getActiveBoostKey(Player player) {
        BoostState state = states.get(player.getUniqueId());
        if (state == null || state.activeBoostKey() == null) return null;
        return state.endTimestamp() > System.currentTimeMillis() ? state.activeBoostKey() : null;
    }

    /**
     * Returns the remaining duration of the player's active boost in seconds, or {@code 0} if none.
     */
    public long getActiveBoostTimeRemaining(Player player) {
        BoostState state = states.get(player.getUniqueId());
        if (state == null || state.activeBoostKey() == null) return 0L;
        return Math.max(0L, (state.endTimestamp() - System.currentTimeMillis()) / 1000L);
    }

    public long getCooldownRemaining(Player player, String boostKey) {
        BoostState state = states.get(player.getUniqueId());
        if (state == null) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        // If per-effect cooldowns are enabled, compute the maximum remaining across effects for the effective boost
        if (config.settings().cooldownPerEffect()) {
            Optional<BoostDefinition> def = getBoost(boostKey, player);
            if (def.isPresent()) {
                long maxRem = 0L;
                for (BoostEffect effect : def.get().effects()) {
                    long end = state.cooldownEnd(effectCooldownKey(effect));
                    long rem = Math.max(0L, (end - now) / 1000L);
                    if (rem > maxRem) maxRem = rem;
                }
                // fallback to boost-level key as well
                long boostRem = Math.max(0L, (state.cooldownEnd(cooldownKey(boostKey)) - now) / 1000L);
                return Math.max(maxRem, boostRem);
            }
        }
        long remaining = state.cooldownEnd(cooldownKey(boostKey)) - now;
        return Math.max(0L, remaining / 1000L);
    }

    /**
     * Returns remaining cooldown in seconds for a specific effect for the given player.
     * Returns 0 if no cooldown is present.
     */
    public long getCooldownRemainingForEffect(Player player, BoostEffect effect) {
        if (player == null || effect == null) return 0L;
        BoostState state = states.get(player.getUniqueId());
        if (state == null) return 0L;
        long now = System.currentTimeMillis();
        long end = state.cooldownEnd(effectCooldownKey(effect));
        long rem = Math.max(0L, (end - now) / 1000L);
        return rem;
    }


    public boolean activate(Player player, String boostKey, ActivationSource source) {
        Optional<BoostDefinition> definition = getBoost(boostKey, player);
        if (definition.isEmpty()) {
            player.sendMessage(messages.message("boost-not-found"));
            return false;
        }
        return activate(player, definition.get(), source);
    }

    public boolean activate(Player player, BoostDefinition boost, ActivationSource source) {
        // Always use the effective boost for the player's world/region
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition effective = config.getEffectiveBoost(boost.key(), player.getWorld().getName(), region);
        if (effective == null) {
            player.sendMessage(messages.message("boost-not-found"));
            return false;
        }
        if (!effective.enabled()) {
            player.sendMessage(messages.message("boost-disabled"));
            return false;
        }
        if (!config.worldSettings().isAllowed(player.getWorld().getName())) {
            player.sendMessage(messages.message("world-blocked"));
            return false;
        }
        if (effective.permission() != null && !effective.permission().isBlank() && !player.hasPermission(effective.permission())) {
            player.sendMessage(messages.message("no-permission"));
            return false;
        }
        BoostState state = states.computeIfAbsent(player.getUniqueId(), id -> new BoostState());
        long now = System.currentTimeMillis();
        boolean replaceActive = false;
        // Only block if the SAME boost type is active
        if (state.activeBoostKey() != null && state.endTimestamp() > now) {
            if (state.activeBoostKey().equalsIgnoreCase(effective.key())) {
                if (source == ActivationSource.TOKEN && gameplay != null && gameplay.settings().extendTokens()) {
                    return extendToken(player, effective, state, now);
                }
                player.sendMessage(messages.message("boost-active"));
                return false;
            }
            if (!config.settings().replaceActiveBoost()) {
                player.sendMessage(messages.message("boost-active"));
                return false;
            }
            replaceActive = true;
        }
        if (!player.hasPermission("ezboost.cooldown.bypass")) {
            if (config.settings().cooldownPerEffect()) {
                for (BoostEffect effect : effective.effects()) {
                    String key = effectCooldownKey(effect);
                    long end = state.cooldownEnd(key);
                    if (end > now) {
                        long remaining = Math.max(0L, (end - now) / 1000L);
                        // Determine a human-friendly effect name
                        String effectName;
                        if (effect.type() != null) {
                            effectName = effect.type().getKey().getKey();
                        } else {
                            CustomBoostEffect custom = customEffects.get(effect.customName().toLowerCase(Locale.ROOT));
                            effectName = custom != null ? custom.getName() : effect.customName();
                        }
                        try {
                            player.sendMessage(messages.message("boost-effect-cooldown",
                                    BoostTagResolvers.forBoost(effective, currencyFormatter),
                                    Placeholder.parsed("time", String.valueOf(remaining)),
                                    Placeholder.parsed("effect", effectName)));
                        } catch (Exception ex) {
                            // Fallback to generic message if key missing
                            player.sendMessage(messages.message("boost-cooldown",
                                    BoostTagResolvers.forBoost(effective, currencyFormatter),
                                    Placeholder.parsed("time", String.valueOf(remaining))));
                        }
                        return false;
                    }
                }
                // also check boost-level fallback
                long cooldownEnd = state.cooldownEnd(cooldownKey(effective.key()));
                if (cooldownEnd > now) {
                    long remaining = Math.max(0L, (cooldownEnd - now) / 1000L);
                    player.sendMessage(messages.message("boost-cooldown",
                            BoostTagResolvers.forBoost(effective, currencyFormatter),
                            Placeholder.parsed("time", String.valueOf(remaining))));
                    return false;
                }
            } else {
                long cooldownEnd = state.cooldownEnd(cooldownKey(effective.key()));
                if (cooldownEnd > now) {
                    long remaining = Math.max(0L, (cooldownEnd - now) / 1000L);
                    player.sendMessage(messages.message("boost-cooldown",
                            BoostTagResolvers.forBoost(effective, currencyFormatter),
                            Placeholder.parsed("time", String.valueOf(remaining))));
                    return false;
                }
            }
        }
        BoostStartEvent startEvent = new BoostStartEvent(player, effective.key(), effective);
        Bukkit.getPluginManager().callEvent(startEvent);
        if (startEvent.isCancelled()) {
            return false;
        }
        double cost = effective.cost();
        EzBoostConfig.EconomySettings economySettings = config.economySettings();
        if (cost > 0.0 && economySettings != null && economySettings.enabled() && !economyService.isAvailable()) {
            player.sendMessage(messages.message("economy-unavailable"));
            logger.warning("EzBoost economy is enabled but Vault is unavailable; blocking boost activation.");
            return false;
        }
        boolean charged = false;
        if (cost > 0.0 && economyService.isAvailable()) {
            EconomyResponse response = economyService.withdraw(player, cost);
            if (!response.transactionSuccess()) {
                player.sendMessage(messages.message("insufficient-funds",
                    BoostTagResolvers.forBoost(effective, currencyFormatter)));
                return false;
            }
            charged = true;
        }
        if (replaceActive) {
            clearActiveBoost(player, state, false);
            player.sendMessage(messages.message("boost-replaced"));
        }
        try {
            applyBoost(player, effective);
        } catch (Exception ex) {
            logger.warning("EzBoost failed to apply boost " + effective.key() + ": " + ex.getMessage());
            if (charged && config.settings().refundOnFail()) {
                economyService.deposit(player, cost);
            }
            return false;
        }
        long endTimestamp = now + (effective.durationSeconds() * 1000L);
        state.setActiveBoost(effective.key(), endTimestamp);
        if (config.settings().cooldownPerEffect()) {
            for (BoostEffect effect : effective.effects()) {
                int seconds = 0;
                if (effect.type() == null) {
                    CustomBoostEffect custom = customEffects.get(effect.customName().toLowerCase(Locale.ROOT));
                    if (custom != null) {
                        seconds = custom.getCooldownSeconds();
                    } else {
                        seconds = effective.cooldownSeconds();
                    }
                } else {
                    seconds = effective.cooldownSeconds();
                }
                if (seconds > 0) {
                    state.setCooldownEnd(effectCooldownKey(effect), now + (seconds * 1000L));
                }
            }
        } else {
            if (effective.cooldownSeconds() > 0) {
                state.setCooldownEnd(cooldownKey(effective.key()), now + (effective.cooldownSeconds() * 1000L));
            }
        }
        scheduleExpiry(player, effective, endTimestamp);
        scheduleActionbar(player, effective);
        runEnableCommands(player, effective);
        player.sendMessage(messages.message("boost-activated", BoostTagResolvers.forBoost(effective, currencyFormatter)));
        if (charged) {
            player.sendMessage(messages.message("cost-charged", BoostTagResolvers.forBoost(effective, currencyFormatter)));
        }
        if (source == ActivationSource.TOKEN) {
            player.sendMessage(messages.message("token-used", BoostTagResolvers.forBoost(effective, currencyFormatter)));
        }
        savePlayer(player.getUniqueId());
        if (leaderboard != null) {
            BoostLeaderboard board = leaderboard;
            UUID uuid = player.getUniqueId();
            String name = player.getName();
            storageExecutor.execute(() -> board.recordPurchase(uuid, name));
        }
        return true;
    }

    /** Inject the leaderboard after construction (avoids circular dependency). */
    public void setLeaderboard(BoostLeaderboard leaderboard) {
        this.leaderboard = leaderboard;
    }

    private boolean extendToken(Player player, BoostDefinition boost, BoostState state, long now) {
        long remaining = Math.max(0, state.endTimestamp() - now);
        long cap = gameplay.settings().maxRemaining() * 1000L;
        if (remaining >= cap) {
            player.sendMessage(messages.message("boost-active"));
            return false;
        }
        BoostStartEvent event = new BoostStartEvent(player, boost.key(), boost);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return false;
        boolean charged = false;
        if (boost.cost() > 0 && config.economySettings().enabled()) {
            if (!economyService.isAvailable() || !economyService.withdraw(player, boost.cost()).transactionSuccess()) {
                player.sendMessage(messages.message("insufficient-funds", BoostTagResolvers.forBoost(boost, currencyFormatter)));
                return false;
            }
            charged = true;
        }
        long duration = Math.min(cap, remaining + boost.durationSeconds() * 1000L);
        try {
            applyBoost(player, boost, (int) ((duration + 999) / 1000));
        } catch (RuntimeException ex) {
            if (charged && config.settings().refundOnFail()) economyService.deposit(player, boost.cost());
            logger.warning("Failed to extend boost " + boost.key() + ": " + ex.getMessage());
            return false;
        }
        state.setActiveBoost(boost.key(), now + duration);
        scheduleExpiry(player, boost, now + duration);
        scheduleActionbar(player, boost);
        savePlayer(player.getUniqueId());
        String extended = messages.plain("boost-extended");
        player.sendMessage(extended == null || extended.isBlank() ? "§aBoost extended."
                : messages.message("boost-extended", BoostTagResolvers.forBoost(boost, currencyFormatter)));
        return true;
    }

    /** Returns the leaderboard, or {@code null} if not yet initialised. */
    public BoostLeaderboard getLeaderboard() {
        return leaderboard;
    }

    public void handleJoin(Player player) {
        BoostState state = states.computeIfAbsent(player.getUniqueId(), id -> new BoostState());
        if (state.activeBoostKey() == null) {
            return;
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition definition = config.getEffectiveBoost(state.activeBoostKey(), player.getWorld().getName(), region);
        long now = System.currentTimeMillis();
        if (definition == null || state.endTimestamp() <= now) {
            // Potion effects pause while offline, so one can outlive the boost.
            if (definition != null) removePotionEffects(player, definition);
            state.clearActiveBoost();
            savePlayer(player.getUniqueId());
            return;
        }
        if (!config.settings().reapplyOnJoin()) {
            return;
        }
        BoostStartEvent startEvent = new BoostStartEvent(player, definition.key(), definition);
        Bukkit.getPluginManager().callEvent(startEvent);
        if (startEvent.isCancelled()) {
            return;
        }
        // Drop the copy saved with the player, which still has its pre-logout duration.
        removePotionEffects(player, definition);
        applyBoost(player, definition, (int) Math.max(1, (state.endTimestamp() - now) / 1000L));
        runEnableCommands(player, definition);
        scheduleExpiry(player, definition, state.endTimestamp());
        scheduleActionbar(player, definition);
    }

    public void handleQuit(Player player) {
        if (gameplay != null) gameplay.suspend(player);
        suspendCommands(player);
        appliedEffects.remove(player.getUniqueId());
        cancelExpiryTask(player.getUniqueId());
        cancelActionbarTask(player.getUniqueId());
    }

    /**
     * Minecraft clears potion effects and abilities on death, so an active boost that
     * survives death has to be applied again.
     */
    public void handleRespawn(Player player) {
        // The player is only placed back in the world after the respawn event returns.
        FoliaScheduler.runEntityTaskLater(plugin, player, () -> restoreBoost(player), 1L);
    }

    private void awaitRespawn(Player player) {
        FoliaScheduler.TaskHandle[] task = new FoliaScheduler.TaskHandle[1];
        task[0] = FoliaScheduler.runEntityTaskTimer(plugin, player, () -> {
            if (player.isOnline() && player.isDead()) return;
            task[0].cancel();
            restoreBoost(player);
        }, 10L, 10L);
    }

    private void restoreBoost(Player player) {
        BoostState state = states.get(player.getUniqueId());
        if (!player.isOnline() || state == null || state.activeBoostKey() == null) return;
        long remaining = state.endTimestamp() - System.currentTimeMillis();
        if (remaining <= 0L) return;
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition definition = config.getEffectiveBoost(state.activeBoostKey(), player.getWorld().getName(), region);
        if (definition == null) return;
        applyBoost(player, definition, (int) Math.max(1, (remaining + 999) / 1000L));
    }

    public void handleDeath(Player player) {
        if (config.settings().keepBoostOnDeath()) {
            // Folia does not fire PlayerRespawnEvent, so watch for the player coming back.
            if (FoliaScheduler.FOLIA) awaitRespawn(player);
            return;
        }
        BoostState state = states.get(player.getUniqueId());
        if (state == null || state.activeBoostKey() == null) {
            return;
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition definition = config.getEffectiveBoost(state.activeBoostKey(), player.getWorld().getName(), region);
        BoostEndEvent endEvent = new BoostEndEvent(player, state.activeBoostKey(), definition);
        Bukkit.getPluginManager().callEvent(endEvent);
        if (!endEvent.isCancelled()) {
            clearActiveBoost(player, state, true);
            savePlayer(player.getUniqueId());
        }
    }

    public boolean consumeReviveIfLethal(Player player, double finalDamage) {
        if (player == null || finalDamage <= 0D) {
            return false;
        }
        if (player.getHealth() - finalDamage > 0D) {
            return false;
        }
        BoostState state = states.get(player.getUniqueId());
        if (state == null || state.activeBoostKey() == null || state.endTimestamp() <= System.currentTimeMillis()) {
            return false;
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition definition = config.getEffectiveBoost(state.activeBoostKey(), player.getWorld().getName(), region);
        if (definition == null || !definition.reviveEnabled()) {
            return false;
        }

        double maxHealth = player.getAttribute(Attribute.MAX_HEALTH) != null
                ? player.getAttribute(Attribute.MAX_HEALTH).getValue()
                : 20D;
        double restoredHealth = Math.min(maxHealth, Math.max(1D, definition.reviveHearts() * 2D));

        clearActiveBoost(player, state, true);
        player.setFireTicks(0);
        player.setHealth(restoredHealth);
        player.setNoDamageTicks(Math.max(player.getNoDamageTicks(), 20));
        if (gameplay != null && definition.effects().stream().anyMatch(e -> "phoenix".equalsIgnoreCase(e.customName()))) {
            player.addPotionEffect(new PotionEffect(org.bukkit.potion.PotionEffectType.REGENERATION,
                    gameplay.settings().phoenixSeconds() * 20, 1));
        }
        savePlayer(player.getUniqueId());
        return true;
    }

    private void refreshPlayer(Player player) {
        BoostState state = states.get(player.getUniqueId());
        if (state == null || state.activeBoostKey() == null) {
            return;
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition definition = config.getEffectiveBoost(state.activeBoostKey(), player.getWorld().getName(), region);
        if (definition == null || !definition.enabled()) {
            BoostEndEvent endEvent = new BoostEndEvent(player, state.activeBoostKey(), definition);
            Bukkit.getPluginManager().callEvent(endEvent);
            if (!endEvent.isCancelled()) {
                clearActiveBoost(player, state, true);
                savePlayer(player.getUniqueId());
            }
        }
    }

    private void applyBoost(Player player, BoostDefinition boost) {
        applyBoost(player, boost, boost.durationSeconds());
    }

    private void applyBoost(Player player, BoostDefinition boost, int durationSeconds) {
        for (BoostEffect effect : boost.effects()) {
            if (effect.type() != null) {
                PotionEffect potionEffect = new PotionEffect(effect.type(), durationSeconds * 20, effect.amplifier(), false, true, true);
                player.addPotionEffect(potionEffect);
                appliedEffects.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>())
                        .put(effect.type(), new AppliedEffect(durationSeconds * 20, player.getTicksLived()));
            } else {
                // Custom effect: look up by name
                CustomBoostEffect custom = customEffects.get(effect.customName().toLowerCase(Locale.ROOT));
                if (custom != null) {
                    custom.apply(player, effect.amplifier());
                }
            }
        }
    }

    private void clearActiveBoost(Player player, BoostState state, boolean silent) {
        String activeKey = state.activeBoostKey();
        if (activeKey == null) {
            return;
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition boost = config.getEffectiveBoost(activeKey, player.getWorld().getName(), region);
        if (boost != null) {
            BoostEndEvent endEvent = new BoostEndEvent(player, activeKey, boost);
            PluginManager pluginManager;
            try {
                pluginManager = Bukkit.getPluginManager();
            } catch (Throwable ignored) {
                pluginManager = null;
            }
            if (pluginManager != null) {
                pluginManager.callEvent(endEvent);
            }
            if (!endEvent.isCancelled()) {
                removePotionEffects(player, boost);
                for (BoostEffect effect : boost.effects()) {
                    if (effect.type() == null) {
                        CustomBoostEffect custom = customEffects.get(effect.customName().toLowerCase(Locale.ROOT));
                        if (custom != null) {
                            custom.remove(player);
                        }
                    }
                }
                if (!commandsSuspended.remove(player.getUniqueId())) {
                    runDisableCommands(player, boost);
                }
                if (!silent && config.settings().sendExpiredMessage()) {
                    player.sendMessage(messages.message("boost-expired", BoostTagResolvers.forBoost(boost, currencyFormatter)));
                }
            }
        }
        state.clearActiveBoost();
        cancelExpiryTask(player.getUniqueId());
        cancelActionbarTask(player.getUniqueId());
    }

    /**
     * Removes the boost's potion effects, leaving any that came from somewhere else:
     * a different strength, a beacon (ambient), or longer than what the boost applied.
     */
    private void removePotionEffects(Player player, BoostDefinition boost) {
        Map<PotionEffectType, AppliedEffect> applied = appliedEffects.get(player.getUniqueId());
        for (BoostEffect effect : boost.effects()) {
            if (effect.type() == null) continue;
            PotionEffect current = player.getPotionEffect(effect.type());
            AppliedEffect record = applied == null ? null : applied.remove(effect.type());
            if (current == null || current.isAmbient() || current.getAmplifier() != effect.amplifier()) continue;
            // Without a record (after a restart or relog), allow up to the longest boost duration.
            long expected = record == null ? longestDurationTicks(boost)
                    : record.durationTicks() - Math.max(0, player.getTicksLived() - record.appliedAtTick());
            if (current.getDuration() < 0 || current.getDuration() > Math.max(0L, expected) + DURATION_SLACK_TICKS) {
                continue;
            }
            player.removePotionEffect(effect.type());
        }
    }

    private long longestDurationTicks(BoostDefinition boost) {
        int seconds = boost.durationSeconds();
        if (gameplay != null && gameplay.settings().extendTokens()) {
            seconds = Math.max(seconds, gameplay.settings().maxRemaining());
        }
        return seconds * 20L;
    }

    private void suspendCommands(Player player) {
        BoostState state = states.get(player.getUniqueId());
        if (state == null || state.activeBoostKey() == null || commandsSuspended.contains(player.getUniqueId())) {
            return;
        }
        String region = WorldGuardHelper.getHighestPriorityRegion(player);
        BoostDefinition boost = config.getEffectiveBoost(state.activeBoostKey(), player.getWorld().getName(), region);
        if (boost == null) return;
        commandsSuspended.add(player.getUniqueId());
        runDisableCommands(player, boost);
    }

    private void scheduleExpiry(Player player, BoostDefinition boost, long endTimestamp) {
        cancelExpiryTask(player.getUniqueId());
        long delayTicks = Math.max(1L, (endTimestamp - System.currentTimeMillis()) / 50L);
        FoliaScheduler.TaskHandle task = FoliaScheduler.runEntityTaskLater(plugin, player, () -> {
            BoostState state = states.get(player.getUniqueId());
            if (state == null || state.activeBoostKey() == null) {
                return;
            }
            if (!boost.key().equalsIgnoreCase(state.activeBoostKey())) {
                return;
            }
            if (state.endTimestamp() != endTimestamp) return;
            clearActiveBoost(player, state, false);
            savePlayer(player.getUniqueId());
        }, delayTicks);
        expiryTasks.put(player.getUniqueId(), task);
    }

    private void scheduleActionbar(Player player, BoostDefinition boost) {
        int warning = gameplay == null ? 0 : gameplay.settings().expiryWarningSeconds();
        if (!messages.actionbarEnabled() && warning == 0) {
            return;
        }
        cancelActionbarTask(player.getUniqueId());
        boolean[] warned = {false};
        FoliaScheduler.TaskHandle task = FoliaScheduler.runEntityTaskTimer(plugin, player, () -> {
            BoostState state = states.get(player.getUniqueId());
            if (state == null || state.activeBoostKey() == null) {
                cancelActionbarTask(player.getUniqueId());
                return;
            }
            long remaining = Math.max(0L, (state.endTimestamp() - System.currentTimeMillis()) / 1000L);
            if (remaining <= 0L) {
                cancelActionbarTask(player.getUniqueId());
                return;
            }
            if (warning > 0 && remaining <= warning && !warned[0]) {
                warned[0] = true;
                String message = messages.plain("boost-expiring", Placeholder.parsed("time", String.valueOf(remaining)));
                player.sendMessage(message.isBlank() ? "§eYour boost expires in " + remaining + "s."
                        : messages.message("boost-expiring", Placeholder.parsed("time", String.valueOf(remaining))));
            }
            if (messages.actionbarEnabled()) sendActionBar(player, messages.actionbar(boost.key(), remaining));
        }, 20L, 20L);
        actionbarTasks.put(player.getUniqueId(), task);
    }

    private void cancelExpiryTask(UUID uuid) {
        FoliaScheduler.TaskHandle task = expiryTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    private void cancelActionbarTask(UUID uuid) {
        FoliaScheduler.TaskHandle task = actionbarTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * Returns the configured CurrencyFormatter.
     */
    public com.skyblockexp.ezboost.economy.CurrencyFormatter currencyFormatter() {
        return this.currencyFormatter;
    }

    /**
     * Check if player can afford the given cost using the configured economy.
     */
    public boolean canAfford(Player player, double cost) {
        if (cost <= 0.0) return true;
        return economyService != null && economyService.isAvailable() && economyService.has(player, cost);
    }

    /**
     * Returns configured provider currency label if set, otherwise null.
     */
    public String currencyLabel() {
        EzBoostConfig.EconomySettings es = config != null ? config.economySettings() : null;
        if (es == null) return null;
        return es.providerCurrency();
    }

    private String cooldownKey(String boostKey) {
        if (boostKey == null) {
            return GLOBAL_COOLDOWN_KEY;
        }
        if (config.settings().cooldownPerBoostType()) {
            return boostKey.toLowerCase(Locale.ROOT);
        }
        return GLOBAL_COOLDOWN_KEY;
    }

    private String effectCooldownKey(BoostEffect effect) {
        if (effect == null) return GLOBAL_COOLDOWN_KEY;
        if (effect.type() != null) {
            String name = effect.type().getKey().getKey();
            return ("effect:potion:" + name).toLowerCase(Locale.ROOT);
        } else {
            String cname = effect.customName() != null ? effect.customName() : "";
            return ("effect:custom:" + cname).toLowerCase(Locale.ROOT);
        }
    }

    @SuppressWarnings("deprecation")
    private void sendActionBar(Player player, String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        player.sendActionBar(message);
    }

    private void runEnableCommands(Player player, BoostDefinition boost) {
        commandsSuspended.remove(player.getUniqueId());
        runCommands(player, boost, boost.commands().enable());
        runCommands(player, boost, boost.commands().toggle());
    }

    private void runDisableCommands(Player player, BoostDefinition boost) {
        runCommands(player, boost, boost.commands().disable());
        runCommands(player, boost, boost.commands().toggle());
    }

    private void runCommands(Player player, BoostDefinition boost, List<String> commands) {
        if (commands == null || commands.isEmpty()) {
            return;
        }
        for (String command : commands) {
            if (command == null || command.isBlank()) {
                continue;
            }
            String parsed = command
                    .replace("{player}", player.getName())
                      .replace("{displayname}", player.getName())
                    .replace("{boost}", boost.key());
            if (FoliaScheduler.FOLIA) {
                FoliaScheduler.runGlobal(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed));
            } else {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsed);
            }
        }
    }

    public enum ActivationSource {
        COMMAND,
        GUI,
        TOKEN,
        AUTO
    }
}
