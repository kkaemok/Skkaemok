package org.kkaemok.skkaemok.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** While TAB formats the tab list, it is the only writer of a player's shared tab-list name. */
class TabListWriterTest {
    private static NametagHarness harness(boolean tabFormats) {
        NametagHarness harness = new NametagHarness();
        harness.config.set("tab.custom-name-format", "API-%nickname%");
        harness.config.set("output.tablist", "PACKET-%nickname%");
        Plugin tab = mock(Plugin.class);
        when(tab.isEnabled()).thenReturn(true);
        when(harness.pluginManager.getPlugin("TAB")).thenReturn(tab);
        when(harness.tabBridge.formatsTabList(any())).thenReturn(tabFormats);
        when(harness.tabBridge.setCustomTabName(any(), anyString())).thenReturn(tabFormats);
        return harness;
    }

    /** The tab-list name Skkaemok wants this viewer to see, or null when it leaves it alone. */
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
    void globalNameGoesOnlyThroughTab() throws ReflectiveOperationException {
        try (NametagHarness harness = harness(true)) {
            Player steve = harness.join("Steve");
            Player alex = harness.join("Alex");
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);

            verify(harness.tabBridge).setCustomTabName(steve, "API-Blue");
            assertNull(display(harness, steve, alex), "TAB's name must not be overwritten");
            assertNull(display(harness, steve, steve));
        }
    }

    @Test
    void viewerOverrideReachesOnlyThatViewerAndResetGivesTabBack() throws ReflectiveOperationException {
        try (NametagHarness harness = harness(true)) {
            Player steve = harness.join("Steve");
            Player alex = harness.join("Alex");
            Player sam = harness.join("Sam");
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.tabs.store(steve.getUniqueId(), alex.getUniqueId(), "Red");
            harness.manager.updateForAllViewers(steve);

            assertEquals("PACKET-Red", display(harness, steve, alex));
            assertNull(display(harness, steve, sam));

            harness.tabs.store(steve.getUniqueId(), alex.getUniqueId(), null);
            harness.manager.updateForAllViewers(steve);
            assertNull(display(harness, steve, alex));
        }
    }

    @Test
    void withoutTabFormattingSkkaemokSendsTheName() throws ReflectiveOperationException {
        try (NametagHarness harness = harness(false)) {
            Player steve = harness.join("Steve");
            Player alex = harness.join("Alex");
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.manager.updateForAllViewers(steve);

            assertEquals("PACKET-Blue", display(harness, steve, alex));
        }
    }

    @Test
    void manageNamesOffSendsNoTabListNames() throws ReflectiveOperationException {
        try (NametagHarness harness = harness(false)) {
            harness.config.set("tab.manage-names", false);
            Player steve = harness.join("Steve");
            Player alex = harness.join("Alex");
            harness.tabs.store(steve.getUniqueId(), null, "Blue");
            harness.tabs.store(steve.getUniqueId(), alex.getUniqueId(), "Red");
            harness.manager.updateForAllViewers(steve);

            assertNull(display(harness, steve, alex));
            verify(harness.tabBridge, never()).setCustomTabName(any(), anyString());
        }
    }

    @Test
    void aPlayersNameCannotUseTabPlaceholders() {
        try (NametagHarness harness = harness(true)) {
            Player steve = harness.join("Steve");
            harness.tabs.store(steve.getUniqueId(), null, "%player_ip%");
            harness.manager.updateForAllViewers(steve);
            verify(harness.tabBridge).setCustomTabName(steve, "API-\uFF05player_ip\uFF05");
        }
    }
}
