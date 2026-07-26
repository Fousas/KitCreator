package org.fousas.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class Message {
    private static final Component PREFIX = Component.text("[KitCreator] ", NamedTextColor.DARK_AQUA);
    private static final long REPEATED_MESSAGE_COOLDOWN_MILLIS = 1_250L;
    private static final long PLAYER_CACHE_MILLIS = 300_000L;
    private static final int MAX_KEYS_PER_PLAYER = 64;
    private static final Map<UUID, PlayerMessageState> PLAYER_STATES = new ConcurrentHashMap<>();
    private static volatile long lastCleanupMillis;

    private Message() {
    }

    public static void success(CommandSender sender, String message) {
        send(sender, message, NamedTextColor.GREEN);
    }

    public static void success(Player player, String message) {
        send(player, message, NamedTextColor.GREEN);
    }

    public static void error(CommandSender sender, String message) {
        send(sender, message, NamedTextColor.RED);
    }

    public static void error(Player player, String message) {
        send(player, message, NamedTextColor.RED);
    }

    public static void info(CommandSender sender, String message) {
        send(sender, message, NamedTextColor.GRAY);
    }

    public static void info(Player player, String message) {
        send(player, message, NamedTextColor.GRAY);
    }

    private static void send(CommandSender sender, String message, NamedTextColor color) {
        if (sender instanceof Player player) {
            send(player, message, color);
            return;
        }

        sender.sendMessage(PREFIX.append(Component.text(message, color)));
    }

    private static void send(Player player, String message, NamedTextColor color) {
        long now = System.currentTimeMillis();
        cleanup(now);
        if (!canSend(player.getUniqueId(), color, message, now)) {
            return;
        }

        player.sendMessage(PREFIX.append(Component.text(message, color)));
    }

    private static boolean canSend(UUID playerId, NamedTextColor color, String message, long now) {
        PlayerMessageState state = PLAYER_STATES.computeIfAbsent(playerId, ignored -> new PlayerMessageState());
        synchronized (state) {
            state.lastSeenMillis = now;

            String key = color + ":" + message;
            Long lastSent = state.lastSentByMessage.get(key);
            if (lastSent != null && now - lastSent < REPEATED_MESSAGE_COOLDOWN_MILLIS) {
                return false;
            }

            state.lastSentByMessage.put(key, now);
            trim(state);
            return true;
        }
    }

    private static void trim(PlayerMessageState state) {
        if (state.lastSentByMessage.size() <= MAX_KEYS_PER_PLAYER) {
            return;
        }

        Iterator<Map.Entry<String, Long>> iterator = state.lastSentByMessage.entrySet().iterator();
        while (state.lastSentByMessage.size() > MAX_KEYS_PER_PLAYER && iterator.hasNext()) {
            iterator.next();
            iterator.remove();
        }
    }

    private static void cleanup(long now) {
        if (now - lastCleanupMillis < PLAYER_CACHE_MILLIS) {
            return;
        }

        lastCleanupMillis = now;
        PLAYER_STATES.entrySet().removeIf(entry -> now - entry.getValue().lastSeenMillis > PLAYER_CACHE_MILLIS);
    }

    private static final class PlayerMessageState {
        private final Map<String, Long> lastSentByMessage = new HashMap<>();
        private long lastSeenMillis;
    }
}
