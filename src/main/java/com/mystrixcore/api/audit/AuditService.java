package com.mystrixcore.api.audit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Append-only segmented JSONL audit log with bounded read memory and optional age retention. */
public final class AuditService {
    public record Entry(long timestamp, String module, String action, UUID actorUuid, String actorName,
                        String target, Map<String, String> details) {}

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);
    private volatile Path root;
    private volatile int retentionDays;
    private volatile int segmentBytes = 4 * 1024 * 1024;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    public void configure(int retentionDays, int segmentBytes) {
        this.retentionDays = Math.max(0, Math.min(36_500, retentionDays));
        this.segmentBytes = Math.max(256 * 1024, Math.min(64 * 1024 * 1024, segmentBytes));
    }

    public void attach(MinecraftServer server) {
        if (server == null) {
            root = null;
            locks.clear();
            return;
        }
        root = server.getWorldPath(LevelResource.ROOT).resolve("mystrix").resolve("audit");
        try {
            Files.createDirectories(root);
            pruneExpired();
        } catch (IOException ignored) {}
    }

    public boolean isAttached() { return root != null; }

    public void append(String module, String action, UUID actorUuid, String actorName, String target, Map<String, String> details) {
        Path base = root;
        if (base == null) return;
        String safeModule = safe(module == null ? "core" : module);
        Entry entry = new Entry(System.currentTimeMillis(), safeModule, action == null ? "unknown" : action,
            actorUuid, actorName == null ? "" : actorName, target == null ? "" : target,
            details == null ? Map.of() : Map.copyOf(details));
        Path dir = base.resolve(safeModule);
        synchronized (locks.computeIfAbsent(safeModule, ignored -> new Object())) {
            try {
                Files.createDirectories(dir);
                Path file = currentSegment(dir, entry.timestamp());
                Files.writeString(file, GSON.toJson(entry) + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {}
        }
    }

    /**
     * Returns newest lines first. It reads files backwards and never materializes a whole historical
     * segment, so an unbounded on-disk history does not become an unbounded heap allocation.
     */
    public List<String> tailRaw(String module, int maxLines) {
        Path base = root;
        if (base == null || maxLines <= 0) return List.of();
        Path dir = base.resolve(safe(module));
        if (!Files.isDirectory(dir)) return List.of();
        int wanted = Math.min(maxLines, 10_000);
        try {
            List<Path> files;
            try (var stream = Files.list(dir)) {
                files = stream.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".jsonl"))
                        .sorted(Collections.reverseOrder())
                        .toList();
            }
            List<String> result = new ArrayList<>(Math.min(wanted, 128));
            for (Path file : files) {
                readTail(file, wanted - result.size(), result);
                if (result.size() >= wanted) break;
            }
            return List.copyOf(result);
        } catch (IOException ignored) {
            return List.of();
        }
    }

    public int pruneExpired() {
        Path base = root;
        int days = retentionDays;
        if (base == null || days <= 0 || !Files.isDirectory(base)) return 0;
        long cutoff = System.currentTimeMillis() - days * 86_400_000L;
        int removed = 0;
        try (var modules = Files.list(base)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                try (var files = Files.list(module)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        try {
                            if (Files.getLastModifiedTime(file).toMillis() < cutoff && Files.deleteIfExists(file)) removed++;
                        } catch (IOException ignored) {}
                    }
                }
            }
        } catch (IOException ignored) {}
        return removed;
    }

    private Path currentSegment(Path dir, long timestamp) throws IOException {
        String day = DAY.format(Instant.ofEpochMilli(timestamp));
        int index = 0;
        while (true) {
            Path candidate = dir.resolve(day + "-" + String.format("%04d", index) + ".jsonl");
            if (!Files.exists(candidate) || Files.size(candidate) < segmentBytes) return candidate;
            index++;
        }
    }

    private static void readTail(Path file, int maxLines, List<String> out) throws IOException {
        if (maxLines <= 0) return;
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            long pointer = raf.length() - 1;
            if (pointer < 0) return;
            StringBuilder reversed = new StringBuilder();
            while (pointer >= 0 && out.size() < maxLines) {
                raf.seek(pointer--);
                int value = raf.read();
                if (value == '\n' || value == '\r') {
                    if (!reversed.isEmpty()) {
                        out.add(reverseUtf8Line(reversed));
                        reversed.setLength(0);
                    }
                } else {
                    reversed.append((char) value);
                }
            }
            if (!reversed.isEmpty() && out.size() < maxLines) out.add(reverseUtf8Line(reversed));
        }
    }

    private static String reverseUtf8Line(StringBuilder reversedBytes) {
        byte[] bytes = new byte[reversedBytes.length()];
        for (int i = 0; i < reversedBytes.length(); i++) {
            bytes[i] = (byte) reversedBytes.charAt(reversedBytes.length() - 1 - i);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String safe(String raw) {
        String value = raw == null ? "core" : raw.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return value.isBlank() ? "core" : value.substring(0, Math.min(64, value.length()));
    }
}
