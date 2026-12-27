package org.fousas.util;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.nbt.CompoundBinaryTag;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.fousas.KitCreatorPlugin;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Server side of {@link ItemData}: the same comparisons, applied to real item stacks. */
public final class ItemMatcher {
    private final KitCreatorPlugin plugin;
    private ItemData.Rules rules;

    public ItemMatcher(KitCreatorPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        FileConfiguration config = plugin.getConfig();
        rules = new ItemData.Rules(
                List.copyOf(config.getStringList("custom-items.id-keys")),
                List.copyOf(config.getStringList("custom-items.durability-keys")),
                List.copyOf(config.getStringList("custom-items.ignored-keys")));
    }

    /** Equal for items that may fill the same kit slot, whatever their durability. */
    public Object kind(ItemStack item) {
        return ItemData.kind(tag(item), rules);
    }

    public Map<String, String> identity(ItemStack item) {
        return ItemData.identity(tag(item), rules);
    }

    public List<String> stateKeys(ItemStack item) {
        return ItemData.stateKeys(tag(item), rules);
    }

    /** Orders copies of one kind, most durability left first. Use a new comparator for each sort. */
    public Comparator<ItemStack> mostDurableFirst() {
        // Reading an item's data is comparatively slow, so it is done once per item.
        Map<ItemStack, Double> custom = new IdentityHashMap<>();
        // An item without the custom key has not been used yet, so it counts as full.
        Comparator<ItemStack> byCustom = Comparator.comparingDouble(item -> custom.computeIfAbsent(item,
                key -> ItemData.customDurability(tag(key), rules).orElse(Double.MAX_VALUE)));
        return byCustom.thenComparingInt(ItemMatcher::remainingDurability).reversed();
    }

    /** The new version of {@code old}, keeping its amount and how worn it is. */
    public ItemStack upgrade(ItemStack old, ItemStack template) {
        CompoundBinaryTag merged = ItemData.upgrade(tag(old), tag(template), rules);

        int oldMax = maxDurability(old);
        int newMax = maxDurability(template);
        int damage = damage(old);
        if (damage > 0 && oldMax > 0 && newMax > 0) {
            // Keep the same share of durability if the maximum changed.
            int scaled = (int) Math.round(damage * (double) newMax / oldMax);
            merged = ItemData.withDamage(merged, Math.max(1, Math.min(newMax - 1, scaled)));
        }
        return ItemStack.deserializeBytes(ItemData.write(merged));
    }

    private static CompoundBinaryTag tag(ItemStack item) {
        return ItemData.read(item.serializeAsBytes());
    }

    private static int remainingDurability(ItemStack item) {
        return maxDurability(item) - damage(item);
    }

    private static int maxDurability(ItemStack item) {
        Integer max = item.getData(DataComponentTypes.MAX_DAMAGE);
        return max == null ? 0 : max;
    }

    private static int damage(ItemStack item) {
        Integer damage = item.getData(DataComponentTypes.DAMAGE);
        return damage == null ? 0 : damage;
    }
}
