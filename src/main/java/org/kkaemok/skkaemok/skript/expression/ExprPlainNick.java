package org.kkaemok.skkaemok.skript.expression;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;

/** The visible text of what {@code nick of} returns, with formatting removed. */
@SuppressWarnings("unchecked")
public final class ExprPlainNick extends SimpleExpression<String> {
    public static AppearanceService service;

    /** The viewer form comes first so a viewer is never parsed as part of the target. */
    public static final String[] PATTERNS = {
        "[the] (plain|visible) [skkaemok] nick of %offlineplayer% for %offlineplayer%",
        "[the] (plain|visible) [skkaemok] nick of %offlineplayer%"
    };

    private Expression<OfflinePlayer> target, viewer;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        target = (Expression<OfflinePlayer>) expressions[0];
        viewer = pattern == 0 ? (Expression<OfflinePlayer>) expressions[1] : null;
        return true;
    }

    @Override
    protected String[] get(Event event) {
        OfflinePlayer player = target.getSingle(event);
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        if (player == null || (viewer != null && recipient == null)) return new String[0];
        AppearanceScope scope =
                new AppearanceScope(
                        player.getUniqueId(), recipient == null ? null : recipient.getUniqueId());
        return new String[] {service.plain(service.resolveNickname(scope, player.getName()))};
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
        return "plain skkaemok nick of "
                + target.toString(event, debug)
                + (viewer == null ? "" : " for " + viewer.toString(event, debug));
    }
}
