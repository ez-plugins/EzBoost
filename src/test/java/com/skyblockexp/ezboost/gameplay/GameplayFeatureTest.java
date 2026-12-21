package com.skyblockexp.ezboost.gameplay;

import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.boost.CustomBoostEffect;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameplayFeatureTest {
    private GameplayBoosts boosts;
    private PlayerMock player;
    private org.bukkit.plugin.java.JavaPlugin plugin;
    @TempDir Path temp;

    @BeforeEach void setup() {
        var server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        player = server.addPlayer();
        player.addAttachment(plugin, "ezboost.event.receive", true);
        boosts = new GameplayBoosts(plugin, GameplaySettings.read(new YamlConfiguration()));
    }

    @AfterEach void teardown() { MockBukkit.unmock(); }

    private CustomBoostEffect effect(String name) {
        BoostManager manager = mock(BoostManager.class);
        boosts.registerWith(manager);
        var captor = ArgumentCaptor.forClass(CustomBoostEffect.class);
        verify(manager, times(GameplayBoosts.EFFECTS.size())).registerCustomEffect(captor.capture());
        return captor.getAllValues().stream().filter(e -> e.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test void settingsBoundUnsafeValuesAndReadRecipes() {
        var yaml = new YamlConfiguration();
        yaml.set("max-multiplier", 1000);
        yaml.set("magnet-radius", -2);
        yaml.set("token-upgrades.basic.target", "SILVER");
        yaml.set("token-upgrades.basic.count", 1);
        yaml.set("categories.Tools", java.util.List.of("basic"));
        var settings = GameplaySettings.read(yaml);
        assertEquals(20, settings.maxMultiplier());
        assertEquals(1, settings.magnetRadius());
        assertEquals(new GameplaySettings.TokenUpgrade("silver", 2), settings.tokenUpgrades().get("basic"));
        assertEquals(java.util.List.of("basic"), settings.categories().get("Tools"));
    }

    @Test void eventRespectsPermissionWorldStackingAndExpiry() {
        long now = System.currentTimeMillis();
        assertFalse(boosts.startEvent("flight", 0, 60, now));
        assertFalse(boosts.startEvent("fishing", 99, 60, now));
        assertTrue(boosts.startEvent("fishing", 1, 60, now));
        assertFalse(boosts.startEvent("loot", 0, 60, now));
        assertEquals(3, boosts.multiplier(player, "fishing"));
        var fishing = effect("fishing");
        fishing.apply(player, 0);
        assertEquals(3, boosts.multiplier(player, "fishing"));
        boosts.reload(GameplaySettings.read(new YamlConfiguration()), world -> false);
        assertEquals(1, boosts.multiplier(player, "fishing"));
        boosts.reload(GameplaySettings.read(new YamlConfiguration()), world -> true);
        assertNull(boosts.currentEvent(now + 60000));
        assertEquals(2, boosts.multiplier(player, "fishing"));
        fishing.remove(player);
        assertEquals(1, boosts.multiplier(player, "fishing"));
    }

    @Test void additiveStackingIsCappedAndFlightIsRestored() {
        var yaml = new YamlConfiguration();
        yaml.set("event-stacking", "ADD");
        yaml.set("max-multiplier", 3);
        boosts.reload(GameplaySettings.read(yaml), world -> true);
        var fishing = effect("fishing");
        fishing.apply(player, 1);
        assertTrue(boosts.startEvent("fishing", 1, 60, System.currentTimeMillis()));
        assertEquals(3, boosts.multiplier(player, "fishing"));
        boosts.stopEvent();
        var flight = effect("flight");
        player.setAllowFlight(false);
        flight.apply(player, 0);
        assertTrue(player.getAllowFlight());
        boosts.suspend(player);
        assertFalse(player.getAllowFlight());
        assertFalse(boosts.personalActive(player, "fishing"));
    }

    @Test void nightDamageOnlyAppliesDuringConfiguredHours() {
        effect("night_hunter").apply(player, 0);
        var zombie = mock(Zombie.class);
        var event = mock(EntityDamageByEntityEvent.class);
        when(event.getDamager()).thenReturn(player);
        when(event.getEntity()).thenReturn(zombie);
        when(event.getDamage()).thenReturn(4.0);
        var listener = new GameplayListener(plugin, boosts);
        player.getWorld().setTime(14000);
        listener.damage(event);
        verify(event).setDamage(8.0);
        player.getWorld().setTime(6000);
        listener.damage(event);
        verify(event, times(1)).setDamage(anyDouble());
    }

    @Test void dailyClaimsSurviveReloadAndRejectEarlyClaims() {
        File file = temp.resolve("claims.yml").toFile();
        UUID id = UUID.randomUUID();
        var claims = new DailyClaims(file, Logger.getAnonymousLogger());
        assertTrue(claims.claim(id, 60, 1000));
        assertFalse(claims.claim(id, 60, 1059));
        claims = new DailyClaims(file, Logger.getAnonymousLogger());
        assertEquals(1, claims.remaining(id, 60, 1059));
        assertTrue(claims.claim(id, 60, 1060));
    }

    @Test void lootHuntingAndStreakRespectConfiguredDropsAndKillCount() {
        var yaml = new YamlConfiguration();
        yaml.set("loot-materials", java.util.List.of("BONE"));
        yaml.set("streak-kills", 2);
        boosts.reload(GameplaySettings.read(yaml), world -> true);
        effect("loot").apply(player, 0);
        effect("lucky_streak").apply(player, 0);
        var mob = mock(LivingEntity.class);
        when(mob.getKiller()).thenReturn(player);
        var event = mock(EntityDeathEvent.class);
        when(event.getEntity()).thenReturn(mob);
        when(event.getDroppedExp()).thenReturn(5);
        var drops = new ArrayList<ItemStack>();
        drops.add(new ItemStack(Material.BONE));
        drops.add(new ItemStack(Material.DIAMOND));
        when(event.getDrops()).thenReturn(drops);
        var listener = new GameplayListener(plugin, boosts);
        listener.kill(event);
        assertEquals(3, drops.size());
        verify(event, never()).setDroppedExp(anyInt());
        listener.kill(event);
        verify(event).setDroppedExp(10);
        effect("hunting").apply(player, 1);
        listener.kill(event);
        verify(event).setDroppedExp(15);
    }

    @Test void tokenUpgradeConsumesOnlyMatchingTokens() {
        var yaml = new YamlConfiguration();
        yaml.set("token-upgrades.basic.target", "silver");
        yaml.set("token-upgrades.basic.count", 3);
        boosts.reload(GameplaySettings.read(yaml), world -> true);
        var manager = mock(BoostManager.class);
        when(manager.gameplay()).thenReturn(boosts);
        var basic = new com.skyblockexp.ezboost.boost.BoostDefinition("basic", "Basic", Material.PAPER,
                java.util.List.of(), new com.skyblockexp.ezboost.boost.BoostCommands(java.util.List.of(),
                java.util.List.of(), java.util.List.of()), 60, 60, 0, null, true);
        var silver = new com.skyblockexp.ezboost.boost.BoostDefinition("silver", "Silver", Material.PAPER,
                java.util.List.of(), new com.skyblockexp.ezboost.boost.BoostCommands(java.util.List.of(),
                java.util.List.of(), java.util.List.of()), 60, 60, 0, null, true);
        when(manager.getBoost("silver", player)).thenReturn(java.util.Optional.of(silver));
        var tokens = new com.skyblockexp.ezboost.gui.BoostTokenFactory(plugin);
        player.addAttachment(plugin, "ezboost.upgrade", true);
        player.getInventory().addItem(tokens.createToken(basic, 2));
        player.getInventory().addItem(tokens.createToken(silver, 1));
        var command = new com.skyblockexp.ezboost.command.BoostCommand(manager,
                mock(com.skyblockexp.ezboost.gui.BoostGui.class), mock(com.skyblockexp.ezboost.config.Messages.class),
                null, tokens);
        command.onCommand(player, null, "boost", new String[]{"upgrade", "basic"});
        player.getInventory().addItem(tokens.createToken(basic, 1));
        command.onCommand(player, null, "boost", new String[]{"upgrade", "basic"});
        int basicCount = 0, silverCount = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || !item.hasItemMeta()) continue;
            String key = item.getItemMeta().getPersistentDataContainer().get(tokens.tokenKey(),
                    org.bukkit.persistence.PersistentDataType.STRING);
            if ("basic".equals(key)) basicCount += item.getAmount();
            if ("silver".equals(key)) silverCount += item.getAmount();
        }
        assertEquals(0, basicCount);
        assertEquals(2, silverCount);
    }

    @Test void repairPulseHonorsWorldRestrictionsAndStopsOnRemoval() {
        var tool = new ItemStack(Material.DIAMOND_PICKAXE);
        var meta = (org.bukkit.inventory.meta.Damageable) tool.getItemMeta();
        meta.setDamage(10);
        tool.setItemMeta(meta);
        player.getInventory().setItemInMainHand(tool);
        var yaml = new YamlConfiguration();
        yaml.set("repair-per-pulse", 2);
        yaml.set("pulse-ticks", 20);
        boosts.reload(GameplaySettings.read(yaml), world -> false);
        var repair = effect("repair");
        repair.apply(player, 1);
        MockBukkit.getMock().getScheduler().performTicks(2);
        assertEquals(10, ((org.bukkit.inventory.meta.Damageable) player.getInventory()
                .getItemInMainHand().getItemMeta()).getDamage());
        boosts.reload(GameplaySettings.read(yaml), world -> true);
        MockBukkit.getMock().getScheduler().performTicks(20);
        assertEquals(6, ((org.bukkit.inventory.meta.Damageable) player.getInventory()
                .getItemInMainHand().getItemMeta()).getDamage());
        repair.remove(player);
        MockBukkit.getMock().getScheduler().performTicks(40);
        assertEquals(6, ((org.bukkit.inventory.meta.Damageable) player.getInventory()
                .getItemInMainHand().getItemMeta()).getDamage());
    }
}
