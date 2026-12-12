package org.kkaemok.skkaemok.storage;

import com.google.gson.reflect.TypeToken;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** A JSON file mapping player UUIDs to one text value each. */
public abstract class UuidStringStorage {
    private static final Type MAP_TYPE = new TypeToken<Map<String, String>>() {}.getType();

    private final JsonStoreFile file;

    UuidStringStorage(JavaPlugin plugin, String fileName) {
        if (plugin == null) {
            throw new IllegalArgumentException("Plugin cannot be null");
        }
        this.file = new JsonStoreFile(plugin.getLogger(), plugin.getDataFolder().toPath().resolve(fileName));
    }

    /**
     * The stored values; empty when the file is missing. An empty Optional means the file exists
     * but could not be loaded: keep the current values, and the file is not written until it loads.
     */
    public Optional<Map<UUID, String>> load() {
        return file.read(MAP_TYPE, Map.<String, String>of()).map(raw -> {
            Map<UUID, String> result = new HashMap<>();
            int skipped = 0;
            for (Map.Entry<String, String> entry : raw.entrySet()) {
                UUID uuid = StorageValues.uuid(entry.getKey());
                String value = StorageValues.text(entry.getValue());
                if (uuid != null && value != null) result.put(uuid, value);
                else skipped++;
            }
            file.skipped(skipped);
            return result;
        });
    }

    public void save(Map<UUID, String> data) {
        try {
            saveChecked(data);
        } catch (IOException e) {
            file.logWriteFailure(e);
        }
    }

    public void saveChecked(Map<UUID, String> data) throws IOException {
        Map<String, String> raw = new HashMap<>();
        for (Map.Entry<UUID, String> entry : data.entrySet()) {
            String value = StorageValues.text(entry.getValue());
            if (value != null) raw.put(entry.getKey().toString(), value);
        }
        file.write(raw, MAP_TYPE);
    }
}
