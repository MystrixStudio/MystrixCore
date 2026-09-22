package com.mystrixcore.api.network;

import com.mystrixcore.api.ApiVersion;

/** Read-only negotiated Mystrix protocol metadata for one connected client. */
public record ClientProtocolInfo(int protocol, ApiVersion apiVersion, long acknowledgedAtMs) {
    public boolean compatibleWith(int requiredProtocol, ApiVersion requiredApi) {
        return protocol == requiredProtocol && apiVersion != null && apiVersion.isCompatibleWith(requiredApi);
    }
}
