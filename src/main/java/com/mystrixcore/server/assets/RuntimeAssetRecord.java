package com.mystrixcore.server.assets;

import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.Objects;

public record RuntimeAssetRecord(
        ResourceLocation id,
        String sha256,
        int byteSize,
        int width,
        int height,
        boolean autoSync,
        long updatedAtEpochMs
) {
    public RuntimeAssetRecord {
        Objects.requireNonNull(id, "id");
        if (sha256 == null || !sha256.trim().toLowerCase(Locale.ROOT).matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid SHA-256");
        }
        sha256 = sha256.trim().toLowerCase(Locale.ROOT);
        if (byteSize < 1) throw new IllegalArgumentException("byteSize");
        if (width < 1 || height < 1 || width > 4096 || height > 4096) throw new IllegalArgumentException("dimensions");
    }
}
