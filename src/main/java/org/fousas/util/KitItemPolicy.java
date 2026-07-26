package org.fousas.util;

import org.bukkit.Material;
import org.bukkit.block.Container;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class KitItemPolicy {
    private static final Set<String> ORE_RESOURCE_MATERIALS = Set.of(
            "RAW_IRON",
            "RAW_GOLD",
            "RAW_COPPER",
            "RAW_IRON_BLOCK",
            "RAW_GOLD_BLOCK",
            "RAW_COPPER_BLOCK",
            "IRON_INGOT",
            "GOLD_INGOT",
            "COPPER_INGOT",
            "NETHERITE_INGOT",
            "NETHERITE_SCRAP",
            "IRON_NUGGET",
            "GOLD_NUGGET",
            "DIAMOND",
            "EMERALD",
            "COAL",
            "LAPIS_LAZULI",
            "REDSTONE",
            "QUARTZ",
            "IRON_BLOCK",
            "GOLD_BLOCK",
            "COPPER_BLOCK",
            "NETHERITE_BLOCK",
            "DIAMOND_BLOCK",
            "EMERALD_BLOCK",
            "COAL_BLOCK",
            "LAPIS_BLOCK",
            "REDSTONE_BLOCK",
            "QUARTZ_BLOCK",
            "ANCIENT_DEBRIS"
    );

    private static final Set<String> STORAGE_MATERIALS = Set.of(
            "CHEST",
            "TRAPPED_CHEST",
            "ENDER_CHEST",
            "BARREL",
            "HOPPER",
            "DROPPER",
            "DISPENSER",
            "FURNACE",
            "BLAST_FURNACE",
            "SMOKER",
            "BREWING_STAND",
            "CHISELED_BOOKSHELF",
            "DECORATED_POT",
            "CRAFTER",
            "CHEST_MINECART",
            "HOPPER_MINECART",
            "BUNDLE"
    );

    private KitItemPolicy() {
    }

    public static Optional<String> blockedReason(ItemStack item) {
        if (!ItemCodec.isRealItem(item)) {
            return Optional.empty();
        }

        Material material = item.getType();
        if (isOreResource(material)) {
            return Optional.of("ores and ore resources are not allowed in kits");
        }

        if (isStorageItem(item)) {
            return Optional.of("storage items are not allowed in kits");
        }

        return Optional.empty();
    }

    public static String itemName(ItemStack item) {
        String raw = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] words = raw.split(" ");
        for (int i = 0; i < words.length; i++) {
            if (!words[i].isEmpty()) {
                words[i] = Character.toUpperCase(words[i].charAt(0)) + words[i].substring(1);
            }
        }
        return String.join(" ", words);
    }

    private static boolean isOreResource(Material material) {
        String name = material.name();
        return name.endsWith("_ORE") || ORE_RESOURCE_MATERIALS.contains(name);
    }

    private static boolean isStorageItem(ItemStack item) {
        String name = item.getType().name();
        if (STORAGE_MATERIALS.contains(name)
                || name.endsWith("_SHULKER_BOX")
                || name.endsWith("_CHEST_BOAT")
                || name.endsWith("_BUNDLE")) {
            return true;
        }

        ItemMeta meta = item.getItemMeta();
        return meta instanceof BlockStateMeta blockStateMeta
                && blockStateMeta.getBlockState() instanceof Container;
    }
}
