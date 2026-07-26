package org.fousas.model;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class KitInventoryHolder implements InventoryHolder {
    private final UUID townId;
    private final KitViewMode mode;
    private final String selectedKitId;
    private final int page;
    private final boolean adminView;
    private final Map<Integer, String> itemBase64BySlot = new HashMap<>();

    public KitInventoryHolder(UUID townId, KitViewMode mode) {
        this(townId, mode, null, 0, false);
    }

    public KitInventoryHolder(UUID townId, KitViewMode mode, boolean adminView) {
        this(townId, mode, null, 0, adminView);
    }

    public KitInventoryHolder(UUID townId, KitViewMode mode, String selectedKitId) {
        this(townId, mode, selectedKitId, 0, false);
    }

    public KitInventoryHolder(UUID townId, KitViewMode mode, int page) {
        this(townId, mode, null, page, false);
    }

    private KitInventoryHolder(UUID townId, KitViewMode mode, String selectedKitId, int page, boolean adminView) {
        this.townId = townId;
        this.mode = mode;
        this.selectedKitId = selectedKitId;
        this.page = page;
        this.adminView = adminView;
    }

    public UUID townId() {
        return townId;
    }

    public KitViewMode mode() {
        return mode;
    }

    public String selectedKitId() {
        return selectedKitId;
    }

    public int page() {
        return page;
    }

    public boolean adminView() {
        return adminView;
    }

    public void bindItem(int slot, String itemBase64) {
        itemBase64BySlot.put(slot, itemBase64);
    }

    public String itemBase64At(int slot) {
        return itemBase64BySlot.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return null;
    }
}
