package org.fousas.hooks;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import phonon.nodes.Config;
import phonon.nodes.Nodes;
import phonon.nodes.constants.PermissionsGroup;
import phonon.nodes.constants.TownPermissions;
import phonon.nodes.objects.Resident;
import phonon.nodes.objects.Territory;
import phonon.nodes.objects.Town;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

public final class NodesHook {
    public NodesHook(Logger logger) {
    }

    public Optional<Town> playerTown(Player player) {
        return Optional.ofNullable(Nodes.INSTANCE.getTownFromPlayer(player));
    }

    public boolean isLeader(Player player, Town town) {
        return isLeader(player.getUniqueId(), town);
    }

    public boolean isLeader(UUID playerId, Town town) {
        Resident leader = town.getLeader();
        return leader != null && leader.getUuid().equals(playerId);
    }

    public boolean isLeader(Player player, UUID townId) {
        return isLeader(player.getUniqueId(), townId);
    }

    public boolean isLeader(UUID playerId, UUID townId) {
        Town town = townById(townId).orElse(null);
        return town != null && isLeader(playerId, town);
    }

    public Optional<Town> townById(UUID townId) {
        for (Town town : Nodes.INSTANCE.getTowns$nodes().values()) {
            if (town.getUuid().equals(townId)) {
                return Optional.of(town);
            }
        }
        return Optional.empty();
    }

    public Optional<Town> townByNameOrId(String input) {
        try {
            return townById(UUID.fromString(input));
        } catch (IllegalArgumentException ignored) {
        }

        for (Town town : Nodes.INSTANCE.getTowns$nodes().values()) {
            if (town.getName().equalsIgnoreCase(input)) {
                return Optional.of(town);
            }
        }
        return Optional.empty();
    }

    public List<Town> towns() {
        return Nodes.INSTANCE.getTowns$nodes().values().stream()
                .sorted(Comparator.comparing(Town::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public Optional<Town> townAt(Block block) {
        return territoryAt(block).map(Territory::getTown);
    }

    public boolean isInHomeTerritory(Block block, Town town) {
        Territory territory = territoryAt(block).orElse(null);
        if (territory == null || territory.getTown() == null || !territory.getTown().getUuid().equals(town.getUuid())) {
            return false;
        }

        Territory homeTerritory = territoryAt(town.getSpawnpoint().getBlock()).orElse(null);
        return territory.equals(homeTerritory);
    }

    public boolean canOpenKitChest(Player player, Block block, UUID storageTownId) {
        Territory territory = territoryAt(block).orElse(null);
        if (territory == null || territory.getTown() == null || !territory.getTown().getUuid().equals(storageTownId)) {
            return false;
        }

        Resident resident = Nodes.INSTANCE.getResident(player);
        if (resident == null) {
            return false;
        }

        Town town = territory.getTown();
        if (isLeader(player, town)) {
            return true;
        }

        if (hasTownPermissions(TownPermissions.CHESTS, town, resident)) {
            return true;
        }

        Town occupier = territory.getOccupier();
        return occupier != null && hasOccupierPermissions(TownPermissions.CHESTS, town, occupier, resident);
    }

    private Optional<Territory> territoryAt(Block block) {
        return Optional.ofNullable(Nodes.INSTANCE.getTerritoryFromBlock(block.getX(), block.getZ()));
    }

    private boolean hasTownPermissions(TownPermissions permission, Town town, Resident resident) {
        EnumSet<PermissionsGroup> groups = town.getPermissions().get(permission);
        if (groups == null || groups.isEmpty()) {
            return false;
        }

        Town residentTown = resident.getTown();
        if (groups.contains(PermissionsGroup.TOWN) && residentTown == town) {
            return true;
        }

        if (groups.contains(PermissionsGroup.TRUSTED) && residentTown == town && resident.getTrusted()) {
            return true;
        }

        if (groups.contains(PermissionsGroup.NATION)
                && town.getNation() != null
                && resident.getNation() == town.getNation()) {
            return true;
        }

        if (groups.contains(PermissionsGroup.ALLY) && town.getAllies().contains(residentTown)) {
            return true;
        }

        return groups.contains(PermissionsGroup.OUTSIDER);
    }

    private boolean hasOccupierPermissions(TownPermissions permission, Town town, Town occupier, Resident resident) {
        return Config.INSTANCE.getAllowControlInOccupiedTownList().contains(town.getUuid())
                && hasTownPermissions(permission, occupier, resident);
    }
}
