package com.samsung.music.qs.lagfix.app;

import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.StatusEvaluator;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Persists the latest SystemUI report as JSON in app-private storage. */
public final class StatusStore {
    private static final String TAG = "ShadeSwitch";
    private static final String FILE = "last_report.json";
    private static final String RECEIVED_AT = "received_at";

    private StatusStore() {}

    public static synchronized void save(Context context, Bundle report) throws Exception {
        JSONObject json = toJson(report);
        json.put(RECEIVED_AT, System.currentTimeMillis());
        File target = new File(context.getFilesDir(), FILE);
        File temp = new File(context.getFilesDir(), FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!temp.renameTo(target)) throw new IllegalStateException("rename failed");
    }

    public static synchronized Report load(Context context) {
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) return null;
        try {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            return new Report(new JSONObject(text));
        } catch (Throwable error) {
            Log.w(TAG, "Unreadable report", error);
            return null;
        }
    }

    public static synchronized void clear(Context context) {
        //noinspection ResultOfMethodCallIgnored
        new File(context.getFilesDir(), FILE).delete();
    }

    @SuppressWarnings("deprecation") // Bundle.get(String): types vary by key; the report is ours.
    static JSONObject toJson(Bundle bundle) throws Exception {
        JSONObject json = new JSONObject();
        for (String key : bundle.keySet()) {
            Object value = bundle.get(key);
            if (value instanceof Bundle nested) json.put(key, toJson(nested));
            else if (value instanceof Collection<?> list) json.put(key, new JSONArray(list));
            else if (value instanceof String[] array) json.put(key, new JSONArray(array));
            else if (value instanceof Double d && (d.isNaN() || d.isInfinite())) json.put(key, 0);
            else json.put(key, value);
        }
        return json;
    }

    /** Read-only view of a stored report. */
    public static final class Report {
        public final JSONObject json;

        Report(JSONObject json) {
            this.json = json;
        }

        public long receivedAt() {
            return json.optLong(RECEIVED_AT, 0);
        }

        public long sentAt() {
            return json.optLong(Contract.R_SENT_AT, 0);
        }

        public int pid() {
            return json.optInt(Contract.R_PID, -1);
        }

        public int protocol() {
            return json.optInt(Contract.R_PROTOCOL, -1);
        }

        public String string(String key) {
            return json.isNull(key) ? null : json.optString(key, null);
        }

        public JSONObject config() {
            return json.optJSONObject(Contract.R_CONFIG);
        }

        public long pingNonce() {
            return json.optLong(Contract.R_PING_NONCE, 0);
        }

        public Map<String, StatusEvaluator.HookInfo> hooks() {
            Map<String, StatusEvaluator.HookInfo> result = new LinkedHashMap<>();
            JSONObject hooks = json.optJSONObject(Contract.R_HOOKS);
            if (hooks == null) return result;
            for (Iterator<String> it = hooks.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject h = hooks.optJSONObject(id);
                if (h == null) continue;
                result.put(id, new StatusEvaluator.HookInfo(h.optString(Contract.H_STATUS),
                        h.optLong(Contract.H_HITS), h.optLong(Contract.H_ERRORS), h.optString(Contract.H_DETAIL)));
            }
            return result;
        }

        public JSONObject hook(String id) {
            JSONObject hooks = json.optJSONObject(Contract.R_HOOKS);
            return hooks == null ? null : hooks.optJSONObject(id);
        }

        public int moduleVersion() {
            return json.optInt(Contract.R_MODULE_VERSION, -1);
        }

        /** Config echoed by System UI as a plain map (for ModuleConfig.from). */
        public Map<String, Object> configMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            JSONObject cfg = config();
            if (cfg == null) return null;
            for (Iterator<String> it = cfg.keys(); it.hasNext(); ) {
                String key = it.next();
                map.put(key, cfg.opt(key));
            }
            return map;
        }

        /** {on: stats, off: stats} for a timing id, or null. */
        public JSONObject timing(String id) {
            JSONObject timings = json.optJSONObject(Contract.R_TIMINGS);
            return timings == null ? null : timings.optJSONObject(id);
        }

        public List<String> timingIds() {
            List<String> ids = new ArrayList<>();
            JSONObject timings = json.optJSONObject(Contract.R_TIMINGS);
            if (timings != null) for (Iterator<String> it = timings.keys(); it.hasNext(); ) ids.add(it.next());
            return ids;
        }

        /** Shade metrics for one state (optimisations on/off), or null. */
        public JSONObject shade(boolean optimizationOn) {
            JSONObject shade = json.optJSONObject(Contract.R_SHADE);
            return shade == null ? null : shade.optJSONObject(optimizationOn ? "on" : "off");
        }

        public long vsyncMicros() {
            JSONObject shade = json.optJSONObject(Contract.R_SHADE);
            return shade == null ? 0 : shade.optLong(Contract.SH_VSYNC_US, 0);
        }

        public JSONObject extras(String module) {
            JSONObject extras = json.optJSONObject(Contract.R_EXTRAS);
            return extras == null ? null : extras.optJSONObject(module);
        }

        public List<String> logs() {
            List<String> lines = new ArrayList<>();
            JSONArray array = json.optJSONArray(Contract.R_LOGS);
            if (array != null) for (int i = 0; i < array.length(); i++) lines.add(array.optString(i));
            return lines;
        }
    }
}
