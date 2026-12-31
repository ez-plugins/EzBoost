package com.skyblockexp.ezboost.command;

import com.skyblockexp.ezboost.boost.BoostDefinition;
import com.skyblockexp.ezboost.boost.BoostManager;
import com.skyblockexp.ezboost.storage.BoostLeaderboard;
import com.skyblockexp.ezboost.config.Messages;
import com.skyblockexp.ezboost.gui.AdminBoostCreationGui;
import com.skyblockexp.ezboost.gui.BoostTokenFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Handles the /ezboost admin command, including reload and token-give functionality.
 * Provides tab completion for subcommands and arguments.
 */
public final class EzBoostCommand implements CommandExecutor, TabCompleter {
    private final BoostManager boostManager;
    private final Messages messages;
    private final BoostTokenFactory tokenFactory;
    private final AdminBoostCreationGui adminGui;
    private final Runnable reloadAction;

    /**
     * Constructs a new EzBoostCommand handler.
     * @param boostManager The boost manager instance
     * @param messages The messages configuration
     * @param tokenFactory The boost token item factory
     * @param adminGui The admin boost creation GUI
     * @param reloadAction Runnable to reload plugin configuration
     */
    public EzBoostCommand(BoostManager boostManager, Messages messages, BoostTokenFactory tokenFactory, AdminBoostCreationGui adminGui, Runnable reloadAction) {
        this.boostManager = Objects.requireNonNull(boostManager, "boostManager");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.tokenFactory = Objects.requireNonNull(tokenFactory, "tokenFactory");
        this.adminGui = Objects.requireNonNull(adminGui, "adminGui");
        this.reloadAction = Objects.requireNonNull(reloadAction, "reloadAction");
    }

    /**
     * Handles the /ezboost command execution.
     * Supported: reload, give <player> <boostKey> [amount]
     * @param sender Command sender
     * @param command Command object
     * @param label Command label
     * @param args Command arguments
     * @return true if handled
     */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("Usage: /ezboost reload|give <player> <boostKey> [amount]|create [continue]|stats|doctor [player]");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("event")) {
            if (!sender.hasPermission("ezboost.admin")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            var gameplay = boostManager.gameplay();
            if (gameplay == null || !gameplay.settings().eventsEnabled()) {
                sender.sendMessage("§cServer events are disabled.");
                return true;
            }
            if (args.length == 2 && args[1].equalsIgnoreCase("stop")) {
                gameplay.stopEvent();
                sender.sendMessage("§aServer event stopped.");
                return true;
            }
            if (args.length == 2 && args[1].equalsIgnoreCase("status")) {
                var event = gameplay.currentEvent(System.currentTimeMillis());
                sender.sendMessage(event == null ? "§eNo active server event." :
                        "§a" + event.effect() + " " + (event.amplifier() + 2) + "x, "
                                + Math.max(0, (event.expiresAt() - System.currentTimeMillis()) / 1000) + "s remaining.");
                return true;
            }
            if (args.length == 5 && args[1].equalsIgnoreCase("start")) {
                try {
                    int multiplier = Integer.parseInt(args[3]);
                    int seconds = Integer.parseInt(args[4]);
                    if (multiplier >= 2 && gameplay.startEvent(args[2], multiplier - 2, seconds, System.currentTimeMillis())) {
                        sender.sendMessage("§aServer event started.");
                    } else sender.sendMessage("§cInvalid event settings or another event is active.");
                } catch (NumberFormatException ex) {
                    sender.sendMessage("§cMultiplier and seconds must be whole numbers.");
                }
                return true;
            }
            sender.sendMessage("Usage: /ezboost event <start effect multiplier seconds|stop|status>");
            return true;
        }
        if (sub.equals("doctor")) {
            if (!sender.hasPermission("ezboost.admin")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            if (args.length > 2) {
                sender.sendMessage("Usage: /ezboost doctor [online-player]");
                return true;
            }
            Player target = args.length == 2 ? Bukkit.getPlayerExact(args[1]) : null;
            if (args.length == 2 && target == null) {
                sender.sendMessage(messages.message("invalid-target"));
                return true;
            }
            List<String> issues = boostManager.diagnostics(target);
            sender.sendMessage("§6EzBoost diagnostics");
            if (issues.isEmpty()) {
                sender.sendMessage("§aNo issues found in the loaded configuration"
                        + (target == null ? ". Use /ezboost doctor <player> to check permissions." : " or player permissions."));
            } else {
                for (String issue : issues) sender.sendMessage("§e- " + issue);
            }
            return true;
        }
        if (sub.equals("reload")) {
            if (!sender.hasPermission("ezboost.reload")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            reloadAction.run();
            sender.sendMessage(messages.message("reload"));
            return true;
        }
        if (sub.equals("give")) {
            if (!sender.hasPermission("ezboost.give")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage("Usage: /ezboost give <player> <boostKey> [amount]");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(messages.message("invalid-target"));
                return true;
            }
            String boostKey = args[2].toLowerCase(Locale.ROOT);
            BoostDefinition definition = boostManager.getBoost(boostKey, target).orElse(null);
            if (definition == null) {
                sender.sendMessage(messages.message("boost-not-found"));
                return true;
            }
            int amount = 1;
            if (args.length > 3) {
                try {
                    amount = Integer.parseInt(args[3]);
                } catch (NumberFormatException ignored) {
                    amount = 1;
                }
            }
            if (amount <= 0) {
                amount = 1;
            }
            ItemStack item = tokenFactory.createToken(definition, amount);
            target.getInventory().addItem(item);
            sender.sendMessage(messages.message("token-given",
                    Placeholder.parsed("player", target.getName()),
                    Placeholder.parsed("boost", definition.key()),
                    Placeholder.parsed("amount", String.valueOf(amount))));
            return true;
        }
        if (sub.equals("create")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("This command can only be used by players.");
                return true;
            }
            if (!sender.hasPermission("ezboost.admin")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            if (args.length > 1 && "continue".equalsIgnoreCase(args[1])) {
                // Continue last session
                if (adminGui.hasSavedState(player)) {
                    adminGui.open(player); // This will load the saved state
                } else {
                    sender.sendMessage("§cNo previous boost creation session found to continue.");
                }
            } else {
                // Start new session
                adminGui.open(player);
            }
            return true;
        }
        if (sub.equals("about")) {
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
        if (sub.equals("stats")) {
            if (!sender.hasPermission("ezboost.stats")) {
                sender.sendMessage(messages.message("no-permission"));
                return true;
            }
            if (args.length > 2) {
                sender.sendMessage("Usage: /ezboost stats [player]");
                return true;
            }
            Player player;
            if (args.length == 2) {
                if (!sender.hasPermission("ezboost.stats.others")) {
                    sender.sendMessage(messages.message("no-permission"));
                    return true;
                }
                player = Bukkit.getPlayerExact(args[1]);
                if (player == null) {
                    sender.sendMessage(messages.message("invalid-target"));
                    return true;
                }
            } else if (sender instanceof Player self) {
                player = self;
            } else {
                sender.sendMessage(messages.message("only-players"));
                return true;
            }
            int purchases = 0;
            BoostLeaderboard lb = boostManager.getLeaderboard();
            if (lb != null) {
                purchases = lb.getPurchases(player.getUniqueId());
            }
            sender.sendMessage(args.length == 2
                    ? messages.message("stats-other-header", Placeholder.unparsed("player", player.getName()))
                    : messages.message("stats-header"));
            sender.sendMessage(messages.message("stats-purchases",
                    Placeholder.parsed("amount", String.valueOf(purchases))));
            String activeKey = boostManager.getActiveBoostKey(player);
            if (activeKey != null) {
                long remaining = boostManager.getActiveBoostTimeRemaining(player);
                String displayName = boostManager.getBoost(activeKey, player)
                        .map(BoostDefinition::displayName)
                        .orElse(activeKey);
                sender.sendMessage(messages.message("stats-active-boost",
                        Placeholder.parsed("boost", displayName),
                        Placeholder.parsed("time", String.valueOf(remaining))));
            } else {
                sender.sendMessage(messages.message("stats-no-active-boost"));
            }
            return true;
        }
        sender.sendMessage("Usage: /ezboost reload|give <player> <boostKey> [amount]|create|stats|doctor [player]");
        return true;
    }

    /**
     * Provides tab completion for /ezboost subcommands and arguments.
     * @param sender Command sender
     * @param command Command object
     * @param alias Command alias
     * @param args Command arguments
     * @return List of tab completions
     */
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> completions = new ArrayList<>();
            if (sender.hasPermission("ezboost.reload")) {
                completions.add("reload");
            }
            if (sender.hasPermission("ezboost.give")) {
                completions.add("give");
            }
            if (sender.hasPermission("ezboost.admin")) {
                completions.add("create");
                completions.add("about");
                completions.add("doctor");
                completions.add("event");
            }
            if (sender.hasPermission("ezboost.stats")) {
                completions.add("stats");
            }
            return completions;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("stats")
                && sender.hasPermission("ezboost.stats") && sender.hasPermission("ezboost.stats.others")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    names.add(player.getName());
                }
            }
            return names;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("create") && sender.hasPermission("ezboost.admin")) {
            return List.of("continue");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("doctor") && sender.hasPermission("ezboost.admin")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) names.add(player.getName());
            return names;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("event") && sender.hasPermission("ezboost.admin")) {
            if (args.length == 2) return List.of("start", "stop", "status");
            if (args.length == 3 && args[1].equalsIgnoreCase("start")) {
                return new ArrayList<>(com.skyblockexp.ezboost.gameplay.GameplayBoosts.EVENT_EFFECTS);
            }
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give") && sender.hasPermission("ezboost.give")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                names.add(player.getName());
            }
            return names;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give") && sender.hasPermission("ezboost.give") && sender instanceof Player) {
            return new ArrayList<>(boostManager.getBoosts((Player)sender).keySet());
        }
        return List.of();
    }
}
