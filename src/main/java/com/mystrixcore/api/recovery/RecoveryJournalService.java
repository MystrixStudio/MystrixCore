package com.mystrixcore.api.recovery;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mystrixcore.api.storage.StorageService;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Crash-safe journal for temporary editor/session state.
 *
 * <p>Core stores an opaque JSON payload; the owning module remains responsible for serializing and
 * restoring its own inventory, region draft or other state. Entries are written before destructive
 * session changes and removed only after successful restoration/commit.</p>
 */
public final class RecoveryJournalService {
    public record Entry(String module, UUID playerUuid, String type, long createdAt, long updatedAt, JsonObject payload) {}

    private static final Gson GSON = new Gson();
    private static final String NAMESPACE = "recovery";
    private final StorageService storage;
    private volatile int maxPayloadBytes = 8 * 1024 * 1024;

    public RecoveryJournalService(StorageService storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    public void setMaxPayloadBytes(int bytes) {
        maxPayloadBytes = Math.max(4_096, Math.min(32 * 1024 * 1024, bytes));
    }

    public Entry begin(String module, UUID playerUuid, String type, JsonObject payload) {
        String safeModule = normalizeModule(module);
        Objects.requireNonNull(playerUuid, "playerUuid");
        String safeType = normalizeType(type);
        JsonObject copy = payload == null ? new JsonObject() : payload.deepCopy();
        long now = System.currentTimeMillis();
        Entry entry = new Entry(safeModule, playerUuid, safeType, now, now, copy);
        write(entry);
        return entry;
    }

    public Optional<Entry> find(String module, UUID playerUuid) {
        String key = key(normalizeModule(module), Objects.requireNonNull(playerUuid, "playerUuid"));
        return storage.readUtf8(NAMESPACE, key).map(this::decode);
    }

    public Entry update(String module, UUID playerUuid, JsonObject payload) {
        Entry old = find(module, playerUuid).orElseThrow(() -> new IllegalStateException("No recovery entry for " + module + "/" + playerUuid));
        Entry next = new Entry(old.module(), old.playerUuid(), old.type(), old.createdAt(), System.currentTimeMillis(),
                payload == null ? new JsonObject() : payload.deepCopy());
        write(next);
        return next;
    }

    public boolean complete(String module, UUID playerUuid) {
        return storage.delete(NAMESPACE, key(normalizeModule(module), Objects.requireNonNull(playerUuid, "playerUuid")));
    }

    public List<UUID> playersWithRecovery(String module) {
        String safeModule = normalizeModule(module);
        return storage.list(NAMESPACE, safeModule + "/").stream()
                .map(path -> path.substring((safeModule + "/").length()))
                .filter(path -> path.endsWith(".json"))
                .map(path -> path.substring(0, path.length() - 5))
                .map(raw -> {
                    try { return UUID.fromString(raw); } catch (IllegalArgumentException ignored) { return null; }
                })
                .filter(Objects::nonNull)
                .toList();
    }

    private void write(Entry entry) {
        String json = GSON.toJson(entry);
        if (json.getBytes(StandardCharsets.UTF_8).length > maxPayloadBytes) {
            throw new IllegalArgumentException("Recovery payload exceeds " + maxPayloadBytes + " bytes");
        }
        storage.writeUtf8(NAMESPACE, key(entry.module(), entry.playerUuid()), json);
    }

    private Entry decode(String json) {
        JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
        String module = normalizeModule(obj.get("module").getAsString());
        UUID player = UUID.fromString(obj.get("playerUuid").getAsString());
        String type = normalizeType(obj.get("type").getAsString());
        long created = obj.get("createdAt").getAsLong();
        long updated = obj.get("updatedAt").getAsLong();
        JsonObject payload = obj.has("payload") && obj.get("payload").isJsonObject()
                ? obj.getAsJsonObject("payload").deepCopy() : new JsonObject();
        return new Entry(module, player, type, created, updated, payload);
    }

    private static String key(String module, UUID playerUuid) {
        return module + "/" + playerUuid + ".json";
    }

    private static String normalizeModule(String module) {
        if (module == null) throw new IllegalArgumentException("module");
        String value = module.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Invalid module id: " + module);
        return value;
    }

    private static String normalizeType(String type) {
        if (type == null) return "session";
        String value = type.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Invalid recovery type: " + type);
        return value;
    }
}
