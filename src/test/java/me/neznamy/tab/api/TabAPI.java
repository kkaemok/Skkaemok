package me.neznamy.tab.api;

import me.neznamy.tab.api.event.EventBus;
import me.neznamy.tab.api.tablist.TabListFormatManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Test double of the TAB API surface Skkaemok calls by reflection. */
public final class TabAPI {
    private static final TabAPI INSTANCE = new TabAPI();
    public final Map<UUID, TabPlayer> players = new ConcurrentHashMap<>();
    public TabListFormatManager formatManager = new TabListFormatManager();
    public final EventBus eventBus = new EventBus();

    public static TabAPI getInstance() { return INSTANCE; }
    public TabPlayer getPlayer(UUID id) { return players.get(id); }
    public TabListFormatManager getTabListFormatManager() { return formatManager; }
    public EventBus getEventBus() { return eventBus; }

    public void reset() {
        players.clear();
        formatManager = new TabListFormatManager();
        eventBus.handlers.clear();
    }
}
