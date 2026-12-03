package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

/** BlurPolicy and WeakKeyCache. */
public class PoliciesTest {
    @Test
    public void blurScaling() {
        assertEquals(120, BlurPolicy.scale(120, 50, false));
        assertEquals(60, BlurPolicy.scale(120, 50, true));
        assertEquals(30, BlurPolicy.scale(120, 25, true));
        assertEquals(0, BlurPolicy.scale(120, 0, true));
        assertEquals(120, BlurPolicy.scale(120, 100, true));
        assertEquals(120, BlurPolicy.scale(120, 150, true)); // clamped
        assertEquals(0, BlurPolicy.scale(0, 50, true));      // blocked blur stays blocked
        assertEquals(-1, BlurPolicy.scale(-1, 50, true));
        assertEquals(2, BlurPolicy.scale(3, 50, true));      // rounds half up
    }

    @Test
    public void cacheHitsByIdentityAndVersion() {
        WeakKeyCache<String> cache = new WeakKeyCache<>(2);
        Object a = new Object();
        Object b = new Object();
        cache.put(a, 1, "A1");
        assertEquals("A1", cache.get(a, 1));
        assertNull(cache.get(a, 2)); // pixels changed
        assertNull(cache.get(b, 1)); // different object
        assertEquals(1, cache.hits());
        assertEquals(2, cache.misses());
        cache.put(a, 2, "A2");       // replaces the old version
        assertEquals(1, cache.size());
        assertEquals("A2", cache.get(a, 2));
    }

    @Test
    public void cacheEvictsLeastRecentlyUsed() {
        WeakKeyCache<String> cache = new WeakKeyCache<>(2);
        Object a = new Object();
        Object b = new Object();
        Object c = new Object();
        cache.put(a, 0, "a");
        cache.put(b, 0, "b");
        assertSame("a", cache.get(a, 0)); // a is now most recent
        cache.put(c, 0, "c");             // evicts b
        assertNull(cache.get(b, 0));
        assertEquals("a", cache.get(a, 0));
        assertEquals("c", cache.get(c, 0));
        cache.resetCounters();
        assertEquals(0, cache.hits());
        cache.clear();
        assertEquals(0, cache.size());
    }

    @Test
    public void cacheIgnoresNullsAndRejectsBadCapacity() {
        WeakKeyCache<String> cache = new WeakKeyCache<>(1);
        cache.put(null, 0, "x");
        cache.put(new Object(), 0, null);
        assertEquals(0, cache.size());
        assertThrows(IllegalArgumentException.class, () -> new WeakKeyCache<String>(0));
    }
}
