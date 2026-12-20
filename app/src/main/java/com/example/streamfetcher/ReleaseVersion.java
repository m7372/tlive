package com.example.streamfetcher;

/** Stable GitHub tags must be numeric versions, optionally prefixed with v. */
public final class ReleaseVersion {
    private ReleaseVersion() {}
    public static boolean isNewer(String release, String installed) {
        String[] next = parts(release), current = parts(installed);
        if (next == null || current == null) return false;
        for (int i = 0; i < Math.max(next.length, current.length); i++) {
            java.math.BigInteger a = new java.math.BigInteger(i < next.length ? next[i] : "0");
            java.math.BigInteger b = new java.math.BigInteger(i < current.length ? current[i] : "0");
            int comparison = a.compareTo(b);
            if (comparison != 0) return comparison > 0;
        }
        return false;
    }
    private static String[] parts(String value) {
        if (value == null) return null;
        String normalized = value.trim().replaceFirst("^[vV]", "");
        if (!normalized.matches("[0-9]+(\\.[0-9]+)*")) return null;
        return normalized.split("\\.");
    }
}
