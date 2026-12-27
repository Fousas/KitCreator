package org.fousas.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;
import org.fousas.KitCreatorPlugin;
import org.fousas.model.KitStorage;
import org.fousas.model.StorageLocation;
import org.fousas.storage.KitStorageService;
import org.fousas.util.KitChestItemFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Keeps one floating name above every placed kit chest. It is checked on a timer so that it also
 * follows changes made by other servers, admin repairs, reloads and chunks loading.
 */
public final class KitChestLabels {
    private static final Component TEXT = Component.text("Kit & Deposit", NamedTextColor.GOLD, TextDecoration.BOLD);
    private static final long REFRESH_TICKS = 10L;

    private final KitCreatorPlugin plugin;
    private final KitStorageService storageService;
    private final KitChestItemFactory itemFactory;
    private final Map<StorageLocation, TextDisplay> labels = new HashMap<>();
    private BukkitTask task;

    public KitChestLabels(KitCreatorPlugin plugin,
                          KitStorageService storageService,
                          KitChestItemFactory itemFactory) {
        this.plugin = plugin;
        this.storageService = storageService;
        this.itemFactory = itemFactory;
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 1L, REFRESH_TICKS);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        labels.values().forEach(TextDisplay::remove);
        labels.clear();
    }

    private void refresh() {
        Set<StorageLocation> wanted = new HashSet<>();
        for (KitStorage storage : storageService.cachedStorages()) {
            StorageLocation location = storage.location();
            Block block = location == null ? null : loadedBlock(location);
            if (block == null || !itemFactory.isKitChestBlock(block)) {
                continue;
            }

            wanted.add(location);
            TextDisplay label = labels.get(location);
            if (label != null && label.isValid()) {
                continue;
            }
            if (label != null) {
                label.remove();
            }
            labels.put(location, spawn(block.getLocation().add(0.5, 1.15, 0.5)));
        }

        labels.entrySet().removeIf(entry -> {
            if (wanted.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().remove();
            return true;
        });
    }

    /** The block, or null if looking at it would load a chunk. */
    private Block loadedBlock(StorageLocation location) {
        World world = Bukkit.getWorld(location.worldId());
        if (world == null
                || !world.isChunkLoaded(location.x() >> 4, location.z() >> 4)
                || !world.getChunkAt(location.x() >> 4, location.z() >> 4).isEntitiesLoaded()) {
            return null;
        }
        return world.getBlockAt(location.x(), location.y(), location.z());
    }

    private TextDisplay spawn(Location location) {
        return location.getWorld().spawn(location, TextDisplay.class, display -> {
            display.text(TEXT);
            display.setBillboard(Display.Billboard.CENTER);
            display.setPersistent(false);
        });
    }
}
