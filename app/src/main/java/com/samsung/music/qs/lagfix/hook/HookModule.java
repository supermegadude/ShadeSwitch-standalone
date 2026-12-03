package com.samsung.music.qs.lagfix.hook;

import android.graphics.Canvas;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/**
 * One independently switchable optimisation (or the profiling probes). Each module resolves its
 * own targets and hooks only when its whole contract resolves; a module that fails never affects
 * the others. Hooks stay installed when a module is switched off: the interceptors check the live
 * config and pass straight through, so switching back on needs no System UI restart.
 */
abstract class HookModule {
    final XposedInterface module;
    final HookRuntime runtime;
    final String id;

    HookModule(XposedInterface module, HookRuntime runtime, String id) {
        this.module = module;
        this.runtime = runtime;
        this.id = id;
    }

    /** Resolve and hook. Must not throw; record status through {@link HookRuntime}. */
    abstract void install(ClassLoader loader);

    /** Main looper. Called whenever a setting (not a nonce) changes. */
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {}

    /** Installs this module defensively and wires its config listener. */
    final void installGuarded(ClassLoader loader) {
        try {
            install(loader);
        } catch (Throwable error) {
            runtime.log(com.samsung.music.qs.lagfix.core.LogBuffer.ERROR,
                    "Module " + id + " aborted during install", error);
        }
        runtime.addConfigListener((previous, next) -> {
            try {
                onConfigChanged(previous, next);
            } catch (Throwable error) {
                runtime.log(com.samsung.music.qs.lagfix.core.LogBuffer.WARN, "Module " + id + " config update failed", error);
            }
        });
    }

    void debug(String message) {
        runtime.debug(id, message);
    }

    // ---------------------------------------------------------------- reflection helpers

    static Class<?> findClass(ClassLoader loader, List<String> candidates) {
        for (String name : candidates) {
            try {
                return Class.forName(name, false, loader);
            } catch (Throwable ignored) {
                // try next candidate
            }
        }
        return null;
    }

    /** Declared int field on {@code type} or a superclass (excluding Object). */
    static Field intField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(name);
                if (field.getType() != int.class || Modifier.isStatic(field.getModifiers())) {
                    throw new NoSuchFieldException(name + " is not an instance int");
                }
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // walk up
            }
        }
        throw new NoSuchFieldException(name);
    }

    /**
     * First of {@link HookTargets#DRAW_METHODS} taking one Canvas, declared on the class itself.
     * Superclass methods are skipped because they would also time unrelated subclasses.
     */
    static Method findDraw(Class<?> type) {
        for (String name : HookTargets.DRAW_METHODS) {
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] params = method.getParameterTypes();
                if (name.equals(method.getName()) && params.length == 1 && params[0] == Canvas.class
                        && !Modifier.isAbstract(method.getModifiers())) {
                    return method;
                }
            }
        }
        return null;
    }

    /** Non-abstract method declared on {@code type} with this name and parameter count; null if absent or ambiguous. */
    static Method findDeclared(Class<?> type, String name, int paramCount) {
        Method found = null;
        for (Method method : type.getDeclaredMethods()) {
            if (!name.equals(method.getName()) || method.getParameterCount() != paramCount
                    || Modifier.isAbstract(method.getModifiers()) || method.isBridge() || method.isSynthetic()) {
                continue;
            }
            if (found != null) return null; // overloaded: refuse to guess
            found = method;
        }
        return found;
    }

    /** Declared single-parameter method whose parameter accepts {@code argumentType}. */
    static Method findSingleArgMethod(Class<?> type, String name, Class<?> argumentType) {
        for (Method method : type.getDeclaredMethods()) {
            Class<?>[] params = method.getParameterTypes();
            if (name.equals(method.getName()) && params.length == 1 && params[0].isAssignableFrom(argumentType)
                    && !Modifier.isAbstract(method.getModifiers())) {
                return method;
            }
        }
        return null;
    }
}
