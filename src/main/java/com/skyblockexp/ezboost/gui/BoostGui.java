package com.skyblockexp.ezboost.gui;

import com.skyblockexp.ezboost.boost.BoostDefinition;
import com.skyblockexp.ezboost.boost.BoostEffect;
import com.skyblockexp.ezboost.boost.CustomBoostEffect;
import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.config.EzBoostConfig.GuiSettings;
import com.skyblockexp.ezboost.config.EzBoostConfig.FillerItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class BoostGui {
    private final JavaPlugin plugin;
    private final BoostManager boostManager;
    private GuiSettings settings;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final NamespacedKey boostKey;

    public BoostGui(JavaPlugin plugin, BoostManager boostManager, GuiSettings settings) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.boostManager = Objects.requireNonNull(boostManager, "boostManager");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.boostKey = new NamespacedKey(plugin, "boost-key");
    }

    public void reload(GuiSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public boolean isEnabled() {
        return settings.enabled();
    }

    public boolean closeOnClick() {
        return settings.closeOnClick();
    }

    public void open(Player player) {
        open(player, null);
    }

    public void open(Player player, String category) {
        if (!settings.enabled()) {
            return;
        }
        Component title = miniMessage.deserialize(settings.title());
        if (category != null) {
            title = title.append(Component.text(" | " + category, net.kyori.adventure.text.format.NamedTextColor.DARK_GRAY));
        }
        BoostGuiHolder holder = new BoostGuiHolder(category);
        Inventory inventory = createInventory(holder, title);
        holder.setInventory(inventory);
        fillInventory(inventory, player);
        player.openInventory(inventory);
    }

    public void openCategories(Player player) {
        if (!settings.enabled() || boostManager.gameplay() == null) return;
        var categories = boostManager.gameplay().settings().categories();
        List<String> names = new ArrayList<>(categories.keySet());
        if (names.stream().noneMatch(n -> n.equalsIgnoreCase("Other"))) names.add("Other");
        int size = Math.min(54, Math.max(9, ((names.size() + 8) / 9) * 9));
        CategoryHolder holder = new CategoryHolder();
        Inventory inventory = Bukkit.createInventory(holder, size, "Boost Categories");
        holder.setInventory(inventory);
        for (int i = 0; i < Math.min(size, names.size()); i++) {
            Material icon = switch (names.get(i).toLowerCase(Locale.ROOT)) {
                case "movement" -> Material.FEATHER;
                case "gathering" -> Material.DIAMOND_PICKAXE;
                case "combat" -> Material.IRON_SWORD;
                case "rewards" -> Material.EMERALD;
                default -> Material.BOOK;
            };
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName("§b" + names.get(i));
            meta.getPersistentDataContainer().set(categoryKey(), PersistentDataType.STRING, names.get(i));
            item.setItemMeta(meta);
            inventory.setItem(i, item);
        }
        player.openInventory(inventory);
    }

    public NamespacedKey categoryKey() { return new NamespacedKey(plugin, "category"); }

    public void openCategoriesLater(Player player) {
        com.skyblockexp.ezboost.FoliaScheduler.runEntityTask(plugin, player, () -> openCategories(player));
    }

    public void openCategoryLater(Player player, String category) {
        com.skyblockexp.ezboost.FoliaScheduler.runEntityTask(plugin, player, () -> open(player, category));
    }

    private boolean inCategory(String key, String category) {
        if (category == null || boostManager.gameplay() == null) return true;
        String found = "Other";
        for (var entry : boostManager.gameplay().settings().categories().entrySet()) {
            if (entry.getValue().stream().anyMatch(k -> k.equalsIgnoreCase(key))) {
                found = entry.getKey();
                break;
            }
        }
        return found.equalsIgnoreCase(category);
    }

    public void refresh(Player player, Inventory inventory) {
        fillInventory(inventory, player);
    }

    public NamespacedKey boostKey() {
        return boostKey;
    }

    private void fillInventory(Inventory inventory, Player player) {
        inventory.clear();
        fillFiller(inventory);
        Map<String, BoostDefinition> boosts = boostManager.getBoosts(player);
        String category = inventory.getHolder() instanceof BoostGuiHolder holder ? holder.category() : null;
        int categorySlot = 0;
        for (Map.Entry<String, BoostDefinition> entry : boosts.entrySet()) {
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            if (!inCategory(key, category)) continue;
            Integer slot = category == null ? settings.slots().get(key) : categorySlot++;
            if (slot == null || slot < 0 || slot >= inventory.getSize()) {
                continue;
            }
            inventory.setItem(slot, createBoostItem(player, entry.getValue()));
        }
        if (boostManager.gameplay() != null && !boostManager.gameplay().settings().categories().isEmpty()) {
            for (int slot = inventory.getSize() - 1; slot >= 0; slot--) {
                if (settings.slots().containsValue(slot)) continue;
                ItemStack button = new ItemStack(Material.BOOK);
                ItemMeta meta = button.getItemMeta();
                meta.setDisplayName("Boost Categories");
                meta.getPersistentDataContainer().set(categoryKey(), PersistentDataType.STRING, "");
                button.setItemMeta(meta);
                inventory.setItem(slot, button);
                break;
            }
        }
    }

    private void fillFiller(Inventory inventory) {
        FillerItem filler = settings.filler();
        if (filler == null || filler.material() == Material.AIR) {
            return;
        }
        ItemStack item = new ItemStack(filler.material());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            ItemMetaCompat.setDisplayName(meta, miniMessage.deserialize(filler.name()));
            if (filler.lore() != null && !filler.lore().isEmpty()) {
                List<Component> lore = new ArrayList<>();
                for (String line : filler.lore()) {
                    lore.add(miniMessage.deserialize(line));
                }
                ItemMetaCompat.setLore(meta, lore);
            }
            item.setItemMeta(meta);
        }
        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) {
                inventory.setItem(i, item);
            }
        }
    }

    private ItemStack createBoostItem(Player player, BoostDefinition boost) {
        ItemStack item = new ItemStack(boost.icon());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        ItemMetaCompat.setDisplayName(meta, miniMessage.deserialize(boost.displayName()));
        List<Component> lore = new ArrayList<>();
        // Add effect info to lore (include per-effect cooldown remaining when applicable)
        if (settings.showEffects()) {
            for (BoostEffect effect : boost.effects()) {
                String effectLine;
                if (effect.type() != null) {
                    effectLine = "Effect: " + effect.type().getKey().getKey() + " (" + effect.amplifier() + ")";
                } else {
                    CustomBoostEffect custom = boostManager.getCustomEffect(effect.customName());
                    String name = custom != null ? custom.getName() : effect.customName();
                    effectLine = "Effect: " + name + " (" + effect.amplifier() + ")";
                }
                // If per-effect cooldowns are enabled, append remaining seconds if present
                long rem = boostManager.getCooldownRemainingForEffect(player, effect);
                if (rem > 0) {
                    effectLine += " - Cooldown: " + rem + "s";
                }
                lore.add(Component.text(effectLine));
            }
        }
        String status = statusFor(player, boost);
        for (String line : settings.loreLines()) {
            lore.add(miniMessage.deserialize(line,
                Placeholder.parsed("duration", String.valueOf(boost.durationSeconds())),
                Placeholder.parsed("cooldown", String.valueOf(boost.cooldownSeconds())),
                Placeholder.parsed("cost", boostManager.currencyFormatter().format(boost.cost())),
                Placeholder.parsed("cost_compact", boostManager.currencyFormatter().formatCompact(boost.cost())),
                Placeholder.parsed("status", status)));
        }
        ItemMetaCompat.setLore(meta, lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(boostKey, PersistentDataType.STRING, boost.key());
        item.setItemMeta(meta);
        return item;
    }

    private String statusFor(Player player, BoostDefinition boost) {
        if (!boost.enabled()) {
            return settings.status("locked", "Locked");
        }
        if (boost.permission() != null && !boost.permission().isBlank() && !player.hasPermission(boost.permission())) {
            return settings.status("locked", "Locked");
        }
        if (boostManager.isActive(player, boost.key())) {
            return settings.status("active", "Active");
        }
        long cooldown = boostManager.getCooldownRemaining(player, boost.key());
        if (cooldown > 0) {
            return settings.status("cooldown", "Cooldown");
        }
        // Affordability check (economy-aware)
        double cost = boost.cost();
        if (cost > 0.0 && !boostManager.canAfford(player, cost)) {
            return settings.status("insufficient", "Insufficient");
        }
        return settings.status("available", "Available");
    }

    
    
    public void refreshAllOpenGuis() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory openInv = player.getOpenInventory().getTopInventory();
            if (openInv.getHolder() instanceof BoostGuiHolder) {
                refresh(player, openInv);
            }
        }
    }

    private Inventory createInventory(BoostGuiHolder holder, Component title) {
        String legacyTitle = LegacyComponentSerializer.legacySection().serialize(title);
        return Bukkit.createInventory(holder, settings.size(), legacyTitle);
    }
}
