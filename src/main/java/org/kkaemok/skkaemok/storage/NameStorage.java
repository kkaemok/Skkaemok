package org.kkaemok.skkaemok.storage;

import org.bukkit.plugin.java.JavaPlugin;

/** {@code nicknames.json}: account UUID to stored value. */
public final class NameStorage extends UuidStringStorage {
    public NameStorage(JavaPlugin plugin) {
        super(plugin, "nicknames.json");
    }
}
