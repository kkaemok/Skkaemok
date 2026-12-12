package me.neznamy.tab.shared.event;

import me.neznamy.tab.api.event.EventBus;
import me.neznamy.tab.api.event.EventHandler;
import me.neznamy.tab.api.event.TabEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Behaves like TAB 6.2.1's EventBusImpl: typed handlers are wrapped and kept apart from
 * annotated listener objects, so unregister(Object) never removes a typed handler; only
 * unregister(EventHandler) does.
 */
public final class EventBusImpl implements EventBus {
    public final List<Map.Entry<Class<?>, EventHandler<?>>> handlers = new ArrayList<>();
    public final List<Object> listeners = new ArrayList<>();
    /** Makes the typed registration with this number (1 for the first) fail, as a broken TAB would. */
    public int failRegistration;
    private int registrations;

    @Override public void register(Object listener) {
        listeners.add(listener);
    }

    @Override public <E extends TabEvent> void register(Class<E> type, EventHandler<E> handler) {
        if (++registrations == failRegistration) throw new IllegalStateException("registration refused");
        handlers.add(Map.entry(type, handler));
    }

    @Override public void unregister(Object listener) {
        listeners.remove(listener);
    }

    @Override public <E extends TabEvent> void unregister(EventHandler<E> handler) {
        handlers.removeIf(entry -> entry.getValue() == handler);
    }

    @SuppressWarnings("unchecked")
    public void fire(TabEvent event) {
        for (var entry : List.copyOf(handlers))
            if (entry.getKey().isInstance(event)) ((EventHandler<Object>) entry.getValue()).handle(event);
    }
}
