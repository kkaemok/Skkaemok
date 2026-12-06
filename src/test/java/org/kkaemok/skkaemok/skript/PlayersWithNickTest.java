package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.util.Kleenean;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.skript.expression.ExprPlayersWithNick;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayersWithNickTest {
    @AfterEach
    void cleanup() {
        ExprPlayersWithNick.service = null;
    }

    @Test
    void pluralAndSingleFormsSelectTheirOwnPatterns() {
        String[] patterns = ExprPlayersWithNick.PATTERNS;
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "all players with nick \"Knight\""));
        assertEquals(List.of(1), SkriptPatterns.matching(patterns, "skkaemok players with nickname {_nick}"));
        assertEquals(List.of(0), SkriptPatterns.matching(patterns, "players with nick \"Knight\" for {_viewer}"));
        assertEquals(List.of(3), SkriptPatterns.matching(patterns, "player with nick \"Knight\""));
        assertEquals(List.of(2), SkriptPatterns.matching(patterns, "player with nickname {_nick} for player"));
        for (int i = 0; i < patterns.length; i++)
            for (String sentence : SkriptPatterns.expand(patterns[i]))
                assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
    }

    @Test
    void singleFormReturnsNoneWhenTheNickIsAmbiguous() {
        AppearanceService service = mock(AppearanceService.class);
        ExprPlayersWithNick.service = service;
        Player steve = mock(Player.class), alex = mock(Player.class), viewer = mock(Player.class);
        UUID viewerId = UUID.randomUUID();
        when(viewer.getUniqueId()).thenReturn(viewerId);
        when(service.playersWithNickname("Knight", null)).thenReturn(List.of(steve, alex));
        when(service.playersWithNickname("Knight", viewerId)).thenReturn(List.of(alex));

        assertArrayEquals(new Player[] {steve, alex}, get(1, "Knight", null));
        assertArrayEquals(new Player[0], get(3, "Knight", null));
        assertArrayEquals(new Player[] {alex}, get(2, "Knight", viewer));
        assertArrayEquals(new Player[] {alex}, get(0, "Knight", viewer));
        assertArrayEquals(new Player[0], get(3, "Nobody", null));
    }

    private Player[] get(int pattern, String name, Player viewer) {
        ExprPlayersWithNick expression = new ExprPlayersWithNick();
        Expression<?>[] arguments = pattern % 2 == 0
                ? new Expression<?>[] {SyntaxDoubles.values(name), SyntaxDoubles.values(viewer)}
                : new Expression<?>[] {SyntaxDoubles.values(name)};
        assertTrue(expression.init(arguments, pattern, Kleenean.FALSE, null));
        assertEquals(pattern >= 2, expression.isSingle());
        return expression.getArray(null);
    }
}
