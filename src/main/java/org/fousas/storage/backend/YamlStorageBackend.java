package org.fousas.storage.backend;

import org.bukkit.configuration.file.YamlConfiguration;
import org.fousas.storage.KitStorageService;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class YamlStorageBackend implements StorageBackend {
    private final File dataFile;
    private final Logger logger;

    public YamlStorageBackend(File dataFile, Logger logger) {
        this.dataFile = dataFile;
        this.logger = logger;
    }

    @Override
    public String name() {
        return "yaml";
    }

    @Override
    public boolean shared() {
        return false;
    }

    @Override
    public YamlConfiguration load() {
        return dataFile.exists() ? YamlConfiguration.loadConfiguration(dataFile) : new YamlConfiguration();
    }

    @Override
    public void saveAll(List<KitStorageService.StorageSnapshot> snapshots) {
        if (!dataFile.getParentFile().exists() && !dataFile.getParentFile().mkdirs()) {
            logger.warning("Could not create plugin data folder.");
            return;
        }

        try {
            StorageYamlCodec.toConfig(snapshots).save(dataFile);
        } catch (IOException exception) {
            logger.log(Level.SEVERE, "Could not save kit storages.", exception);
        }
    }

    @Override
    public void saveDirty(List<KitStorageService.StorageSnapshot> snapshots) {
        saveAll(snapshots);
    }
}
