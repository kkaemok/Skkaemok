package org.kkaemok.skkaemok.skript.expression;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.AppearanceService;

import java.util.List;

/** Patterns 0 and 1 return every match; 2 and 3 return one player, or none if ambiguous. */
@SuppressWarnings("unchecked")
public final class ExprPlayersWithNick extends SimpleExpression<Player> {
    public static AppearanceService service;

    public static final String[] PATTERNS = {
        "[all] [skkaemok] players with nick[name] %string% for %player%",
        "[all] [skkaemok] players with nick[name] %string%",
        "[skkaemok] player with nick[name] %string% for %player%",
        "[skkaemok] player with nick[name] %string%"
    };

    private Expression<String> name;
    private Expression<Player> viewer;
    private boolean single;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        name = (Expression<String>) expressions[0];
        viewer = pattern % 2 == 0 ? (Expression<Player>) expressions[1] : null;
        single = pattern >= 2;
        return true;
    }

    @Override
    protected Player[] get(Event event) {
        String requested = name.getSingle(event);
        Player recipient = viewer == null ? null : viewer.getSingle(event);
        if (requested == null || (viewer != null && recipient == null)) return new Player[0];
        List<Player> matches =
                service.playersWithNickname(
                        requested, recipient == null ? null : recipient.getUniqueId());
        if (single && matches.size() != 1) return new Player[0];
        return matches.toArray(Player[]::new);
    }

    @Override
    public boolean isSingle() {
        return single;
    }

    @Override
    public Class<? extends Player> getReturnType() {
        return Player.class;
    }

    @Override
    public String toString(Event event, boolean debug) {
        return (single ? "player" : "players")
                + " with skkaemok nick "
                + name.toString(event, debug)
                + (viewer == null ? "" : " for " + viewer.toString(event, debug));
    }
}
