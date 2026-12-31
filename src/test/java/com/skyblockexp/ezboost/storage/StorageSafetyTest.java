package com.skyblockexp.ezboost.storage;

import com.github.ezframework.jaloquent.model.ModelRepository;
import com.skyblockexp.ezboost.boost.BoostState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class StorageSafetyTest {
    private static final Logger LOGGER = Logger.getLogger("test");

    @TempDir
    Path tempDir;

    @Test
    void unreadableFileIsKeptBeforeItIsReplaced() throws IOException {
        Path file = tempDir.resolve("data.yml");
        String broken = "boost_states/abc:\n  active_boost: [unclosed\n";
        Files.writeString(file, broken);

        new YamlDataStore(file.toFile(), LOGGER).save("boost_states/new", Map.of("boost_end", 1L));

        try (var files = Files.list(tempDir)) {
            Path copy = files.filter(p -> p.getFileName().toString().startsWith("data.yml.corrupt-"))
                    .findFirst().orElseThrow();
            assertEquals(broken, Files.readString(copy));
        }
    }

    @Test
    void batchWritesOnceAtTheEndAndLeavesNoTemporaryFiles() throws IOException {
        Path file = tempDir.resolve("data.yml");
        YamlDataStore store = new YamlDataStore(file.toFile(), LOGGER);

        store.batch(() -> {
            store.save("a/1", Map.of("value", 1));
            store.batch(() -> store.save("a/2", Map.of("value", 2)));
            assertFalse(Files.exists(file));
        });

        assertTrue(new YamlDataStore(file.toFile(), LOGGER).exists("a/2"));
        try (var files = Files.list(tempDir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void loadingDeletesCooldownsThatExpiredWhileOffline() {
        Path file = tempDir.resolve("data.yml");
        YamlDataStore store = new YamlDataStore(file.toFile(), LOGGER);
        var states = new ModelRepository<>(store, EzBoostRepository.prefixStates(), PlayerBoostStateRecord.FACTORY);
        var cooldowns = new ModelRepository<>(store, EzBoostRepository.prefixCooldowns(), PlayerCooldownRecord.FACTORY);
        EzBoostRepository repository = new EzBoostRepository(states, cooldowns, LOGGER, store::batch);
        UUID uuid = UUID.randomUUID();
        BoostState state = new BoostState();
        state.setCooldownEnd("speed", System.currentTimeMillis() + 60_000L);
        repository.saveState(uuid, state);
        String expiredPath = "cooldowns/" + PlayerCooldownRecord.makeId(uuid, "jump");
        store.save(expiredPath, Map.of("cooldown_end", 1L));

        repository.load();

        YamlDataStore reread = new YamlDataStore(file.toFile(), LOGGER);
        assertFalse(reread.exists(expiredPath));
        assertTrue(reread.exists("cooldowns/" + PlayerCooldownRecord.makeId(uuid, "speed")));
    }
}
