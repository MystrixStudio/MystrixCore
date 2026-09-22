package com.mystrixcore.api.permission;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central permission policy for all Mystrix modules.
 *
 * <p>Defaults are hierarchical. For example {@code mystrix.region.edit} checks, in order:
 * {@code mystrix.region.edit}, {@code mystrix.region.*}, {@code mystrix.*}, then the fallback OP
 * policy. An external permissions mod can replace resolution with {@link #resolver(Resolver)}.</p>
 */
public final class MystrixPermissionService {
    public enum DefaultAccess { OP, ALLOW, DENY }

    @FunctionalInterface
    public interface Resolver {
        /** Return null to delegate back to Mystrix defaults. */
        Boolean has(ServerPlayer player, String node);
    }

    private final Map<String, DefaultAccess> defaults = new ConcurrentHashMap<>();
    private volatile Resolver resolver;
    private volatile DefaultAccess fallback = DefaultAccess.OP;

    public MystrixPermissionService() {
        register("mystrix.*", DefaultAccess.OP);
        register("mystrix.region.*", DefaultAccess.OP);
        register("mystrix.region.edit", DefaultAccess.OP);
        register("mystrix.region.create", DefaultAccess.OP);
        register("mystrix.region.delete", DefaultAccess.OP);
        register("mystrix.team.*", DefaultAccess.OP);
        register("mystrix.team.manage", DefaultAccess.OP);
        register("mystrix.puzzle.*", DefaultAccess.OP);
        register("mystrix.puzzle.edit", DefaultAccess.OP);
        register("mystrix.core.*", DefaultAccess.OP);
    }

    public void register(String node, DefaultAccess access) {
        if (access == null) throw new IllegalArgumentException("access");
        defaults.put(normalize(node), access);
    }

    public void unregister(String node) {
        if (node != null && !node.isBlank()) defaults.remove(normalize(node));
    }

    public void fallback(DefaultAccess access) {
        fallback = access == null ? DefaultAccess.OP : access;
    }

    public DefaultAccess fallback() { return fallback; }

    public void resolver(Resolver resolver) { this.resolver = resolver; }

    public boolean has(ServerPlayer player, String node) {
        if (player == null || node == null || node.isBlank()) return false;
        String normalized = normalize(node);
        Resolver custom = resolver;
        if (custom != null) {
            try {
                Boolean resolved = custom.has(player, normalized);
                if (resolved != null) return resolved;
            } catch (Throwable ignored) {
                // External bridges must never be able to break permission checks.
            }
        }

        DefaultAccess access = null;
        for (String candidate : candidates(normalized)) {
            access = defaults.get(candidate);
            if (access != null) break;
        }
        if (access == null) access = fallback;
        return switch (access) {
            case ALLOW -> true;
            case DENY -> false;
            case OP -> player.hasPermissions(2);
        };
    }

    public Map<String, DefaultAccess> defaults() { return Map.copyOf(defaults); }

    private static List<String> candidates(String node) {
        List<String> out = new ArrayList<>();
        out.add(node);
        int index = node.lastIndexOf('.');
        while (index > 0) {
            out.add(node.substring(0, index) + ".*");
            index = node.lastIndexOf('.', index - 1);
        }
        return out;
    }

    private static String normalize(String node) {
        if (node == null) throw new IllegalArgumentException("permission node");
        String value = node.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9_.-]+\\*?")) throw new IllegalArgumentException("Invalid permission node: " + node);
        return value;
    }
}
