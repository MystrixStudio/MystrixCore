package com.mystrixcore.api.assets;

import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Provider-neutral runtime asset abstraction.
 *
 * <p>TeamSelection can install a BRRP-backed provider without coupling its domain model—or
 * MystrixCore itself—to BRRP classes. Providers remain responsible for decoding the PNG and
 * enforcing any stricter transport/storage limits.</p>
 */
public interface RuntimeAssetService {
    int DEFAULT_MAX_DIMENSION = 4096;

    record ImageAsset(String namespace, String path, byte[] pngBytes, int width, int height) {
        public ImageAsset {
            namespace = normalizeNamespace(namespace);
            path = normalizePath(path);
            Objects.requireNonNull(pngBytes, "pngBytes");
            if (pngBytes.length == 0) throw new IllegalArgumentException("pngBytes cannot be empty");
            if (width < 1 || height < 1 || width > DEFAULT_MAX_DIMENSION || height > DEFAULT_MAX_DIMENSION) {
                throw new IllegalArgumentException("Invalid runtime image dimensions: " + width + "x" + height);
            }
            pngBytes = Arrays.copyOf(pngBytes, pngBytes.length);
        }

        @Override public byte[] pngBytes() {
            return Arrays.copyOf(pngBytes, pngBytes.length);
        }

        public ResourceLocation id() {
            return ResourceLocation.fromNamespaceAndPath(namespace, path);
        }

        private static String normalizeNamespace(String raw) {
            if (raw == null) throw new IllegalArgumentException("namespace");
            String value = raw.trim().toLowerCase(Locale.ROOT);
            if (!value.matches("[a-z0-9_.-]{1,64}")) {
                throw new IllegalArgumentException("Invalid runtime asset namespace: " + raw);
            }
            return value;
        }

        private static String normalizePath(String raw) {
            if (raw == null) throw new IllegalArgumentException("path");
            String value = raw.trim().toLowerCase(Locale.ROOT).replace('\\', '/');
            while (value.startsWith("/")) value = value.substring(1);
            if (value.isBlank() || value.length() > 240 || value.contains("..")
                    || !value.matches("[a-z0-9_./-]+")) {
                throw new IllegalArgumentException("Invalid runtime asset path: " + raw);
            }
            return value;
        }
    }

    record PublishedAsset(ResourceLocation id, String sha256) {
        public PublishedAsset {
            Objects.requireNonNull(id, "id");
            if (sha256 == null) throw new IllegalArgumentException("sha256");
            sha256 = sha256.trim().toLowerCase(Locale.ROOT);
            if (!sha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("sha256 must contain exactly 64 hexadecimal characters");
            }
        }
    }

    CompletableFuture<PublishedAsset> publishPng(ImageAsset image);
    Optional<PublishedAsset> get(ResourceLocation id);
    boolean remove(ResourceLocation id);
}
