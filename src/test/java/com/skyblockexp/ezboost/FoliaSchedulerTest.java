package com.skyblockexp.ezboost;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.bukkit.plugin.java.JavaPlugin;

import static org.junit.jupiter.api.Assertions.*;

class FoliaSchedulerTest {
    private ServerMock server;
    private JavaPlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void delayedTaskRunsOnceAndCanBeCancelled() {
        var player = server.addPlayer();
        AtomicInteger calls = new AtomicInteger();
        FoliaScheduler.runEntityTaskLater(plugin, player, calls::incrementAndGet, 3);
        var cancelled = FoliaScheduler.runEntityTaskLater(plugin, player, () -> calls.addAndGet(100), 3);
        cancelled.cancel();
        server.getScheduler().performTicks(2);
        assertEquals(0, calls.get());
        server.getScheduler().performTicks(5);
        assertEquals(1, calls.get());
    }

    @Test
    void repeatingTaskStopsAfterCancellation() {
        var player = server.addPlayer();
        AtomicInteger calls = new AtomicInteger();
        var handle = FoliaScheduler.runEntityTaskTimer(plugin, player, calls::incrementAndGet, 1, 2);
        server.getScheduler().performTicks(5);
        assertTrue(calls.get() >= 2);
        handle.cancel();
        int stopped = calls.get();
        server.getScheduler().performTicks(10);
        assertEquals(stopped, calls.get());
    }
}
