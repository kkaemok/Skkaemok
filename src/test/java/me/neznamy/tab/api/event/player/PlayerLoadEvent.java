package me.neznamy.tab.api.event.player;

import me.neznamy.tab.api.TabPlayer;
import me.neznamy.tab.api.event.TabEvent;

public interface PlayerLoadEvent extends TabEvent {
    TabPlayer getPlayer();

    boolean isJoin();

    static PlayerLoadEvent of(TabPlayer player, boolean join) {
        return new PlayerLoadEvent() {
            @Override public TabPlayer getPlayer() { return player; }
            @Override public boolean isJoin() { return join; }
        };
    }
}
