package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ShadeTimingTest {
    private static final long V = 8_333_333L; // 120 Hz
    private static final long MS = 1_000_000L;

    @Test
    public void droppedFrames() {
        assertEquals(0, ShadeTiming.droppedFrames(V, V));
        assertEquals(0, ShadeTiming.droppedFrames(V + V / 3, V)); // jitter
        assertEquals(1, ShadeTiming.droppedFrames(2 * V, V));
        assertEquals(3, ShadeTiming.droppedFrames(4 * V, V));
        assertEquals(0, ShadeTiming.droppedFrames(100, 0));
    }

    @Test
    public void countsSessionsFramesAndDrops() {
        ShadeTiming t = new ShadeTiming(V);
        long time = 1_000 * MS;
        // Session 1 (on): 10 frames, one 2-vsync gap.
        for (int i = 0; i < 10; i++) {
            t.onFrame(time, 2 * MS, true);
            time += (i == 4) ? 2 * V : V;
        }
        assertEquals(1, t.sessions[1]);
        assertEquals(1, t.coldSessions[1]); // first ever
        assertEquals(10, t.frames[1]);
        assertEquals(1, t.dropped[1]);
        assertEquals(100.0 / 11, t.droppedPercent(true), 1e-9);
        assertEquals(9, t.intervals[1].summary().window);
        assertEquals(1, t.firstDraw[1].summary().window);

        // Same-frame second draw adds draw time only.
        t.onFrame(time - V, 1 * MS, true);
        assertEquals(10, t.frames[1]);
        assertEquals(11, t.drawTimes[1].summary().window);

        // Session 2 (off) a second later: warm.
        time += 1_000 * MS;
        t.onFrame(time, 5 * MS, false);
        t.onFrame(time + V, 1 * MS, false);
        assertEquals(1, t.sessions[0]);
        assertEquals(0, t.coldSessions[0]);
        assertEquals(2, t.frames[0]);
        assertEquals(0.0, t.droppedPercent(false), 1e-9);

        // Session 3 after more than a minute: cold.
        time += ShadeTiming.COLD_GAP_NS + 10 * MS;
        t.onFrame(time, 9 * MS, false);
        assertEquals(2, t.sessions[0]);
        assertEquals(1, t.coldSessions[0]);
        assertEquals(1, t.firstDrawCold[0].summary().window);
        assertEquals(-1, new ShadeTiming(V).droppedPercent(true), 1e-9);
    }

    @Test
    public void gapAfterPauseIsNotADrop() {
        ShadeTiming t = new ShadeTiming(V);
        t.onFrame(0, 1, true);
        t.onFrame(V, 1, true);
        t.markGap();
        t.onFrame(V + 200 * MS, 1, true); // resumed within the session window
        assertEquals(1, t.sessions[1]);
        assertEquals(0, t.dropped[1]);
        assertEquals(1, t.intervals[1].summary().window);
        t.onFrame(V + 200 * MS + 3 * V, 1, true); // a real hitch afterwards still counts
        assertEquals(2, t.dropped[1]);
    }

    @Test
    public void clearResetsEverything() {
        ShadeTiming t = new ShadeTiming(0);
        assertEquals(8_333_333L, t.vsyncPeriodNs());
        t.setVsyncPeriod(16_666_666L);
        assertEquals(16_666_666L, t.vsyncPeriodNs());
        t.onFrame(10, 1, true);
        t.onFrame(10 + 16_666_666L, 1, true);
        t.clear();
        assertEquals(0, t.frames[1]);
        assertEquals(0, t.sessions[1]);
        assertEquals(0, t.intervals[1].summary().window);
        t.onFrame(10_000_000_000L, 1, true);
        assertEquals(1, t.sessions[1]);
    }
}
