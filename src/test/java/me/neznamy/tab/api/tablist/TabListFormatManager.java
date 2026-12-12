package me.neznamy.tab.api.tablist;

import me.neznamy.tab.api.TabPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TabListFormatManager {
    public final Map<UUID, String> names = new ConcurrentHashMap<>();
    public void setName(TabPlayer player, String name) {
        if (name == null) names.remove(player.getUniqueId());
        else names.put(player.getUniqueId(), name);
    }
    public String getCustomName(TabPlayer player) { return names.get(player.getUniqueId()); }
}
