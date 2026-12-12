package org.kkaemok.skkaemok.storage;

import com.google.gson.reflect.TypeToken;

import org.bukkit.plugin.java.JavaPlugin;
import org.kkaemok.skkaemok.name.NameChannel;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@code viewer-names.json}: channel to target UUID to viewer UUID to value. */
public final class ViewerNameStorage {
    private static final Type FILE_TYPE =
            new TypeToken<Map<String, Map<String, Map<String, String>>>>() {}.getType();

    private final JsonStoreFile file;

    public ViewerNameStorage(JavaPlugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("Plugin cannot be null");
        }
        this.file = new JsonStoreFile(plugin.getLogger(), plugin.getDataFolder().toPath().resolve("viewer-names.json"));
    }

    /** The stored names; an empty Optional means the file exists but could not be loaded. */
    public Optional<Map<NameChannel, Map<UUID, Map<UUID, String>>>> load() {
        return file.read(FILE_TYPE, Map.<String, Map<String, Map<String, String>>>of()).map(raw -> {
            Map<NameChannel, Map<UUID, Map<UUID, String>>> result = emptyData();
            int skipped = 0;
            for (var channelEntry : raw.entrySet()) {
                NameChannel channel = NameChannel.fromStorageKey(channelEntry.getKey());
                if (channel == null || channelEntry.getValue() == null) {
                    skipped++;
                    continue;
                }
                Map<UUID, Map<UUID, String>> targets = result.get(channel);
                for (var targetEntry : channelEntry.getValue().entrySet()) {
                    UUID targetId = StorageValues.uuid(targetEntry.getKey());
                    if (targetId == null || targetEntry.getValue() == null) {
                        skipped++;
                        continue;
                    }
                    Map<UUID, String> viewers = new HashMap<>();
                    for (var viewerEntry : targetEntry.getValue().entrySet()) {
                        UUID viewerId = StorageValues.uuid(viewerEntry.getKey());
                        String value = StorageValues.text(viewerEntry.getValue());
                        if (viewerId != null && value != null) viewers.put(viewerId, value);
                        else skipped++;
                    }
                    if (!viewers.isEmpty()) targets.put(targetId, viewers);
                }
            }
            file.skipped(skipped);
            return result;
        });
    }

    public void save(Map<NameChannel, ? extends Map<UUID, ? extends Map<UUID, String>>> data) {
        try {
            saveChecked(data);
        } catch (IOException e) {
            file.logWriteFailure(e);
        }
    }

    public void saveChecked(Map<NameChannel, ? extends Map<UUID, ? extends Map<UUID, String>>> data)
            throws IOException {
        Map<String, Map<String, Map<String, String>>> raw = new HashMap<>();
        for (NameChannel channel : NameChannel.values()) {
            Map<String, Map<String, String>> targets = new HashMap<>();
            Map<UUID, ? extends Map<UUID, String>> channelData = data.get(channel);
            if (channelData != null) {
                for (var targetEntry : channelData.entrySet()) {
                    Map<String, String> viewers = new HashMap<>();
                    for (var viewerEntry : targetEntry.getValue().entrySet()) {
                        String value = StorageValues.text(viewerEntry.getValue());
                        if (value != null) viewers.put(viewerEntry.getKey().toString(), value);
                    }
                    if (!viewers.isEmpty()) targets.put(targetEntry.getKey().toString(), viewers);
                }
            }
            raw.put(channel.storageKey(), targets);
        }
        file.write(raw, FILE_TYPE);
    }

    private static Map<NameChannel, Map<UUID, Map<UUID, String>>> emptyData() {
        Map<NameChannel, Map<UUID, Map<UUID, String>>> result = new EnumMap<>(NameChannel.class);
        for (NameChannel channel : NameChannel.values()) {
            result.put(channel, new HashMap<>());
        }
        return result;
    }
}
