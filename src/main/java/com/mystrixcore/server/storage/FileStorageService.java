package com.mystrixcore.server.storage;

import com.mystrixcore.api.storage.StorageService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/** Atomic filesystem implementation of {@link StorageService}. */
public final class FileStorageService implements StorageService {
    private static final int MAX_KEY_LENGTH = 240;
    private static final int MAX_VALUE_BYTES = 32 * 1024 * 1024;

    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private volatile Path root;

    @Override
    public void attach(MinecraftServer server) {
        if (server == null) throw new IllegalArgumentException("server");
        Path next = server.getWorldPath(LevelResource.ROOT).resolve("mystrix").resolve("data").normalize();
        try {
            Files.createDirectories(next);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot initialize Mystrix storage at " + next, e);
        }
        root = next;
    }

    @Override
    public void detach() {
        root = null;
        locks.clear();
    }

    @Override
    public boolean isAttached() {
        return root != null;
    }

    @Override
    public Optional<byte[]> read(String namespace, String key) {
        Path path = resolve(namespace, key);
        if (!Files.isRegularFile(path)) return Optional.empty();
        synchronized (lock(path)) {
            try {
                return Optional.of(Files.readAllBytes(path));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read Mystrix storage key " + namespace + ":" + key, e);
            }
        }
    }

    @Override
    public void write(String namespace, String key, byte[] data) {
        if (data == null) throw new IllegalArgumentException("data");
        if (data.length > MAX_VALUE_BYTES) throw new IllegalArgumentException("Storage value exceeds " + MAX_VALUE_BYTES + " bytes");
        Path path = resolve(namespace, key);
        synchronized (lock(path)) {
            try {
                Files.createDirectories(path.getParent());
                Path temp = path.resolveSibling(path.getFileName() + ".tmp");
                Files.write(temp, data);
                try {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Cannot write Mystrix storage key " + namespace + ":" + key, e);
            }
        }
    }

    @Override
    public boolean delete(String namespace, String key) {
        Path path = resolve(namespace, key);
        synchronized (lock(path)) {
            try {
                return Files.deleteIfExists(path);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot delete Mystrix storage key " + namespace + ":" + key, e);
            }
        }
    }

    @Override
    public List<String> list(String namespace, String prefix) {
        Path namespaceRoot = namespaceRoot(namespace);
        if (!Files.isDirectory(namespaceRoot)) return List.of();
        String normalizedPrefix = normalizeKey(prefix == null ? "" : prefix, true);
        try (Stream<Path> stream = Files.walk(namespaceRoot)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(namespaceRoot::relativize)
                    .map(path -> path.toString().replace('\\', '/'))
                    .filter(key -> normalizedPrefix.isEmpty() || key.startsWith(normalizedPrefix))
                    .sorted(Comparator.naturalOrder())
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot list Mystrix storage namespace " + namespace, e);
        }
    }

    private Path resolve(String namespace, String key) {
        Path base = namespaceRoot(namespace);
        String safeKey = normalizeKey(key, false);
        Path result = base.resolve(safeKey).normalize();
        if (!result.startsWith(base)) throw new IllegalArgumentException("Storage key escapes namespace");
        return result;
    }

    private Path namespaceRoot(String namespace) {
        Path base = root;
        if (base == null) throw new IllegalStateException("Mystrix storage is not attached to a server");
        String safeNamespace = normalizeNamespace(namespace);
        Path result = base.resolve(safeNamespace).normalize();
        if (!result.startsWith(base)) throw new IllegalArgumentException("Invalid storage namespace");
        return result;
    }

    private Object lock(Path path) {
        return locks.computeIfAbsent(path.toAbsolutePath().normalize().toString(), ignored -> new Object());
    }

    private static String normalizeNamespace(String namespace) {
        if (namespace == null) throw new IllegalArgumentException("namespace");
        String value = namespace.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Invalid storage namespace: " + namespace);
        return value;
    }

    private static String normalizeKey(String key, boolean allowEmpty) {
        if (key == null) throw new IllegalArgumentException("key");
        String value = key.trim().replace('\\', '/');
        while (value.startsWith("/")) value = value.substring(1);
        if (allowEmpty && value.isEmpty()) return "";
        if (value.isEmpty() || value.length() > MAX_KEY_LENGTH) throw new IllegalArgumentException("Invalid storage key length");
        if (value.contains("..") || value.contains("//") || !value.matches("[A-Za-z0-9_./-]+")) {
            throw new IllegalArgumentException("Invalid storage key: " + key);
        }
        return value;
    }
}
