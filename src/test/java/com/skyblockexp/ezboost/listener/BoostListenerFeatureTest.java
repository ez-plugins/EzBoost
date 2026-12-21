package com.skyblockexp.ezboost.listener;

import com.skyblockexp.ezboost.boost.*;
import com.skyblockexp.ezboost.gui.BoostTokenFactory;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BoostListenerFeatureTest {
    private PlayerMock player;
    private BoostManager manager;
    private BoostTokenFactory tokens;
    private ItemStack token;

    @BeforeEach
    void setUp() {
        var server = MockBukkit.mock();
        JavaPlugin plugin = MockBukkit.createMockPlugin();
        player = server.addPlayer();
        manager = mock(BoostManager.class);
        tokens = new BoostTokenFactory(plugin);
        BoostDefinition boost = new BoostDefinition("speed", "<aqua>Speed</aqua>", Material.SUGAR,
                List.of(), new BoostCommands(List.of(), List.of(), List.of()), 60, 120, 0, null, true);
        token = tokens.createToken(boost, 2);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PlayerInteractEvent click(EquipmentSlot hand, Action action) {
        return new PlayerInteractEvent(player, action, token, null, BlockFace.SELF, hand);
    }

    @Test
    void successfulTokenUseConsumesExactlyOne() {
        when(manager.activate(player, "speed", BoostManager.ActivationSource.TOKEN)).thenReturn(true);
        new BoostTokenListener(manager, tokens).onInteract(click(EquipmentSlot.HAND, Action.RIGHT_CLICK_AIR));
        assertEquals(1, token.getAmount());
        verify(manager).activate(player, "speed", BoostManager.ActivationSource.TOKEN);
    }

    @Test
    void failedOrOffhandUseDoesNotConsumeToken() {
        BoostTokenListener listener = new BoostTokenListener(manager, tokens);
        listener.onInteract(click(EquipmentSlot.OFF_HAND, Action.RIGHT_CLICK_AIR));
        listener.onInteract(click(EquipmentSlot.HAND, Action.LEFT_CLICK_AIR));
        verifyNoInteractions(manager);
        listener.onInteract(click(EquipmentSlot.HAND, Action.RIGHT_CLICK_BLOCK));
        assertEquals(2, token.getAmount());
        verify(manager).activate(player, "speed", BoostManager.ActivationSource.TOKEN);
    }

    @Test
    void xpMultiplierAppliesOnlyWhileActive() {
        XpBoostEffect xp = new XpBoostEffect();
        XpBoostListener listener = new XpBoostListener(xp);
        PlayerExpChangeEvent event = new PlayerExpChangeEvent(player, 5);
        listener.onExpChange(event);
        assertEquals(5, event.getAmount());
        xp.apply(player, 1);
        listener.onExpChange(event);
        assertEquals(15, event.getAmount());
        xp.remove(player);
        assertEquals(1, xp.getMultiplier(player));
    }
}
