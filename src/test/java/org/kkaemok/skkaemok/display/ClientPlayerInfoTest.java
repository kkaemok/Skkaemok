package org.kkaemok.skkaemok.display;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.skin.SkinData;
import org.mockito.ArgumentCaptor;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientPlayerInfoTest {
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final PacketEventsAPI<?> protocol = mock(PacketEventsAPI.class, RETURNS_DEEP_STUBS);
    private final ClientPlayerInfo.DisplaySender displays = mock(ClientPlayerInfo.DisplaySender.class);
    private final Player target = mock(Player.class);
    private final Player viewer = mock(Player.class);
    private ClientPlayerInfo info;

    @BeforeEach
    void setup() {
        org.kkaemok.skkaemok.support.PacketTestApi.initialize();
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(target.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(target.getName()).thenReturn("Steve");
        when(target.isOnline()).thenReturn(true);
        when(viewer.isOnline()).thenReturn(true);
        when(viewer.canSee(target)).thenReturn(true);
        when(target.isVisibleByDefault()).thenReturn(true);
        PlayerProfile profile = mock(PlayerProfile.class);
        when(profile.getProperties()).thenReturn(Set.of(new ProfileProperty("textures", "native", "signature")));
        when(target.getPlayerProfile()).thenReturn(profile);
        info = new ClientPlayerInfo(plugin, protocol, displays);
    }

    @Test
    void addingADisplayActionForOnePlayerKeepsAnotherPlayersTabName() {
        var privateName = Component.text("Private");
        var otherName = Component.text("Managed by TAB");
        var otherId = UUID.randomUUID();
        info.apply(target, viewer, "Steve", privateName, null);
        var display = new PlayerInfo(otherId);
        display.setDisplayName(otherName);
        info.observe(viewer.getUniqueId(), EnumSet.of(Action.UPDATE_DISPLAY_NAME), List.of(display));
        var steve = new PlayerInfo(target.getUniqueId());
        steve.setGameProfile(new UserProfile(target.getUniqueId(), "Steve"));
        var other = new PlayerInfo(otherId);
        other.setGameProfile(new UserProfile(otherId, "Alex"));
        var result = info.observe(viewer.getUniqueId(), EnumSet.of(Action.ADD_PLAYER), List.of(steve, other));
        assertTrue(result.actions().contains(Action.UPDATE_DISPLAY_NAME));
        assertEquals(privateName, result.entries().getFirst().getDisplayName());
        assertEquals(otherName, result.entries().getLast().getDisplayName());
        assertNull(other.getDisplayName());
    }

    @Test
    void queuedProfileUpdatesCannotCrossEitherPlayersDisconnect() {
        when(target.isVisibleByDefault()).thenReturn(false);
        when(target.getGameMode()).thenReturn(org.bukkit.GameMode.SURVIVAL);
        var queue = new java.util.ArrayDeque<Runnable>();
        info.viewerQueue((recipient, send) -> queue.add(send));
        for (UUID leaving : List.of(target.getUniqueId(), viewer.getUniqueId())) {
            info.apply(target, viewer, "Before", Component.text("Old"), null);
            info.remove(leaving);
            info.apply(target, viewer, "After", Component.text("New"), null);
            assertEquals(2, queue.size());
            queue.remove().run();
            verify(protocol.getPlayerManager(), never()).sendPacketSilently(any(),
                    any(com.github.retrooper.packetevents.wrapper.PacketWrapper.class));
            info.remove(leaving);
            queue.remove().run();
        }
    }

    @Test
    void displayOnlyPacketDoesNotRebuildInfoOrChangeVisibilityOrListing() {
        when(viewer.isListed(target)).thenReturn(false);
        var name = net.kyori.adventure.text.Component.text("Private");
        info.apply(target, viewer, "Steve", name, null);
        verify(displays).send(target, viewer, name);
        verify(protocol.getPlayerManager(), never()).sendPacketSilently(any(), any(com.github.retrooper.packetevents.wrapper.PacketWrapper.class));
        verify(viewer, never()).listPlayer(any());
        verify(viewer, never()).unlistPlayer(any());
        verify(viewer, never()).hidePlayer(any(), any());
        verify(viewer, never()).showPlayer(any(), any());
        info.apply(target, viewer, "Steve", name, null);
        verify(displays, times(1)).send(target, viewer, name);
    }

    @Test
    void miniMessageDisplayChangesUseOnlyTheDisplaySenderAndKeepTheComponent() {
        var first = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize("<red><bold>PRIVATE</bold></red>");
        var latest = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize("<gold>NEWEST</gold>");
        info.apply(target, viewer, "Steve", first, null);
        info.apply(target, viewer, "Steve", latest, null);
        info.apply(target, viewer, "Steve", latest, null);
        verify(displays).send(target, viewer, first);
        verify(displays, times(1)).send(target, viewer, latest);
        verify(viewer, never()).hidePlayer(any(), any());
        verify(viewer, never()).showPlayer(any(), any());
        verify(protocol.getPlayerManager(), never()).sendPacketSilently(any(), any(com.github.retrooper.packetevents.wrapper.PacketWrapper.class));
    }

    @Test
    void copyingInfoPreservesListingLatencyGamemodeOrderHatAndChatSession() {
        var data = new PlayerInfo(target.getUniqueId());
        data.setLatency(137); data.setListed(false); data.setGameMode(GameMode.SPECTATOR);
        data.setShowHat(false); data.setListOrder(42);
        var copy = ClientPlayerInfo.copy(data);
        assertEquals(data.getProfileId(), copy.getProfileId());
        assertEquals(137, copy.getLatency());
        assertFalse(copy.isListed());
        assertEquals(GameMode.SPECTATOR, copy.getGameMode());
        assertEquals(42, copy.getListOrder());
        assertFalse(copy.isShowHat());
        assertSame(data.getChatSession(), copy.getChatSession());
    }

    @Test
    void nicknameSetReplaceResetRefreshOnceEachAndNeverRefreshUnrelatedViewer() {
        info.apply(target, viewer, "First", null, null);
        info.apply(target, viewer, "First", null, null);
        info.apply(target, viewer, "Second", null, null);
        info.apply(target, viewer, "Steve", null, null);
        verify(viewer, times(3)).hidePlayer(plugin, target);
        verify(viewer, times(3)).showPlayer(plugin, target);
        verify(protocol.getPlayerManager(), never()).sendPacketSilently(any(), any(com.github.retrooper.packetevents.wrapper.PacketWrapper.class));
    }

    @Test
    void profileRenameRetainsUuidSkinSignatureAndUnrelatedProperties() {
        UUID uuid = target.getUniqueId();
        var textures = new TextureProperty("textures", "skin", "signature");
        var other = new TextureProperty("other", "value", null);
        var original = new UserProfile(uuid, "Steve", List.of(textures, other));
        var renamed = new ClientPlayerInfo.Appearance(
                ClientPlayerInfo.ProfileState.of(target, "TheLegendaryPlay", null),
                null, true, false);
        var profile = ClientPlayerInfo.profile(original, renamed);
        assertEquals(uuid, profile.getUUID());
        assertEquals("TheLegendaryPlay", profile.getName());
        assertEquals(List.of(textures, other), profile.getTextureProperties());
        assertEquals("Steve", original.getName());
    }

    @Test
    void skinsSetReplaceResetRefreshWithoutNicknameChange() {
        info.apply(target, viewer, "Steve", null, new SkinData("first", "s", "one", 1));
        info.apply(target, viewer, "Steve", null, new SkinData("first", "s", "two", 2));
        info.apply(target, viewer, "Steve", null, new SkinData("second", "s", "two", 3));
        info.apply(target, viewer, "Steve", null, null);
        verify(viewer, times(3)).hidePlayer(plugin, target);
        verify(viewer, times(3)).showPlayer(plugin, target);
    }

    @Test
    void hiddenPlayersAreNeverAddedBackAndDisconnectClearsPreviouslyAppliedIdentity() {
        when(viewer.canSee(target)).thenReturn(false);
        info.apply(target, viewer, "Private", null, null);
        verify(protocol.getPlayerManager(), never()).sendPacketSilently(any(), any(com.github.retrooper.packetevents.wrapper.PacketWrapper.class));
        verify(viewer, never()).showPlayer(any(), any());
        when(viewer.canSee(target)).thenReturn(true);
        info.apply(target, viewer, "Private", null, null);
        info.remove(target.getUniqueId());
        clearInvocations(viewer, protocol);
        info.apply(target, viewer, "Steve", null, null);
        verify(viewer, never()).hidePlayer(any(), any());
        verifyNoInteractions(displays);
    }

    @Test
    void closeUnregistersListener() {
        info.close();
        verify(protocol.getEventManager()).unregisterListener(any(com.github.retrooper.packetevents.event.PacketListenerAbstract.class));
    }
}
