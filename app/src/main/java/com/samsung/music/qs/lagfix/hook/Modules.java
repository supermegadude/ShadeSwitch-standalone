package com.samsung.music.qs.lagfix.hook;

import io.github.libxposed.api.XposedInterface;

/** Installs every module independently. Public entry for {@code SamsungMusicWavesHook}. */
public final class Modules {
    private Modules() {}

    public static void install(XposedInterface module, HookRuntime runtime, ClassLoader loader) {
        ContextCapture.install(module, runtime);
        MediaWaveModule wave = new MediaWaveModule(module, runtime);
        wave.installGuarded(loader);
        new BlurModule(module, runtime).installGuarded(loader);
        new MediaColorsModule(module, runtime).installGuarded(loader);
        // Last: reuses the wave draw methods resolved above.
        new ProbeModule(module, runtime, wave).installGuarded(loader);
    }
}
