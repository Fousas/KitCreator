package org.fousas.model;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class KitStorage {
    public static final int MAX_KITS = 9;

    private final UUID townId;
    private String townName;
    private StorageLocation location;
    private final Map<UUID, TrustedPlayer> trustedPlayers = new HashMap<>();
    private final List<KitDefinition> kits = new ArrayList<>();
    private final Map<String, StoredItem> stock = new LinkedHashMap<>();
    private final Map<String, Map<UUID, Long>> cooldowns = new HashMap<>();

    public KitStorage(UUID townId, String townName, StorageLocation location) {
        this.townId = townId;
        this.townName = townName;
        this.location = location;
    }

    public UUID townId() {
        return townId;
    }

    public String townName() {
        return townName;
    }

    public void townName(String townName) {
        this.townName = townName;
    }

    public StorageLocation location() {
        return location;
    }

    public void location(StorageLocation location) {
        this.location = location;
    }

    public Map<UUID, TrustedPlayer> trustedPlayers() {
        return trustedPlayers;
    }

    public List<KitDefinition> kits() {
        return kits;
    }

    public Map<String, StoredItem> stock() {
        return stock;
    }

    public Map<String, Map<UUID, Long>> cooldowns() {
        return cooldowns;
    }

    public boolean can(UUID playerId, KitAccess access, boolean leader) {
        if (leader) {
            return true;
        }

        TrustedPlayer trusted = trustedPlayers.get(playerId);
        return trusted != null && trusted.permissions().contains(access);
    }

    public void grant(UUID playerId, String playerName, EnumSet<KitAccess> accesses) {
        TrustedPlayer trusted = trustedPlayers.computeIfAbsent(playerId, ignored -> new TrustedPlayer(playerName));
        trusted.name(playerName);
        trusted.permissions().addAll(accesses);
    }

    public void revoke(UUID playerId, EnumSet<KitAccess> accesses) {
        TrustedPlayer trusted = trustedPlayers.get(playerId);
        if (trusted == null) {
            return;
        }

        trusted.permissions().removeAll(accesses);
        if (trusted.permissions().isEmpty()) {
            trustedPlayers.remove(playerId);
        }
    }

    public long cooldownRemainingMillis(String kitId, UUID playerId, long nowMillis) {
        Map<UUID, Long> kitCooldowns = cooldowns.get(kitId);
        if (kitCooldowns == null) {
            return 0L;
        }

        long expiresAt = kitCooldowns.getOrDefault(playerId, 0L);
        return Math.max(0L, expiresAt - nowMillis);
    }

    public void setCooldown(String kitId, UUID playerId, long expiresAtMillis) {
        if (expiresAtMillis <= 0L) {
            Map<UUID, Long> kitCooldowns = cooldowns.get(kitId);
            if (kitCooldowns != null) {
                kitCooldowns.remove(playerId);
            }
            return;
        }

        cooldowns.computeIfAbsent(kitId, ignored -> new HashMap<>()).put(playerId, expiresAtMillis);
    }
}
