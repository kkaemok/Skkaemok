package org.kkaemok.skkaemok.event;

import org.bukkit.event.*;
import org.kkaemok.skkaemok.appearance.AppearanceScope;

public final class SkinRequestFailedEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final AppearanceScope scope;
    private final String source, reason;

    public SkinRequestFailedEvent(AppearanceScope scope, String source, String reason) {
        this.scope = scope;
        // A URL source may carry a private token in its query; listeners only see the redacted form.
        this.source = org.kkaemok.skkaemok.skin.SkinSources.redactText(source);
        this.reason = org.kkaemok.skkaemok.skin.SkinSources.redactText(reason);
    }

    public AppearanceScope getScope() {
        return scope;
    }

    public String getSource() {
        return source;
    }

    public String getReason() {
        return reason;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
