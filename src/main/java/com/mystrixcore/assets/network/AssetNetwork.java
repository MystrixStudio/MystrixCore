package com.mystrixcore.assets.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class AssetNetwork {
    private AssetNetwork() {}

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.playS2C().register(AssetPayloads.ManifestS2C.TYPE, AssetPayloads.ManifestS2C.CODEC);
        PayloadTypeRegistry.playS2C().register(AssetPayloads.ChunkS2C.TYPE, AssetPayloads.ChunkS2C.CODEC);
        PayloadTypeRegistry.playS2C().register(AssetPayloads.RemoveS2C.TYPE, AssetPayloads.RemoveS2C.CODEC);
        PayloadTypeRegistry.playC2S().register(AssetPayloads.RequestC2S.TYPE, AssetPayloads.RequestC2S.CODEC);
        PayloadTypeRegistry.playC2S().register(AssetPayloads.AckC2S.TYPE, AssetPayloads.AckC2S.CODEC);
    }
}
