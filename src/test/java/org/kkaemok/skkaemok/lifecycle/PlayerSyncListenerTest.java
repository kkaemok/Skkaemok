package org.kkaemok.skkaemok.lifecycle;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.key.Key;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.chat.ChatNameService;
import org.kkaemok.skkaemok.display.NametagManager;
import org.kkaemok.skkaemok.display.VanillaTeamService;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.skin.SkinManager;
import org.kkaemok.skkaemok.tablist.TablistNameManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayerSyncListenerTest {
    @Test
    void accountNamesAreReservedBeforeEveryOtherJoinListener() throws Exception {
        var method = PlayerSyncListener.class.getMethod("reserveJoiningName", PlayerJoinEvent.class);
        assertEquals(EventPriority.LOWEST, method.getAnnotation(EventHandler.class).priority());

        NametagManager tags = mock(NametagManager.class);
        var listener = new PlayerSyncListener(mock(NameManager.class), mock(SkinManager.class), tags,
                mock(TablistNameManager.class), mock(ChatNameService.class));
        Player joining = mock(Player.class);
        listener.reserveJoiningName(new PlayerJoinEvent(joining, net.kyori.adventure.text.Component.empty()));
        verify(tags).reserveAccountName(joining);
    }

    @Test
    void vanillaMessagesKeepTheOriginalStyleAndTranslation() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        VanillaTeamService teams = mock(VanillaTeamService.class);
        when(teams.getInfo(any())).thenReturn(new VanillaTeamService.TeamInfo(null, Component.empty(),
                Component.empty(), Component.empty(), null, true, false, null, null, null));
        var chat = new ChatNameService(mock(ChatNameManager.class), teams, plugin);
        NameManager names = mock(NameManager.class);
        Player player = mock(Player.class);
        when(player.getName()).thenReturn("Gradient_Bot");
        when(player.getUniqueId()).thenReturn(java.util.UUID.randomUUID());
        when(names.loadNickname(player)).thenReturn("<gradient:#fe1010:#1550ee>Knight</gradient>");
        var listener = new PlayerSyncListener(names, mock(SkinManager.class), mock(NametagManager.class),
                mock(TablistNameManager.class), chat);

        Component account = Component.text("Gradient_Bot")
                .clickEvent(ClickEvent.suggestCommand("/tell Gradient_Bot ")).insertion("Gradient_Bot")
                .hoverEvent(HoverEvent.showEntity(Key.key("minecraft:player"), player.getUniqueId()));
        var original = Component.translatable("multiplayer.player.joined", NamedTextColor.YELLOW, account);
        var join = new PlayerJoinEvent(player, original);
        try (var bukkit = mockStatic(org.bukkit.Bukkit.class)) {
            bukkit.when(org.bukkit.Bukkit::getOnlinePlayers).thenReturn(java.util.List.of());
            listener.onJoin(join);
        }
        var quit = new PlayerQuitEvent(player,
                Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW, account),
                PlayerQuitEvent.QuitReason.DISCONNECTED);
        listener.onQuit(quit);

        var json = GsonComponentSerializer.gson();
        var label = Component.text("Knight").style(account.style());
        assertEquals(Component.translatable("multiplayer.player.joined", NamedTextColor.YELLOW, label),
                json.deserialize(json.serialize(join.joinMessage())));
        assertEquals(Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW, label),
                json.deserialize(json.serialize(quit.quitMessage())));

        var renamed = Component.translatable("multiplayer.player.joined.renamed", NamedTextColor.GOLD,
                account, Component.text("Gradient_Bot")).append(Component.text("!", NamedTextColor.RED));
        var expected = Component.translatable("multiplayer.player.joined.renamed", NamedTextColor.GOLD,
                label, Component.text("Gradient_Bot")).append(Component.text("!", NamedTextColor.RED));
        assertEquals(expected, chat.connectionMessage(renamed, player, "&aKnight"));
        for (var custom : java.util.List.of(Component.text("Welcome Gradient_Bot"),
                Component.translatable("custom.join", account),
                Component.translatable("multiplayer.player.joined", Component.text("Welcome Gradient_Bot")))) {
            assertSame(custom, chat.connectionMessage(custom, player, "&aKnight"));
        }
        assertNull(chat.connectionMessage(null, player, "&aKnight"));
    }
}
