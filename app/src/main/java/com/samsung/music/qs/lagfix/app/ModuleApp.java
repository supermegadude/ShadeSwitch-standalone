package com.samsung.music.qs.lagfix.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Receives the libxposed service binder. The framework only delivers it when this module is
 * enabled in LSPosed, so {@link #service()} != null is the first "is it active" signal.
 */
public final class ModuleApp extends Application implements XposedServiceHelper.OnServiceListener {
    private static volatile XposedService service;
    private static final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    /** Serial executor for every framework IPC (never on the main thread). */
    public static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ShadeSwitch-io");
        thread.setDaemon(true);
        return thread;
    });
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    @Override
    public void onServiceBind(XposedService bound) {
        service = bound;
        IO.execute(() -> {
            ConfigStore.get(this).onServiceBound(bound);
            notifyListeners();
        });
    }

    @Override
    public void onServiceDied(XposedService dead) {
        if (service == dead) service = null;
        notifyListeners();
    }

    public static XposedService service() {
        return service;
    }

    public static void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        main.post(() -> {
            for (Runnable listener : listeners) listener.run();
        });
    }
}
