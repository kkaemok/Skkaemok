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

/** {@code skins.json}: account UUID to stored skin. */
public final class SkinStorage {
    private static final Type MAP_TYPE = new TypeToken<Map<String, SkinData>>() {}.getType();

    private final JsonStoreFile file;

    public SkinStorage(JavaPlugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("Plugin cannot be null");
        }
        this.file = new JsonStoreFile(plugin.getLogger(), plugin.getDataFolder().toPath().resolve("skins.json"));
    }

    /** The stored skins; an empty Optional means the file exists but could not be loaded. */
    public Optional<Map<UUID, SkinData>> load() {
        return file.read(MAP_TYPE, Map.<String, SkinData>of()).map(raw -> {
            Map<UUID, SkinData> result = new HashMap<>();
            int skipped = 0;
            for (Map.Entry<String, SkinData> entry : raw.entrySet()) {
                UUID uuid = StorageValues.uuid(entry.getKey());
                SkinData skin = StorageValues.skin(entry.getValue());
                if (uuid != null && skin != null) result.put(uuid, skin);
                else skipped++;
            }
            file.skipped(skipped);
            return result;
        });
    }

    public void save(Map<UUID, SkinData> data) {
        try {
            saveChecked(data);
        } catch (IOException e) {
            file.logWriteFailure(e);
        }
    }

    public void saveChecked(Map<UUID, SkinData> data) throws IOException {
        Map<String, SkinData> raw = new HashMap<>();
        for (Map.Entry<UUID, SkinData> entry : data.entrySet()) {
            SkinData skin = StorageValues.skin(entry.getValue());
            if (skin != null) raw.put(entry.getKey().toString(), skin);
        }
        file.write(raw, MAP_TYPE);
    }
}
