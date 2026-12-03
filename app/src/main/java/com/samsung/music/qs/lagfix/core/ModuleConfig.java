package com.samsung.music.qs.lagfix.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable user configuration, stored as flat SharedPreferences keys on both sides (libxposed
 * remote preferences for System UI, a local mirror in the app). Parsing tolerates missing keys,
 * wrong types and out-of-range values: a bad preference must never break System UI.
 *
 * <p>The preset is not stored. {@link Presets#match(ModuleConfig)} derives it, so any Advanced
 * change that no longer matches a preset shows as "Custom".
 */
public final class ModuleConfig {
    // Master switch
    public static final String KEY_ENABLED = "enabled";
    // Module: media wave sampling
    public static final String KEY_MEDIA_WAVE = "opt_media_wave";
    public static final String KEY_LEGACY_STEP = "legacy_step";
    public static final String KEY_COLORFUL_STEP = "colorful_step";
    // Module: window blur radius
    public static final String KEY_BLUR = "opt_window_blur";
    public static final String KEY_BLUR_SCALE = "blur_scale";
    // Module: media colour extraction cache
    public static final String KEY_MEDIA_COLORS = "opt_media_colors";
    // Diagnostics
    public static final String KEY_VERBOSE = "verbose_logging";
    /** Comma-separated module ids whose debug lines are kept when verbose is on. Empty = all. */
    public static final String KEY_VERBOSE_MODULES = "verbose_modules";
    public static final String KEY_PROFILING = "profiling";
    /** Changing this value asks SystemUI to send a fresh report. */
    public static final String KEY_PING_NONCE = "ping_nonce";
    /** Changing this value asks SystemUI to reset counters, stats and its log buffer. */
    public static final String KEY_RESET_NONCE = "reset_nonce";

    /** Samsung's stock sampling step for both wave renderers. */
    public static final int STOCK_STEP = 2;
    public static final int DEFAULT_LEGACY_STEP = 10;
    public static final int MIN_LEGACY_STEP = 2;
    public static final int MAX_LEGACY_STEP = 32;
    /** Colourful renderer's onDraw() clamps stepX to 1..8, so anything above 8 has no extra effect. */
    public static final int DEFAULT_COLORFUL_STEP = 8;
    public static final int MIN_COLORFUL_STEP = 1;
    public static final int MAX_COLORFUL_STEP = 8;
    /** Percent of Samsung's window blur radius. 100 = stock. */
    public static final int DEFAULT_BLUR_SCALE = 100;
    public static final int MIN_BLUR_SCALE = 0;
    public static final int MAX_BLUR_SCALE = 100;

    public static final ModuleConfig DEFAULTS = builder().build();

    public final boolean enabled;
    public final boolean mediaWave;
    public final int legacyStep;
    public final int colorfulStep;
    public final boolean blur;
    public final int blurScale;
    public final boolean mediaColors;
    public final boolean verbose;
    public final Set<String> verboseModules;
    public final boolean profiling;
    public final long pingNonce;
    public final long resetNonce;

    private ModuleConfig(Builder b) {
        enabled = b.enabled;
        mediaWave = b.mediaWave;
        legacyStep = clamp(b.legacyStep, MIN_LEGACY_STEP, MAX_LEGACY_STEP);
        colorfulStep = clamp(b.colorfulStep, MIN_COLORFUL_STEP, MAX_COLORFUL_STEP);
        blur = b.blur;
        blurScale = clamp(b.blurScale, MIN_BLUR_SCALE, MAX_BLUR_SCALE);
        mediaColors = b.mediaColors;
        verbose = b.verbose;
        verboseModules = Collections.unmodifiableSet(new LinkedHashSet<>(b.verboseModules));
        profiling = b.profiling;
        pingNonce = b.pingNonce;
        resetNonce = b.resetNonce;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        Builder b = new Builder();
        b.enabled = enabled;
        b.mediaWave = mediaWave;
        b.legacyStep = legacyStep;
        b.colorfulStep = colorfulStep;
        b.blur = blur;
        b.blurScale = blurScale;
        b.mediaColors = mediaColors;
        b.verbose = verbose;
        b.verboseModules = new LinkedHashSet<>(verboseModules);
        b.profiling = profiling;
        b.pingNonce = pingNonce;
        b.resetNonce = resetNonce;
        return b;
    }

    // ---------------------------------------------------------------- effective switches

    /** Media wave stepX raising is in effect. */
    public boolean mediaWaveActive() {
        return enabled && mediaWave;
    }

    /** Blur radius scaling is in effect (and not a no-op). */
    public boolean blurActive() {
        return enabled && blur && blurScale < MAX_BLUR_SCALE;
    }

    public boolean mediaColorsActive() {
        return enabled && mediaColors;
    }

    /** Whether debug lines from {@code moduleId} should be recorded. */
    public boolean verboseFor(String moduleId) {
        return verbose && (verboseModules.isEmpty() || verboseModules.contains(moduleId));
    }

    /** True when switching from {@code other} changes what the hooks do to System UI objects. */
    public boolean effectDiffersFrom(ModuleConfig other) {
        return other == null || mediaWaveActive() != other.mediaWaveActive()
                || legacyStep != other.legacyStep || colorfulStep != other.colorfulStep
                || blurActive() != other.blurActive() || blurScale != other.blurScale
                || mediaColorsActive() != other.mediaColorsActive();
    }

    // ---------------------------------------------------------------- (de)serialisation

    /** Parses a SharedPreferences#getAll() style map. Null or garbage gives defaults. */
    public static ModuleConfig from(Map<String, ?> values) {
        if (values == null) return DEFAULTS;
        Builder b = builder();
        b.enabled = bool(values.get(KEY_ENABLED), b.enabled);
        b.mediaWave = bool(values.get(KEY_MEDIA_WAVE), b.mediaWave);
        b.legacyStep = integer(values.get(KEY_LEGACY_STEP), b.legacyStep);
        b.colorfulStep = integer(values.get(KEY_COLORFUL_STEP), b.colorfulStep);
        b.blur = bool(values.get(KEY_BLUR), b.blur);
        b.blurScale = integer(values.get(KEY_BLUR_SCALE), b.blurScale);
        b.mediaColors = bool(values.get(KEY_MEDIA_COLORS), b.mediaColors);
        b.verbose = bool(values.get(KEY_VERBOSE), b.verbose);
        b.verboseModules = csv(values.get(KEY_VERBOSE_MODULES));
        b.profiling = bool(values.get(KEY_PROFILING), b.profiling);
        b.pingNonce = longValue(values.get(KEY_PING_NONCE), 0L);
        b.resetNonce = longValue(values.get(KEY_RESET_NONCE), 0L);
        return b.build();
    }

    /** Values typed as Boolean, Integer, Long or String, ready for a SharedPreferences.Editor. */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(KEY_ENABLED, enabled);
        map.put(KEY_MEDIA_WAVE, mediaWave);
        map.put(KEY_LEGACY_STEP, legacyStep);
        map.put(KEY_COLORFUL_STEP, colorfulStep);
        map.put(KEY_BLUR, blur);
        map.put(KEY_BLUR_SCALE, blurScale);
        map.put(KEY_MEDIA_COLORS, mediaColors);
        map.put(KEY_VERBOSE, verbose);
        map.put(KEY_VERBOSE_MODULES, String.join(",", verboseModules));
        map.put(KEY_PROFILING, profiling);
        map.put(KEY_PING_NONCE, pingNonce);
        map.put(KEY_RESET_NONCE, resetNonce);
        return map;
    }

    public ModuleConfig withEnabled(boolean value) {
        return toBuilder().enabled(value).build();
    }

    /** Same settings with the command nonces replaced (used to compare settings only). */
    public ModuleConfig withNonces(long ping, long reset) {
        return toBuilder().pingNonce(ping).resetNonce(reset).build();
    }

    /** A validated {@code key=value} assignment (adb "set" command). */
    public static final class Assignment {
        public final String key;
        public final Object value; // Boolean, Integer or String

        Assignment(String key, Object value) {
            this.key = key;
            this.value = value;
        }
    }

    /** Parses "enabled=false", "legacy_step=12", "blur_scale=50" ... Throws IllegalArgumentException. */
    public static Assignment parseAssignment(String text) {
        int eq = text == null ? -1 : text.indexOf('=');
        if (eq <= 0) throw new IllegalArgumentException("expected key=value");
        String key = text.substring(0, eq).trim();
        String value = text.substring(eq + 1).trim();
        switch (key) {
            case KEY_ENABLED, KEY_MEDIA_WAVE, KEY_BLUR, KEY_MEDIA_COLORS, KEY_VERBOSE, KEY_PROFILING -> {
                if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                    throw new IllegalArgumentException(key + " must be true or false");
                }
                return new Assignment(key, Boolean.parseBoolean(value));
            }
            case KEY_LEGACY_STEP, KEY_COLORFUL_STEP, KEY_BLUR_SCALE -> {
                int parsed;
                try {
                    parsed = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(key + " must be an integer");
                }
                int[] range = range(key);
                if (parsed < range[0] || parsed > range[1]) {
                    throw new IllegalArgumentException(key + " must be in " + range[0] + ".." + range[1]);
                }
                return new Assignment(key, parsed);
            }
            case KEY_VERBOSE_MODULES -> {
                return new Assignment(key, String.join(",", csv(value)));
            }
            default -> throw new IllegalArgumentException("unknown key " + key);
        }
    }

    public static int[] range(String key) {
        return switch (key) {
            case KEY_LEGACY_STEP -> new int[] {MIN_LEGACY_STEP, MAX_LEGACY_STEP};
            case KEY_COLORFUL_STEP -> new int[] {MIN_COLORFUL_STEP, MAX_COLORFUL_STEP};
            case KEY_BLUR_SCALE -> new int[] {MIN_BLUR_SCALE, MAX_BLUR_SCALE};
            default -> throw new IllegalArgumentException("no range for " + key);
        };
    }

    // ---------------------------------------------------------------- builder

    public static final class Builder {
        boolean enabled = true;
        boolean mediaWave = true;
        int legacyStep = DEFAULT_LEGACY_STEP;
        int colorfulStep = DEFAULT_COLORFUL_STEP;
        boolean blur = false;
        int blurScale = DEFAULT_BLUR_SCALE;
        boolean mediaColors = true;
        boolean verbose = false;
        Set<String> verboseModules = new LinkedHashSet<>();
        boolean profiling = false;
        long pingNonce;
        long resetNonce;

        public Builder enabled(boolean v) { enabled = v; return this; }
        public Builder mediaWave(boolean v) { mediaWave = v; return this; }
        public Builder legacyStep(int v) { legacyStep = v; return this; }
        public Builder colorfulStep(int v) { colorfulStep = v; return this; }
        public Builder blur(boolean v) { blur = v; return this; }
        public Builder blurScale(int v) { blurScale = v; return this; }
        public Builder mediaColors(boolean v) { mediaColors = v; return this; }
        public Builder verbose(boolean v) { verbose = v; return this; }
        public Builder verboseModules(Set<String> v) { verboseModules = new LinkedHashSet<>(v); return this; }
        public Builder profiling(boolean v) { profiling = v; return this; }
        public Builder pingNonce(long v) { pingNonce = v; return this; }
        public Builder resetNonce(long v) { resetNonce = v; return this; }

        public ModuleConfig build() {
            return new ModuleConfig(this);
        }
    }

    // ---------------------------------------------------------------- parsing helpers

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static boolean bool(Object value, boolean fallback) {
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) {
            if ("true".equalsIgnoreCase(s.trim()) || "1".equals(s.trim())) return true;
            if ("false".equalsIgnoreCase(s.trim()) || "0".equals(s.trim())) return false;
        }
        if (value instanceof Number n) return n.intValue() != 0;
        return fallback;
    }

    static int integer(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        if (value instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static long longValue(Object value, long fallback) {
        if (value instanceof Number n) return n.longValue();
        if (value instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static Set<String> csv(Object value) {
        Set<String> out = new LinkedHashSet<>();
        if (!(value instanceof String s)) return out;
        Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).forEach(out::add);
        return out;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ModuleConfig c)) return false;
        return toMap().equals(c.toMap());
    }

    @Override
    public int hashCode() {
        return Objects.hash(toMap());
    }

    @Override
    public String toString() {
        return "enabled=" + enabled + " wave=" + mediaWave + "(" + legacyStep + "/" + colorfulStep + ")"
                + " blur=" + blur + "(" + blurScale + "%) colors=" + mediaColors
                + " verbose=" + verbose + (verboseModules.isEmpty() ? "" : verboseModules)
                + " profiling=" + profiling;
    }
}
