package com.samsung.music.qs.lagfix.hook;

import android.app.Application;
import android.app.Instrumentation;
import com.samsung.music.qs.lagfix.core.HookTargets;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;

/**
 * Captures SystemUI's Application for the status reporter. Instrumentation is public API and this
 * hook only lives in the SystemUI process. It removes itself after the first call.
 */
final class ContextCapture {
    private ContextCapture() {}

    static void install(XposedInterface module, HookRuntime runtime) {
        String id = HookTargets.CONTEXT_CAPTURE;
        try {
            Method method = Instrumentation.class.getDeclaredMethod("callApplicationOnCreate", Application.class);
            XposedInterface.HookHandle[] self = new XposedInterface.HookHandle[1];
            self[0] = module.hook(method).setId(id).intercept(chain -> {
                try {
                    Object app = chain.getArg(0);
                    if (app instanceof Application application) {
                        runtime.state(id).hits.incrementAndGet();
                        runtime.setContext(application);
                        runtime.mainHandler().post(() -> {
                            try {
                                if (self[0] != null) self[0].unhook();
                                runtime.idle(id, "captured; unhooked");
                            } catch (Throwable ignored) {
                                // harmless: hook stays but setContext ignores repeats
                            }
                        });
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(id, error);
                }
                return chain.proceed();
            });
            runtime.attached(id, "Instrumentation.callApplicationOnCreate");
        } catch (Throwable error) {
            runtime.failed(id, error);
        }
    }
}
