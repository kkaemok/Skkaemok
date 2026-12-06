package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import ch.njol.util.Kleenean;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.skript.expression.ExprPlainNick;
import org.kkaemok.skkaemok.skript.expression.ExprProfileName;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlainNickSyntaxTest {
    @AfterEach
    void cleanup() {
        ExprPlainNick.service = null;
        ExprProfileName.service = null;
    }

    @Test
    void plainNickDoesNotOverlapTheNickExpression() {
        String[] plain = ExprPlainNick.PATTERNS;
        assertEquals(List.of(1), SkriptPatterns.matching(plain, "plain nick of player"));
        assertEquals(List.of(0), SkriptPatterns.matching(plain, "the visible skkaemok nick of player for {_viewer}"));
        for (int i = 0; i < plain.length; i++)
            for (String sentence : SkriptPatterns.expand(plain[i])) {
                assertEquals(List.of(i), SkriptPatterns.matching(plain, sentence), sentence);
                assertEquals(List.of(), SkriptPatterns.matching(AppearanceSyntax.NICK_EXPRESSION, sentence), sentence);
            }
        for (String sentence : SkriptPatterns.expand(AppearanceSyntax.NICK_EXPRESSION[0]))
            assertEquals(List.of(), SkriptPatterns.matching(plain, sentence), sentence);
        assertEquals(List.of(0), SkriptPatterns.matching(ExprProfileName.PATTERNS, "profile name of player for {_viewer}"));
        assertEquals(List.of(), SkriptPatterns.matching(ExprProfileName.PATTERNS, "profile name of player"));
    }

    @Test
    void plainNickStripsFormattingFromTheResolvedNick() {
        AppearanceService service = mock(AppearanceService.class);
        ExprPlainNick.service = service;
        UUID id = UUID.randomUUID(), viewer = UUID.randomUUID();
        OfflinePlayer target = SyntaxDoubles.offline(id, "Steve");
        when(service.resolveNickname(new AppearanceScope(id, viewer), "Steve")).thenReturn("&aKnight");
        when(service.plain("&aKnight")).thenReturn("Knight");

        ExprPlainNick expression = new ExprPlainNick();
        expression.init(new Expression<?>[] {SyntaxDoubles.values(target),
                SyntaxDoubles.values(SyntaxDoubles.offline(viewer, "Viewer"))}, 0, Kleenean.FALSE, null);
        assertEquals("Knight", expression.getSingle(null));
    }

    @Test
    void profileNameIsReadOnlyAndEmptyWhenUnknown() {
        AppearanceService service = mock(AppearanceService.class);
        ExprProfileName.service = service;
        Player steve = mock(Player.class), alex = mock(Player.class);
        when(service.profileName(steve, alex)).thenReturn("Knight of the Ec");
        ExprProfileName expression = new ExprProfileName();
        expression.init(new Expression<?>[] {SyntaxDoubles.values(steve), SyntaxDoubles.values(alex)}, 0, Kleenean.FALSE, null);
        assertEquals("Knight of the Ec", expression.getSingle(null));
        ExprProfileName unknown = new ExprProfileName();
        unknown.init(new Expression<?>[] {SyntaxDoubles.values(alex), SyntaxDoubles.values(steve)}, 0, Kleenean.FALSE, null);
        assertNull(unknown.getSingle(null));
    }
}
