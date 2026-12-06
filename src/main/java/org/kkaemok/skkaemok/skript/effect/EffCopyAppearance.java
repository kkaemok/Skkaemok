package org.kkaemok.skkaemok.skript.effect;

import ch.njol.skript.lang.*;
import ch.njol.skript.util.Timespan;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.*;

import java.time.Duration;

/**
 * The viewer needs the {@code viewer} keyword, as in {@code apply appearance preset}: after a
 * bare {@code for}, a variable could be either the viewer or the duration.
 */
@SuppressWarnings("unchecked")
public final class EffCopyAppearance extends Effect {
    public static AppearanceService service;

    public static final String[] PATTERNS = {
        "copy [skkaemok] appearance of %offlineplayer% to %offlineplayers% for viewer %offlineplayer%"
                + " [for %-timespan%]",
        "copy [skkaemok] appearance of %offlineplayer% to %offlineplayers% [for %-timespan%]"
    };

    private Expression<OfflinePlayer> source, targets, viewer;
    private Expression<Timespan> duration;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        source = (Expression<OfflinePlayer>) expressions[0];
        targets = (Expression<OfflinePlayer>) expressions[1];
        viewer = pattern == 0 ? (Expression<OfflinePlayer>) expressions[2] : null;
        duration = (Expression<Timespan>) expressions[pattern == 0 ? 3 : 2];
        return true;
    }

    @Override
    protected void execute(Event event) {
        OfflinePlayer from = source.getSingle(event);
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        if (from == null || (viewer != null && recipient == null)) return;
        Duration time = null;
        if (duration != null) {
            Timespan span = duration.getSingle(event);
            // An unset timespan is rejected as an invalid duration rather than made permanent.
            time = span == null ? Duration.ZERO
                    : span.isInfinite() ? Duration.ofSeconds(Long.MAX_VALUE) : span.getDuration();
        }
        java.util.UUID viewerId = recipient == null ? null : recipient.getUniqueId();
        AppearanceScope fromScope = new AppearanceScope(from.getUniqueId(), viewerId);
        OfflinePlayer[] to = targets.getArray(event);
        Duration finalTime = time;
        service.batch(
                () -> {
                    for (OfflinePlayer target : to)
                        EffAppearance.report(
                                service.copyAppearance(
                                        fromScope,
                                        new AppearanceScope(target.getUniqueId(), viewerId),
                                        finalTime));
                });
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "copy skkaemok appearance of "
                + source.toString(event, debug)
                + " to "
                + targets.toString(event, debug)
                + (viewer == null ? "" : " for viewer " + viewer.toString(event, debug))
                + (duration == null ? "" : " for " + duration.toString(event, debug));
    }
}
