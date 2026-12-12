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
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TabCustomNameBridgeTest {
    private final TabAPI tab = TabAPI.getInstance();
    private final YamlConfiguration config = new YamlConfiguration();
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final Player player = mock(Player.class);
    private final UUID id = UUID.randomUUID();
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
        when(plugin.getLogger()).thenReturn(Logger.getLogger("TabCustomNameBridgeTest"));
        when(plugin.isEnabled()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(id);
        tab.players.put(id, new TabPlayer(id));
        bridge = new TabCustomNameBridge(plugin, new TabIntegration(plugin));
    }

    @AfterEach
    void close() {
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
    void closeReleasesEveryNameAndStopsListening() {
        bridge.onTabLoad(() -> {}, loaded -> {});
        bridge.setCustomTabName(player, "Knight");
        bridge.close();
        assertNull(tabName());
        assertTrue(tab.eventBus.handlers.isEmpty());
    }

    @Test
    void tabReloadAndPlayerLoadAskForTheNameAgain() {
        List<String> calls = new ArrayList<>();
        bridge.onTabLoad(() -> calls.add("reload"), loaded -> calls.add("player " + loaded));
        bridge.setCustomTabName(player, "Knight");

        tab.formatManager.names.clear(); // TAB forgets API values when it reloads.
        tab.eventBus.fire(new TabLoadEvent());
        tab.eventBus.fire(new PlayerLoadEvent(new TabPlayer(id)));
        assertEquals(List.of("reload", "player " + id), calls);

        // The reload dropped ownership, so a reset does not clear a name set by someone else.
        tab.formatManager.names.put(id, "Knight");
        bridge.resetCustomTabName(player);
        assertEquals("Knight", tabName());
    }
}
