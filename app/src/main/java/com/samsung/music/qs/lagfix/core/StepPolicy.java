package com.samsung.music.qs.lagfix.core;

/** Decides the stepX value a renderer should carry. Pure; unit-tested. */
public final class StepPolicy {
    private StepPolicy() {}

    /**
     * @param original value Samsung assigned (before this module touched it)
     * @param minimum  configured minimum step
     * @param enabled  optimisation switch
     * @return {@code original} when disabled; otherwise the larger of the two. Values Samsung
     * already set higher are preserved; a non-positive minimum leaves the original untouched.
     */
    public static int target(int original, int minimum, boolean enabled) {
        if (!enabled || minimum <= 0) return original;
        return Math.max(original, minimum);
    }
}
