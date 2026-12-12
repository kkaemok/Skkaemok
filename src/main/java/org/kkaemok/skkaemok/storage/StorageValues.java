package org.kkaemok.skkaemok.storage;

import org.kkaemok.skkaemok.skin.SkinData;
import org.kkaemok.skkaemok.skin.SkinSources;

import java.util.Objects;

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

    /**
     * A stored skin, or null when it has no texture. A blank signature becomes null, and a URL in
     * the recorded source loses its query: records saved by older versions may still carry one.
     */
    static SkinData skin(SkinData skin) {
        if (skin == null || !skin.isValid()) {
            return null;
        }
        String signature = skin.getSignature() != null && skin.getSignature().isBlank() ? null : skin.getSignature();
        String source = SkinSources.redactText(skin.getSource());
        if (Objects.equals(signature, skin.getSignature()) && Objects.equals(source, skin.getSource())) {
            return skin;
        }
        return new SkinData(skin.getValue(), signature, source, skin.getUpdatedAt());
    }
}
