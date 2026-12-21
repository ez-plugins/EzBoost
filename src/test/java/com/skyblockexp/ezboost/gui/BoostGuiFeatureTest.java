package com.skyblockexp.ezboost.gui;

import com.skyblockexp.ezboost.boost.*;
import com.skyblockexp.ezboost.config.EzBoostConfig.GuiSettings;
import com.skyblockexp.ezboost.listener.BoostGuiListener;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BoostGuiFeatureTest {
    @BeforeEach
    void setUp() {
        MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void configuredSlotOpensAndClickActivatesTaggedBoost() {
        var plugin = MockBukkit.createMockPlugin();
        PlayerMock player = MockBukkit.getMock().addPlayer();
        BoostManager manager = mock(BoostManager.class);
        when(manager.currencyFormatter()).thenReturn(new com.skyblockexp.ezboost.economy.CurrencyFormatter(null));
        BoostDefinition boost = new BoostDefinition("speed", "<aqua>Speed</aqua>", Material.SUGAR,
                List.of(new BoostEffect(org.bukkit.potion.PotionEffectType.SPEED, 0, null)),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 120, 0, null, true);
        when(manager.getBoosts(player)).thenReturn(Map.of("speed", boost));
        GuiSettings settings = new GuiSettings(true, "Boosts", 27, true, null,
                List.of("<gray><duration>s</gray>"), Map.of(), Map.of("speed", 11), true);
        BoostGui gui = new BoostGui(plugin, manager, settings);
        gui.open(player);
        var item = player.getOpenInventory().getTopInventory().getItem(11);
        assertNotNull(item);
        assertEquals("speed", item.getItemMeta().getPersistentDataContainer()
                .get(gui.boostKey(), PersistentDataType.STRING));
        InventoryClickEvent event = new InventoryClickEvent(player.getOpenInventory(),
                InventoryType.SlotType.CONTAINER, 11, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        new BoostGuiListener(gui, mock(AdminBoostCreationGui.class), manager).onInventoryClick(event);
        assertTrue(event.isCancelled());
        verify(manager).activate(player, "speed", BoostManager.ActivationSource.GUI);
    }

    @Test
    void disabledGuiDoesNotOpenInventory() {
        var plugin = MockBukkit.createMockPlugin();
        PlayerMock player = MockBukkit.getMock().addPlayer();
        BoostManager manager = mock(BoostManager.class);
        new BoostGui(plugin, manager, GuiSettings.disabled()).open(player);
        verifyNoInteractions(manager);
    }

    @Test
    void categorySelectorFiltersAndNavigatesWithoutAllowingItemMovement() {
        var plugin = MockBukkit.createMockPlugin();
        var player = MockBukkit.getMock().addPlayer();
        var manager = mock(BoostManager.class);
        var yaml = new org.bukkit.configuration.file.YamlConfiguration();
        yaml.set("categories.Gathering", List.of("speed"));
        yaml.set("categories.Combat", List.of("strength"));
        var gameplay = new com.skyblockexp.ezboost.gameplay.GameplayBoosts(plugin,
                com.skyblockexp.ezboost.gameplay.GameplaySettings.read(yaml));
        when(manager.gameplay()).thenReturn(gameplay);
        when(manager.currencyFormatter()).thenReturn(new com.skyblockexp.ezboost.economy.CurrencyFormatter(null));
        var speed = new BoostDefinition("speed", "Speed", Material.SUGAR, List.of(),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 120, 0, null, true);
        var strength = new BoostDefinition("strength", "Strength", Material.BLAZE_POWDER, List.of(),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 120, 0, null, true);
        when(manager.getBoosts(player)).thenReturn(Map.of("speed", speed, "strength", strength));
        var settings = new GuiSettings(true, "Boosts", 27, true, null,
                List.of(), Map.of(), Map.of("speed", 0, "strength", 1), true);
        var gui = new BoostGui(plugin, manager, settings);
        var listener = new BoostGuiListener(gui, mock(AdminBoostCreationGui.class), manager);
        gui.open(player);
        var nav = new InventoryClickEvent(player.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                26, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        listener.onInventoryClick(nav);
        assertTrue(nav.isCancelled());
        MockBukkit.getMock().getScheduler().performTicks(2);
        assertInstanceOf(CategoryHolder.class, player.getOpenInventory().getTopInventory().getHolder());
        assertEquals(Material.DIAMOND_PICKAXE, player.getOpenInventory().getTopInventory().getItem(0).getType());
        var select = new InventoryClickEvent(player.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        listener.onInventoryClick(select);
        assertTrue(select.isCancelled());
        MockBukkit.getMock().getScheduler().performTicks(2);
        assertInstanceOf(BoostGuiHolder.class, player.getOpenInventory().getTopInventory().getHolder());
        assertEquals("Gathering", ((BoostGuiHolder) player.getOpenInventory().getTopInventory().getHolder()).category());
        assertEquals(Material.SUGAR, player.getOpenInventory().getTopInventory().getItem(0).getType());
        assertEquals(Material.BOOK, player.getOpenInventory().getTopInventory().getItem(26).getType());
    }
}
