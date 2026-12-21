package com.skyblockexp.ezboost.config;

import com.skyblockexp.ezboost.boost.BoostDefinition;
import com.skyblockexp.ezboost.boost.BoostCommands;
import com.skyblockexp.ezboost.boost.BoostEffect;
import java.util.List;
import org.bukkit.Material;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BoostConfigurationFeatureTest {
    @TempDir Path directory;
    private EzBoostConfig config;

    @BeforeEach
    void setUp() throws Exception {
        MockBukkit.mock();
        for (String file : new String[]{"settings.yml", "limits.yml", "worlds.yml", "economy.yml", "gui.yml"}) {
            Files.writeString(directory.resolve(file), "");
        }
        Files.writeString(directory.resolve("boosts.yml"), """
                boosts:
                  speed:
                    icon: SUGAR
                    effects:
                      - type: SPEED
                        amplifier: 1
                    duration: 60
                    cooldown: 30
                worldgroups:
                  survival: [world, groupworld]
                overrides:
                  worldgroups:
                    survival:
                      speed:
                        duration: 90
                  worlds:
                    world:
                      speed:
                        duration: 120
                  regions:
                    spawn:
                      speed:
                        enabled: false
                """);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        config = new EzBoostConfig(plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void overridesFollowRegionWorldGroupAndBasePrecedence() {
        assertEquals(60, config.getEffectiveBoost("SPEED", "other", null).durationSeconds());
        assertEquals(120, config.getEffectiveBoost("speed", "WORLD", null).durationSeconds());
        assertEquals(90, config.getEffectiveBoost("speed", "groupworld", null).durationSeconds());
        BoostDefinition region = config.getEffectiveBoost("speed", "world", "SPAWN");
        assertFalse(region.enabled());
        assertEquals(60, region.durationSeconds());
        assertNull(config.getEffectiveBoost("missing", "world", null));
    }

    @Test
    void reloadReplacesOverridesAndWorldRulesAreCaseInsensitive() throws Exception {
        Files.writeString(directory.resolve("worlds.yml"), "worlds:\n  allow-list: [World]\n  deny-list: [Nether]\n");
        Files.writeString(directory.resolve("boosts.yml"), """
                boosts:
                  speed:
                    effects:
                      - type: SPEED
                        amplifier: 0
                    duration: 45
                """);
        config.reload();
        assertEquals(45, config.getEffectiveBoost("speed", "world", "spawn").durationSeconds());
        assertTrue(config.getEffectiveBoost("speed", "world", "spawn").enabled());
        assertTrue(config.worldSettings().isAllowed("WORLD"));
        assertFalse(config.worldSettings().isAllowed("nether"));
    }

    @Test
    void malformedEffectNamesDoNotCrashReload() throws Exception {
        Files.writeString(directory.resolve("boosts.yml"), """
                boosts:
                  custom:
                    effects:
                      - type: "invalid effect!"
                        amplifier: 0
                """);
        config.reload();
        assertTrue(config.inspectBoosts(mock(com.skyblockexp.ezboost.boost.BoostManager.class))
                .stream().anyMatch(s -> s.contains("Unknown effect")));
    }

    @Test
    void savedCustomEffectSurvivesReload() {
        BoostDefinition custom = new BoostDefinition("xp", "XP", Material.EXPERIENCE_BOTTLE,
                List.of(new BoostEffect(null, 1, "xpboost")),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 30, 0, null, true);
        assertTrue(config.addBoost(custom));
        config.reload();
        assertEquals("xpboost", config.boosts().get("xp").effects().get(0).customName());
        assertFalse(config.addBoost(custom));
    }
}
