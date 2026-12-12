package org.kkaemok.skkaemok.storage;

import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kkaemok.skkaemok.appearance.Appearance;
import org.kkaemok.skkaemok.chat.ChatNameManager;
import org.kkaemok.skkaemok.name.NameChannel;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.name.ViewerNameManager;
import org.kkaemok.skkaemok.skin.SkinData;
import org.kkaemok.skkaemok.skin.SkinManager;
import org.kkaemok.skkaemok.tablist.TablistNameManager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A data file that exists but cannot be loaded keeps its exact bytes through startup, saves,
 * reloads and shutdown, and the values already in use survive a failed reload.
 */
class FailedLoadTest {
    private static final String MALFORMED = "{\"not closed\": ";
    private static final UUID TARGET = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final SkinData SKIN = new SkinData("texture", "signature", "test", 1L);

    @TempDir Path folder;
    private JavaPlugin plugin;

    @BeforeEach
    void plugin() {
        plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(folder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("FailedLoadTest"));
    }

    /** One store driven through its manager: start, change, save, reload, shut down. */
    private interface Store {
        String file();
        String validJson();
        /** Builds the manager, which loads the file. */
        void start();
        void change(String value);
        String value();
        void save();
        void reload();
    }

    @Test
    void nicknames() throws IOException {
        check(new Store() {
            NameManager manager;
            public String file() { return "nicknames.json"; }
            public String validJson() { return "{\"" + TARGET + "\": \"Knight\"}"; }
            public void start() { manager = new NameManager(new NameStorage(plugin)); }
            public void change(String value) { manager.store(TARGET, null, value); }
            public String value() { return manager.raw(TARGET, null); }
            public void save() { manager.saveNow(); }
            public void reload() { manager.reload(); }
        });
    }

    @Test
    void chatNames() throws IOException {
        check(new Store() {
            ChatNameManager manager;
            public String file() { return "chat-names.json"; }
            public String validJson() { return "{\"" + TARGET + "\": \"Knight\"}"; }
            public void start() { manager = new ChatNameManager(new ChatNameStorage(plugin)); }
            public void change(String value) { manager.store(TARGET, null, value); }
            public String value() { return manager.raw(TARGET, null); }
            public void save() { manager.saveNow(); }
            public void reload() { manager.reload(); }
        });
    }

    @Test
    void tablistNames() throws IOException {
        check(new Store() {
            TablistNameManager manager;
            public String file() { return "tablist-names.json"; }
            public String validJson() { return "{\"" + TARGET + "\": \"Knight\"}"; }
            public void start() { manager = new TablistNameManager(new TablistNameStorage(plugin)); }
            public void change(String value) { manager.store(TARGET, null, value); }
            public String value() { return manager.raw(TARGET, null); }
            public void save() { manager.saveNow(); }
            public void reload() { manager.reload(); }
        });
    }

    @Test
    void viewerNames() throws IOException {
        check(new Store() {
            ViewerNameManager manager;
            public String file() { return "viewer-names.json"; }
            public String validJson() {
                return "{\"nametag\": {\"" + TARGET + "\": {\"" + VIEWER + "\": \"Knight\"}}}";
            }
            public void start() { manager = new ViewerNameManager(new ViewerNameStorage(plugin)); }
            public void change(String value) { manager.store(NameChannel.NAMETAG, TARGET, VIEWER, value); }
            public String value() { return manager.raw(NameChannel.NAMETAG, TARGET, VIEWER); }
            public void save() { manager.saveNow(); }
            public void reload() { manager.reload(); }
        });
    }

    @Test
    void skins() throws IOException {
        check(new Store() {
            SkinManager manager;
            public String file() { return "skins.json"; }
            public String validJson() {
                return "{\"" + TARGET + "\": {\"value\": \"Knight\", \"signature\": \"s\"}}";
            }
            public void start() { manager = new SkinManager(new SkinStorage(plugin), new ViewerSkinStorage(plugin)); }
            public void change(String value) {
                manager.store(TARGET, null, value == null ? null : new SkinData(value, "s", null, 0L));
            }
            public String value() {
                SkinData skin = manager.raw(TARGET, null);
                return skin == null ? null : skin.getValue();
            }
            public void save() { manager.saveNow(); }
            public void reload() { manager.reload(); }
        });
    }

    @Test
    void viewerSkins() throws IOException {
        check(new Store() {
            SkinManager manager;
            public String file() { return "viewer-skins.json"; }
            public String validJson() {
                return "{\"" + TARGET + "\": {\"" + VIEWER + "\": {\"value\": \"Knight\", \"signature\": \"s\"}}}";
            }
            public void start() { manager = new SkinManager(new SkinStorage(plugin), new ViewerSkinStorage(plugin)); }
            public void change(String value) {
                manager.store(TARGET, VIEWER, value == null ? null : new SkinData(value, "s", null, 0L));
            }
            public String value() {
                SkinData skin = manager.raw(TARGET, VIEWER);
                return skin == null ? null : skin.getValue();
            }
            public void save() { manager.saveNow(); }
            public void reload() { manager.reload(); }
        });
    }

    private void check(Store store) throws IOException {
        Path file = folder.resolve(store.file());

        // A failed startup load: nothing is written by changes, saves, reloads or shutdown.
        Files.writeString(file, MALFORMED, StandardCharsets.UTF_8);
        store.start();
        assertNull(store.value());
        UncheckedIOException refused = assertThrows(UncheckedIOException.class, () -> store.change("Changed"));
        assertTrue(refused.getCause().getMessage().contains(store.file()), refused.getCause().getMessage());
        store.save();
        store.reload();
        store.save();
        assertEquals(MALFORMED, Files.readString(file), "the malformed file must keep its bytes");

        // After the file is fixed, a reload loads it and saves work again.
        Files.writeString(file, store.validJson(), StandardCharsets.UTF_8);
        store.reload();
        assertEquals("Knight", store.value());
        store.change("Squire");
        assertEquals("Squire", store.value());
        assertTrue(Files.readString(file).contains("Squire"));

        // A failed reload keeps the values in use and the file's bytes.
        Files.writeString(file, MALFORMED, StandardCharsets.UTF_8);
        store.reload();
        assertEquals("Squire", store.value());
        store.save();
        assertEquals(MALFORMED, Files.readString(file));
    }

    @Test
    void wrongJsonShapeIsAFailedLoad() throws IOException {
        Path file = folder.resolve("nicknames.json");
        Files.writeString(file, "[1, 2, 3]");
        NameStorage storage = new NameStorage(plugin);
        assertTrue(storage.load().isEmpty());
        storage.save(Map.of(TARGET, "Knight"));
        assertEquals("[1, 2, 3]", Files.readString(file));
    }

    @Test
    void missingAndBlankFilesLoadAsEmpty() throws IOException {
        NameStorage storage = new NameStorage(plugin);
        assertEquals(Map.of(), storage.load().orElseThrow());
        Files.writeString(folder.resolve("nicknames.json"), "  \n");
        assertEquals(Map.of(), storage.load().orElseThrow());
        storage.save(Map.of(TARGET, "Knight"));
        assertEquals(Map.of(TARGET, "Knight"), storage.load().orElseThrow());
    }

    @Test
    void presetsThatFailToLoadAreNotOverwritten() throws IOException {
        AppearanceStorage storage = new AppearanceStorage(folder);
        Path file = folder.resolve("appearance-presets.json");
        Files.writeString(file, MALFORMED);
        assertThrows(IOException.class, storage::presets);
        assertThrows(IOException.class, () -> storage.savePresets(Map.of("knight", Appearance.EMPTY)));
        assertEquals(MALFORMED, Files.readString(file));

        Files.writeString(file, "{}");
        assertEquals(Map.of(), storage.presets());
        storage.savePresets(Map.of("knight", Appearance.EMPTY));
        assertTrue(Files.readString(file).contains("knight"));
    }
}
