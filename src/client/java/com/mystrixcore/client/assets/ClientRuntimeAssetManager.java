package com.mystrixcore.client.assets;

import com.mojang.blaze3d.platform.NativeImage;
import com.mystrixcore.MystrixCore;
import com.mystrixcore.assets.network.AssetPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;

public final class ClientRuntimeAssetManager {
    private static final int MAX_ASSET_BYTES = 16 * 1024 * 1024;
    private static final Map<ResourceLocation, AssetPayloads.ManifestS2C> MANIFESTS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Assembly> ASSEMBLIES = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, String> READY_SHA = new ConcurrentHashMap<>();

    private ClientRuntimeAssetManager() {}

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(AssetPayloads.ManifestS2C.TYPE, (payload, context) ->
                context.client().execute(() -> handleManifest(payload)));

        ClientPlayNetworking.registerGlobalReceiver(AssetPayloads.ChunkS2C.TYPE, (payload, context) ->
                context.client().execute(() -> handleChunk(payload)));

        ClientPlayNetworking.registerGlobalReceiver(AssetPayloads.RemoveS2C.TYPE, (payload, context) ->
                context.client().execute(() -> handleRemove(payload)));
    }

    public static boolean isReady(ResourceLocation id) {
        return id != null && READY_SHA.containsKey(id);
    }

    public static Optional<ResourceLocation> texture(ResourceLocation id) {
        return isReady(id) ? Optional.of(id) : Optional.empty();
    }

    public static Optional<String> sha256(ResourceLocation id) {
        return Optional.ofNullable(READY_SHA.get(id));
    }

    public static void clearSession() {
        Minecraft client = Minecraft.getInstance();
        for (ResourceLocation id : READY_SHA.keySet()) {
            client.getTextureManager().release(id);
        }
        MANIFESTS.clear();
        ASSEMBLIES.clear();
        READY_SHA.clear();
    }

    private static void handleManifest(AssetPayloads.ManifestS2C manifest) {
        if (!validManifest(manifest)) {
            sendAck(manifest.id(), manifest.sha256(), AssetPayloads.AckStatus.REJECTED, new int[0]);
            return;
        }

        AssetPayloads.ManifestS2C previous = MANIFESTS.put(manifest.id(), manifest);
        ASSEMBLIES.remove(manifest.id());

        String ready = READY_SHA.get(manifest.id());
        if (ready != null && ready.equals(manifest.sha256()) && !manifest.force()) {
            sendAck(manifest.id(), manifest.sha256(), AssetPayloads.AckStatus.READY, new int[0]);
            return;
        }

        if (previous != null && !previous.sha256().equals(manifest.sha256())) {
            releaseTexture(manifest.id());
        }

        Path cache = cacheFile(manifest.sha256());
        if (manifest.force()) {
            releaseTexture(manifest.id());
            try { Files.deleteIfExists(cache); } catch (IOException ignored) {}
        }

        if (!manifest.force() && Files.isRegularFile(cache)) {
            CompletableFuture.supplyAsync(() -> readVerifiedCache(cache, manifest))
                    .thenAccept(bytes -> Minecraft.getInstance().execute(() -> {
                        AssetPayloads.ManifestS2C current = MANIFESTS.get(manifest.id());
                        if (current == null || !current.sha256().equals(manifest.sha256())) return;
                        if (bytes != null) {
                            registerTextureAsync(manifest, bytes);
                        } else {
                            request(manifest);
                        }
                    }));
            return;
        }

        request(manifest);
    }

    private static void handleChunk(AssetPayloads.ChunkS2C chunk) {
        AssetPayloads.ManifestS2C manifest = MANIFESTS.get(chunk.id());
        if (manifest == null || !manifest.sha256().equals(chunk.sha256()) || manifest.totalChunks() != chunk.totalChunks()) {
            sendAck(chunk.id(), chunk.sha256(), AssetPayloads.AckStatus.REJECTED, new int[0]);
            return;
        }

        CRC32 crc = new CRC32();
        byte[] data = chunk.data();
        crc.update(data);
        if (crc.getValue() != chunk.crc32()) {
            sendAck(chunk.id(), chunk.sha256(), AssetPayloads.AckStatus.NACK, new int[] {chunk.index()});
            return;
        }

        Assembly assembly = ASSEMBLIES.compute(chunk.id(), (id, existing) -> {
            if (existing == null || !existing.sha256.equals(chunk.sha256()) || existing.totalChunks != chunk.totalChunks()) {
                return new Assembly(chunk.sha256(), chunk.totalChunks(), manifest.byteSize());
            }
            return existing;
        });

        boolean complete;
        synchronized (assembly) {
            if (assembly.chunks[chunk.index()] == null) {
                assembly.chunks[chunk.index()] = data;
                assembly.received++;
            }
            complete = assembly.received == assembly.totalChunks && !assembly.finalizing;
            if (complete) assembly.finalizing = true;
        }

        if (!complete) return;

        CompletableFuture.supplyAsync(() -> assembleAndVerify(manifest, assembly))
                .thenAccept(bytes -> Minecraft.getInstance().execute(() -> {
                    AssetPayloads.ManifestS2C current = MANIFESTS.get(manifest.id());
                    if (current == null || !current.sha256().equals(manifest.sha256())) return;
                    if (bytes == null) {
                        ASSEMBLIES.remove(manifest.id());
                        sendAck(manifest.id(), manifest.sha256(), AssetPayloads.AckStatus.NACK, new int[0]);
                        return;
                    }
                    writeCacheAsync(manifest.sha256(), bytes);
                    registerTextureAsync(manifest, bytes);
                }));
    }

    private static void handleRemove(AssetPayloads.RemoveS2C payload) {
        String current = READY_SHA.get(payload.id());
        releaseTexture(payload.id());
        MANIFESTS.remove(payload.id());
        ASSEMBLIES.remove(payload.id());

        if (payload.purgeCache()) {
            String sha = !payload.sha256().isBlank() ? payload.sha256() : current;
            if (sha != null && sha.matches("[0-9a-f]{64}")) {
                CompletableFuture.runAsync(() -> {
                    try { Files.deleteIfExists(cacheFile(sha)); } catch (IOException ignored) {}
                });
            }
        }
    }

    private static void request(AssetPayloads.ManifestS2C manifest) {
        ASSEMBLIES.put(manifest.id(), new Assembly(manifest.sha256(), manifest.totalChunks(), manifest.byteSize()));
        if (ClientPlayNetworking.canSend(AssetPayloads.RequestC2S.TYPE)) {
            ClientPlayNetworking.send(new AssetPayloads.RequestC2S(manifest.id(), manifest.sha256()));
        }
    }

    private static byte[] readVerifiedCache(Path cache, AssetPayloads.ManifestS2C manifest) {
        try {
            byte[] bytes = Files.readAllBytes(cache);
            if (bytes.length != manifest.byteSize()) return null;
            return sha256(bytes).equals(manifest.sha256()) ? bytes : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static byte[] assembleAndVerify(AssetPayloads.ManifestS2C manifest, Assembly assembly) {
        try {
            byte[] out = new byte[assembly.expectedBytes];
            int offset = 0;
            synchronized (assembly) {
                for (int i = 0; i < assembly.chunks.length; i++) {
                    byte[] chunk = assembly.chunks[i];
                    if (chunk == null) return null;
                    if (offset + chunk.length > out.length) return null;
                    System.arraycopy(chunk, 0, out, offset, chunk.length);
                    offset += chunk.length;
                }
            }
            if (offset != out.length) return null;
            if (!sha256(out).equals(manifest.sha256())) return null;
            return out;
        } catch (Throwable error) {
            MystrixCore.LOGGER.warn("Failed to assemble runtime asset {}", manifest.id(), error);
            return null;
        }
    }

    private static void registerTextureAsync(AssetPayloads.ManifestS2C manifest, byte[] bytes) {
        CompletableFuture.supplyAsync(() -> {
            try {
                NativeImage image = NativeImage.read(bytes);
                if (image.getWidth() != manifest.width() || image.getHeight() != manifest.height()) {
                    image.close();
                    return null;
                }
                return image;
            } catch (IOException | RuntimeException error) {
                MystrixCore.LOGGER.warn("Failed to decode runtime PNG {}", manifest.id(), error);
                return null;
            }
        }).thenAccept(image -> Minecraft.getInstance().execute(() -> {
            AssetPayloads.ManifestS2C current = MANIFESTS.get(manifest.id());
            if (current == null || !current.sha256().equals(manifest.sha256())) {
                if (image != null) image.close();
                return;
            }
            if (image == null) {
                sendAck(manifest.id(), manifest.sha256(), AssetPayloads.AckStatus.REJECTED, new int[0]);
                return;
            }
            try {
                DynamicTexture texture = new DynamicTexture(image);
                Minecraft.getInstance().getTextureManager().register(manifest.id(), texture);
                READY_SHA.put(manifest.id(), manifest.sha256());
                ASSEMBLIES.remove(manifest.id());
                sendAck(manifest.id(), manifest.sha256(), AssetPayloads.AckStatus.READY, new int[0]);
            } catch (Throwable error) {
                image.close();
                MystrixCore.LOGGER.error("Failed to register runtime texture {}", manifest.id(), error);
                sendAck(manifest.id(), manifest.sha256(), AssetPayloads.AckStatus.REJECTED, new int[0]);
            }
        }));
    }

    private static void releaseTexture(ResourceLocation id) {
        READY_SHA.remove(id);
        try {
            Minecraft.getInstance().getTextureManager().release(id);
        } catch (Throwable ignored) {}
    }

    private static void writeCacheAsync(String sha, byte[] bytes) {
        CompletableFuture.runAsync(() -> {
            try {
                Path target = cacheFile(sha);
                Files.createDirectories(target.getParent());
                Path temp = target.resolveSibling(target.getFileName() + ".tmp");
                Files.write(temp, bytes);
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException error) {
                MystrixCore.LOGGER.warn("Could not persist runtime asset cache {}", sha, error);
            }
        });
    }

    private static Path cacheFile(String sha) {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("mystrix")
                .resolve("cache")
                .resolve("assets")
                .resolve("blobs")
                .resolve(sha + ".png")
                .normalize();
    }

    private static boolean validManifest(AssetPayloads.ManifestS2C manifest) {
        return manifest.byteSize() > 0
                && manifest.byteSize() <= MAX_ASSET_BYTES
                && manifest.width() > 0 && manifest.width() <= 4096
                && manifest.height() > 0 && manifest.height() <= 4096
                && manifest.chunkSize() > 0 && manifest.chunkSize() <= AssetPayloads.MAX_CHUNK_BYTES
                && manifest.totalChunks() > 0
                && manifest.totalChunks() <= 512;
    }

    private static void sendAck(ResourceLocation id, String sha, AssetPayloads.AckStatus status, int[] missing) {
        if (ClientPlayNetworking.canSend(AssetPayloads.AckC2S.TYPE)) {
            ClientPlayNetworking.send(new AssetPayloads.AckC2S(id, sha, status, missing));
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] result = digest.digest(bytes);
            StringBuilder out = new StringBuilder(64);
            for (byte value : result) out.append(String.format("%02x", value & 0xFF));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static final class Assembly {
        private final String sha256;
        private final int totalChunks;
        private final int expectedBytes;
        private final byte[][] chunks;
        private int received;
        private boolean finalizing;

        private Assembly(String sha256, int totalChunks, int expectedBytes) {
            this.sha256 = sha256;
            this.totalChunks = totalChunks;
            this.expectedBytes = expectedBytes;
            this.chunks = new byte[totalChunks][];
        }
    }
}
