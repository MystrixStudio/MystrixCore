package com.mystrixcore.api.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/**
 * Small schema-migration helper over {@link StorageService}.
 *
 * <p>Documents carry a {@code _schema} integer. Migrations are explicit one-step functions, so a
 * module can evolve persisted data without coupling callers to the filesystem provider.</p>
 */
public final class VersionedJsonStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final StorageService storage;
    private final String namespace;
    private final String key;
    private final int currentSchema;
    private final Map<Integer, UnaryOperator<JsonObject>> migrations = new TreeMap<>();

    public VersionedJsonStore(StorageService storage, String namespace, String key, int currentSchema) {
        this.storage = Objects.requireNonNull(storage, "storage");
        this.namespace = Objects.requireNonNull(namespace, "namespace");
        this.key = Objects.requireNonNull(key, "key");
        if (currentSchema < 1) throw new IllegalArgumentException("currentSchema must be >= 1");
        this.currentSchema = currentSchema;
    }

    /** Registers the migration from {@code fromSchema} to {@code fromSchema + 1}. */
    public VersionedJsonStore migration(int fromSchema, UnaryOperator<JsonObject> migration) {
        if (fromSchema < 1 || fromSchema >= currentSchema) throw new IllegalArgumentException("Invalid migration schema " + fromSchema);
        if (migrations.putIfAbsent(fromSchema, Objects.requireNonNull(migration, "migration")) != null) {
            throw new IllegalStateException("Migration already registered for schema " + fromSchema);
        }
        return this;
    }

    public JsonObject loadOrCreate() {
        var raw = storage.readUtf8(namespace, key);
        if (raw.isEmpty()) {
            JsonObject created = new JsonObject();
            created.addProperty("_schema", currentSchema);
            save(created);
            return created;
        }

        JsonObject root;
        try {
            var element = JsonParser.parseString(raw.get());
            if (!element.isJsonObject()) throw new IllegalStateException("Stored JSON is not an object");
            root = element.getAsJsonObject().deepCopy();
        } catch (RuntimeException error) {
            throw new IllegalStateException("Cannot parse versioned JSON store " + namespace + ":" + key, error);
        }

        int schema = root.has("_schema") ? root.get("_schema").getAsInt() : 1;
        if (schema > currentSchema) {
            throw new IllegalStateException("Stored schema " + schema + " is newer than supported schema " + currentSchema + " for " + namespace + ":" + key);
        }
        boolean changed = !root.has("_schema");
        while (schema < currentSchema) {
            UnaryOperator<JsonObject> migration = migrations.get(schema);
            if (migration == null) {
                throw new IllegalStateException("Missing migration " + schema + " -> " + (schema + 1) + " for " + namespace + ":" + key);
            }
            root = Objects.requireNonNull(migration.apply(root.deepCopy()), "migration returned null");
            schema++;
            root.addProperty("_schema", schema);
            changed = true;
        }
        root.addProperty("_schema", currentSchema);
        if (changed) save(root);
        return root;
    }

    public void save(JsonObject root) {
        JsonObject copy = root == null ? new JsonObject() : root.deepCopy();
        copy.addProperty("_schema", currentSchema);
        storage.writeUtf8(namespace, key, GSON.toJson(copy));
    }

    public int currentSchema() { return currentSchema; }
}
