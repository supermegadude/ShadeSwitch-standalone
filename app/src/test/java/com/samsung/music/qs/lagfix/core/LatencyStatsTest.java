package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LatencyStatsTest {
    @Test
    public void emptySummary() {
        LatencyStats.Summary s = new LatencyStats(8).summary();
        assertTrue(s.isEmpty());
        assertEquals("no samples", s.format());
    }

    @Test
    public void percentilesNearestRank() {
        LatencyStats stats = new LatencyStats(100);
        for (int i = 1; i <= 100; i++) stats.add(i * 1000L); // 1..100 µs
        LatencyStats.Summary s = stats.summary();
        assertEquals(100, s.window);
        assertEquals(50.5, s.meanUs, 1e-9);
        assertEquals(50.0, s.p50Us, 1e-9);
        assertEquals(95.0, s.p95Us, 1e-9);
        assertEquals(100.0, s.maxUs, 1e-9);
    }

    @Test
    public void ringBufferKeepsNewestWindowButCountsTotal() {
        LatencyStats stats = new LatencyStats(3);
        for (long n : new long[] {1000, 2000, 3000, 4000, 5000}) stats.add(n);
        LatencyStats.Summary s = stats.summary();
        assertEquals(3, s.window);
        assertEquals(5, s.total);
        assertEquals(4.0, s.meanUs, 1e-9);
        assertEquals(5.0, s.maxUs, 1e-9);
    }

    @Test
    public void ignoresNegativeAndClears() {
        LatencyStats stats = new LatencyStats(4);
        stats.add(-1);
        assertEquals(0, stats.total());
        stats.add(10);
        stats.clear();
        assertTrue(stats.summary().isEmpty());
        assertEquals(0, stats.total());
    }
}
