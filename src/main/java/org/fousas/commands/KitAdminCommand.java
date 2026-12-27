package org.fousas.commands;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.fousas.gui.StorageGui;
import org.fousas.hooks.NodesHook;
import org.fousas.model.KitAccess;
import org.fousas.model.KitDefinition;
import org.fousas.model.KitStorage;
import org.fousas.model.StorageLocation;
import org.fousas.model.TrustedPlayer;
import org.fousas.storage.KitStorageService;
import org.fousas.util.KitChestItemFactory;
import org.fousas.util.Message;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;
import phonon.nodes.objects.Resident;
import phonon.nodes.objects.Town;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.incendo.cloud.parser.standard.StringParser.stringParser;

public final class KitAdminCommand {
    private static final String ROOT_PERMISSION = "kitcreator.command.admin";
    private static final String INSPECT_PERMISSION = "kitcreator.admin.inspect";
    private static final String LIST_PERMISSION = "kitcreator.admin.list";
    private static final String RELOAD_PERMISSION = "kitcreator.admin.reload";
    private static final String SAVE_PERMISSION = "kitcreator.admin.save";
    private static final String RECOVER_PERMISSION = "kitcreator.admin.recover";
    private static final String OPEN_PERMISSION = "kitcreator.admin.open";
    private static final String REPAIR_PERMISSION = "kitcreator.admin.repair";
    private static final String KITS_PERMISSION = "kitcreator.admin.kits";
    private static final String LOCK_PERMISSION = "kitcreator.admin.lock";
    private static final String UNLOCK_PERMISSION = "kitcreator.admin.unlock";
    private static final String PUBLIC_PERMISSION = "kitcreator.admin.public";
    private static final String TRUST_PERMISSION = "kitcreator.admin.trust";
    private static final String COOLDOWN_PERMISSION = "kitcreator.admin.cooldown";
    private static final List<String> ACCESS_NAMES = List.of("add", "delete", "manage", "withdraw", "all");
    private static final List<String> KIT_SLOTS = List.of("1", "2", "3", "4", "5", "6", "7", "8", "9");

    private final KitStorageService storageService;
    private final KitChestItemFactory itemFactory;
    private final NodesHook nodesHook;
    private final StorageGui storageGui;

    public KitAdminCommand(KitStorageService storageService,
                           KitChestItemFactory itemFactory,
                           NodesHook nodesHook,
                           StorageGui storageGui) {
        this.storageService = storageService;
        this.itemFactory = itemFactory;
        this.nodesHook = nodesHook;
        this.storageGui = storageGui;
    }

    public void register(CommandManager<Source> commandManager) {
        Command.Builder<Source> root = commandManager.commandBuilder("kitcreatoradmin", "kca");
        SuggestionProvider<Source> townSuggestions = SuggestionProvider.blockingStrings((context, input) -> townSuggestions());
        SuggestionProvider<Source> playerSuggestions = SuggestionProvider.blockingStrings((context, input) -> knownPlayerNames());
        SuggestionProvider<Source> onlinePlayerSuggestions = SuggestionProvider.blockingStrings((context, input) -> onlinePlayerNames());
        SuggestionProvider<Source> accessSuggestions = SuggestionProvider.suggestingStrings(ACCESS_NAMES);
        SuggestionProvider<Source> kitSlotSuggestions = SuggestionProvider.suggestingStrings(KIT_SLOTS);
        SuggestionProvider<Source> cooldownTargetSuggestions = SuggestionProvider.blockingStrings((context, input) -> {
            Set<String> names = new LinkedHashSet<>();
            names.add("all");
            names.addAll(knownPlayerNames());
            return List.copyOf(names);
        });

        commandManager.command(root.handler(context -> sendHelp(context.sender().source())));
        commandManager.command(root.literal("help").handler(context -> sendHelp(context.sender().source())));
        commandManager.command(root.literal("list").handler(context -> listStorages(context.sender().source())));
        commandManager.command(root.literal("inspect").handler(context -> inspectTarget(context.sender().source())));
        commandManager.command(root.literal("inspect")
                .required("town", stringParser(), townSuggestions)
                .handler(context -> inspectTown(context.sender().source(), context.get("town"))));
        commandManager.command(root.literal("reload").handler(context -> reload(context.sender().source())));
        commandManager.command(root.literal("save").handler(context -> save(context.sender().source())));
        commandManager.command(root.literal("recover")
                .required("town", stringParser(), townSuggestions)
                .required("player", stringParser(), onlinePlayerSuggestions)
                .handler(context -> recover(context.sender().source(), context.get("town"), context.get("player"))));
        commandManager.command(root.literal("repair")
                .required("town", stringParser(), townSuggestions)
                .handler(context -> repair(context.sender().source(), context.get("town"))));
        commandManager.command(root.literal("open")
                .required("town", stringParser(), townSuggestions)
                .handler(context -> open(context.sender().source(), context.get("town"))));
        commandManager.command(root.literal("kits")
                .required("town", stringParser(), townSuggestions)
                .handler(context -> listKits(context.sender().source(), context.get("town"))));
        commandManager.command(root.literal("lock")
                .required("town", stringParser(), townSuggestions)
                .required("kit", stringParser(), kitSlotSuggestions)
                .handler(context -> setLocked(context.sender().source(), context.get("town"), context.get("kit"), true)));
        commandManager.command(root.literal("unlock")
                .required("town", stringParser(), townSuggestions)
                .required("kit", stringParser(), kitSlotSuggestions)
                .handler(context -> setLocked(context.sender().source(), context.get("town"), context.get("kit"), false)));
        commandManager.command(root.literal("public")
                .required("town", stringParser(), townSuggestions)
                .required("kit", stringParser(), kitSlotSuggestions)
                .handler(context -> makePublic(context.sender().source(), context.get("town"), context.get("kit"))));
        commandManager.command(root.literal("cooldown").literal("reset")
                .required("town", stringParser(), townSuggestions)
                .required("kit", stringParser(), kitSlotSuggestions)
                .required("player", stringParser(), cooldownTargetSuggestions)
                .handler(context -> resetCooldown(context.sender().source(),
                        context.get("town"), context.get("kit"), context.get("player"))));
        commandManager.command(root.literal("trust").literal("list")
                .required("town", stringParser(), townSuggestions)
                .handler(context -> listTrust(context.sender().source(), context.get("town"))));
        commandManager.command(root.literal("trust").literal("grant")
                .required("town", stringParser(), townSuggestions)
                .required("player", stringParser(), playerSuggestions)
                .required("access", stringParser(), accessSuggestions)
                .handler(context -> updateTrust(context.sender().source(), context.get("town"),
                        context.get("player"), context.get("access"), true)));
        commandManager.command(root.literal("trust").literal("revoke")
                .required("town", stringParser(), townSuggestions)
                .required("player", stringParser(), playerSuggestions)
                .required("access", stringParser(), accessSuggestions)
                .handler(context -> updateTrust(context.sender().source(), context.get("town"),
                        context.get("player"), context.get("access"), false)));
    }

    private void sendHelp(CommandSender sender) {
        if (!requirePermission(sender, ROOT_PERMISSION)) {
            return;
        }

        Message.info(sender, "/kca list");
        Message.info(sender, "/kca inspect [town]");
        Message.info(sender, "/kca recover <town> <online player>");
        Message.info(sender, "/kca repair <town>");
        Message.info(sender, "/kca open <town>");
        Message.info(sender, "/kca kits <town>");
        Message.info(sender, "/kca lock|unlock|public <town> <kit slot>");
        Message.info(sender, "/kca cooldown reset <town> <kit slot> <player|all>");
        Message.info(sender, "/kca trust list|grant|revoke <town> [player] [permission]");
        Message.info(sender, "/kca item info|update|replace");
        Message.info(sender, "/kca reload");
        Message.info(sender, "/kca save");
    }

    private void listStorages(CommandSender sender) {
        if (!requirePermission(sender, LIST_PERMISSION)) {
            return;
        }

        List<KitStorage> storages = storageService.storages().stream()
                .sorted(Comparator.comparing(KitStorage::townName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        if (storages.isEmpty()) {
            Message.info(sender, "No kit storages are registered.");
            return;
        }

        Message.info(sender, "Registered kit storages: " + storages.size());
        for (KitStorage storage : storages) {
            Message.info(sender, storage.townName() + " | kits: " + storage.kits().size()
                    + " | stock types: " + storage.stock().size()
                    + " | " + locationStatus(storage));
        }
    }

    private void inspectTarget(CommandSender sender) {
        if (!requirePermission(sender, INSPECT_PERMISSION)) {
            return;
        }
        if (!(sender instanceof Player player)) {
            Message.error(sender, "Console must use /kca inspect <town>.");
            return;
        }

        KitStorage storage = targetedStorage(player);
        if (storage == null) {
            Message.error(player, "Look at a kit chest within 6 blocks first, or use /kca inspect <town>.");
            return;
        }
        inspectStorage(sender, storage);
    }

    private void inspectTown(CommandSender sender, String townInput) {
        if (!requirePermission(sender, INSPECT_PERMISSION)) {
            return;
        }

        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(sender, "No kit storage was found for that town.");
            return;
        }
        inspectStorage(sender, storage);
    }

    private void reload(CommandSender sender) {
        if (!requirePermission(sender, RELOAD_PERMISSION)) {
            return;
        }

        storageService.reload();
        Message.success(sender, "Kit storage data reloaded from disk.");
    }

    private void save(CommandSender sender) {
        if (!requirePermission(sender, SAVE_PERMISSION)) {
            return;
        }

        storageService.saveSync();
        Message.success(sender, "Kit storage data saved.");
    }

    private void recover(CommandSender sender, String townInput, String playerName) {
        if (!requirePermission(sender, RECOVER_PERMISSION)) {
            return;
        }

        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            Message.error(sender, "That player must be online to receive a recovered kit chest.");
            return;
        }

        Town town = nodesHook.townByNameOrId(townInput).orElse(null);
        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null && town == null) {
            Message.error(sender, "No town or kit storage matched that input.");
            return;
        }
        if (storage == null) {
            storage = storageService.createTownStorage(town.getUuid(), town.getName());
        } else if (town != null) {
            storage.townName(town.getName());
        }

        if (placedStorageIntact(storage)) {
            Message.error(sender, "That town already has an intact placed kit chest. Use /kca repair if the saved block is wrong.");
            return;
        }
        if (hasKitChestItem(target, storage.townId())) {
            Message.error(sender, target.getName() + " already has this town's unplaced kit chest item.");
            return;
        }
        if (target.getInventory().firstEmpty() == -1) {
            Message.error(sender, target.getName() + " needs one free inventory slot.");
            return;
        }

        storageService.markRelocating(storage);
        target.getInventory().addItem(itemFactory.createKitChestItem(storage.townId(), storage.townName()));
        Message.success(sender, "Recovered kit chest for " + storage.townName() + " to " + target.getName() + ".");
    }

    private void repair(CommandSender sender, String townInput) {
        if (!requirePermission(sender, REPAIR_PERMISSION)) {
            return;
        }

        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(sender, "No kit storage was found for that town.");
            return;
        }
        if (storage.location() == null) {
            Message.info(sender, "That kit chest is already waiting to be placed.");
            return;
        }
        if (placedStorageIntact(storage)) {
            Message.info(sender, "That kit chest location is already intact.");
            return;
        }

        storageService.markRelocating(storage);
        Message.success(sender, "Cleared the broken saved location for " + storage.townName() + ".");
    }

    private void open(CommandSender sender, String townInput) {
        if (!requirePermission(sender, OPEN_PERMISSION)) {
            return;
        }
        if (!(sender instanceof Player player)) {
            Message.error(sender, "Only players can open the kit storage GUI.");
            return;
        }

        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(player, "No kit storage was found for that town.");
            return;
        }

        storageGui.openAdminMain(player, storage);
    }

    private void listKits(CommandSender sender, String townInput) {
        if (!requirePermission(sender, KITS_PERMISSION)) {
            return;
        }

        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(sender, "No kit storage was found for that town.");
            return;
        }
        if (storage.kits().isEmpty()) {
            Message.info(sender, storage.townName() + " has no kits.");
            return;
        }

        for (int i = 0; i < storage.kits().size(); i++) {
            KitDefinition kit = storage.kits().get(i);
            Message.info(sender, (i + 1) + ". " + kit.name()
                    + " | " + kit.items().size() + " stack(s)"
                    + " | cooldown: " + kit.cooldownSeconds() + "s"
                    + " | " + kitStatus(kit));
        }
    }

    private void setLocked(CommandSender sender, String townInput, String kitSlot, boolean locked) {
        if (!requirePermission(sender, locked ? LOCK_PERMISSION : UNLOCK_PERMISSION)) {
            return;
        }

        KitTarget target = kitTarget(sender, townInput, kitSlot);
        if (target == null) {
            return;
        }

        target.kit().locked(locked);
        storageService.requestSave(target.storage());
        Message.success(sender, (locked ? "Locked " : "Unlocked ") + target.kit().name() + ".");
    }

    private void makePublic(CommandSender sender, String townInput, String kitSlot) {
        if (!requirePermission(sender, PUBLIC_PERMISSION)) {
            return;
        }

        KitTarget target = kitTarget(sender, townInput, kitSlot);
        if (target == null) {
            return;
        }

        target.kit().clearRestrictions();
        storageService.requestSave(target.storage());
        Message.success(sender, target.kit().name() + " is now public.");
    }

    private void resetCooldown(CommandSender sender, String townInput, String kitSlot, String playerInput) {
        if (!requirePermission(sender, COOLDOWN_PERMISSION)) {
            return;
        }

        KitTarget target = kitTarget(sender, townInput, kitSlot);
        if (target == null) {
            return;
        }

        if (playerInput.equalsIgnoreCase("all")) {
            int removed = storageService.resetCooldowns(target.storage(), target.kit());
            Message.success(sender, "Reset " + removed + " cooldown(s) for " + target.kit().name() + ".");
            return;
        }

        PlayerRef player = resolveKnownPlayer(playerInput).orElse(null);
        if (player == null) {
            Message.error(sender, "Unknown player. Use a player who has joined before, or use their UUID.");
            return;
        }

        boolean removed = storageService.resetCooldown(target.storage(), target.kit(), player.uuid());
        Message.success(sender, removed
                ? "Reset cooldown for " + player.name() + "."
                : player.name() + " had no active cooldown for that kit.");
    }

    private void listTrust(CommandSender sender, String townInput) {
        if (!requirePermission(sender, TRUST_PERMISSION)) {
            return;
        }

        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(sender, "No kit storage was found for that town.");
            return;
        }

        Message.info(sender, "Trust for " + storage.townName() + ":");
        if (storage.trustedPlayers().isEmpty()) {
            Message.info(sender, "No extra players have kit-management access yet.");
            return;
        }

        for (Map.Entry<UUID, TrustedPlayer> entry : storage.trustedPlayers().entrySet()) {
            TrustedPlayer trusted = entry.getValue();
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(entry.getKey());
            String name = trusted.name() == null || trusted.name().isBlank() ? displayName(offlinePlayer, entry.getKey().toString()) : trusted.name();
            Message.info(sender, name + ": " + formatAccesses(trusted.permissions()));
        }
    }

    private void updateTrust(CommandSender sender, String townInput, String playerInput, String accessInput, boolean grant) {
        if (!requirePermission(sender, TRUST_PERMISSION)) {
            return;
        }

        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(sender, "No kit storage was found for that town.");
            return;
        }

        PlayerRef player = resolveKnownPlayer(playerInput).orElse(null);
        if (player == null) {
            Message.error(sender, "Unknown player. Use a player who has joined before, or use their UUID.");
            return;
        }

        if (nodesHook.isLeader(player.uuid(), storage.townId())) {
            Message.error(sender, "The town leader already has every kit chest permission.");
            return;
        }

        EnumSet<KitAccess> accesses = parseAccesses(accessInput);
        if (accesses.isEmpty()) {
            Message.error(sender, "Unknown permission. Use add, delete, manage, withdraw, or all.");
            return;
        }

        if (grant) {
            storage.grant(player.uuid(), player.name(), accesses);
            Message.success(sender, "Allowed " + player.name() + " to use: " + formatAccesses(accesses) + ".");
        } else {
            storage.revoke(player.uuid(), accesses);
            Message.success(sender, "Removed " + formatAccesses(accesses) + " from " + player.name() + ".");
        }
        storageService.requestSave(storage);
    }

    private KitTarget kitTarget(CommandSender sender, String townInput, String kitSlot) {
        KitStorage storage = storageByInput(townInput).orElse(null);
        if (storage == null) {
            Message.error(sender, "No kit storage was found for that town.");
            return null;
        }

        KitDefinition kit = kitBySlot(storage, kitSlot).orElse(null);
        if (kit == null) {
            Message.error(sender, "Unknown kit slot. Use a slot number from 1 to 9.");
            return null;
        }
        return new KitTarget(storage, kit);
    }

    private void inspectStorage(CommandSender sender, KitStorage storage) {
        Town town = nodesHook.townById(storage.townId()).orElse(null);
        Resident leader = town == null ? null : town.getLeader();
        long totalStockItems = storage.stock().values().stream().mapToLong(stored -> stored.amount()).sum();

        Message.info(sender, "Town: " + storage.townName());
        Message.info(sender, "Town UUID: " + storage.townId());
        Message.info(sender, "Leader UUID: " + (leader == null ? "unknown" : leader.getUuid().toString()));
        Message.info(sender, "Location: " + (storage.location() == null ? "none" : storage.location().toKey()));
        Message.info(sender, "Block status: " + locationStatus(storage));
        Message.info(sender, "Kits: " + storage.kits().size() + "/" + KitStorage.MAX_KITS);
        Message.info(sender, "Stock: " + storage.stock().size() + " type(s), " + totalStockItems + " item(s)");
        Message.info(sender, "Trusted players: " + storage.trustedPlayers().size());
    }

    private String locationStatus(KitStorage storage) {
        StorageLocation storageLocation = storage.location();
        if (storageLocation == null) {
            return "not placed";
        }

        Location location = storageLocation.toLocation();
        if (location == null) {
            return "world unavailable";
        }

        Block block = location.getBlock();
        if (block.getType() != Material.ENDER_CHEST) {
            return "missing block (" + block.getType().name().toLowerCase(Locale.ROOT) + ")";
        }
        if (!itemFactory.isKitChestBlock(block)) {
            return "ender chest present, kit tag missing";
        }
        return itemFactory.townIdFromBlock(block)
                .filter(storage.townId()::equals)
                .isPresent() ? "present" : "tagged for another town";
    }

    private boolean placedStorageIntact(KitStorage storage) {
        return locationStatus(storage).equals("present");
    }

    private KitStorage targetedStorage(Player player) {
        Block block = player.getTargetBlockExact(6);
        if (block == null || !itemFactory.isKitChestBlock(block)) {
            return null;
        }

        Optional<UUID> townId = itemFactory.townIdFromBlock(block);
        if (townId.isEmpty()) {
            return null;
        }

        return storageService.storageAt(block)
                .filter(storage -> storage.townId().equals(townId.get()))
                .orElse(null);
    }

    private Optional<KitStorage> storageByInput(String input) {
        Optional<Town> town = nodesHook.townByNameOrId(input);
        if (town.isPresent()) {
            return storageService.storageForTown(town.get().getUuid());
        }

        try {
            Optional<KitStorage> storage = storageService.storageForTown(UUID.fromString(input));
            if (storage.isPresent()) {
                return storage;
            }
        } catch (IllegalArgumentException ignored) {
        }

        return storageService.storages().stream()
                .filter(storage -> storage.townName().equalsIgnoreCase(input))
                .findFirst();
    }

    private Optional<KitDefinition> kitBySlot(KitStorage storage, String slotText) {
        int slot;
        try {
            slot = Integer.parseInt(slotText);
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }

        int index = slot - 1;
        if (index < 0 || index >= storage.kits().size()) {
            return Optional.empty();
        }
        return Optional.of(storage.kits().get(index));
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

    private boolean requirePermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }

        Message.error(sender, "You do not have permission: " + permission);
        return false;
    }

    private EnumSet<KitAccess> parseAccesses(String input) {
        if (input.equalsIgnoreCase("all")) {
            return EnumSet.allOf(KitAccess.class);
        }

        return KitAccess.fromInput(input)
                .map(access -> EnumSet.of(access))
                .orElseGet(() -> EnumSet.noneOf(KitAccess.class));
    }

    private String formatAccesses(EnumSet<KitAccess> accesses) {
        return String.join(", ", accesses.stream()
                .map(access -> access.name().toLowerCase(Locale.ROOT))
                .toList());
    }

    private String kitStatus(KitDefinition kit) {
        if (kit.locked()) {
            return "locked";
        }
        return kit.restricted() ? "restricted" : "public";
    }

    private Optional<PlayerRef> resolveKnownPlayer(String input) {
        Player online = Bukkit.getPlayerExact(input);
        if (online != null) {
            return Optional.of(new PlayerRef(online.getUniqueId(), online.getName()));
        }

        Optional<UUID> uuid = parseUuid(input);
        if (uuid.isPresent()) {
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(uuid.get());
            return Optional.of(new PlayerRef(uuid.get(), displayName(offlinePlayer, input)));
        }

        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(input);
        if (cached != null) {
            return Optional.of(new PlayerRef(cached.getUniqueId(), displayName(cached, input)));
        }

        for (OfflinePlayer offlinePlayer : Bukkit.getOfflinePlayers()) {
            String name = offlinePlayer.getName();
            if (name != null && name.equalsIgnoreCase(input)) {
                return Optional.of(new PlayerRef(offlinePlayer.getUniqueId(), name));
            }
        }
        return Optional.empty();
    }

    private Optional<UUID> parseUuid(String input) {
        try {
            return Optional.of(UUID.fromString(input));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private String displayName(OfflinePlayer player, String fallback) {
        return player.getName() == null || player.getName().isBlank() ? fallback : player.getName();
    }

    private List<String> knownPlayerNames() {
        Set<String> names = new LinkedHashSet<>();
        Bukkit.getOnlinePlayers().stream().map(Player::getName).forEach(names::add);
        for (OfflinePlayer offlinePlayer : Bukkit.getOfflinePlayers()) {
            String name = offlinePlayer.getName();
            if (name != null && !name.isBlank()) {
                names.add(name);
            }
        }
        return List.copyOf(names);
    }

    private List<String> onlinePlayerNames() {
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private List<String> townSuggestions() {
        Set<String> names = new LinkedHashSet<>();
        nodesHook.towns().stream().map(Town::getName).forEach(names::add);
        for (KitStorage storage : storageService.storages()) {
            names.add(storage.townName());
            names.add(storage.townId().toString());
        }
        return List.copyOf(names);
    }

    private record PlayerRef(UUID uuid, String name) {
    }

    private record KitTarget(KitStorage storage, KitDefinition kit) {
    }
}
