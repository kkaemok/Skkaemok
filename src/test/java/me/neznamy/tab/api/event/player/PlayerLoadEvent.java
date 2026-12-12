package me.neznamy.tab.api.event.player;

import me.neznamy.tab.api.TabPlayer;

public final class PlayerLoadEvent {
    private final TabPlayer player;
    public PlayerLoadEvent(TabPlayer player) { this.player = player; }
    public TabPlayer getPlayer() { return player; }
}
