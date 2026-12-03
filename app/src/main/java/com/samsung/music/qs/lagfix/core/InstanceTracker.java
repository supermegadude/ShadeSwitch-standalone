package com.samsung.music.qs.lagfix.core;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Remembers Samsung's original stepX per renderer/style instance so the optimisation can be
 * switched off live and stock values restored.
 *
 * <p>Instances are matched by identity and held weakly. {@code WaveStyle} may be a Kotlin data
 * class whose hashCode depends on stepX, so a (Weak)HashMap would lose entries as soon as the
 * field changes.
 */
public final class InstanceTracker {
    public static final int NEW = 1;
    public static final int WROTE = 2;

    private final Field field;
    private final int capacity;
    private final List<Entry> entries = new ArrayList<>();

    private static final class Entry {
        final WeakReference<Object> ref;
        int original;
        int applied;

        Entry(Object target, int original) {
            this.ref = new WeakReference<>(target);
            this.original = original;
            this.applied = original;
        }
    }

    /** @param field accessible {@code int} field */
    public InstanceTracker(Field field, int capacity) {
        if (field.getType() != int.class) throw new IllegalArgumentException(field + " is not int");
        if (capacity <= 0) throw new IllegalArgumentException("capacity");
        this.field = field;
        this.capacity = capacity;
    }

    /**
     * Records {@code target} if unseen and writes the policy value.
     *
     * @return bit set of {@link #NEW} and {@link #WROTE}
     */
    public synchronized int apply(Object target, int minimum, boolean enabled) throws IllegalAccessException {
        int current = field.getInt(target);
        Entry entry = find(target);
        int flags = 0;
        if (entry == null) {
            purge();
            if (entries.size() >= capacity) entries.remove(0);
            entry = new Entry(target, current);
            entries.add(entry);
            flags |= NEW;
        } else if (current != entry.applied) {
            // Samsung assigned a new value since we last wrote (e.g. style copy). That is the new stock value.
            entry.original = current;
        }
        int value = StepPolicy.target(entry.original, minimum, enabled);
        entry.applied = value;
        if (value != current) {
            field.setInt(target, value);
            flags |= WROTE;
        }
        return flags;
    }

    /** Re-applies the policy to every live instance. @return number of fields written */
    public synchronized int reapplyAll(int minimum, boolean enabled) throws IllegalAccessException {
        int written = 0;
        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            Object target = entry.ref.get();
            if (target == null) {
                it.remove();
                continue;
            }
            int current = field.getInt(target);
            if (current != entry.applied) entry.original = current;
            int value = StepPolicy.target(entry.original, minimum, enabled);
            entry.applied = value;
            if (value != current) {
                field.setInt(target, value);
                written++;
            }
        }
        return written;
    }

    public synchronized int liveCount() {
        purge();
        return entries.size();
    }

    /** Original (stock) value recorded for {@code target}, or null if not tracked. */
    public synchronized Integer originalOf(Object target) {
        Entry entry = find(target);
        return entry == null ? null : entry.original;
    }

    private Entry find(Object target) {
        for (Entry entry : entries) {
            if (entry.ref.get() == target) return entry;
        }
        return null;
    }

    private void purge() {
        entries.removeIf(entry -> entry.ref.get() == null);
    }
}
