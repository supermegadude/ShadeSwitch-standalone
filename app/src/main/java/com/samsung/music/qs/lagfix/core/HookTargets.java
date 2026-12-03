package com.samsung.music.qs.lagfix.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SystemUI members the module hooks, grouped into independently switchable modules, with
 * candidate names per One UI build. Only add names that were actually seen in a SystemUI dex and
 * record the source APK in docs/. The hook side resolves the first candidate present and reports
 * which one, so a new One UI build that moves a class shows up as "missing" in the Hook Inspector
 * instead of crashing anything.
 *
 * <p>All class/method names below were verified in the S23 Ultra One UI 9 SystemUI dex
 * (S918U1UEU8GZIF, SystemUI 17, see docs/ONEUI9-ANALYSIS.md).
 */
public final class HookTargets {
    private HookTargets() {}

    // ---------------------------------------------------------------- modules

    public static final String MOD_MEDIA_WAVE = "media_wave";
    public static final String MOD_BLUR = "window_blur";
    public static final String MOD_MEDIA_COLORS = "media_colors";
    public static final String MOD_PROBES = "probes";
    public static final String MOD_CORE = "core";

    /** Modules whose debug lines can be switched on individually (verbose_modules). */
    public static final List<String> LOGGABLE_MODULES = List.of(MOD_MEDIA_WAVE, MOD_BLUR, MOD_MEDIA_COLORS, MOD_PROBES, MOD_CORE);

    // ---------------------------------------------------------------- hook ids

    public static final String LEGACY_WAVE = "legacy-wave-sampling";
    public static final String COLORFUL_STYLE = "colorful-wave-sampling";
    public static final String COLORFUL_UPDATES = "colorful-wave-style-updates";
    public static final String BLUR_RADIUS = "window-blur-radius";
    public static final String MEDIA_COLOR_CACHE = "media-color-cache";
    public static final String LEGACY_DRAW = "legacy-wave-draw-profiler";
    public static final String COLORFUL_DRAW = "colorful-wave-draw-profiler";
    public static final String PROBE_SHADE_FRAMES = "probe-shade-frames";
    public static final String PROBE_LAYOUT_REQUESTS = "probe-shade-layout-requests";
    public static final String PROBE_NSSL_APPLY = "probe-nssl-apply-state";
    public static final String PROBE_NSSL_MEASURE = "probe-nssl-measure";
    public static final String PROBE_WINDOW_MEASURE = "probe-shade-window-measure";
    public static final String PROBE_QP_BLUR = "probe-qp-blur";
    public static final String PROBE_QS_EXPANSION = "probe-qs-expansion";
    /** Timing key (not a separate hook): colour extraction measured inside the cache hook. */
    public static final String TIMING_COLOR_EXTRACT = "media-color-extract";
    public static final String CONTEXT_CAPTURE = "systemui-context-capture";

    /** Hooks whose attachment means the media-wave optimisation can take effect. */
    public static final List<String> WAVE_HOOKS = List.of(LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES);
    /** Hooks that change System UI behaviour (as opposed to measuring it). */
    public static final List<String> OPTIMIZATION_HOOKS = List.of(
            LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES, BLUR_RADIUS, MEDIA_COLOR_CACHE);

    // ---------------------------------------------------------------- classes and members

    public static final List<String> LEGACY_RENDERER = List.of(
            "com.android.systemui.media.audiovisseekbar.renderer.track.auto.MultiWaveAreaTrackRenderer");
    public static final List<String> COLORFUL_RENDERER = List.of(
            "com.android.systemui.media.colorfulwave.renderer.MultiWaveAreaTrackRenderer");
    public static final List<String> COLORFUL_WAVE_STYLE = List.of(
            "com.android.systemui.media.colorfulwave.renderer.MultiWaveAreaTrackRenderer$WaveStyle");
    /**
     * Where the legacy wave is sampled per frame on One UI 9: the renderer has no draw method; this
     * drawable's draw(Canvas) reads renderer.stepX. Tried after the renderer itself.
     */
    public static final List<String> LEGACY_DRAW_OWNER = List.of(
            "com.android.systemui.media.audiovisseekbar.AudioVisSeekBarProgressDrawable");
    public static final List<String> DRAW_METHODS = List.of("onDraw", "draw");
    public static final String STEP_FIELD = "stepX";
    public static final String WAVE_STYLES_FIELD = "waveStyles";
    public static final String SET_WAVE_STYLES = "setWaveStyles";

    /**
     * Quick panel window blur. {@code getSemBlurInfoBuilder(int radius)} builds the SemBlurInfo for
     * the panel window and calls {@code setRadius(radius)} (0 when blur is blocked).
     */
    public static final List<String> BLUR_INTERACTOR = List.of(
            "com.android.systemui.blur.domain.interactor.SecPanelWindowBlurInteractor");
    public static final String BLUR_BUILDER_METHOD = "getSemBlurInfoBuilder";

    /**
     * Album-art colour extraction for the media card. {@code extractColorsFromDrawable(Drawable)}
     * returns an immutable ExtractedColors (4 final ints) or null.
     */
    public static final List<String> MEDIA_COLOR_EXTRACTOR = List.of(
            "com.android.systemui.media.MediaShaderColorExtractor");
    public static final String EXTRACT_COLORS_METHOD = "extractColorsFromDrawable";

    /**
     * Shade frame signal. The panel's own dispatchDraw is NOT per-frame on One UI 9 (the shade
     * animates through RenderNode properties; measured 2 draws over 6 pull-downs), but the shade
     * window's traversal is: System UI re-measures and lays out the shade on every animation frame.
     * Framework class (AOSP), filtered to the window whose root view is {@link #SHADE_WINDOW_VIEW}.
     * Android 17 (S23U framework.jar, S918U1UEU8GZIF) declares doTraversal(long); older releases
     * doTraversal(). Both shapes are tried.
     */
    public static final List<String> SHADE_FRAME_HOST = List.of("android.view.ViewRootImpl");
    public static final String SHADE_FRAME_METHOD = "doTraversal";
    public static final String LAYOUT_REQUEST_METHOD = "requestLayout";
    /** Verified: One UI 9 SystemUI 17 (classes3.dex). */
    public static final List<String> SHADE_WINDOW_VIEW = List.of("com.android.systemui.shade.NotificationShadeWindowView");

    /** A method timed while profiling is on. Matched by name and parameter count. */
    public static final class Probe {
        public final String id;
        public final List<String> classes;
        public final String method;
        public final int params;

        Probe(String id, List<String> classes, String method, int params) {
            this.id = id;
            this.classes = classes;
            this.method = method;
            this.params = params;
        }
    }

    public static final List<Probe> METHOD_PROBES = List.of(
            new Probe(PROBE_NSSL_APPLY,
                    List.of("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"),
                    "applyCurrentState", 0),
            new Probe(PROBE_NSSL_MEASURE,
                    List.of("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"),
                    "onMeasure", 2),
            new Probe(PROBE_WINDOW_MEASURE,
                    List.of("com.android.systemui.shade.NotificationShadeWindowView"), "onMeasure", 2),
            new Probe(PROBE_QP_BLUR, List.of("com.android.systemui.blur.SecQpBlurController"), "doBlur", 2),
            new Probe(PROBE_QS_EXPANSION, List.of("com.android.systemui.qs.QSImpl"), "setQsExpansion", 4));

    // ---------------------------------------------------------------- catalogue

    /** Display order for the Hook Inspector. */
    public static final List<String> ALL;

    static {
        List<String> all = new ArrayList<>(List.of(
                LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES, BLUR_RADIUS, MEDIA_COLOR_CACHE,
                PROBE_SHADE_FRAMES, PROBE_LAYOUT_REQUESTS, LEGACY_DRAW, COLORFUL_DRAW));
        for (Probe probe : METHOD_PROBES) all.add(probe.id);
        all.add(CONTEXT_CAPTURE);
        ALL = Collections.unmodifiableList(all);
    }

    public static String moduleOf(String id) {
        return switch (id) {
            case LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES -> MOD_MEDIA_WAVE;
            case BLUR_RADIUS -> MOD_BLUR;
            case MEDIA_COLOR_CACHE, TIMING_COLOR_EXTRACT -> MOD_MEDIA_COLORS;
            case CONTEXT_CAPTURE -> MOD_CORE;
            default -> MOD_PROBES;
        };
    }

    public static String moduleLabel(String module) {
        return switch (module) {
            case MOD_MEDIA_WAVE -> "Media wave sampling";
            case MOD_BLUR -> "Panel blur radius";
            case MOD_MEDIA_COLORS -> "Album-art colour cache";
            case MOD_PROBES -> "Profiling probes";
            case MOD_CORE -> "Core (status reporting)";
            default -> module;
        };
    }

    public static String label(String id) {
        return switch (id) {
            case LEGACY_WAVE -> "Legacy media wave (stepX)";
            case COLORFUL_STYLE -> "Colourful media wave (stepX)";
            case COLORFUL_UPDATES -> "Colourful style updates";
            case BLUR_RADIUS -> "Panel window blur radius";
            case MEDIA_COLOR_CACHE -> "Album-art colour extraction cache";
            case TIMING_COLOR_EXTRACT -> "Album-art colour extraction";
            case LEGACY_DRAW -> "Legacy wave draw";
            case COLORFUL_DRAW -> "Colourful wave draw";
            case PROBE_SHADE_FRAMES -> "Shade window traversal + frame pacing";
            case PROBE_LAYOUT_REQUESTS -> "Shade layout requests (who asks)";
            case PROBE_NSSL_APPLY -> "Notification stack applyCurrentState";
            case PROBE_NSSL_MEASURE -> "Notification stack onMeasure";
            case PROBE_WINDOW_MEASURE -> "Shade window onMeasure";
            case PROBE_QP_BLUR -> "Quick panel blur animation (doBlur)";
            case PROBE_QS_EXPANSION -> "QS expansion (setQsExpansion)";
            case CONTEXT_CAPTURE -> "System UI context capture";
            default -> id;
        };
    }

    /** Where the hook lives, for the Inspector ("Class.method"). */
    public static String target(String id) {
        for (Probe probe : METHOD_PROBES) {
            if (probe.id.equals(id)) return simple(probe.classes.get(0)) + "." + probe.method;
        }
        return switch (id) {
            case LEGACY_WAVE -> simple(LEGACY_RENDERER.get(0)) + ".<init>";
            case COLORFUL_STYLE -> simple(COLORFUL_WAVE_STYLE.get(0)) + ".<init>";
            case COLORFUL_UPDATES -> simple(COLORFUL_RENDERER.get(0)) + "." + SET_WAVE_STYLES;
            case BLUR_RADIUS -> simple(BLUR_INTERACTOR.get(0)) + "." + BLUR_BUILDER_METHOD;
            case MEDIA_COLOR_CACHE -> simple(MEDIA_COLOR_EXTRACTOR.get(0)) + "." + EXTRACT_COLORS_METHOD;
            case LEGACY_DRAW -> simple(LEGACY_DRAW_OWNER.get(0)) + ".draw";
            case COLORFUL_DRAW -> simple(COLORFUL_RENDERER.get(0)) + ".onDraw";
            case PROBE_SHADE_FRAMES -> simple(SHADE_FRAME_HOST.get(0)) + "." + SHADE_FRAME_METHOD + " (shade window) + Choreographer";
            case PROBE_LAYOUT_REQUESTS -> simple(SHADE_FRAME_HOST.get(0)) + "." + LAYOUT_REQUEST_METHOD + " (shade window)";
            case CONTEXT_CAPTURE -> "Instrumentation.callApplicationOnCreate";
            default -> "";
        };
    }

    static String simple(String className) {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? className : className.substring(dot + 1);
    }
}
