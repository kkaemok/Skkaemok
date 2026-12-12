package org.kkaemok.skkaemok.lifecycle;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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
    void joinAndQuitMessagesShowTheFormattedNickname() {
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

        var join = new PlayerJoinEvent(player, Component.text("Gradient_Bot joined the game"));
        try (var bukkit = mockStatic(org.bukkit.Bukkit.class)) {
            bukkit.when(org.bukkit.Bukkit::getOnlinePlayers).thenReturn(java.util.List.of());
            listener.onJoin(join);
        }
        var quit = new PlayerQuitEvent(player, Component.text("Gradient_Bot left the game"),
                PlayerQuitEvent.QuitReason.DISCONNECTED);
        listener.onQuit(quit);

        var plain = PlainTextComponentSerializer.plainText();
        assertEquals("Knight joined the game", plain.serialize(join.joinMessage()));
        assertEquals("Knight left the game", plain.serialize(quit.quitMessage()));
        var legacy = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.builder()
                .hexColors().build();
        assertTrue(legacy.serialize(join.joinMessage()).startsWith("§#fe1010K"));
        assertTrue(legacy.serialize(quit.quitMessage()).contains("§#1550eet"));
    }
}
