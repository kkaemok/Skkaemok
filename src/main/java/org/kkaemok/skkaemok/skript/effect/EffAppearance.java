package org.kkaemok.skkaemok.skript.effect;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.*;
import ch.njol.skript.util.Timespan;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.*;

import java.time.Duration;
import java.util.UUID;

/** Explicit forms keep viewer and duration arguments distinct. */
@SuppressWarnings("unchecked")
public final class EffAppearance extends Effect {
    public static AppearanceService service;
    private Expression<?>[] expressions;
    private int pattern;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        this.expressions = expressions;
        this.pattern = pattern;
        return true;
    }

    private <T> T value(int index, Event event) {
        return index >= expressions.length || expressions[index] == null
                ? null
                : (T) expressions[index].getSingle(event);
    }

    private Duration duration(int index, Event event) {
        Timespan span = value(index, event);
        return span == null
                ? (index < expressions.length && expressions[index] != null ? Duration.ZERO : null)
                : span.isInfinite() ? Duration.ofSeconds(Long.MAX_VALUE) : span.getDuration();
    }

    private OfflinePlayer[] targets(int index, Event event, boolean single) {
        Expression<?> expression = expressions[index];
        if (single) {
            OfflinePlayer target = (OfflinePlayer) expression.getSingle(event);
            return target == null ? new OfflinePlayer[0] : new OfflinePlayer[] {target};
        }
        Object[] values = expression.getArray(event);
        OfflinePlayer[] result = new OfflinePlayer[values.length];
        for (int i = 0; i < values.length; i++) result[i] = (OfflinePlayer) values[i];
        return result;
    }

    @Override
    protected void execute(Event event) {
        if (pattern == 8) {
            String id = value(0, event);
            if (id != null) report(service.deletePreset(id));
            return;
        }
        boolean viewerSpecific = pattern == 10 || (pattern < 9 && pattern % 2 == 1);
        boolean nick = pattern < 2 || pattern >= 9;
        int targetIndex = pattern == 4 || pattern == 5 ? 1 : 0;
        // Saving a preset reads one source; every other form accepts several targets.
        OfflinePlayer[] targets = targets(targetIndex, event, pattern == 2 || pattern == 3);
        OfflinePlayer viewer = viewerSpecific ? value(targetIndex + 1, event) : null;
        if (targets.length == 0 || (viewerSpecific && viewer == null)) {
            if (nick) Skript.warning("Skkaemok: The nickname target or viewer is unset.");
            return;
        }
        int offset = targetIndex + (viewerSpecific ? 2 : 1);
        String text = pattern == 4 || pattern == 5 ? value(0, event)
                : pattern == 6 || pattern == 7 ? null : value(offset, event);
        if (nick && text == null) {
            Skript.warning("Skkaemok: The nickname value is unset.");
            return;
        }
        if ((pattern >= 2 && pattern <= 5) && text == null) return;
        Duration duration = switch (pattern) {
            case 0, 1 -> duration(offset + 1, event);
            case 4, 5 -> duration(offset, event);
            default -> null;
        };
        UUID viewerId = viewer == null ? null : viewer.getUniqueId();
        service.batch(
                () -> {
                    for (OfflinePlayer target : targets) {
                        AppearanceScope scope = new AppearanceScope(target.getUniqueId(), viewerId);
                        report(
                                switch (pattern) {
                                    case 0, 1, 9, 10 -> service.setNickname(scope, text, duration);
                                    case 2, 3 -> service.savePreset(text, scope);
                                    case 4, 5 -> service.applyPreset(text, scope, duration);
                                    case 6, 7 -> service.reset(scope);
                                    default -> throw new IllegalStateException("Unknown appearance effect");
                                });
                    }
                });
    }

    public static void report(ChangeResult result) {
        if (!result.success()) Skript.warning("Skkaemok: " + result.message());
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "change skkaemok appearance";
    }
}
