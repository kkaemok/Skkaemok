package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.util.Kleenean;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.skript.condition.CondNametagHidden;
import org.kkaemok.skkaemok.skript.effect.EffNametagVisibility;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NametagVisibilitySyntaxTest {
    @AfterEach
    void cleanup() {
        EffNametagVisibility.service = null;
        CondNametagHidden.service = null;
    }

    @Test
    void effectAndConditionPatternsAreDistinct() {
        String[] effect = EffNametagVisibility.PATTERNS, condition = CondNametagHidden.PATTERNS;
        assertEquals(List.of(0), SkriptPatterns.matching(effect, "hide nametag of player from {_viewers::*}"));
        assertEquals(List.of(0), SkriptPatterns.matching(effect, "hide skkaemok nametag of all players for player"));
        assertEquals(List.of(1), SkriptPatterns.matching(effect, "show nametag of player to all players"));
        assertEquals(List.of(1), SkriptPatterns.matching(effect, "show nametag of player for {_viewers::*}"));
        assertEquals(List.of(0), SkriptPatterns.matching(condition, "player's nametag is hidden from {_viewer}"));
        assertEquals(List.of(1), SkriptPatterns.matching(condition, "player's nametag isn't hidden for {_viewer}"));
        for (String[] patterns : new String[][] {effect, condition})
            for (int i = 0; i < patterns.length; i++)
                for (String sentence : SkriptPatterns.expand(patterns[i]))
                    assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
    }

    @Test
    void effectAppliesEveryTargetViewerPairAndConditionReadsIt() {
        AppearanceService service = mock(AppearanceService.class);
        EffNametagVisibility.service = service;
        CondNametagHidden.service = service;
        Player steve = mock(Player.class), alex = mock(Player.class), bob = mock(Player.class);

        EffNametagVisibility hide = new EffNametagVisibility();
        hide.init(new Expression<?>[] {SyntaxDoubles.values(steve, alex), SyntaxDoubles.values(bob, alex)},
                0, Kleenean.FALSE, null);
        hide.run(null);
        verify(service).setNametagHidden(steve, bob, true);
        verify(service).setNametagHidden(steve, alex, true);
        verify(service).setNametagHidden(alex, bob, true);
        verify(service).setNametagHidden(alex, alex, true);

        when(service.isNametagHidden(steve, bob)).thenReturn(true);
        CondNametagHidden hidden = new CondNametagHidden(), visible = new CondNametagHidden();
        hidden.init(new Expression<?>[] {SyntaxDoubles.values(steve), SyntaxDoubles.values(bob)}, 0, Kleenean.FALSE, null);
        visible.init(new Expression<?>[] {SyntaxDoubles.values(steve), SyntaxDoubles.values(bob)}, 1, Kleenean.FALSE, null);
        assertTrue(hidden.check(null));
        assertFalse(visible.check(null));
    }
}
