package com.mystrixcore.server.assets;

public final class PngInspector {
    private static final byte[] SIGNATURE = new byte[] {(byte)137, 80, 78, 71, 13, 10, 26, 10};

    private PngInspector() {}

    public static Size inspect(byte[] bytes) {
        if (bytes == null || bytes.length < 24) throw new IllegalArgumentException("PNG is truncated");
        for (int i = 0; i < SIGNATURE.length; i++) {
            if (bytes[i] != SIGNATURE[i]) throw new IllegalArgumentException("File is not a PNG");
        }
        if (bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
            throw new IllegalArgumentException("PNG IHDR missing");
        }
        int width = readInt(bytes, 16);
        int height = readInt(bytes, 20);
        if (width < 1 || height < 1 || width > 4096 || height > 4096) {
            throw new IllegalArgumentException("PNG dimensions out of range: " + width + "x" + height);
        }
        return new Size(width, height);
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }

    public record Size(int width, int height) {}
}
