package org.kkaemok.skkaemok.skript.effect;

import ch.njol.skript.lang.*;
import ch.njol.util.Kleenean;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.AppearanceService;

/** Session-only: the state ends when either player leaves. */
@SuppressWarnings("unchecked")
public final class EffNametagVisibility extends Effect {
    public static AppearanceService service;

    public static final String[] PATTERNS = {
        "hide [skkaemok] nametag of %players% (from|for) %players%",
        "show [skkaemok] nametag of %players% (to|for) %players%"
    };

    private Expression<Player> targets, viewers;
    private boolean hide;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        targets = (Expression<Player>) expressions[0];
        viewers = (Expression<Player>) expressions[1];
        hide = pattern == 0;
        return true;
    }

    @Override
    protected void execute(Event event) {
        Player[] recipients = viewers.getArray(event);
        for (Player target : targets.getArray(event))
            for (Player viewer : recipients) service.setNametagHidden(target, viewer, hide);
    }

    @Override
    public String toString(Event event, boolean debug) {
        return (hide ? "hide" : "show")
                + " skkaemok nametag of "
                + targets.toString(event, debug)
                + (hide ? " from " : " to ")
                + viewers.toString(event, debug);
    }
}
