package com.skyblockexp.ezboost.listener;

import com.skyblockexp.ezboost.boost.BoostManager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class PlayerListenerTest {
    @Test
    void forwardsJoinQuitAndDeath() {
        BoostManager manager = mock(BoostManager.class);
        Player player = mock(Player.class);
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(join.getPlayer()).thenReturn(player);
        when(quit.getPlayer()).thenReturn(player);
        when(death.getEntity()).thenReturn(player);
        BoostPlayerListener listener = new BoostPlayerListener(manager);
        listener.onJoin(join);
        listener.onQuit(quit);
        listener.onDeath(death);
        verify(manager).handleJoin(player);
        verify(manager).handleQuit(player);
        verify(manager).handleDeath(player);
    }

    @Test
    void guardianCancelsOnlyConsumedPlayerRevives() {
        BoostManager manager = mock(BoostManager.class);
        GuardianReviveListener listener = new GuardianReviveListener(manager);
        EntityDamageEvent mob = mock(EntityDamageEvent.class);
        when(mob.getEntity()).thenReturn(mock(Entity.class));
        listener.onDamage(mob);
        verifyNoInteractions(manager);

        Player player = mock(Player.class);
        EntityDamageEvent hit = mock(EntityDamageEvent.class);
        when(hit.getEntity()).thenReturn(player);
        when(hit.getFinalDamage()).thenReturn(10.0);
        listener.onDamage(hit);
        verify(hit, never()).setCancelled(true);
        when(manager.consumeReviveIfLethal(player, 10.0)).thenReturn(true);
        listener.onDamage(hit);
        verify(hit).setCancelled(true);
    }
}
