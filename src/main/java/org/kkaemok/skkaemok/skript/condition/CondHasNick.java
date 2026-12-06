package org.kkaemok.skkaemok.skript.condition;

import ch.njol.skript.lang.Condition;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;

/** A viewer form also counts the global nickname, which is what that viewer sees. */
@SuppressWarnings("unchecked")
public final class CondHasNick extends Condition {
    public static AppearanceService service;

    public static final String[] PATTERNS = {
        "%offlineplayers% (has|have) [a] [custom] nick[name] [for %-offlineplayer%]",
        "%offlineplayers% (doesn't|does not|do not|don't) have [a] [custom] nick[name]"
                + " [for %-offlineplayer%]"
    };

    private Expression<OfflinePlayer> targets;
    private Expression<OfflinePlayer> viewer;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int matchedPattern,
            Kleenean delayed,
            SkriptParser.ParseResult parseResult) {
        targets = (Expression<OfflinePlayer>) expressions[0];
        viewer = (Expression<OfflinePlayer>) expressions[1];
        setNegated(matchedPattern == 1);
        return true;
    }

    @Override
    public boolean check(Event event) {
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        if (viewer != null && recipient == null) return false;
        return targets.check(
                event,
                target ->
                        service.hasNickname(
                                new AppearanceScope(
                                        target.getUniqueId(),
                                        recipient == null ? null : recipient.getUniqueId())),
                isNegated());
    }

    @Override
    public String toString(Event event, boolean debug) {
        return targets.toString(event, debug)
                + (isNegated() ? " does not have" : " has")
                + " a skkaemok nick"
                + (viewer == null ? "" : " for " + viewer.toString(event, debug));
    }
}
