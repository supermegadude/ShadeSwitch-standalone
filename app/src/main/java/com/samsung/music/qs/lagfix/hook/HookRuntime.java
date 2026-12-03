package com.samsung.music.qs.lagfix.hook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import com.samsung.music.qs.lagfix.BuildConfig;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.LatencyStats;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.ShadeTiming;
import io.github.libxposed.api.XposedInterface;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Per-process state inside SystemUI: live config, hook status counters, the log ring buffer,
 * timing stats, shade-session metrics and the background reporter that sends status to the app.
 *
 * <p>Nothing here may throw into SystemUI. Every public entry point catches Throwable.
 */
public final class HookRuntime {
    static final String TAG = "ShadeSwitch";
    private static final long DIRTY_REPORT_DELAY_MS = 10_000;
    private static final long PROFILING_REPORT_INTERVAL_MS = 5_000;
    private static final long RETRY_DELAY_MS = 30_000;
    private static final int MAX_RETRIES = 5;
    private static final int MAX_ERROR_LOGS_PER_HOOK = 5;
    private static final int TIMING_WINDOW = 1024;

    /** Mutable status for one hook id. */
    public static final class HookState {
        volatile String status = Contract.STATUS_PENDING;
        volatile String detail = "";
        volatile String lastError = "";
        final AtomicLong hits = new AtomicLong();
        final AtomicLong applied = new AtomicLong();
        final AtomicLong errors = new AtomicLong();
        volatile int tracked = -1;
    }

    /** Receives config changes on the main looper. */
    public interface ConfigListener {
        void onConfigChanged(ModuleConfig previous, ModuleConfig next);
    }

    /** A module that contributes counters to each report and clears them on reset. */
    public interface ReportSource {
        Bundle extras();

        void reset();
    }

    private final XposedInterface module;
    private final long loadedAt = System.currentTimeMillis();
    private final Map<String, HookState> hooks = new ConcurrentHashMap<>();
    private final Map<String, LatencyStats[]> timings = new ConcurrentHashMap<>();
    private final Map<String, ReportSource> sources = new ConcurrentHashMap<>();
    private final LogBuffer logs = new LogBuffer(400);
    final ShadeTiming shade = new ShadeTiming(0);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler reporter;
    private final List<ConfigListener> configListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean dirtyScheduled = new AtomicBoolean();
    private final AtomicLong samples = new AtomicLong();

    private volatile ModuleConfig config = ModuleConfig.DEFAULTS;
    private volatile String configSource = "defaults (not loaded)";
    private volatile Context context;
    private SharedPreferences prefs;
    // Strong reference: SharedPreferences implementations may hold listeners weakly.
    private SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private volatile int failedReports;
    private volatile long lastSamples = -1;
    private volatile String profilingState = "off";

    public HookRuntime(XposedInterface module) {
        this.module = module;
        HandlerThread thread = new HandlerThread("ShadeSwitch-report", Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        reporter = new Handler(thread.getLooper());
        for (String id : HookTargets.ALL) hooks.put(id, new HookState());
    }

    // ---------------------------------------------------------------- config

    public ModuleConfig config() {
        return config;
    }

    /** Loads remote preferences and subscribes to changes. Falls back to defaults on any error. */
    public void loadConfig() {
        try {
            prefs = module.getRemotePreferences(Contract.PREFS_GROUP);
            config = ModuleConfig.from(prefs.getAll());
            configSource = "remote preferences";
            log(LogBuffer.INFO, "Config loaded: " + config, null);
        } catch (Throwable error) {
            config = ModuleConfig.DEFAULTS;
            configSource = "defaults (" + error.getClass().getSimpleName() + ")";
            log(LogBuffer.WARN, "Remote preferences unavailable, using defaults", error);
            return;
        }
        try {
            prefsListener = (shared, key) -> onPrefsChanged();
            prefs.registerOnSharedPreferenceChangeListener(prefsListener);
        } catch (Throwable error) {
            // Config was read; only live updates are missing. Changes then need a System UI restart.
            configSource = "remote preferences (no live updates)";
            log(LogBuffer.WARN, "Live config updates unavailable; restart System UI after changes", error);
        }
    }

    private void onPrefsChanged() {
        try {
            ModuleConfig previous = config;
            ModuleConfig next = ModuleConfig.from(prefs.getAll());
            if (next.equals(previous)) return; // SharedPreferences fires once per key in a commit
            config = next;
            boolean settingsChanged = !next.withNonces(0, 0).equals(previous.withNonces(0, 0));
            if (settingsChanged) {
                log(LogBuffer.INFO, "Config changed: " + next, null);
                main.post(() -> {
                    for (ConfigListener listener : configListeners) {
                        try {
                            listener.onConfigChanged(previous, next);
                        } catch (Throwable error) {
                            log(LogBuffer.WARN, "Config listener failed", error);
                        }
                    }
                });
            }
            if (next.resetNonce != previous.resetNonce) reset();
            if (next.pingNonce != previous.pingNonce) {
                requestReport("ping", 0);
            } else {
                requestReport("config", 500);
            }
        } catch (Throwable error) {
            log(LogBuffer.WARN, "Config reload failed", error);
        }
    }

    public void addConfigListener(ConfigListener listener) {
        configListeners.add(listener);
    }

    public void addReportSource(String moduleId, ReportSource source) {
        sources.put(moduleId, source);
    }

    private void reset() {
        for (LatencyStats[] pair : timings.values()) {
            pair[0].clear();
            pair[1].clear();
        }
        shade.clear();
        logs.clear();
        for (HookState state : hooks.values()) {
            state.hits.set(0);
            state.applied.set(0);
            state.errors.set(0);
            state.lastError = "";
        }
        for (ReportSource source : sources.values()) {
            try {
                source.reset();
            } catch (Throwable ignored) {
                // counters only
            }
        }
        samples.set(0);
        lastSamples = -1;
        log(LogBuffer.INFO, "Counters, timings and log reset", null);
    }

    // ---------------------------------------------------------------- hook state

    public HookState state(String id) {
        return hooks.computeIfAbsent(id, key -> new HookState());
    }

    public void attached(String id, String detail) {
        HookState state = state(id);
        state.status = Contract.STATUS_ATTACHED;
        state.detail = detail;
        log(LogBuffer.INFO, "Hook attached: " + id + " — " + detail, null);
    }

    public void missing(String id, String detail) {
        HookState state = state(id);
        state.status = Contract.STATUS_MISSING;
        state.detail = detail;
        log(LogBuffer.INFO, "Hook target not on this build: " + id + " — " + detail, null);
    }

    public void idle(String id, String detail) {
        HookState state = state(id);
        state.status = Contract.STATUS_PENDING;
        state.detail = detail;
    }

    public void failed(String id, Throwable error) {
        HookState state = state(id);
        state.status = Contract.STATUS_FAILED;
        state.detail = describe(error);
        log(LogBuffer.ERROR, "Hook failed: " + id, error);
    }

    /** Records an exception caught inside an interceptor. Logs only the first few per hook. */
    public void interceptorError(String id, Throwable error) {
        HookState state = state(id);
        long count = state.errors.incrementAndGet();
        state.lastError = describe(error);
        if (count <= MAX_ERROR_LOGS_PER_HOOK) {
            log(LogBuffer.WARN, "Interceptor error in " + id + " (#" + count + ")", error);
        }
        markDirty();
    }

    /** Schedules a report soon if one isn't already pending. Cheap; safe on hot paths. */
    public void markDirty() {
        if (dirtyScheduled.compareAndSet(false, true)) {
            reporter.postDelayed(() -> {
                dirtyScheduled.set(false);
                sendReport("activity");
            }, DIRTY_REPORT_DELAY_MS);
        }
    }

    // ---------------------------------------------------------------- timings

    /** Records one duration for {@code id}, split by the master switch. Hot path: no allocation after the first call. */
    public void recordTiming(String id, long nanos) {
        LatencyStats[] pair = timings.get(id);
        if (pair == null) {
            pair = timings.computeIfAbsent(id, k -> new LatencyStats[] {
                    new LatencyStats(TIMING_WINDOW), new LatencyStats(TIMING_WINDOW)});
        }
        pair[config.enabled ? 1 : 0].add(nanos);
        samples.incrementAndGet();
    }

    void countSample() {
        samples.incrementAndGet();
    }

    void setProfilingState(String state) {
        profilingState = state;
        reporter.removeCallbacks(profilingTick);
        if (config.profiling) reporter.postDelayed(profilingTick, PROFILING_REPORT_INTERVAL_MS);
    }

    private final Runnable profilingTick = new Runnable() {
        @Override
        public void run() {
            long total = samples.get();
            if (total != lastSamples) {
                lastSamples = total;
                sendReport("profiling");
            }
            if (config.profiling) reporter.postDelayed(this, PROFILING_REPORT_INTERVAL_MS);
        }
    };

    // ---------------------------------------------------------------- logging

    /** Ring buffer always gets INFO+; DEBUG only when verbose. The framework log gets WARN+, or everything when verbose/debug build. */
    public void log(int level, String message, Throwable error) {
        try {
            boolean verbose = config.verbose;
            String line = error == null ? message : message + ": " + describe(error);
            if (level >= LogBuffer.INFO || verbose) logs.add(System.currentTimeMillis(), level, line);
            if (level >= LogBuffer.WARN || verbose || BuildConfig.DEBUG) {
                module.log(toAndroidPriority(level), TAG, message, error);
            }
        } catch (Throwable ignored) {
            // Logging must never fail SystemUI.
        }
    }

    /** Debug line for one module; kept only when verbose logging covers that module. */
    public void debug(String moduleId, String message) {
        if (config.verboseFor(moduleId)) log(LogBuffer.DEBUG, "[" + moduleId + "] " + message, null);
    }

    public boolean verbose(String moduleId) {
        return config.verboseFor(moduleId);
    }

    private static int toAndroidPriority(int level) {
        return switch (level) {
            case LogBuffer.DEBUG -> Log.DEBUG;
            case LogBuffer.INFO -> Log.INFO;
            case LogBuffer.WARN -> Log.WARN;
            default -> Log.ERROR;
        };
    }

    static String describe(Throwable error) {
        if (error == null) return "";
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    // ---------------------------------------------------------------- reporting

    /** Called once SystemUI's Application exists. */
    public void setContext(Context value) {
        if (value == null || context != null) return;
        context = value;
        log(LogBuffer.INFO, "SystemUI context captured", null);
        // Let SystemUI finish starting before the first cross-process call.
        requestReport("startup", 3_000);
    }

    Context context() {
        return context;
    }

    public void requestReport(String reason, long delayMs) {
        reporter.removeCallbacksAndMessages(REPORT_TOKEN);
        reporter.postAtTime(() -> sendReport(reason), REPORT_TOKEN,
                SystemClock.uptimeMillis() + Math.max(0, delayMs));
    }

    private static final Object REPORT_TOKEN = new Object();

    /** Runs on the reporter thread only. */
    private void sendReport(String reason) {
        try {
            Context ctx = context != null ? context : currentApplication();
            if (ctx == null) {
                debug(HookTargets.MOD_CORE, "No context yet; report deferred");
                requestReport(reason, RETRY_DELAY_MS);
                return;
            }
            context = ctx;
            Bundle report = buildReport(ctx, reason);
            Bundle reply = ctx.getContentResolver().call(
                    Uri.parse(Contract.STATUS_URI), Contract.METHOD_REPORT, null, report);
            if (reply == null) throw new IllegalStateException("provider returned null (app missing?)");
            if (failedReports > 0) log(LogBuffer.INFO, "Status report delivered after " + failedReports + " failures", null);
            failedReports = 0;
            debug(HookTargets.MOD_CORE, "Report sent (" + reason + ")");
        } catch (Throwable error) {
            failedReports++;
            if (failedReports == 1 || config.verbose) {
                log(LogBuffer.WARN, "Status report to app failed (" + reason + ")", error);
            }
            if (failedReports <= MAX_RETRIES) requestReport("retry", RETRY_DELAY_MS * failedReports);
        }
    }

    private Bundle buildReport(Context ctx, String reason) {
        Bundle bundle = new Bundle();
        bundle.putInt(Contract.R_PROTOCOL, Contract.REPORT_PROTOCOL);
        bundle.putInt(Contract.R_MODULE_VERSION, BuildConfig.VERSION_CODE);
        bundle.putInt(Contract.R_PID, Process.myPid());
        bundle.putLong(Contract.R_LOADED_AT, loadedAt);
        bundle.putLong(Contract.R_SENT_AT, System.currentTimeMillis());
        bundle.putString(Contract.R_REASON, reason);
        bundle.putString(Contract.R_FRAMEWORK, safe(module::getFrameworkName));
        bundle.putString(Contract.R_FRAMEWORK_VERSION, safe(module::getFrameworkVersion));
        try {
            bundle.putInt(Contract.R_API, module.getApiVersion());
        } catch (Throwable ignored) {
            bundle.putInt(Contract.R_API, -1);
        }
        try {
            PackageInfo info = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            bundle.putString(Contract.R_SYSTEMUI_VERSION, info.versionName);
            bundle.putLong(Contract.R_SYSTEMUI_VERSION_CODE, info.getLongVersionCode());
        } catch (Throwable ignored) {
            // leave absent
        }
        bundle.putString(Contract.R_ONEUI_PROP, systemProperty("ro.build.version.oneui"));
        bundle.putInt(Contract.R_SEM_PLATFORM, semPlatformInt());
        bundle.putString(Contract.R_CONFIG_SOURCE, configSource);
        ModuleConfig current = config;
        bundle.putBundle(Contract.R_CONFIG, toBundle(current.toMap()));
        bundle.putLong(Contract.R_PING_NONCE, current.pingNonce);

        Bundle hookBundle = new Bundle();
        List<String> ids = new ArrayList<>(HookTargets.ALL);
        for (String id : hooks.keySet()) if (!ids.contains(id)) ids.add(id);
        for (String id : ids) {
            HookState state = hooks.get(id);
            if (state == null) continue;
            Bundle h = new Bundle();
            h.putString(Contract.H_STATUS, state.status);
            h.putString(Contract.H_DETAIL, state.detail);
            h.putString(Contract.H_MODULE, HookTargets.moduleOf(id));
            h.putLong(Contract.H_HITS, state.hits.get());
            h.putLong(Contract.H_APPLIED, state.applied.get());
            h.putLong(Contract.H_ERRORS, state.errors.get());
            h.putString(Contract.H_LAST_ERROR, state.lastError);
            h.putInt(Contract.H_TRACKED, state.tracked);
            hookBundle.putBundle(id, h);
        }
        bundle.putBundle(Contract.R_HOOKS, hookBundle);

        Bundle timingBundle = new Bundle();
        for (Map.Entry<String, LatencyStats[]> entry : timings.entrySet()) {
            Bundle pair = new Bundle();
            pair.putBundle("off", stats(entry.getValue()[0]));
            pair.putBundle("on", stats(entry.getValue()[1]));
            timingBundle.putBundle(entry.getKey(), pair);
        }
        bundle.putBundle(Contract.R_TIMINGS, timingBundle);
        bundle.putBundle(Contract.R_SHADE, shadeBundle());

        Bundle extras = new Bundle();
        for (Map.Entry<String, ReportSource> entry : sources.entrySet()) {
            try {
                Bundle value = entry.getValue().extras();
                if (value != null) extras.putBundle(entry.getKey(), value);
            } catch (Throwable ignored) {
                // optional
            }
        }
        bundle.putBundle(Contract.R_EXTRAS, extras);
        bundle.putString(Contract.R_PROFILING_STATE, profilingState);
        bundle.putStringArrayList(Contract.R_LOGS, new ArrayList<>(logs.snapshot()));
        return bundle;
    }

    private Bundle shadeBundle() {
        Bundle bundle = new Bundle();
        synchronized (shade) {
            for (int i = 0; i < 2; i++) {
                Bundle s = new Bundle();
                s.putLong(Contract.SH_SESSIONS, shade.sessions[i]);
                s.putLong(Contract.SH_COLD, shade.coldSessions[i]);
                s.putLong(Contract.SH_FRAMES, shade.frames[i]);
                s.putLong(Contract.SH_DROPPED, shade.dropped[i]);
                s.putDouble(Contract.SH_DROPPED_PCT, shade.droppedPercent(i == 1));
                s.putBundle(Contract.SH_INTERVAL, stats(shade.intervals[i]));
                s.putBundle(Contract.SH_DRAW, stats(shade.drawTimes[i]));
                s.putBundle(Contract.SH_FIRST, stats(shade.firstDraw[i]));
                s.putBundle(Contract.SH_FIRST_COLD, stats(shade.firstDrawCold[i]));
                bundle.putBundle(i == 1 ? "on" : "off", s);
            }
            bundle.putLong(Contract.SH_VSYNC_US, shade.vsyncPeriodNs() / 1000);
        }
        return bundle;
    }

    static Bundle toBundle(Map<String, Object> values) {
        Bundle bundle = new Bundle();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Boolean b) bundle.putBoolean(entry.getKey(), b);
            else if (value instanceof Integer i) bundle.putInt(entry.getKey(), i);
            else if (value instanceof Long l) bundle.putLong(entry.getKey(), l);
            else if (value != null) bundle.putString(entry.getKey(), value.toString());
        }
        return bundle;
    }

    static Bundle stats(LatencyStats stats) {
        LatencyStats.Summary summary = stats.summary();
        Bundle bundle = new Bundle();
        bundle.putLong(Contract.S_TOTAL, summary.total);
        bundle.putInt(Contract.S_WINDOW, summary.window);
        bundle.putDouble(Contract.S_MEAN_US, summary.meanUs);
        bundle.putDouble(Contract.S_P50_US, summary.p50Us);
        bundle.putDouble(Contract.S_P95_US, summary.p95Us);
        bundle.putDouble(Contract.S_MAX_US, summary.maxUs);
        return bundle;
    }

    private interface StringSource {
        String get();
    }

    private static String safe(StringSource source) {
        try {
            return source.get();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** SystemUI is a platform app, so hidden-API reflection is permitted here. */
    @SuppressLint("PrivateApi")
    static String systemProperty(String key) {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            Object value = properties.getMethod("get", String.class, String.class).invoke(null, key, "");
            return value instanceof String s && !s.isEmpty() ? s : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Samsung-only Build.VERSION.SEM_PLATFORM_INT; -1 when absent. */
    static int semPlatformInt() {
        try {
            return Build.VERSION.class.getField("SEM_PLATFORM_INT").getInt(null);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    @SuppressLint("PrivateApi") // Runs inside SystemUI (platform-signed); fallback only.
    private static Context currentApplication() {
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            return app instanceof Context c ? c : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    Handler mainHandler() {
        return main;
    }
}
