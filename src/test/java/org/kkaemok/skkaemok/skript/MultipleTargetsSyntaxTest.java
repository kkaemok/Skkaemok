package org.kkaemok.skkaemok.skript;

import ch.njol.skript.classes.Changer.ChangeMode;
import ch.njol.skript.lang.Expression;
import ch.njol.util.Kleenean;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.appearance.ChangeResult;
import org.kkaemok.skkaemok.skript.effect.EffAppearance;
import org.kkaemok.skkaemok.skript.expression.ExprNick;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MultipleTargetsSyntaxTest {
    private final AppearanceService service = mock(AppearanceService.class);

    @AfterEach
    void cleanup() {
        ExprNick.service = null;
        EffAppearance.service = null;
    }

    private void wire() {
        ExprNick.service = service;
        EffAppearance.service = service;
        doAnswer(call -> {
            call.getArgument(0, Runnable.class).run();
            return null;
        }).when(service).batch(any());
        when(service.setNickname(any(), any(), any())).thenReturn(ChangeResult.ok());
        when(service.applyPreset(any(), any(), any())).thenReturn(ChangeResult.ok());
        when(service.reset(any())).thenReturn(ChangeResult.ok());
    }

    private static OfflinePlayer[] players(int count, List<UUID> ids) {
        OfflinePlayer[] result = new OfflinePlayer[count];
        for (int i = 0; i < count; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            result[i] = SyntaxDoubles.offline(id, "Player" + i);
        }
        return result;
    }

    @Test
    void pluralTargetsKeepEveryPatternUnambiguous() {
        String[][] groups = {AppearanceSyntax.APPEARANCE_EFFECT, AppearanceSyntax.NICK_EXPRESSION,
                AppearanceSyntax.BATCH_EFFECT};
        for (String[] patterns : groups)
            for (int i = 0; i < patterns.length; i++)
                for (String sentence : SkriptPatterns.expand(patterns[i]))
                    assertEquals(List.of(i), SkriptPatterns.matching(patterns, sentence), sentence);
        String[] effect = AppearanceSyntax.APPEARANCE_EFFECT;
        assertEquals(List.of(9), SkriptPatterns.matching(effect, "set nick of all players to \"Knight\""));
        assertEquals(List.of(4), SkriptPatterns.matching(effect, "apply appearance preset \"Knight\" to {_targets::*}"));
        assertEquals(List.of(7), SkriptPatterns.matching(effect, "reset appearance of all players for {_viewer}"));
        assertEquals(List.of(2), SkriptPatterns.matching(effect, "save appearance of player as preset \"Knight\""));
        assertEquals(List.of(), SkriptPatterns.matching(effect, "save appearance of all players as preset \"Knight\""),
                "a preset is saved from one player");
    }

    @Test
    void nickChangerAppliesToEveryTargetInOneBatch() {
        wire();
        List<UUID> ids = new ArrayList<>();
        OfflinePlayer[] targets = players(50, ids);
        ExprNick nick = new ExprNick();
        nick.init(new Expression<?>[] {SyntaxDoubles.values(targets)}, 1, Kleenean.FALSE, null);
        assertFalse(nick.isSingle());
        nick.change(null, new Object[] {"Knight"}, ChangeMode.SET);
        verify(service, times(1)).batch(any());
        for (UUID id : ids) verify(service).setNickname(new AppearanceScope(id, null), "Knight", null);

        when(service.resolveNickname(any(), anyString())).thenAnswer(call -> call.getArgument(1, String.class));
        assertEquals(50, nick.getArray(null).length);
    }

    @Test
    void appearanceEffectAppliesPresetsAndResetsToEveryTarget() {
        wire();
        List<UUID> ids = new ArrayList<>();
        OfflinePlayer[] targets = players(3, ids);
        UUID viewer = UUID.randomUUID();

        EffAppearance apply = new EffAppearance();
        apply.init(new Expression<?>[] {SyntaxDoubles.values("knight"), SyntaxDoubles.values(targets),
                SyntaxDoubles.values(SyntaxDoubles.offline(viewer, "Viewer")), null}, 5, Kleenean.FALSE, null);
        apply.run(null);
        for (UUID id : ids) verify(service).applyPreset("knight", new AppearanceScope(id, viewer), null);

        EffAppearance reset = new EffAppearance();
        reset.init(new Expression<?>[] {SyntaxDoubles.values(targets)}, 6, Kleenean.FALSE, null);
        reset.run(null);
        for (UUID id : ids) verify(service).reset(new AppearanceScope(id, null));

        EffAppearance set = new EffAppearance();
        set.init(new Expression<?>[] {SyntaxDoubles.values(targets), SyntaxDoubles.values("Knight")},
                9, Kleenean.FALSE, null);
        set.run(null);
        for (UUID id : ids) verify(service).setNickname(new AppearanceScope(id, null), "Knight", null);
        verify(service, times(3)).batch(any());
    }
}
