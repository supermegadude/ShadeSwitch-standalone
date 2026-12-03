package com.samsung.music.qs.lagfix.core;

/** Formats Samsung's {@code ro.build.version.oneui} property, e.g. 50100 -> "5.1", 80000 -> "8.0". */
public final class OneUiVersion {
    private OneUiVersion() {}

    /** @return "major.minor", or null if the raw value isn't a plausible One UI number. */
    public static String fromProperty(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        int value;
        try {
            value = Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
        // Encoded as MMmmpp (major, minor, patch). One UI 1.0 = 10000.
        if (value < 10000 || value > 999999) return null;
        int major = value / 10000;
        int minor = (value / 100) % 100;
        return major + "." + minor;
    }

    /** Major version, or -1 when unknown. */
    public static int major(String raw) {
        String formatted = fromProperty(raw);
        if (formatted == null) return -1;
        return Integer.parseInt(formatted.substring(0, formatted.indexOf('.')));
    }
}
