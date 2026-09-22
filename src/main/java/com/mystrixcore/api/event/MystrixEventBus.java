package com.mystrixcore.api.event;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Lightweight class-keyed event bus. Events are explicit actions; it never installs a tick loop. */
public final class MystrixEventBus {
    private final Map<Class<?>, CopyOnWriteArrayList<Consumer<?>>> listeners = new ConcurrentHashMap<>();

    public <T> AutoCloseable subscribe(Class<T> type, Consumer<T> listener) {
        if (type == null || listener == null) throw new IllegalArgumentException("type/listener");
        listeners.computeIfAbsent(type, ignored -> new CopyOnWriteArrayList<>()).add(listener);
        return () -> listeners.getOrDefault(type, new CopyOnWriteArrayList<>()).remove(listener);
    }

    @SuppressWarnings("unchecked")
    public <T> void post(T event) {
        if (event == null) return;
        List<Consumer<?>> list = listeners.get(event.getClass());
        if (list == null) return;
        for (Consumer<?> raw : list) ((Consumer<T>) raw).accept(event);
    }

    public int listenerCount(Class<?> type) { return listeners.getOrDefault(type, new CopyOnWriteArrayList<>()).size(); }
    public void clear() { listeners.clear(); }
}
