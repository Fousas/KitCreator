package org.fousas.model;

import org.bukkit.inventory.ItemStack;
import org.fousas.util.ItemCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class KitDefinition {
    private final String id;
    private final String name;
    private final String iconBase64;
    private final int cooldownSeconds;
    private final List<KitItem> kitItems;
    private final Map<UUID, String> allowedPlayers;
    private boolean restricted;
    private boolean locked;

    public KitDefinition(String id,
                         String name,
                         String iconBase64,
                         int cooldownSeconds,
                         List<KitItem> kitItems,
                         Map<UUID, String> allowedPlayers,
                         boolean restricted,
                         boolean locked) {
        this.id = id;
        this.name = name;
        this.iconBase64 = iconBase64;
        this.cooldownSeconds = cooldownSeconds;
        this.kitItems = List.copyOf(kitItems);
        this.allowedPlayers = new LinkedHashMap<>(allowedPlayers);
        this.restricted = restricted;
        this.locked = locked;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String iconBase64() {
        return iconBase64;
    }

    public int cooldownSeconds() {
        return cooldownSeconds;
    }

    public List<String> itemBase64() {
        return kitItems.stream()
                .map(KitItem::itemBase64)
                .toList();
    }

    public List<KitItem> kitItems() {
        return kitItems;
    }

    public Map<UUID, String> allowedPlayers() {
        return allowedPlayers;
    }

    public boolean restricted() {
        return restricted;
    }

    public boolean locked() {
        return locked;
    }

    public void locked(boolean locked) {
        this.locked = locked;
    }

    public boolean canTake(UUID playerId, boolean manager) {
        if (manager) {
            return true;
        }
        if (locked) {
            return false;
        }
        return !restricted || allowedPlayers.containsKey(playerId);
    }

    public void allowTake(UUID playerId, String playerName) {
        restricted = true;
        allowedPlayers.put(playerId, playerName);
    }

    public String denyTake(UUID playerId) {
        return allowedPlayers.remove(playerId);
    }

    public void clearRestrictions() {
        restricted = false;
        allowedPlayers.clear();
    }

    public List<ItemStack> items() {
        List<ItemStack> items = new ArrayList<>();
        for (KitItem kitItem : kitItems) {
            items.add(ItemCodec.decode(kitItem.itemBase64()));
        }
        return items;
    }

    public Map<String, Integer> requiredAmounts() {
        Map<String, Integer> required = new LinkedHashMap<>();
        for (KitItem kitItem : kitItems) {
            ItemStack item = ItemCodec.decode(kitItem.itemBase64());
            String signature = ItemCodec.signature(item);
            required.merge(signature, item.getAmount(), Integer::sum);
        }
        return required;
    }
}
