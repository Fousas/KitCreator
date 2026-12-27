package org.fousas.commands;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.fousas.storage.ItemUpdate;
import org.fousas.storage.KitStorageService;
import org.fousas.util.ItemCodec;
import org.fousas.util.ItemMatcher;
import org.fousas.util.Message;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.paper.util.sender.Source;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Admin commands that bring stored copies of a changed custom item up to date. */
public final class KitItemCommand {
    private static final String PERMISSION = "kitcreator.admin.items";
    private static final long CONFIRM_MILLIS = 60_000L;

    private final KitStorageService storageService;
    private final ItemMatcher matcher;
    private final Map<UUID, Preview> previews = new HashMap<>();

    public KitItemCommand(KitStorageService storageService, ItemMatcher matcher) {
        this.storageService = storageService;
        this.matcher = matcher;
    }

    public void register(CommandManager<Source> commandManager) {
        Command.Builder<Source> item = commandManager.commandBuilder("kitcreatoradmin", "kca").literal("item");
        commandManager.command(item.literal("info").handler(context -> info(context.sender().source())));
        commandManager.command(item.literal("update")
                .handler(context -> preview(context.sender().source(), Mode.UPDATE)));
        commandManager.command(item.literal("update").literal("confirm")
                .handler(context -> confirm(context.sender().source(), Mode.UPDATE)));
        commandManager.command(item.literal("replace")
                .handler(context -> preview(context.sender().source(), Mode.REPLACE)));
        commandManager.command(item.literal("replace").literal("confirm")
                .handler(context -> confirm(context.sender().source(), Mode.REPLACE)));
    }

    private void info(CommandSender sender) {
        Player player = adminPlayer(sender);
        if (player == null) {
            return;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!ItemCodec.isRealItem(item)) {
            Message.error(player, "Hold an item first.");
            return;
        }

        Map<String, String> identity = matcher.identity(item);
        Message.info(player, "Item: " + ItemCodec.displayName(item));
        if (identity.isEmpty()) {
            Message.info(player, "Custom item id: none found");
        } else {
            identity.forEach((key, value) -> Message.info(player, "Custom item id: " + key + " = " + value));
        }
        List<String> stateKeys = matcher.stateKeys(item);
        Message.info(player, "Per-copy keys (kept, ignored for matching): "
                + (stateKeys.isEmpty() ? "none" : String.join(", ", stateKeys)));
    }

    private void preview(CommandSender sender, Mode mode) {
        Player player = adminPlayer(sender);
        if (player == null) {
            return;
        }
        Request request = request(player, mode);
        if (request == null) {
            return;
        }

        ItemUpdate update = storageService.updateItems(request.isOldVersion(), request.template(), false);
        if (update.empty()) {
            previews.remove(player.getUniqueId());
            Message.info(player, "No old versions of this item were found.");
            return;
        }

        Message.info(player, "These would become " + ItemCodec.displayName(request.template()) + ":");
        update.stored().forEach((name, amount) -> Message.info(player, "- " + amount + "x " + name + " in storage"));
        Message.info(player, "Kits affected: " + update.kits() + " | towns affected: " + update.towns());
        if (update.differentEnchantments() > 0) {
            Message.error(player, update.differentEnchantments()
                    + " stored item(s) have other enchantments and will get the new item's instead.");
        }
        previews.put(player.getUniqueId(),
                new Preview(mode, request.key(), System.currentTimeMillis() + CONFIRM_MILLIS));
        Message.success(player, "Run /kca item " + mode.label + " confirm within 60s to apply.");
    }

    private void confirm(CommandSender sender, Mode mode) {
        Player player = adminPlayer(sender);
        if (player == null) {
            return;
        }
        Preview preview = previews.get(player.getUniqueId());
        if (preview == null || preview.mode() != mode || preview.expiresAt() < System.currentTimeMillis()) {
            Message.error(player, "Run /kca item " + mode.label + " first.");
            return;
        }
        Request request = request(player, mode);
        if (request == null) {
            return;
        }
        if (!request.key().equals(preview.key())) {
            Message.error(player, "You are holding a different item now. Run /kca item " + mode.label + " again.");
            return;
        }

        previews.remove(player.getUniqueId());
        ItemUpdate update = storageService.updateItems(request.isOldVersion(), request.template(), true);
        long items = update.stored().values().stream().mapToLong(Long::longValue).sum();
        Message.success(player, "Updated " + items + " stored item(s) and " + update.kits() + " kit(s) in "
                + update.towns() + " town(s). A backup was saved in the plugin's backups folder.");
    }

    private Request request(Player player, Mode mode) {
        ItemStack template = player.getInventory().getItemInMainHand();
        if (!ItemCodec.isRealItem(template)) {
            Message.error(player, "Hold the new version of the item first.");
            return null;
        }
        template = template.clone();
        template.setAmount(1);

        if (mode == Mode.UPDATE) {
            Map<String, String> identity = matcher.identity(template);
            if (identity.isEmpty()) {
                Message.error(player, "No custom item id found on this item. Check /kca item info, "
                        + "or hold the old version in your off hand and use /kca item replace.");
                return null;
            }
            return new Request(template, old -> identity.equals(matcher.identity(old)),
                    ItemCodec.signature(template));
        }

        ItemStack old = player.getInventory().getItemInOffHand();
        if (!ItemCodec.isRealItem(old)) {
            Message.error(player, "Hold the new version in your main hand and the old one in your off hand.");
            return null;
        }
        Object oldKind = matcher.kind(old);
        return new Request(template, candidate -> oldKind.equals(matcher.kind(candidate)),
                ItemCodec.signature(template) + ItemCodec.signature(old));
    }

    private Player adminPlayer(CommandSender sender) {
        if (!sender.hasPermission(PERMISSION)) {
            Message.error(sender, "You do not have permission: " + PERMISSION);
            return null;
        }
        if (!(sender instanceof Player player)) {
            Message.error(sender, "Only players can use item commands.");
            return null;
        }
        return player;
    }

    private enum Mode {
        UPDATE("update"),
        REPLACE("replace");

        private final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private record Request(ItemStack template, Predicate<ItemStack> isOldVersion, String key) {
    }

    private record Preview(Mode mode, String key, long expiresAt) {
    }
}
