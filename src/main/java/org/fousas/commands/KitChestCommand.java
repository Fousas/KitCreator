package org.fousas.commands;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.fousas.hooks.NodesHook;
import org.fousas.model.KitStorage;
import org.fousas.storage.KitStorageService;
import org.fousas.util.KitChestItemFactory;
import org.fousas.util.Message;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.paper.util.sender.Source;
import phonon.nodes.objects.Town;

import java.util.Optional;
import java.util.UUID;

public final class KitChestCommand {
    private final KitStorageService storageService;
    private final KitChestItemFactory itemFactory;
    private final NodesHook nodesHook;

    public KitChestCommand(KitStorageService storageService, KitChestItemFactory itemFactory, NodesHook nodesHook) {
        this.storageService = storageService;
        this.itemFactory = itemFactory;
        this.nodesHook = nodesHook;
    }

    public void register(CommandManager<Source> commandManager) {
        commandManager.command(commandManager.commandBuilder("kitchest")
                .handler(context -> execute(context.sender().source())));
    }

    private void execute(CommandSender sender) {
        if (!sender.hasPermission("kitcreator.command.kitchest")) {
            Message.error(sender, "You do not have permission: kitcreator.command.kitchest");
            return;
        }

        if (!(sender instanceof Player player)) {
            Message.error(sender, "Only players can receive kit chests.");
            return;
        }

        Optional<Town> townOptional = nodesHook.playerTown(player);
        if (townOptional.isEmpty()) {
            Message.error(player, "You must be in a town to get a kit chest.");
            return;
        }

        Town town = townOptional.get();
        if (!nodesHook.isLeader(player, town)) {
            Message.error(player, "Only the town leader can get or place the kit chest.");
            return;
        }

        UUID townId = town.getUuid();
        KitStorage existingStorage = storageService.storageForTown(townId).orElse(null);
        if (existingStorage != null) {
            existingStorage.townName(town.getName());
            if (placedChestIntact(existingStorage)) {
                Message.error(player, "Your town already has a placed kit chest. Use its Relocate button if you need to move it.");
                return;
            }
            if (hasKitChestItem(player, townId)) {
                Message.error(player, "You already have the unplaced kit chest item for this town.");
                return;
            }
            if (player.getInventory().firstEmpty() == -1) {
                Message.error(player, "Make one free inventory slot first.");
                return;
            }

            storageService.markRelocating(existingStorage);
            player.getInventory().addItem(itemFactory.createKitChestItem(existingStorage.townId(), existingStorage.townName()));
            Message.success(player, "Replacement kit chest received. Your saved kits and stored items were kept.");
            return;
        }

        if (player.getInventory().firstEmpty() == -1) {
            Message.error(player, "Make one free inventory slot first.");
            return;
        }

        KitStorage storage = storageService.createTownStorage(townId, town.getName());
        ItemStack chest = itemFactory.createKitChestItem(storage.townId(), storage.townName());
        player.getInventory().addItem(chest);
        storageService.requestSave();
        Message.success(player, "Kit chest received. Place it inside your town's home territory.");
    }

    private boolean placedChestIntact(KitStorage storage) {
        if (storage.location() == null) {
            return false;
        }

        Location location = storage.location().toLocation();
        if (location == null) {
            return false;
        }

        Block block = location.getBlock();
        if (block.getType() != Material.ENDER_CHEST || !itemFactory.isKitChestBlock(block)) {
            return false;
        }

        return itemFactory.townIdFromBlock(block)
                .filter(storage.townId()::equals)
                .isPresent();
    }

    private boolean hasKitChestItem(Player player, UUID townId) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (itemFactory.isKitChestItem(item)
                    && itemFactory.townIdFromItem(item).filter(townId::equals).isPresent()) {
                return true;
            }
        }
        return false;
    }
}
