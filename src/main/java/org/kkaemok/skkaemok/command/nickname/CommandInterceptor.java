package org.kkaemok.skkaemok.command.nickname;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.name.NameSnapshots;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Lets the vanilla {@code /msg}, {@code /tell} and {@code /w} accept a recipient's chat name by
 * replacing it with the account name. Only players the sender can see are matched. Another
 * plugin's command of the same name is left alone unless
 * {@code nickname-commands.private-message-plugin-commands} is true, since its own name rules
 * may differ.
 */
public final class CommandInterceptor implements Listener {
    private static final Set<String> PRIVATE_MESSAGE_COMMANDS = Set.of("msg", "tell", "w");

    private final ChatNameManager chatNameManager;
    private final BooleanSupplier pluginCommands;
    private final NameSnapshots snapshots;

    public CommandInterceptor(ChatNameManager chatNameManager) {
        this(chatNameManager, () -> false);
    }

    /** {@code pluginCommands}: also rewrite other plugins' commands named msg, tell or w. */
    public CommandInterceptor(ChatNameManager chatNameManager, BooleanSupplier pluginCommands) {
        this(chatNameManager, pluginCommands, null);
    }

    public CommandInterceptor(ChatNameManager chatNameManager, BooleanSupplier pluginCommands, NameSnapshots snapshots) {
        this.snapshots = snapshots;
        if (chatNameManager == null || pluginCommands == null) {
            throw new IllegalArgumentException("ChatNameManager cannot be null");
        }
        this.chatNameManager = chatNameManager;
        this.pluginCommands = pluginCommands;
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String target = resolvePrivateMessageTarget(event.getMessage(), event.getPlayer());
        if (target != null) {
            // Continue through the normal event pipeline, preserving other plugins' checks.
            event.setMessage(target);
        }
    }

    private String resolvePrivateMessageTarget(String message, Player viewer) {
        if (message == null || message.isBlank()) {
            return null;
        }

        int commandStart = message.startsWith("/") ? 1 : 0;
        int commandEnd = findWhitespace(message, commandStart);
        if (commandEnd < 0) {
            return null;
        }

        String label = message.substring(commandStart, commandEnd).toLowerCase(Locale.ROOT);
        String commandName = normalizeCommandName(label);
        if (!PRIVATE_MESSAGE_COMMANDS.contains(commandName)) {
            return null;
        }

        int targetStart = skipWhitespace(message, commandEnd);
        if (targetStart >= message.length()) {
            return null;
        }

        int targetEnd;
        String targetInput;
        if (StringReader.isQuotedStringStart(message.charAt(targetStart))) {
            if (snapshots == null) return null;
            StringReader reader = new StringReader(message);
            reader.setCursor(targetStart);
            try {
                targetInput = reader.readString();
            } catch (CommandSyntaxException incomplete) {
                return null;
            }
            targetEnd = reader.getCursor();
            if (reader.canRead() && !Character.isWhitespace(reader.peek())) return null;
        } else {
            targetEnd = findWhitespace(message, targetStart);
            if (targetEnd < 0) targetEnd = message.length();
            targetInput = message.substring(targetStart, targetEnd);
        }
        if (targetInput.startsWith("@")) return null;
        if (!pluginCommands.getAsBoolean() && ownedByPlugin(label)) return null;

        // Use the same combined, visibility-aware alias set as Brigadier. Scanning raw
        // chat names alone can route a whisper to the wrong owner of a shared alias.
        String originalName;
        if (snapshots != null) {
            originalName = snapshots.forViewer(viewer.getUniqueId()).aliasAccount(targetInput);
        } else {
            Player target = findPlayerByChatName(targetInput, viewer);
            originalName = target == null ? null : target.getName();
        }
        if (originalName == null || originalName.equals(targetInput)) return null;
        return message.substring(0, targetStart) + originalName + message.substring(targetEnd);
    }

    /** True when the label names another plugin's command rather than the vanilla one. */
    private static boolean ownedByPlugin(String label) {
        int namespace = label.indexOf(':');
        if (namespace >= 0) return !label.substring(0, namespace).equals("minecraft");
        CommandMap commands = Bukkit.getCommandMap();
        Command command = commands == null ? null : commands.getCommand(label);
        return command instanceof PluginIdentifiableCommand;
    }

    private String normalizeCommandName(String commandToken) {
        if (commandToken == null || commandToken.isBlank()) {
            return "";
        }

        String normalized = commandToken.startsWith("/")
                ? commandToken.substring(1)
                : commandToken;
        normalized = normalized.toLowerCase(Locale.ROOT);

        int namespaceIndex = normalized.indexOf(':');
        if (namespaceIndex >= 0 && namespaceIndex < normalized.length() - 1) {
            normalized = normalized.substring(namespaceIndex + 1);
        }
        return normalized;
    }

    private int skipWhitespace(String value, int start) {
        int index = start;
        while (index < value.length() && Character.isWhitespace(value.charAt(index))) {
            index++;
        }
        return index;
    }

    private int findWhitespace(String value, int start) {
        for (int i = start; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private Player findPlayerByChatName(String chatName, Player viewer) {
        if (chatName == null || chatName.isBlank()) {
            return null;
        }
        Player exact = Bukkit.getPlayerExact(chatName);
        if (exact != null) {
            return exact;
        }
        Player match = null;
        for (Player player : Bukkit.getOnlinePlayers()) {
            // A hidden player must not match or make a visible player's alias ambiguous.
            if (viewer != null && !player.equals(viewer) && !viewer.canSee(player)) continue;
            String configuredChatName = chatNameManager.resolveChatName(player, viewer);
            if (chatName.equalsIgnoreCase(configuredChatName)) {
                if (match != null) {
                    return null;
                }
                match = player;
            }
        }
        return match;
    }
}
