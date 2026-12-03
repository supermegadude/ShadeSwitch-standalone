package com.samsung.music.qs.lagfix.core;

/**
 * Turns per-vsync frame callbacks recorded while the shade moves into shade-session metrics:
 * frame intervals (Choreographer frame time), missed vsyncs, how late each frame started on the
 * UI thread, the first frame of each movement, and whether the movement was "cold" (shade unused
 * for a while). A session is one continuous movement (a pull down, or the shade closing).
 * Pure; called on the System UI main thread.
 */
public final class ShadeTiming {
    /** A new session starts when the panel hasn't drawn for this long. */
    public static final long SESSION_GAP_NS = 300_000_000L;
    /** A session is cold when the previous one ended this long ago (or there was none). */
    public static final long COLD_GAP_NS = 60_000_000_000L;

    private long vsyncNs;
    private long lastFrameNs = -1;
    private long lastSessionEndNs = -1;
    private boolean sessionCold;
    private boolean skipNextInterval;

    /** Totals per optimisation state: index 0 = off, 1 = on. */
    public final long[] frames = new long[2];
    public final long[] dropped = new long[2];
    public final long[] sessions = new long[2];
    public final long[] coldSessions = new long[2];
    public final LatencyStats[] intervals = {new LatencyStats(2048), new LatencyStats(2048)};
    public final LatencyStats[] drawTimes = {new LatencyStats(2048), new LatencyStats(2048)};
    /** Start delay of the first frame of each movement (cold-start cost lands here). */
    public final LatencyStats[] firstDraw = {new LatencyStats(256), new LatencyStats(256)};
    public final LatencyStats[] firstDrawCold = {new LatencyStats(64), new LatencyStats(64)};

    public ShadeTiming(long vsyncPeriodNs) {
        this.vsyncNs = vsyncPeriodNs > 0 ? vsyncPeriodNs : 8_333_333L;
    }

    public void setVsyncPeriod(long ns) {
        if (ns > 0) vsyncNs = ns;
    }

    public long vsyncPeriodNs() {
        return vsyncNs;
    }

    /**
     * One shade frame.
     *
     * @param frameTimeNs Choreographer frame time of the frame being drawn
     * @param drawNs      how late the UI thread started this frame (now - vsync time)
     * @param on          whether optimisations were active
     */
    public synchronized void onFrame(long frameTimeNs, long drawNs, boolean on) {
        int i = on ? 1 : 0;
        if (lastFrameNs >= 0 && frameTimeNs == lastFrameNs) {
            drawTimes[i].add(drawNs); // second draw in the same frame
            return;
        }
        boolean newSession = lastFrameNs < 0 || frameTimeNs - lastFrameNs > SESSION_GAP_NS;
        if (newSession) {
            if (lastFrameNs >= 0) lastSessionEndNs = lastFrameNs;
            sessionCold = lastSessionEndNs < 0 || frameTimeNs - lastSessionEndNs > COLD_GAP_NS;
            sessions[i]++;
            if (sessionCold) coldSessions[i]++;
            firstDraw[i].add(drawNs);
            if (sessionCold) firstDrawCold[i].add(drawNs);
        } else if (skipNextInterval) {
            // Recording paused and resumed within one movement: the gap is not a missed frame.
        } else {
            long interval = frameTimeNs - lastFrameNs;
            intervals[i].add(interval);
            dropped[i] += droppedFrames(interval, vsyncNs);
        }
        skipNextInterval = false;
        frames[i]++;
        drawTimes[i].add(drawNs);
        lastFrameNs = frameTimeNs;
    }

    /** The caller stopped recording frames for a while; don't count that gap as missed vsyncs. */
    public synchronized void markGap() {
        skipNextInterval = true;
    }

    /** Frames missed between two consecutive drawn frames. 1.5 periods tolerates timestamp jitter. */
    public static long droppedFrames(long intervalNs, long vsyncNs) {
        if (vsyncNs <= 0 || intervalNs < vsyncNs * 3 / 2) return 0;
        return Math.round((double) intervalNs / vsyncNs) - 1;
    }

    /** Dropped-frame percentage for one state; -1 without data. */
    public synchronized double droppedPercent(boolean on) {
        int i = on ? 1 : 0;
        long expected = frames[i] + dropped[i];
        return expected == 0 ? -1 : 100.0 * dropped[i] / expected;
    }

    public synchronized void clear() {
        for (int i = 0; i < 2; i++) {
            frames[i] = dropped[i] = sessions[i] = coldSessions[i] = 0;
            intervals[i].clear();
            drawTimes[i].clear();
            firstDraw[i].clear();
            firstDrawCold[i].clear();
        }
        lastFrameNs = -1;
    }
}
