package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StepPolicyTest {
    @Test
    public void raisesStockStepToMinimum() {
        assertEquals(10, StepPolicy.target(2, 10, true));
        assertEquals(8, StepPolicy.target(2, 8, true));
    }

    @Test
    public void preservesHigherOriginal() {
        assertEquals(12, StepPolicy.target(12, 10, true));
    }

    @Test
    public void disabledRestoresOriginal() {
        assertEquals(2, StepPolicy.target(2, 10, false));
        assertEquals(12, StepPolicy.target(12, 10, false));
    }

    @Test
    public void nonPositiveMinimumIsNoOp() {
        assertEquals(2, StepPolicy.target(2, 0, true));
        assertEquals(2, StepPolicy.target(2, -3, true));
    }
}
