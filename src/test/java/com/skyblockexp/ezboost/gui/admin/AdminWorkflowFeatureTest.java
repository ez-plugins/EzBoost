package com.skyblockexp.ezboost.gui.admin;

import com.skyblockexp.ezboost.boost.BoostDefinition;
import com.skyblockexp.ezboost.boost.BoostEffect;
import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.config.EzBoostConfig;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.gui.BoostGui;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminWorkflowFeatureTest {
    private PlayerMock player;
    private BoostManager manager;
    private EzBoostConfig config;
    private BoostGui gui;
    private AdminGuiValidator validator;

    @BeforeEach
    void setUp() {
        var server = MockBukkit.mock();
        player = server.addPlayer();
        manager = mock(BoostManager.class);
        config = mock(EzBoostConfig.class);
        gui = mock(BoostGui.class);
        validator = new AdminGuiValidator(manager, mock(Messages.class),
                LegacyComponentSerializer.legacySection(), config, gui);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void rejectsIncompleteOrInvalidDrafts() {
        BoostCreationState state = new BoostCreationState();
        assertFalse(validator.validateAndCreate(player, state));
        state.setKey("speed");
        assertFalse(validator.validateAndCreate(player, state));
        state.addEffect(new BoostEffect(PotionEffectType.SPEED, 0, null));
        state.setCost(-1);
        assertFalse(validator.validateAndCreate(player, state));
        verify(manager, never()).addBoost(any());
    }

    @Test
    void createsBoostAndAssignsAvailableSlot() {
        BoostCreationState state = new BoostCreationState();
        state.setKey("speed");
        state.setCost(1.239);
        state.addEffect(new BoostEffect(PotionEffectType.SPEED, 0, null));
        when(manager.addBoost(any())).thenReturn(true);
        when(config.findAvailableSlot()).thenReturn(10);
        assertTrue(validator.validateAndCreate(player, state));
        ArgumentCaptor<BoostDefinition> created = ArgumentCaptor.forClass(BoostDefinition.class);
        verify(manager).addBoost(created.capture());
        assertEquals("speed", created.getValue().displayName());
        assertEquals(1.24, created.getValue().cost(), 0.0001);
        verify(config).saveGuiSlot("speed", 10);
        verify(gui).refreshAllOpenGuis();
    }

    @Test
    void clickActionsToggleAndClearDraft() {
        player.openInventory(org.bukkit.Bukkit.createInventory(null, 9));
        BoostCreationState state = new BoostCreationState();
        state.addEffect(new BoostEffect(PotionEffectType.SPEED, 0, null));
        AdminGuiClickHandler handler = new AdminGuiClickHandler(MockBukkit.createMockPlugin(), manager,
                mock(Messages.class), LegacyComponentSerializer.legacySection(), mock(AdminGuiRenderer.class),
                mock(AdminGuiInputHandler.class), validator, p -> {}, id -> {});
        handler.handleClick(player, "enabled", state);
        assertFalse(state.isEnabled());
        handler.handleClick(player, "clear-effects", state);
        assertTrue(state.getEffects().isEmpty());
    }
}
