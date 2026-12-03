package com.samsung.music.qs.lagfix.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;
import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.StatusEvaluator;
import java.util.Arrays;

/**
 * Status channel. SystemUI pushes reports here ({@code report}); adb and the app read status
 * ({@code status}, {@code logs}) and drive the module ({@code set}, {@code ping}).
 *
 * <pre>
 * adb shell content call --uri content://com.samsung.music.qs.lagfix.status --method status
 * adb shell content call --uri content://com.samsung.music.qs.lagfix.status --method set --arg enabled=false
 * adb shell content call --uri content://com.samsung.music.qs.lagfix.status --method preset --arg smooth
 * </pre>
 *
 * Access control: {@code report} only from the com.android.systemui UID. Everything else only
 * from shell (adb), root or this app.
 */
public final class StatusProvider extends ContentProvider {
    private static final String TAG = "ShadeSwitch";
    private static final int ROOT_UID = 0;
    private static final int SHELL_UID = 2000;

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context context = getContext();
        if (context == null) return null;
        int uid = Binder.getCallingUid();
        if (Contract.METHOD_REPORT.equals(method)) {
            if (!isSystemUi(context, uid)) throw new SecurityException("report is accepted from System UI only");
            if (extras == null) throw new IllegalArgumentException("missing report");
            long token = Binder.clearCallingIdentity();
            try {
                StatusStore.save(context, extras);
                context.getContentResolver().notifyChange(Uri.parse(Contract.STATUS_URI), null);
            } catch (Exception error) {
                Log.w(TAG, "Saving report failed", error);
                throw new IllegalStateException("save failed: " + error);
            } finally {
                Binder.restoreCallingIdentity(token);
            }
            Bundle ok = new Bundle();
            ok.putBoolean("ok", true);
            return ok;
        }
        if (uid != ROOT_UID && uid != SHELL_UID && uid != Process.myUid()) {
            throw new SecurityException("not allowed for uid " + uid);
        }
        long token = Binder.clearCallingIdentity();
        try {
            return switch (method) {
                case Contract.METHOD_STATUS -> status(context);
                case Contract.METHOD_LOGS -> logs(context);
                case Contract.METHOD_PING -> result("delivered", ConfigStore.get(context).ping() > 0);
                case Contract.METHOD_SET -> result("delivered", ConfigStore.get(context).setFromString(arg));
                case Contract.METHOD_PRESET -> result("delivered", ConfigStore.get(context).applyPreset(arg));
                case Contract.METHOD_RESET -> result("delivered", ConfigStore.get(context).resetCounters());
                default -> throw new IllegalArgumentException("unknown method " + method
                        + "; use status, logs, ping, reset, set --arg key=value or preset --arg balanced|smooth|battery|stock");
            };
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private static Bundle status(Context context) {
        Diagnostics.FrameworkInfo fw = Diagnostics.framework();
        StatusStore.Report report = StatusStore.load(context);
        var config = ConfigStore.get(context).load();
        StatusEvaluator.Verdict verdict = StatusEvaluator.evaluate(Diagnostics.input(fw, report, config));
        Bundle bundle = new Bundle();
        // Single key: Bundle.toString() orders keys by hash, so several text keys interleave in adb output.
        bundle.putString("text", "level: " + verdict.level + "\n" + verdict.format()
                + "\n\n== Device ==\n" + Diagnostics.deviceInfo(context, report, fw)
                + "\n\npreset: " + com.samsung.music.qs.lagfix.core.Presets.match(config) + " · " + config
                + "\n\n== Hooks ==\n" + Diagnostics.hooksText(report)
                + "\n\n== Shade timing ==\n" + Diagnostics.shadeText(report)
                + "\n\n== Method timings ==\n" + Diagnostics.timingsText(report));
        return bundle;
    }

    private static Bundle logs(Context context) {
        StatusStore.Report report = StatusStore.load(context);
        Bundle bundle = new Bundle();
        bundle.putString("text", report == null ? "" : String.join("\n", report.logs()));
        return bundle;
    }

    private static Bundle result(String key, boolean value) {
        Bundle bundle = new Bundle();
        bundle.putBoolean(key, value);
        if (!value) bundle.putString("note", "saved locally; framework service not connected");
        return bundle;
    }

    private static boolean isSystemUi(Context context, int uid) {
        String[] packages = context.getPackageManager().getPackagesForUid(uid);
        return packages != null && Arrays.asList(packages).contains(Contract.SYSTEMUI);
    }

    // Not a table provider.
    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
