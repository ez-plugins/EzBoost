package com.skyblockexp.ezboost.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class BoostGuiHolder implements InventoryHolder {
    private Inventory inventory;
    private final String category;

    public BoostGuiHolder() { this(null); }
    public BoostGuiHolder(String category) { this.category = category; }
    public String category() { return category; }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
