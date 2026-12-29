package com.skyblockexp.ezboost.boost;

import com.skyblockexp.ezboost.config.EzBoostConfig;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.economy.EconomyService;
import com.skyblockexp.ezboost.event.BoostStartEvent;
import com.skyblockexp.ezboost.storage.EzBoostRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BoostLifecycleTest {
    private ServerMock server;
    private PlayerMock player;
    private EzBoostConfig config;
    private EconomyService economy;
    private EzBoostRepository repository;
    private BoostManager manager;
    private BoostDefinition speed;
    private JavaPlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        player = server.addPlayer();
        config = mock(EzBoostConfig.class);
        economy = mock(EconomyService.class);
        repository = mock(EzBoostRepository.class);
        Messages messages = mock(Messages.class);
        when(messages.message(anyString(), any(TagResolver[].class))).thenReturn("");
        when(config.settings()).thenReturn(new EzBoostConfig.Settings(false, true, false, true, true, true, false));
        when(config.worldSettings()).thenReturn(new EzBoostConfig.WorldSettings(List.of(), List.of()));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(false, false, null, true, ",", ".", 2));
        speed = boost("speed", true, null, 0);
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null)).thenReturn(speed);
        when(config.boosts()).thenReturn(Map.of("speed", speed));
        manager = new BoostManager(plugin, config, messages, economy, repository);
    }

    private BoostDefinition boost(String key, boolean enabled, String permission, double cost) {
        return new BoostDefinition(key, key, Material.SUGAR,
                List.of(new BoostEffect(PotionEffectType.SPEED, 0, null)),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 120, cost, permission, enabled);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void activationAppliesEffectPersistsAndRejectsDuplicate() {
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertTrue(player.hasPotionEffect(PotionEffectType.SPEED));
        assertTrue(manager.isActive(player, "SPEED"));
        assertEquals("speed", manager.getActiveBoostKey(player));
        assertTrue(manager.getCooldownRemaining(player, "speed") > 0);
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.TOKEN));
        verify(repository, times(1)).saveState(eq(player.getUniqueId()), any());
        manager.handleQuit(player);
    }

    @Test
    void deathClearsEffectButPreservesCooldown() {
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.GUI));
        manager.handleDeath(player);
        assertFalse(manager.isActive(player, "speed"));
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
    }

    @Test
    void rejectsMissingPermissionAndBlockedWorld() {
        BoostDefinition restricted = boost("speed", true, "rank.vip", 0);
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null)).thenReturn(restricted);
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        player.addAttachment(MockBukkit.createMockPlugin(), "rank.vip", true);
        when(config.worldSettings()).thenReturn(new EzBoostConfig.WorldSettings(List.of("other"), List.of()));
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
        verify(repository, never()).saveState(any(), any());
    }

    @Test
    void rejectsDisabledAndMissingBoosts() {
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null))
                .thenReturn(boost("speed", false, null, 0));
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertFalse(manager.activate(player, "missing", BoostManager.ActivationSource.COMMAND));
    }

    @Test
    void unavailableEconomyPreventsPaidActivation() {
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null))
                .thenReturn(boost("speed", true, null, 20));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(true, true, null, true, ",", ".", 2));
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        verify(economy, never()).withdraw(any(), anyDouble());
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
    }

    @Test
    void customEffectRegistrationAndRemovalFollowLifecycle() {
        XpBoostEffect xp = new XpBoostEffect();
        assertTrue(manager.registerCustomEffect(xp));
        assertFalse(manager.registerCustomEffect(xp));
        BoostDefinition custom = new BoostDefinition("xp", "XP", Material.EXPERIENCE_BOTTLE,
                List.of(new BoostEffect(null, 1, "xpboost")),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 0, 0, null, true);
        when(config.getEffectiveBoost("xp", player.getWorld().getName(), null)).thenReturn(custom);
        assertTrue(manager.activate(player, "xp", BoostManager.ActivationSource.COMMAND));
        assertEquals(3, xp.getMultiplier(player));
        manager.handleDeath(player);
        assertEquals(1, xp.getMultiplier(player));
    }

    @Test
    void cancelledStartDoesNotApplyEffectsOrCharge() {
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void cancel(BoostStartEvent event) {
                event.setCancelled(true);
            }
        }, plugin);
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null))
                .thenReturn(boost("speed", true, null, 20));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(true, true, null, true, ",", ".", 2));
        when(economy.isAvailable()).thenReturn(true);
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
        assertFalse(manager.isActive(player, "speed"));
        verify(economy, never()).withdraw(any(), anyDouble());
    }

    @Test
    void failedReplacementKeepsExistingBoost() {
        when(config.settings()).thenReturn(new EzBoostConfig.Settings(true, true, false, true, true, true, false));
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        when(config.getEffectiveBoost("paid", player.getWorld().getName(), null))
                .thenReturn(boost("paid", true, null, 20));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(true, true, null, true, ",", ".", 2));
        assertFalse(manager.activate(player, "paid", BoostManager.ActivationSource.COMMAND));
        assertTrue(manager.isActive(player, "speed"));
        assertTrue(player.hasPotionEffect(PotionEffectType.SPEED));
        manager.handleQuit(player);
    }

    @Test
    void replacementIsRefusedWhenDisabledEvenWithPerBoostCooldowns() {
        when(config.getEffectiveBoost("other", player.getWorld().getName(), null))
                .thenReturn(boost("other", true, null, 0));
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertFalse(manager.activate(player, "other", BoostManager.ActivationSource.COMMAND));
        assertEquals("speed", manager.getActiveBoostKey(player));
        manager.handleQuit(player);
    }

    @Test
    void storageWritesAreQueuedWithASnapshot() {
        List<Runnable> queued = new ArrayList<>();
        manager.setStorageExecutor(queued::add);
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        verify(repository, never()).saveState(any(), any());
        manager.handleDeath(player);
        queued.get(0).run();
        var saved = org.mockito.ArgumentCaptor.forClass(BoostState.class);
        verify(repository).saveState(eq(player.getUniqueId()), saved.capture());
        assertEquals("speed", saved.getValue().activeBoostKey());
    }

    @Test
    void endingABoostKeepsEffectsFromOtherSources() {
        for (PotionEffect other : List.of(
                new PotionEffect(PotionEffectType.SPEED, 200, 0, true, true),
                new PotionEffect(PotionEffectType.SPEED, 200, 1, false, true),
                new PotionEffect(PotionEffectType.SPEED, 9600, 0, false, true))) {
            var target = server.addPlayer();
            when(config.getEffectiveBoost("speed", target.getWorld().getName(), null)).thenReturn(speed);
            assertTrue(manager.activate(target, "speed", BoostManager.ActivationSource.COMMAND));
            target.removePotionEffect(PotionEffectType.SPEED);
            target.addPotionEffect(other);
            manager.handleDeath(target);
            assertTrue(target.hasPotionEffect(PotionEffectType.SPEED), other.toString());
        }
    }

    @Test
    void rejoinReplacesTheSavedEffectAndRebalancesCommands() {
        List<String> ran = recordCommands();
        useCommandBoost();
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        manager.handleQuit(player);
        manager.handleJoin(player);
        assertEquals(List.of("on", "off", "on"), ran);
        manager.handleDeath(player);
        assertEquals(List.of("on", "off", "on", "off"), ran);
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
    }

    @Test
    void activationRecordsThePurchaseOnTheLeaderboard() {
        var leaderboard = mock(com.skyblockexp.ezboost.storage.BoostLeaderboard.class);
        manager.setLeaderboard(leaderboard);
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        verify(leaderboard).recordPurchase(player.getUniqueId(), player.getName());
        manager.handleQuit(player);
    }

    @Test
    void shutdownRunsDisableCommandsOnceForOnlinePlayers() {
        List<String> ran = recordCommands();
        useCommandBoost();
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        manager.shutdown();
        manager.handleQuit(player);
        assertEquals(List.of("on", "off"), ran);
    }

    @Test
    void joiningAfterExpiryRemovesTheEffectSavedWithThePlayer() {
        BoostState state = new BoostState();
        state.setActiveBoost("speed", System.currentTimeMillis() - 1_000);
        when(repository.load()).thenReturn(Map.of(player.getUniqueId(), state));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 600, 0, false, true));
        manager.loadStates();
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
        verify(repository).saveState(eq(player.getUniqueId()), any());
    }

    @Test
    void rejoinRemovesAnEffectExtendedByTokensBeyondTheBoostDuration() {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("max-remaining-seconds", 600);
        yaml.set("extend-tokens", true);
        manager.setGameplay(new com.skyblockexp.ezboost.gameplay.GameplayBoosts(plugin,
                com.skyblockexp.ezboost.gameplay.GameplaySettings.read(yaml)));
        BoostState state = new BoostState();
        state.setActiveBoost("speed", System.currentTimeMillis() + 30_000);
        when(repository.load()).thenReturn(Map.of(player.getUniqueId(), state));
        // Saved with the player: longer than the 60 second boost, within the token cap.
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 6000, 0, false, true));
        manager.loadStates();
        assertTrue(player.getPotionEffect(PotionEffectType.SPEED).getDuration() <= 600);
        manager.handleQuit(player);
    }

    @Test
    void reviveSavesTheClearedState() {
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null)).thenReturn(
                new BoostDefinition("speed", "speed", Material.SUGAR, speed.effects(),
                        new BoostCommands(List.of(), List.of(), List.of()), 60, 0, 0, null, true, true, 4.0));
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertTrue(manager.consumeReviveIfLethal(player, 100));
        verify(repository, times(2)).saveState(eq(player.getUniqueId()), any());
    }

    @Test
    void tokenExtensionUsesTheConfiguredMessage() {
        Messages messages = mock(Messages.class);
        when(messages.message(anyString(), any(TagResolver[].class))).thenReturn("");
        when(messages.plain(eq("boost-extended"), any(TagResolver[].class))).thenReturn("custom");
        when(messages.message(eq("boost-extended"), any(TagResolver[].class))).thenReturn("custom");
        var configured = new BoostManager(plugin, config, messages, economy, repository);
        configured.setGameplay(new com.skyblockexp.ezboost.gameplay.GameplayBoosts(plugin,
                com.skyblockexp.ezboost.gameplay.GameplaySettings.read(
                        new org.bukkit.configuration.file.YamlConfiguration())));
        assertTrue(configured.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertTrue(configured.activate(player, "speed", BoostManager.ActivationSource.TOKEN));
        verify(messages).message(eq("boost-extended"), any(TagResolver[].class));
        configured.handleQuit(player);
    }

    private List<String> recordCommands() {
        List<String> ran = new ArrayList<>();
        server.getCommandMap().register("test", new org.bukkit.command.Command("mark") {
            @Override
            public boolean execute(org.bukkit.command.CommandSender sender, String label, String[] args) {
                ran.add(args[0]);
                return true;
            }
        });
        return ran;
    }

    private void useCommandBoost() {
        var withCommands = new BoostDefinition("speed", "speed", Material.SUGAR, speed.effects(),
                new BoostCommands(List.of("mark on"), List.of("mark off"), List.of()), 60, 0, 0, null, true);
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null)).thenReturn(withCommands);
    }

    @Test
    void expiryTaskClearsStateAndEffect() {
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        server.getScheduler().performTicks(1201);
        assertNull(manager.getActiveBoostKey(player));
        assertFalse(player.hasPotionEffect(PotionEffectType.SPEED));
        assertTrue(manager.getCooldownRemaining(player, "speed") > 0);
    }

    @Test
    void restoresPersistedBoostOnJoin() {
        BoostState state = new BoostState();
        state.setActiveBoost("speed", System.currentTimeMillis() + 30_000);
        when(repository.load()).thenReturn(Map.of(player.getUniqueId(), state));
        manager.loadStates();
        assertEquals("speed", manager.getActiveBoostKey(player));
        assertTrue(player.hasPotionEffect(PotionEffectType.SPEED));
        manager.handleQuit(player);
    }

    @Test
    void effectCooldownBlocksAnotherBoostWithSameEffect() {
        when(config.settings()).thenReturn(new EzBoostConfig.Settings(false, true, false, true, true, true, true));
        when(config.getEffectiveBoost("other", player.getWorld().getName(), null))
                .thenReturn(boost("other", true, null, 0));
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        manager.handleDeath(player);
        assertFalse(manager.activate(player, "other", BoostManager.ActivationSource.COMMAND));
        assertTrue(manager.getCooldownRemainingForEffect(player, speed.effects().get(0)) > 0);
    }

    @Test
    void diagnosticsReportsPermissionsAndAllEconomyConfigurations() {
        var paid = boost("speed", true, "rank.vip", 20);
        when(config.boosts()).thenReturn(Map.of("speed", paid, "disabled", boost("disabled", false, null, 20)));
        when(config.inspectBoosts(manager)).thenReturn(List.of("Invalid effect"));
        player.addAttachment(plugin, "ezboost.use", false);
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(false, false, null, true, ",", ".", 2));
        var issues = manager.diagnostics(player);
        assertTrue(issues.contains("Invalid effect"));
        assertTrue(issues.stream().anyMatch(s -> s.contains("ezboost.use")));
        assertTrue(issues.stream().anyMatch(s -> s.contains("rank.vip")));
        assertTrue(issues.stream().anyMatch(s -> s.contains("economy is disabled")));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(true, false, null, true, ",", ".", 2));
        assertTrue(manager.diagnostics(null).stream().anyMatch(s -> s.contains("Vault integration is disabled")));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(true, true, null, true, ",", ".", 2));
        assertTrue(manager.diagnostics(null).stream().anyMatch(s -> s.contains("Vault economy unavailable")));
        when(economy.isAvailable()).thenReturn(true);
        assertEquals(List.of("Invalid effect"), manager.diagnostics(null));
        var unloaded = new BoostManager(plugin, null, mock(Messages.class), economy, repository);
        assertTrue(unloaded.diagnostics(null).get(0).contains("not loaded"));
    }

    @Test
    void autoActivationSkipsUnavailableAndKeepsExistingBoost() {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("auto-activate", List.of("missing", "speed"));
        var gameplay = new com.skyblockexp.ezboost.gameplay.GameplayBoosts(plugin,
                com.skyblockexp.ezboost.gameplay.GameplaySettings.read(yaml));
        manager.setGameplay(gameplay);
        manager.autoActivate(player);
        assertEquals("speed", manager.getActiveBoostKey(player));
        manager.autoActivate(player);
        verify(repository, times(1)).saveState(eq(player.getUniqueId()), any());
        manager.handleQuit(player);
    }

    @Test
    void tokenExtendsActiveBoostUpToConfiguredCap() {
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("max-remaining-seconds", 90);
        var gameplay = new com.skyblockexp.ezboost.gameplay.GameplayBoosts(plugin,
                com.skyblockexp.ezboost.gameplay.GameplaySettings.read(yaml));
        manager.setGameplay(gameplay);
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.TOKEN));
        assertTrue(manager.getActiveBoostTimeRemaining(player) <= 90);
        yaml.set("max-remaining-seconds", 50);
        gameplay.reload(com.skyblockexp.ezboost.gameplay.GameplaySettings.read(yaml), world -> true);
        assertFalse(manager.activate(player, "speed", BoostManager.ActivationSource.TOKEN));
        manager.handleQuit(player);
    }
}
