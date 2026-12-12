package org.kkaemok.skkaemok.storage;

import java.nio.file.Path;
import java.util.List;

/** Which data files failed to load, for reporting a reload to the operator. */
public final class StorageStatus {
    private StorageStatus() {}

    /**
     * Names of the files in {@code dataFolder} that failed their last load. Their last loaded
     * values stay in use and they are not written until they load again.
     */
    public static List<String> failedFiles(Path dataFolder) {
        return JsonStoreFile.failedFiles(dataFolder);
    }
}
