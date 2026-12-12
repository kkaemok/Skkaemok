package me.neznamy.tab.api;

import java.util.UUID;

public final class TabPlayer {
    private final UUID id;
    public TabPlayer(UUID id) { this.id = id; }
    public UUID getUniqueId() { return id; }
}
