package com.samsung.music.qs.lagfix.hook;

import android.os.Bundle;
import com.samsung.music.qs.lagfix.core.BlurPolicy;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;

/**
 * Quick panel window blur: scales the radius Samsung passes to
 * {@code SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)}, which feeds
 * {@code SemBlurInfo.Builder.setRadius}. A radius of 0 (blur blocked, e.g. power saving) is left
 * alone. Only the argument changes; Samsung's own builder logic, colour curve and blocking rules
 * still run. A new radius takes effect the next time Samsung rebuilds the blur info (the next
 * panel expansion), not mid-animation.
 */
final class BlurModule extends HookModule implements HookRuntime.ReportSource {
    private volatile int lastIn = -1;
    private volatile int lastOut = -1;

    BlurModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_BLUR);
    }

    @Override
    void install(ClassLoader loader) {
        String hookId = HookTargets.BLUR_RADIUS;
        runtime.addReportSource(id, this);
        Class<?> interactor = findClass(loader, HookTargets.BLUR_INTERACTOR);
        if (interactor == null) {
            runtime.missing(hookId, "class not found");
            return;
        }
        Method builder = findDeclared(interactor, HookTargets.BLUR_BUILDER_METHOD, 1);
        if (builder == null || builder.getParameterTypes()[0] != int.class) {
            runtime.missing(hookId, HookTargets.BLUR_BUILDER_METHOD + "(int) not found");
            return;
        }
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(builder).setId(hookId).intercept(chain -> {
                Object[] args = null;
                try {
                    state.hits.incrementAndGet();
                    ModuleConfig config = runtime.config();
                    if (chain.getArg(0) instanceof Integer radius) {
                        int scaled = BlurPolicy.scale(radius, config.blurScale, config.blurActive());
                        if (radius > 0) { // collapse passes 0; keep the last real radius for the report
                            lastIn = radius;
                            lastOut = scaled;
                        }
                        if (scaled != radius) {
                            args = new Object[] {scaled};
                            state.applied.incrementAndGet();
                        }
                        if (runtime.verbose(id)) debug("radius " + radius + " → " + scaled);
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    args = null;
                }
                return args == null ? chain.proceed() : chain.proceed(args);
            });
            runtime.attached(hookId, interactor.getSimpleName() + "." + builder.getName() + "(int)");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.blurActive() != next.blurActive() || previous.blurScale != next.blurScale) {
            runtime.log(com.samsung.music.qs.lagfix.core.LogBuffer.INFO, "Panel blur: "
                    + (next.blurActive() ? next.blurScale + "% of stock radius" : "stock")
                    + "; applies from the next panel expansion", null);
        }
    }

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        bundle.putInt("last_radius_in", lastIn);
        bundle.putInt("last_radius_out", lastOut);
        return bundle;
    }

    @Override
    public void reset() {
        // radii are state, not counters
    }
}
