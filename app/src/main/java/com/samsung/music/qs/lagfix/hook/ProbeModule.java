package com.samsung.music.qs.lagfix.hook;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.LayoutOrigins;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Measurement only. While "profiling" is on it hooks the methods the on-device trace showed
 * dominate shade work and times them (split by the master switch, so the app can compare
 * optimisations on/off). Everything is unhooked when profiling is switched off. Probes never
 * change arguments or results.
 *
 * <ul>
 *   <li><b>Frame pacing.</b> While the shade moves (QS expansion changes) a Choreographer frame callback runs every vsync and records how
 *       late each frame started and which vsyncs were missed. That is the UI-thread jank a user
 *       feels when pulling the shade. RenderThread/GPU time is not included.</li>
 *   <li><b>Shade window traversal.</b> {@code ViewRootImpl.doTraversal} for the
 *       NotificationShade window: UI-thread measure/layout/draw cost, counted separately while
 *       the shade is hidden (work nobody sees).</li>
 *   <li><b>Layout requests.</b> {@code ViewRootImpl.requestLayout} for the same window, with the
 *       first non-framework caller on the stack, so the Inspector can name what keeps
 *       re-laying out the shade.</li>
 * </ul>
 */
final class ProbeModule extends HookModule implements HookRuntime.ReportSource {
    /** Keep pacing this long after the last sign of shade movement, to catch the settle. */
    private static final long PACING_TAIL_MS = 250;
    /** At most one stack sample per this many ms (stack walks cost tens of µs). */
    private static final long ORIGIN_SAMPLE_INTERVAL_MS = 50;

    private final MediaWaveModule wave;
    /** hook id -> resolved method (null when absent on this build). */
    private final Map<String, Method> targets = new LinkedHashMap<>();
    private final Map<String, XposedInterface.HookHandle> handles = new LinkedHashMap<>();

    private Class<?> shadeWindowClass;
    private Method getView;
    /** The shade window's ViewRootImpl once identified, and other windows' roots already checked. */
    private WeakReference<Object> shadeRoot = new WeakReference<>(null);
    private final List<WeakReference<Object>> otherRoots = new ArrayList<>();

    private final AtomicLong traversalsHidden = new AtomicLong();
    private final AtomicLong traversalsVisible = new AtomicLong();
    private final AtomicLong traversalHiddenNanos = new AtomicLong();
    private final AtomicLong layoutRequestsHidden = new AtomicLong();
    private final AtomicLong layoutRequestsVisible = new AtomicLong();
    private final LayoutOrigins origins = new LayoutOrigins(24);
    private long lastOriginSample;
    private volatile long profilingSince;

    // Frame pacing (main thread only)
    private boolean pacing;
    private long lastActivity;
    private long lastPacedFrame = -1;
    private Method frameIntervalNanos;
    private boolean intervalResolved;
    private final Choreographer.FrameCallback pacer = this::onPacedFrame;

    ProbeModule(XposedInterface module, HookRuntime runtime, MediaWaveModule wave) {
        super(module, runtime, HookTargets.MOD_PROBES);
        this.wave = wave;
    }

    @Override
    void install(ClassLoader loader) {
        runtime.addReportSource(id, this);
        if (wave.legacyDraw != null) targets.put(HookTargets.LEGACY_DRAW, wave.legacyDraw);
        if (wave.colorfulDraw != null) targets.put(HookTargets.COLORFUL_DRAW, wave.colorfulDraw);
        shadeWindowClass = findClass(loader, HookTargets.SHADE_WINDOW_VIEW);
        if (shadeWindowClass == null) {
            runtime.missing(HookTargets.PROBE_SHADE_FRAMES, "NotificationShadeWindowView not found");
            runtime.missing(HookTargets.PROBE_LAYOUT_REQUESTS, "NotificationShadeWindowView not found");
        } else {
            // Android 17 (S23U, S918U1UEU8GZIF framework.jar): doTraversal(long frameTime); older: doTraversal().
            resolve(HookTargets.PROBE_SHADE_FRAMES, loader, HookTargets.SHADE_FRAME_HOST, HookTargets.SHADE_FRAME_METHOD, 1);
            if (!targets.containsKey(HookTargets.PROBE_SHADE_FRAMES)) {
                resolve(HookTargets.PROBE_SHADE_FRAMES, loader, HookTargets.SHADE_FRAME_HOST, HookTargets.SHADE_FRAME_METHOD, 0);
            }
            resolve(HookTargets.PROBE_LAYOUT_REQUESTS, loader, HookTargets.SHADE_FRAME_HOST, HookTargets.LAYOUT_REQUEST_METHOD, 0);
        }
        for (HookTargets.Probe probe : HookTargets.METHOD_PROBES) {
            resolve(probe.id, loader, probe.classes, probe.method, probe.params);
        }
        update(runtime.config().profiling);
    }

    private void resolve(String hookId, ClassLoader loader, List<String> classes, String name, int params) {
        try {
            Class<?> type = findClass(loader, classes);
            if (type == null) {
                runtime.missing(hookId, "class not found");
                return;
            }
            Method method = findDeclared(type, name, params);
            if (method == null) {
                runtime.missing(hookId, type.getSimpleName() + "." + name + " (" + params + " args) not found");
                return;
            }
            targets.put(hookId, method);
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.profiling != next.profiling) update(next.profiling);
    }

    /** Main looper (or install): hook everything while profiling, unhook otherwise. */
    private void update(boolean on) {
        int active = 0;
        for (Map.Entry<String, Method> entry : targets.entrySet()) {
            String hookId = entry.getKey();
            XposedInterface.HookHandle handle = handles.get(hookId);
            if (on && handle == null) {
                try {
                    handle = hook(hookId, entry.getValue());
                    handles.put(hookId, handle);
                    Method m = entry.getValue();
                    runtime.attached(hookId, m.getDeclaringClass().getSimpleName() + "." + m.getName() + " timing");
                } catch (Throwable error) {
                    runtime.failed(hookId, error);
                }
            } else if (!on && handle != null) {
                try {
                    handle.unhook();
                    handles.remove(hookId);
                    runtime.idle(hookId, "profiling off");
                } catch (Throwable error) {
                    runtime.log(LogBuffer.WARN, "Unhook failed: " + hookId, error);
                }
            } else if (!on) {
                runtime.idle(hookId, "profiling off");
            }
            if (handles.containsKey(hookId)) active++;
        }
        if (on) profilingSince = SystemClock.uptimeMillis();
        runtime.setProfilingState(on ? (active > 0 ? "recording (" + active + " probes)" : "unavailable on this build") : "off");
        if (on) runtime.log(LogBuffer.INFO, "Profiling on: " + active + " probes hooked", null);
    }

    private XposedInterface.HookHandle hook(String hookId, Method method) {
        HookRuntime.HookState state = runtime.state(hookId);
        if (HookTargets.PROBE_SHADE_FRAMES.equals(hookId)) {
            return module.hook(method).setId(hookId).intercept(chain -> {
                Boolean visible = shadeVisibility(hookId, chain.getThisObject());
                if (visible == null) return chain.proceed();
                long start = System.nanoTime();
                try {
                    return chain.proceed();
                } finally {
                    try {
                        long elapsed = System.nanoTime() - start;
                        state.hits.incrementAndGet();
                        runtime.recordTiming(hookId, elapsed);
                        if (visible) {
                            traversalsVisible.incrementAndGet();
                        } else {
                            traversalsHidden.incrementAndGet();
                            traversalHiddenNanos.addAndGet(elapsed);
                        }
                    } catch (Throwable error) {
                        runtime.interceptorError(hookId, error);
                    }
                }
            });
        }
        if (HookTargets.PROBE_LAYOUT_REQUESTS.equals(hookId)) {
            return module.hook(method).setId(hookId).intercept(chain -> {
                try {
                    Boolean visible = shadeVisibility(hookId, chain.getThisObject());
                    if (visible != null) {
                        state.hits.incrementAndGet();
                        (visible ? layoutRequestsVisible : layoutRequestsHidden).incrementAndGet();
                        long now = SystemClock.uptimeMillis();
                        if (now - lastOriginSample >= ORIGIN_SAMPLE_INTERVAL_MS) {
                            lastOriginSample = now;
                            String origin = LayoutOrigins.describe(new Throwable().getStackTrace());
                            if (origins.add(origin, visible) && runtime.verbose(id)) {
                                debug("new layout request source (" + (visible ? "shade open" : "shade hidden") + "): " + origin);
                            }
                        }
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                }
                return chain.proceed();
            });
        }
        boolean expansion = HookTargets.PROBE_QS_EXPANSION.equals(hookId);
        return module.hook(method).setId(hookId).intercept(chain -> {
            long start = System.nanoTime();
            try {
                return chain.proceed();
            } finally {
                try {
                    runtime.recordTiming(hookId, System.nanoTime() - start);
                    state.hits.incrementAndGet();
                    if (expansion) onShadeActivity();
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                }
            }
        });
    }

    // ---------------------------------------------------------------- shade window identity

    /** @return null when {@code root} is not the shade window, else whether the shade is visible. */
    private Boolean shadeVisibility(String hookId, Object root) {
        try {
            View view = shadeView(root);
            if (view == null) return null;
            return view.isAttachedToWindow() && view.getWindowVisibility() == View.VISIBLE && view.isShown();
        } catch (Throwable error) {
            runtime.interceptorError(hookId, error);
            return null;
        }
    }

    /** Main thread. Cheap after the first frame: identity checks against remembered roots. */
    private View shadeView(Object root) throws ReflectiveOperationException {
        if (root == null) return null;
        if (getView == null) {
            getView = root.getClass().getDeclaredMethod("getView");
            getView.setAccessible(true);
        }
        if (root == shadeRoot.get()) return (View) getView.invoke(root);
        for (int i = otherRoots.size() - 1; i >= 0; i--) {
            Object other = otherRoots.get(i).get();
            if (other == null) otherRoots.remove(i);
            else if (other == root) return null;
        }
        Object view = getView.invoke(root);
        if (view == null) return null; // not attached yet; check again next time
        if (shadeWindowClass.isInstance(view)) {
            shadeRoot = new WeakReference<>(root);
            debug("shade window found: " + view.getClass().getSimpleName());
            return (View) view;
        }
        if (otherRoots.size() >= 32) otherRoots.remove(0);
        otherRoots.add(new WeakReference<>(root));
        return null;
    }

    // ---------------------------------------------------------------- frame pacing

    /**
     * Main thread: QS expansion changed, so the shade is moving. Starts per-vsync pacing if it
     * isn't running. Only expansion changes start pacing: content updates in an open, still shade
     * (a seekbar tick) are not movement.
     */
    private void onShadeActivity() {
        lastActivity = SystemClock.uptimeMillis();
        if (!pacing) {
            pacing = true;
            runtime.shade.markGap();
            Choreographer.getInstance().postFrameCallback(pacer);
        }
    }

    private void onPacedFrame(long frameTimeNanos) {
        try {
            long startDelay = Math.max(0, System.nanoTime() - frameTimeNanos);
            long interval = frameInterval();
            if (interval > 0) runtime.shade.setVsyncPeriod(interval); // adaptive refresh: 60 ↔ 120 Hz
            if (lastPacedFrame < 0 || frameTimeNanos != lastPacedFrame) {
                runtime.shade.onFrame(frameTimeNanos, startDelay, runtime.config().enabled);
                runtime.countSample();
                runtime.state(HookTargets.PROBE_SHADE_FRAMES).applied.incrementAndGet();
            }
            lastPacedFrame = frameTimeNanos;
        } catch (Throwable error) {
            runtime.interceptorError(HookTargets.PROBE_SHADE_FRAMES, error);
        }
        if (runtime.config().profiling && SystemClock.uptimeMillis() - lastActivity < PACING_TAIL_MS) {
            Choreographer.getInstance().postFrameCallback(pacer);
        } else {
            pacing = false;
        }
    }

    /** Choreographer#getFrameIntervalNanos is hidden; System UI is a platform app, so reflection is allowed. */
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
    private long frameInterval() {
        if (!intervalResolved) {
            intervalResolved = true;
            try {
                frameIntervalNanos = Choreographer.class.getDeclaredMethod("getFrameIntervalNanos");
                frameIntervalNanos.setAccessible(true);
            } catch (Throwable unavailable) {
                frameIntervalNanos = null;
                runtime.log(LogBuffer.INFO, "Choreographer frame interval unavailable; assuming 120 Hz", null);
            }
        }
        if (frameIntervalNanos == null) return -1;
        try {
            Object value = frameIntervalNanos.invoke(Choreographer.getInstance());
            return value instanceof Long nanos ? nanos : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    // ---------------------------------------------------------------- report

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        bundle.putLong("traversals_hidden", traversalsHidden.get());
        bundle.putLong("traversals_visible", traversalsVisible.get());
        bundle.putLong("traversal_hidden_us", traversalHiddenNanos.get() / 1000);
        bundle.putLong("layout_requests_hidden", layoutRequestsHidden.get());
        bundle.putLong("layout_requests_visible", layoutRequestsVisible.get());
        bundle.putLong("window_ms", profilingSince > 0 ? SystemClock.uptimeMillis() - profilingSince : 0);
        bundle.putStringArrayList("layout_origins", new ArrayList<>(origins.top(8)));
        return bundle;
    }

    @Override
    public void reset() {
        traversalsHidden.set(0);
        traversalsVisible.set(0);
        traversalHiddenNanos.set(0);
        layoutRequestsHidden.set(0);
        layoutRequestsVisible.set(0);
        origins.clear();
        if (profilingSince > 0) profilingSince = SystemClock.uptimeMillis();
    }
}
