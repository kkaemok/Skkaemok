package me.neznamy.tab.api.event.plugin;

import me.neznamy.tab.api.event.TabEvent;

public interface TabLoadEvent extends TabEvent {
    TabLoadEvent INSTANCE = new TabLoadEvent() {};
}
