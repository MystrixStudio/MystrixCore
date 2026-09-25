package com.mystrixcore.server.assets;

import com.mystrixcore.api.assets.RuntimeAssetService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public interface AssetBackend {
    void attach(MinecraftServer server);
    void detach();
    boolean isAttached();

    RuntimeAssetRecord publish(RuntimeAssetService.ImageAsset image, boolean autoSync);
    Optional<RuntimeAssetRecord> get(ResourceLocation id);
    Optional<byte[]> readBlob(String sha256);
    List<RuntimeAssetRecord> list();
    boolean setAutoSync(ResourceLocation id, boolean value);
    boolean remove(ResourceLocation id);
    void reload();

    Path importsDirectory();
    BackendStats stats();

    record BackendStats(int assets, long indexedBytes, long memoryCacheBytes, Path root) {}
}
