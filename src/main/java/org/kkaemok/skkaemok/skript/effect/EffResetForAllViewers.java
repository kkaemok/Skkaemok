package org.kkaemok.skkaemok.skript.effect;

import ch.njol.skript.lang.*;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.*;

import java.util.EnumSet;
import java.util.Set;

/** Removes viewer-specific overrides only; global values stay. */
@SuppressWarnings("unchecked")
public final class EffResetForAllViewers extends Effect {
    public static AppearanceService service;

    public static final String[] PATTERNS = {
        "reset [skkaemok] nick of %offlineplayers% for all viewers",
        "reset [skkaemok] appearance of %offlineplayers% for all viewers"
    };

    private Expression<OfflinePlayer> targets;
    private Set<AppearanceField> fields;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        targets = (Expression<OfflinePlayer>) expressions[0];
        fields = pattern == 0 ? AppearanceService.NAMES : EnumSet.allOf(AppearanceField.class);
        return true;
    }

    @Override
    protected void execute(Event event) {
        OfflinePlayer[] players = targets.getArray(event);
        service.batch(
                () -> {
                    for (OfflinePlayer target : players)
                        EffAppearance.report(
                                service.resetViewerOverrides(target.getUniqueId(), fields));
                });
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "reset skkaemok "
                + (fields.size() == 3 ? "nick" : "appearance")
                + " of "
                + targets.toString(event, debug)
                + " for all viewers";
    }
}
