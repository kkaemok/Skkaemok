package org.kkaemok.skkaemok.display;

import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import me.neznamy.tab.api.event.player.PlayerLoadEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * When TAB does not take a global tab-list name, Skkaemok sends that name itself, only for the
 * player TAB refused, and gives it back to TAB once TAB takes it.
 */
class TabWriteFallbackTest {
    private final TabAPI tab = TabAPI.getInstance();

    @BeforeEach
    void resetTab() {
        tab.reset();
    }

    @AfterEach
    void cleanUp() {
        tab.reset();
    }

    private NametagHarness harness() {
        NametagHarness harness = new NametagHarness(true);
        harness.config.set("tab.custom-name-format", "API-%nickname%");
        harness.config.set("output.tablist", "PACKET-%nickname%");
        return harness;
    }

    private Player join(NametagHarness harness, String name, boolean loadedInTab) {
        Player player = harness.join(name);
        if (loadedInTab) tab.players.put(player.getUniqueId(), TabPlayer.of(player.getUniqueId()));
        return player;
    }

    @SuppressWarnings("unchecked")
    private static String display(NametagHarness harness, Player target, Player viewer) throws ReflectiveOperationException {
        Field infoField = NametagManager.class.getDeclaredField("clientPlayerInfo");
        infoField.setAccessible(true);
        Object info = infoField.get(harness.manager);
        Field desiredField = ClientPlayerInfo.class.getDeclaredField("desired");
        desiredField.setAccessible(true);
        var desired = (Map<ClientPlayerInfo.Pair, ClientPlayerInfo.Appearance>) desiredField.get(info);
        ClientPlayerInfo.Appearance state = desired.get(new ClientPlayerInfo.Pair(target.getUniqueId(), viewer.getUniqueId()));
        Component display = state == null ? null : state.display();
        return display == null ? null : PlainTextComponentSerializer.plainText().serialize(display);
    }

    @Test
    void aNameTabTakesStaysWithTab() throws ReflectiveOperationException {
        try (NametagHarness harness = harness()) {
            Player steve = join(harness, "Steve", true);
            Player alex = join(harness, "Alex", true);
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);
            assertEquals("API-Blue", tab.formatManager.names.get(steve.getUniqueId()));
            assertNull(display(harness, steve, alex));
            assertNull(display(harness, steve, steve));
        }
    }

    @Test
    void aSetterThatThrowsFallsBackToDirectNamesAndRecovers() throws ReflectiveOperationException {
        try (NametagHarness harness = harness()) {
            Player steve = join(harness, "Steve", true);
            Player alex = join(harness, "Alex", true);
            Player sam = join(harness, "Sam", true);
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.tabs.store(steve.getUniqueId(), sam.getUniqueId(), "Ruby");
            harness.tabs.store(alex.getUniqueId(), null, "Green");
            harness.manager.updateForAllViewers(alex);

            tab.formatManager.failure = new IllegalStateException("TAB refused");
            harness.manager.updateForAllViewers(steve);
            assertEquals("PACKET-Blue", display(harness, steve, alex), "TAB refused Blue, so it is sent directly");
            assertEquals("PACKET-Blue", display(harness, steve, steve));
            assertEquals("PACKET-Ruby", display(harness, steve, sam), "the viewer override is kept");
            assertNull(display(harness, alex, steve), "Alex's name, which TAB took, stays with TAB");

            // TAB works again: the next update gives Steve's shared name back to TAB.
            tab.formatManager.failure = null;
            harness.manager.updateForAllViewers(steve);
            assertEquals("API-Blue", tab.formatManager.names.get(steve.getUniqueId()));
            assertNull(display(harness, steve, alex));
            assertNull(display(harness, steve, steve));
            assertEquals("PACKET-Ruby", display(harness, steve, sam));
        }
    }

    @Test
    void aPlayerTabHasNotLoadedGetsADirectNameUntilTabLoadsIt() throws ReflectiveOperationException {
        try (NametagHarness harness = harness()) {
            Player steve = join(harness, "Steve", false);
            Player alex = join(harness, "Alex", true);
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);
            assertEquals("PACKET-Blue", display(harness, steve, alex));

            // TAB loads Steve and tells its listeners; the name moves to TAB.
            tab.players.put(steve.getUniqueId(), TabPlayer.of(steve.getUniqueId()));
            tab.eventBus.fire(PlayerLoadEvent.of(TabPlayer.of(steve.getUniqueId()), true));
            assertEquals("API-Blue", tab.formatManager.names.get(steve.getUniqueId()));
            assertNull(display(harness, steve, alex));
        }
    }

    @Test
    void disabledTabFormattingMeansDirectNames() throws ReflectiveOperationException {
        try (NametagHarness harness = harness()) {
            tab.formatManager = null;
            Player steve = join(harness, "Steve", true);
            Player alex = join(harness, "Alex", true);
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);
            assertEquals("PACKET-Blue", display(harness, steve, alex));
        }
    }

    @Test
    void manageNamesOffSendsNothingEvenWhenTabFails() throws ReflectiveOperationException {
        try (NametagHarness harness = harness()) {
            harness.config.set("tab.manage-names", false);
            tab.formatManager.failure = new IllegalStateException("TAB refused");
            Player steve = join(harness, "Steve", true);
            Player alex = join(harness, "Alex", true);
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.tabs.store(steve.getUniqueId(), alex.getUniqueId(), "Ruby");
            harness.manager.updateForAllViewers(steve);
            assertNull(display(harness, steve, alex));
            assertNull(display(harness, steve, steve));
            assertEquals(0, tab.formatManager.setCalls, "TAB is not asked either");
        }
    }

    @Test
    void anUnchangedFallbackSendsNoMorePackets() throws ReflectiveOperationException {
        try (NametagHarness harness = harness()) {
            tab.formatManager.failure = new IllegalStateException("TAB refused");
            Player steve = join(harness, "Steve", true);
            join(harness, "Alex", true);
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);
            harness.packets.clear();
            harness.manager.updateForAllViewers(steve);
            harness.manager.refreshDecorations(steve);
            assertNull(harness.packets.get("WrapperPlayServerPlayerInfoUpdate"), harness.packets.toString());
        }
    }

    /** The reported case, with a bridge that says TAB formats the player but refuses the name. */
    @Test
    void aRejectedWriteFallsBackEvenWhenTheBridgeClaimsTabFormats() throws ReflectiveOperationException {
        try (NametagHarness harness = new NametagHarness()) {
            harness.config.set("tab.custom-name-format", "API-%nickname%");
            harness.config.set("output.tablist", "PACKET-%nickname%");
            Plugin tabPlugin = mock(Plugin.class);
            when(tabPlugin.isEnabled()).thenReturn(true);
            when(harness.pluginManager.getPlugin("TAB")).thenReturn(tabPlugin);
            when(harness.tabBridge.formatsTabList(any())).thenReturn(true);
            when(harness.tabBridge.setCustomTabName(any(), anyString())).thenReturn(false);
            Player steve = harness.join("Steve");
            Player alex = harness.join("Alex");
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);
            assertEquals("PACKET-Blue", display(harness, steve, alex));
        }
    }
}
