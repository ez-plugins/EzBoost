package com.skyblockexp.ezboost.config;

import java.nio.file.Files;
import java.nio.file.Path;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MessagesTest {
    @TempDir Path directory;

    @Test
    void rendersTagsAndReloadsMessagesAndActionbarSettings() throws Exception {
        Files.writeString(directory.resolve("messages.yml"), """
                prefix: "<gold>[Boost]</gold> "
                hello: "<green>Hello <player></green>"
                actionbar:
                  enabled: true
                  format: "<aqua><boost> <time>s</aqua>"
                """);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        Messages messages = new Messages(plugin);
        String rendered = messages.message("hello", Placeholder.unparsed("player", "Alex"));
        assertTrue(rendered.contains("[Boost]"));
        assertTrue(rendered.contains("Hello Alex"));
        assertTrue(messages.actionbarEnabled());
        assertTrue(messages.actionbar("Speed", 30).contains("Speed 30s"));
        Files.writeString(directory.resolve("messages.yml"), "prefix: ''\nhello: 'Updated'\n");
        messages.reload();
        assertFalse(messages.actionbarEnabled());
        assertEquals("Updated", messages.message("hello"));
    }
}
