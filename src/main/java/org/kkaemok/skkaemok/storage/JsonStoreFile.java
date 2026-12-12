package org.kkaemok.skkaemok.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One JSON data file. A missing file reads as empty. A file that exists but cannot be read or
 * parsed is a failed load: the caller keeps the data it already has, and the file is not written
 * again until it loads successfully, so its contents stay on disk for recovery.
 */
final class JsonStoreFile {
    private final Logger logger;
    private final Path path;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private volatile String failure;

    JsonStoreFile(Logger logger, Path path) {
        this.logger = logger;
        this.path = path;
    }

    String name() {
        return path.getFileName().toString();
    }

    /**
     * The parsed contents, {@code missing} when the file does not exist or is blank, or empty
     * after a failed load, which is logged.
     */
    <T> Optional<T> read(Type type, T missing) {
        if (!Files.exists(path)) {
            failure = null;
            return Optional.of(missing);
        }
        try {
            T value = gson.fromJson(Files.readString(path, StandardCharsets.UTF_8), type);
            failure = null;
            return Optional.of(value == null ? missing : value);
        } catch (IOException | RuntimeException ex) {
            failure = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            logger.log(
                    Level.SEVERE,
                    "Could not load "
                            + path.toAbsolutePath()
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
                            + path.toAbsolutePath()
                            + " because it failed to load ("
                            + reason
                            + "). Fix or restore the file, then run /skkaemok reload.");
        AtomicJsonFile.write(path, gson.toJson(value, type));
    }

    /** Logs a refused or failed write without a stack trace for the refusal. */
    void logWriteFailure(IOException ex) {
        if (blocked()) logger.warning(ex.getMessage());
        else logger.log(Level.SEVERE, "Failed to save " + path.toAbsolutePath(), ex);
    }

    void skipped(int count) {
        if (count > 0)
            logger.warning(
                    "Skipped "
                            + count
                            + " unreadable entries in "
                            + path.toAbsolutePath()
                            + " (an invalid UUID or empty value).");
    }
}
