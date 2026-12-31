package com.skyblockexp.ezboost.command;

import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.boost.BoostManager.ActivationSource;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.gui.BoostGui;
import com.skyblockexp.ezboost.storage.BoostLeaderboard;
import com.skyblockexp.ezboost.storage.BoostPurchaseRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public final class BoostCommand implements CommandExecutor, TabCompleter {
    private final BoostManager boostManager;
    private final BoostGui boostGui;
    private final Messages messages;
    private final com.skyblockexp.ezboost.gameplay.DailyClaims dailyClaims;
    private final com.skyblockexp.ezboost.gui.BoostTokenFactory tokens;

    public BoostCommand(BoostManager boostManager, BoostGui boostGui, Messages messages) {
        this(boostManager, boostGui, messages, null, null);
    }

    public BoostCommand(BoostManager boostManager, BoostGui boostGui, Messages messages,
                        com.skyblockexp.ezboost.gameplay.DailyClaims dailyClaims,
                        com.skyblockexp.ezboost.gui.BoostTokenFactory tokens) {
        this.boostManager = Objects.requireNonNull(boostManager, "boostManager");
        this.boostGui = Objects.requireNonNull(boostGui, "boostGui");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.dailyClaims = dailyClaims;
        this.tokens = tokens;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.message("only-players"));
            return true;
        }
        // Support /boost about for admins
        if (args.length >= 1 && "about".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("ezboost.admin")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            org.bukkit.plugin.Plugin plugin = org.bukkit.Bukkit.getPluginManager().getPlugin("EzBoost");
            String pluginVersion = plugin != null ? plugin.getDescription().getVersion() : "unknown";
            String serverVersion = org.bukkit.Bukkit.getBukkitVersion();
            String serverType = org.bukkit.Bukkit.getVersion();
            String database = boostManager.storageDescription();
            String about = messages.plain("about",
                    Placeholder.parsed("server-version", serverVersion),
                    Placeholder.parsed("server-type", serverType),
                    Placeholder.parsed("database", database),
                    Placeholder.parsed("plugin-version", pluginVersion),
                    Placeholder.parsed("boosts", String.valueOf(boostManager.totalBoostCount())),
                    Placeholder.parsed("replace-active-boost", String.valueOf(boostManager.replaceActiveBoostEnabled())),
                    Placeholder.parsed("refund-on-fail", String.valueOf(boostManager.refundOnFailEnabled())),
                    Placeholder.parsed("keep-boost-on-death", String.valueOf(boostManager.keepBoostOnDeathEnabled())),
                    Placeholder.parsed("reapply-on-join", String.valueOf(boostManager.reapplyOnJoinEnabled())),
                    Placeholder.parsed("send-expired-message", String.valueOf(boostManager.sendExpiredMessageEnabled())),
                    Placeholder.parsed("cooldown-per-boost-type", String.valueOf(boostManager.cooldownPerBoostTypeEnabled())),
                    Placeholder.parsed("economy-enabled", String.valueOf(boostManager.economyEnabledInConfig())),
                    Placeholder.parsed("vault-hook", String.valueOf(boostManager.vaultHookAvailable())),
                    Placeholder.parsed("duration-min", String.valueOf(boostManager.limitsDurationMin())),
                    Placeholder.parsed("duration-max", String.valueOf(boostManager.limitsDurationMax())),
                    Placeholder.parsed("amplifier-min", String.valueOf(boostManager.limitsAmplifierMin())),
                    Placeholder.parsed("amplifier-max", String.valueOf(boostManager.limitsAmplifierMax()))
            );
            for (String line : about.split("\\n")) {
                sender.sendMessage(line);
            }
            return true;
        }
        if (args.length == 0) {
            if (boostGui.isEnabled()) {
                boostGui.open(player);
            } else {
                player.sendMessage("\u00a7eUsage: /boost <boostKey>");
            }
            return true;
        }
        String boostKey = args[0].toLowerCase(Locale.ROOT);
        if ("categories".equals(boostKey)) {
            boostGui.openCategories(player);
            return true;
        }
        if ("category".equals(boostKey)) {
            if (args.length < 2) boostGui.openCategories(player);
            else boostGui.open(player, args[1]);
            return true;
        }
        if ("upgrade".equals(boostKey)) {
            if (!player.hasPermission("ezboost.upgrade")) {
                player.sendMessage(messages.message("no-permission"));
                return true;
            }
            var gameplay = boostManager.gameplay();
            if (gameplay == null || tokens == null || args.length < 2) {
                player.sendMessage("§eUsage: /boost upgrade <source>");
                return true;
            }
            String source = args[1].toLowerCase(Locale.ROOT);
            var recipe = gameplay.settings().tokenUpgrades().get(source);
            var target = recipe == null ? null : boostManager.getBoost(recipe.target(), player).orElse(null);
            if (target == null || !target.enabled() || (target.permission() != null && !target.permission().isBlank()
                    && !player.hasPermission(target.permission()))) {
                player.sendMessage("§cThis token upgrade is unavailable.");
                return true;
            }
            var inventory = player.getInventory();
            var contents = inventory.getStorageContents();
            var matching = new ArrayList<Integer>();
            int count = 0;
            for (int i = 0; i < contents.length; i++) {
                var item = contents[i];
                if (item == null || !item.hasItemMeta()) continue;
                String key = item.getItemMeta().getPersistentDataContainer().get(tokens.tokenKey(),
                        org.bukkit.persistence.PersistentDataType.STRING);
                if (source.equals(key)) { matching.add(i); count += item.getAmount(); }
            }
            if (count < recipe.count()) {
                player.sendMessage("§cYou need " + recipe.count() + " " + source + " tokens.");
                return true;
            }
            int needed = recipe.count();
            for (int slot : matching) {
                var item = contents[slot];
                int take = Math.min(needed, item.getAmount());
                item.setAmount(item.getAmount() - take);
                inventory.setItem(slot, item.getAmount() == 0 ? null : item);
                if ((needed -= take) == 0) break;
            }
            inventory.addItem(tokens.createToken(target, 1)).values()
                    .forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            player.sendMessage("§aToken upgraded to " + target.key() + ".");
            return true;
        }

        if ("daily".equals(boostKey)) {
            var gameplay = boostManager.gameplay();
            if (dailyClaims == null || tokens == null || gameplay == null || !gameplay.settings().dailyEnabled()) {
                player.sendMessage("§cDaily rewards are disabled.");
                return true;
            }
            if (!player.hasPermission("ezboost.daily")) {
                player.sendMessage(messages.message("no-permission"));
                return true;
            }
            var boost = boostManager.getBoost(gameplay.settings().dailyBoost(), player).orElse(null);
            if (boost == null || !boost.enabled() || (boost.permission() != null && !boost.permission().isBlank()
                    && !player.hasPermission(boost.permission()))) {
                player.sendMessage("§cDaily reward is unavailable.");
                return true;
            }
            long now = System.currentTimeMillis() / 1000;
            long interval = gameplay.settings().dailyInterval();
            long remaining = dailyClaims.remaining(player.getUniqueId(), interval, now);
            if (remaining > 0) {
                player.sendMessage("§eNext daily reward in " + remaining + "s.");
                return true;
            }
            if (!dailyClaims.claim(player.getUniqueId(), interval, now)) {
                player.sendMessage("§cCould not save your claim. Contact an administrator.");
                return true;
            }
            var leftovers = player.getInventory().addItem(tokens.createToken(boost, 1));
            leftovers.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            player.sendMessage("§aDaily boost token claimed.");
            return true;
        }

        // /boost top [page]
        if ("top".equals(boostKey)) {
            if (!sender.hasPermission("ezboost.top")) {
                player.sendMessage(messages.message("no-permission"));
                return true;
            }
            BoostLeaderboard lb = boostManager.getLeaderboard();
            if (lb == null) {
                player.sendMessage(messages.message("top-unavailable"));
                return true;
            }
            List<BoostPurchaseRecord> top = lb.getTopBuyers(Math.max(1, boostManager.topSize()));
            if (top.isEmpty()) {
                player.sendMessage(messages.message("top-no-data"));
                return true;
            }
            player.sendMessage(messages.message("top-header"));
            for (int i = 0; i < top.size(); i++) {
                BoostPurchaseRecord r = top.get(i);
                player.sendMessage(messages.message("top-entry",
                        net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.parsed("rank",  String.valueOf(i + 1)),
                        net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.parsed("player", r.getPlayerName()),
                        net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.parsed("amount", String.valueOf(r.getTotalPurchases()))));
            }
            return true;
        }

        boostManager.activate(player, boostKey, ActivationSource.COMMAND);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> completions = new ArrayList<>();
            if (sender.hasPermission("ezboost.admin") && "about".startsWith(prefix)) {
                completions.add("about");
            }
            if (sender.hasPermission("ezboost.top") && "top".startsWith(prefix)) {
                completions.add("top");
            }
            if (sender instanceof Player) {
                if ("categories".startsWith(prefix)) completions.add("categories");
                if ("category".startsWith(prefix)) completions.add("category");
                if (sender.hasPermission("ezboost.daily") && "daily".startsWith(prefix)) completions.add("daily");
                if (sender.hasPermission("ezboost.upgrade") && "upgrade".startsWith(prefix)) completions.add("upgrade");
                for (String key : boostManager.getBoosts((Player)sender).keySet()) {
                    if (key.startsWith(prefix)) {
                        completions.add(key);
                    }
                }
            }
            return completions;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("category") && boostManager.gameplay() != null) {
            return new ArrayList<>(boostManager.gameplay().settings().categories().keySet());
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("upgrade") && sender.hasPermission("ezboost.upgrade")
                && boostManager.gameplay() != null) {
            return boostManager.gameplay().settings().tokenUpgrades().keySet().stream()
                    .filter(key -> key.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
