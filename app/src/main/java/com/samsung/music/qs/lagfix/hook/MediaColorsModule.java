package com.samsung.music.qs.lagfix.hook;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.WeakKeyCache;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;

/**
 * Album-art colour extraction cache. {@code MediaShaderColorExtractor.extractColorsFromDrawable}
 * runs a palette pass over the artwork every time the media card rebinds. When the artwork is a
 * BitmapDrawable whose Bitmap is the same object with the same generation id (pixels unchanged),
 * the previous result is returned instead of recomputing it. ExtractedColors is immutable
 * (four ints written only by its constructor), so sharing an instance is safe. Any other kind of
 * drawable, a recycled bitmap or a null result always goes to Samsung's code.
 *
 * <p>While profiling is on, every real extraction is also timed.
 */
final class MediaColorsModule extends HookModule implements HookRuntime.ReportSource {
    private static final int CACHE_SIZE = 8;
    private final WeakKeyCache<Object> cache = new WeakKeyCache<>(CACHE_SIZE);

    MediaColorsModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_MEDIA_COLORS);
    }

    @Override
    void install(ClassLoader loader) {
        String hookId = HookTargets.MEDIA_COLOR_CACHE;
        runtime.addReportSource(id, this);
        Class<?> extractor = findClass(loader, HookTargets.MEDIA_COLOR_EXTRACTOR);
        if (extractor == null) {
            runtime.missing(hookId, "class not found");
            return;
        }
        Method extract = findDeclared(extractor, HookTargets.EXTRACT_COLORS_METHOD, 1);
        if (extract == null || extract.getParameterTypes()[0] != Drawable.class || extract.getReturnType().isPrimitive()) {
            runtime.missing(hookId, HookTargets.EXTRACT_COLORS_METHOD + "(Drawable) not found");
            return;
        }
        Class<?> resultType = extract.getReturnType();
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(extract).setId(hookId).intercept(chain -> {
                Bitmap key = null;
                long version = 0;
                boolean caching = false;
                try {
                    state.hits.incrementAndGet();
                    ModuleConfig config = runtime.config();
                    if (config.mediaColorsActive() && chain.getArg(0) instanceof BitmapDrawable drawable) {
                        Bitmap bitmap = drawable.getBitmap();
                        if (bitmap != null && !bitmap.isRecycled()) {
                            key = bitmap;
                            version = bitmap.getGenerationId();
                            caching = true;
                            Object cached = cache.get(key, version);
                            if (cached != null && resultType.isInstance(cached)) {
                                state.applied.incrementAndGet();
                                if (runtime.verbose(id)) debug("cache hit for artwork " + bitmap.getWidth() + "x" + bitmap.getHeight());
                                return cached;
                            }
                        }
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    caching = false;
                }
                boolean timing = runtime.config().profiling;
                long start = timing ? System.nanoTime() : 0;
                Object result = chain.proceed();
                try {
                    if (timing) runtime.recordTiming(HookTargets.TIMING_COLOR_EXTRACT, System.nanoTime() - start);
                    if (caching && result != null) cache.put(key, version, result);
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                }
                return result;
            });
            runtime.attached(hookId, extractor.getSimpleName() + "." + extract.getName() + "(Drawable)");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.mediaColorsActive() && !next.mediaColorsActive()) cache.clear();
    }

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        bundle.putLong("cache_hits", cache.hits());
        bundle.putLong("cache_misses", cache.misses());
        bundle.putInt("cache_size", cache.size());
        return bundle;
    }

    @Override
    public void reset() {
        cache.resetCounters();
    }
}
