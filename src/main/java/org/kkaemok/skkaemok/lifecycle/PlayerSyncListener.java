package org.kkaemok.skkaemok.lifecycle;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.kkaemok.skkaemok.chat.ChatNameService;
import org.kkaemok.skkaemok.display.NametagManager;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.skin.SkinManager;
import org.kkaemok.skkaemok.skin.SkinService;
import org.kkaemok.skkaemok.tablist.TablistNameManager;

public final class PlayerSyncListener implements Listener {
    private final NameManager nameManager;
    private final SkinManager skinManager;
    private final NametagManager nametagManager;
    private final TablistNameManager tablistNameManager;
    private final ChatNameService chatNameService;
    private SkinService skinService;

    public PlayerSyncListener(NameManager names, SkinManager skins, NametagManager tags,
                              TablistNameManager tabs, ChatNameService chat, SkinService skinService) {
        this(names, skins, tags, tabs, chat);
        this.skinService = skinService;
    }

    public PlayerSyncListener(NameManager nameManager,
                              SkinManager skinManager,
                              NametagManager nametagManager,
                              TablistNameManager tablistNameManager,
                              ChatNameService chatNameService) {
        if (nameManager == null || skinManager == null || nametagManager == null
                || tablistNameManager == null || chatNameService == null) {
            throw new IllegalArgumentException("Managers cannot be null");
        }
        this.nameManager = nameManager;
        this.skinManager = skinManager;
        this.nametagManager = nametagManager;
        this.tablistNameManager = tablistNameManager;
        this.chatNameService = chatNameService;
    }

    /**
     * Paper fires PlayerJoinEvent after the joining player is registered by name but before
     * it broadcasts the joining player's PLAYER_INFO entry (PlayerList#placeNewPlayer, checked
     * for 1.21.5 through 1.21.11 and 26.x). Reserving at LOWEST moves any nickname fragment
     * that equals the joining account name before another listener can show or list the
     * player, so no viewer ever holds two list entries with the same profile name.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void reserveJoiningName(PlayerJoinEvent event) {
        nametagManager.reserveAccountName(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        Player viewer = event.getPlayer();
        if (skinService != null) skinService.applyStoredSkin(viewer);
        chatNameService.applyStoredChatName(viewer);
        applyNicknameToJoinMessage(event, viewer);

        for (Player target : Bukkit.getOnlinePlayers()) {
            boolean nicknameActive = nameManager.hasAnyNickname(target);
            boolean skinActive = skinManager.hasAnyCustomSkin(target);
            boolean tablistActive = tablistNameManager.hasAnyTablistName(target);
            boolean managedDecorationActive = nametagManager.hasManagedDecoration(target);
            if (nicknameActive || skinActive || tablistActive || managedDecorationActive) {
                nametagManager.updateForViewer(target, viewer);
            }
        }

        boolean viewerNicknameActive = nameManager.hasAnyNickname(viewer);
        boolean viewerSkinActive = skinManager.hasAnyCustomSkin(viewer);
        boolean viewerTablistActive = tablistNameManager.hasAnyTablistName(viewer);
        boolean viewerManagedDecorationActive = nametagManager.hasManagedDecoration(viewer);
        if (viewerNicknameActive || viewerSkinActive || viewerTablistActive || viewerManagedDecorationActive) {
            nametagManager.updateForAllViewers(viewer);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (skinService != null) skinService.removePlayer(player.getUniqueId());
        applyNicknameToQuitMessage(event, player);
        nametagManager.removePlayer(player);
        chatNameService.forget(player);
    }

    private void applyNicknameToJoinMessage(PlayerJoinEvent event, Player player) {
        Component originalMessage = event.joinMessage();
        if (originalMessage == null) {
            return;
        }
        String nickname = nameManager.loadNickname(player);
        if (player.getName().equals(nickname)) {
            return;
        }
        event.joinMessage(replaceOriginalName(originalMessage, player, nickname));
    }

    private void applyNicknameToQuitMessage(PlayerQuitEvent event, Player player) {
        Component originalMessage = event.quitMessage();
        if (originalMessage == null) {
            return;
        }
        String nickname = nameManager.loadNickname(player);
        if (player.getName().equals(nickname)) {
            return;
        }
        event.quitMessage(replaceOriginalName(originalMessage, player, nickname));
    }

    private Component replaceOriginalName(Component message, Player player, String nickname) {
        Component formatted = chatNameService.formatNickname(player, nickname);
        Component replacement = formatted == null ? Component.text(nickname) : formatted;
        return message.replaceText(builder ->
                builder.matchLiteral(player.getName())
                        .replacement(replacement)
        );
    }
}
