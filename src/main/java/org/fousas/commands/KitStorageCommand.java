package org.fousas.commands;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.fousas.hooks.NodesHook;
import org.fousas.model.KitAccess;
import org.fousas.model.KitDefinition;
import org.fousas.model.KitStorage;
import org.fousas.model.TrustedPlayer;
import org.fousas.storage.KitStorageService;
import org.fousas.util.KitChestItemFactory;
import org.fousas.util.Message;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.incendo.cloud.parser.standard.StringParser.stringParser;

public final class KitStorageCommand {
    private static final List<String> ACCESS_NAMES = List.of("add", "delete", "manage", "withdraw", "all");
    private static final List<String> KIT_SLOTS = List.of("1", "2", "3", "4", "5", "6", "7", "8", "9");

    private final KitStorageService storageService;
    private final KitChestItemFactory itemFactory;
    private final NodesHook nodesHook;

    public KitStorageCommand(KitStorageService storageService, KitChestItemFactory itemFactory, NodesHook nodesHook) {
        this.storageService = storageService;
        this.itemFactory = itemFactory;
        this.nodesHook = nodesHook;
    }

    public void register(CommandManager<Source> commandManager) {
        Command.Builder<Source> root = commandManager.commandBuilder("kitstorage", "ks");
        SuggestionProvider<Source> playerSuggestions =
                SuggestionProvider.blockingStrings((context, input) -> knownPlayerNames());
        SuggestionProvider<Source> accessSuggestions = SuggestionProvider.suggestingStrings(ACCESS_NAMES);
        SuggestionProvider<Source> kitSlotSuggestions = SuggestionProvider.suggestingStrings(KIT_SLOTS);

        commandManager.command(root.handler(context -> sendHelp(context.sender().source(), "kitstorage")));
        commandManager.command(root.literal("help").handler(context -> sendHelp(context.sender().source(), "kitstorage")));
        commandManager.command(root.literal("access").handler(context -> handleAccessList(context.sender().source())));
        commandManager.command(root.literal("allow")
                .required("player", stringParser(), playerSuggestions)
                .required("access", stringParser(), accessSuggestions)
                .handler(context -> updateStorageAccess(context.sender().source(), "allow",
                        context.get("player"), context.get("access"))));
        commandManager.command(root.literal("deny")
                .required("player", stringParser(), playerSuggestions)
                .required("access", stringParser(), accessSuggestions)
                .handler(context -> updateStorageAccess(context.sender().source(), "deny",
                        context.get("player"), context.get("access"))));
        commandManager.command(root.literal("kitaccess")
                .required("kit", stringParser(), kitSlotSuggestions)
                .handler(context -> sendKitAccessList(context.sender().source(), context.get("kit"))));
        commandManager.command(root.literal("kitallow")
                .required("kit", stringParser(), kitSlotSuggestions)
                .required("player", stringParser(), playerSuggestions)
                .handler(context -> updateKitTakeAccess(context.sender().source(), "kitallow",
                        context.get("kit"), context.get("player"))));
        commandManager.command(root.literal("kitdeny")
                .required("kit", stringParser(), kitSlotSuggestions)
                .required("player", stringParser(), playerSuggestions)
                .handler(context -> updateKitTakeAccess(context.sender().source(), "kitdeny",
                        context.get("kit"), context.get("player"))));
    }

    private void updateStorageAccess(CommandSender sender, String action, String playerName, String accessName) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }

        KitStorage storage = requireManagedStorage(player);
        if (storage == null) {
            return;
        }

        PlayerRef target = resolveKnownPlayer(playerName).orElse(null);
        if (target == null) {
            Message.error(player, "Unknown player. Use a player who has joined before, or use their UUID.");
            return;
        }

        if (nodesHook.isLeader(target.uuid(), storage.townId())) {
            Message.error(player, "The town leader already has every kit chest permission.");
            return;
        }

        EnumSet<KitAccess> accesses = parseAccesses(accessName);
        if (accesses.isEmpty()) {
            Message.error(player, "Unknown permission. Use add, delete, manage, withdraw, or all.");
            return;
        }

        if (action.equals("allow")) {
            storage.grant(target.uuid(), target.name(), accesses);
            Message.success(player, "Allowed " + target.name() + " to use: " + formatAccesses(accesses) + ".");
        } else {
            storage.revoke(target.uuid(), accesses);
            Message.success(player, "Removed " + formatAccesses(accesses) + " from " + target.name() + ".");
        }

        storageService.requestSave(storage);
    }

    private void updateKitTakeAccess(CommandSender sender, String action, String kitSlot, String playerName) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }

        KitStorage storage = requireManagedStorage(player);
        if (storage == null) {
            return;
        }

        KitDefinition kit = kitBySlot(storage, kitSlot).orElse(null);
        if (kit == null) {
            Message.error(player, "Unknown kit slot. Use a slot number from 1 to 9.");
            return;
        }

        if (action.equals("kitallow")) {
            PlayerRef target = resolveKnownPlayer(playerName).orElse(null);
            if (target == null) {
                Message.error(player, "Unknown player. Use a player who has joined before, or use their UUID.");
                return;
            }
            kit.allowTake(target.uuid(), target.name());
            Message.success(player, kit.name() + " is now restricted. " + target.name() + " can take it.");
        } else {
            UUID removed = findAllowedPlayer(kit, playerName);
            if (removed == null) {
                removed = resolveKnownPlayer(playerName).map(PlayerRef::uuid).orElse(null);
            }
            if (removed == null || kit.denyTake(removed) == null) {
                Message.error(player, "That player is not allowed for this kit.");
                return;
            }
            Message.success(player, "Removed take access for " + kit.name() + ".");
        }

        storageService.requestSave(storage);
    }

    private void sendKitAccessList(CommandSender sender, String kitSlot) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }

        KitStorage storage = requireManagedStorage(player);
        if (storage == null) {
            return;
        }

        KitDefinition kit = kitBySlot(storage, kitSlot).orElse(null);
        if (kit == null) {
            Message.error(player, "Unknown kit slot. Use a slot number from 1 to 9.");
            return;
        }

        Message.info(player, "Take access for " + kit.name() + ":");
        Message.info(player, kit.locked() ? "Status: locked" : kit.restricted() ? "Status: restricted" : "Status: public");
        if (!kit.restricted()) {
            Message.info(player, "Everyone with chest access can take it.");
            return;
        }
        if (kit.allowedPlayers().isEmpty()) {
            Message.info(player, "No players allowed yet. Leaders and kit managers can still take it.");
            return;
        }

        for (String name : kit.allowedPlayers().values()) {
            Message.info(player, "- " + name);
        }
    }

    private void handleAccessList(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return;
        }

        KitStorage storage = requireManagedStorage(player);
        if (storage != null) {
            sendAccessList(player, storage);
        }
    }

    private void sendHelp(CommandSender sender, String label) {
        Player player = requirePlayer(sender);
        if (player != null) {
            sendHelp(player, label);
        }
    }

    private Player requirePlayer(CommandSender sender) {
        if (!sender.hasPermission("kitcreator.command.kitstorage")) {
            Message.error(sender, "You do not have permission: kitcreator.command.kitstorage");
            return null;
        }

        if (!(sender instanceof Player player)) {
            Message.error(sender, "Only players can manage kit storage blocks.");
            return null;
        }
        return player;
    }

    private KitStorage requireManagedStorage(Player player) {
        KitStorage storage = targetedStorage(player);
        if (storage == null) {
            Message.error(player, "Look at your town's kit chest within 6 blocks first.");
            return null;
        }

        if (!canManage(player, storage)) {
            Message.error(player, "You do not have permission to manage this kit chest.");
            return null;
        }
        return storage;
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

    private boolean canManage(Player player, KitStorage storage) {
        boolean leader = nodesHook.isLeader(player, storage.townId());
        return storage.can(player.getUniqueId(), KitAccess.MANAGE, leader);
    }

    private void sendHelp(Player player, String label) {
        Message.info(player, "/" + label + " allow <player> <add|delete|manage|withdraw|all>");
        Message.info(player, "/" + label + " deny <player> <add|delete|manage|withdraw|all>");
        Message.info(player, "/" + label + " access");
        Message.info(player, "/" + label + " kitallow <kit slot 1-9> <player>");
        Message.info(player, "/" + label + " kitdeny <kit slot 1-9> <player>");
        Message.info(player, "/" + label + " kitaccess <kit slot 1-9>");
    }

    private void sendAccessList(Player player, KitStorage storage) {
        Message.info(player, "Town: " + storage.townName());
        if (storage.trustedPlayers().isEmpty()) {
            Message.info(player, "No extra players have kit-management access yet.");
            return;
        }

        for (Map.Entry<UUID, TrustedPlayer> entry : storage.trustedPlayers().entrySet()) {
            TrustedPlayer trusted = entry.getValue();
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(entry.getKey());
            String name = trusted.name() == null || trusted.name().isBlank() ? offlinePlayer.getName() : trusted.name();
            Message.info(player, name + ": " + formatAccesses(trusted.permissions()));
        }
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

    private UUID findAllowedPlayer(KitDefinition kit, String name) {
        for (Map.Entry<UUID, String> entry : kit.allowedPlayers().entrySet()) {
            if (entry.getValue().equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        return null;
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

    private record PlayerRef(UUID uuid, String name) {
    }
}
