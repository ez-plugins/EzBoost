package com.skyblockexp.ezboost.storage;

import com.skyblockexp.ezboost.boost.BoostState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class StorageRoundTripFeatureTest {
    @TempDir Path directory;

    @Test
    void yamlAndSqlitePreserveStatesAndRankingsAcrossReopen() throws Exception {
        for (String backend : new String[]{"yaml", "sqlite"}) {
            Path folder = Files.createDirectory(directory.resolve(backend));
            StorageSettings settings = new StorageSettings(backend, "test.db", "localhost",
                    3306, "ezboost", "root", "", 5, false);
            Logger logger = Logger.getLogger("test");
            var first = StorageFactory.build(settings, folder.toFile(), logger);
            UUID alice = UUID.randomUUID();
            UUID bob = UUID.randomUUID();
            BoostState state = new BoostState();
            long expiry = System.currentTimeMillis() + 120_000L;
            state.setActiveBoost("speed", expiry);
            state.setCooldownEnd("speed", expiry + 60_000L);
            first.boostRepository().saveState(alice, state);
            BoostLeaderboard board = new BoostLeaderboard(first.leaderboardRepo(), logger);
            board.recordPurchase(bob, "Bob");
            board.recordPurchase(alice, "Alice");
            board.recordPurchase(alice, "Alice");

            var reopened = StorageFactory.build(settings, folder.toFile(), logger);
            BoostState loaded = reopened.boostRepository().load().get(alice);
            assertNotNull(loaded, backend);
            assertEquals("speed", loaded.activeBoostKey(), backend);
            assertEquals(expiry + 60_000L, loaded.cooldownEnd("speed"), backend);
            BoostLeaderboard restored = new BoostLeaderboard(reopened.leaderboardRepo(), logger);
            assertEquals(2, restored.getPurchases(alice), backend);
            assertEquals(0, restored.getPurchases(UUID.randomUUID()), backend);
            assertEquals(1, restored.getRank(alice), backend);
            assertEquals(2, restored.getRank(bob), backend);
            assertEquals("Alice", restored.getTopBuyers(1).get(0).getPlayerName(), backend);
        }
    }
}
