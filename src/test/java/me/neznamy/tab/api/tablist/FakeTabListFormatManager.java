package me.neznamy.tab.api.tablist;

import me.neznamy.tab.api.TabPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Stores custom names like TAB does; a test can make setName throw, as a failing TAB would. */
public final class FakeTabListFormatManager implements TabListFormatManager {
    public final Map<UUID, String> names = new ConcurrentHashMap<>();
    public volatile RuntimeException failure;
    public int setCalls;
    /**
     * Like TAB's formatPlayerForEveryone, called on the caller's thread right after a change
     * with the custom name now in effect, or null when TAB's own format applies again.
     */
    public volatile BiConsumer<UUID, String> formatted;

    @Override public void setName(TabPlayer player, String customName) {
        setCalls++;
        if (failure != null) throw failure;
        if (customName == null) names.remove(player.getUniqueId());
        else names.put(player.getUniqueId(), customName);
        BiConsumer<UUID, String> listener = formatted;
        if (listener != null) listener.accept(player.getUniqueId(), customName);
    }

    @Override public String getCustomName(TabPlayer player) {
        return names.get(player.getUniqueId());
    }
}
