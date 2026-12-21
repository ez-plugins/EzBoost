package com.skyblockexp.ezboost.update;

import com.skyblockexp.ezboost.FoliaScheduler;
import com.skyblockexp.ezboost.config.Messages;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.math.BigInteger;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class SpigotUpdateChecker {
    private static final String ENDPOINT = "https://api.spigotmc.org/legacy/update.php?resource=";
    private static final Pattern VERSION = Pattern.compile("[0-9]+(?:\\.[0-9]+)*(?:-[A-Za-z0-9.]+)?");
    private final JavaPlugin plugin;
    private final int resourceId;
    private final Messages messages;
    private volatile String latest;
    private volatile boolean enabled = true;
    private volatile boolean join = true;
    private volatile boolean console;
    private volatile int generation;

    public SpigotUpdateChecker(JavaPlugin plugin, int resourceId, Messages messages) {
        this.plugin = plugin;
        this.resourceId = resourceId;
        this.messages = messages;
    }

    public void configure(boolean enabled, boolean join, boolean console) {
        this.enabled = enabled;
        this.join = join;
        this.console = console;
        generation++;
        latest = null;
        if (enabled) checkForUpdates();
    }

    public void checkForUpdates() {
        int request = generation;
        FoliaScheduler.runAsync(plugin, () -> {
            try {
                String version = fetchLatestVersion();
                if (!enabled || request != generation) return;
                if (isNewer(version, plugin.getDescription().getVersion())) {
                    latest = version;
                    if (console) {
                        FoliaScheduler.runGlobal(plugin, () -> {
                            if (enabled && console && request == generation) {
                                plugin.getServer().getConsoleSender().sendMessage(
                                        LegacyComponentSerializer.legacySection().serialize(notification()));
                            }
                        });
                    }
                }
            } catch (Exception ex) {
                plugin.getLogger().fine("EzBoost update check failed: " + ex.getMessage());
            }
        });
    }

    public void onJoin(Player player) {
        if (enabled && join && latest != null && player.hasPermission("ezboost.notify.update")) {
            String text = LegacyComponentSerializer.legacySection().serialize(notification());
            TextComponent message = new TextComponent(TextComponent.fromLegacyText(text));
            message.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                    net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL, resourceUrl()));
            message.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                    net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                    TextComponent.fromLegacyText(LegacyComponentSerializer.legacySection()
                            .serialize(messages.component("update-link-hover")))));
            player.spigot().sendMessage(message);
        }
    }

    private Component notification() {
        Component link = messages.component("update-link");
        return messages.updateMessage(plugin.getDescription().getVersion(), latest, link);
    }

    private String resourceUrl() {
        return "https://www.spigotmc.org/resources/" + resourceId + "/";
    }

    private String fetchLatestVersion() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(ENDPOINT + resourceId).toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("User-Agent", "EzBoost Update Checker");
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            return line == null ? "" : line.trim();
        } finally {
            connection.disconnect();
        }
    }

    static boolean isNewer(String candidate, String current) {
        if (candidate == null || current == null || !VERSION.matcher(candidate).matches()
                || !VERSION.matcher(current).matches()) return false;
        String[] a = candidate.split("-", 2);
        String[] b = current.split("-", 2);
        String[] x = a[0].split("\\.");
        String[] y = b[0].split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            BigInteger left = i < x.length ? new BigInteger(x[i]) : BigInteger.ZERO;
            BigInteger right = i < y.length ? new BigInteger(y[i]) : BigInteger.ZERO;
            int comparison = left.compareTo(right);
            if (comparison != 0) return comparison > 0;
        }
        return a.length == 1 && b.length > 1;
    }
}
