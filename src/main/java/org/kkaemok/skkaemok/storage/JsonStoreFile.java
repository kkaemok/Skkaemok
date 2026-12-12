package org.kkaemok.skkaemok.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One JSON data file. A missing file reads as empty, and so does a valid empty document such as
 * {@code {}}. A file that exists but cannot be read, is blank, holds only {@code null} or cannot
 * be parsed is a failed load: the caller keeps the data it already has, and the file is not
 * written again until it loads successfully, so its contents stay on disk for recovery.
 */
final class JsonStoreFile {
    /** Files that failed to load, by absolute path, with the reason. */
    private static final Map<Path, String> FAILURES = new ConcurrentHashMap<>();
    private static final DateTimeFormatter BACKUP_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Logger logger;
    private final Path path;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private volatile String failure;
    /** The contents read last, so entries skipped from them can be backed up once. */
    private volatile String lastRead;
    private String backedUp;

    JsonStoreFile(Logger logger, Path path) {
        this.logger = logger;
        this.path = path.toAbsolutePath().normalize();
    }

    /** Names of the files in {@code folder} that failed to load and are not being written. */
    static List<String> failedFiles(Path folder) {
        Path normalized = folder.toAbsolutePath().normalize();
        List<String> names = new ArrayList<>();
        for (Path failed : FAILURES.keySet()) {
            if (normalized.equals(failed.getParent())) names.add(failed.getFileName().toString());
        }
        Collections.sort(names);
        return names;
    }

    /** Records a load failure of a file that is not read through this class. */
    static void markFailed(Path file, String reason) {
        Path normalized = file.toAbsolutePath().normalize();
        if (reason == null) FAILURES.remove(normalized);
        else FAILURES.put(normalized, reason);
    }

    private void setFailure(String reason) {
        failure = reason;
        markFailed(path, reason);
    }

    String name() {
        return path.getFileName().toString();
    }

    /**
     * The parsed contents, {@code missing} when the file does not exist, or empty after a failed
     * load, which is logged. A blank file or a {@code null} document is a failed load, not an
     * empty store: an editor or a full disk can leave one behind, and reading it as empty would
     * drop every loaded value on the next save. An intentionally empty store is {@code {}}.
     */
    <T> Optional<T> read(Type type, T missing) {
        if (!Files.exists(path)) {
            lastRead = null;
            setFailure(null);
            return Optional.of(missing);
        }
        try {
            String text = Files.readString(path, StandardCharsets.UTF_8);
            if (text.isBlank()) throw new IOException("The file is empty. An empty store is written as {}.");
            T value = gson.fromJson(text, type);
            if (value == null) throw new IOException("The file holds no data (null). An empty store is written as {}.");
            lastRead = text;
            setFailure(null);
            return Optional.of(value);
        } catch (IOException | RuntimeException ex) {
            lastRead = null;
            setFailure(ex.getClass().getSimpleName() + ": " + ex.getMessage());
            logger.log(
                    Level.SEVERE,
                    "Could not load "
                            + path
                            + ". The values loaded before stay in use, and this file will not be"
                            + " written until it loads again, so its contents are preserved."
                            + " Changes made meanwhile are kept in memory only. Fix or restore the"
                            + " file, then run /skkaemok reload.",
                    ex);
            return Optional.empty();
        }
    }

    /** True while the file has failed to load; writes are refused. */
    boolean blocked() {
        return failure != null;
    }

    void write(Object value, Type type) throws IOException {
        String reason = failure;
        if (reason != null)
            throw new IOException(
                    "Not saving "
                            + path
                            + " because it failed to load ("
                            + reason
                            + "). Fix or restore the file, then run /skkaemok reload.");
        AtomicJsonFile.write(path, gson.toJson(value, type));
    }

    /** Logs a refused or failed write without a stack trace for the refusal. */
    void logWriteFailure(IOException ex) {
        if (blocked()) logger.warning(ex.getMessage());
        else logger.log(Level.SEVERE, "Failed to save " + path, ex);
    }

    /**
     * Reports entries left out of the last read. They are not loaded and the next save drops
     * them, so the file as it was is copied next to it first, once per distinct content.
     */
    void skipped(int count) {
        if (count <= 0) return;
        String backup = backupOriginal();
        logger.warning(
                "Skipped "
                        + count
                        + " unreadable entries in "
                        + path
                        + " (an invalid UUID, key or empty value). They are not loaded and the next"
                        + " save leaves them out. "
                        + (backup == null
                                ? "Could not back up the original file; copy it before changing any value."
                                : "The original file is kept at " + backup + "."));
    }

    private synchronized String backupOriginal() {
        String text = lastRead;
        if (text == null) return null;
        if (text.equals(backedUp)) return "the backup made earlier";
        Path backup = path.resolveSibling(
                path.getFileName() + ".skipped-" + LocalDateTime.now().format(BACKUP_TIME) + ".bak");
        try {
            for (int i = 1; Files.exists(backup); i++)
                backup = path.resolveSibling(path.getFileName() + ".skipped-"
                        + LocalDateTime.now().format(BACKUP_TIME) + "-" + i + ".bak");
            Files.writeString(backup, text, StandardCharsets.UTF_8);
            backedUp = text;
            return backup.toString();
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Could not back up " + path, ex);
            return null;
        }
    }
}
