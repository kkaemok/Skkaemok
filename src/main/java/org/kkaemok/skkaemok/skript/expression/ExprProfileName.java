package org.kkaemok.skkaemok.skript.expression;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.AppearanceService;

/**
 * Read-only: the profile name in the viewer's player list. It can be a formatting-only token
 * of 16 legacy codes when the nametag team carries the whole nickname.
 */
@SuppressWarnings("unchecked")
public final class ExprProfileName extends SimpleExpression<String> {
    public static AppearanceService service;

    public static final String[] PATTERNS = {"[the] [skkaemok] profile name of %player% for %player%"};

    private Expression<Player> target, viewer;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        target = (Expression<Player>) expressions[0];
        viewer = (Expression<Player>) expressions[1];
        return true;
    }

    @Override
    protected String[] get(Event event) {
        Player player = target.getSingle(event), recipient = viewer.getSingle(event);
        if (player == null || recipient == null) return new String[0];
        String name = service.profileName(player, recipient);
        return name == null ? new String[0] : new String[] {name};
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public Class<? extends String> getReturnType() {
        return String.class;
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "skkaemok profile name of "
                + target.toString(event, debug)
                + " for "
                + viewer.toString(event, debug);
    }
}
