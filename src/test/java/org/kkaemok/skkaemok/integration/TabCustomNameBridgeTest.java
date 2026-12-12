package org.kkaemok.skkaemok.integration;

import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import me.neznamy.tab.api.event.player.PlayerLoadEvent;
import me.neznamy.tab.api.event.plugin.TabLoadEvent;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TabCustomNameBridgeTest {
    private final TabAPI tab = TabAPI.getInstance();
    private final YamlConfiguration config = new YamlConfiguration();
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final Player player = mock(Player.class);
    private final UUID id = UUID.randomUUID();
    private final List<String> warnings = Collections.synchronizedList(new ArrayList<>());
    private MockedStatic<Bukkit> bukkit;
    private TabCustomNameBridge bridge;

    @BeforeEach
    void setup() {
        tab.reset();
        bukkit = mockStatic(Bukkit.class);
        PluginManager plugins = mock(PluginManager.class);
        Plugin tabPlugin = mock(Plugin.class);
        when(tabPlugin.isEnabled()).thenReturn(true);
        when(plugins.getPlugin("TAB")).thenReturn(tabPlugin);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        when(plugin.getConfig()).thenReturn(config);
        Logger logger = Logger.getLogger("TabCustomNameBridgeTest-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        when(plugin.getLogger()).thenReturn(logger);
        when(plugin.isEnabled()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(id);
        tab.players.put(id, TabPlayer.of(id));
        bridge = new TabCustomNameBridge(plugin, new TabIntegration(plugin));
    }

    @AfterEach
    void close() {
        bridge.close();
        bukkit.close();
        tab.reset();
    }

    private String tabName() {
        return tab.formatManager.names.get(id);
    }

    @Test
    void setsAndResetsItsOwnName() {
        assertTrue(bridge.formatsTabList(player));
        assertTrue(bridge.setCustomTabName(player, "Knight"));
        assertEquals("Knight", tabName());
        bridge.resetCustomTabName(player);
        assertNull(tabName());
    }

    @Test
    void resetLeavesANameAnotherPluginSet() {
        bridge.setCustomTabName(player, "Knight");
        tab.formatManager.names.put(id, "FromAnotherPlugin");
        bridge.resetCustomTabName(player);
        assertEquals("FromAnotherPlugin", tabName());
    }

    @Test
    void resetNeverClearsANameSkkaemokDidNotSet() {
        tab.formatManager.names.put(id, "FromAnotherPlugin");
        bridge.resetCustomTabName(player);
        assertEquals("FromAnotherPlugin", tabName());
    }

    @Test
    void reportsFailureWhenTabFormattingIsDisabledOrThePlayerIsNotLoaded() {
        tab.formatManager = null;
        assertFalse(bridge.formatsTabList(player));
        assertFalse(bridge.setCustomTabName(player, "Knight"));

        tab.reset();
        assertFalse(bridge.formatsTabList(player));
        assertFalse(bridge.setCustomTabName(player, "Knight"));
    }

    @Test
    void turningIntegrationOffReleasesTheNameItSet() {
        bridge.setCustomTabName(player, "Knight");
        config.set("tab.integration", false);
        assertFalse(bridge.setCustomTabName(player, "Knight"));
        assertNull(tabName());
        assertFalse(bridge.formatsTabList(player));
    }

    @Test
    void manageNamesOffReleasesTheNameItSet() {
        bridge.setCustomTabName(player, "Knight");
        config.set("tab.manage-names", false);
        assertFalse(bridge.setCustomTabName(player, "Knight"));
        assertNull(tabName());
        assertFalse(bridge.formatsTabList(player));
    }

    // Issue: TAB rejecting a name must not leave the player without one.

    @Test
    void aSetterThatThrowsMeansTabDoesNotFormatThePlayerAndWarnsOnce() {
        tab.formatManager.failure = new IllegalStateException("TAB refused");
        assertFalse(bridge.setCustomTabName(player, "Knight"));
        assertFalse(bridge.formatsTabList(player), "the failed target is sent directly");
        assertFalse(bridge.setCustomTabName(player, "Knight"));
        assertEquals(1, warnings.stream().filter(line -> line.contains("TAB refused")).count(), warnings.toString());

        // Recovery: once TAB takes the name again, it formats the player again.
        tab.formatManager.failure = null;
        assertTrue(bridge.setCustomTabName(player, "Knight"));
        assertTrue(bridge.formatsTabList(player));
        assertEquals("Knight", tabName());
    }

    @Test
    void aPlayerTabHasNotLoadedIsNotFormattedUntilItLoads() {
        tab.players.clear();
        assertFalse(bridge.setCustomTabName(player, "Knight"));
        assertFalse(bridge.formatsTabList(player));
        List<UUID> loaded = new ArrayList<>();
        bridge.onTabLoad(() -> {}, loaded::add);
        tab.players.put(id, TabPlayer.of(id));
        tab.eventBus.fire(PlayerLoadEvent.of(TabPlayer.of(id), true));
        assertEquals(List.of(id), loaded);
        assertTrue(bridge.formatsTabList(player), "a TAB player load clears the rejection");
        assertTrue(bridge.setCustomTabName(player, "Knight"));
    }

    @Test
    void aFailureAffectsOnlyThatPlayer() {
        Player other = mock(Player.class);
        UUID otherId = UUID.randomUUID();
        when(other.getUniqueId()).thenReturn(otherId);
        tab.players.put(otherId, TabPlayer.of(otherId));
        tab.formatManager.failure = new IllegalStateException("TAB refused");
        bridge.setCustomTabName(player, "Knight");
        tab.formatManager.failure = null;
        assertTrue(bridge.setCustomTabName(other, "Squire"));
        assertFalse(bridge.formatsTabList(player));
        assertTrue(bridge.formatsTabList(other));
    }

    @Test
    void aTabReloadClearsRejections() {
        tab.formatManager.failure = new IllegalStateException("TAB refused");
        bridge.setCustomTabName(player, "Knight");
        bridge.onTabLoad(() -> {}, loaded -> {});
        tab.formatManager.failure = null;
        tab.eventBus.fire(TabLoadEvent.INSTANCE);
        assertTrue(bridge.formatsTabList(player));
    }

    // Issue: handlers registered with register(Class, EventHandler) need the typed unregister.

    @Test
    void closeReleasesEveryNameAndUnregistersTheTypedHandlers() {
        bridge.onTabLoad(() -> {}, loaded -> {});
        assertEquals(2, tab.eventBus.handlers.size());
        assertTrue(bridge.listening());
        bridge.setCustomTabName(player, "Knight");
        bridge.close();
        assertNull(tabName());
        assertTrue(tab.eventBus.handlers.isEmpty(), "unregister(EventHandler) must remove both handlers");
        assertFalse(bridge.listening());
    }

    @Test
    void theDoubleMatchesTabWhereUnregisteringAnObjectLeavesATypedHandler() {
        // Guards the test double itself: TAB 6.2.1's unregister(Object) leaves typed handlers.
        me.neznamy.tab.api.event.EventHandler<TabLoadEvent> handler = event -> {};
        tab.eventBus.register(TabLoadEvent.class, handler);
        tab.eventBus.unregister((Object) handler);
        assertEquals(1, tab.eventBus.handlers.size());
        tab.eventBus.unregister(handler);
        assertEquals(0, tab.eventBus.handlers.size());
    }

    @Test
    void closeIsIdempotentAndCallbacksStopAfterIt() {
        List<String> calls = new ArrayList<>();
        bridge.onTabLoad(() -> calls.add("reload"), loaded -> calls.add("player"));
        var bus = tab.eventBus;
        bridge.close();
        bridge.close();
        bus.fire(TabLoadEvent.INSTANCE);
        assertEquals(List.of(), calls);
        assertTrue(bus.handlers.isEmpty());
        bridge.onTabLoad(() -> calls.add("late"), loaded -> {});
        assertTrue(bus.handlers.isEmpty(), "a closed bridge never registers again");
        assertFalse(bridge.setCustomTabName(player, "Knight"));
    }

    @Test
    void registersOnlyOnce() {
        bridge.onTabLoad(() -> {}, loaded -> {});
        bridge.onTabLoad(() -> {}, loaded -> {});
        assertEquals(2, tab.eventBus.handlers.size());
    }

    @Test
    void aRefusedSecondRegistrationLeavesNoHandlerBehind() {
        tab.eventBus.failRegistration = 2;
        bridge.onTabLoad(() -> {}, loaded -> {});
        assertTrue(tab.eventBus.handlers.isEmpty(), "the first handler is removed again");
        assertFalse(bridge.listening());
        assertTrue(warnings.stream().anyMatch(line -> line.contains("registration refused")), warnings.toString());
    }

    @Test
    void tabReloadAndPlayerLoadAskForTheNameAgain() {
        List<String> calls = new ArrayList<>();
        bridge.onTabLoad(() -> calls.add("reload"), loaded -> calls.add("player " + loaded));
        bridge.setCustomTabName(player, "Knight");

        tab.formatManager.names.clear(); // TAB forgets API values when it reloads.
        tab.eventBus.fire(TabLoadEvent.INSTANCE);
        tab.eventBus.fire(PlayerLoadEvent.of(TabPlayer.of(id), false));
        assertEquals(List.of("reload", "player " + id), calls);

        // The reload dropped ownership, so a reset does not clear a name set by someone else.
        tab.formatManager.names.put(id, "Knight");
        bridge.resetCustomTabName(player);
        assertEquals("Knight", tabName());
    }
}
