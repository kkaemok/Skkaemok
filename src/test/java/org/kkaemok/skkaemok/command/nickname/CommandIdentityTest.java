package org.kkaemok.skkaemok.command.nickname;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.UnpooledByteBufAllocationHelper;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.chat.Node;
import com.github.retrooper.packetevents.protocol.chat.Parsers;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDeclareCommands;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.name.NameIndex;
import org.kkaemok.skkaemok.name.NameSnapshots;
import org.kkaemok.skkaemok.support.PacketTestApi;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandIdentityTest {
    @BeforeAll static void setup() { PacketTestApi.initialize(); }

    private static NameIndex.Identity styled(String account, String nickname) {
        return new NameIndex.Identity(UUID.randomUUID(), account, nickname, Set.of(nickname),
                Component.text(nickname, NamedTextColor.RED), true);
    }

    @Test void fallbackToAccountsMustNotEnableLocalProfileCompletion() {
        for (var index : List.of(
                new NameIndex(List.of(styled("Steve", "Steve"))),
                new NameIndex(List.of(styled("Steve", "Knight"), styled("Alex", "KNIGHT"))),
                new NameIndex(List.of(styled("Steve", "§1§2§3§4§5§6§7§8"))))) {
            assertTrue(index.visibleNicknames().isEmpty());
            assertTrue(NicknameCommandTree.Needs.of(index).nicknames());
        }
    }

    @Test void invisibleCharactersAreNotInsertedAndCollisionsStillFallBack() {
        var knight = styled("Steve", "Kn\u200dight\ufe0f");
        var index = new NameIndex(List.of(knight));
        assertEquals("Knight", index.visibleNicknames().get("steve"));
        assertEquals("Steve", index.aliasAccount("Knight"));
        assertEquals("Steve", index.aliasAccount("Kn\u200dight\ufe0f"));
        assertNull(new NameIndex(List.of(knight, styled("Alex", "Knight"))).aliasAccount("Knight"));
    }

    @Test void optedInWhispersUseTheSameIndexForQuotedAliasesAndCrossChannelCollisions() {
        Player sender = mock(Player.class);
        when(sender.getUniqueId()).thenReturn(UUID.randomUUID());
        var snapshots = mock(NameSnapshots.class);
        var player = new NameIndex.Identity(UUID.randomUUID(), "Steve", "Red Knight",
                Set.of("Red Knight", "Other"), Component.text("Red Knight"), true);
        when(snapshots.forViewer(sender.getUniqueId())).thenReturn(
                new NameIndex(List.of(player, styled("Alex", "Other"))));
        var interceptor = new CommandInterceptor(mock(ChatNameManager.class), () -> true, snapshots);
        for (String label : List.of("msg", "tell", "w", "minecraft:w", "essentials:msg")) {
            for (String input : List.of("\"Red Knight\"", "Other", "Steve", "@a", "\"Red Knight\"junk")) {
                String prefix = "/" + label + "  ", body = "   Other \"Red Knight\"";
                var event = new PlayerCommandPreprocessEvent(sender, prefix + input + body, new HashSet<>());
                interceptor.onCommandPreprocess(event);
                assertEquals(prefix + (input.equals("\"Red Knight\"") ? "Steve" : input) + body, event.getMessage());
            }
        }
    }

    @Test void decodedPlayerNodesRequestServerSuggestionsAfterWireRoundTrip() {
        var root = new Node((byte) 0, List.of(1), 0, null, (Parsers.Parser) null, null, null);
        var target = new Node((byte) 2, List.of(), 0, "targets", Parsers.ENTITY, List.of((byte) 2), null);
        for (var version : List.of(ServerVersion.V_1_21_5, ServerVersion.V_1_21_8,
                ServerVersion.V_26_2, ServerVersion.V_26_3)) {
            var received = roundTrip(List.of(root, target), version);
            var transformed = new NicknameCommandTree().transform(received, false,
                    NicknameCommandTree.Needs.of(new NameIndex(List.of(styled("Steve", "Steve")))));
            var sent = roundTrip(transformed, version);
            Node node = sent.get(sent.getFirst().getChildren().getFirst());
            assertEquals("minecraft:ask_server", node.getSuggestionsType().orElseThrow().toString());
            assertEquals(Parsers.ENTITY, node.getParser().orElseThrow());
            assertEquals(List.of((byte) 2), node.getProperties().orElseThrow());
        }
    }

    private static List<Node> roundTrip(List<Node> nodes, ServerVersion version) {
        Object buffer = UnpooledByteBufAllocationHelper.buffer();
        try {
            var packet = new WrapperPlayServerDeclareCommands(nodes, 0);
            packet.setServerVersion(version);
            packet.setBuffer(buffer);
            packet.write();
            var read = new WrapperPlayServerDeclareCommands(List.of(), 0);
            read.setServerVersion(version);
            read.setBuffer(buffer);
            read.read();
            return read.getNodes();
        } finally {
            ByteBufHelper.release(buffer);
        }
    }

    @Test void secondaryAliasesNeedClientParsersEvenIfThePreferredNameIsShort() {
        String chat = "Knight of the Eclipse";
        var player = new NameIndex.Identity(UUID.randomUUID(), "Steve", "Sun",
                Set.of("Sun", chat), Component.text("Sun"), true);
        assertEquals(new NicknameCommandTree.Needs(true, true, true),
                NicknameCommandTree.Needs.of(new NameIndex(List.of(player))));
        var other = new NameIndex.Identity(UUID.randomUUID(), "Alex", "Moon",
                Set.of("Moon", chat), Component.text("Moon"), true);
        assertEquals(new NicknameCommandTree.Needs(true, false, false),
                NicknameCommandTree.Needs.of(new NameIndex(List.of(player, other))));
    }

    @Test void crosshairSuggestionsMustNotRevealHiddenEntityUuids() {
        Player viewer = mock(Player.class);
        org.bukkit.entity.Entity target = mock(Player.class);
        when(viewer.canSee(target)).thenReturn(false, true);
        assertFalse(CrosshairTarget.selectable(viewer, target));
        assertTrue(CrosshairTarget.selectable(viewer, target));
    }
}
