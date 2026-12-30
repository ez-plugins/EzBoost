package com.skyblockexp.ezboost.boost;

import com.skyblockexp.ezboost.config.EzBoostConfig;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.economy.EconomyService;
import com.skyblockexp.ezboost.listener.BoostPlayerListener;
import com.skyblockexp.ezboost.storage.EzBoostRepository;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BoostRespawnTest {
    private ServerMock server;
    private PlayerMock player;
    private BoostManager manager;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        var plugin = MockBukkit.createMockPlugin();
        player = server.addPlayer();
        EzBoostConfig config = mock(EzBoostConfig.class);
        Messages messages = mock(Messages.class);
        when(messages.message(anyString(), any(TagResolver[].class))).thenReturn("");
        when(config.settings()).thenReturn(new EzBoostConfig.Settings(false, true, true, true, true, true, false));
        when(config.worldSettings()).thenReturn(new EzBoostConfig.WorldSettings(List.of(), List.of()));
        when(config.economySettings()).thenReturn(new EzBoostConfig.EconomySettings(false, false, null, true, ",", ".", 2));
        BoostDefinition speed = new BoostDefinition("speed", "speed", Material.SUGAR,
                List.of(new BoostEffect(PotionEffectType.SPEED, 1, null)),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 120, 0, null, true);
        when(config.getEffectiveBoost("speed", player.getWorld().getName(), null)).thenReturn(speed);
        when(config.boosts()).thenReturn(Map.of("speed", speed));
        manager = new BoostManager(plugin, config, messages, mock(EconomyService.class), mock(EzBoostRepository.class));
        server.getPluginManager().registerEvents(new BoostPlayerListener(manager), plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void keptBoostIsAppliedAgainAfterRespawn() {
        assertTrue(manager.activate(player, "speed", BoostManager.ActivationSource.COMMAND));
        manager.handleDeath(player);
        player.removePotionEffect(PotionEffectType.SPEED); // the server does this on death

        manager.handleRespawn(player);
        server.getScheduler().performTicks(2);

        var effect = player.getPotionEffect(PotionEffectType.SPEED);
        assertNotNull(effect);
        assertEquals(1, effect.getAmplifier());
        assertTrue(effect.getDuration() <= 60 * 20);
    }

    @Test
    void respawnWithoutAnActiveBoostAppliesNothing() {
        manager.handleRespawn(player);
        server.getScheduler().performTicks(2);
        assertTrue(player.getActivePotionEffects().isEmpty());
    }
}
