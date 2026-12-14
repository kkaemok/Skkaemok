package org.kkaemok.skkaemok.chat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.display.DisplayFormatter;
import org.kkaemok.skkaemok.display.VanillaTeamService;
import org.kkaemok.skkaemok.name.NameChannel;

public final class ChatNameService {
    private AppearanceService appearances;

    public void setAppearanceService(AppearanceService appearances) {
        this.appearances = appearances;
    }

    private final ChatNameManager chatNameManager;
    private final VanillaTeamService vanillaTeamService;
    private final DisplayFormatter formatter;
    /** The display name Skkaemok last set per player; only that value is ever cleared. */
    private final java.util.Map<java.util.UUID, Component> applied = new java.util.concurrent.ConcurrentHashMap<>();

    public ChatNameService(
            ChatNameManager chatNameManager,
            VanillaTeamService vanillaTeamService,
            JavaPlugin plugin) {
        if (chatNameManager == null || vanillaTeamService == null || plugin == null) {
            throw new IllegalArgumentException("Dependencies cannot be null");
        }
        this.chatNameManager = chatNameManager;
        this.vanillaTeamService = vanillaTeamService;
        this.formatter = new DisplayFormatter(plugin);
    }

    public void reload() {
        formatter.reload();
    }

    public boolean setChatName(Player player, String chatName) {
        if (appearances != null && player != null && chatName != null)
            return appearances
                    .setName(
                            new AppearanceScope(player.getUniqueId(), null),
                            NameChannel.CHAT,
                            chatName)
                    .success();
        if (player == null || chatName == null) {
            return false;
        }
        String normalized = chatName.trim();
        if (normalized.isEmpty()) {
            resetChatName(player);
            return true;
        }
        if (normalized.equals(chatNameManager.getRawChatName(player))) {
            return true;
        }
        chatNameManager.setChatName(player, normalized);
        applyChatName(player, normalized);
        return true;
    }

    public boolean setChatName(Player player, Player viewer, String chatName) {
        if (appearances != null && player != null && chatName != null && viewer != null)
            return appearances
                    .setName(
                            new AppearanceScope(player.getUniqueId(), viewer.getUniqueId()),
                            NameChannel.CHAT,
                            chatName)
                    .success();
        if (player == null || viewer == null || chatName == null) {
            return false;
        }
        String normalized = chatName.trim();
        if (normalized.isEmpty()) {
            resetChatName(player, viewer);
            return true;
        }
        if (normalized.equals(chatNameManager.getRawChatName(player, viewer))) {
            return true;
        }
        chatNameManager.setChatName(player, viewer, normalized);
        return true;
    }

    public void resetChatName(Player player) {
        if (appearances != null && player != null) {
            appearances.setName(
                    new AppearanceScope(player.getUniqueId(), null), NameChannel.CHAT, null);
            return;
        }
        if (player == null) {
            return;
        }
        if (!chatNameManager.hasChatName(player)) {
            return;
        }
        chatNameManager.resetChatName(player);
        applyChatName(player, null);
    }

    public void resetChatName(Player player, Player viewer) {
        if (appearances != null && player != null && viewer != null) {
            appearances.setName(
                    new AppearanceScope(player.getUniqueId(), viewer.getUniqueId()),
                    NameChannel.CHAT,
                    null);
            return;
        }
        if (player == null || viewer == null) {
            return;
        }
        if (!chatNameManager.hasChatName(player, viewer)) {
            return;
        }
        chatNameManager.resetChatName(player, viewer);
    }

    public String resolveChatName(Player player) {
        return chatNameManager.resolveChatName(player, null);
    }

    public String resolveChatName(Player player, Player viewer) {
        return chatNameManager.resolveChatName(player, viewer);
    }

    public boolean hasCustomChatName(Player player) {
        return chatNameManager.hasChatName(player);
    }

    public boolean hasCustomChatName(Player player, Player viewer) {
        return chatNameManager.hasChatName(player, viewer);
    }

    public Player findUniquePlayer(String visibleName, Player viewer) {
        if (visibleName == null) {
            return null;
        }
        Player match = null;
        for (Player candidate : Bukkit.getOnlinePlayers()) {
            String resolved =
                    viewer == null
                            ? resolveChatName(candidate)
                            : resolveChatName(candidate, viewer);
            if (!visibleName.equals(resolved)) {
                continue;
            }
            if (match != null) {
                return null;
            }
            match = candidate;
        }
        return match;
    }

    public void applyStoredChatName(Player player) {
        if (player == null) {
            return;
        }
        String chatName = chatNameManager.getRawChatName(player);
        if (chatName == null || chatName.isBlank()) {
            releaseDisplayName(player);
            return;
        }
        applyChatName(player, chatName);
    }

    private void applyChatName(Player player, String chatName) {
        Component cleanName =
                colorName(
                        player,
                        formatter.parseNickname(
                                ChatNameFormatter.formatDisplayName(player.getName(), chatName)));
        Component display = decorateName(player, cleanName);
        player.displayName(display);
        applied.put(player.getUniqueId(), display);
    }

    /**
     * Without a chat name the server's own display name applies. A display name set by another
     * plugin, such as a chat or nickname plugin, is left as it is: only Skkaemok's own is cleared.
     */
    private void releaseDisplayName(Player player) {
        Component ours = applied.remove(player.getUniqueId());
        if (ours != null && ours.equals(player.displayName())) {
            player.displayName(null);
        }
    }

    /** Forgets a player who left; their display name is not touched. */
    public void forget(Player player) {
        if (player != null) applied.remove(player.getUniqueId());
    }

    /** Paper can use the Bukkit display name instead of the native label on quit. */
    public Component connectionMessage(Component message, Player player, String nickname) {
        if (!(message instanceof TranslatableComponent translated)
                || !VanillaPlayerMessages.connection(translated.key())) return message;
        Component ours = applied.get(player.getUniqueId());
        boolean useDisplay = ours != null && !translated.arguments().isEmpty()
                && ours.equals(translated.arguments().getFirst().value());
        if (!useDisplay && (nickname == null || nickname.equals(player.getName()))) return message;
        String name = useDisplay ? resolveChatName(player) : nickname;
        String plain = PlainTextComponentSerializer.plainText().serialize(formatter.parseNickname(name));
        Component contextual = useDisplay ? decorateName(player, colorName(player, Component.text(plain))) : null;
        return VanillaPlayerMessages.replace(translated, 0, player, plain, ours, contextual);
    }

    /** Formats a stored nickname the way chat shows it, without team prefix or suffix. */
    public Component formatNickname(Player player, String nickname) {
        return colorName(player, formatter.parseNickname(nickname));
    }

    private Component decorateName(Player player, Component cleanName) {
        VanillaTeamService.TeamInfo teamInfo = vanillaTeamService.getInfo(player);
        return Component.empty()
                .append(applyTeamColor(teamInfo.prefix(), teamInfo))
                .append(cleanName)
                .append(applyTeamColor(teamInfo.suffix(), teamInfo));
    }

    private Component colorName(Player player, Component name) {
        VanillaTeamService.TeamInfo teamInfo = vanillaTeamService.getInfo(player);
        return applyTeamColor(name, teamInfo);
    }

    private Component applyTeamColor(Component component, VanillaTeamService.TeamInfo teamInfo) {
        if (component == null) {
            return Component.empty();
        }
        if (teamInfo.color() == null) {
            return component;
        }
        return component.colorIfAbsent(teamInfo.color());
    }
}
