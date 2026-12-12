package org.kkaemok.skkaemok.storage;

import org.kkaemok.skkaemok.skin.SkinData;

import java.util.UUID;

final class StorageValues {
    private StorageValues() {}

    static UUID uuid(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    static String text(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    static SkinData skin(SkinData skin) {
        if (skin == null || !skin.isValid()) {
            return null;
        }
        if (skin.getSignature() != null && skin.getSignature().isBlank()) {
            return new SkinData(skin.getValue(), null, skin.getSource(), skin.getUpdatedAt());
        }
        return skin;
    }
}
