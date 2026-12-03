package com.samsung.music.qs.lagfix.core;

import java.util.List;

/**
 * One-tap presets for Basic mode. Applying a preset rewrites the module keys; diagnostics keys
 * (verbose, profiling, nonces) are left alone. {@link #match} maps a config back to its preset,
 * or {@link #CUSTOM}.
 */
public final class Presets {
    private Presets() {}

    public static final String STOCK = "stock";
    public static final String BALANCED = "balanced";
    public static final String SMOOTH = "smooth";
    public static final String BATTERY = "battery";
    public static final String CUSTOM = "custom";

    public static final class Preset {
        public final String id;
        public final String title;
        public final String summary;
        /** Plain-language bullets: what changes, then trade-offs. */
        public final List<String> changes;
        public final List<String> tradeoffs;

        Preset(String id, String title, String summary, List<String> changes, List<String> tradeoffs) {
            this.id = id;
            this.title = title;
            this.summary = summary;
            this.changes = changes;
            this.tradeoffs = tradeoffs;
        }
    }

    public static final List<Preset> ALL = List.of(
            new Preset(BALANCED, "Balanced", "Recommended. Cuts hidden work with no visible change.",
                    List.of("Media player wave draws with fewer points (step 10 / 8 instead of 2)",
                            "Album-art colours are reused instead of recalculated for the same cover",
                            "Background blur stays exactly as Samsung designed it"),
                    List.of("None visible: the wave shape is a little less detailed up close")),
            new Preset(SMOOTH, "Maximum smoothness", "Balanced, plus a lighter background blur.",
                    List.of("Everything in Balanced, with a coarser legacy wave (step 16)",
                            "Quick Settings background blur radius halved, so the GPU blurs less per frame"),
                    List.of("Wallpaper behind the panel looks less blurred",
                            "On an S23 Ultra the blur was already cheap (Samsung caches it); gains are larger on weaker GPUs")),
            new Preset(BATTERY, "Battery + performance", "Lowest rendering work.",
                    List.of("Everything in Balanced, with the coarsest legacy wave (step 20)",
                            "Background blur cut to a quarter of Samsung's radius"),
                    List.of("Panel background is only lightly blurred, so busy wallpapers show through more")),
            new Preset(STOCK, "Stock / Off", "Turns every optimisation off and restores Samsung's values live.",
                    List.of("Wave, blur and colour handling return to stock immediately",
                            "Hooks stay loaded, so you can switch back without restarting System UI"),
                    List.of("Stock performance")));

    public static Preset byId(String id) {
        for (Preset p : ALL) if (p.id.equals(id)) return p;
        return null;
    }

    /** Applies preset {@code id} on top of {@code base}, keeping diagnostics settings. */
    public static ModuleConfig apply(String id, ModuleConfig base) {
        ModuleConfig.Builder b = base.toBuilder();
        switch (id) {
            case STOCK -> b.enabled(false);
            case BALANCED -> b.enabled(true).mediaWave(true).legacyStep(10).colorfulStep(8)
                    .blur(false).blurScale(100).mediaColors(true);
            case SMOOTH -> b.enabled(true).mediaWave(true).legacyStep(16).colorfulStep(8)
                    .blur(true).blurScale(50).mediaColors(true);
            case BATTERY -> b.enabled(true).mediaWave(true).legacyStep(20).colorfulStep(8)
                    .blur(true).blurScale(25).mediaColors(true);
            default -> throw new IllegalArgumentException("unknown preset " + id);
        }
        return b.build();
    }

    /** Preset whose module settings equal {@code config}'s, or {@link #CUSTOM}. */
    public static String match(ModuleConfig config) {
        if (!config.enabled) return STOCK;
        for (Preset p : ALL) {
            if (p.id.equals(STOCK)) continue;
            if (sameModules(apply(p.id, config), config)) return p.id;
        }
        return CUSTOM;
    }

    static boolean sameModules(ModuleConfig a, ModuleConfig b) {
        return a.enabled == b.enabled && a.mediaWave == b.mediaWave && a.legacyStep == b.legacyStep
                && a.colorfulStep == b.colorfulStep && a.blur == b.blur && a.blurScale == b.blurScale
                && a.mediaColors == b.mediaColors;
    }

    public static String title(String id) {
        if (CUSTOM.equals(id)) return "Custom";
        Preset p = byId(id);
        return p == null ? id : p.title;
    }
}
