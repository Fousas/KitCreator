package org.fousas.storage.backend;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.fousas.storage.KitStorageService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StorageYAMLCodec {
    private StorageYAMLCodec() {
    }

    public static YamlConfiguration toConfig(List<KitStorageService.StorageSnapshot> snapshots) {
        YamlConfiguration config = new YamlConfiguration();
        for (KitStorageService.StorageSnapshot storage : snapshots) {
            writeStorage(config, storage);
        }
        return config;
    }

    public static String toPayload(KitStorageService.StorageSnapshot snapshot) {
        return toConfig(List.of(snapshot)).saveToString();
    }

    public static YamlConfiguration fromPayload(String payload) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(payload);
        } catch (InvalidConfigurationException exception) {
            throw new IllegalStateException("Invalid kit storage payload in database.", exception);
        }
        return config;
    }

    public static void mergeTowns(YamlConfiguration target, YamlConfiguration source) {
        ConfigurationSection towns = source.getConfigurationSection("towns");
        if (towns == null) {
            return;
        }

        ConfigurationSection targetTowns = target.getConfigurationSection("towns");
        if (targetTowns == null) {
            targetTowns = target.createSection("towns");
        }

        for (String townId : towns.getKeys(false)) {
            ConfigurationSection sourceTown = towns.getConfigurationSection(townId);
            if (sourceTown == null) {
                continue;
            }
            ConfigurationSection targetTown = targetTowns.createSection(townId);
            copySection(sourceTown, targetTown);
        }
    }

    private static void writeStorage(YamlConfiguration config, KitStorageService.StorageSnapshot storage) {
        String path = "towns." + storage.townId();
        config.set(path + ".town-name", storage.townName());
        config.set(path + ".location", storage.location() == null ? null : storage.location().toKey());

        for (KitStorageService.TrustedSnapshot trusted : storage.trusted()) {
            String trustedPath = path + ".trusted." + trusted.playerId();
            config.set(trustedPath + ".name", trusted.name());
            config.set(trustedPath + ".permissions", trusted.accesses().stream().map(Enum::name).toList());
        }

        List<Map<String, Object>> kitMaps = new ArrayList<>();
        for (KitStorageService.KitSnapshot kit : storage.kits()) {
            Map<String, Object> kitMap = new LinkedHashMap<>();
            kitMap.put("id", kit.id());
            kitMap.put("name", kit.name());
            kitMap.put("icon", kit.iconBase64());
            kitMap.put("cooldown-seconds", kit.cooldownSeconds());
            kitMap.put("restricted", kit.restricted());
            kitMap.put("locked", kit.locked());
            kitMap.put("items", kit.itemBase64());
            kitMap.put("item-slots", kit.itemSlots());
            List<Map<String, String>> allowed = new ArrayList<>();
            for (KitStorageService.AllowedPlayerSnapshot allowedPlayer : kit.allowedPlayers()) {
                Map<String, String> allowedMap = new LinkedHashMap<>();
                allowedMap.put("uuid", allowedPlayer.playerId().toString());
                allowedMap.put("name", allowedPlayer.name());
                allowed.add(allowedMap);
            }
            kitMap.put("allowed-players", allowed);
            kitMaps.add(kitMap);
        }
        config.set(path + ".kits", kitMaps);

        List<Map<String, Object>> stockMaps = new ArrayList<>();
        for (KitStorageService.StoredItemSnapshot item : storage.stock()) {
            Map<String, Object> stockMap = new LinkedHashMap<>();
            stockMap.put("item", item.itemBase64());
            stockMap.put("amount", item.amount());
            stockMaps.add(stockMap);
        }
        config.set(path + ".stock", stockMaps);

        for (Map.Entry<String, Map<UUID, Long>> kitCooldown : storage.cooldowns().entrySet()) {
            for (Map.Entry<UUID, Long> playerCooldown : kitCooldown.getValue().entrySet()) {
                config.set(path + ".cooldowns." + kitCooldown.getKey() + "." + playerCooldown.getKey(),
                        playerCooldown.getValue());
            }
        }
    }

    private static void copySection(ConfigurationSection source, ConfigurationSection target) {
        for (String key : source.getKeys(false)) {
            Object value = source.get(key);
            if (value instanceof ConfigurationSection section) {
                copySection(section, target.createSection(key));
            } else {
                target.set(key, value);
            }
        }
    }
}
