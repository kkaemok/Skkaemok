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
    /** Every shape of an existing file that must not load as an empty store. */
    private static final java.util.List<String> INVALID = java.util.List.of(MALFORMED, "", "  \n\t ", "null", " null\n");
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
        for (String invalid : INVALID) {
            Files.deleteIfExists(folder.resolve(store.file()));
            check(store, invalid);
        }
    }

    private void check(Store store, String invalid) throws IOException {
        Path file = folder.resolve(store.file());

        // A failed startup load: nothing is written by changes, saves, reloads or shutdown.
        Files.writeString(file, invalid, StandardCharsets.UTF_8);
        store.start();
        assertNull(store.value());
        UncheckedIOException refused = assertThrows(UncheckedIOException.class, () -> store.change("Changed"));
        assertTrue(refused.getCause().getMessage().contains(store.file()), refused.getCause().getMessage());
        store.save();
        store.reload();
        store.save();
        assertEquals(invalid, Files.readString(file), "the unloadable file must keep its bytes");
        assertEquals(java.util.List.of(store.file()), StorageStatus.failedFiles(folder));

        // After the file is fixed, a reload loads it and saves work again.
        Files.writeString(file, store.validJson(), StandardCharsets.UTF_8);
        store.reload();
        assertEquals("Knight", store.value());
        store.change("Squire");
        assertEquals("Squire", store.value());
        assertTrue(Files.readString(file).contains("Squire"));
        assertEquals(java.util.List.of(), StorageStatus.failedFiles(folder));

        // A failed reload keeps the values in use and the file's bytes, through a refused change
        // and a shutdown save, until the file is restored.
        Files.writeString(file, invalid, StandardCharsets.UTF_8);
        store.reload();
        assertEquals("Squire", store.value());
        assertThrows(UncheckedIOException.class, () -> store.change("Lost"));
        store.save();
        assertEquals(invalid, Files.readString(file));
        assertEquals(java.util.List.of(store.file()), StorageStatus.failedFiles(folder));
        store.start(); // a restart reads the same file
        assertNull(store.value());
        store.save();
        assertEquals(invalid, Files.readString(file));
        Files.writeString(file, store.validJson(), StandardCharsets.UTF_8);
        store.reload();
        assertEquals("Knight", store.value());
        assertEquals(java.util.List.of(), StorageStatus.failedFiles(folder));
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
    void aMissingFileAndAnEmptyDocumentLoadAsEmpty() throws IOException {
        NameStorage storage = new NameStorage(plugin);
        assertEquals(Map.of(), storage.load().orElseThrow());
        Files.writeString(folder.resolve("nicknames.json"), " {}\n");
        assertEquals(Map.of(), storage.load().orElseThrow());
        storage.save(Map.of(TARGET, "Knight"));
        assertEquals(Map.of(TARGET, "Knight"), storage.load().orElseThrow());
        // Clearing every value writes {}, which loads again as an empty store.
        storage.save(Map.of());
        assertEquals("{}", Files.readString(folder.resolve("nicknames.json")).strip());
        assertEquals(Map.of(), storage.load().orElseThrow());
    }

    @Test
    void blankAndNullFilesAreFailedLoads() throws IOException {
        for (String invalid : java.util.List.of("", "   ", "\n\n", "null", "  null  ")) {
            Files.writeString(folder.resolve("nicknames.json"), invalid);
            assertTrue(new NameStorage(plugin).load().isEmpty(), "'" + invalid + "' must not load");
            assertTrue(new ViewerNameStorage(plugin).load().isPresent(), "other files are unaffected");
        }
    }

    /** The reported case: valid data, the file blanked by hand, reload, then a save. */
    @Test
    void blankingALoadedFileKeepsItsValues() throws IOException {
        Path file = folder.resolve("nicknames.json");
        Files.writeString(file, "{\"" + TARGET + "\": \"Knight\"}");
        NameManager manager = new NameManager(new NameStorage(plugin));
        assertEquals("Knight", manager.raw(TARGET, null));
        Files.writeString(file, "   \n");
        manager.reload();
        assertEquals("Knight", manager.raw(TARGET, null));
        manager.saveNow();
        assertEquals("   \n", Files.readString(file), "the file must not become {}");
    }

    @Test
    void skippedEntriesKeepABackupOfTheOriginalFile() throws IOException {
        Path file = folder.resolve("nicknames.json");
        String original = "{\"" + TARGET + "\": \"Knight\", \"not-a-uuid\": \"Squire\", \"" + VIEWER + "\": \" \"}";
        Files.writeString(file, original);
        NameStorage storage = new NameStorage(plugin);
        assertEquals(Map.of(TARGET, "Knight"), storage.load().orElseThrow());
        storage.load().orElseThrow(); // the same contents are backed up once
        java.util.List<Path> backups;
        try (var files = Files.list(folder)) {
            backups = files.filter(path -> path.getFileName().toString().startsWith("nicknames.json.skipped-")).toList();
        }
        assertEquals(1, backups.size(), backups.toString());
        assertEquals(original, Files.readString(backups.getFirst()));
        storage.save(Map.of(TARGET, "Knight"));
        assertFalse(Files.readString(file).contains("Squire"));
        assertEquals(original, Files.readString(backups.getFirst()), "the backup is never overwritten");
    }

    @Test
    void blankPresetAndRecoveryFilesAreFailedLoads() throws IOException {
        AppearanceStorage storage = new AppearanceStorage(folder);
        for (String invalid : java.util.List.of("", "  ", "null")) {
            Files.writeString(folder.resolve("appearance-presets.json"), invalid);
            assertThrows(IOException.class, storage::presets);
            assertThrows(IOException.class, () -> storage.savePresets(Map.of()));
            assertEquals(invalid, Files.readString(folder.resolve("appearance-presets.json")));
            assertTrue(StorageStatus.failedFiles(folder).contains("appearance-presets.json"));
            Files.writeString(folder.resolve("temporary-appearances.json"), invalid);
            assertThrows(IOException.class, storage::recovery);
            assertTrue(StorageStatus.failedFiles(folder).contains("temporary-appearances.json"));
        }
        Files.writeString(folder.resolve("appearance-presets.json"), "{}");
        Files.writeString(folder.resolve("temporary-appearances.json"), "[]");
        assertEquals(Map.of(), storage.presets());
        assertEquals(java.util.List.of(), storage.recovery());
        assertEquals(java.util.List.of(), StorageStatus.failedFiles(folder));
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
