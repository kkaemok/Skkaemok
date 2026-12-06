package org.kkaemok.skkaemok.display;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.chat.NameRewriteService;
import org.kkaemok.skkaemok.name.NameIndex;
import org.kkaemok.skkaemok.name.NameSnapshots;
import org.kkaemok.skkaemok.storage.ChatNameStorage;
import org.kkaemok.skkaemok.support.PacketTestApi;
import org.mockito.MockedStatic;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Formatting-only profile names: valid on the wire, never shown as text by Skkaemok. */
class FormattingTokenTest {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static String token() {
        NicknameNametag names = new NicknameNametag();
        var pair = new ClientPlayerInfo.Pair(UUID.randomUUID(), UUID.randomUUID());
        Component styled = Component.text("Knight", net.kyori.adventure.text.format.NamedTextColor.BLUE);
        return names.resolve(pair, "Steve", styled, ignored -> false).profileName();
    }

    @Test
    void tokenRoundTripsThroughThePlayerInfoCodecOnEverySupportedVersion() {
        PacketTestApi.initialize();
        String token = token();
        assertEquals(16, token.length());
        assertTrue(token.matches("(§[0-9a-f]){8}"));
        assertTrue(token.getBytes(StandardCharsets.UTF_8).length <= 16 * 3);

        List<ServerVersion> supported = Arrays.stream(ServerVersion.values())
                .filter(version -> version != ServerVersion.ERROR)
                .filter(version -> version.isNewerThanOrEquals(ServerVersion.V_1_21_5))
                .toList();
        assertTrue(supported.contains(ServerVersion.V_1_21_5));
        assertTrue(supported.size() > 5, "PacketEvents should know the 1.21.x and 26.x protocols");
        for (ServerVersion version : supported) {
            UUID id = UUID.randomUUID();
            PlayerInfo info = new PlayerInfo(id);
            info.setGameProfile(new UserProfile(id, token, List.of()));
            info.setListed(true);
            info.setGameMode(GameMode.SURVIVAL);
            info.setDisplayName(Component.text("Knight"));
            EnumSet<Action> actions = EnumSet.of(Action.ADD_PLAYER, Action.UPDATE_LISTED,
                    Action.UPDATE_GAME_MODE, Action.UPDATE_DISPLAY_NAME);

            var written = new WrapperPlayServerPlayerInfoUpdate(actions, info);
            written.setServerVersion(version);
            written.setBuffer(UnpooledByteBufAllocationHelper.buffer());
            written.write();

            var read = new WrapperPlayServerPlayerInfoUpdate(EnumSet.noneOf(Action.class), List.of());
            read.setServerVersion(version);
            read.setBuffer(written.getBuffer());
            read.read();
            PlayerInfo decoded = read.getEntries().getFirst();
            assertEquals(token, decoded.getGameProfile().getName(), version.name());
            assertEquals(id, decoded.getGameProfile().getUUID(), version.name());
            assertEquals("Knight", PLAIN.serialize(decoded.getDisplayName()), version.name());
        }
    }

    @Test
    void nameIndexAliasesSuggestionsAndOutputNeverContainTheToken() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            Player player = mock(Player.class);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            when(player.getName()).thenReturn("Steve");
            Player viewer = mock(Player.class);
            when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
            when(viewer.getName()).thenReturn("Alex");
            when(viewer.canSee(any())).thenReturn(true);
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player, viewer));

            var viewerNames = new org.kkaemok.skkaemok.name.ViewerNameManager(
                    mock(org.kkaemok.skkaemok.storage.ViewerNameStorage.class));
            var names = new org.kkaemok.skkaemok.name.NameManager(
                    mock(org.kkaemok.skkaemok.storage.NameStorage.class), viewerNames);
            var chat = new ChatNameManager(mock(ChatNameStorage.class), viewerNames);
            NameSnapshots snapshots = new NameSnapshots(plugin, names, chat, viewerNames,
                    mock(NameRewriteService.class));
            for (String raw : new String[] {"&9Knight", "<gradient:#fe1010:#1550ee>Knight</gradient>",
                    "§9§lKnight"}) {
                names.store(id, null, raw);
                for (UUID view : new UUID[] {null, viewer.getUniqueId()}) {
                    NameIndex index = snapshots.forViewer(view);
                    var identity = index.identity(id);
                    assertEquals("Knight", identity.preferred(), raw);
                    assertEquals("Knight", index.preferred(identity), raw);
                    assertEquals("Knight", PLAIN.serialize(identity.output()), raw);
                    for (String alias : identity.aliases()) assertFalse(alias.contains("§"), raw);
                    assertEquals(id, index.resolve("Knight").id());
                    assertNull(index.resolve(token()));
                }
            }
            snapshots.close();
        }
    }
}
