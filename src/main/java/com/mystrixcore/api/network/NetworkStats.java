package com.mystrixcore.api.network;

/** Immutable session-level diagnostics for the shared Mystrix network envelope. */
public record NetworkStats(
        int registeredC2SActions,
        int negotiatedClients,
        int incompatibleClients,
        long acceptedC2S,
        long rejectedInvalidAction,
        long rejectedOversize,
        long rejectedHandshake,
        long rejectedPermission,
        long rejectedRateLimit,
        long handlerFailures
) {
    public long totalRejected() {
        return rejectedInvalidAction + rejectedOversize + rejectedHandshake
                + rejectedPermission + rejectedRateLimit;
    }
}
