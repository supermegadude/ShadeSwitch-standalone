package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class PresetsTest {
    @Test
    public void defaultsAreBalanced() {
        assertEquals(Presets.BALANCED, Presets.match(ModuleConfig.DEFAULTS));
    }

    @Test
    public void everyPresetRoundTrips() {
        for (Presets.Preset p : Presets.ALL) {
            ModuleConfig applied = Presets.apply(p.id, ModuleConfig.DEFAULTS);
            assertEquals(p.id, Presets.match(applied));
            assertFalse(p.changes.isEmpty());
            assertFalse(p.tradeoffs.isEmpty());
            assertNotNull(Presets.byId(p.id));
        }
    }

    @Test
    public void presetsAreDistinct() {
        Set<ModuleConfig> seen = new HashSet<>();
        for (Presets.Preset p : Presets.ALL) assertTrue(p.id, seen.add(Presets.apply(p.id, ModuleConfig.DEFAULTS)));
    }

    @Test
    public void advancedEditBecomesCustom() {
        ModuleConfig balanced = Presets.apply(Presets.BALANCED, ModuleConfig.DEFAULTS);
        assertEquals(Presets.CUSTOM, Presets.match(balanced.toBuilder().legacyStep(12).build()));
        assertEquals(Presets.CUSTOM, Presets.match(balanced.toBuilder().mediaColors(false).build()));
        assertEquals("Custom", Presets.title(Presets.CUSTOM));
    }

    @Test
    public void presetsKeepDiagnosticsSettings() {
        ModuleConfig base = ModuleConfig.builder().verbose(true).profiling(true).verboseModules(Set.of("probes")).build();
        ModuleConfig smooth = Presets.apply(Presets.SMOOTH, base);
        assertTrue(smooth.verbose);
        assertTrue(smooth.profiling);
        assertEquals(Set.of("probes"), smooth.verboseModules);
        assertEquals(Presets.SMOOTH, Presets.match(smooth));
    }

    @Test
    public void stockSwitchesEverythingOffButKeepsModuleValues() {
        ModuleConfig custom = ModuleConfig.builder().legacyStep(14).build();
        ModuleConfig stock = Presets.apply(Presets.STOCK, custom);
        assertFalse(stock.enabled);
        assertFalse(stock.mediaWaveActive());
        assertEquals(14, stock.legacyStep);
        assertEquals(Presets.STOCK, Presets.match(stock));
    }

    @Test
    public void smoothAndBatteryReduceBlur() {
        assertTrue(Presets.apply(Presets.SMOOTH, ModuleConfig.DEFAULTS).blurActive());
        ModuleConfig battery = Presets.apply(Presets.BATTERY, ModuleConfig.DEFAULTS);
        assertTrue(battery.blurActive());
        assertTrue(battery.blurScale < Presets.apply(Presets.SMOOTH, ModuleConfig.DEFAULTS).blurScale);
        assertFalse(Presets.apply(Presets.BALANCED, ModuleConfig.DEFAULTS).blurActive());
    }

    @Test
    public void unknownPresetThrows() {
        assertThrows(IllegalArgumentException.class, () -> Presets.apply("nope", ModuleConfig.DEFAULTS));
    }
}
