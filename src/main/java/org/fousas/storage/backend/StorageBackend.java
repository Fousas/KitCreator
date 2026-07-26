package org.fousas.storage.backend;

import org.bukkit.configuration.file.YamlConfiguration;
import org.fousas.storage.KitStorageService;

import java.util.List;

public interface StorageBackend extends AutoCloseable {
    String name();

    boolean shared();

    YamlConfiguration load();

    void saveAll(List<KitStorageService.StorageSnapshot> snapshots);

    void saveDirty(List<KitStorageService.StorageSnapshot> snapshots);

    @Override
    default void close() {
    }
}
