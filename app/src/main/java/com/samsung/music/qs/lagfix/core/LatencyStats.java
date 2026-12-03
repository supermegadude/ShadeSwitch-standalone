package com.samsung.music.qs.lagfix.core;

import java.util.Arrays;

/** Fixed-size ring buffer of durations (nanoseconds) with percentile summary. Thread-safe. */
public final class LatencyStats {
    private final long[] samples;
    private int next;
    private int size;
    private long total; // samples ever recorded, including overwritten ones

    public LatencyStats(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity");
        samples = new long[capacity];
    }

    public synchronized void add(long nanos) {
        if (nanos < 0) return;
        samples[next] = nanos;
        next = (next + 1) % samples.length;
        if (size < samples.length) size++;
        total++;
    }

    public synchronized void clear() {
        next = 0;
        size = 0;
        total = 0;
    }

    public synchronized long total() {
        return total;
    }

    public synchronized Summary summary() {
        long[] copy = Arrays.copyOf(samples, size);
        return Summary.of(copy, total);
    }

    /** Microsecond summary of the retained window. */
    public static final class Summary {
        public final long total;
        public final int window;
        public final double meanUs;
        public final double p50Us;
        public final double p95Us;
        public final double maxUs;

        Summary(long total, int window, double meanUs, double p50Us, double p95Us, double maxUs) {
            this.total = total;
            this.window = window;
            this.meanUs = meanUs;
            this.p50Us = p50Us;
            this.p95Us = p95Us;
            this.maxUs = maxUs;
        }

        static Summary of(long[] nanos, long total) {
            if (nanos.length == 0) return new Summary(total, 0, 0, 0, 0, 0);
            Arrays.sort(nanos);
            double sum = 0;
            for (long n : nanos) sum += n;
            return new Summary(total, nanos.length, sum / nanos.length / 1000.0,
                    percentile(nanos, 50) / 1000.0, percentile(nanos, 95) / 1000.0,
                    nanos[nanos.length - 1] / 1000.0);
        }

        /** Nearest-rank percentile on a sorted array. */
        static long percentile(long[] sorted, int p) {
            int rank = (int) Math.ceil(p / 100.0 * sorted.length);
            return sorted[Math.max(0, Math.min(sorted.length - 1, rank - 1))];
        }

        public boolean isEmpty() {
            return window == 0;
        }

        public String format() {
            if (isEmpty()) return "no samples";
            return String.format(java.util.Locale.US, "n=%d mean=%.1fµs p50=%.1fµs p95=%.1fµs max=%.1fµs",
                    window, meanUs, p50Us, p95Us, maxUs);
        }
    }
}
