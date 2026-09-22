package com.mystrixcore.api.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mystrixcore.MystrixCore;
import com.mystrixcore.scheduler.CoreSchedulerService;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** Global MystrixCore configuration with safe hot-reload for runtime tunables. */
public final class CoreConfigService {
    public static final class Config {
        public String defaultLanguage = "es_es";
        public Scheduler scheduler = new Scheduler();
        public Network network = new Network();
        public Audit audit = new Audit();
        public Recovery recovery = new Recovery();

        public static final class Scheduler {
            /** Safety cap for due tasks executed by the one central scheduler during one server tick. */
            public int maxTasksPerTick = 4096;
        }

        public static final class Network {
            /** Logical payload cap below the hard codec ceiling. */
            public int maxJsonBytes = 131_072;
            /** Default per-player/action cooldown. Individual handlers may override it. */
            public int defaultC2SMinIntervalMs = 0;
        }

        public static final class Audit {
            /** 0 means no age-based deletion. */
            public int retentionDays = 0;
            public int segmentBytes = 4 * 1024 * 1024;
        }

        public static final class Recovery {
            public int maxPayloadBytes = 8 * 1024 * 1024;
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private final Path file;
    private volatile Config config = sanitize(new Config());

    public CoreConfigService() {
        file = FabricLoader.getInstance().getConfigDir().resolve("mystrix").resolve("core.json");
    }

    public synchronized Config reload() {
        Config loaded = null;
        try {
            if (Files.isRegularFile(file)) {
                loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Config.class);
            }
        } catch (Exception error) {
            MystrixCore.LOGGER.error("Could not read MystrixCore config {}; keeping safe defaults", file, error);
            try {
                if (Files.isRegularFile(file)) {
                    Path backup = file.resolveSibling("core.broken-" + System.currentTimeMillis() + ".json");
                    Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                    MystrixCore.LOGGER.warn("Backed up invalid MystrixCore config to {}", backup);
                }
            } catch (IOException ignored) {}
        }
        config = sanitize(loaded == null ? new Config() : loaded);
        apply(config);
        saveDefaultsIfNeeded();
        return config;
    }

    public Config snapshot() {
        // Gson round-trip provides a detached object and keeps callers from mutating live configuration.
        return GSON.fromJson(GSON.toJson(config), Config.class);
    }

    public Path file() { return file; }

    private void apply(Config value) {
        CoreSchedulerService.setMaxTasksPerTick(value.scheduler.maxTasksPerTick);
    }

    private void saveDefaultsIfNeeded() {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(config), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException error) {
            MystrixCore.LOGGER.error("Could not write MystrixCore config {}", file, error);
        }
    }

    private static Config sanitize(Config value) {
        if (value.defaultLanguage == null || !value.defaultLanguage.toLowerCase(Locale.ROOT).matches("[a-z]{2}_[a-z]{2}")) {
            value.defaultLanguage = "es_es";
        } else {
            value.defaultLanguage = value.defaultLanguage.toLowerCase(Locale.ROOT);
        }
        if (value.scheduler == null) value.scheduler = new Config.Scheduler();
        if (value.network == null) value.network = new Config.Network();
        if (value.audit == null) value.audit = new Config.Audit();
        if (value.recovery == null) value.recovery = new Config.Recovery();

        value.scheduler.maxTasksPerTick = clamp(value.scheduler.maxTasksPerTick, 64, 100_000);
        value.network.maxJsonBytes = clamp(value.network.maxJsonBytes, 1_024, 262_144);
        value.network.defaultC2SMinIntervalMs = clamp(value.network.defaultC2SMinIntervalMs, 0, 60_000);
        value.audit.retentionDays = clamp(value.audit.retentionDays, 0, 36_500);
        value.audit.segmentBytes = clamp(value.audit.segmentBytes, 256 * 1024, 64 * 1024 * 1024);
        value.recovery.maxPayloadBytes = clamp(value.recovery.maxPayloadBytes, 4_096, 32 * 1024 * 1024);
        return value;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
