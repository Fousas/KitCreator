package org.fousas.listeners;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.fousas.KitCreatorPlugin;
import org.fousas.gui.StorageGui;
import org.fousas.hooks.NodesHook;
import org.fousas.model.KitAccess;
import org.fousas.model.KitCreationSession;
import org.fousas.model.KitDefinition;
import org.fousas.model.KitInventoryHolder;
import org.fousas.model.KitItem;
import org.fousas.model.KitStorage;
import org.fousas.model.KitViewMode;
import org.fousas.model.StorageLocation;
import org.fousas.storage.KitStorageService;
import org.fousas.util.ItemCodec;
import org.fousas.util.KitItemPolicy;
import org.fousas.util.KitChestItemFactory;
import org.fousas.util.Message;
import phonon.nodes.objects.Town;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class KitStorageListener implements Listener {
    private final KitCreatorPlugin plugin;
    private final KitStorageService storageService;
    private final StorageGui storageGui;
    private final KitChestItemFactory itemFactory;
    private final NodesHook nodesHook;
    private final Map<UUID, KitCreationSession> creationSessions = new ConcurrentHashMap<>();

    public KitStorageListener(KitCreatorPlugin plugin,
                              KitStorageService storageService,
                              StorageGui storageGui,
                              KitChestItemFactory itemFactory,
                              NodesHook nodesHook) {
        this.plugin = plugin;
        this.storageService = storageService;
        this.storageGui = storageGui;
        this.itemFactory = itemFactory;
        this.nodesHook = nodesHook;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() != Material.ENDER_CHEST) {
            return;
        }

        ItemStack placedItem = event.getItemInHand();
        if (!itemFactory.isKitChestItem(placedItem)) {
            return;
        }

        Player player = event.getPlayer();
        Optional<UUID> itemTownId = itemFactory.townIdFromItem(placedItem);
        if (itemTownId.isEmpty()) {
            denyPlace(event, "This kit chest item is missing its town data.");
            return;
        }

        Town town = nodesHook.playerTown(player).orElse(null);
        if (town == null || !town.getUuid().equals(itemTownId.get())) {
            denyPlace(event, "This kit chest belongs to another town.");
            return;
        }

        if (!nodesHook.isLeader(player, town)) {
            denyPlace(event, "Only the town leader can place or relocate the kit chest.");
            return;
        }

        KitStorage storage = storageService.storageForTown(town.getUuid()).orElse(null);
        if (storage == null) {
            denyPlace(event, "Use /kitchest before placing a kit chest.");
            return;
        }

        if (storage.location() != null) {
            denyPlace(event, "Your town already has a placed kit chest.");
            return;
        }

        if (!nodesHook.isInHomeTerritory(event.getBlockPlaced(), town)) {
            denyPlace(event, "The kit chest must be placed inside your town's home territory.");
            return;
        }

        itemFactory.markBlock(event.getBlockPlaced(), town.getUuid());
        storageService.placeStorage(storage, StorageLocation.fromBlock(event.getBlockPlaced()), town.getName());
        Message.success(player, "Kit chest placed.");
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!isTrackedKitChest(event.getBlock())) {
            return;
        }

        event.setCancelled(true);
        Message.error(event.getPlayer(), "Use the Relocate button inside the kit chest to move it safely.");
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }

        Block block = event.getClickedBlock();
        if (!itemFactory.isKitChestBlock(block)) {
            return;
        }

        event.setCancelled(true);
        Optional<UUID> blockTownId = itemFactory.townIdFromBlock(block);
        if (blockTownId.isEmpty()) {
            Message.error(event.getPlayer(), "This kit chest is missing its town data.");
            return;
        }

        KitStorage storage = storageService.storageAt(block)
                .filter(candidate -> candidate.townId().equals(blockTownId.get()))
                .orElse(null);
        if (storage == null) {
            Message.error(event.getPlayer(), "This kit chest is not registered anymore.");
            return;
        }

        if (!nodesHook.canOpenKitChest(event.getPlayer(), block, storage.townId())) {
            Message.error(event.getPlayer(), "You do not have permission to open chests in this land.");
            return;
        }

        storageGui.openMain(event.getPlayer(), storage);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof KitInventoryHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize()) {
            return;
        }

        KitStorage storage = storageService.storageForTown(holder.townId()).orElse(null);
        if (storage == null) {
            player.closeInventory();
            Message.error(player, "That kit chest no longer exists.");
            return;
        }

        int slot = event.getRawSlot();
        if (holder.adminView()) {
            return;
        }

        if (holder.mode() == KitViewMode.DELETE) {
            handleDeleteClick(player, storage, slot);
            return;
        }
        if (holder.mode() == KitViewMode.MANAGE) {
            handleManageClick(player, storage, slot);
            return;
        }
        if (holder.mode() == KitViewMode.KIT_SETTINGS) {
            handleKitSettingsClick(player, storage, holder.selectedKitId(), slot);
            return;
        }
        if (holder.mode() == KitViewMode.WITHDRAW) {
            handleWithdrawClick(player, storage, holder, slot);
            return;
        }

        if (slot >= 0 && slot < KitStorage.MAX_KITS) {
            handleKitClick(player, storage, slot);
            return;
        }

        if (slot == StorageGui.ADD_SLOT) {
            startKitCreation(player, storage);
            return;
        }

        if (slot == StorageGui.DELETE_SLOT) {
            if (!hasAccess(player, storage, KitAccess.DELETE)) {
                Message.error(player, "You do not have permission to delete kits here.");
                return;
            }
            storageGui.openDelete(player, storage);
            return;
        }

        if (slot == StorageGui.MANAGE_SLOT) {
            if (!hasAccess(player, storage, KitAccess.MANAGE)) {
                Message.error(player, "You do not have permission to manage kit settings here.");
                return;
            }
            storageGui.openManage(player, storage);
            return;
        }

        if (slot == StorageGui.RELOCATE_SLOT) {
            relocateStorage(player, storage);
            return;
        }

        if (slot == StorageGui.WITHDRAW_SLOT) {
            if (!hasAccess(player, storage, KitAccess.WITHDRAW)) {
                Message.error(player, "You do not have permission to withdraw items here.");
                return;
            }
            storageGui.openWithdraw(player, storage, 0);
            return;
        }

        if (slot == StorageGui.DEPOSIT_SLOT) {
            KitStorageService.DepositResult result = storageService.depositKitItems(player, storage);
            if (result.movedItems() == 0) {
                Message.info(player, "No matching kit items were found in your upper inventory rows.");
            } else {
                Message.success(player, "Deposited " + result.movedItems() + " item(s) into this storage.");
                storageGui.openMain(player, storage);
            }
        }
    }

    private void handleWithdrawClick(Player player, KitStorage storage, KitInventoryHolder holder, int slot) {
        int page = holder.page();
        if (slot == StorageGui.WITHDRAW_BACK_SLOT) {
            storageGui.openMain(player, storage);
            return;
        }

        if (slot == StorageGui.WITHDRAW_PREV_SLOT) {
            storageGui.openWithdraw(player, storage, page - 1);
            return;
        }

        if (slot == StorageGui.WITHDRAW_NEXT_SLOT) {
            storageGui.openWithdraw(player, storage, page + 1);
            return;
        }

        if (!hasAccess(player, storage, KitAccess.WITHDRAW)) {
            Message.error(player, "You do not have permission to withdraw items here.");
            return;
        }

        String itemBase64 = holder.itemBase64At(slot);
        if (itemBase64 == null) {
            return;
        }

        KitStorageService.WithdrawResult result = storageService.withdrawStoredItem(player, storage, itemBase64);
        switch (result.status()) {
            case SUCCESS -> {
                Message.success(player, "Withdrew " + result.movedItems() + " item(s) in "
                        + result.movedStacks() + " stack(s).");
                storageGui.openWithdraw(player, storage, page);
            }
            case NO_SPACE -> Message.error(player, "You need at least one free inventory slot.");
            case EMPTY -> {
                Message.info(player, "That stored item is empty now.");
                storageGui.openWithdraw(player, storage, page);
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof KitInventoryHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onAsyncChat(AsyncChatEvent event) {
        KitCreationSession session = creationSessions.get(event.getPlayer().getUniqueId());
        if (session == null) {
            return;
        }

        event.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> handleCreationChat(event.getPlayer(), session, message));
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        creationSessions.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onBlockExplode(BlockExplodeEvent event) {
        protectExplodedStorage(event.blockList());
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onEntityExplode(EntityExplodeEvent event) {
        protectExplodedStorage(event.blockList());
    }

    private void handleKitClick(Player player, KitStorage storage, int slot) {
        if (slot >= storage.kits().size()) {
            return;
        }

        KitDefinition kit = storage.kits().get(slot);
        boolean manager = hasAccess(player, storage, KitAccess.MANAGE);
        boolean canTake = kit.canTake(player.getUniqueId(), manager);
        KitStorageService.TakeResult result = storageService.takeKit(player, storage, kit, canTake);
        switch (result.status()) {
            case SUCCESS -> {
                Message.success(player, "You received " + kit.name() + ".");
                storageGui.openMain(player, storage);
            }
            case NO_PERMISSION -> Message.error(player, "You are not allowed to take this kit.");
            case COOLDOWN -> Message.error(player, "That kit is on cooldown for " + result.remainingSeconds() + "s.");
            case NOT_ENOUGH_STOCK -> Message.error(player, "This storage does not have enough items for that full kit.");
            case NO_SPACE -> Message.error(player, "You need more inventory space for that kit.");
            case EMPTY_KIT -> Message.error(player, "That kit has no items.");
        }
    }

    private void startKitCreation(Player player, KitStorage storage) {
        if (!hasAccess(player, storage, KitAccess.ADD)) {
            Message.error(player, "You do not have permission to add kits here.");
            return;
        }

        if (storage.kits().size() >= KitStorage.MAX_KITS) {
            Message.error(player, "This storage already has the maximum of 9 kits.");
            return;
        }

        creationSessions.put(player.getUniqueId(), new KitCreationSession(storage.townId()));
        player.closeInventory();
        Message.info(player, "Type the kit name in chat. Type cancel to stop.");
    }

    private void handleCreationChat(Player player, KitCreationSession session, String message) {
        if (message.equalsIgnoreCase("cancel")) {
            creationSessions.remove(player.getUniqueId());
            Message.info(player, "Kit creation cancelled.");
            return;
        }

        KitStorage storage = storageService.storageForTown(session.townId()).orElse(null);
        if (storage == null) {
            creationSessions.remove(player.getUniqueId());
            Message.error(player, "That kit chest no longer exists.");
            return;
        }

        if (!hasAccess(player, storage, KitAccess.ADD)) {
            creationSessions.remove(player.getUniqueId());
            Message.error(player, "You no longer have permission to add kits here.");
            return;
        }

        switch (session.step()) {
            case NAME -> captureName(player, session, message);
            case ICON -> captureIcon(player, session, message);
            case COOLDOWN -> captureCooldown(player, session, message);
            case SAVE -> captureKit(player, storage, session, message);
        }
    }

    private void captureName(Player player, KitCreationSession session, String message) {
        if (message.isBlank() || message.length() > 48) {
            Message.error(player, "Use a kit name from 1 to 48 characters.");
            return;
        }

        session.name(message);
        session.step(KitCreationSession.Step.ICON);
        Message.info(player, "Hold the icon item, then type done. Only item_model/custom model data will be copied.");
    }

    private void captureIcon(Player player, KitCreationSession session, String message) {
        if (!message.equalsIgnoreCase("done")) {
            Message.info(player, "Hold the icon item and type done, or type cancel.");
            return;
        }

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir()) {
            Message.error(player, "Hold a real item for the kit icon first.");
            return;
        }

        session.iconBase64(ItemCodec.encode(StorageGui.modelOnlyIcon(held)));
        session.step(KitCreationSession.Step.COOLDOWN);
        Message.info(player, "Type the cooldown in seconds. Use 0 for no cooldown.");
    }

    private void captureCooldown(Player player, KitCreationSession session, String message) {
        int cooldown;
        try {
            cooldown = Integer.parseInt(message);
        } catch (NumberFormatException exception) {
            Message.error(player, "Type a whole number of seconds.");
            return;
        }

        if (cooldown < 0) {
            Message.error(player, "Cooldown cannot be negative.");
            return;
        }

        session.cooldownSeconds(cooldown);
        session.step(KitCreationSession.Step.SAVE);
        Message.info(player, "Arrange the kit items in your inventory, then type save to capture the snapshot.");
    }

    private void captureKit(Player player, KitStorage storage, KitCreationSession session, String message) {
        if (!message.equalsIgnoreCase("save")) {
            Message.info(player, "Type save to capture your current inventory, or cancel.");
            return;
        }

        if (storage.kits().size() >= KitStorage.MAX_KITS) {
            creationSessions.remove(player.getUniqueId());
            Message.error(player, "This storage already has the maximum of 9 kits.");
            return;
        }

        List<KitItem> snapshot = new ArrayList<>();
        ItemStack[] storageContents = player.getInventory().getStorageContents();
        for (int slot = 0; slot < storageContents.length; slot++) {
            if (!addKitItem(snapshot, slot, storageContents[slot], player)) {
                return;
            }
        }
        if (!addKitItem(snapshot, KitItem.BOOTS_SLOT, player.getInventory().getBoots(), player)
                || !addKitItem(snapshot, KitItem.LEGGINGS_SLOT, player.getInventory().getLeggings(), player)
                || !addKitItem(snapshot, KitItem.CHESTPLATE_SLOT, player.getInventory().getChestplate(), player)
                || !addKitItem(snapshot, KitItem.HELMET_SLOT, player.getInventory().getHelmet(), player)
                || !addKitItem(snapshot, KitItem.OFFHAND_SLOT, player.getInventory().getItemInOffHand(), player)) {
            return;
        }

        if (snapshot.isEmpty()) {
            Message.error(player, "Your inventory does not contain any kit items to save.");
            return;
        }

        KitDefinition kit = storageService.createKit(storage, session.name(), session.iconBase64(),
                session.cooldownSeconds(), snapshot);
        creationSessions.remove(player.getUniqueId());
        Message.success(player, "Saved kit " + kit.name() + ".");
        storageGui.openMain(player, storage);
    }

    private boolean addKitItem(List<KitItem> snapshot, int slot, ItemStack item, Player player) {
        if (!ItemCodec.isRealItem(item)) {
            return true;
        }

        Optional<String> blockedReason = KitItemPolicy.blockedReason(item);
        if (blockedReason.isPresent()) {
            Message.error(player, "Remove " + KitItemPolicy.itemName(item) + ": " + blockedReason.get() + ".");
            return false;
        }

        snapshot.add(new KitItem(slot, ItemCodec.encode(item.clone())));
        return true;
    }

    private void handleManageClick(Player player, KitStorage storage, int slot) {
        if (slot == StorageGui.BACK_SLOT) {
            storageGui.openMain(player, storage);
            return;
        }

        if (slot < 0 || slot >= KitStorage.MAX_KITS || slot >= storage.kits().size()) {
            return;
        }

        if (!hasAccess(player, storage, KitAccess.MANAGE)) {
            Message.error(player, "You do not have permission to manage kit settings here.");
            return;
        }

        storageGui.openKitSettings(player, storage, storage.kits().get(slot));
    }

    private void handleKitSettingsClick(Player player, KitStorage storage, String kitId, int slot) {
        KitDefinition kit = kitById(storage, kitId);
        if (kit == null) {
            storageGui.openManage(player, storage);
            return;
        }

        if (slot == StorageGui.BACK_SLOT) {
            storageGui.openManage(player, storage);
            return;
        }

        if (!hasAccess(player, storage, KitAccess.MANAGE)) {
            Message.error(player, "You do not have permission to manage kit settings here.");
            return;
        }

        if (slot == StorageGui.LOCK_SLOT) {
            kit.locked(!kit.locked());
            storageService.requestSave(storage);
            Message.success(player, kit.locked() ? "Locked " + kit.name() + "." : "Unlocked " + kit.name() + ".");
            storageGui.openKitSettings(player, storage, kit);
            return;
        }

        if (slot == StorageGui.CLEAR_RESTRICTIONS_SLOT) {
            kit.clearRestrictions();
            storageService.requestSave(storage);
            Message.success(player, "Cleared take restrictions for " + kit.name() + ".");
            storageGui.openKitSettings(player, storage, kit);
        }
    }

    private KitDefinition kitById(KitStorage storage, String kitId) {
        if (kitId == null) {
            return null;
        }

        for (KitDefinition kit : storage.kits()) {
            if (kit.id().equals(kitId)) {
                return kit;
            }
        }
        return null;
    }

    private void handleDeleteClick(Player player, KitStorage storage, int slot) {
        if (slot == StorageGui.BACK_SLOT) {
            storageGui.openMain(player, storage);
            return;
        }

        if (slot < 0 || slot >= KitStorage.MAX_KITS || slot >= storage.kits().size()) {
            return;
        }

        if (!hasAccess(player, storage, KitAccess.DELETE)) {
            Message.error(player, "You do not have permission to delete kits here.");
            return;
        }

        KitDefinition removed = storageService.deleteKit(storage, slot);
        Message.success(player, "Deleted kit " + removed.name() + ".");
        storageGui.openMain(player, storage);
    }

    private void relocateStorage(Player player, KitStorage storage) {
        if (!nodesHook.isLeader(player, storage.townId())) {
            Message.error(player, "Only the town leader can relocate the kit chest.");
            return;
        }

        StorageLocation location = storage.location();
        if (location == null || location.toLocation() == null) {
            Message.error(player, "This kit chest is already waiting to be placed.");
            return;
        }

        if (player.getInventory().firstEmpty() == -1) {
            Message.error(player, "Make one free inventory slot before relocating.");
            return;
        }

        Block block = location.toLocation().getBlock();
        if (block.getType() != Material.ENDER_CHEST || !itemFactory.isKitChestBlock(block)) {
            Message.error(player, "The saved kit chest block is missing.");
            return;
        }

        player.closeInventory();
        block.setType(Material.AIR);
        storageService.markRelocating(storage);
        player.getInventory().addItem(itemFactory.createKitChestItem(storage.townId(), storage.townName()));
        Message.success(player, "Kit chest picked up. Place it again inside your town's home territory.");
    }

    private boolean hasAccess(Player player, KitStorage storage, KitAccess access) {
        boolean leader = nodesHook.isLeader(player, storage.townId());
        return storage.can(player.getUniqueId(), access, leader);
    }

    private boolean isTrackedKitChest(Block block) {
        return itemFactory.isKitChestBlock(block) || storageService.storageAt(block).isPresent();
    }

    private void protectExplodedStorage(List<Block> blocks) {
        for (Iterator<Block> iterator = blocks.iterator(); iterator.hasNext(); ) {
            if (isTrackedKitChest(iterator.next())) {
                iterator.remove();
            }
        }
    }

    private void denyPlace(BlockPlaceEvent event, String message) {
        event.setCancelled(true);
        Message.error(event.getPlayer(), message);
    }
}
