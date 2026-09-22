package com.mystrixcore.api.network;

import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Provider-neutral access to the shared Mystrix network envelope. */
public interface MystrixNetworkService {
    int protocolVersion();
    void registerC2S(String action, C2SHandlerOptions options, BiConsumer<ServerPlayer, String> handler);
    void unregisterC2S(String action);
    void send(ServerPlayer player, String action, String json);
    Optional<ClientProtocolInfo> clientProtocol(UUID playerUuid);
    NetworkStats stats();
}
