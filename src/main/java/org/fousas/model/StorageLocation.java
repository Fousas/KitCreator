package org.fousas.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.UUID;

public record StorageLocation(UUID worldId, int x, int y, int z) {
    public static StorageLocation fromBlock(Block block) {
        return new StorageLocation(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }

    public static StorageLocation fromKey(String key) {
        String[] parts = key.split(",");
        if (parts.length != 4) {
            throw new IllegalArgumentException("Invalid storage location key: " + key);
        }
        return new StorageLocation(UUID.fromString(parts[0]), Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
    }

    public String toKey() {
        return worldId + "," + x + "," + y + "," + z;
    }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldId);
        return world == null ? null : new Location(world, x, y, z);
    }
}
