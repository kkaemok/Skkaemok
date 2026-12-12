package org.kkaemok.skkaemok.storage;

import com.google.gson.reflect.TypeToken;

import org.bukkit.plugin.java.JavaPlugin;
import org.kkaemok.skkaemok.skin.SkinData;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@code viewer-skins.json}: target UUID to viewer UUID to skin. */
public final class ViewerSkinStorage {
    private static final Type FILE_TYPE =
            new TypeToken<Map<String, Map<String, SkinData>>>() {}.getType();

    private final JsonStoreFile file;

    public ViewerSkinStorage(JavaPlugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("Plugin cannot be null");
        }
        this.file = new JsonStoreFile(plugin.getLogger(), plugin.getDataFolder().toPath().resolve("viewer-skins.json"));
    }

    /** The stored skins; an empty Optional means the file exists but could not be loaded. */
    public Optional<Map<UUID, Map<UUID, SkinData>>> load() {
        return file.read(FILE_TYPE, Map.<String, Map<String, SkinData>>of()).map(raw -> {
            Map<UUID, Map<UUID, SkinData>> result = new HashMap<>();
            int skipped = 0;
            for (var targetEntry : raw.entrySet()) {
                UUID targetId = StorageValues.uuid(targetEntry.getKey());
                if (targetId == null || targetEntry.getValue() == null) {
                    skipped++;
                    continue;
                }
                Map<UUID, SkinData> viewers = new HashMap<>();
                for (var viewerEntry : targetEntry.getValue().entrySet()) {
                    UUID viewerId = StorageValues.uuid(viewerEntry.getKey());
                    SkinData skin = StorageValues.skin(viewerEntry.getValue());
                    if (viewerId != null && skin != null) viewers.put(viewerId, skin);
                    else skipped++;
                }
                if (!viewers.isEmpty()) result.put(targetId, viewers);
            }
            file.skipped(skipped);
            return result;
        });
    }

    public void save(Map<UUID, ? extends Map<UUID, SkinData>> data) {
        try {
            saveChecked(data);
        } catch (IOException e) {
            file.logWriteFailure(e);
        }
    }

    public void saveChecked(Map<UUID, ? extends Map<UUID, SkinData>> data) throws IOException {
        Map<String, Map<String, SkinData>> raw = new HashMap<>();
        for (var targetEntry : data.entrySet()) {
            Map<String, SkinData> viewers = new HashMap<>();
            for (var viewerEntry : targetEntry.getValue().entrySet()) {
                SkinData skin = StorageValues.skin(viewerEntry.getValue());
                if (skin != null) viewers.put(viewerEntry.getKey().toString(), skin);
            }
            if (!viewers.isEmpty()) raw.put(targetEntry.getKey().toString(), viewers);
        }
        file.write(raw, FILE_TYPE);
    }
}
