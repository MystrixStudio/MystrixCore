package com.mystrixcore.server.assets;

import com.mystrixcore.api.assets.RuntimeAssetService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ServerRuntimeAssetService implements RuntimeAssetService {
    private final FileAssetBackend backend = new FileAssetBackend();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "MystrixAssets-IO");
        thread.setDaemon(true);
        return thread;
    });

    public void attach(MinecraftServer server) {
        backend.attach(server);
    }

    public void detach() {
        backend.detach();
    }

    public boolean isAttached() {
        return backend.isAttached();
    }

    @Override
    public CompletableFuture<PublishedAsset> publishPng(ImageAsset image) {
        boolean preserveAutoSync = backend.get(image.id()).map(RuntimeAssetRecord::autoSync).orElse(false);
        return CompletableFuture.supplyAsync(() -> {
            RuntimeAssetRecord record = backend.publish(image, preserveAutoSync);
            return new PublishedAsset(record.id(), record.sha256());
        }, io);
    }

    public CompletableFuture<RuntimeAssetRecord> importPng(ResourceLocation id, String relativeFile, boolean autoSync) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Path file = resolveImport(relativeFile);
                byte[] bytes = Files.readAllBytes(file);
                if (bytes.length > FileAssetBackend.MAX_ASSET_BYTES) {
                    throw new IllegalArgumentException("Asset exceeds " + FileAssetBackend.MAX_ASSET_BYTES + " bytes");
                }
                PngInspector.Size size = PngInspector.inspect(bytes);
                ImageAsset image = new ImageAsset(id.getNamespace(), id.getPath(), bytes, size.width(), size.height());
                return backend.publish(image, autoSync);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot import runtime asset " + relativeFile, e);
            }
        }, io);
    }

    @Override
    public Optional<PublishedAsset> get(ResourceLocation id) {
        return backend.get(id).map(record -> new PublishedAsset(record.id(), record.sha256()));
    }

    public Optional<RuntimeAssetRecord> record(ResourceLocation id) {
        return backend.get(id);
    }

    public Optional<byte[]> read(ResourceLocation id) {
        return backend.get(id).flatMap(record -> backend.readBlob(record.sha256()));
    }

    public Optional<byte[]> readBySha(String sha256) {
        return backend.readBlob(sha256);
    }

    public List<RuntimeAssetRecord> listRecords() {
        return backend.list();
    }

    public boolean setAutoSync(ResourceLocation id, boolean value) {
        return backend.setAutoSync(id, value);
    }

    @Override
    public boolean remove(ResourceLocation id) {
        return backend.remove(id);
    }

    public void reload() {
        backend.reload();
    }

    public Path importsDirectory() {
        return backend.importsDirectory();
    }

    public AssetBackend.BackendStats stats() {
        return backend.stats();
    }

    private Path resolveImport(String relativeFile) {
        if (relativeFile == null) throw new IllegalArgumentException("file");
        String value = relativeFile.trim().replace('\\', '/');
        while (value.startsWith("/")) value = value.substring(1);
        if (value.isBlank() || value.length() > 240 || value.contains("..") || !value.matches("[A-Za-z0-9_./ -]+")) {
            throw new IllegalArgumentException("Invalid import file path");
        }
        Path base = backend.importsDirectory().toAbsolutePath().normalize();
        Path result = base.resolve(value).normalize();
        if (!result.startsWith(base)) throw new IllegalArgumentException("Import path escapes imports directory");
        if (!Files.isRegularFile(result)) throw new IllegalArgumentException("Import file not found: " + result);
        return result;
    }
}
