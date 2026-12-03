package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DeviceInfoTest {
    @Test
    public void oneUiPropertyFormatting() {
        assertEquals("5.1", OneUiVersion.fromProperty("50100"));
        assertEquals("6.1", OneUiVersion.fromProperty("60100"));
        assertEquals("7.0", OneUiVersion.fromProperty("70000"));
        assertEquals("8.0", OneUiVersion.fromProperty(" 80000 "));
        assertEquals("8.5", OneUiVersion.fromProperty("80500"));
        assertEquals(8, OneUiVersion.major("80500"));
    }

    @Test
    public void oneUiRejectsGarbage() {
        assertNull(OneUiVersion.fromProperty(null));
        assertNull(OneUiVersion.fromProperty(""));
        assertNull(OneUiVersion.fromProperty("abc"));
        assertNull(OneUiVersion.fromProperty("999"));
        assertEquals(-1, OneUiVersion.major("x"));
    }

    @Test
    public void s23UltraRegionalVariants() {
        for (String model : new String[] {"SM-S918B", "SM-S918U", "SM-S918U1", "SM-S918N", "SM-S9180", "sm-s918w"}) {
            assertTrue(model, DeviceNames.isGalaxyS23Ultra(model));
        }
        assertFalse(DeviceNames.isGalaxyS23Ultra("SM-S928B"));
        assertEquals("Galaxy S24 Ultra", DeviceNames.marketingName("SM-S928B"));
        assertNull(DeviceNames.marketingName("Pixel 9"));
        assertNull(DeviceNames.marketingName(null));
    }

    @Test
    public void samsungManufacturer() {
        assertTrue(DeviceNames.isSamsung("samsung"));
        assertTrue(DeviceNames.isSamsung("Samsung "));
        assertFalse(DeviceNames.isSamsung("Google"));
        assertFalse(DeviceNames.isSamsung(null));
    }
}
