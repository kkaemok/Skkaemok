package me.neznamy.tab.api.event;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class EventBus {
    public final List<Map.Entry<Class<?>, EventHandler<?>>> handlers = new ArrayList<>();

    public <E> void register(Class<E> type, EventHandler<E> handler) {
        handlers.add(Map.entry(type, handler));
    }

    public void unregister(Object handler) {
        handlers.removeIf(entry -> entry.getValue() == handler);
    }

    @SuppressWarnings("unchecked")
    public void fire(Object event) {
        for (var entry : List.copyOf(handlers))
            if (entry.getKey().isInstance(event)) ((EventHandler<Object>) entry.getValue()).handle(event);
    }
}
