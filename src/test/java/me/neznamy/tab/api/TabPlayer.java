package me.neznamy.tab.api;

import java.util.UUID;

/** TAB 6's player interface, reduced to what Skkaemok reads. */
public interface TabPlayer {
    UUID getUniqueId();

    static TabPlayer of(UUID id) {
        return () -> id;
    }
}
