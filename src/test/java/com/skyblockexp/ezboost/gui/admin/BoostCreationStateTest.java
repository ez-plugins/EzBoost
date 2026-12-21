package com.skyblockexp.ezboost.gui.admin;

import com.skyblockexp.ezboost.boost.BoostEffect;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.*;

class BoostCreationStateTest {
    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void draftCopyAndYamlRoundTripPreserveCustomAndPotionEffects() {
        BoostCreationState state = new BoostCreationState();
        state.setKey("miner");
        state.setDisplayName("Miner");
        state.setIcon(Material.GOLDEN_PICKAXE);
        state.setDuration(90);
        state.setCooldown(120);
        state.setCost(2.5);
        state.setPermission("rank.miner");
        state.setSlot(12);
        state.addEffect(new BoostEffect(PotionEffectType.SPEED, 1, null));
        state.addEffect(new BoostEffect(null, 0, "xpboost"));
        BoostCreationState copy = state.copy();
        copy.clearEffects();
        assertEquals(2, state.getEffects().size());

        YamlConfiguration yaml = new YamlConfiguration();
        state.saveToConfig(yaml);
        BoostCreationState loaded = new BoostCreationState();
        loaded.loadFromConfig(yaml);
        assertEquals("miner", loaded.getKey());
        assertEquals(Material.GOLDEN_PICKAXE, loaded.getIcon());
        assertEquals(90, loaded.getDuration());
        assertEquals(12, loaded.getSlot());
        assertEquals("rank.miner", loaded.getPermission());
        assertEquals(2, loaded.getEffects().size());
        assertEquals("xpboost", loaded.getEffects().get(1).customName());
        loaded.loadFromConfig(new YamlConfiguration());
        assertNull(loaded.getSlot());
        assertEquals(Material.STONE, loaded.getIcon());
        assertTrue(loaded.getEffects().isEmpty());
    }
}
