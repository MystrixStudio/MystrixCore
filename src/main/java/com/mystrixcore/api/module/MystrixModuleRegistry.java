package com.mystrixcore.api.module;

import com.mystrixcore.api.ApiVersion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry of Mystrix modules loaded in the current JVM.
 *
 * <p>This is intentionally metadata-only. Modules remain separate Fabric mods and only publish
 * their stable API/version information here. The registry does not create a hard dependency
 * between sibling modules.</p>
 */
public final class MystrixModuleRegistry {
    public enum State { READY, DEGRADED, DISABLED }

    public record ModuleDescriptor(
            String id,
            String displayName,
            ApiVersion apiVersion,
            ApiVersion requiredCoreApi,
            State state,
            String detail
    ) {
        public ModuleDescriptor {
            id = normalizeId(id);
            displayName = displayName == null || displayName.isBlank() ? id : displayName.trim();
            apiVersion = Objects.requireNonNull(apiVersion, "apiVersion");
            requiredCoreApi = Objects.requireNonNull(requiredCoreApi, "requiredCoreApi");
            state = state == null ? State.READY : state;
            detail = detail == null ? "" : detail.trim();
        }

        public ModuleDescriptor withState(State newState, String newDetail) {
            return new ModuleDescriptor(id, displayName, apiVersion, requiredCoreApi, newState, newDetail);
        }
    }

    private final ApiVersion installedCoreApi;
    private final Map<String, ModuleDescriptor> modules = new ConcurrentHashMap<>();

    public MystrixModuleRegistry(ApiVersion installedCoreApi) {
        this.installedCoreApi = Objects.requireNonNull(installedCoreApi, "installedCoreApi");
    }

    /**
     * Registers or refreshes one module descriptor. A module with an incompatible Core major/minimum
     * is rejected before it can start registering services or packet handlers.
     */
    public void register(ModuleDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        if (!installedCoreApi.isCompatibleWith(descriptor.requiredCoreApi())) {
            throw new IllegalStateException(
                    descriptor.displayName() + " requires MystrixCore API >=" + descriptor.requiredCoreApi()
                            + " with major " + descriptor.requiredCoreApi().major()
                            + ", installed " + installedCoreApi
            );
        }
        modules.put(descriptor.id(), descriptor);
    }

    public void register(String id, String displayName, ApiVersion apiVersion, ApiVersion requiredCoreApi) {
        register(new ModuleDescriptor(id, displayName, apiVersion, requiredCoreApi, State.READY, ""));
    }

    public boolean updateState(String id, State state, String detail) {
        String key = normalizeId(id);
        return modules.computeIfPresent(key, (ignored, old) -> old.withState(state, detail)) != null;
    }

    public Optional<ModuleDescriptor> find(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return Optional.ofNullable(modules.get(normalizeId(id)));
    }

    public List<ModuleDescriptor> snapshot() {
        List<ModuleDescriptor> result = new ArrayList<>(modules.values());
        result.sort(Comparator.comparing(ModuleDescriptor::id));
        return List.copyOf(result);
    }

    public boolean isReady(String id) {
        return find(id).map(module -> module.state() == State.READY).orElse(false);
    }

    private static String normalizeId(String id) {
        if (id == null) throw new IllegalArgumentException("module id");
        String normalized = id.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalized.isBlank() || !normalized.matches("[a-z0-9_.-]+")) {
            throw new IllegalArgumentException("Invalid Mystrix module id: " + id);
        }
        return normalized;
    }
}
