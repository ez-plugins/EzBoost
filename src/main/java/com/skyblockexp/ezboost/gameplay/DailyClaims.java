package com.skyblockexp.ezboost.gameplay;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;

/** Persistent per-player claim timestamps. A claim is committed before delivery. */
public final class DailyClaims {
    private final File file;
    private final Logger logger;
    private final YamlConfiguration data;

    public DailyClaims(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
        data = YamlConfiguration.loadConfiguration(file);
    }

    public synchronized long remaining(UUID id, long interval, long now) {
        long last = data.getLong(id.toString(), 0);
        return last == 0 ? 0 : Math.max(0, interval - Math.max(0, now - last));
    }

    public synchronized boolean claim(UUID id, long interval, long now) {
        if (remaining(id, interval, now) > 0) return false;
        String key = id.toString();
        Object previous = data.get(key);
        data.set(key, now);
        try {
            File parent = file.getAbsoluteFile().getParentFile();
            Files.createDirectories(parent.toPath());
            var temp = Files.createTempFile(parent.toPath(), "daily-claims-", ".tmp");
            try {
                data.save(temp.toFile());
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
            return true;
        } catch (IOException ex) {
            data.set(key, previous);
            logger.log(Level.WARNING, "Could not save daily claim", ex);
            return false;
        }
    }
}
