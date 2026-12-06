package org.kkaemok.skkaemok.skript;

import org.bukkit.OfflinePlayer;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.event.*;
import org.kkaemok.skkaemok.skin.SkinService;
import org.kkaemok.skkaemok.skript.condition.CondHasNick;
import org.kkaemok.skkaemok.skript.condition.CondNametagHidden;
import org.kkaemok.skkaemok.skript.effect.*;
import org.kkaemok.skkaemok.skript.event.EvtAppearance;
import org.kkaemok.skkaemok.skript.expression.*;
import org.skriptlang.skript.bukkit.registration.BukkitSyntaxInfos;

public final class AppearanceSyntax {
    private AppearanceSyntax() {}

    /** The viewer form comes first so a viewer is never parsed as part of the target. */
    public static final String[] NICK_EXPRESSION = {
        "[skkaemok] nick of %offlineplayers% for %offlineplayer%",
        "[skkaemok] nick of %offlineplayers%"
    };

    /**
     * Patterns 9 and 10 keep {@code set nick of X to Y} on this effect. Skript turns
     * {@code set <changer> to <unset value>} into a DELETE, so routing the plain form through
     * the changer would clear a nickname when a variable is unset. Reset and delete still use
     * {@link ExprNick}. The timed patterns end in a mandatory timespan, so they never overlap
     * with patterns 9 and 10.
     */
    public static final String[] APPEARANCE_EFFECT = {
        "set [skkaemok] nick of %offlineplayers% to %string% for %timespan%",
        "set [skkaemok] nick of %offlineplayers% for %offlineplayer% to %string% for %timespan%",
        "save [skkaemok] appearance of %offlineplayer% as [preset] %string%",
        "save [skkaemok] appearance of %offlineplayer% for %offlineplayer% as [preset] %string%",
        "apply [skkaemok] appearance preset %string% to %offlineplayers% [for %-timespan%]",
        "apply [skkaemok] appearance preset %string% to %offlineplayers% for viewer %offlineplayer%"
                + " [for %-timespan%]",
        "reset [skkaemok] appearance of %offlineplayers%",
        "reset [skkaemok] appearance of %offlineplayers% for %offlineplayer%",
        "delete [skkaemok] appearance preset %string%",
        "set [skkaemok] nick of %offlineplayers% to %string%",
        "set [skkaemok] nick of %offlineplayers% for %offlineplayer% to %string%"
    };

    /** The target accepts several players; the viewer stays a single player. */
    public static final String[] BATCH_EFFECT = {
        "apply [skkaemok] appearance to %offlineplayers% with nametag %string%[,] chat"
                + " %string%[,] tablist %string% [and skin of %-player%] [for %-timespan%]",
        "apply [skkaemok] appearance to %offlineplayers% for viewer %offlineplayer% with"
                + " nametag %string%[,] chat %string%[,] tablist %string% [and skin of"
                + " %-player%] [for %-timespan%]"
    };

    public static void register(AppearanceService service, SkinService skins) {
        SyntaxRegistration.results(service);
        EffRequestSkin.service = skins;
        EffAppearance.service = service;
        EffBatchAppearance.service = service;
        ExprNick.service = service;
        ExprChangeResult.service = service;
        ExprAppearancePresets.service = service;
        CondHasNick.service = service;
        SyntaxRegistration.expression(ExprNick.class, String.class, NICK_EXPRESSION);
        SyntaxRegistration.condition(CondHasNick.class, CondHasNick.PATTERNS);
        ExprPlayersWithNick.service = service;
        SyntaxRegistration.expression(
                ExprPlayersWithNick.class, org.bukkit.entity.Player.class, ExprPlayersWithNick.PATTERNS);
        SyntaxRegistration.effect(EffAppearance.class, APPEARANCE_EFFECT);
        EffResetForAllViewers.service = service;
        SyntaxRegistration.effect(EffResetForAllViewers.class, EffResetForAllViewers.PATTERNS);
        EffNametagVisibility.service = service;
        CondNametagHidden.service = service;
        SyntaxRegistration.effect(EffNametagVisibility.class, EffNametagVisibility.PATTERNS);
        SyntaxRegistration.condition(CondNametagHidden.class, CondNametagHidden.PATTERNS);
        EffCopyAppearance.service = service;
        SyntaxRegistration.effect(EffCopyAppearance.class, EffCopyAppearance.PATTERNS);
        ExprSkinTexture.service = skins;
        SyntaxRegistration.expression(ExprSkinTexture.class, String.class, ExprSkinTexture.PATTERNS);
        ExprPlainNick.service = service;
        ExprProfileName.service = service;
        SyntaxRegistration.expression(ExprPlainNick.class, String.class, ExprPlainNick.PATTERNS);
        SyntaxRegistration.expression(ExprProfileName.class, String.class, ExprProfileName.PATTERNS);
        ExprRemainingTime.service = service;
        SyntaxRegistration.expression(
                ExprRemainingTime.class, ch.njol.skript.util.Timespan.class, ExprRemainingTime.PATTERNS);
        SyntaxRegistration.effect(EffBatchAppearance.class, BATCH_EFFECT);
        SyntaxRegistration.effect(
                EffRequestSkin.class,
                "request [skkaemok] skin of %offlineplayer% from username %string%",
                "request [skkaemok] skin of %offlineplayer% for %offlineplayer% from username"
                    + " %string%",
                "request [skkaemok] skin of %offlineplayer% from url %string%",
                "request [skkaemok] skin of %offlineplayer% for %offlineplayer% from url %string%");
        SyntaxRegistration.expression(
                ExprChangeResult.class,
                String.class,
                "[last] skkaemok change (result|status) of %offlineplayer%",
                "[last] skkaemok change (result|status) of %offlineplayer% for %offlineplayer%",
                "[last] skkaemok change (reason|message) of %offlineplayer%",
                "[last] skkaemok change (reason|message) of %offlineplayer% for %offlineplayer%");
        SyntaxRegistration.expression(
                ExprAppearancePresets.class, String.class, "[all] [skkaemok] appearance presets");
        SyntaxRegistration.registry()
                .register(
                        BukkitSyntaxInfos.Event.KEY,
                        BukkitSyntaxInfos.Event.builder(EvtAppearance.class, "Skkaemok appearance")
                                .addEvent(AppearanceChangeEvent.class)
                                .addEvent(AppearanceChangedEvent.class)
                                .addEvent(SkinRequestFailedEvent.class)
                                .addPatterns(
                                        "[skkaemok] appearance chang(e|ing)",
                                        "[skkaemok] appearance changed",
                                        "[skkaemok] nametag chang(e|ing)",
                                        "[skkaemok] nametag changed",
                                        "[skkaemok] chat name chang(e|ing)",
                                        "[skkaemok] chat name changed",
                                        "[skkaemok] tablist name chang(e|ing)",
                                        "[skkaemok] tablist name changed",
                                        "[skkaemok] skin chang(e|ing)",
                                        "[skkaemok] skin changed",
                                        "[skkaemok] nick chang(e|ing)",
                                        "[skkaemok] nick changed",
                                        "[skkaemok] skin applied",
                                        "[skkaemok] skin request fail[ed]")
                                .build());
        SyntaxRegistration.expression(
                ExprAppearanceEventPlayer.class,
                OfflinePlayer.class,
                "appearance event (target|player)",
                "appearance event viewer");
        SyntaxRegistration.expression(
                ExprAppearanceEventText.class,
                String.class,
                "appearance event old nametag",
                "appearance event new nametag",
                "appearance event old chat name",
                "appearance event new chat name",
                "appearance event old tablist name",
                "appearance event new tablist name",
                "appearance event cause",
                "appearance event (reason|failure reason)",
                "appearance event skin source",
                "appearance event old skin source",
                "appearance event new skin source",
                "appearance event old skin texture",
                "appearance event new skin texture",
                "appearance event old skin signature",
                "appearance event new skin signature");
    }
}
