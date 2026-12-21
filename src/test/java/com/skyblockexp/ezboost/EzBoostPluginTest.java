package com.skyblockexp.ezboost;

import com.skyblockexp.ezboost.update.SpigotUpdateChecker;
import org.bstats.bukkit.Metrics;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EzBoostPluginTest {
    @Test
    void enablesReloadsAndDisablesWithBundledConfiguration() {
        MockBukkit.mock();
        try (var metrics = mockConstruction(Metrics.class);
             var updates = mockConstruction(SpigotUpdateChecker.class)) {
            var plugin = MockBukkit.load(EzBoostPlugin.class);
            assertTrue(plugin.isEnabled());
            assertNotNull(plugin.getCommand("boost").getExecutor());
            assertNotNull(plugin.getCommand("ezboost").getTabCompleter());
            assertTrue(new java.io.File(plugin.getDataFolder(), "gameplay.yml").isFile());
            verify(updates.constructed().get(0)).checkForUpdates();
            plugin.reloadPlugin();
            MockBukkit.getMock().getPluginManager().disablePlugin(plugin);
            assertFalse(plugin.isEnabled());
        } finally {
            MockBukkit.unmock();
        }
    }
}
