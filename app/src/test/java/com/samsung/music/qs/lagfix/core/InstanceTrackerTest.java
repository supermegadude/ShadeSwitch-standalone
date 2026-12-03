package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import org.junit.Before;
import org.junit.Test;

public class InstanceTrackerTest {
    /** Mimics a Kotlin data class: equals/hashCode depend on the mutable step. */
    static final class Style {
        int stepX;
        String label = "x";

        Style(int stepX) {
            this.stepX = stepX;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Style s && s.stepX == stepX;
        }

        @Override
        public int hashCode() {
            return stepX;
        }
    }

    private Field field;

    @Before
    public void setUp() throws Exception {
        field = Style.class.getDeclaredField("stepX");
        field.setAccessible(true);
    }

    @Test
    public void appliesAndRecordsOriginal() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 16);
        Style s = new Style(2);
        int flags = tracker.apply(s, 10, true);
        assertEquals(InstanceTracker.NEW | InstanceTracker.WROTE, flags);
        assertEquals(10, s.stepX);
        assertEquals(Integer.valueOf(2), tracker.originalOf(s));
        // Re-applying is idempotent.
        assertEquals(0, tracker.apply(s, 10, true));
    }

    @Test
    public void disablingRestoresStockValues() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 16);
        Style a = new Style(2);
        Style b = new Style(12);
        tracker.apply(a, 10, true);
        tracker.apply(b, 10, true);
        assertEquals(1, tracker.reapplyAll(10, false));
        assertEquals(2, a.stepX);
        assertEquals(12, b.stepX);
        assertEquals(1, tracker.reapplyAll(10, true));
        assertEquals(10, a.stepX);
    }

    @Test
    public void changingMinimumReappliesFromOriginal() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 16);
        Style s = new Style(2);
        tracker.apply(s, 10, true);
        tracker.reapplyAll(4, true);
        assertEquals(4, s.stepX);
    }

    @Test
    public void identityNotEqualsDistinguishesInstances() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 16);
        Style a = new Style(2);
        Style b = new Style(2); // equal to a, different instance
        assertTrue((tracker.apply(a, 8, true) & InstanceTracker.NEW) != 0);
        assertTrue((tracker.apply(b, 8, true) & InstanceTracker.NEW) != 0);
        assertEquals(2, tracker.liveCount());
    }

    @Test
    public void externalOverwriteBecomesNewOriginal() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 16);
        Style s = new Style(2);
        tracker.apply(s, 8, true);
        s.stepX = 3; // Samsung copies a new style value in
        tracker.apply(s, 8, true);
        assertEquals(8, s.stepX);
        assertEquals(Integer.valueOf(3), tracker.originalOf(s));
        tracker.reapplyAll(8, false);
        assertEquals(3, s.stepX);
    }

    @Test
    public void disabledFirstSightLeavesValue() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 16);
        Style s = new Style(2);
        assertEquals(InstanceTracker.NEW, tracker.apply(s, 10, false));
        assertEquals(2, s.stepX);
    }

    @Test
    public void capacityEvictsOldest() throws Exception {
        InstanceTracker tracker = new InstanceTracker(field, 2);
        Style a = new Style(2);
        Style b = new Style(2);
        Style c = new Style(2);
        tracker.apply(a, 10, true);
        tracker.apply(b, 10, true);
        tracker.apply(c, 10, true);
        assertEquals(2, tracker.liveCount());
        assertNull(tracker.originalOf(a));
    }

    @Test
    public void rejectsNonIntField() throws Exception {
        Field label = Style.class.getDeclaredField("label");
        assertThrows(IllegalArgumentException.class, () -> new InstanceTracker(label, 4));
    }
}
