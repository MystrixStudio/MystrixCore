package com.mystrixcore.api.network;

/** Security/rate policy for one server-bound Mystrix action. */
public record C2SHandlerOptions(
        String permissionNode,
        long minIntervalMs,
        int maxJsonBytes,
        boolean requireHandshake
) {
    public C2SHandlerOptions {
        permissionNode = permissionNode == null || permissionNode.isBlank() ? null : permissionNode.trim().toLowerCase(java.util.Locale.ROOT);
        minIntervalMs = Math.max(0L, Math.min(60_000L, minIntervalMs));
        maxJsonBytes = Math.max(256, Math.min(262_144, maxJsonBytes));
    }

    /** Legacy/general action: no permission node, but still requires a negotiated Core client. */
    public static C2SHandlerOptions trustedInternal() {
        return new C2SHandlerOptions(null, 0L, 131_072, true);
    }

    /** Explicitly open action for bootstrap traffic implemented outside Core's reserved handshake. */
    public static C2SHandlerOptions openBootstrap() {
        return new C2SHandlerOptions(null, 0L, 32_768, false);
    }

    public static C2SHandlerOptions editor(String permissionNode) {
        return new C2SHandlerOptions(permissionNode, 25L, 131_072, true);
    }
}
