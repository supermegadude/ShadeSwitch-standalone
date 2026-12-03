package com.samsung.music.qs.lagfix.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.Presets;
import io.github.libxposed.service.XposedService;
import java.util.Map;

/**
 * Writes configuration to libxposed remote preferences (read live by SystemUI) and mirrors it in
 * a local SharedPreferences, so the UI keeps its values while the framework isn't connected.
 * Edits made while disconnected are pushed when the service binds.
 */
public final class ConfigStore {
    private static final String TAG = "ShadeSwitch";
    private static final String LOCAL = "config_local";
    private static final String KEY_DIRTY = "_pending_push";
    private static ConfigStore instance;

    private final SharedPreferences local;

    private ConfigStore(Context context) {
        local = context.getApplicationContext().getSharedPreferences(LOCAL, Context.MODE_PRIVATE);
    }

    public static synchronized ConfigStore get(Context context) {
        if (instance == null) instance = new ConfigStore(context);
        return instance;
    }

    public ModuleConfig load() {
        SharedPreferences remote = remote();
        if (remote != null) {
            try {
                return ModuleConfig.from(remote.getAll());
            } catch (Throwable error) {
                Log.w(TAG, "Remote preferences read failed", error);
            }
        }
        return ModuleConfig.from(local.getAll());
    }

    public interface Edit {
        void apply(SharedPreferences.Editor editor);
    }

    /** @return true when the change reached the framework (i.e. SystemUI will see it) */
    public boolean write(Edit edit) {
        SharedPreferences.Editor localEditor = local.edit();
        edit.apply(localEditor);
        SharedPreferences remote = remote();
        boolean pushed = false;
        if (remote != null) {
            try {
                SharedPreferences.Editor editor = remote.edit();
                edit.apply(editor);
                pushed = editor.commit();
            } catch (Throwable error) {
                Log.w(TAG, "Remote preferences write failed", error);
            }
        }
        localEditor.putBoolean(KEY_DIRTY, !pushed).apply();
        return pushed;
    }

    /**
     * Writes every setting of {@code next} in one commit (nonces excluded), so System UI sees a
     * preset or an Advanced change as a single update.
     */
    public boolean apply(ModuleConfig next) {
        Map<String, Object> values = next.toMap();
        values.remove(ModuleConfig.KEY_PING_NONCE);
        values.remove(ModuleConfig.KEY_RESET_NONCE);
        return write(e -> values.forEach((key, value) -> put(e, key, value)));
    }

    /** Applies a Basic-mode preset on top of the current settings. */
    public boolean applyPreset(String presetId) {
        return apply(Presets.apply(presetId, load()));
    }

    public boolean restoreDefaults() {
        return apply(Presets.apply(Presets.BALANCED, load()));
    }

    /** Asks SystemUI to report now. @return the nonce written, or -1 if not delivered */
    public long ping() {
        long nonce = System.currentTimeMillis();
        return write(e -> e.putLong(ModuleConfig.KEY_PING_NONCE, nonce)) ? nonce : -1;
    }

    public boolean resetCounters() {
        long nonce = System.currentTimeMillis();
        return write(e -> e.putLong(ModuleConfig.KEY_RESET_NONCE, nonce));
    }

    /** Applies a validated "key=value" string from adb (METHOD_SET). */
    public boolean setFromString(String assignment) {
        ModuleConfig.Assignment parsed = ModuleConfig.parseAssignment(assignment);
        return write(e -> put(e, parsed.key, parsed.value));
    }

    void onServiceBound(XposedService service) {
        try {
            SharedPreferences remote = service.getRemotePreferences(Contract.PREFS_GROUP);
            Map<String, ?> remoteValues = remote.getAll();
            if (local.getBoolean(KEY_DIRTY, false) || remoteValues.isEmpty()) {
                // Push offline edits (or first-run defaults) to the framework.
                SharedPreferences.Editor editor = remote.edit();
                ModuleConfig.from(local.getAll()).toMap().forEach((key, value) -> put(editor, key, value));
                if (editor.commit()) local.edit().putBoolean(KEY_DIRTY, false).apply();
            } else {
                // Framework copy is authoritative; refresh the mirror.
                SharedPreferences.Editor mirror = local.edit();
                ModuleConfig.from(remoteValues).toMap().forEach((key, value) -> put(mirror, key, value));
                mirror.apply();
            }
        } catch (Throwable error) {
            Log.w(TAG, "Remote preference sync failed", error);
        }
    }

    static void put(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean b) editor.putBoolean(key, b);
        else if (value instanceof Integer i) editor.putInt(key, i);
        else if (value instanceof Long l) editor.putLong(key, l);
        else if (value instanceof String text) editor.putString(key, text);
    }

    private static SharedPreferences remote() {
        XposedService service = ModuleApp.service();
        if (service == null) return null;
        try {
            return service.getRemotePreferences(Contract.PREFS_GROUP);
        } catch (Throwable error) {
            Log.w(TAG, "Remote preferences unavailable", error);
            return null;
        }
    }
}
