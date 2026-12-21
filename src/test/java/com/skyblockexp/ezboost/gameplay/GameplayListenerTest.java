package com.skyblockexp.ezboost.gameplay;

import com.skyblockexp.ezboost.boost.CustomBoostEffect;
import com.skyblockexp.ezboost.boost.BoostManager;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameplayListenerTest {
    private PlayerMock player;
    private GameplayBoosts boosts;
    private GameplayListener listener;
    private List<CustomBoostEffect> effects;

    @BeforeEach void setup() {
        var server = MockBukkit.mock();
        var plugin = MockBukkit.createMockPlugin();
        player = server.addPlayer();
        player.setGameMode(GameMode.SURVIVAL);
        var yaml = new YamlConfiguration();
        yaml.set("ores", List.of("DIAMOND_ORE"));
        yaml.set("crops", List.of("WHEAT"));
        yaml.set("treasure-chance", 1.0);
        yaml.set("treasure-material", "DIAMOND");
        boosts = new GameplayBoosts(plugin, GameplaySettings.read(yaml));
        var manager = mock(BoostManager.class);
        boosts.registerWith(manager);
        var captor = ArgumentCaptor.forClass(CustomBoostEffect.class);
        verify(manager, times(GameplayBoosts.EFFECTS.size())).registerCustomEffect(captor.capture());
        effects = captor.getAllValues();
        listener = new GameplayListener(plugin, boosts);
    }

    @AfterEach void teardown() { MockBukkit.unmock(); }

    private void enable(String name) {
        effects.stream().filter(e -> e.getName().equals(name)).findFirst().orElseThrow().apply(player, 0);
    }

    @Test void fishOnlyDuplicatesCaughtItems() {
        enable("fishing");
        var event = mock(PlayerFishEvent.class);
        var item = mock(Item.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getCaught()).thenReturn(item);
        when(event.getState()).thenReturn(PlayerFishEvent.State.CAUGHT_FISH);
        when(item.getItemStack()).thenReturn(new ItemStack(Material.COD));
        listener.fish(event);
        verify(item).getItemStack();
        when(event.getState()).thenReturn(PlayerFishEvent.State.BITE);
        listener.fish(event);
        verify(item, times(1)).getItemStack();
    }

    @Test void placedOreIsTrackedAndConsumedWithoutRewards() {
        enable("mining_fortune");
        var block = mock(Block.class);
        var location = player.getLocation();
        var chunk = location.getChunk();
        when(block.getChunk()).thenReturn(chunk);
        when(block.getType()).thenReturn(Material.DIAMOND_ORE);
        when(block.getX()).thenReturn(-17);
        when(block.getY()).thenReturn(-32);
        when(block.getZ()).thenReturn(15);
        var place = mock(BlockPlaceEvent.class);
        when(place.getBlockPlaced()).thenReturn(block);
        listener.place(place);
        var event = mock(BlockBreakEvent.class);
        when(event.getBlock()).thenReturn(block);
        when(event.getPlayer()).thenReturn(player);
        when(event.isDropItems()).thenReturn(true);
        listener.breakBlock(event);
        verify(block, never()).getDrops(any(ItemStack.class), any());
        assertTrue(chunk.getPersistentDataContainer().isEmpty());
    }

    @Test void oreRewardsAndDisabledDropsRespectChecks() {
        enable("mining_fortune");
        enable("treasure");
        var block = mock(Block.class);
        var location = player.getLocation();
        when(block.getChunk()).thenReturn(location.getChunk());
        when(block.getType()).thenReturn(Material.DIAMOND_ORE);
        when(block.getLocation()).thenReturn(location);
        when(block.getWorld()).thenReturn(player.getWorld());
        when(block.getDrops(any(ItemStack.class), eq(player))).thenReturn(List.of(new ItemStack(Material.DIAMOND)));
        var event = mock(BlockBreakEvent.class);
        when(event.getBlock()).thenReturn(block);
        when(event.getPlayer()).thenReturn(player);
        listener.breakBlock(event);
        verify(block, never()).getDrops(any(ItemStack.class), any());
        when(event.isDropItems()).thenReturn(true);
        listener.breakBlock(event);
        verify(block).getDrops(any(ItemStack.class), eq(player));
        verify(block).getWorld();
        player.setGameMode(GameMode.CREATIVE);
        listener.breakBlock(event);
        verify(block, times(1)).getDrops(any(ItemStack.class), eq(player));
    }

    @Test void quitClearsStreakAndUnrelatedBlocksAreIgnored() {
        var block = mock(Block.class);
        when(block.getType()).thenReturn(Material.STONE);
        var place = mock(BlockPlaceEvent.class);
        when(place.getBlockPlaced()).thenReturn(block);
        listener.place(place);
        verify(block, never()).getChunk();
        var event = mock(BlockBreakEvent.class);
        when(event.getBlock()).thenReturn(block);
        when(event.getPlayer()).thenReturn(player);
        listener.breakBlock(event);
        verify(block, never()).getChunk();
        var quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.quit(quit);
    }

    @Test void farmingRewardsOnlyMatureCrops() {
        enable("farming");
        var block = mock(Block.class);
        var age = mock(org.bukkit.block.data.Ageable.class);
        when(block.getType()).thenReturn(Material.WHEAT);
        when(block.getBlockData()).thenReturn(age);
        when(age.getMaximumAge()).thenReturn(7);
        when(age.getAge()).thenReturn(3);
        when(block.getLocation()).thenReturn(player.getLocation());
        when(block.getDrops(any(ItemStack.class), eq(player))).thenReturn(List.of(new ItemStack(Material.WHEAT)));
        var event = mock(BlockBreakEvent.class);
        when(event.getBlock()).thenReturn(block);
        when(event.getPlayer()).thenReturn(player);
        when(event.isDropItems()).thenReturn(true);
        listener.breakBlock(event);
        verify(block, never()).getDrops(any(ItemStack.class), eq(player));
        when(age.getAge()).thenReturn(7);
        listener.breakBlock(event);
        verify(block).getDrops(any(ItemStack.class), eq(player));
    }
}
