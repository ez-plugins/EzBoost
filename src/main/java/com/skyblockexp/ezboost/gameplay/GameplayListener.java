package com.skyblockexp.ezboost.gameplay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class GameplayListener implements Listener {
    private final GameplayBoosts boosts;
    private final NamespacedKey placedKey;
    private final Map<UUID, Streak> streaks = new ConcurrentHashMap<>();
    private record Streak(int count, long lastKill) {}

    public GameplayListener(JavaPlugin plugin, GameplayBoosts boosts) {
        this.boosts = boosts;
        placedKey = new NamespacedKey(plugin, "placed-ores");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        var block = event.getBlockPlaced();
        if (!boosts.settings().ores().contains(block.getType().name())) return;
        Set<Long> placed = placed(block.getChunk());
        placed.add(position(block));
        save(block.getChunk(), placed);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakBlock(BlockBreakEvent event) {
        var block = event.getBlock();
        var player = event.getPlayer();
        if (player.getGameMode() == org.bukkit.GameMode.CREATIVE || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
        String material = block.getType().name();
        boolean ore = boosts.settings().ores().contains(material);
        boolean crop = boosts.settings().crops().contains(material);
        if (!ore && !crop) return;
        boolean placed = false;
        if (ore) {
            Set<Long> positions = placed(block.getChunk());
            placed = positions.remove(position(block));
            if (placed) save(block.getChunk(), positions);
        }
        if (!event.isDropItems() || placed) return;
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (ore && tool.containsEnchantment(Enchantment.SILK_TOUCH)) return;
        if (crop && (!(block.getBlockData() instanceof org.bukkit.block.data.Ageable age)
                || age.getAge() != age.getMaximumAge())) return;
        int multiplier = boosts.multiplier(player, ore ? "mining_fortune" : "farming");
        if (multiplier > 1) {
            for (ItemStack drop : block.getDrops(tool, player)) {
                dropExtra(block.getLocation().add(0.5, 0.5, 0.5), drop, multiplier - 1);
            }
        }
        if (ore) {
            int treasure = boosts.multiplier(player, "treasure");
            if (treasure > 1 && ThreadLocalRandom.current().nextDouble()
                    < Math.min(1, boosts.settings().treasureChance() * (treasure - 1))) {
                block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5),
                        new ItemStack(boosts.settings().treasureMaterial()));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item item)) return;
        int multiplier = boosts.multiplier(event.getPlayer(), "fishing");
        if (multiplier > 1) dropExtra(event.getPlayer().getLocation(), item.getItemStack(), multiplier - 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void kill(EntityDeathEvent event) {
        if (event.getEntity() instanceof Player) return;
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        int loot = boosts.multiplier(killer, "loot");
        if (loot > 1) {
            var extra = new ArrayList<ItemStack>();
            for (ItemStack drop : event.getDrops()) {
                if (boosts.settings().lootMaterials().contains(drop.getType().name())) {
                    for (int i = 1; i < loot; i++) extra.add(drop.clone());
                }
            }
            event.getDrops().addAll(extra);
        }
        int hunting = boosts.multiplier(killer, "hunting");
        int streak = boosts.multiplier(killer, "lucky_streak");
        int bonus = hunting;
        if (streak > 1) {
            long now = System.currentTimeMillis();
            Streak next = streaks.compute(killer.getUniqueId(), (id, old) ->
                    new Streak(old == null || now - old.lastKill() > boosts.settings().streakTimeout() * 1000L
                            ? 1 : old.count() + 1, now));
            if (next.count() % boosts.settings().streakKills() == 0) bonus = Math.max(bonus, streak);
        }
        if (bonus > 1) event.setDroppedExp((int) Math.min(Integer.MAX_VALUE, (long) event.getDroppedExp() * bonus));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof Monster)) return;
        long time = player.getWorld().getTime();
        int start = boosts.settings().nightStart(), end = boosts.settings().nightEnd();
        boolean night = start <= end ? time >= start && time <= end : time >= start || time <= end;
        int multiplier = boosts.multiplier(player, "night_hunter");
        if (night && multiplier > 1) event.setDamage(event.getDamage() * multiplier);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) { streaks.remove(event.getPlayer().getUniqueId()); }

    private void dropExtra(org.bukkit.Location location, ItemStack stack, int copies) {
        for (int i = 0; i < copies; i++) {
            location.getWorld().dropItemNaturally(location, stack.clone());
        }
    }

    private static long position(org.bukkit.block.Block b) {
        return ((long) b.getY() << 8) | ((b.getX() & 15) << 4) | (b.getZ() & 15);
    }

    private Set<Long> placed(org.bukkit.Chunk chunk) {
        long[] values = chunk.getPersistentDataContainer().get(placedKey, PersistentDataType.LONG_ARRAY);
        Set<Long> set = new HashSet<>();
        if (values != null) Arrays.stream(values).forEach(set::add);
        return set;
    }

    private void save(org.bukkit.Chunk chunk, Set<Long> set) {
        if (set.isEmpty()) chunk.getPersistentDataContainer().remove(placedKey);
        else chunk.getPersistentDataContainer().set(placedKey, PersistentDataType.LONG_ARRAY,
                set.stream().mapToLong(Long::longValue).toArray());
    }
}
