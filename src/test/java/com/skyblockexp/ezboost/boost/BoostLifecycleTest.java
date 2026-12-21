package com.skyblockexp.ezboost.boost;

import com.skyblockexp.ezboost.config.EzBoostConfig;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.economy.EconomyService;
import com.skyblockexp.ezboost.event.BoostStartEvent;
import com.skyblockexp.ezboost.storage.EzBoostRepository;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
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
        verify(repository, times(1)).save(anyMap());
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
        verify(repository, never()).save(anyMap());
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
}
