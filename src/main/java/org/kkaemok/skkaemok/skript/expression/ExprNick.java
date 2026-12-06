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

    /** False when a viewer form is used and its viewer is unset. */
    private boolean viewerSet(OfflinePlayer recipient) {
        return viewer == null || recipient != null;
    }

    private static AppearanceScope scope(OfflinePlayer player, OfflinePlayer recipient) {
        return new AppearanceScope(player.getUniqueId(), recipient == null ? null : recipient.getUniqueId());
    }

    @Override
    protected String[] get(Event event) {
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        if (!viewerSet(recipient)) return new String[0];
        OfflinePlayer[] players = target.getArray(event);
        String[] result = new String[players.length];
        for (int i = 0; i < players.length; i++)
            result[i] = service.resolveNickname(scope(players[i], recipient), players[i].getName());
        return result;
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
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        OfflinePlayer[] players = target.getArray(event);
        if (players.length == 0 || !viewerSet(recipient)) {
            Skript.warning("Skkaemok: The nickname target or viewer is unset.");
            return;
        }
        String value =
                mode == ChangeMode.SET && delta != null && delta.length > 0
                        ? String.valueOf(delta[0])
                        : null;
        service.batch(
                () -> {
                    for (OfflinePlayer player : players)
                        org.kkaemok.skkaemok.skript.effect.EffAppearance.report(
                                service.setNickname(scope(player, recipient), value, null));
                });
    }

    @Override
    public Class<? extends String> getReturnType() {
        return String.class;
    }

    @Override
    public boolean isSingle() {
        return target.isSingle();
    }

    @Override
    public String toString(Event event, boolean debug) {
        return "skkaemok nick";
    }
}
