package org.kkaemok.skkaemok.chat;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.HoverEvent;
import org.kkaemok.skkaemok.integration.LuckPermsHook;
import org.kkaemok.skkaemok.name.NameIndex;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.display.VanillaTeamService;
import org.mockito.MockedStatic;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Skkaemok clears only a display name it set, so another chat plugin's value survives. */
class ChatDisplayNameTest {
    private final ChatNameManager names = mock(ChatNameManager.class);
    private final Player player = mock(Player.class);
    private final AtomicReference<Component> display = new AtomicReference<>();
    private ChatNameService service;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setup() {
        bukkit = mockStatic(Bukkit.class); // No scoreboard manager: players have no team.
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Steve");
        when(player.displayName()).thenAnswer(call -> display.get());
        doAnswer(call -> {
            display.set(call.getArgument(0));
            return null;
        }).when(player).displayName(any());
        service = new ChatNameService(names, new VanillaTeamService(), plugin);
    }

    @AfterEach
    void close() {
        bukkit.close();
    }

    private String shown() {
        Component value = display.get();
        return value == null ? null : PlainTextComponentSerializer.plainText().serialize(value);
    }

    @Test
    void withoutAChatNameAnotherPluginsDisplayNameIsKept() {
        display.set(Component.text("EssentialsNick"));
        service.applyStoredChatName(player);
        assertEquals("EssentialsNick", shown());
    }

    @Test
    void removingTheChatNameClearsSkkaemoksDisplayName() {
        when(names.getRawChatName(player)).thenReturn("Knight");
        service.applyStoredChatName(player);
        assertEquals("Knight", shown());

        when(names.getRawChatName(player)).thenReturn(null);
        service.applyStoredChatName(player);
        assertNull(display.get(), "the server's own display name applies again");
    }

    @Test
    void aDisplayNameChangedByAnotherPluginIsNotCleared() {
        when(names.getRawChatName(player)).thenReturn("Knight");
        service.applyStoredChatName(player);
        display.set(Component.text("EssentialsNick"));

        when(names.getRawChatName(player)).thenReturn(null);
        service.applyStoredChatName(player);
        assertEquals("EssentialsNick", shown());
    }

    @Test
    void paperQuitWithBukkitDisplayNameStripsOnlyOurOwnNicknameStyling() {
        String gradient = "<gradient:red:blue>Knight</gradient>";
        when(names.getRawChatName(player)).thenReturn(gradient);
        when(names.resolveChatName(player, null)).thenReturn(gradient);
        service.applyStoredChatName(player);
        var quit = Component.translatable("multiplayer.player.left", display.get());
        var updated = (net.kyori.adventure.text.TranslatableComponent)
                service.connectionMessage(quit, player, gradient);
        Component label = (Component) updated.arguments().getFirst().value();
        assertEquals(Component.text("Knight"), label.compact());
        var custom = Component.translatable("multiplayer.player.left",
                Component.text("Knight", net.kyori.adventure.text.format.NamedTextColor.BLUE));
        assertSame(custom, service.connectionMessage(custom, player, gradient));
    }

    @Test
    void announcementTextAndHoverUseTheSameViewerWithGlobalFallbackWhenDisabled() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(names.hasChatName(player)).thenReturn(true);
        when(names.resolveChatName(player, null)).thenReturn("<red>Sunset");
        var events = new NameRewriteService(names, mock(LuckPermsHook.class), new VanillaTeamService(), plugin);
        var id = player.getUniqueId();
        var account = Component.text("Steve").hoverEvent(
                HoverEvent.showEntity(Key.key("minecraft:player"), id, Component.text("Steve")));
        var viewer = new IdentityOutputNames(new NameIndex(List.of(
                new NameIndex.Identity(id, "Steve", "Red Knight", Set.of("Red Knight"),
                        Component.text("Red Knight"), true))));
        for (String key : List.of("death.attack.genericKill", "chat.type.advancement.task")) {
            var message = Component.translatable(key, account, Component.text("Steve"));
            events.viewerOutput(true);
            var sent = (TranslatableComponent) viewer.rewrite(events.announcement(message, player, 0));
            var label = (Component) sent.arguments().getFirst().value();
            assertEquals("Red Knight", PlainTextComponentSerializer.plainText().serialize(label));
            assertEquals(Component.text("Red Knight"), ((HoverEvent.ShowEntity) label.hoverEvent().value()).name());
            assertEquals(message.arguments().getLast(), sent.arguments().getLast());
            events.viewerOutput(false);
            var fallback = (TranslatableComponent) events.announcement(message, player, 0);
            assertEquals(account.content("Sunset"), fallback.arguments().getFirst().value());
        }
    }
}
