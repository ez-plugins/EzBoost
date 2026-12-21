package com.skyblockexp.ezboost.diagnostics;

import com.skyblockexp.ezboost.config.EzBoostConfig.Limits;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoostDiagnosticsTest {
    private final Limits limits = new Limits(5, 3600, 0, 5);

    @Test
    void reportsInvalidValuesAndUnknownEffects() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                boosts:
                  broken:
                    icon: INVALID
                    duration: -1
                    cooldown: -5
                    cost: nope
                    effects:
                      - type: MISSING
                        amplifier: 99
                  empty:
                    effects: []
                """);
        List<String> issues = BoostDiagnostics.inspect(yaml.getConfigurationSection("boosts"), limits,
                "SPEED"::equals, "STONE"::equals);
        assertEquals(7, issues.size());
        assertTrue(issues.stream().anyMatch(s -> s.contains("Unknown effect")));
        assertTrue(issues.stream().anyMatch(s -> s.contains("amplifier")));
    }

    @Test
    void acceptsValidConfigurationAndReportsMissingSection() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                boosts:
                  speed:
                    icon: STONE
                    duration: 60
                    cooldown: 30
                    cost: 0.5
                    effects:
                      - type: SPEED
                        amplifier: 0
                """);
        assertTrue(BoostDiagnostics.inspect(yaml.getConfigurationSection("boosts"), limits,
                "SPEED"::equals, "STONE"::equals).isEmpty());
        assertFalse(BoostDiagnostics.inspect(null, limits, s -> true, s -> true).isEmpty());
    }
}
