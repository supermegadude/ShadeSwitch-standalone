package com.samsung.music.qs.lagfix.core;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Tiny LRU keyed by object identity plus a version stamp, holding keys weakly. Used to reuse
 * album-art colour extraction for the same Bitmap (identity + generationId). Thread-safe.
 */
public final class WeakKeyCache<V> {
    private final int capacity;
    private final List<Entry<V>> entries = new ArrayList<>();
    private long hits;
    private long misses;

    private static final class Entry<V> {
        final WeakReference<Object> key;
        final long version;
        final V value;

        Entry(Object key, long version, V value) {
            this.key = new WeakReference<>(key);
            this.version = version;
            this.value = value;
        }
    }

    public WeakKeyCache(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity");
        this.capacity = capacity;
    }

    /** @return cached value for (key identity, version), or null. Counts a hit or miss. */
    public synchronized V get(Object key, long version) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry<V> e = entries.get(i);
            Object k = e.key.get();
            if (k == null) {
                entries.remove(i);
                continue;
            }
            if (k == key && e.version == version) {
                // move to most-recent
                entries.remove(i);
                entries.add(e);
                hits++;
                return e.value;
            }
        }
        misses++;
        return null;
    }

    public synchronized void put(Object key, long version, V value) {
        if (key == null || value == null) return;
        entries.removeIf(e -> e.key.get() == null || e.key.get() == key);
        if (entries.size() >= capacity) entries.remove(0);
        entries.add(new Entry<>(key, version, value));
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        entries.removeIf(e -> e.key.get() == null);
        return entries.size();
    }

    public synchronized long hits() {
        return hits;
    }

    public synchronized long misses() {
        return misses;
    }

    public synchronized void resetCounters() {
        hits = 0;
        misses = 0;
    }
}
