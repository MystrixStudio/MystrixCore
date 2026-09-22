package com.mystrixcore.api.service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Small type-safe service registry used to decouple Mystrix modules from implementation classes. */
public final class MystrixServiceRegistry {
    private final Map<Class<?>, Object> services = new ConcurrentHashMap<>();

    /** Registers/replaces a provider. Use {@link #registerIfAbsent(Class, Object)} when replacement is not intended. */
    public <T> void register(Class<T> type, T service) {
        validate(type, service);
        services.put(type, service);
    }

    public <T> boolean registerIfAbsent(Class<T> type, T service) {
        validate(type, service);
        return services.putIfAbsent(type, service) == null;
    }

    public <T> Optional<T> replace(Class<T> type, T service) {
        validate(type, service);
        Object previous = services.put(type, service);
        return previous == null ? Optional.empty() : Optional.of(type.cast(previous));
    }

    public <T> void unregister(Class<T> type) {
        if (type != null) services.remove(type);
    }

    public <T> boolean unregister(Class<T> type, T expected) {
        return type != null && expected != null && services.remove(type, expected);
    }

    public <T> Optional<T> find(Class<T> type) {
        Object service = type == null ? null : services.get(type);
        return service == null ? Optional.empty() : Optional.of(type.cast(service));
    }

    public <T> T require(Class<T> type) {
        return find(type).orElseThrow(() -> new IllegalStateException("Required Mystrix service is not registered: " + type.getName()));
    }

    public boolean contains(Class<?> type) { return type != null && services.containsKey(type); }
    public Map<Class<?>, Object> snapshot() { return Map.copyOf(services); }
    public void clear() { services.clear(); }

    private static <T> void validate(Class<T> type, T service) {
        if (type == null || service == null) throw new IllegalArgumentException("type/service");
        if (!type.isInstance(service)) throw new IllegalArgumentException(service + " is not a " + type.getName());
    }
}
