package org.fousas.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.fousas.KitCreatorPlugin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class KitChestItemFactory {
    private final NamespacedKey kitChestKey;
    private final NamespacedKey townIdKey;

    public KitChestItemFactory(KitCreatorPlugin plugin) {
        this.kitChestKey = new NamespacedKey(plugin, "kit_chest");
        this.townIdKey = new NamespacedKey(plugin, "town_id");
    }

    public ItemStack createKitChestItem(UUID townId, String townName) {
        ItemStack item = new ItemStack(Material.ENDER_CHEST);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Kit Chest", NamedTextColor.DARK_AQUA));
            meta.lore(List.of(
                    Component.text("Town: " + townName, NamedTextColor.GRAY),
                    Component.text("Place inside the town home territory.", NamedTextColor.YELLOW)
            ));
            meta.addItemFlags(ItemFlag.values());
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(kitChestKey, PersistentDataType.BYTE, (byte) 1);
            pdc.set(townIdKey, PersistentDataType.STRING, townId.toString());
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean isKitChestItem(ItemStack item) {
        if (!ItemCodec.isRealItem(item) || item.getType() != Material.ENDER_CHEST || !item.hasItemMeta()) {
            return false;
        }
        Byte marker = item.getItemMeta().getPersistentDataContainer().get(kitChestKey, PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }

    public Optional<UUID> townIdFromItem(ItemStack item) {
        if (!isKitChestItem(item)) {
            return Optional.empty();
        }
        String townId = item.getItemMeta().getPersistentDataContainer().get(townIdKey, PersistentDataType.STRING);
        return uuidFromString(townId);
    }

    public void markBlock(Block block, UUID townId) {
        BlockState state = block.getState();
        if (!(state instanceof TileState tileState)) {
            return;
        }

        PersistentDataContainer pdc = tileState.getPersistentDataContainer();
        pdc.set(kitChestKey, PersistentDataType.BYTE, (byte) 1);
        pdc.set(townIdKey, PersistentDataType.STRING, townId.toString());
        tileState.update(true, false);
    }

    public boolean isKitChestBlock(Block block) {
        if (block.getType() != Material.ENDER_CHEST) {
            return false;
        }

        BlockState state = block.getState();
        if (!(state instanceof TileState tileState)) {
            return false;
        }

        Byte marker = tileState.getPersistentDataContainer().get(kitChestKey, PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }

    public Optional<UUID> townIdFromBlock(Block block) {
        if (!isKitChestBlock(block)) {
            return Optional.empty();
        }

        BlockState state = block.getState();
        if (!(state instanceof TileState tileState)) {
            return Optional.empty();
        }

        String townId = tileState.getPersistentDataContainer().get(townIdKey, PersistentDataType.STRING);
        return uuidFromString(townId);
    }

    private Optional<UUID> uuidFromString(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }

        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
