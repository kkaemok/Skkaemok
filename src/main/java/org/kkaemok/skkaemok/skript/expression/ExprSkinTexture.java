package org.kkaemok.skkaemok.skript.expression;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;

import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.kkaemok.skkaemok.skin.SkinService;
import org.kkaemok.skkaemok.skin.SkinTextures;

/** Patterns 0 and 1 decode the skin URL; 2 and 3 return the raw base64 texture value. */
@SuppressWarnings("unchecked")
public final class ExprSkinTexture extends SimpleExpression<String> {
    public static SkinService service;

    public static final String[] PATTERNS = {
        "[the] [skkaemok] skin url of %offlineplayer% for %offlineplayer%",
        "[the] [skkaemok] skin url of %offlineplayer%",
        "[the] [skkaemok] skin texture of %offlineplayer% for %offlineplayer%",
        "[the] [skkaemok] skin texture of %offlineplayer%"
    };

    private Expression<OfflinePlayer> target, viewer;
    private boolean url;

    @Override
    public boolean init(
            Expression<?>[] expressions,
            int pattern,
            Kleenean delayed,
            SkriptParser.ParseResult result) {
        target = (Expression<OfflinePlayer>) expressions[0];
        viewer = pattern % 2 == 0 ? (Expression<OfflinePlayer>) expressions[1] : null;
        url = pattern < 2;
        return true;
    }

    @Override
    protected String[] get(Event event) {
        OfflinePlayer player = target.getSingle(event);
        OfflinePlayer recipient = viewer == null ? null : viewer.getSingle(event);
        if (player == null || (viewer != null && recipient == null)) return new String[0];
        String texture = service.texture(player, recipient == null ? null : recipient.getUniqueId());
        String value = url ? SkinTextures.url(texture) : texture;
        return value == null ? new String[0] : new String[] {value};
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
        return "skkaemok skin "
                + (url ? "url" : "texture")
                + " of "
                + target.toString(event, debug)
                + (viewer == null ? "" : " for " + viewer.toString(event, debug));
    }
}
