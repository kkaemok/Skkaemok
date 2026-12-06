package org.kkaemok.skkaemok.skript.condition;

import ch.njol.skript.lang.Condition;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.AppearanceService;

@SuppressWarnings("unchecked")
public final class CondNametagHidden extends Condition {
    public static AppearanceService service;

    public static final String[] PATTERNS = {
        "%player%'s [skkaemok] nametag is hidden (from|for) %player%",
        "%player%'s [skkaemok] nametag (isn't|is not) hidden (from|for) %player%"
    };

    private Expression<Player> target, viewer;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int matchedPattern,
            Kleenean delayed,
            SkriptParser.ParseResult parseResult) {
        target = (Expression<Player>) expressions[0];
        viewer = (Expression<Player>) expressions[1];
        setNegated(matchedPattern == 1);
        return true;
    }

    @Override
    public boolean check(Event event) {
        Player targetPlayer = target.getSingle(event), viewerPlayer = viewer.getSingle(event);
        if (targetPlayer == null || viewerPlayer == null) return false;
        return service.isNametagHidden(targetPlayer, viewerPlayer) != isNegated();
    }

    @Override
    public String toString(Event event, boolean debug) {
        return target.toString(event, debug)
                + "'s skkaemok nametag is"
                + (isNegated() ? " not" : "")
                + " hidden from "
                + viewer.toString(event, debug);
    }
}
