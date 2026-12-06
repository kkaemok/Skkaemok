package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.util.Kleenean;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.skript.condition.CondHasNick;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NickConditionTest {
    private final UUID steve = UUID.randomUUID(), alex = UUID.randomUUID(), viewer = UUID.randomUUID();

    @AfterEach
    void cleanup() {
        CondHasNick.service = null;
    }

    @Test
    void patternsAcceptBothFormsWithAndWithoutAViewer() {
        String[] patterns = CondHasNick.PATTERNS;
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "player has nick"));
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "all players have a custom nickname"));
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "{_targets::*} have a nick for {_viewer}"));
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "player doesn't have a nick for arg-1"));
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "all players do not have custom nickname"));
        for (int i = 0; i < patterns.length; i++)
            for (String sentence : SkriptPatterns.expand(patterns[i]))
                assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
    }

    @Test
    void viewerFormCountsAViewerSpecificOrAGlobalNickname() {
        AppearanceService service = mock(AppearanceService.class);
        CondHasNick.service = service;
        when(service.hasNickname(new AppearanceScope(steve, null))).thenReturn(false);
        when(service.hasNickname(new AppearanceScope(steve, viewer))).thenReturn(true);
        when(service.hasNickname(new AppearanceScope(alex, null))).thenReturn(true);
        when(service.hasNickname(new AppearanceScope(alex, viewer))).thenReturn(true);
        OfflinePlayer s = SyntaxDoubles.offline(steve, "Steve"), a = SyntaxDoubles.offline(alex, "Alex");
        OfflinePlayer v = SyntaxDoubles.offline(viewer, "Viewer");

        assertFalse(check(0, SyntaxDoubles.values(s), null));
        assertTrue(check(0, SyntaxDoubles.values(s), SyntaxDoubles.values(v)));
        assertTrue(check(1, SyntaxDoubles.values(s), null));
        assertFalse(check(0, SyntaxDoubles.values(s, a), null), "every listed player must have one");
        assertTrue(check(0, SyntaxDoubles.values(s, a), SyntaxDoubles.values(v)));
        assertFalse(check(1, SyntaxDoubles.values(s, a), SyntaxDoubles.values(v)));
        assertFalse(check(0, SyntaxDoubles.values(s), SyntaxDoubles.values((OfflinePlayer) null)),
                "an unset viewer never matches");
    }

    private boolean check(int pattern, Expression<OfflinePlayer> targets, Expression<OfflinePlayer> viewer) {
        CondHasNick condition = new CondHasNick();
        assertTrue(condition.init(new Expression<?>[] {targets, viewer}, pattern, Kleenean.FALSE, null));
        return condition.check(null);
    }
}
