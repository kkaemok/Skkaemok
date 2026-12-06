package org.kkaemok.skkaemok.skript.expression;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.skript.util.Timespan;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.*;

import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;

/** The nick form follows the nametag channel, which is what {@code nick of} returns. */
@SuppressWarnings("unchecked")
public final class ExprRemainingTime extends SimpleExpression<Timespan> {
    public static AppearanceService service;

    /** The viewer forms come first so a viewer is never parsed as part of the target. */
    public static final String[] PATTERNS = {
        "[the] (remaining|left) [skkaemok] nick (time|duration) of %offlineplayer% for %offlineplayer%",
        "[the] (remaining|left) [skkaemok] nick (time|duration) of %offlineplayer%",
        "[the] (remaining|left) [skkaemok] appearance (time|duration) of %offlineplayer% for %offlineplayer%",
        "[the] (remaining|left) [skkaemok] appearance (time|duration) of %offlineplayer%"
    };

    private Expression<OfflinePlayer> target, viewer;
    private Set<AppearanceField> fields;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        target = (Expression<OfflinePlayer>) expressions[0];
        viewer = pattern % 2 == 0 ? (Expression<OfflinePlayer>) expressions[1] : null;
        fields = pattern < 2 ? EnumSet.of(AppearanceField.NAMETAG) : EnumSet.allOf(AppearanceField.class);
        return true;
    }

    @Override
    protected Timespan[] get(Event event) {
        OfflinePlayer player = target.getSingle(event);
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        if (player == null || (viewer != null && recipient == null)) return new Timespan[0];
        Duration left =
                service.remaining(
                        new AppearanceScope(
                                player.getUniqueId(),
                                recipient == null ? null : recipient.getUniqueId()),
                        fields);
        return left == null ? new Timespan[0] : new Timespan[] {Timespan.fromDuration(left)};
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public Class<? extends Timespan> getReturnType() {
        return Timespan.class;
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "remaining skkaemok "
                + (fields.size() == 1 ? "nick" : "appearance")
                + " time of "
                + target.toString(event, debug)
                + (viewer == null ? "" : " for " + viewer.toString(event, debug));
    }
}
