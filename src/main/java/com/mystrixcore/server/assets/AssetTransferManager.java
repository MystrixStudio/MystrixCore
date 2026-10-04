package com.mystrixcore.server.assets;

import com.mystrixcore.MystrixCore;
import com.mystrixcore.api.MystrixCoreApi;
import com.mystrixcore.assets.network.AssetPayloads;
import com.mystrixcore.scheduler.CoreSchedulerService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;

public final class AssetTransferManager {
    public static final int CHUNK_SIZE = 48 * 1024;
    private static final int CHUNKS_PER_BURST = 4;
    private static final int MAX_ACTIVE_PER_PLAYER = 4;
    private static final int MAX_RETRIES = 3;
    private static final long MIN_REQUEST_INTERVAL_NANOS = 250_000_000L;
    private static final int SESSION_TIMEOUT_TICKS = 20 * 30;

    private static final Map<TransferKey, TransferSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<TransferKey, Long> LAST_REQUEST = new ConcurrentHashMap<>();

    private static final AtomicLong manifestsSent = new AtomicLong();
    private static final AtomicLong chunksSent = new AtomicLong();
    private static final AtomicLong bytesSent = new AtomicLong();
    private static final AtomicLong readyAcks = new AtomicLong();
    private static final AtomicLong nackAcks = new AtomicLong();
    private static final AtomicLong rejectedRequests = new AtomicLong();

    private AssetTransferManager() {}

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(AssetPayloads.RequestC2S.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleRequest(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(AssetPayloads.AckC2S.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleAck(player, payload));
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> clearPlayer(handler.player.getUUID()));
    }

    public static void syncAutoAssetsTo(ServerPlayer player) {
        ServerRuntimeAssetService service = MystrixCoreApi.serverRuntimeAssets();
        if (!service.isAttached()) return;
        for (RuntimeAssetRecord record : service.listRecords()) {
            if (record.autoSync()) sendManifest(player, record, false);
        }
    }

    public static boolean sendManifest(ServerPlayer player, ResourceLocation id, boolean force) {
        Optional<RuntimeAssetRecord> record = MystrixCoreApi.serverRuntimeAssets().record(id);
        if (record.isEmpty()) return false;
        sendManifest(player, record.get(), force);
        return true;
    }

    public static int sendManifest(Collection<ServerPlayer> players, ResourceLocation id, boolean force) {
        Optional<RuntimeAssetRecord> record = MystrixCoreApi.serverRuntimeAssets().record(id);
        if (record.isEmpty()) return 0;
        int sent = 0;
        for (ServerPlayer player : players) {
            if (sendManifest(player, record.get(), force)) sent++;
        }
        return sent;
    }

    public static int broadcastManifest(MinecraftServer server, ResourceLocation id, boolean force) {
        if (server == null) return 0;
        return sendManifest(server.getPlayerList().getPlayers(), id, force);
    }

    public static int removeFromClients(Collection<ServerPlayer> players, ResourceLocation id, String sha256, boolean purgeCache) {
        int sent = 0;
        for (ServerPlayer player : players) {
            if (!ServerPlayNetworking.canSend(player, AssetPayloads.RemoveS2C.TYPE)) continue;
            ServerPlayNetworking.send(player, new AssetPayloads.RemoveS2C(id, sha256, purgeCache));
            sent++;
        }
        return sent;
    }

    public static void clearPlayer(UUID player) {
        if (player == null) return;
        List<TransferKey> keys = SESSIONS.keySet().stream().filter(key -> key.player().equals(player)).toList();
        for (TransferKey key : keys) {
            SESSIONS.remove(key);
            LAST_REQUEST.remove(key);
            CoreSchedulerService.cancel(taskKey(key));
            CoreSchedulerService.cancel(timeoutKey(key));
        }
    }

    public static void clearAll() {
        for (TransferKey key : List.copyOf(SESSIONS.keySet())) {
            CoreSchedulerService.cancel(taskKey(key));
            CoreSchedulerService.cancel(timeoutKey(key));
        }
        SESSIONS.clear();
        LAST_REQUEST.clear();
        manifestsSent.set(0L);
        chunksSent.set(0L);
        bytesSent.set(0L);
        readyAcks.set(0L);
        nackAcks.set(0L);
        rejectedRequests.set(0L);
    }

    public static TransferStats stats() {
        return new TransferStats(
                SESSIONS.size(),
                manifestsSent.get(),
                chunksSent.get(),
                bytesSent.get(),
                readyAcks.get(),
                nackAcks.get(),
                rejectedRequests.get()
        );
    }

    private static boolean sendManifest(ServerPlayer player, RuntimeAssetRecord record, boolean force) {
        if (player == null || record == null || !ServerPlayNetworking.canSend(player, AssetPayloads.ManifestS2C.TYPE)) return false;
        int totalChunks = Math.max(1, (record.byteSize() + CHUNK_SIZE - 1) / CHUNK_SIZE);
        ServerPlayNetworking.send(player, new AssetPayloads.ManifestS2C(
                record.id(),
                record.sha256(),
                record.byteSize(),
                record.width(),
                record.height(),
                CHUNK_SIZE,
                totalChunks,
                force
        ));
        manifestsSent.incrementAndGet();
        return true;
    }

    private static void handleRequest(ServerPlayer player, AssetPayloads.RequestC2S request) {
        if (player == null) return;
        TransferKey key = new TransferKey(player.getUUID(), request.id());
        long now = System.nanoTime();
        Long previous = LAST_REQUEST.put(key, now);
        if (previous != null && now - previous < MIN_REQUEST_INTERVAL_NANOS) {
            rejectedRequests.incrementAndGet();
            return;
        }

        long activeForPlayer = SESSIONS.keySet().stream().filter(k -> k.player().equals(player.getUUID())).count();
        if (!SESSIONS.containsKey(key) && activeForPlayer >= MAX_ACTIVE_PER_PLAYER) {
            rejectedRequests.incrementAndGet();
            return;
        }

        ServerRuntimeAssetService service = MystrixCoreApi.serverRuntimeAssets();
        Optional<RuntimeAssetRecord> recordOpt = service.record(request.id());
        if (recordOpt.isEmpty() || !recordOpt.get().sha256().equals(request.sha256())) {
            rejectedRequests.incrementAndGet();
            return;
        }
        RuntimeAssetRecord record = recordOpt.get();
        Optional<byte[]> bytesOpt = service.readBySha(record.sha256());
        if (bytesOpt.isEmpty()) {
            rejectedRequests.incrementAndGet();
            return;
        }

        byte[] bytes = bytesOpt.get();
        int total = Math.max(1, (bytes.length + CHUNK_SIZE - 1) / CHUNK_SIZE);
        int[] indices = new int[total];
        for (int i = 0; i < total; i++) indices[i] = i;
        TransferSession session = new TransferSession(record, bytes, indices, 0, 0);
        SESSIONS.put(key, session);
        scheduleBurst(key, 1);
    }

    private static void handleAck(ServerPlayer player, AssetPayloads.AckC2S ack) {
        TransferKey key = new TransferKey(player.getUUID(), ack.id());
        TransferSession session = SESSIONS.get(key);
        if (session == null || !session.record.sha256().equals(ack.sha256())) return;

        switch (ack.status()) {
            case READY -> {
                readyAcks.incrementAndGet();
                finishSession(key);
            }
            case REJECTED -> {
                rejectedRequests.incrementAndGet();
                finishSession(key);
            }
            case NACK -> {
                nackAcks.incrementAndGet();
                if (session.retries >= MAX_RETRIES) {
                    finishSession(key);
                    return;
                }
                int[] missing = sanitizeMissing(ack.missingChunks(), session.totalChunks());
                if (missing.length == 0) {
                    missing = new int[session.totalChunks()];
                    for (int i = 0; i < missing.length; i++) missing[i] = i;
                }
                SESSIONS.put(key, new TransferSession(session.record, session.bytes, missing, 0, session.retries + 1));
                scheduleBurst(key, 1);
            }
        }
    }

    private static void scheduleBurst(TransferKey key, int delayTicks) {
        CoreSchedulerService.scheduleUnique(taskKey(key), Math.max(1, delayTicks), () -> sendBurst(key));
        CoreSchedulerService.scheduleUnique(timeoutKey(key), SESSION_TIMEOUT_TICKS, () -> finishSession(key));
    }

    private static void sendBurst(TransferKey key) {
        TransferSession session = SESSIONS.get(key);
        if (session == null) return;
        MinecraftServer server = CoreSchedulerService.server();
        if (server == null) {
            finishSession(key);
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(key.player());
        if (player == null || !ServerPlayNetworking.canSend(player, AssetPayloads.ChunkS2C.TYPE)) {
            finishSession(key);
            return;
        }

        int cursor = session.cursor;
        int end = Math.min(session.indices.length, cursor + CHUNKS_PER_BURST);
        for (int i = cursor; i < end; i++) {
            int chunkIndex = session.indices[i];
            int start = chunkIndex * CHUNK_SIZE;
            int finish = Math.min(session.bytes.length, start + CHUNK_SIZE);
            if (start < 0 || start >= finish || finish > session.bytes.length) continue;
            byte[] chunk = Arrays.copyOfRange(session.bytes, start, finish);
            CRC32 crc = new CRC32();
            crc.update(chunk);
            ServerPlayNetworking.send(player, new AssetPayloads.ChunkS2C(
                    session.record.id(),
                    session.record.sha256(),
                    chunkIndex,
                    session.totalChunks(),
                    crc.getValue(),
                    chunk
            ));
            chunksSent.incrementAndGet();
            bytesSent.addAndGet(chunk.length);
        }

        if (end < session.indices.length) {
            SESSIONS.put(key, new TransferSession(session.record, session.bytes, session.indices, end, session.retries));
            scheduleBurst(key, 1);
        } else {
            // Keep the completed session only until READY/NACK or timeout, so NACK can selectively resend.
            SESSIONS.put(key, new TransferSession(session.record, session.bytes, session.indices, end, session.retries));
            CoreSchedulerService.cancel(taskKey(key));
            CoreSchedulerService.scheduleUnique(timeoutKey(key), SESSION_TIMEOUT_TICKS, () -> finishSession(key));
        }
    }

    private static int[] sanitizeMissing(int[] raw, int total) {
        if (raw == null || raw.length == 0) return new int[0];
        return Arrays.stream(raw)
                .filter(index -> index >= 0 && index < total)
                .distinct()
                .sorted()
                .limit(AssetPayloads.MAX_MISSING_CHUNKS)
                .toArray();
    }

    private static void finishSession(TransferKey key) {
        SESSIONS.remove(key);
        CoreSchedulerService.cancel(taskKey(key));
        CoreSchedulerService.cancel(timeoutKey(key));
    }

    private static String taskKey(TransferKey key) {
        return "mystrixcore:asset:tx:" + key.player() + ":" + Integer.toHexString(key.id().hashCode());
    }

    private static String timeoutKey(TransferKey key) {
        return "mystrixcore:asset:timeout:" + key.player() + ":" + Integer.toHexString(key.id().hashCode());
    }

    private record TransferKey(UUID player, ResourceLocation id) {}

    private static final class TransferSession {
        private final RuntimeAssetRecord record;
        private final byte[] bytes;
        private final int[] indices;
        private final int cursor;
        private final int retries;

        private TransferSession(RuntimeAssetRecord record, byte[] bytes, int[] indices, int cursor, int retries) {
            this.record = record;
            this.bytes = bytes;
            this.indices = indices;
            this.cursor = cursor;
            this.retries = retries;
        }

        private int totalChunks() {
            return Math.max(1, (bytes.length + CHUNK_SIZE - 1) / CHUNK_SIZE);
        }
    }

    public record TransferStats(
            int activeSessions,
            long manifestsSent,
            long chunksSent,
            long bytesSent,
            long readyAcks,
            long nackAcks,
            long rejectedRequests
    ) {}
}
