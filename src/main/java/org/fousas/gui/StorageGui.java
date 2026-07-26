package org.fousas.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.fousas.model.KitDefinition;
import org.fousas.model.KitInventoryHolder;
import org.fousas.model.KitStorage;
import org.fousas.model.KitViewMode;
import org.fousas.model.StoredItem;
import org.fousas.util.ItemCodec;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class StorageGui {
    public static final int SIZE = 27;
    public static final int WITHDRAW_SIZE = 54;
    public static final int WITHDRAW_ITEMS_PER_PAGE = 45;
    public static final int ADD_SLOT = 18;
    public static final int DELETE_SLOT = 19;
    public static final int MANAGE_SLOT = 20;
    public static final int BACK_SLOT = 22;
    public static final int WITHDRAW_SLOT = 24;
    public static final int LOCK_SLOT = 11;
    public static final int KIT_PREVIEW_SLOT = 13;
    public static final int CLEAR_RESTRICTIONS_SLOT = 15;
    public static final int RELOCATE_SLOT = 25;
    public static final int DEPOSIT_SLOT = 26;
    public static final int WITHDRAW_PREV_SLOT = 45;
    public static final int WITHDRAW_BACK_SLOT = 49;
    public static final int WITHDRAW_NEXT_SLOT = 53;

    public void openMain(Player player, KitStorage storage) {
        Inventory inventory = Bukkit.createInventory(new KitInventoryHolder(storage.townId(), KitViewMode.MAIN),
                SIZE, Component.text("Kit Storage", NamedTextColor.DARK_AQUA));
        drawKits(inventory, storage, null);
        inventory.setItem(ADD_SLOT, button(Material.EMERALD, "Add Kit", NamedTextColor.GREEN));
        inventory.setItem(DELETE_SLOT, button(Material.BARRIER, "Delete Kit", NamedTextColor.RED));
        inventory.setItem(MANAGE_SLOT, button(Material.WRITABLE_BOOK, "Kit Settings", NamedTextColor.GOLD));
        inventory.setItem(WITHDRAW_SLOT, button(Material.CHEST_MINECART, "Withdraw", NamedTextColor.LIGHT_PURPLE));
        inventory.setItem(RELOCATE_SLOT, button(Material.COMPASS, "Relocate", NamedTextColor.YELLOW));
        inventory.setItem(DEPOSIT_SLOT, button(Material.HOPPER, "Deposit", NamedTextColor.AQUA));
        player.openInventory(inventory);
    }

    public void openAdminMain(Player player, KitStorage storage) {
        Inventory inventory = Bukkit.createInventory(new KitInventoryHolder(storage.townId(), KitViewMode.MAIN, true),
                SIZE, Component.text("Kit Storage Admin", NamedTextColor.DARK_AQUA));
        drawKits(inventory, storage, null);
        player.openInventory(inventory);
    }

    public void openDelete(Player player, KitStorage storage) {
        Inventory inventory = Bukkit.createInventory(new KitInventoryHolder(storage.townId(), KitViewMode.DELETE),
                SIZE, Component.text("Delete Kit", NamedTextColor.RED));
        drawKits(inventory, storage, "Click to delete");
        inventory.setItem(BACK_SLOT, button(Material.ARROW, "Back", NamedTextColor.YELLOW));
        player.openInventory(inventory);
    }

    public void openWithdraw(Player player, KitStorage storage, int requestedPage) {
        List<StoredItem> items = storedItems(storage);
        int maxPage = Math.max(0, (items.size() - 1) / WITHDRAW_ITEMS_PER_PAGE);
        int page = Math.max(0, Math.min(requestedPage, maxPage));

        KitInventoryHolder holder = new KitInventoryHolder(storage.townId(), KitViewMode.WITHDRAW, page);
        Inventory inventory = Bukkit.createInventory(holder,
                WITHDRAW_SIZE, Component.text("Withdraw Items", NamedTextColor.LIGHT_PURPLE));
        int start = page * WITHDRAW_ITEMS_PER_PAGE;
        int end = Math.min(items.size(), start + WITHDRAW_ITEMS_PER_PAGE);
        for (int index = start; index < end; index++) {
            int slot = index - start;
            StoredItem storedItem = items.get(index);
            holder.bindItem(slot, storedItem.itemBase64());
            inventory.setItem(slot, storedItemIcon(storedItem));
        }

        if (page > 0) {
            inventory.setItem(WITHDRAW_PREV_SLOT, button(Material.ARROW, "Previous", NamedTextColor.YELLOW));
        }
        inventory.setItem(WITHDRAW_BACK_SLOT, button(Material.BARRIER, "Back", NamedTextColor.RED));
        if (page < maxPage) {
            inventory.setItem(WITHDRAW_NEXT_SLOT, button(Material.ARROW, "Next", NamedTextColor.YELLOW));
        }
        player.openInventory(inventory);
    }

    public void openManage(Player player, KitStorage storage) {
        Inventory inventory = Bukkit.createInventory(new KitInventoryHolder(storage.townId(), KitViewMode.MANAGE),
                SIZE, Component.text("Kit Settings", NamedTextColor.GOLD));
        drawKits(inventory, storage, "Click to manage");
        inventory.setItem(BACK_SLOT, button(Material.ARROW, "Back", NamedTextColor.YELLOW));
        player.openInventory(inventory);
    }

    public void openKitSettings(Player player, KitStorage storage, KitDefinition kit) {
        Inventory inventory = Bukkit.createInventory(new KitInventoryHolder(storage.townId(), KitViewMode.KIT_SETTINGS, kit.id()),
                SIZE, Component.text("Kit Settings", NamedTextColor.GOLD));
        inventory.setItem(KIT_PREVIEW_SLOT, kitIcon(kit, null));
        inventory.setItem(LOCK_SLOT, button(kit.locked() ? Material.LEVER : Material.TRIPWIRE_HOOK,
                kit.locked() ? "Unlock Kit" : "Lock Kit",
                kit.locked() ? NamedTextColor.GREEN : NamedTextColor.RED));
        inventory.setItem(CLEAR_RESTRICTIONS_SLOT, button(Material.MILK_BUCKET,
                "Clear Restrictions", NamedTextColor.AQUA));
        inventory.setItem(BACK_SLOT, button(Material.ARROW, "Back", NamedTextColor.YELLOW));
        player.openInventory(inventory);
    }

    private void drawKits(Inventory inventory, KitStorage storage, String actionText) {
        for (int i = 0; i < storage.kits().size() && i < KitStorage.MAX_KITS; i++) {
            KitDefinition kit = storage.kits().get(i);
            inventory.setItem(i, kitIcon(kit, actionText));
        }
    }

    private ItemStack kitIcon(KitDefinition kit, String actionText) {
        ItemStack icon = ItemCodec.decode(kit.iconBase64()).clone();
        icon.setAmount(1);

        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(kit.name(), actionText == null ? NamedTextColor.AQUA : NamedTextColor.RED));
            List<Component> lore = kitLore(kit);
            if (actionText != null) {
                lore.add(Component.empty());
                lore.add(Component.text(actionText, NamedTextColor.RED));
            }
            if (kit.locked()) {
                lore.add(Component.text("Locked", NamedTextColor.RED));
            } else if (kit.restricted()) {
                lore.add(Component.text("Restricted", NamedTextColor.YELLOW));
            } else {
                lore.add(Component.text("Public", NamedTextColor.GREEN));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private List<Component> kitLore(KitDefinition kit) {
        Map<String, KitLine> lines = new LinkedHashMap<>();
        for (ItemStack item : kit.items()) {
            String signature = ItemCodec.signature(item);
            lines.compute(signature, (ignored, existing) -> {
                if (existing == null) {
                    return new KitLine(item.getAmount(), itemName(item));
                }
                existing.add(item.getAmount());
                return existing;
            });
        }

        List<Component> lore = new ArrayList<>();
        for (KitLine line : lines.values()) {
            lore.add(Component.text("x" + line.amount() + " " + line.name(), NamedTextColor.GRAY));
        }
        return lore;
    }

    public List<StoredItem> storedItems(KitStorage storage) {
        return storage.stock().values().stream()
                .filter(item -> item.amount() > 0L)
                .sorted(Comparator.comparing(item -> itemName(ItemCodec.decode(item.itemBase64()))))
                .toList();
    }

    private ItemStack storedItemIcon(StoredItem storedItem) {
        ItemStack icon = ItemCodec.decode(storedItem.itemBase64()).clone();
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            List<Component> lore = new ArrayList<>();
            List<Component> existingLore = meta.lore();
            if (existingLore != null && !existingLore.isEmpty()) {
                lore.addAll(existingLore);
                lore.add(Component.empty());
            }
            lore.add(Component.text("Stored: x" + storedItem.amount(), NamedTextColor.GRAY));
            lore.add(Component.text("Click to withdraw", NamedTextColor.LIGHT_PURPLE));
            meta.lore(lore);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    public static ItemStack modelOnlyIcon(ItemStack source) {
        ItemStack icon = new ItemStack(source.getType());
        ItemMeta sourceMeta = source.getItemMeta();
        ItemMeta iconMeta = icon.getItemMeta();
        if (sourceMeta != null && iconMeta != null) {
            if (sourceMeta.hasItemModel()) {
                iconMeta.setItemModel(sourceMeta.getItemModel());
            }
            if (sourceMeta.hasCustomModelDataComponent()) {
                iconMeta.setCustomModelDataComponent(sourceMeta.getCustomModelDataComponent());
            }
            icon.setItemMeta(iconMeta);
        }
        return icon;
    }

    private ItemStack button(Material material, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.addItemFlags(ItemFlag.values());
            item.setItemMeta(meta);
        }
        return item;
    }

    private String itemName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        }
        if (meta != null && meta.hasItemName()) {
            return PlainTextComponentSerializer.plainText().serialize(meta.itemName());
        }
        String raw = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] words = raw.split(" ");
        for (int i = 0; i < words.length; i++) {
            if (!words[i].isEmpty()) {
                words[i] = Character.toUpperCase(words[i].charAt(0)) + words[i].substring(1);
            }
        }
        return String.join(" ", words);
    }

    private static final class KitLine {
        private int amount;
        private final String name;

        private KitLine(int amount, String name) {
            this.amount = amount;
            this.name = name;
        }

        int amount() {
            return amount;
        }

        String name() {
            return name;
        }

        void add(int amount) {
            this.amount += amount;
        }
    }
}
