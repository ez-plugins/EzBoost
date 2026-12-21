package com.skyblockexp.ezboost.command;

import com.skyblockexp.ezboost.boost.*;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.gameplay.*;
import com.skyblockexp.ezboost.gui.*;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameplayCommandTest {
    @TempDir Path temp;
    private PlayerMock player;
    private BoostManager manager;
    private BoostGui gui;
    private GameplayBoosts gameplay;
    private BoostCommand command;
    private YamlConfiguration yaml;

    @BeforeEach void setup() {
        var server = MockBukkit.mock();
        var plugin = MockBukkit.createMockPlugin();
        player = server.addPlayer();
        player.addAttachment(plugin, "ezboost.daily", true);
        player.addAttachment(plugin, "ezboost.upgrade", true);
        yaml = new YamlConfiguration();
        yaml.set("categories.Tools", List.of("reward"));
        yaml.set("token-upgrades.basic.target", "reward");
        gameplay = new GameplayBoosts(plugin, GameplaySettings.read(yaml));
        manager = mock(BoostManager.class);
        when(manager.gameplay()).thenReturn(gameplay);
        var reward = new BoostDefinition("reward", "Reward", Material.PAPER, List.of(),
                new BoostCommands(List.of(), List.of(), List.of()), 60, 120, 0, null, true);
        when(manager.getBoost("vote_reward", player)).thenReturn(Optional.of(reward));
        when(manager.getBoost("reward", player)).thenReturn(Optional.of(reward));
        when(manager.getBoosts(player)).thenReturn(Map.of("reward", reward));
        gui = mock(BoostGui.class);
        command = new BoostCommand(manager, gui, mock(Messages.class),
                new DailyClaims(temp.resolve("claims.yml").toFile(), Logger.getAnonymousLogger()),
                new BoostTokenFactory(plugin));
    }

    @AfterEach void teardown() { MockBukkit.unmock(); }

    private int paperCount() {
        return java.util.Arrays.stream(player.getInventory().getStorageContents())
                .filter(item -> item != null && item.getType() == Material.PAPER)
                .mapToInt(org.bukkit.inventory.ItemStack::getAmount).sum();
    }

    @Test void categoryCommandsAndCompletion() {
        command.onCommand(player, null, "boost", new String[]{"categories"});
        verify(gui).openCategories(player);
        command.onCommand(player, null, "boost", new String[]{"category"});
        verify(gui, times(2)).openCategories(player);
        command.onCommand(player, null, "boost", new String[]{"category", "Tools"});
        verify(gui).open(player, "Tools");
        assertEquals(List.of("Tools"), command.onTabComplete(player, null, "boost", new String[]{"category", ""}));
        assertEquals(List.of("basic"), command.onTabComplete(player, null, "boost", new String[]{"upgrade", "ba"}));
    }

    @Test void dailyClaimIsGrantedOnceAndDisabledClaimsAreRejected() {
        command.onCommand(player, null, "boost", new String[]{"daily"});
        assertEquals(1, paperCount());
        command.onCommand(player, null, "boost", new String[]{"daily"});
        assertEquals(1, paperCount());
        yaml.set("daily.enabled", false);
        gameplay.reload(GameplaySettings.read(yaml), world -> true);
        command.onCommand(player, null, "boost", new String[]{"daily"});
        assertEquals(1, paperCount());
    }

    @Test void missingUpgradeAndMissingDailyRewardAreHandled() {
        command.onCommand(player, null, "boost", new String[]{"upgrade"});
        command.onCommand(player, null, "boost", new String[]{"upgrade", "unknown"});
        command.onCommand(player, null, "boost", new String[]{"upgrade", "basic"});
        when(manager.getBoost("vote_reward", player)).thenReturn(Optional.empty());
        command.onCommand(player, null, "boost", new String[]{"daily"});
        assertEquals(0, paperCount());
    }
}
