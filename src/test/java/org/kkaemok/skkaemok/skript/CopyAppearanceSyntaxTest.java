package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.util.Timespan;
import ch.njol.util.Kleenean;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.appearance.ChangeResult;
import org.kkaemok.skkaemok.skript.effect.EffCopyAppearance;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CopyAppearanceSyntaxTest {
    @AfterEach
    void cleanup() {
        EffCopyAppearance.service = null;
    }

    @Test
    void viewerAndDurationNeverShareAPattern() {
        String[] patterns = EffCopyAppearance.PATTERNS;
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "copy appearance of player to {_targets::*}"));
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "copy appearance of player to all players for 30 seconds"));
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "copy appearance of player to {_targets::*} for viewer {_viewer}"));
        assertEquals(List.of(0),
                SkriptPatterns.matching(patterns, "copy skkaemok appearance of {_target} to player for viewer arg-1 for {_time}"));
        for (int i = 0; i < patterns.length; i++)
            for (String sentence : SkriptPatterns.expand(patterns[i]))
                assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
    }

    @Test
    void copiesToEveryTargetInOneBatch() {
        AppearanceService service = mock(AppearanceService.class);
        EffCopyAppearance.service = service;
        doAnswer(call -> {
            call.getArgument(0, Runnable.class).run();
            return null;
        }).when(service).batch(any());
        when(service.copyAppearance(any(), any(), any())).thenReturn(ChangeResult.ok());
        UUID sourceId = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID(), viewer = UUID.randomUUID();
        OfflinePlayer source = SyntaxDoubles.offline(sourceId, "Source");

        EffCopyAppearance effect = new EffCopyAppearance();
        effect.init(new Expression<?>[] {SyntaxDoubles.values(source),
                SyntaxDoubles.values(SyntaxDoubles.offline(a, "A"), SyntaxDoubles.offline(b, "B")),
                SyntaxDoubles.values(SyntaxDoubles.offline(viewer, "Viewer")),
                SyntaxDoubles.values(new Timespan(Timespan.TimePeriod.SECOND, 20))}, 0, Kleenean.FALSE, null);
        effect.run(null);
        verify(service, times(1)).batch(any());
        AppearanceScope from = new AppearanceScope(sourceId, viewer);
        verify(service).copyAppearance(from, new AppearanceScope(a, viewer), Duration.ofSeconds(20));
        verify(service).copyAppearance(from, new AppearanceScope(b, viewer), Duration.ofSeconds(20));
    }
}
