package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.util.Timespan;
import ch.njol.util.Kleenean;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceField;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.skript.expression.ExprRemainingTime;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RemainingTimeSyntaxTest {
    @AfterEach
    void cleanup() {
        ExprRemainingTime.service = null;
    }

    @Test
    void eachFormSelectsOnePattern() {
        String[] patterns = ExprRemainingTime.PATTERNS;
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "remaining nick time of player"));
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "the left skkaemok nick duration of player for {_viewer}"));
        assertEquals(List.of(3), SkriptPatterns.matching(patterns, "remaining appearance duration of {_target}"));
        assertEquals(List.of(2), SkriptPatterns.matching(patterns, "remaining appearance time of player for arg-1"));
        for (int i = 0; i < patterns.length; i++)
            for (String sentence : SkriptPatterns.expand(patterns[i]))
                assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
    }

    @Test
    void returnsATimespanOrNone() {
        AppearanceService service = mock(AppearanceService.class);
        ExprRemainingTime.service = service;
        UUID id = UUID.randomUUID();
        OfflinePlayer target = SyntaxDoubles.offline(id, "Steve");
        when(service.remaining(new AppearanceScope(id, null), EnumSet.of(AppearanceField.NAMETAG)))
                .thenReturn(Duration.ofSeconds(12));
        // Mockito would answer Duration.ZERO for an unstubbed call.
        when(service.remaining(new AppearanceScope(id, null), EnumSet.allOf(AppearanceField.class)))
                .thenReturn(null);

        ExprRemainingTime nick = new ExprRemainingTime();
        nick.init(new Expression<?>[] {SyntaxDoubles.values(target)}, 1, Kleenean.FALSE, null);
        assertEquals(Duration.ofSeconds(12), nick.getSingle(null).getDuration());

        ExprRemainingTime appearance = new ExprRemainingTime();
        appearance.init(new Expression<?>[] {SyntaxDoubles.values(target)}, 3, Kleenean.FALSE, null);
        assertNull(appearance.getSingle(null) == null ? null : "timed", "not timed");
    }
}
