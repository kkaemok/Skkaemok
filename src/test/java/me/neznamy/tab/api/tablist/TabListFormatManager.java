package me.neznamy.tab.api.tablist;

import me.neznamy.tab.api.TabPlayer;

/** TAB 6's tab-list format manager interface, reduced to the custom-name methods. */
public interface TabListFormatManager {
    void setName(TabPlayer player, String customName);

    String getCustomName(TabPlayer player);
}
