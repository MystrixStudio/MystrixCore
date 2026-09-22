package com.mystrixcore.server.network;

import com.mystrixcore.api.network.C2SHandlerOptions;
import com.mystrixcore.api.network.ClientProtocolInfo;
import com.mystrixcore.api.network.MystrixNetworkService;
import com.mystrixcore.api.network.NetworkStats;
import com.mystrixcore.network.CoreNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Service-registry facade for CoreNetworking. */
public final class CoreNetworkFacade implements MystrixNetworkService {
    @Override public int protocolVersion() { return CoreNetworking.PROTOCOL_VERSION; }
    @Override public void registerC2S(String action, C2SHandlerOptions options, BiConsumer<ServerPlayer, String> handler) {
        CoreNetworking.registerC2SHandler(action, options, handler);
    }
    @Override public void unregisterC2S(String action) { CoreNetworking.unregisterC2SHandler(action); }
    @Override public void send(ServerPlayer player, String action, String json) { CoreNetworking.send(player, action, json); }
    @Override public Optional<ClientProtocolInfo> clientProtocol(UUID playerUuid) {
        return Optional.ofNullable(CoreNetworking.clientProtocol(playerUuid));
    }
    @Override public NetworkStats stats() { return CoreNetworking.stats(); }
}
