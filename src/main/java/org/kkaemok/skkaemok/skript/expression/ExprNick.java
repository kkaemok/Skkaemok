package org.kkaemok.skkaemok.skript.expression;

import ch.njol.skript.Skript;
import ch.njol.skript.classes.Changer.ChangeMode;
import ch.njol.skript.lang.*;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.appearance.*;

@SuppressWarnings("unchecked")
public final class ExprNick extends SimpleExpression<String> {
    public static AppearanceService service;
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

    private AppearanceScope scope(OfflinePlayer player, Event event) {
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        return player == null || (viewer != null && recipient == null)
                ? null
                : new AppearanceScope(player.getUniqueId(), recipient == null ? null : recipient.getUniqueId());
    }

    @Override
    protected String[] get(Event event) {
        OfflinePlayer player = target.getSingle(event);
        AppearanceScope scope = scope(player, event);
        if (scope == null) return new String[0];
        return new String[] {service.resolveNickname(scope, player.getName())};
    }

    @Override
    public Class<?>[] acceptChange(ChangeMode mode) {
        return switch (mode) {
            case SET -> new Class<?>[] {String.class};
            case RESET, DELETE -> new Class<?>[0];
            default -> null;
        };
    }

    @Override
    public void change(Event event, Object[] delta, ChangeMode mode) {
        AppearanceScope scope = scope(target.getSingle(event), event);
        if (scope == null) {
            Skript.warning("Skkaemok: The nickname target or viewer is unset.");
            return;
        }
        String value =
                mode == ChangeMode.SET && delta != null && delta.length > 0
                        ? String.valueOf(delta[0])
                        : null;
        var result = service.setNickname(scope, value, null);
        if (!result.success()) Skript.warning("Skkaemok: " + result.message());
    }

    @Override
    public Class<? extends String> getReturnType() {
        return String.class;
    }

    @Override
    public boolean isSingle() {
        return true;
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "skkaemok nick";
    }
}
