package org.kkaemok.skkaemok.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Reads the skin URL out of a base64 {@code textures} property value. */
public final class SkinTextures {
    private SkinTextures() {}

    /** The decoded {@code textures.SKIN.url}, or null if the value has none or is malformed. */
    public static String url(String texture) {
        if (texture == null || texture.isBlank()) return null;
        try {
            String json = new String(Base64.getDecoder().decode(texture.trim()), StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) return null;
            JsonObject textures = root.getAsJsonObject().getAsJsonObject("textures");
            JsonObject skin = textures == null ? null : textures.getAsJsonObject("SKIN");
            JsonElement url = skin == null ? null : skin.get("url");
            return url == null || !url.isJsonPrimitive() ? null : url.getAsString();
        } catch (RuntimeException malformed) {
            return null;
        }
    }
}
