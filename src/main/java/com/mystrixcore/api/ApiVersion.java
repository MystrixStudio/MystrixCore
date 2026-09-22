package com.mystrixcore.api;

/** Stable semantic API version for cross-mod compatibility checks. */
public record ApiVersion(int major, int minor, int patch) implements Comparable<ApiVersion> {
    public static final ApiVersion V2_1_0 = new ApiVersion(2, 1, 0);

    public static ApiVersion parse(String raw) {
        if (raw == null || raw.isBlank()) return new ApiVersion(0, 0, 0);
        String[] p = raw.trim().split("\\.", 4);
        return new ApiVersion(number(p, 0), number(p, 1), number(p, 2));
    }

    private static int number(String[] parts, int i) {
        if (i >= parts.length) return 0;
        String s = parts[i].replaceAll("[^0-9].*$", "");
        try { return s.isBlank() ? 0 : Integer.parseInt(s); }
        catch (NumberFormatException ignored) { return 0; }
    }

    public boolean isCompatibleWith(ApiVersion minimum) {
        return minimum != null && major == minimum.major && compareTo(minimum) >= 0;
    }

    @Override public int compareTo(ApiVersion o) {
        int c = Integer.compare(major, o.major);
        if (c != 0) return c;
        c = Integer.compare(minor, o.minor);
        return c != 0 ? c : Integer.compare(patch, o.patch);
    }

    @Override public String toString() { return major + "." + minor + "." + patch; }
}
