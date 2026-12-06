package org.kkaemok.skkaemok.skript;

import ch.njol.skript.lang.Expression;
import org.bukkit.OfflinePlayer;

import java.util.UUID;
import java.util.function.Predicate;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Expressions that return fixed values, for exercising syntax classes without a parser. */
public final class SyntaxDoubles {
    private SyntaxDoubles() {}

    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T> Expression<T> values(T... values) {
        Expression<T> expression = mock(Expression.class);
        when(expression.getSingle(any())).thenReturn(values.length == 1 ? values[0] : null);
        when(expression.getArray(any())).thenReturn(values);
        when(expression.getAll(any())).thenReturn(values);
        when(expression.isSingle()).thenReturn(values.length == 1);
        when(expression.check(any(), any(Predicate.class), anyBoolean())).thenAnswer(call -> {
            Predicate<T> predicate = call.getArgument(1);
            boolean all = values.length > 0;
            for (T value : values) all &= predicate.test(value);
            return all != (boolean) call.getArgument(2);
        });
        when(expression.check(any(), any(Predicate.class))).thenAnswer(call -> {
            Predicate<T> predicate = call.getArgument(1);
            boolean all = values.length > 0;
            for (T value : values) all &= predicate.test(value);
            return all;
        });
        return expression;
    }

    public static OfflinePlayer offline(UUID id, String name) {
        OfflinePlayer player = mock(OfflinePlayer.class);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn(name);
        return player;
    }
}
