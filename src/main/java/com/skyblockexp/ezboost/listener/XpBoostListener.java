package com.skyblockexp.ezboost.listener;

import com.skyblockexp.ezboost.boost.XpBoostEffect;
import java.util.Objects;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerExpChangeEvent;

public final class XpBoostListener implements Listener {

    private final XpBoostEffect xpBoostEffect;
    private final com.skyblockexp.ezboost.gameplay.GameplayBoosts gameplay;

    public XpBoostListener(XpBoostEffect xpBoostEffect) {
        this(xpBoostEffect, null);
    }

    public XpBoostListener(XpBoostEffect xpBoostEffect, com.skyblockexp.ezboost.gameplay.GameplayBoosts gameplay) {
        this.xpBoostEffect = Objects.requireNonNull(xpBoostEffect, "xpBoostEffect");
        this.gameplay = gameplay;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onExpChange(PlayerExpChangeEvent event) {
        int personal = xpBoostEffect.getMultiplier(event.getPlayer());
        int multiplier = gameplay == null ? personal : gameplay.multiplier(event.getPlayer(), "xpboost", personal);
        if (multiplier > 1) event.setAmount((int) Math.min(Integer.MAX_VALUE, (long) event.getAmount() * multiplier));
    }
}
