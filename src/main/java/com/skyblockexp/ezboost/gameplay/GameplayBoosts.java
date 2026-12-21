package com.skyblockexp.ezboost.gameplay;

import com.skyblockexp.ezboost.FoliaScheduler;
import com.skyblockexp.ezboost.boost.CustomBoostEffect;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.bukkit.GameMode;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/** Tracks player effects and a server event using thread-safe state. */
public final class GameplayBoosts {
    public static final List<String> EFFECTS = List.of("fishing", "loot", "farming", "mining_fortune",
            "magnet", "repair", "phoenix", "hunting", "night_hunter", "flight", "treasure", "lucky_streak");
    public static final Set<String> EVENT_EFFECTS = Set.of("fishing", "loot", "farming", "mining_fortune",
            "hunting", "night_hunter", "treasure", "lucky_streak", "xpboost");
    private final JavaPlugin plugin;
    private final Map<String, Map<UUID, Integer>> active = new ConcurrentHashMap<>();
    private final Map<String, FoliaScheduler.TaskHandle> pulses = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> priorFlight = new ConcurrentHashMap<>();
    private final AtomicReference<Event> event = new AtomicReference<>();
    private volatile GameplaySettings settings;
    private volatile Predicate<String> allowedWorld = world -> true;

    public record Event(String effect, int amplifier, long expiresAt) {}

    public GameplayBoosts(JavaPlugin plugin, GameplaySettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        for (String name : EFFECTS) active.put(name, new ConcurrentHashMap<>());
    }

    public void reload(GameplaySettings settings, Predicate<String> allowedWorld) {
        this.settings = settings;
        this.allowedWorld = allowedWorld;
        if (!settings.eventsEnabled()) event.set(null);
    }

    public GameplaySettings settings() { return settings; }

    public void registerWith(com.skyblockexp.ezboost.boost.BoostManager manager) {
        for (String name : EFFECTS) manager.registerCustomEffect(new CustomBoostEffect() {
            public String getName() { return name; }
            public void apply(Player player, int amplifier) { activate(name, player, amplifier); }
            public void remove(Player player) { deactivate(name, player); }
        });
    }

    private void activate(String name, Player player, int amplifier) {
        amplifier = Math.max(0, Math.min(settings.maxMultiplier() - 2, amplifier));
        final int strength = amplifier;
        UUID id = player.getUniqueId();
        active.get(name).put(id, amplifier);
        String taskKey = name + ":" + id;
        var old = pulses.remove(taskKey);
        if (old != null) old.cancel();
        if (name.equals("flight")) {
            priorFlight.putIfAbsent(id, player.getAllowFlight());
            player.setAllowFlight(true);
        }
        if (name.equals("magnet") || name.equals("repair")) {
            var task = FoliaScheduler.runEntityTaskTimer(plugin, player, () -> {
                if (!player.isOnline()) return;
                if (name.equals("magnet")) magnet(player, strength);
                else repair(player, strength);
            }, 1, settings.pulseTicks());
            pulses.put(taskKey, task);
        }
    }

    private void deactivate(String name, Player player) {
        UUID id = player.getUniqueId();
        active.get(name).remove(id);
        var task = pulses.remove(name + ":" + id);
        if (task != null) task.cancel();
        if (name.equals("flight")) {
            Boolean previous = priorFlight.remove(id);
            if (previous != null && !previous && player.getGameMode() != GameMode.CREATIVE
                    && player.getGameMode() != GameMode.SPECTATOR) {
                player.setFlying(false);
                player.setAllowFlight(false);
            }
        }
    }

    public void suspend(Player player) {
        for (String name : EFFECTS) if (personalActive(player, name)) deactivate(name, player);
    }

    private void magnet(Player player, int amplifier) {
        if (!allowedWorld.test(player.getWorld().getName())) return;
        var origin = player.getLocation();
        double radius = Math.min(16, settings.magnetRadius() + amplifier);
        for (var entity : player.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof Item item)) continue;
            FoliaScheduler.runEntityTask(plugin, item, () -> {
                if (!item.isValid() || item.getPickupDelay() > 0) return;
                UUID owner = item.getOwner();
                if (owner != null && !owner.equals(player.getUniqueId())) return;
                Vector direction = origin.toVector().subtract(item.getLocation().toVector());
                if (direction.lengthSquared() > 0.1) item.setVelocity(direction.normalize().multiply(0.35));
            });
        }
    }

    private void repair(Player player, int amplifier) {
        if (!allowedWorld.test(player.getWorld().getName())) return;
        var item = player.getInventory().getItemInMainHand();
        if (!(item.getItemMeta() instanceof Damageable damage) || !damage.hasDamage()) return;
        damage.setDamage(Math.max(0, damage.getDamage() - settings.repairAmount() * (amplifier + 1)));
        item.setItemMeta(damage);
        player.getInventory().setItemInMainHand(item);
    }

    public boolean startEvent(String effect, int amplifier, int seconds, long now) {
        effect = effect.toLowerCase(Locale.ROOT);
        GameplaySettings s = settings;
        if (!s.eventsEnabled() || !EVENT_EFFECTS.contains(effect) || amplifier < 0
                || amplifier > s.maxMultiplier() - 2 || seconds < 1 || seconds > s.eventMaxSeconds()) return false;
        if (currentEvent(now) != null) return false;
        return event.compareAndSet(null, new Event(effect, amplifier, now + seconds * 1000L));
    }

    public Event currentEvent(long now) {
        Event current = event.get();
        if (current != null && current.expiresAt() <= now) {
            event.compareAndSet(current, null);
            return null;
        }
        return current;
    }

    public void stopEvent() { event.set(null); }

    public int multiplier(Player player, String effect) {
        return multiplier(player, effect, 1);
    }

    public int multiplier(Player player, String effect, int externalPersonal) {
        if (!allowedWorld.test(player.getWorld().getName())) return 1;
        Map<UUID, Integer> players = active.get(effect);
        Integer personal = players == null ? null : players.get(player.getUniqueId());
        int personalMultiplier = personal == null ? externalPersonal : personal + 2;
        Event current = currentEvent(System.currentTimeMillis());
        int global = 1;
        if (current != null && current.effect().equals(effect) && allowedWorld.test(player.getWorld().getName())
                && (settings.eventWorlds().isEmpty() || settings.eventWorlds().stream()
                .anyMatch(w -> w.equalsIgnoreCase(player.getWorld().getName())))
                && player.hasPermission("ezboost.event.receive")) global = current.amplifier() + 2;
        return Math.min(settings.maxMultiplier(), settings.additive()
                ? personalMultiplier + global - 1 : Math.max(personalMultiplier, global));
    }

    public boolean personalActive(Player player, String name) {
        var players = active.get(name);
        return players != null && players.containsKey(player.getUniqueId());
    }
}
