package me.neznamy.tab.api.event;

/** TAB 6's event bus interface: separate overloads for annotated listeners and typed handlers. */
public interface EventBus {
    void register(Object listener);

    <E extends TabEvent> void register(Class<E> type, EventHandler<E> handler);

    void unregister(Object listener);

    <E extends TabEvent> void unregister(EventHandler<E> handler);
}
