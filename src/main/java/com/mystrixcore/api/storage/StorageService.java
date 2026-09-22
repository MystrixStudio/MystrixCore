package com.mystrixcore.api.storage;

import net.minecraft.server.MinecraftServer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/**
 * Provider-neutral persistent storage for Mystrix modules.
 *
 * <p>Keys are namespaced and intentionally opaque to Core. The default provider stores data
 * atomically under the current world, while a future provider can use SQLite without changing
 * consumers.</p>
 */
public interface StorageService {
    void attach(MinecraftServer server);
    void detach();
    boolean isAttached();

    Optional<byte[]> read(String namespace, String key);
    void write(String namespace, String key, byte[] data);
    boolean delete(String namespace, String key);
    List<String> list(String namespace, String prefix);

    default Optional<String> readUtf8(String namespace, String key) {
        return read(namespace, key).map(bytes -> new String(bytes, StandardCharsets.UTF_8));
    }

    default void writeUtf8(String namespace, String key, String text) {
        write(namespace, key, (text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
    }
}
