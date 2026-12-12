package org.kkaemok.skkaemok.storage;

import org.bukkit.plugin.java.JavaPlugin;

/** {@code chat-names.json}: account UUID to stored value. */
public final class ChatNameStorage extends UuidStringStorage {
    public ChatNameStorage(JavaPlugin plugin) {
        super(plugin, "chat-names.json");
    }
}
