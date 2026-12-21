package com.skyblockexp.ezboost.update;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

/** Loaded only when the server provides Spigot's chat API. */
final class SpigotNotificationSender {
    private SpigotNotificationSender() {}

    static void send(Player player, String text, String url, String hover) {
        TextComponent message = new TextComponent(TextComponent.fromLegacyText(text));
        message.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
        message.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(hover)));
        player.spigot().sendMessage(message);
    }
}
