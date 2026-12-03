package com.samsung.music.qs.lagfix;

import com.samsung.music.qs.lagfix.core.Contract;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.hook.HookRuntime;
import com.samsung.music.qs.lagfix.hook.Modules;
import io.github.libxposed.api.XposedModule;

/**
 * libxposed API 102 entry point (META-INF/xposed/java_init.list). Installs once, in the SystemUI
 * main process only. Every step is guarded: a failure leaves SystemUI stock and gets reported to
 * the companion app. The class name is kept for continuity with earlier releases.
 */
public final class SamsungMusicWavesHook extends XposedModule {
    private boolean targetProcess;
    private boolean installed;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        // Only SystemUI's main process. Not :screenshot or other SystemUI sub-processes.
        targetProcess = Contract.SYSTEMUI.equals(param.getProcessName());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!targetProcess || installed || !Contract.SYSTEMUI.equals(param.getPackageName())) {
            return;
        }
        installed = true;
        HookRuntime runtime;
        try {
            runtime = new HookRuntime(this);
        } catch (Throwable error) {
            log(android.util.Log.ERROR, "ShadeSwitch", "Runtime init failed; module inactive", error);
            return;
        }
        try {
            runtime.loadConfig();
            Modules.install(this, runtime, param.getClassLoader());
            runtime.log(LogBuffer.INFO, "Installed in " + param.getPackageName()
                    + " (module " + BuildConfig.VERSION_NAME + ", API " + getApiVersion() + ")", null);
        } catch (Throwable error) {
            runtime.log(LogBuffer.ERROR, "Install aborted; SystemUI left unmodified where not yet hooked", error);
        }
    }
}
