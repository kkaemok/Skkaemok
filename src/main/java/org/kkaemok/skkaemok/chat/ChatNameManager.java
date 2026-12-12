package org.kkaemok.skkaemok.chat;

import org.bukkit.entity.Player;
import org.kkaemok.skkaemok.name.NameChangeListener;
import org.kkaemok.skkaemok.name.NameChannel;
import org.kkaemok.skkaemok.name.ViewerNameManager;
import org.kkaemok.skkaemok.storage.ChatNameStorage;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ChatNameManager {
    private NameChangeListener changeListener = NameChangeListener.NONE;

    public void setChangeListener(Runnable listener) {
        changeListener = NameChangeListener.of(listener);
    }

    /** Receives the changed target and viewer scope instead of a bare notification. */
    public void setScopedChangeListener(NameChangeListener listener) {
        changeListener = listener == null ? NameChangeListener.NONE : listener;
    }

    private final ConcurrentHashMap<UUID, String> chatNames;
    private final ChatNameStorage storage;
    private final ViewerNameManager viewerNames;

    public ChatNameManager(ChatNameStorage storage) {
        this(storage, null);
    }

    public ChatNameManager(ChatNameStorage storage, ViewerNameManager viewerNames) {
        if (storage == null) {
            throw new IllegalArgumentException("ChatNameStorage cannot be null");
        }
        this.storage = storage;
        this.viewerNames = viewerNames;
        this.chatNames = new ConcurrentHashMap<>(storage.load().orElseGet(Map::of));
    }

    public String getRawChatName(Player player) {
        if (player == null) {
            return null;
        }
        return chatNames.get(player.getUniqueId());
    }

    public String getRawChatName(Player player, Player viewer) {
        return viewerNames == null ? null : viewerNames.getRaw(NameChannel.CHAT, player, viewer);
    }

    public String resolveChatName(Player player, Player viewer) {
        if (player == null) {
            return null;
        }
        String viewerValue = getRawChatName(player, viewer);
        if (viewerValue != null) {
            return viewerValue;
        }
        String global = getRawChatName(player);
        return global != null ? global : player.getName();
    }

    public boolean hasChatName(Player player) {
        return getRawChatName(player) != null;
    }

    public boolean hasChatName(Player player, Player viewer) {
        return viewerNames != null && viewerNames.has(NameChannel.CHAT, player, viewer);
    }

    public boolean hasAnyChatName(Player player) {
        return hasChatName(player)
                || (viewerNames != null && viewerNames.hasAny(NameChannel.CHAT, player));
    }

    public void setChatName(Player player, String chatName) {
        if (player == null || chatName == null) {
            return;
        }
        chatNames.put(player.getUniqueId(), chatName);
        saveNow();
        changeListener.changed(player.getUniqueId(), null);
    }

    public void setChatName(Player player, Player viewer, String chatName) {
        if (viewerNames != null) {
            viewerNames.set(NameChannel.CHAT, player, viewer, chatName);
        }
    }

    public void resetChatName(Player player) {
        if (player == null) {
            return;
        }
        chatNames.remove(player.getUniqueId());
        saveNow();
        changeListener.changed(player.getUniqueId(), null);
    }

    public void resetChatName(Player player, Player viewer) {
        if (viewerNames != null) {
            viewerNames.reset(NameChannel.CHAT, player, viewer);
        }
    }

    public Map<UUID, String> snapshot() {
        return Map.copyOf(chatNames);
    }

    public void reload() {
        // A failed load keeps the values already in use.
        storage.load().ifPresent(loaded -> replace(chatNames, loaded));
        changeListener.changed(null, null);
    }

    public void saveNow() {
        storage.save(chatNames);
    }

    /** Viewers holding their own override for the target. */
    public java.util.Set<UUID> viewers(UUID target) {
        return viewerNames == null ? java.util.Set.of() : viewerNames.viewersWith(NameChannel.CHAT, target);
    }

    public String raw(UUID target, UUID viewer) {
        return viewer == null
                ? chatNames.get(target)
                : viewerNames == null ? null : viewerNames.raw(NameChannel.CHAT, target, viewer);
    }

    public void store(UUID target, UUID viewer, String value) {
        if (viewer != null) {
            if (viewerNames == null)
                throw new IllegalStateException("Viewer name storage is unavailable");
            viewerNames.store(NameChannel.CHAT, target, viewer, value);
            return;
        }
        if (value == null) chatNames.remove(target);
        else chatNames.put(target, value);
        try {
            storage.saveChecked(chatNames);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
        changeListener.changed(target, null);
    }

    private static <V> void replace(Map<UUID, V> live, Map<UUID, V> loaded) {
        live.keySet().retainAll(loaded.keySet());
        live.putAll(loaded);
    }
}
