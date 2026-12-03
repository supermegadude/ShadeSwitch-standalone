package com.samsung.music.qs.lagfix.core;

/** Constants shared by the SystemUI hook side and the companion app. Pure Java. */
public final class Contract {
    private Contract() {}

    public static final String SYSTEMUI = "com.android.systemui";
    public static final String MODULE_PACKAGE = "com.samsung.music.qs.lagfix";

    /** StatusProvider authority; matches ${applicationId}.status in the manifest. */
    public static final String STATUS_AUTHORITY = MODULE_PACKAGE + ".status";
    public static final String STATUS_URI = "content://" + STATUS_AUTHORITY;

    /** Remote preference group the app writes and SystemUI reads. */
    public static final String PREFS_GROUP = "config";

    /** Bumped when the report bundle layout changes incompatibly. */
    public static final int REPORT_PROTOCOL = 2;

    // Provider methods
    public static final String METHOD_REPORT = "report"; // SystemUI -> app
    public static final String METHOD_STATUS = "status"; // adb/app -> app
    public static final String METHOD_LOGS = "logs";     // adb/app -> app
    public static final String METHOD_SET = "set";       // adb/app -> app (writes remote prefs)
    public static final String METHOD_PING = "ping";     // adb/app -> asks SystemUI to report now
    public static final String METHOD_RESET = "reset";   // adb/app -> asks SystemUI to clear counters, timings, log
    public static final String METHOD_PRESET = "preset"; // adb/app -> applies a Basic-mode preset

    // Report bundle keys
    public static final String R_PROTOCOL = "protocol";
    public static final String R_MODULE_VERSION = "module_version";
    public static final String R_PID = "pid";
    public static final String R_LOADED_AT = "loaded_at";
    public static final String R_SENT_AT = "sent_at";
    public static final String R_REASON = "reason";
    public static final String R_FRAMEWORK = "framework";
    public static final String R_FRAMEWORK_VERSION = "framework_version";
    public static final String R_API = "api";
    public static final String R_SYSTEMUI_VERSION = "systemui_version";
    public static final String R_SYSTEMUI_VERSION_CODE = "systemui_version_code";
    public static final String R_ONEUI_PROP = "oneui_prop";
    public static final String R_SEM_PLATFORM = "sem_platform_int";
    public static final String R_CONFIG_SOURCE = "config_source";
    public static final String R_CONFIG = "config";
    public static final String R_HOOKS = "hooks";
    /** Bundle: timing id -> {on: stats, off: stats}. Stats split by the master switch. */
    public static final String R_TIMINGS = "timings";
    /** Bundle: shade-session metrics from the panel frame probe, {on: ..., off: ...}. */
    public static final String R_SHADE = "shade";
    /** Bundle: module id -> module-specific counters (blur radii, cache hits). */
    public static final String R_EXTRAS = "extras";
    public static final String R_PROFILING_STATE = "profiling_state";
    public static final String R_LOGS = "logs";
    public static final String R_PING_NONCE = "ping_nonce";

    // Per-hook bundle keys
    public static final String H_STATUS = "status";
    public static final String H_DETAIL = "detail";
    public static final String H_HITS = "hits";
    public static final String H_APPLIED = "applied";
    public static final String H_ERRORS = "errors";
    public static final String H_LAST_ERROR = "last_error";
    public static final String H_TRACKED = "tracked";
    public static final String H_MODULE = "module";

    // Stats bundle keys
    public static final String S_TOTAL = "total";
    public static final String S_WINDOW = "window";
    public static final String S_MEAN_US = "mean_us";
    public static final String S_P50_US = "p50_us";
    public static final String S_P95_US = "p95_us";
    public static final String S_MAX_US = "max_us";

    // Shade bundle keys (per state)
    public static final String SH_SESSIONS = "sessions";
    public static final String SH_COLD = "cold_sessions";
    public static final String SH_FRAMES = "frames";
    public static final String SH_DROPPED = "dropped";
    public static final String SH_DROPPED_PCT = "dropped_pct";
    public static final String SH_INTERVAL = "interval";
    public static final String SH_DRAW = "draw";
    public static final String SH_FIRST = "first_draw";
    public static final String SH_FIRST_COLD = "first_draw_cold";
    public static final String SH_VSYNC_US = "vsync_us";

    // Hook status values
    public static final String STATUS_ATTACHED = "attached";
    public static final String STATUS_MISSING = "missing";   // class/member absent on this build
    public static final String STATUS_FAILED = "failed";     // resolved but hooking threw
    public static final String STATUS_PENDING = "pending";   // not attached yet / only while profiling
}
