package com.skyblockexp.ezboost.api;

import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.boost.XpBoostEffect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EzBoostApiTest {
    @AfterEach
    void reset() {
        EzBoostAPI.init(null);
    }

    @Test
    void uninitializedApiIsSafe() {
        EzBoostAPI.init(null);
        assertFalse(EzBoostAPI.registerCustomBoostEffect(new XpBoostEffect()));
        assertTrue(EzBoostAPI.getCustomBoostEffects().isEmpty());
        assertEquals(0, EzBoostAPI.getCooldownRemainingForEffect(null, null));
    }

    @Test
    void registrationDelegatesToInitializedManager() {
        BoostManager manager = mock(BoostManager.class);
        XpBoostEffect effect = new XpBoostEffect();
        when(manager.registerCustomEffect(effect)).thenReturn(true);
        EzBoostAPI.init(manager);
        assertTrue(EzBoostAPI.registerCustomBoostEffect(effect));
        verify(manager).registerCustomEffect(effect);
    }
}
