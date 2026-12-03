package com.samsung.music.qs.lagfix.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import com.samsung.music.qs.lagfix.BuildConfig;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.DeviceNames;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.OneUiVersion;
import com.samsung.music.qs.lagfix.core.Presets;
import com.samsung.music.qs.lagfix.core.StatusEvaluator;
import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/** Collects framework facts and formats everything the UI, adb and log export show. */
public final class Diagnostics {
    private Diagnostics() {}

    /** Snapshot of what the libxposed service says. Collect off the main thread (binder IPC). */
    public static final class FrameworkInfo {
        public boolean bound;
        public String name;
        public String version;
        public int api = -1;
        public List<String> scope;
        public boolean targetsSupported;
        public String systemUiState;
        public int systemUiPid = -1;
        public String error;
    }

    public static FrameworkInfo framework() {
        FrameworkInfo info = new FrameworkInfo();
        XposedService service = ModuleApp.service();
        if (service == null) return info;
        info.bound = true;
        try {
            info.name = service.getFrameworkName();
            info.version = service.getFrameworkVersion();
            info.api = service.getApiVersion();
            info.scope = service.getScope();
        } catch (Throwable error) {
            info.error = error.toString();
        }
        try {
            for (HookedTarget target : service.getRunningTargets()) {
                if (Contract.SYSTEMUI.equals(target.getProcessName())) {
                    info.systemUiState = target.getState().name();
                    info.systemUiPid = target.getPid();
                }
            }
            info.targetsSupported = true;
        } catch (UnsupportedOperationException unsupported) {
            info.targetsSupported = false;
        } catch (Throwable error) {
            info.targetsSupported = false;
            if (info.error == null) info.error = error.toString();
        }
        return info;
    }

    public static StatusEvaluator.Input input(FrameworkInfo fw, StatusStore.Report report, ModuleConfig config) {
        StatusEvaluator.Input in = new StatusEvaluator.Input();
        in.serviceBound = fw.bound;
        in.frameworkName = fw.name;
        in.frameworkVersion = fw.version;
        in.apiVersion = fw.api;
        in.scope = fw.scope;
        in.runningTargetsSupported = fw.targetsSupported;
        in.systemUiTargetState = fw.systemUiState;
        in.systemUiTargetPid = fw.systemUiPid;
        in.config = config;
        in.appModuleVersion = BuildConfig.VERSION_CODE;
        if (report != null) {
            in.reportPresent = true;
            in.reportPid = report.pid();
            in.reportProtocol = report.protocol();
            in.reportAgeMillis = Math.max(0, System.currentTimeMillis() - report.receivedAt());
            in.reportModuleVersion = report.moduleVersion();
            in.reportConfigSource = report.string(Contract.R_CONFIG_SOURCE);
            in.reportConfig = report.configMap();
            in.hooks.putAll(report.hooks());
        }
        return in;
    }

    public static String deviceInfo(Context context, StatusStore.Report report, FrameworkInfo fw) {
        StringBuilder sb = new StringBuilder();
        String marketing = DeviceNames.marketingName(Build.MODEL);
        line(sb, "Device", (marketing != null ? marketing + " · " : "") + Build.MODEL + " (" + Build.DEVICE + ")");
        if (DeviceNames.isGalaxyS23Ultra(Build.MODEL)) line(sb, "Target", "Galaxy S23 Ultra: primary test device");
        if (!DeviceNames.isSamsung(Build.MANUFACTURER)) {
            line(sb, "Warning", "Not a Samsung device (" + Build.MANUFACTURER + "): hook targets won't exist");
        }
        line(sb, "Android", Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + "), patch " + Build.VERSION.SECURITY_PATCH);
        String oneUiRaw = report == null ? null : report.string(Contract.R_ONEUI_PROP);
        String oneUi = OneUiVersion.fromProperty(oneUiRaw);
        int sem = report == null ? -1 : report.json.optInt(Contract.R_SEM_PLATFORM, -1);
        if (sem < 0) sem = semPlatformInt();
        line(sb, "One UI", oneUi != null ? oneUi + " (" + oneUiRaw + ")"
                : (sem > 0 ? "unknown (SEM_PLATFORM_INT " + sem + ")" : "unknown until System UI reports"));
        line(sb, "Firmware", Build.DISPLAY);
        String suiVersion = report == null ? null : report.string(Contract.R_SYSTEMUI_VERSION);
        long suiCode = report == null ? -1 : report.json.optLong(Contract.R_SYSTEMUI_VERSION_CODE, -1);
        if (suiVersion == null) {
            try {
                PackageInfo info = context.getPackageManager().getPackageInfo(Contract.SYSTEMUI, 0);
                suiVersion = info.versionName;
                suiCode = info.getLongVersionCode();
            } catch (Throwable ignored) {
                // not visible / not present
            }
        }
        line(sb, "System UI", suiVersion == null ? "unknown" : suiVersion + " (" + suiCode + ")");
        line(sb, "Module", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"
                + (BuildConfig.DEBUG ? " debug" : ""));
        if (fw != null && fw.bound) {
            line(sb, "Framework", fw.name + " " + fw.version + " · API " + fw.api);
        } else if (report != null && report.string(Contract.R_FRAMEWORK) != null) {
            line(sb, "Framework", report.string(Contract.R_FRAMEWORK) + " "
                    + report.string(Contract.R_FRAMEWORK_VERSION) + " (from System UI)");
        } else {
            line(sb, "Framework", "not connected");
        }
        return sb.toString().trim();
    }

    /** Hook Inspector: every hook grouped by module, with its class.method, status and counters. */
    public static String hooksText(StatusStore.Report report) {
        if (report == null) return "No report from System UI yet.";
        StringBuilder sb = new StringBuilder();
        String currentModule = null;
        for (String id : HookTargets.ALL) {
            JSONObject h = report.hook(id);
            if (h == null) continue;
            String module = HookTargets.moduleOf(id);
            if (!module.equals(currentModule)) {
                if (currentModule != null) sb.append('\n');
                sb.append("[").append(HookTargets.moduleLabel(module)).append("]\n");
                currentModule = module;
            }
            String status = h.optString(Contract.H_STATUS);
            sb.append(symbol(status)).append(' ').append(HookTargets.label(id)).append('\n');
            sb.append("    ").append(HookTargets.target(id)).append('\n');
            sb.append("    ").append(status);
            String detail = h.optString(Contract.H_DETAIL);
            if (!detail.isEmpty()) sb.append(" · ").append(detail);
            sb.append('\n');
            if (Contract.STATUS_ATTACHED.equals(status) || h.optLong(Contract.H_HITS) > 0) {
                sb.append("    calls ").append(h.optLong(Contract.H_HITS));
                long applied = h.optLong(Contract.H_APPLIED);
                if (HookTargets.OPTIMIZATION_HOOKS.contains(id)) sb.append(" · ").append(appliedLabel(id)).append(' ').append(applied);
                int tracked = h.optInt(Contract.H_TRACKED, -1);
                if (tracked >= 0) sb.append(" · live ").append(tracked);
                sb.append(" · errors ").append(h.optLong(Contract.H_ERRORS)).append('\n');
            }
            String lastError = h.optString(Contract.H_LAST_ERROR);
            if (!lastError.isEmpty()) sb.append("    last error: ").append(lastError).append('\n');
        }
        String extras = extrasText(report);
        if (!extras.isEmpty()) sb.append('\n').append(extras).append('\n');
        String source = report.string(Contract.R_CONFIG_SOURCE);
        if (source != null) sb.append("\nConfig in System UI: ").append(source);
        JSONObject cfg = report.config();
        if (cfg != null) sb.append("\n").append(cfg.toString().replace(",", ", "));
        sb.append("\nReport: pid ").append(report.pid()).append(" · build ").append(report.moduleVersion())
                .append(" · ").append(report.string(Contract.R_REASON)).append(" · ").append(time(report.sentAt()));
        return sb.toString().trim();
    }

    private static String appliedLabel(String id) {
        return switch (id) {
            case HookTargets.BLUR_RADIUS -> "radius changes";
            case HookTargets.MEDIA_COLOR_CACHE -> "cache hits";
            default -> "stepX writes";
        };
    }

    public static String extrasText(StatusStore.Report report) {
        if (report == null) return "";
        StringBuilder sb = new StringBuilder();
        JSONObject blur = report.extras(HookTargets.MOD_BLUR);
        if (blur != null && blur.optInt("last_radius_in", -1) >= 0) {
            sb.append("Panel blur radius (last expansion): ").append(blur.optInt("last_radius_in"))
                    .append(" → ").append(blur.optInt("last_radius_out")).append(" px\n");
        }
        JSONObject probes = report.extras(HookTargets.MOD_PROBES);
        if (probes != null && probes.optLong("window_ms") > 0
                && probes.optLong("traversals_hidden") + probes.optLong("layout_requests_hidden") > 0) {
            double seconds = probes.optLong("window_ms") / 1000.0;
            sb.append(String.format(Locale.US,
                    "Shade re-laid out while hidden: %d traversals (%.1f/s, %.1f ms UI time per second), %d layout requests%n",
                    probes.optLong("traversals_hidden"), probes.optLong("traversals_hidden") / seconds,
                    probes.optLong("traversal_hidden_us") / 1000.0 / seconds, probes.optLong("layout_requests_hidden")));
        }
        org.json.JSONArray originList = probes == null ? null : probes.optJSONArray("layout_origins");
        if (originList != null && originList.length() > 0) {
            sb.append("Who requests shade layouts (sampled):\n");
            for (int i = 0; i < originList.length(); i++) sb.append("  ").append(originList.optString(i)).append('\n');
        }
        JSONObject colors = report.extras(HookTargets.MOD_MEDIA_COLORS);
        if (colors != null) {
            long hits = colors.optLong("cache_hits");
            long misses = colors.optLong("cache_misses");
            sb.append("Album-art colour cache: ").append(hits).append(" hits / ").append(misses).append(" misses");
            if (hits + misses > 0) sb.append(String.format(Locale.US, " (%.0f%% reused)", 100.0 * hits / (hits + misses)));
            sb.append(", ").append(colors.optInt("cache_size")).append(" cached\n");
        }
        return sb.toString().trim();
    }

    /** Per-method timings recorded by the probes, optimisations off vs on. */
    public static String timingsText(StatusStore.Report report) {
        if (report == null) return "No data.";
        String state = report.string(Contract.R_PROFILING_STATE);
        StringBuilder sb = new StringBuilder("Profiler: ").append(state == null ? "unknown" : state).append('\n');
        List<String> ids = new java.util.ArrayList<>();
        for (String id : HookTargets.ALL) if (report.timing(id) != null) ids.add(id);
        if (report.timing(HookTargets.TIMING_COLOR_EXTRACT) != null) ids.add(HookTargets.TIMING_COLOR_EXTRACT);
        for (String id : report.timingIds()) if (!ids.contains(id)) ids.add(id);
        if (ids.isEmpty()) return sb.append("No samples yet. Switch profiling on and use Quick Settings.").toString();
        for (String id : ids) {
            JSONObject pair = report.timing(id);
            JSONObject off = pair.optJSONObject("off");
            JSONObject on = pair.optJSONObject("on");
            sb.append('\n').append(HookTargets.label(id)).append('\n');
            sb.append("  off: ").append(stats(off)).append('\n');
            sb.append("  on:  ").append(stats(on)).append('\n');
            String change = compare(on, off, 30);
            if (!change.isEmpty()) sb.append("  ").append(change).append('\n');
        }
        return sb.toString().trim();
    }

    /** Shade pull-down timing, optimisations off (before) vs on (after). */
    public static String shadeText(StatusStore.Report report) {
        if (report == null) return "No data.";
        JSONObject off = report.shade(false);
        JSONObject on = report.shade(true);
        StringBuilder sb = new StringBuilder();
        JSONObject anyInterval = on != null && on.optLong(Contract.SH_FRAMES) > 0 ? on.optJSONObject(Contract.SH_INTERVAL)
                : off == null ? null : off.optJSONObject(Contract.SH_INTERVAL);
        double p50 = anyInterval == null ? 0 : anyInterval.optDouble(Contract.S_P50_US);
        if (p50 > 0) sb.append(String.format(Locale.US, "Refresh while moving: ~%.0f Hz (median frame %.1f ms)%n", 1e6 / p50, p50 / 1000));
        sb.append(shadeState("Before (optimisations off)", off)).append('\n');
        sb.append(shadeState("After (optimisations on)", on));
        if (off != null && on != null && off.optLong(Contract.SH_FRAMES) >= 60 && on.optLong(Contract.SH_FRAMES) >= 60) {
            sb.append("\n\nChange: missed vsyncs ")
                    .append(String.format(Locale.US, "%.1f%% → %.1f%%", off.optDouble(Contract.SH_DROPPED_PCT), on.optDouble(Contract.SH_DROPPED_PCT)))
                    .append("\n").append(compareLine("Frame interval p95", off.optJSONObject(Contract.SH_INTERVAL), on.optJSONObject(Contract.SH_INTERVAL), Contract.S_P95_US))
                    .append("\n").append(compareLine("Frame start delay p95", off.optJSONObject(Contract.SH_DRAW), on.optJSONObject(Contract.SH_DRAW), Contract.S_P95_US))
                    .append("\n").append(compareLine("First frame delay (mean)", off.optJSONObject(Contract.SH_FIRST), on.optJSONObject(Contract.SH_FIRST), Contract.S_MEAN_US));
        } else {
            sb.append("\n\nRecord at least 60 frames (about 5 pull-downs) in each state to compare.");
        }
        sb.append("\n\nFrames are UI-thread frames while the shade moves (Choreographer). GPU/RenderThread time is not included; use scripts/qs-bench.sh (gfxinfo) for that.");
        return sb.toString().trim();
    }

    static String shadeState(String title, JSONObject s) {
        if (s == null || s.optLong(Contract.SH_FRAMES) == 0) return title + ": no pull-downs recorded";
        JSONObject interval = s.optJSONObject(Contract.SH_INTERVAL);
        JSONObject draw = s.optJSONObject(Contract.SH_DRAW);
        JSONObject first = s.optJSONObject(Contract.SH_FIRST);
        JSONObject cold = s.optJSONObject(Contract.SH_FIRST_COLD);
        StringBuilder sb = new StringBuilder(title).append('\n');
        sb.append(String.format(Locale.US, "  shade movements %d (%d cold) · frames %d · missed vsyncs %d (%.1f%%)%n",
                s.optLong(Contract.SH_SESSIONS), s.optLong(Contract.SH_COLD), s.optLong(Contract.SH_FRAMES),
                s.optLong(Contract.SH_DROPPED), Math.max(0, s.optDouble(Contract.SH_DROPPED_PCT))));
        if (interval != null && interval.optInt(Contract.S_WINDOW) > 0) {
            sb.append(String.format(Locale.US, "  frame interval p50 %.1f ms · p95 %.1f ms · max %.1f ms%n",
                    interval.optDouble(Contract.S_P50_US) / 1000, interval.optDouble(Contract.S_P95_US) / 1000,
                    interval.optDouble(Contract.S_MAX_US) / 1000));
        }
        if (draw != null && draw.optInt(Contract.S_WINDOW) > 0) {
            sb.append(String.format(Locale.US, "  frame start delay p50 %.2f ms · p95 %.2f ms%n",
                    draw.optDouble(Contract.S_P50_US) / 1000, draw.optDouble(Contract.S_P95_US) / 1000));
        }
        if (first != null && first.optInt(Contract.S_WINDOW) > 0) {
            sb.append(String.format(Locale.US, "  first frame start delay mean %.2f ms", first.optDouble(Contract.S_MEAN_US) / 1000));
            if (cold != null && cold.optInt(Contract.S_WINDOW) > 0) {
                sb.append(String.format(Locale.US, " · cold %.2f ms", cold.optDouble(Contract.S_MEAN_US) / 1000));
            }
        }
        return sb.toString().trim();
    }

    static String compareLine(String label, JSONObject before, JSONObject after, String key) {
        if (before == null || after == null) return label + ": n/a";
        double b = before.optDouble(key);
        double a = after.optDouble(key);
        if (b <= 0) return label + ": n/a";
        return String.format(Locale.US, "%s: %.2f → %.2f ms (%+.1f%%)", label, b / 1000, a / 1000, (a - b) / b * 100);
    }

    static String stats(JSONObject s) {
        if (s == null || s.optInt(Contract.S_WINDOW) == 0) return "no samples";
        return String.format(Locale.US, "n=%d  mean %.0f µs  p50 %.0f  p95 %.0f  max %.0f",
                s.optInt(Contract.S_WINDOW), s.optDouble(Contract.S_MEAN_US), s.optDouble(Contract.S_P50_US),
                s.optDouble(Contract.S_P95_US), s.optDouble(Contract.S_MAX_US));
    }

    static String compare(JSONObject on, JSONObject off, int minimum) {
        if (on == null || off == null || on.optInt(Contract.S_WINDOW) < minimum || off.optInt(Contract.S_WINDOW) < minimum) {
            return "";
        }
        double before = off.optDouble(Contract.S_MEAN_US);
        double after = on.optDouble(Contract.S_MEAN_US);
        if (before <= 0) return "";
        return String.format(Locale.US, "change: mean %+.1f%%, p95 %+.1f%%",
                (after - before) / before * 100,
                (on.optDouble(Contract.S_P95_US) - off.optDouble(Contract.S_P95_US)) / Math.max(1, off.optDouble(Contract.S_P95_US)) * 100);
    }

    /** Plain-text bundle for Share/Copy and adb "status". */
    public static String fullReport(Context context, FrameworkInfo fw, StatusStore.Report report,
                                    ModuleConfig config, StatusEvaluator.Verdict verdict) {
        StringBuilder sb = new StringBuilder();
        sb.append("ShadeSwitch diagnostics · ").append(time(System.currentTimeMillis())).append("\n\n");
        sb.append("== Status ==\n").append(verdict.format()).append("\n\n");
        sb.append("== Device ==\n").append(deviceInfo(context, report, fw)).append("\n\n");
        sb.append("== App config ==\n").append(Presets.title(Presets.match(config))).append(" · ").append(config).append("\n\n");
        sb.append("== Hooks ==\n").append(hooksText(report)).append("\n\n");
        sb.append("== Shade timing ==\n").append(shadeText(report)).append("\n\n");
        sb.append("== Method timings ==\n").append(timingsText(report)).append("\n\n");
        if (fw != null && fw.error != null) sb.append("Framework error: ").append(fw.error).append("\n\n");
        sb.append("== System UI log ==\n");
        if (report != null) for (String line : report.logs()) sb.append(line).append('\n');
        return sb.toString();
    }

    static String time(long millis) {
        if (millis <= 0) return "never";
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(new Date(millis));
    }

    static String symbol(String status) {
        return switch (status) {
            case Contract.STATUS_ATTACHED -> "✓";
            case Contract.STATUS_FAILED -> "✗";
            case Contract.STATUS_MISSING -> "–";
            default -> "·";
        };
    }

    private static void line(StringBuilder sb, String key, String value) {
        sb.append(key).append(": ").append(value).append('\n');
    }

    private static int semPlatformInt() {
        try {
            return Build.VERSION.class.getField("SEM_PLATFORM_INT").getInt(null);
        } catch (Throwable ignored) {
            return -1;
        }
    }
}
