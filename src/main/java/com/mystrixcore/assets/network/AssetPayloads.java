package com.mystrixcore.assets.network;

import com.mystrixcore.MystrixCore;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

public final class AssetPayloads {
    public static final int MAX_CHUNK_BYTES = 64 * 1024;
    public static final int MAX_MISSING_CHUNKS = 512;

    private AssetPayloads() {}

    private static String normalizeSha(String raw) {
        if (raw == null) throw new IllegalArgumentException("sha256");
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (!value.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid SHA-256");
        return value;
    }

    private static void writeIdSha(RegistryFriendlyByteBuf buf, ResourceLocation id, String sha) {
        buf.writeResourceLocation(id);
        buf.writeUtf(sha, 64);
    }

    public record ManifestS2C(
            ResourceLocation id,
            String sha256,
            int byteSize,
            int width,
            int height,
            int chunkSize,
            int totalChunks,
            boolean force
    ) implements CustomPacketPayload {
        public static final Type<ManifestS2C> TYPE = new Type<>(MystrixCore.id("asset_manifest"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ManifestS2C> CODEC = StreamCodec.of(
                (buf, p) -> {
                    writeIdSha(buf, p.id, p.sha256);
                    buf.writeVarInt(p.byteSize);
                    buf.writeVarInt(p.width);
                    buf.writeVarInt(p.height);
                    buf.writeVarInt(p.chunkSize);
                    buf.writeVarInt(p.totalChunks);
                    buf.writeBoolean(p.force);
                },
                buf -> new ManifestS2C(
                        buf.readResourceLocation(),
                        buf.readUtf(64),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readBoolean()
                )
        );

        public ManifestS2C {
            Objects.requireNonNull(id, "id");
            sha256 = normalizeSha(sha256);
            if (byteSize < 1 || width < 1 || height < 1 || chunkSize < 1 || totalChunks < 1) {
                throw new IllegalArgumentException("Invalid asset manifest");
            }
            if (chunkSize > MAX_CHUNK_BYTES) throw new IllegalArgumentException("Chunk size too large");
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RequestC2S(ResourceLocation id, String sha256) implements CustomPacketPayload {
        public static final Type<RequestC2S> TYPE = new Type<>(MystrixCore.id("asset_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestC2S> CODEC = StreamCodec.of(
                (buf, p) -> writeIdSha(buf, p.id, p.sha256),
                buf -> new RequestC2S(buf.readResourceLocation(), buf.readUtf(64))
        );

        public RequestC2S {
            Objects.requireNonNull(id, "id");
            sha256 = normalizeSha(sha256);
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ChunkS2C(
            ResourceLocation id,
            String sha256,
            int index,
            int totalChunks,
            long crc32,
            byte[] data
    ) implements CustomPacketPayload {
        public static final Type<ChunkS2C> TYPE = new Type<>(MystrixCore.id("asset_chunk"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ChunkS2C> CODEC = StreamCodec.of(
                (buf, p) -> {
                    writeIdSha(buf, p.id, p.sha256);
                    buf.writeVarInt(p.index);
                    buf.writeVarInt(p.totalChunks);
                    buf.writeLong(p.crc32);
                    buf.writeByteArray(p.data);
                },
                buf -> new ChunkS2C(
                        buf.readResourceLocation(),
                        buf.readUtf(64),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readLong(),
                        buf.readByteArray(MAX_CHUNK_BYTES)
                )
        );

        public ChunkS2C {
            Objects.requireNonNull(id, "id");
            sha256 = normalizeSha(sha256);
            Objects.requireNonNull(data, "data");
            if (index < 0 || totalChunks < 1 || index >= totalChunks) throw new IllegalArgumentException("Invalid chunk index");
            if (data.length < 1 || data.length > MAX_CHUNK_BYTES) throw new IllegalArgumentException("Invalid chunk length");
            data = Arrays.copyOf(data, data.length);
        }

        @Override public byte[] data() { return Arrays.copyOf(data, data.length); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public enum AckStatus { READY, NACK, REJECTED }

    public record AckC2S(
            ResourceLocation id,
            String sha256,
            AckStatus status,
            int[] missingChunks
    ) implements CustomPacketPayload {
        public static final Type<AckC2S> TYPE = new Type<>(MystrixCore.id("asset_ack"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AckC2S> CODEC = StreamCodec.of(
                (buf, p) -> {
                    writeIdSha(buf, p.id, p.sha256);
                    buf.writeEnum(p.status);
                    int count = Math.min(p.missingChunks.length, MAX_MISSING_CHUNKS);
                    buf.writeVarInt(count);
                    for (int i = 0; i < count; i++) buf.writeVarInt(p.missingChunks[i]);
                },
                buf -> {
                    ResourceLocation id = buf.readResourceLocation();
                    String sha = buf.readUtf(64);
                    AckStatus status = buf.readEnum(AckStatus.class);
                    int count = Math.min(Math.max(0, buf.readVarInt()), MAX_MISSING_CHUNKS);
                    int[] missing = new int[count];
                    for (int i = 0; i < count; i++) missing[i] = buf.readVarInt();
                    return new AckC2S(id, sha, status, missing);
                }
        );

        public AckC2S {
            Objects.requireNonNull(id, "id");
            sha256 = normalizeSha(sha256);
            Objects.requireNonNull(status, "status");
            missingChunks = missingChunks == null ? new int[0] : Arrays.copyOf(missingChunks, Math.min(missingChunks.length, MAX_MISSING_CHUNKS));
        }

        @Override public int[] missingChunks() { return Arrays.copyOf(missingChunks, missingChunks.length); }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RemoveS2C(ResourceLocation id, String sha256, boolean purgeCache) implements CustomPacketPayload {
        public static final Type<RemoveS2C> TYPE = new Type<>(MystrixCore.id("asset_remove"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RemoveS2C> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeResourceLocation(p.id);
                    buf.writeUtf(p.sha256 == null ? "" : p.sha256, 64);
                    buf.writeBoolean(p.purgeCache);
                },
                buf -> new RemoveS2C(buf.readResourceLocation(), buf.readUtf(64), buf.readBoolean())
        );

        public RemoveS2C {
            Objects.requireNonNull(id, "id");
            if (sha256 != null && !sha256.isBlank()) sha256 = normalizeSha(sha256);
            else sha256 = "";
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
