package com.skyblockexp.ezboost.update;

import org.junit.jupiter.api.Test;
import com.skyblockexp.ezboost.config.Messages;
import java.lang.reflect.Field;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.java.JavaPlugin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SpigotUpdateCheckerTest {
    @Test
    void comparesNumericVersions() {
        assertTrue(SpigotUpdateChecker.isNewer("2.10.0", "2.9.9"));
        assertFalse(SpigotUpdateChecker.isNewer("2.3.0", "2.3"));
        assertFalse(SpigotUpdateChecker.isNewer("2.2.9", "2.3.0"));
        assertTrue(SpigotUpdateChecker.isNewer("2.3.0", "2.3.0-SNAPSHOT"));
        assertFalse(SpigotUpdateChecker.isNewer("2.3.0-SNAPSHOT", "2.3.0"));
    }

    @Test
    void ignoresInvalidResponses() {
        assertFalse(SpigotUpdateChecker.isNewer(null, "2.3.0"));
        assertFalse(SpigotUpdateChecker.isNewer("<html>Error</html>", "2.3.0"));
        assertFalse(SpigotUpdateChecker.isNewer("", "2.3.0"));
        assertFalse(SpigotUpdateChecker.isNewer("2.4.0", "unknown"));
    }

    @Test
    void onlyPermittedPlayersReceiveCachedUpdates() throws Exception {
        JavaPlugin plugin = mock(JavaPlugin.class);
        PluginDescriptionFile description = mock(PluginDescriptionFile.class);
        when(plugin.getDescription()).thenReturn(description);
        when(description.getVersion()).thenReturn("2.3.0");
        Messages messages = mock(Messages.class);
        when(messages.component(anyString())).thenReturn(Component.text("Download"));
        when(messages.updateMessage(anyString(), anyString(), any(Component.class)))
                .thenReturn(Component.text("Update"));
        SpigotUpdateChecker checker = new SpigotUpdateChecker(plugin, 131146, messages);
        Field latest = SpigotUpdateChecker.class.getDeclaredField("latest");
        latest.setAccessible(true);
        latest.set(checker, "2.4.0");
        Player player = mock(Player.class);
        Player.Spigot spigot = mock(Player.Spigot.class);
        when(player.spigot()).thenReturn(spigot);
        checker.onJoin(player);
        verifyNoInteractions(spigot);
        when(player.hasPermission("ezboost.notify.update")).thenReturn(true);
        checker.onJoin(player);
        verify(spigot).sendMessage(any(net.md_5.bungee.api.chat.BaseComponent.class));
        verify(messages).updateMessage(eq("2.3.0"), eq("2.4.0"), any(Component.class));
    }
}
