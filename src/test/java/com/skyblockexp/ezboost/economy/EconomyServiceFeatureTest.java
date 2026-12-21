package com.skyblockexp.ezboost.economy;

import com.skyblockexp.ezboost.config.EzBoostConfig.EconomySettings;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EconomyServiceFeatureTest {
    private EconomyService service;
    private Player player;

    @BeforeEach
    void setUp() {
        var server = MockBukkit.mock();
        player = server.addPlayer();
        service = new EconomyService();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private EconomySettings settings(boolean enabled, boolean vault) {
        return new EconomySettings(enabled, vault, null, true, ",", ".", 2);
    }

    @Test
    void missingOrDisabledProviderFailsSafely() {
        service.setup(settings(true, true));
        assertFalse(service.isAvailable());
        assertFalse(service.has(player, 10));
        assertFalse(service.withdraw(player, 10).transactionSuccess());
        service.deposit(player, 10);
    }

    @Test
    void registeredProviderHandlesTransactionsAndCanBeDisabled() {
        Economy provider = mock(Economy.class);
        var plugin = MockBukkit.createMockPlugin();
        Bukkit.getServicesManager().register(Economy.class, provider, plugin, ServicePriority.Normal);
        when(provider.has(player, 12)).thenReturn(true);
        when(provider.withdrawPlayer(player, 12)).thenReturn(
                new EconomyResponse(12, 88, EconomyResponse.ResponseType.SUCCESS, ""));
        service.setup(settings(true, true));
        assertTrue(service.isAvailable());
        assertTrue(service.has(player, 12));
        assertTrue(service.withdraw(player, 12).transactionSuccess());
        service.deposit(player, 12);
        verify(provider).depositPlayer(player, 12);
        service.setup(settings(true, false));
        assertFalse(service.isAvailable());
        service.setup(settings(false, true));
        assertFalse(service.isAvailable());
    }
}
