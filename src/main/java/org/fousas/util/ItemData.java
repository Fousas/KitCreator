package org.fousas.util;

import net.kyori.adventure.nbt.BinaryTag;
import net.kyori.adventure.nbt.BinaryTagIO;
import net.kyori.adventure.nbt.CompoundBinaryTag;
import net.kyori.adventure.nbt.NumberBinaryTag;
import net.kyori.adventure.nbt.StringBinaryTag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Reads the raw data of a serialized item so that custom items from any plugin can be compared
 * without using that plugin's API. Keys are recognised by their names, and server owners can add
 * their own in the config for plugins that name things differently.
 */
public final class ItemData {
    private static final String COMPONENTS = "components";
    private static final String CUSTOM_DATA = "minecraft:custom_data";
    private static final String DAMAGE = "minecraft:damage";
    private static final String REPAIR_COST = "minecraft:repair_cost";
    private static final String LORE = "minecraft:lore";
    private static final Set<String> IDENTITY_WORDS = Set.of("id", "type", "item", "namespace");
    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private ItemData() {
    }

    /** Extra key names from the config. All three may be empty. */
    public record Rules(List<String> idKeys, List<String> durabilityKeys, List<String> ignoredKeys) {
        public static final Rules AUTOMATIC = new Rules(List.of(), List.of(), List.of());
    }

    public static CompoundBinaryTag read(byte[] bytes) {
        try {
            return BinaryTagIO.unlimitedReader().read(new ByteArrayInputStream(bytes), BinaryTagIO.Compression.GZIP);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public static byte[] write(CompoundBinaryTag tag) {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            BinaryTagIO.writer().write(tag, output, BinaryTagIO.Compression.GZIP);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * What an item is, ignoring how worn it is: stack size, damage, repair cost, custom durability
     * and per-copy unique ids are removed. Two items with an equal result can fill the same kit slot.
     */
    public static CompoundBinaryTag kind(CompoundBinaryTag item, Rules rules) {
        CompoundBinaryTag components = item.getCompound(COMPONENTS).remove(DAMAGE).remove(REPAIR_COST);
        CompoundBinaryTag customData = components.getCompound(CUSTOM_DATA);
        boolean customDurability = false;
        for (Leaf leaf : leaves(customData)) {
            boolean durability = isDurabilityRelated(leaf, rules);
            customDurability |= durability;
            if (isWear(leaf, rules) || isPerCopy(leaf, rules)) {
                customData = without(customData, leaf.path(), 0);
            }
        }
        // Plugins with their own durability usually print it in the lore.
        if (customDurability) {
            components = components.remove(LORE);
        }
        components = customData.keySet().isEmpty()
                ? components.remove(CUSTOM_DATA)
                : components.put(CUSTOM_DATA, customData);
        return item.remove("count").remove("DataVersion").put(COMPONENTS, components);
    }

    /** The keys that say which custom item this is. Empty for vanilla items. */
    public static Map<String, String> identity(CompoundBinaryTag item, Rules rules) {
        Map<String, String> configured = new TreeMap<>();
        Map<String, String> detected = new TreeMap<>();
        for (Leaf leaf : leaves(customData(item))) {
            if (!(leaf.value() instanceof StringBinaryTag text) || text.value().isBlank()) {
                continue;
            }
            if (listed(rules.idKeys(), leaf)) {
                configured.put(leaf.display(), text.value());
            } else if (IDENTITY_WORDS.contains(leaf.words().getLast()) && !isPerCopy(leaf, rules)) {
                detected.put(leaf.display(), text.value());
            }
        }
        return configured.isEmpty() ? detected : configured;
    }

    /** Remaining custom durability, if the item carries its own. */
    public static OptionalDouble customDurability(CompoundBinaryTag item, Rules rules) {
        for (Leaf leaf : leaves(customData(item))) {
            if (isWear(leaf, rules) && leaf.value() instanceof NumberBinaryTag number) {
                return OptionalDouble.of(number.doubleValue());
            }
        }
        return OptionalDouble.empty();
    }

    /** Names of the custom data keys that differ between copies of the same item. */
    public static List<String> stateKeys(CompoundBinaryTag item, Rules rules) {
        return leaves(customData(item)).stream()
                .filter(leaf -> isWear(leaf, rules) || isPerCopy(leaf, rules))
                .map(Leaf::display)
                .sorted()
                .toList();
    }

    /**
     * Builds the new version of {@code old} from {@code template}: everything comes from the template
     * except this copy's stack size, repair cost, custom durability and unique ids.
     * Vanilla damage is left to the caller, which knows both items' maximum durability.
     */
    public static CompoundBinaryTag upgrade(CompoundBinaryTag old, CompoundBinaryTag template, Rules rules) {
        CompoundBinaryTag oldComponents = old.getCompound(COMPONENTS);
        CompoundBinaryTag components = template.getCompound(COMPONENTS).remove(DAMAGE).remove(REPAIR_COST);
        BinaryTag repairCost = oldComponents.get(REPAIR_COST);
        if (repairCost != null) {
            components = components.put(REPAIR_COST, repairCost);
        }

        CompoundBinaryTag customData = components.getCompound(CUSTOM_DATA);
        for (Leaf leaf : leaves(oldComponents.getCompound(CUSTOM_DATA))) {
            if (isWear(leaf, rules) || isPerCopy(leaf, rules)) {
                customData = with(customData, leaf.path(), 0, leaf.value());
            }
        }
        if (!customData.keySet().isEmpty()) {
            components = components.put(CUSTOM_DATA, customData);
        }
        return template.put(COMPONENTS, components).putInt("count", old.getInt("count", 1));
    }

    public static CompoundBinaryTag withDamage(CompoundBinaryTag item, int damage) {
        CompoundBinaryTag components = item.getCompound(COMPONENTS);
        components = damage > 0 ? components.putInt(DAMAGE, damage) : components.remove(DAMAGE);
        return item.put(COMPONENTS, components);
    }

    private static CompoundBinaryTag customData(CompoundBinaryTag item) {
        return item.getCompound(COMPONENTS).getCompound(CUSTOM_DATA);
    }

    private static boolean isDurabilityRelated(Leaf leaf, Rules rules) {
        return listed(rules.durabilityKeys(), leaf) || leaf.words().contains("durability");
    }

    private static boolean isWear(Leaf leaf, Rules rules) {
        return leaf.value() instanceof NumberBinaryTag
                && (listed(rules.durabilityKeys(), leaf)
                || leaf.words().contains("durability") && !leaf.words().contains("max"));
    }

    private static boolean isPerCopy(Leaf leaf, Rules rules) {
        if (listed(rules.ignoredKeys(), leaf)) {
            return true;
        }
        // Ownership is meaningful, so soulbound items of different players stay different.
        if (leaf.words().contains("owner") || leaf.words().contains("soulbound")) {
            return false;
        }
        return leaf.words().contains("uuid")
                || leaf.value() instanceof StringBinaryTag text && UUID_TEXT.matcher(text.value()).matches();
    }

    private static boolean listed(List<String> keys, Leaf leaf) {
        String full = leaf.display();
        return keys.stream().anyMatch(key -> full.equals(key)
                || full.endsWith("/" + key)
                || leaf.name().equals(key)
                || leaf.shortName().equals(key));
    }

    private static List<Leaf> leaves(CompoundBinaryTag root) {
        List<Leaf> leaves = new ArrayList<>();
        collect(root, new ArrayList<>(), leaves);
        return leaves;
    }

    private static void collect(CompoundBinaryTag tag, List<String> path, List<Leaf> leaves) {
        for (String key : tag.keySet()) {
            path.add(key);
            BinaryTag value = tag.get(key);
            if (value instanceof CompoundBinaryTag child) {
                collect(child, path, leaves);
            } else {
                leaves.add(new Leaf(List.copyOf(path), value));
            }
            path.removeLast();
        }
    }

    private static CompoundBinaryTag without(CompoundBinaryTag tag, List<String> path, int depth) {
        String key = path.get(depth);
        if (depth == path.size() - 1) {
            return tag.remove(key);
        }
        CompoundBinaryTag child = without(tag.getCompound(key), path, depth + 1);
        return child.keySet().isEmpty() ? tag.remove(key) : tag.put(key, child);
    }

    private static CompoundBinaryTag with(CompoundBinaryTag tag, List<String> path, int depth, BinaryTag value) {
        String key = path.get(depth);
        if (depth == path.size() - 1) {
            return tag.put(key, value);
        }
        return tag.put(key, with(tag.getCompound(key), path, depth + 1, value));
    }

    private record Leaf(List<String> path, BinaryTag value) {
        /** The last key without its plugin namespace: "oraxen:durability" gives "durability". */
        String name() {
            return path.getLast();
        }

        String shortName() {
            return name().substring(name().indexOf(':') + 1);
        }

        List<String> words() {
            String name = shortName();
            List<String> parts = Arrays.stream(name.replaceAll("([a-z])([A-Z])", "$1 $2")
                            .toLowerCase(Locale.ROOT)
                            .split("[^a-z0-9]+"))
                    .filter(part -> !part.isEmpty())
                    .toList();
            return parts.isEmpty() ? List.of("") : parts;
        }

        String display() {
            return String.join("/", path);
        }
    }
}
