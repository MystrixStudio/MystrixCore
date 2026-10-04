package com.mystrixcore.server.assets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mystrixcore.api.assets.RuntimeAssetService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.stream.Stream;

public final class FileAssetBackend implements AssetBackend {
    public static final int MAX_ASSET_BYTES = 16 * 1024 * 1024;
    private static final long MAX_MEMORY_CACHE_BYTES = 32L * 1024L * 1024L;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<ResourceLocation, RuntimeAssetRecord> records = new ConcurrentHashMap<>();
    private final LinkedHashMap<String, byte[]> blobCache = new LinkedHashMap<>(16, 0.75f, true);
    private long blobCacheBytes;

    private volatile Path root;
    private volatile Path blobs;
    private volatile Path index;
    private volatile Path imports;

    @Override
    public void attach(MinecraftServer server) {
        if (server == null) throw new IllegalArgumentException("server");
        Path next = server.getWorldPath(LevelResource.ROOT).resolve("mystrix").resolve("assets").normalize();
        lock.writeLock().lock();
        try {
            Files.createDirectories(next);
            Files.createDirectories(next.resolve("blobs"));
            Files.createDirectories(next.resolve("index"));
            Files.createDirectories(next.resolve("imports"));
            root = next;
            blobs = next.resolve("blobs");
            index = next.resolve("index");
            imports = next.resolve("imports");
            reloadLocked();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot initialize runtime asset backend at " + next, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void detach() {
        lock.writeLock().lock();
        try {
            records.clear();
            blobCache.clear();
            blobCacheBytes = 0L;
            root = null;
            blobs = null;
            index = null;
            imports = null;
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public boolean isAttached() {
        return root != null;
    }

    @Override
    public RuntimeAssetRecord publish(RuntimeAssetService.ImageAsset image, boolean autoSync) {
        if (image == null) throw new IllegalArgumentException("image");
        byte[] bytes = image.pngBytes();
        if (bytes.length > MAX_ASSET_BYTES) {
            throw new IllegalArgumentException("Runtime asset exceeds " + MAX_ASSET_BYTES + " bytes");
        }
        PngInspector.Size actual = PngInspector.inspect(bytes);
        if (actual.width() != image.width() || actual.height() != image.height()) {
            throw new IllegalArgumentException("Declared PNG dimensions do not match content");
        }

        String sha = sha256(bytes);
        RuntimeAssetRecord record = new RuntimeAssetRecord(
                image.id(), sha, bytes.length, actual.width(), actual.height(), autoSync, System.currentTimeMillis()
        );

        lock.writeLock().lock();
        try {
            requireAttached();
            Path blob = blobPath(sha);
            if (!Files.isRegularFile(blob)) atomicWrite(blob, bytes);
            writeMetadata(record);
            RuntimeAssetRecord old = records.put(record.id(), record);
            cachePut(sha, bytes);
            if (old != null && !old.sha256().equals(sha)) garbageCollectBlob(old.sha256());
            return record;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot publish runtime asset " + image.id(), e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public Optional<RuntimeAssetRecord> get(ResourceLocation id) {
        return Optional.ofNullable(records.get(id));
    }

    @Override
    public Optional<byte[]> readBlob(String sha256) {
        if (sha256 == null || !sha256.matches("[0-9a-f]{64}")) return Optional.empty();
        lock.writeLock().lock();
        try {
            requireAttached();
            byte[] cached = blobCache.get(sha256);
            if (cached != null) return Optional.of(cached.clone());
            Path path = blobPath(sha256);
            if (!Files.isRegularFile(path)) return Optional.empty();
            byte[] bytes = Files.readAllBytes(path);
            if (!sha256(bytes).equals(sha256)) {
                throw new IllegalStateException("Runtime asset blob checksum mismatch: " + sha256);
            }
            cachePut(sha256, bytes);
            return Optional.of(bytes.clone());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read runtime asset blob " + sha256, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public List<RuntimeAssetRecord> list() {
        return records.values().stream().sorted(Comparator.comparing(r -> r.id().toString())).toList();
    }

    @Override
    public boolean setAutoSync(ResourceLocation id, boolean value) {
        lock.writeLock().lock();
        try {
            RuntimeAssetRecord old = records.get(id);
            if (old == null) return false;
            RuntimeAssetRecord next = new RuntimeAssetRecord(
                    old.id(), old.sha256(), old.byteSize(), old.width(), old.height(), value, System.currentTimeMillis()
            );
            writeMetadata(next);
            records.put(id, next);
            return true;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot update runtime asset metadata " + id, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public boolean remove(ResourceLocation id) {
        lock.writeLock().lock();
        try {
            RuntimeAssetRecord old = records.remove(id);
            if (old == null) return false;
            Files.deleteIfExists(metadataPath(id));
            pruneEmptyParents(metadataPath(id).getParent(), index);
            garbageCollectBlob(old.sha256());
            return true;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot remove runtime asset " + id, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void reload() {
        lock.writeLock().lock();
        try {
            requireAttached();
            reloadLocked();
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public Path importsDirectory() {
        Path value = imports;
        if (value == null) throw new IllegalStateException("Runtime asset backend is not attached");
        return value;
    }

    @Override
    public BackendStats stats() {
        Path base = root;
        long indexed = records.values().stream().mapToLong(RuntimeAssetRecord::byteSize).sum();
        synchronized (blobCache) {
            return new BackendStats(records.size(), indexed, blobCacheBytes, base);
        }
    }

    private void reloadLocked() {
        records.clear();
        blobCache.clear();
        blobCacheBytes = 0L;
        if (index == null || !Files.isDirectory(index)) return;
        try (Stream<Path> stream = Files.walk(index)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .forEach(path -> {
                        try {
                            RuntimeAssetRecord record = readMetadata(path);
                            if (Files.isRegularFile(blobPath(record.sha256()))) records.put(record.id(), record);
                        } catch (Exception ignored) {
                            // Invalid/stale metadata is ignored; /mystrix asset status shows only valid records.
                        }
                    });
        } catch (IOException e) {
            throw new IllegalStateException("Cannot reload runtime asset index", e);
        }
    }

    private RuntimeAssetRecord readMetadata(Path path) throws IOException {
        JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        ResourceLocation id = ResourceLocation.tryParse(json.get("id").getAsString());
        if (id == null) throw new IllegalArgumentException("Invalid runtime asset id");
        return new RuntimeAssetRecord(
                id,
                json.get("sha256").getAsString(),
                json.get("byteSize").getAsInt(),
                json.get("width").getAsInt(),
                json.get("height").getAsInt(),
                json.has("autoSync") && json.get("autoSync").getAsBoolean(),
                json.has("updatedAt") ? json.get("updatedAt").getAsLong() : 0L
        );
    }

    private void writeMetadata(RuntimeAssetRecord record) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("id", record.id().toString());
        json.addProperty("sha256", record.sha256());
        json.addProperty("byteSize", record.byteSize());
        json.addProperty("width", record.width());
        json.addProperty("height", record.height());
        json.addProperty("autoSync", record.autoSync());
        json.addProperty("updatedAt", record.updatedAtEpochMs());
        atomicWrite(metadataPath(record.id()), json.toString().getBytes(StandardCharsets.UTF_8));
    }

    private Path metadataPath(ResourceLocation id) {
        requireAttached();
        Path namespace = index.resolve(id.getNamespace()).normalize();
        Path path = namespace.resolve(id.getPath() + ".json").normalize();
        if (!path.startsWith(namespace)) throw new IllegalArgumentException("Asset id escapes metadata index");
        return path;
    }

    private Path blobPath(String sha) {
        requireAttached();
        return blobs.resolve(sha + ".png").normalize();
    }

    private void cachePut(String sha, byte[] bytes) {
        synchronized (blobCache) {
            byte[] previous = blobCache.put(sha, bytes.clone());
            if (previous != null) blobCacheBytes -= previous.length;
            blobCacheBytes += bytes.length;
            var iterator = blobCache.entrySet().iterator();
            while (blobCacheBytes > MAX_MEMORY_CACHE_BYTES && iterator.hasNext()) {
                Map.Entry<String, byte[]> entry = iterator.next();
                blobCacheBytes -= entry.getValue().length;
                iterator.remove();
            }
        }
    }

    private void garbageCollectBlob(String sha) throws IOException {
        boolean referenced = records.values().stream().anyMatch(record -> record.sha256().equals(sha));
        if (referenced) return;
        Files.deleteIfExists(blobPath(sha));
        synchronized (blobCache) {
            byte[] removed = blobCache.remove(sha);
            if (removed != null) blobCacheBytes -= removed.length;
        }
    }

    private static void atomicWrite(Path path, byte[] data) throws IOException {
        Files.createDirectories(path.getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.write(temp, data);
        try {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void pruneEmptyParents(Path start, Path stop) throws IOException {
        Path current = start;
        while (current != null && !current.equals(stop) && current.startsWith(stop)) {
            try (Stream<Path> children = Files.list(current)) {
                if (children.findAny().isPresent()) break;
            }
            Files.deleteIfExists(current);
            current = current.getParent();
        }
    }

    public static String sha256(byte[] bytes) {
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

    private void requireAttached() {
        if (root == null || blobs == null || index == null || imports == null) {
            throw new IllegalStateException("Runtime asset backend is not attached");
        }
    }
}
