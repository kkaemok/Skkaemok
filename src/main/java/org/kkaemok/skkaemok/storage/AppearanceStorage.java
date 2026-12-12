package org.kkaemok.skkaemok.storage;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;

import org.kkaemok.skkaemok.appearance.*;
import org.kkaemok.skkaemok.skin.SkinData;
import org.kkaemok.skkaemok.skin.SkinSources;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class AppearanceStorage {
    private static final Type PRESETS = new TypeToken<Map<String, Appearance>>() {}.getType();
    private static final Type RECOVERY =
            new TypeToken<List<TimedOverrides.Recovery>>() {}.getType();
    private final Path folder;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    /** Set while the presets file has failed to load; it is not overwritten until it loads. */
    private volatile IOException presetsFailure;

    public AppearanceStorage(Path folder) {
        this.folder = folder;
    }

    public Map<String, Appearance> presets() throws IOException {
        try {
            Map<String, Appearance> presets = new LinkedHashMap<>();
            read("appearance-presets.json", PRESETS, Map.<String, Appearance>of())
                    .forEach((name, appearance) -> presets.put(name, sanitize(appearance)));
            setPresetsFailure(null);
            return presets;
        } catch (IOException ex) {
            setPresetsFailure(ex);
            throw ex;
        }
    }

    public List<TimedOverrides.Recovery> recovery() throws IOException {
        Path path = folder.resolve("temporary-appearances.json");
        try {
            List<TimedOverrides.Recovery> recovery = new ArrayList<>();
            for (TimedOverrides.Recovery entry : read("temporary-appearances.json", RECOVERY, List.<TimedOverrides.Recovery>of()))
                recovery.add(entry == null ? null
                        : new TimedOverrides.Recovery(entry.scope(), sanitize(entry.base()), entry.fields()));
            JsonStoreFile.markFailed(path, null);
            return recovery;
        } catch (IOException ex) {
            JsonStoreFile.markFailed(path, ex.getMessage());
            throw ex;
        }
    }

    /** Marks loaded presets as invalid: the file is kept as it is until it loads again. */
    public void rejectPresets(IOException cause) {
        setPresetsFailure(cause);
    }

    private void setPresetsFailure(IOException cause) {
        presetsFailure = cause;
        JsonStoreFile.markFailed(folder.resolve("appearance-presets.json"), cause == null ? null : cause.getMessage());
    }

    /** Skins saved by older versions can record a URL source with a private query. */
    private static Appearance sanitize(Appearance appearance) {
        if (appearance == null || appearance.skin() == null) return appearance;
        SkinData skin = appearance.skin();
        String source = SkinSources.redactText(skin.getSource());
        if (Objects.equals(source, skin.getSource())) return appearance;
        return new Appearance(appearance.nametag(), appearance.chat(), appearance.tablist(),
                new SkinData(skin.getValue(), skin.getSignature(), source, skin.getUpdatedAt()));
    }

    public void savePresets(Map<String, Appearance> presets) throws IOException {
        IOException failure = presetsFailure;
        if (failure != null)
            throw new IOException(
                    "Not saving appearance-presets.json because it failed to load. Fix or restore"
                            + " the file, then run /skkaemok reload.",
                    failure);
        AtomicJsonFile.write(
                folder.resolve("appearance-presets.json"), gson.toJson(presets, PRESETS));
    }

    public void saveRecovery(List<TimedOverrides.Recovery> recovery) throws IOException {
        AtomicJsonFile.write(
                folder.resolve("temporary-appearances.json"), gson.toJson(recovery, RECOVERY));
    }

    private <T> T read(String file, Type type, T empty) throws IOException {
        Path path = folder.resolve(file);
        if (!Files.exists(path)) return empty;
        try {
            // A blank or null document is a failed load, never an empty store.
            T result = gson.fromJson(Files.readString(path, StandardCharsets.UTF_8), type);
            if (result == null) throw new IOException("Empty appearance storage: " + file);
            return result;
        } catch (RuntimeException ex) {
            throw new IOException("Invalid appearance storage: " + file, ex);
        }
    }
}
