package org.kkaemok.skkaemok.storage;

import org.bukkit.plugin.java.JavaPlugin;

/** {@code tablist-names.json}: account UUID to stored value. */
public final class TablistNameStorage extends UuidStringStorage {
    public TablistNameStorage(JavaPlugin plugin) {
        super(plugin, "tablist-names.json");
    }
}
