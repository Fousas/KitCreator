package org.fousas.util;

import org.bukkit.inventory.ItemStack;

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
}
