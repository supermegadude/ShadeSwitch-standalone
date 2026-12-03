package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import org.junit.Test;

public class HookTargetsTest {
    @Test
    public void idsAreUniqueAndLabelled() {
        assertEquals(HookTargets.ALL.size(), new HashSet<>(HookTargets.ALL).size());
        for (String id : HookTargets.ALL) assertNotEquals(id, HookTargets.label(id));
        assertTrue(HookTargets.ALL.containsAll(HookTargets.WAVE_HOOKS));
        assertTrue(HookTargets.ALL.containsAll(HookTargets.OPTIMIZATION_HOOKS));
        for (String id : HookTargets.ALL) assertFalse(id, HookTargets.target(id).isEmpty());
    }

    @Test
    public void everyHookBelongsToAModule() {
        for (String id : HookTargets.WAVE_HOOKS) assertEquals(HookTargets.MOD_MEDIA_WAVE, HookTargets.moduleOf(id));
        assertEquals(HookTargets.MOD_BLUR, HookTargets.moduleOf(HookTargets.BLUR_RADIUS));
        assertEquals(HookTargets.MOD_MEDIA_COLORS, HookTargets.moduleOf(HookTargets.MEDIA_COLOR_CACHE));
        assertEquals(HookTargets.MOD_PROBES, HookTargets.moduleOf(HookTargets.PROBE_SHADE_FRAMES));
        assertEquals(HookTargets.MOD_CORE, HookTargets.moduleOf(HookTargets.CONTEXT_CAPTURE));
        for (String module : HookTargets.LOGGABLE_MODULES) assertNotEquals(module, HookTargets.moduleLabel(module));
    }

    @Test
    public void candidatesAreSystemUiClasses() {
        for (List<String> list : List.of(HookTargets.LEGACY_RENDERER, HookTargets.COLORFUL_RENDERER,
                HookTargets.COLORFUL_WAVE_STYLE, HookTargets.LEGACY_DRAW_OWNER, HookTargets.BLUR_INTERACTOR,
                HookTargets.MEDIA_COLOR_EXTRACTOR, HookTargets.SHADE_WINDOW_VIEW)) {
            assertFalse(list.isEmpty());
            for (String name : list) assertTrue(name, name.startsWith("com.android.systemui."));
        }
        for (HookTargets.Probe probe : HookTargets.METHOD_PROBES) {
            assertTrue(probe.id, HookTargets.ALL.contains(probe.id));
            for (String name : probe.classes) assertTrue(name, name.startsWith("com.android.systemui."));
        }
    }
}
