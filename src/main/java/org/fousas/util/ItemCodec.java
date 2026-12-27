package org.fousas.util;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Base64;

public final class ItemCodec {
    private ItemCodec() {
    }

    public static boolean isRealItem(ItemStack item) {
        return item != null && !item.getType().isAir() && item.getAmount() > 0;
    }

    public static String encode(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack decode(String encoded) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(encoded));
    }

    public static String signature(ItemStack item) {
        ItemStack copy = item.clone();
        copy.setAmount(1);
        return encode(copy);
    }

    public static String displayName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        }
        if (meta != null && meta.hasItemName()) {
            return PlainTextComponentSerializer.plainText().serialize(meta.itemName());
        }
        return KitItemPolicy.itemName(item);
    }
}
