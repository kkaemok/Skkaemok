package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.util.Kleenean;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.skin.SkinService;
import org.kkaemok.skkaemok.skript.expression.ExprSkinTexture;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SkinTextureSyntaxTest {
    @AfterEach
    void cleanup() {
        ExprSkinTexture.service = null;
    }

    @Test
    void urlAndTextureFormsSelectTheirOwnPatterns() {
        String[] patterns = ExprSkinTexture.PATTERNS;
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "skin url of player"));
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "the skkaemok skin url of player for {_viewer}"));
        assertEquals(List.of(3), SkriptPatterns.matching(patterns, "skin texture of {_target}"));
        assertEquals(List.of(2), SkriptPatterns.matching(patterns, "skin texture of player for arg-1"));
        for (int i = 0; i < patterns.length; i++)
            for (String sentence : SkriptPatterns.expand(patterns[i]))
                assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
    }

    @Test
    void urlFormDecodesTheTexture() {
        SkinService service = mock(SkinService.class);
        ExprSkinTexture.service = service;
        OfflinePlayer target = SyntaxDoubles.offline(UUID.randomUUID(), "Steve");
        String value = Base64.getEncoder().encodeToString(
                "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/abc\"}}}"
                        .getBytes(StandardCharsets.UTF_8));
        when(service.texture(target, null)).thenReturn(value);

        ExprSkinTexture url = new ExprSkinTexture(), texture = new ExprSkinTexture();
        url.init(new Expression<?>[] {SyntaxDoubles.values(target)}, 1, Kleenean.FALSE, null);
        texture.init(new Expression<?>[] {SyntaxDoubles.values(target)}, 3, Kleenean.FALSE, null);
        assertEquals("http://textures.minecraft.net/texture/abc", url.getSingle(null));
        assertEquals(value, texture.getSingle(null));
    }
}
