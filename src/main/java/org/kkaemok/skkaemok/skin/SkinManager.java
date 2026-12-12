package org.kkaemok.skkaemok.skin;

import org.bukkit.entity.Player;
import org.kkaemok.skkaemok.storage.SkinStorage;
import org.kkaemok.skkaemok.storage.ViewerSkinStorage;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SkinManager {
    private final ConcurrentHashMap<UUID, SkinData> skins;
    private final ConcurrentHashMap<UUID, ConcurrentHashMap<UUID, SkinData>> viewerSkins;
    private final SkinStorage storage;
    private final ViewerSkinStorage viewerStorage;

    public SkinManager(SkinStorage storage) {
        this(storage, null);
    }

    public SkinManager(SkinStorage storage, ViewerSkinStorage viewerStorage) {
        if (storage == null) {
            throw new IllegalArgumentException("SkinStorage cannot be null");
        }
        this.storage = storage;
        this.viewerStorage = viewerStorage;
        this.skins = new ConcurrentHashMap<>(storage.load().orElseGet(Map::of));
        this.viewerSkins = new ConcurrentHashMap<>();
        loadViewerSkins();
    }

    public SkinData getRawSkin(Player player) {
        if (player == null) {
            return null;
        }
        return skins.get(player.getUniqueId());
    }

    public SkinData getRawSkin(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return skins.get(uuid);
    }

    public SkinData getRawSkin(Player target, Player viewer) {
        if (target == null || viewer == null) {
            return null;
        }
        Map<UUID, SkinData> viewers = viewerSkins.get(target.getUniqueId());
        return viewers == null ? null : viewers.get(viewer.getUniqueId());
    }

    public SkinData resolveSkin(Player target, Player viewer) {
        SkinData viewerSkin = getRawSkin(target, viewer);
        return viewerSkin != null ? viewerSkin : getRawSkin(target);
    }

    public boolean hasCustomSkin(Player player) {
        return getRawSkin(player) != null;
    }

    public boolean hasCustomSkin(Player target, Player viewer) {
        return getRawSkin(target, viewer) != null;
    }

    public boolean hasAnyCustomSkin(Player target) {
        if (hasCustomSkin(target)) {
            return true;
        }
        Map<UUID, SkinData> viewers = target == null ? null : viewerSkins.get(target.getUniqueId());
        return viewers != null && !viewers.isEmpty();
    }

    public void setSkin(Player player, SkinData skinData) {
        if (player == null || skinData == null || !skinData.isValid()) {
            return;
        }
        skins.put(player.getUniqueId(), skinData);
        storage.save(skins);
    }

    public void setSkin(UUID uuid, SkinData skinData) {
        if (uuid == null || skinData == null || !skinData.isValid()) {
            return;
        }
        skins.put(uuid, skinData);
        storage.save(skins);
    }

    public void setSkin(Player target, Player viewer, SkinData skinData) {
        if (target == null || viewer == null || skinData == null || !skinData.isValid()) {
            return;
        }
        viewerSkins
                .computeIfAbsent(target.getUniqueId(), ignored -> new ConcurrentHashMap<>())
                .put(viewer.getUniqueId(), skinData);
        saveViewerSkins();
    }

    public void resetSkin(Player player) {
        if (player == null) {
            return;
        }
        if (skins.remove(player.getUniqueId()) == null) return;
        storage.save(skins);
    }

    public void resetSkin(UUID uuid) {
        if (uuid == null) {
            return;
        }
        if (skins.remove(uuid) == null) return;
        storage.save(skins);
    }

    public void resetSkin(Player target, Player viewer) {
        if (target == null || viewer == null) {
            return;
        }
        ConcurrentHashMap<UUID, SkinData> viewers = viewerSkins.get(target.getUniqueId());
        if (viewers == null) {
            return;
        }
        if (viewers.remove(viewer.getUniqueId()) == null) return;
        if (viewers.isEmpty()) {
            viewerSkins.remove(target.getUniqueId(), viewers);
        }
        saveViewerSkins();
    }

    public Map<UUID, SkinData> snapshot() {
        return Map.copyOf(skins);
    }

    public void reload() {
        // A failed load keeps the skins already in use.
        storage.load().ifPresent(loaded -> {
            skins.keySet().retainAll(loaded.keySet());
            skins.putAll(loaded);
        });
        loadViewerSkins();
    }

    public void saveNow() {
        storage.save(skins);
        saveViewerSkins();
    }

    private void loadViewerSkins() {
        if (viewerStorage == null) {
            return;
        }
        viewerStorage.load().ifPresent(loaded -> {
            viewerSkins.keySet().retainAll(loaded.keySet());
            loaded.forEach((target, viewers) -> viewerSkins.put(target, new ConcurrentHashMap<>(viewers)));
        });
    }

    private void saveViewerSkins() {
        if (viewerStorage != null) {
            viewerStorage.save(viewerSkins);
        }
    }

    /** Viewers holding their own skin override for the target. */
    public java.util.Set<UUID> viewers(UUID target) {
        var entries = viewerSkins.get(target);
        return entries == null ? java.util.Set.of() : java.util.Set.copyOf(entries.keySet());
    }

    public SkinData raw(UUID target, UUID viewer) {
        if (viewer == null) return skins.get(target);
        var entries = viewerSkins.get(target);
        return entries == null ? null : entries.get(viewer);
    }

    public void store(UUID target, UUID viewer, SkinData skin) {
        try {
            if (skin != null && !skin.isValid())
                throw new IllegalArgumentException("Invalid skin texture");
            if (viewer == null) {
                if (skin == null) skins.remove(target);
                else skins.put(target, skin);
                storage.saveChecked(skins);
            } else {
                if (skin == null) {
                    var entries = viewerSkins.get(target);
                    if (entries != null) {
                        entries.remove(viewer);
                        if (entries.isEmpty()) viewerSkins.remove(target, entries);
                    }
                } else
                    viewerSkins
                            .computeIfAbsent(target, ignored -> new ConcurrentHashMap<>())
                            .put(viewer, skin);
                if (viewerStorage != null) viewerStorage.saveChecked(viewerSkins);
            }
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }
}
