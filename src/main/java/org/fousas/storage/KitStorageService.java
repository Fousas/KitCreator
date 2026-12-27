package org.fousas.storage;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.fousas.KitCreatorPlugin;
import org.fousas.gui.StorageGui;
import org.fousas.model.KitAccess;
import org.fousas.model.KitDefinition;
import org.fousas.model.KitItem;
import org.fousas.model.KitStorage;
import org.fousas.model.StorageLocation;
import org.fousas.model.StoredItem;
import org.fousas.model.TrustedPlayer;
import org.fousas.storage.backend.MySQLStorageBackend;
import org.fousas.storage.backend.StorageBackend;
import org.fousas.storage.backend.StorageYAMLCodec;
import org.fousas.storage.backend.YAMLStorageBackend;
import org.fousas.util.ItemCodec;
import org.fousas.util.ItemMatcher;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public final class KitStorageService {
    private final KitCreatorPlugin plugin;
    private final ItemMatcher matcher;
    private final StorageBackend backend;
    private final long sharedCacheTicks;
    private final Map<UUID, KitStorage> byTown = new LinkedHashMap<>();
    private final Map<StorageLocation, UUID> byLocation = new HashMap<>();
    private final Set<UUID> dirtyTowns = Collections.synchronizedSet(new HashSet<>());
    private final AtomicInteger activeSaves = new AtomicInteger();
    private BukkitTask pendingSave;
    private BukkitTask refreshTask;

    public KitStorageService(KitCreatorPlugin plugin, ItemMatcher matcher) {
        this.matcher = matcher;
        this.plugin = plugin;
        String mode = plugin.getConfig().getString("storage.mode", "yaml").trim().toLowerCase();
        this.backend = switch (mode) {
            case "mysql", "mariadb", "db", "database" -> new MySQLStorageBackend(plugin);
            default -> new YAMLStorageBackend(new File(plugin.getDataFolder(), "storages.yml"), plugin.getLogger());
        };
        this.sharedCacheTicks = Math.max(1L, plugin.getConfig().getLong("storage.cache-seconds", 5L)) * 20L;
    }

    public void load() {
        cancelRefreshTask();
        replaceStorages(storagesFromConfig(backend.load()));
        startRefreshTask();
        plugin.getLogger().info("KitCreator storage backend: " + backend.name());
    }

    private List<KitStorage> storagesFromConfig(YamlConfiguration config) {
        List<KitStorage> storages = new ArrayList<>();
        ConfigurationSection root = config.getConfigurationSection("towns");
        if (root == null) {
            return storages;
        }

        for (String key : root.getKeys(false)) {
            try {
                ConfigurationSection section = root.getConfigurationSection(key);
                if (section == null) {
                    continue;
                }

                UUID townId = UUID.fromString(key);
                String townName = section.getString("town-name", "Unknown");
                StorageLocation location = null;
                String locationKey = section.getString("location");
                if (locationKey != null && !locationKey.isBlank()) {
                    location = StorageLocation.fromKey(locationKey);
                }

                KitStorage storage = new KitStorage(townId, townName, location);
                loadTrusted(section.getConfigurationSection("trusted"), storage);
                loadKits(section.getMapList("kits"), storage);
                loadStock(section.getMapList("stock"), storage);
                loadCooldowns(section.getConfigurationSection("cooldowns"), storage);
                storages.add(storage);
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.WARNING, "Could not load kit storage for town " + key, exception);
            }
        }
        return storages;
    }

    private void replaceStorages(List<KitStorage> storages) {
        byTown.clear();
        byLocation.clear();
        for (KitStorage storage : storages) {
            byTown.put(storage.townId(), storage);
            if (storage.location() != null) {
                byLocation.put(storage.location(), storage.townId());
            }
        }
    }

    public void reload() {
        plugin.reloadConfig();
        matcher.reload();
        if (pendingSave != null) {
            pendingSave.cancel();
            pendingSave = null;
        }
        dirtyTowns.clear();
        load();
    }

    public List<KitStorage> storages() {
        refreshSharedCacheIfEmpty();
        return List.copyOf(byTown.values());
    }

    public Optional<KitStorage> storageAt(Block block) {
        if (block.getType() != Material.ENDER_CHEST) {
            return Optional.empty();
        }
        return storageAt(StorageLocation.fromBlock(block));
    }

    public Optional<KitStorage> storageAt(StorageLocation location) {
        UUID townId = byLocation.get(location);
        if (townId == null && backend.shared()) {
            refreshSharedCacheSync();
            townId = byLocation.get(location);
        }
        return townId == null ? Optional.empty() : Optional.ofNullable(byTown.get(townId));
    }

    public Optional<KitStorage> storageForTown(UUID townId) {
        if (!byTown.containsKey(townId) && backend.shared()) {
            refreshSharedCacheSync();
        }
        return Optional.ofNullable(byTown.get(townId));
    }

    public KitStorage createTownStorage(UUID townId, String townName) {
        KitStorage storage = byTown.computeIfAbsent(townId, ignored -> new KitStorage(townId, townName, null));
        storage.townName(townName);
        requestSave(storage);
        return storage;
    }

    public void placeStorage(KitStorage storage, StorageLocation location, String townName) {
        if (storage.location() != null) {
            byLocation.remove(storage.location());
        }
        storage.townName(townName);
        storage.location(location);
        byLocation.put(location, storage.townId());
        requestSave(storage);
    }

    public void markRelocating(KitStorage storage) {
        if (storage.location() != null) {
            byLocation.remove(storage.location());
        }
        storage.location(null);
        requestSave(storage);
    }

    public KitDefinition createKit(KitStorage storage,
                                   String name,
                                   String iconBase64,
                                   int cooldownSeconds,
                                   List<KitItem> snapshot) {
        KitDefinition kit = new KitDefinition(UUID.randomUUID().toString(), name, iconBase64,
                cooldownSeconds, snapshot, Map.of(), false, false);
        storage.kits().add(kit);
        requestSave(storage);
        return kit;
    }

    public KitDefinition deleteKit(KitStorage storage, int index) {
        KitDefinition removed = storage.kits().remove(index);
        storage.cooldowns().remove(removed.id());
        requestSave(storage);
        return removed;
    }

    public int resetCooldowns(KitStorage storage, KitDefinition kit) {
        Map<UUID, Long> removed = storage.cooldowns().remove(kit.id());
        if (removed == null || removed.isEmpty()) {
            return 0;
        }

        requestSave(storage);
        return removed.size();
    }

    public boolean resetCooldown(KitStorage storage, KitDefinition kit, UUID playerId) {
        Map<UUID, Long> cooldowns = storage.cooldowns().get(kit.id());
        if (cooldowns == null || cooldowns.remove(playerId) == null) {
            return false;
        }

        if (cooldowns.isEmpty()) {
            storage.cooldowns().remove(kit.id());
        }
        requestSave(storage);
        return true;
    }

    public DepositResult depositKitItems(Player player, KitStorage storage) {
        Set<Object> acceptedKinds = new HashSet<>();
        for (KitDefinition kit : storage.kits()) {
            for (ItemStack item : kit.items()) {
                acceptedKinds.add(matcher.kind(item));
            }
        }

        if (acceptedKinds.isEmpty()) {
            return new DepositResult(0);
        }

        PlayerInventory inventory = player.getInventory();
        int moved = 0;
        for (int slot = 9; slot <= 35; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (!ItemCodec.isRealItem(item)) {
                continue;
            }

            if (!acceptedKinds.contains(matcher.kind(item))) {
                continue;
            }

            // Stock is kept per exact item, so each copy keeps its own durability.
            addStock(storage.stock(), ItemCodec.signature(item), item.getAmount());
            moved += item.getAmount();
            inventory.setItem(slot, null);
        }

        if (moved > 0) {
            requestSave(storage);
        }
        return new DepositResult(moved);
    }

    public TakeResult takeKit(Player player, KitStorage storage, KitDefinition kit, boolean canTake) {
        if (!canTake) {
            return TakeResult.noPermission();
        }

        if (kit.kitItems().isEmpty()) {
            return TakeResult.emptyKit();
        }

        long now = System.currentTimeMillis();
        long remainingMillis = storage.cooldownRemainingMillis(kit.id(), player.getUniqueId(), now);
        if (remainingMillis > 0L) {
            return TakeResult.cooldown((remainingMillis + 999L) / 1000L);
        }

        KitSelection selection = selectStock(storage, kit).orElse(null);
        if (selection == null) {
            return TakeResult.notEnoughStock();
        }

        PlayerInventory inventory = player.getInventory();
        List<ItemPlacement> placements = placementPlan(inventory, selection.items()).orElse(null);
        if (placements == null) {
            return TakeResult.noSpace();
        }

        for (Map.Entry<String, Long> entry : selection.used().entrySet()) {
            StoredItem stored = storage.stock().get(entry.getKey());
            stored.remove(entry.getValue());
            if (stored.amount() <= 0L) {
                storage.stock().remove(entry.getKey());
            }
        }

        for (ItemPlacement placement : placements) {
            setKitSlot(inventory, placement.slot(), placement.item().clone());
        }
        if (kit.cooldownSeconds() > 0) {
            storage.setCooldown(kit.id(), player.getUniqueId(), now + (kit.cooldownSeconds() * 1000L));
        }
        requestSave(storage);
        return TakeResult.success();
    }

    public WithdrawResult withdrawStoredItem(Player player, KitStorage storage, String itemBase64) {
        StoredItem stored = storage.stock().get(itemBase64);
        if (stored == null || stored.amount() <= 0L) {
            return WithdrawResult.empty();
        }

        List<Integer> emptySlots = emptyStorageSlots(player.getInventory());
        if (emptySlots.isEmpty()) {
            return WithdrawResult.noSpace();
        }

        ItemStack prototype = ItemCodec.decode(itemBase64);
        int maxStackSize = Math.max(1, prototype.getMaxStackSize());
        int amount = maxStackSize > 1 ? (int) Math.min(maxStackSize, stored.amount()) : 1;
        PlayerInventory inventory = player.getInventory();

        if (amount <= 0) {
            return WithdrawResult.empty();
        }

        ItemStack withdrawn = prototype.clone();
        withdrawn.setAmount(amount);
        inventory.setItem(emptySlots.getFirst(), withdrawn);

        stored.remove(amount);
        if (stored.empty()) {
            storage.stock().remove(itemBase64);
        }
        requestSave(storage);
        return WithdrawResult.success(amount, 1);
    }

    public void requestSave() {
        dirtyTowns.addAll(byTown.keySet());
        scheduleSave();
    }

    public void requestSave(KitStorage storage) {
        dirtyTowns.add(storage.townId());
        scheduleSave();
    }

    private void scheduleSave() {
        if (pendingSave != null) {
            return;
        }

        pendingSave = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingSave = null;
            Set<UUID> dirty = dirtyTownIds();
            List<StorageSnapshot> snapshots = backend.shared() ? snapshot(dirty) : snapshot();
            activeSaves.incrementAndGet();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    if (backend.shared()) {
                        backend.saveDirty(snapshots);
                    } else {
                        backend.saveAll(snapshots);
                    }
                } finally {
                    activeSaves.decrementAndGet();
                }
            });
        }, 20L);
    }

    public void saveSync() {
        if (pendingSave != null) {
            pendingSave.cancel();
            pendingSave = null;
        }
        dirtyTowns.clear();
        backend.saveAll(snapshot());
    }

    public void close() {
        cancelRefreshTask();
        backend.close();
    }

    private Set<UUID> dirtyTownIds() {
        synchronized (dirtyTowns) {
            Set<UUID> dirty = new HashSet<>(dirtyTowns);
            dirtyTowns.removeAll(dirty);
            return dirty;
        }
    }

    private void startRefreshTask() {
        if (!backend.shared()) {
            return;
        }

        refreshTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            if (hasPendingWrites()) {
                return;
            }

            YamlConfiguration loaded;
            try {
                loaded = backend.load();
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.WARNING, "Could not refresh kit storages from shared backend.", exception);
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!hasPendingWrites()) {
                    replaceStorages(storagesFromConfig(loaded));
                }
            });
        }, sharedCacheTicks, sharedCacheTicks);
    }

    private void refreshSharedCacheIfEmpty() {
        if (backend.shared() && byTown.isEmpty()) {
            refreshSharedCacheSync();
        }
    }

    private void refreshSharedCacheSync() {
        if (!backend.shared() || hasPendingWrites()) {
            return;
        }

        replaceStorages(storagesFromConfig(backend.load()));
    }

    private boolean hasPendingWrites() {
        return pendingSave != null || !dirtyTowns.isEmpty() || activeSaves.get() > 0;
    }

    private void cancelRefreshTask() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    private List<Integer> emptyStorageSlots(PlayerInventory inventory) {
        List<Integer> slots = new ArrayList<>();
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (!ItemCodec.isRealItem(contents[slot])) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /**
     * Picks the stored items that would make up the kit, most durable first. The player receives
     * these stored items, not the kit's saved copies, so wear is never repaired.
     */
    private Optional<KitSelection> selectStock(KitStorage storage, KitDefinition kit) {
        Map<Object, List<ItemStack>> stockByKind = new HashMap<>();
        for (StoredItem stored : storage.stock().values()) {
            ItemStack item = ItemCodec.decode(stored.itemBase64());
            stockByKind.computeIfAbsent(matcher.kind(item), ignored -> new ArrayList<>()).add(item);
        }
        stockByKind.values().forEach(items -> items.sort(matcher.mostDurableFirst()));

        List<SelectedItem> selected = new ArrayList<>();
        Map<String, Long> used = new HashMap<>();
        for (KitItem kitItem : kit.kitItems()) {
            ItemStack wanted = ItemCodec.decode(kitItem.itemBase64());
            int missing = wanted.getAmount();
            int slot = kitItem.slot();
            for (ItemStack candidate : stockByKind.getOrDefault(matcher.kind(wanted), List.of())) {
                String signature = ItemCodec.signature(candidate);
                StoredItem stored = storage.stock().get(signature);
                if (stored == null) {
                    continue;
                }
                long available = stored.amount() - used.getOrDefault(signature, 0L);
                int amount = (int) Math.min(missing, available);
                if (amount <= 0) {
                    continue;
                }

                ItemStack item = candidate.clone();
                item.setAmount(amount);
                selected.add(new SelectedItem(slot, item));
                used.merge(signature, (long) amount, Long::sum);
                missing -= amount;
                // Items that differ cannot share a stack; the rest goes into any free slot.
                slot = KitItem.FLOATING_SLOT;
                if (missing == 0) {
                    break;
                }
            }
            if (missing > 0) {
                return Optional.empty();
            }
        }
        return Optional.of(new KitSelection(selected, used));
    }

    private Optional<List<ItemPlacement>> placementPlan(PlayerInventory inventory, List<SelectedItem> selected) {
        List<ItemPlacement> placements = new ArrayList<>();
        List<ItemStack> floatingItems = new ArrayList<>();
        List<Integer> reservedSlots = new ArrayList<>();

        for (SelectedItem selectedItem : selected) {
            if (selectedItem.slot() < 0) {
                floatingItems.add(selectedItem.item());
                continue;
            }

            if (reservedSlots.contains(selectedItem.slot()) || !isKitSlotEmpty(inventory, selectedItem.slot())) {
                return Optional.empty();
            }

            reservedSlots.add(selectedItem.slot());
            placements.add(new ItemPlacement(selectedItem.slot(), selectedItem.item()));
        }

        List<Integer> emptySlots = emptyStorageSlots(inventory).stream()
                .filter(slot -> !reservedSlots.contains(slot))
                .toList();
        if (emptySlots.size() < floatingItems.size()) {
            return Optional.empty();
        }

        for (int i = 0; i < floatingItems.size(); i++) {
            placements.add(new ItemPlacement(emptySlots.get(i), floatingItems.get(i)));
        }
        return Optional.of(placements);
    }

    private boolean isKitSlotEmpty(PlayerInventory inventory, int slot) {
        return switch (slot) {
            case KitItem.BOOTS_SLOT -> !ItemCodec.isRealItem(inventory.getBoots());
            case KitItem.LEGGINGS_SLOT -> !ItemCodec.isRealItem(inventory.getLeggings());
            case KitItem.CHESTPLATE_SLOT -> !ItemCodec.isRealItem(inventory.getChestplate());
            case KitItem.HELMET_SLOT -> !ItemCodec.isRealItem(inventory.getHelmet());
            case KitItem.OFFHAND_SLOT -> !ItemCodec.isRealItem(inventory.getItemInOffHand());
            default -> slot >= 0
                    && slot < inventory.getStorageContents().length
                    && !ItemCodec.isRealItem(inventory.getItem(slot));
        };
    }

    private void setKitSlot(PlayerInventory inventory, int slot, ItemStack item) {
        switch (slot) {
            case KitItem.BOOTS_SLOT -> inventory.setBoots(item);
            case KitItem.LEGGINGS_SLOT -> inventory.setLeggings(item);
            case KitItem.CHESTPLATE_SLOT -> inventory.setChestplate(item);
            case KitItem.HELMET_SLOT -> inventory.setHelmet(item);
            case KitItem.OFFHAND_SLOT -> inventory.setItemInOffHand(item);
            default -> inventory.setItem(slot, item);
        }
    }

    private void loadTrusted(ConfigurationSection section, KitStorage storage) {
        if (section == null) {
            return;
        }

        for (String uuidText : section.getKeys(false)) {
            UUID playerId = UUID.fromString(uuidText);
            String name = section.getString(uuidText + ".name", "Unknown");
            List<String> accessNames = section.getStringList(uuidText + ".permissions");
            EnumSet<KitAccess> accesses = EnumSet.noneOf(KitAccess.class);
            for (String accessName : accessNames) {
                KitAccess.fromInput(accessName).ifPresent(accesses::add);
            }
            if (!accesses.isEmpty()) {
                storage.trustedPlayers().put(playerId, new TrustedPlayer(name, accesses));
            }
        }
    }

    private void loadKits(List<Map<?, ?>> kitMaps, KitStorage storage) {
        for (Map<?, ?> kitMap : kitMaps) {
            String id = String.valueOf(kitMap.get("id"));
            String name = String.valueOf(kitMap.get("name"));
            String icon = String.valueOf(kitMap.get("icon"));
            Object cooldownRaw = kitMap.get("cooldown-seconds");
            int cooldown = cooldownRaw instanceof Number number ? number.intValue() : 0;
            List<KitItem> items = kitItems(asStringList(kitMap.get("items")), asIntegerList(kitMap.get("item-slots")));
            Map<UUID, String> allowedPlayers = allowedPlayers(kitMap.get("allowed-players"));
            boolean restricted = kitMap.containsKey("restricted")
                    ? booleanValue(kitMap.get("restricted"))
                    : !allowedPlayers.isEmpty();
            boolean locked = booleanValue(kitMap.get("locked"));
            storage.kits().add(new KitDefinition(id, name, icon, cooldown, items, allowedPlayers, restricted, locked));
        }
    }

    private void loadStock(List<Map<?, ?>> stockMaps, KitStorage storage) {
        for (Map<?, ?> stockMap : stockMaps) {
            String item = String.valueOf(stockMap.get("item"));
            Object amountRaw = stockMap.get("amount");
            long amount = amountRaw instanceof Number number ? number.longValue() : 0L;
            if (amount > 0) {
                addStock(storage.stock(), currentFormat(item), amount);
            }
        }
    }

    /**
     * Items saved by an older Minecraft version serialize differently now. Rewriting them on load
     * lets old stock and newly deposited copies be recognised as the same item.
     */
    private String currentFormat(String itemBase64) {
        try {
            return ItemCodec.signature(ItemCodec.decode(itemBase64));
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not read a stored item; keeping it unchanged.", exception);
            return itemBase64;
        }
    }

    private static void addStock(Map<String, StoredItem> stock, String signature, long amount) {
        stock.compute(signature, (ignored, existing) -> {
            if (existing == null) {
                return new StoredItem(signature, amount);
            }
            existing.add(amount);
            return existing;
        });
    }

    /**
     * Replaces old versions of an item, in stock and in kits of every town, with the version of
     * {@code template}. Each copy keeps its amount and durability. With {@code apply} false nothing
     * is changed and the result only describes what would happen.
     */
    public ItemUpdate updateItems(Predicate<ItemStack> isOldVersion, ItemStack template, boolean apply) {
        refreshSharedCacheSync();
        if (apply) {
            backup();
        }

        Map<String, Long> found = new LinkedHashMap<>();
        int kitCount = 0;
        int townCount = 0;
        long differentEnchantments = 0;
        for (KitStorage storage : byTown.values()) {
            boolean changed = false;

            Map<String, StoredItem> stock = new LinkedHashMap<>();
            for (StoredItem stored : storage.stock().values()) {
                ItemStack old = readable(stored.itemBase64());
                String updated = old == null ? null : updatedSignature(old, isOldVersion, template);
                if (updated == null) {
                    addStock(stock, stored.itemBase64(), stored.amount());
                    continue;
                }

                changed = true;
                found.merge(ItemCodec.displayName(old), stored.amount(), Long::sum);
                if (!old.getEnchantments().equals(template.getEnchantments())) {
                    differentEnchantments += stored.amount();
                }
                addStock(stock, updated, stored.amount());
            }

            for (KitDefinition kit : storage.kits()) {
                List<KitItem> items = new ArrayList<>();
                List<ItemStack> replaced = new ArrayList<>();
                for (KitItem kitItem : kit.kitItems()) {
                    ItemStack old = readable(kitItem.itemBase64());
                    if (old == null || updatedSignature(old, isOldVersion, template) == null) {
                        items.add(kitItem);
                        continue;
                    }
                    replaced.add(old);
                    items.add(new KitItem(kitItem.slot(), ItemCodec.encode(matcher.upgrade(old, template))));
                }
                if (replaced.isEmpty()) {
                    continue;
                }

                changed = true;
                kitCount++;
                if (apply) {
                    updateIcon(kit, replaced, template);
                    kit.replaceItems(items);
                }
            }

            if (changed) {
                townCount++;
                if (apply) {
                    storage.stock().clear();
                    storage.stock().putAll(stock);
                    requestSave(storage);
                }
            }
        }
        return new ItemUpdate(found, kitCount, townCount, differentEnchantments);
    }

    /** The new form of this item, or null if it is not an old version or is already current. */
    private String updatedSignature(ItemStack old, Predicate<ItemStack> isOldVersion, ItemStack template) {
        if (!isOldVersion.test(old)) {
            return null;
        }
        String updated = ItemCodec.signature(matcher.upgrade(old, template));
        return updated.equals(ItemCodec.signature(old)) ? null : updated;
    }

    private ItemStack readable(String itemBase64) {
        try {
            return ItemCodec.decode(itemBase64);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void updateIcon(KitDefinition kit, List<ItemStack> replaced, ItemStack template) {
        ItemStack icon = readable(kit.iconBase64());
        if (icon == null) {
            return;
        }
        // Only an icon that was copied from one of the replaced items follows it.
        for (ItemStack old : replaced) {
            if (StorageGui.modelOnlyIcon(old).isSimilar(icon)) {
                kit.iconBase64(ItemCodec.encode(StorageGui.modelOnlyIcon(template)));
                return;
            }
        }
    }

    private void backup() {
        File file = new File(plugin.getDataFolder(), "backups/before-item-update-" + System.currentTimeMillis() + ".yml");
        try {
            StorageYAMLCodec.toConfig(snapshot()).save(file);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write a backup, so no items were changed.", exception);
        }
    }

    public List<KitStorage> cachedStorages() {
        return List.copyOf(byTown.values());
    }

    private void loadCooldowns(ConfigurationSection section, KitStorage storage) {
        if (section == null) {
            return;
        }

        long now = System.currentTimeMillis();
        for (String kitId : section.getKeys(false)) {
            ConfigurationSection players = section.getConfigurationSection(kitId);
            if (players == null) {
                continue;
            }

            for (String playerIdText : players.getKeys(false)) {
                long expiresAt = players.getLong(playerIdText);
                if (expiresAt > now) {
                    storage.setCooldown(kitId, UUID.fromString(playerIdText), expiresAt);
                }
            }
        }
    }

    private List<String> asStringList(Object raw) {
        if (!(raw instanceof List<?> rawList)) {
            return List.of();
        }

        List<String> strings = new ArrayList<>();
        for (Object value : rawList) {
            strings.add(String.valueOf(value));
        }
        return strings;
    }

    private List<Integer> asIntegerList(Object raw) {
        if (!(raw instanceof List<?> rawList)) {
            return List.of();
        }

        List<Integer> integers = new ArrayList<>();
        for (Object value : rawList) {
            if (value instanceof Number number) {
                integers.add(number.intValue());
                continue;
            }
            try {
                integers.add(Integer.parseInt(String.valueOf(value)));
            } catch (NumberFormatException ignored) {
                integers.add(KitItem.FLOATING_SLOT);
            }
        }
        return integers;
    }

    private List<KitItem> kitItems(List<String> itemBase64, List<Integer> slots) {
        List<KitItem> items = new ArrayList<>();
        for (int i = 0; i < itemBase64.size(); i++) {
            int slot = i < slots.size() ? slots.get(i) : KitItem.FLOATING_SLOT;
            items.add(new KitItem(slot, itemBase64.get(i)));
        }
        return items;
    }

    private boolean booleanValue(Object raw) {
        if (raw instanceof Boolean value) {
            return value;
        }
        return raw != null && Boolean.parseBoolean(String.valueOf(raw));
    }

    private Map<UUID, String> allowedPlayers(Object raw) {
        if (!(raw instanceof List<?> rawList)) {
            return Map.of();
        }

        Map<UUID, String> players = new LinkedHashMap<>();
        for (Object value : rawList) {
            if (!(value instanceof Map<?, ?> map)) {
                continue;
            }
            Object uuidRaw = map.get("uuid");
            Object nameRaw = map.get("name");
            if (uuidRaw != null && nameRaw != null) {
                players.put(UUID.fromString(String.valueOf(uuidRaw)), String.valueOf(nameRaw));
            }
        }
        return players;
    }

    private List<StorageSnapshot> snapshot() {
        List<StorageSnapshot> snapshots = new ArrayList<>();
        for (KitStorage storage : byTown.values()) {
            snapshots.add(snapshot(storage));
        }
        return snapshots;
    }

    private List<StorageSnapshot> snapshot(Set<UUID> townIds) {
        if (townIds.isEmpty()) {
            return List.of();
        }

        List<StorageSnapshot> snapshots = new ArrayList<>();
        for (UUID townId : townIds) {
            KitStorage storage = byTown.get(townId);
            if (storage != null) {
                snapshots.add(snapshot(storage));
            }
        }
        return snapshots;
    }

    private StorageSnapshot snapshot(KitStorage storage) {
        List<TrustedSnapshot> trusted = storage.trustedPlayers().entrySet().stream()
                .map(entry -> new TrustedSnapshot(entry.getKey(), entry.getValue().name(),
                        entry.getValue().permissions().isEmpty()
                                ? EnumSet.noneOf(KitAccess.class)
                                : EnumSet.copyOf(entry.getValue().permissions())))
                .toList();
        List<KitSnapshot> kits = storage.kits().stream()
                .map(kit -> new KitSnapshot(kit.id(), kit.name(), kit.iconBase64(),
                        kit.cooldownSeconds(), new ArrayList<>(kit.itemBase64()),
                        kit.kitItems().stream().map(KitItem::slot).toList(),
                        kit.allowedPlayers().entrySet().stream()
                                .map(entry -> new AllowedPlayerSnapshot(entry.getKey(), entry.getValue()))
                                .toList(),
                        kit.restricted(),
                        kit.locked()))
                .toList();
        List<StoredItemSnapshot> stock = storage.stock().values().stream()
                .map(stored -> new StoredItemSnapshot(stored.itemBase64(), stored.amount()))
                .toList();
        Map<String, Map<UUID, Long>> cooldowns = new LinkedHashMap<>();
        storage.cooldowns().forEach((kitId, playerCooldowns) -> cooldowns.put(kitId, new LinkedHashMap<>(playerCooldowns)));
        return new StorageSnapshot(storage.townId(), storage.townName(), storage.location(),
                trusted, kits, stock, cooldowns);
    }

    public record DepositResult(int movedItems) {
    }

    public record WithdrawResult(WithdrawStatus status, long movedItems, int movedStacks) {
        static WithdrawResult success(long movedItems, int movedStacks) {
            return new WithdrawResult(WithdrawStatus.SUCCESS, movedItems, movedStacks);
        }

        static WithdrawResult noSpace() {
            return new WithdrawResult(WithdrawStatus.NO_SPACE, 0L, 0);
        }

        static WithdrawResult empty() {
            return new WithdrawResult(WithdrawStatus.EMPTY, 0L, 0);
        }
    }

    public enum WithdrawStatus {
        SUCCESS,
        NO_SPACE,
        EMPTY
    }

    public record TakeResult(TakeStatus status, long remainingSeconds) {
        static TakeResult success() {
            return new TakeResult(TakeStatus.SUCCESS, 0L);
        }

        static TakeResult noPermission() {
            return new TakeResult(TakeStatus.NO_PERMISSION, 0L);
        }

        static TakeResult cooldown(long remainingSeconds) {
            return new TakeResult(TakeStatus.COOLDOWN, remainingSeconds);
        }

        static TakeResult notEnoughStock() {
            return new TakeResult(TakeStatus.NOT_ENOUGH_STOCK, 0L);
        }

        static TakeResult noSpace() {
            return new TakeResult(TakeStatus.NO_SPACE, 0L);
        }

        static TakeResult emptyKit() {
            return new TakeResult(TakeStatus.EMPTY_KIT, 0L);
        }
    }

    public enum TakeStatus {
        SUCCESS,
        NO_PERMISSION,
        COOLDOWN,
        NOT_ENOUGH_STOCK,
        NO_SPACE,
        EMPTY_KIT
    }

    public record StorageSnapshot(UUID townId,
                                   String townName,
                                   StorageLocation location,
                                   List<TrustedSnapshot> trusted,
                                   List<KitSnapshot> kits,
                                   List<StoredItemSnapshot> stock,
                                   Map<String, Map<UUID, Long>> cooldowns) {
    }

    public record TrustedSnapshot(UUID playerId, String name, EnumSet<KitAccess> accesses) {
    }

    private record SelectedItem(int slot, ItemStack item) {
    }

    private record KitSelection(List<SelectedItem> items, Map<String, Long> used) {
    }

    private record ItemPlacement(int slot, ItemStack item) {
    }

    public record KitSnapshot(String id,
                               String name,
                               String iconBase64,
                               int cooldownSeconds,
                               List<String> itemBase64,
                               List<Integer> itemSlots,
                               List<AllowedPlayerSnapshot> allowedPlayers,
                               boolean restricted,
                               boolean locked) {
    }

    public record AllowedPlayerSnapshot(UUID playerId, String name) {
    }

    public record StoredItemSnapshot(String itemBase64, long amount) {
    }
}
