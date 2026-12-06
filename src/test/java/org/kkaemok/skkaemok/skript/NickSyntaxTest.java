package org.kkaemok.skkaemok.skript;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NickSyntaxTest {
    private static final String[] EFFECT = AppearanceSyntax.APPEARANCE_EFFECT;

    @Test
    void timedAndPermanentNickChangesSelectExactlyOnePattern() {
        assertEquals(List.of(9), SkriptPatterns.matching(EFFECT, "set nick of player to \"Knight\""));
        assertEquals(List.of(0), SkriptPatterns.matching(EFFECT, "set nick of player to \"Knight\" for 30 seconds"));
        assertEquals(List.of(0), SkriptPatterns.matching(EFFECT, "set nick of player to {_nick} for {_time}"));
        assertEquals(List.of(10), SkriptPatterns.matching(EFFECT, "set nick of player for {_viewer} to \"Knight\""));
        assertEquals(List.of(1),
                SkriptPatterns.matching(EFFECT, "set skkaemok nick of player for arg-1 to {_nick} for {_time}"));
        assertEquals(List.of(), SkriptPatterns.matching(EFFECT, "reset nick of player"));
    }

    @Test
    void everyConcreteAppearanceSentenceMatchesOnlyItsOwnPattern() {
        for (int i = 0; i < EFFECT.length; i++) {
            for (String sentence : SkriptPatterns.expand(EFFECT[i])) {
                assertEquals(List.of(i), SkriptPatterns.matching(EFFECT, sentence), sentence);
            }
        }
        String[] nick = AppearanceSyntax.NICK_EXPRESSION;
        for (int i = 0; i < nick.length; i++) {
            for (String sentence : SkriptPatterns.expand(nick[i])) {
                assertEquals(List.of(i), SkriptPatterns.matching(nick, sentence), sentence);
            }
        }
    }

    @Test
    void changerFormsThatTheEffectDoesNotOwnStillReachTheNickExpression() {
        for (String changed : new String[] {"nick of player", "skkaemok nick of player for {_viewer}"}) {
            assertTrue(SkriptPatterns.matching(AppearanceSyntax.NICK_EXPRESSION, changed).size() == 1);
            assertTrue(SkriptPatterns.matching(EFFECT, "reset " + changed).isEmpty());
            assertTrue(SkriptPatterns.matching(EFFECT, "delete " + changed).isEmpty());
        }
    }
}
