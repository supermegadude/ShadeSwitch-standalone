package com.samsung.music.qs.lagfix.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Names and counts the code that asks the shade window for a new layout pass. A stack sample is
 * reduced to the first frame outside the framework / Xposed / this module (the "origin"), the
 * framework call it made (e.g. TextView.setText) and the next app frame for context. Pure; tested.
 */
public final class LayoutOrigins {
    private static final String[] SKIP = {
            "java.", "javax.", "jdk.", "sun.", "dalvik.", "libcore.", "kotlin.", "kotlinx.", "android.",
            "com.android.internal.", "androidx.", "io.github.libxposed.", "de.robv.", "org.lsposed.",
            "org.matrix.", "com.samsung.music.qs.lagfix."};

    private final int capacity;
    /** origin -> {hidden samples, visible samples}; insertion-ordered, bounded. */
    private final Map<String, long[]> counts = new LinkedHashMap<>();

    public LayoutOrigins(int capacity) {
        this.capacity = Math.max(1, capacity);
    }

    static boolean framework(String className) {
        if (className.indexOf('.') < 0) return true; // generated hook bridges live in the default package
        if (className.endsWith(".HookBridge")) return true; // Vector/LSPosed bridge (obfuscated package)
        for (String prefix : SKIP) if (className.startsWith(prefix)) return true;
        return false;
    }

    /**
     * "Class.method"; code outside Samsung's System UI (another Xposed module, for instance) is
     * prefixed with its package root so the Inspector can say whose code it is.
     */
    static String simple(StackTraceElement frame) {
        String name = frame.getClassName();
        int dot = name.lastIndexOf('.');
        String simple = (dot < 0 ? name : name.substring(dot + 1)) + "." + frame.getMethodName();
        if (dot < 0 || name.startsWith("com.android.systemui.") || name.startsWith("android.")
                || name.startsWith("androidx.") || name.startsWith("com.android.internal.")) {
            return simple;
        }
        String[] parts = name.split("\\.");
        StringBuilder root = new StringBuilder();
        for (int i = 0; i < Math.min(3, parts.length - 1); i++) root.append(i == 0 ? "" : ".").append(parts[i]);
        return "[" + root + "] " + simple;
    }

    /** Frames that only propagate the request (View.requestLayout overrides up the parent chain). */
    static boolean propagation(StackTraceElement frame) {
        String method = frame.getMethodName();
        return method.equals("requestLayout") || method.equals("forceLayout") || method.equals("invalidate");
    }

    /** A framework frame worth naming as the call the origin made (not Xposed, not this module). */
    static boolean nameableCallee(String className) {
        return className.startsWith("android.") || className.startsWith("androidx.")
                || className.startsWith("com.android.internal.");
    }

    /** "Origin.method via TextView.setText from Caller.method", or "framework only". */
    public static String describe(StackTraceElement[] stack) {
        if (stack == null) return "unknown";
        for (int i = 0; i < stack.length; i++) {
            if (framework(stack[i].getClassName()) || propagation(stack[i])) continue;
            StringBuilder sb = new StringBuilder(simple(stack[i]));
            // The framework call this code made, skipping the requestLayout chain and hook bridges.
            for (int j = i - 1; j >= 0; j--) {
                if (propagation(stack[j])) continue;
                if (nameableCallee(stack[j].getClassName())) {
                    sb.append(" via ").append(simple(stack[j]));
                }
                break;
            }
            for (int k = i + 1; k < stack.length; k++) {
                if (!framework(stack[k].getClassName()) && !propagation(stack[k])) {
                    sb.append(" from ").append(simple(stack[k]));
                    break;
                }
            }
            return sb.toString();
        }
        return "framework only";
    }

    /** @return true when this origin was not seen before. */
    public synchronized boolean add(String origin, boolean visible) {
        long[] count = counts.get(origin);
        boolean added = false;
        if (count == null) {
            if (counts.size() >= capacity) {
                origin = "other";
                count = counts.get(origin);
            }
            if (count == null) {
                count = new long[2];
                counts.put(origin, count);
                added = true;
            }
        }
        count[visible ? 1 : 0]++;
        return added;
    }

    /** Most frequent first: "origin · hidden N · open M". */
    public synchronized List<String> top(int limit) {
        List<Map.Entry<String, long[]>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> Long.compare(b.getValue()[0] + b.getValue()[1], a.getValue()[0] + a.getValue()[1]));
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : entries) {
            if (out.size() >= limit) break;
            out.add(entry.getKey() + " · hidden " + entry.getValue()[0] + " · open " + entry.getValue()[1]);
        }
        return out;
    }

    public synchronized void clear() {
        counts.clear();
    }
}
