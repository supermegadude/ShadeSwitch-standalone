package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class LayoutOriginsTest {
    private static StackTraceElement f(String cls, String method) {
        return new StackTraceElement(cls, method, null, -1);
    }

    @Test
    public void describesFirstAppFrameWithCalleeAndCaller() {
        StackTraceElement[] stack = {
                f("com.samsung.music.qs.lagfix.hook.ProbeModule", "lambda$hook$2"),
                f("LSPHooker_", "callback"),
                f("android.view.ViewRootImpl", "requestLayout"),
                f("android.view.View", "requestLayout"),
                f("com.android.systemui.shade.NotificationShadeWindowView", "requestLayout"),
                f("android.view.View", "requestLayout"),
                f("android.widget.TextView", "checkForRelayout"),
                f("android.widget.TextView", "setText"),
                f("com.android.systemui.media.controls.ui.SeekBarObserver", "onChanged"),
                f("androidx.lifecycle.LiveData", "considerNotify"),
                f("com.android.systemui.media.controls.ui.SeekBarViewModel", "checkIfPollingNeeded"),
                f("android.os.Handler", "dispatchMessage")};
        assertEquals("SeekBarObserver.onChanged via TextView.setText from SeekBarViewModel.checkIfPollingNeeded",
                LayoutOrigins.describe(stack));
    }

    @Test
    public void hookBridgeIsNotNamedAsCallee() {
        StackTraceElement[] stack = {
                f("com.samsung.music.qs.lagfix.hook.ProbeModule", "intercept"),
                f("android.view.ViewRootImpl", "requestLayout"),
                f("com.android.systemui.qs.SwitchableDoubleShadowTextView", "setText"),
                f("com.android.systemui.qs.QSClock", "notifyTimeChanged")};
        assertEquals("SwitchableDoubleShadowTextView.setText from QSClock.notifyTimeChanged", LayoutOrigins.describe(stack));
    }

    @Test
    public void otherModulesAreNamedByPackage() {
        StackTraceElement[] stack = {
                f("android.view.ViewRootImpl", "requestLayout"),
                f("com.android.systemui.statusbar.phone.SwitchableDoubleShadowTextView", "setText"),
                f("io.github.example.tweaks.hook.systemui.SpeedMeter", "render")};
        assertEquals("SwitchableDoubleShadowTextView.setText from [io.github.example] SpeedMeter.render",
                LayoutOrigins.describe(stack));
    }

    @Test
    public void frameworkOnlyAndNull() {
        assertEquals("framework only", LayoutOrigins.describe(new StackTraceElement[] {
                f("android.view.ViewRootImpl", "requestLayout"), f("android.os.Looper", "loop")}));
        assertEquals("unknown", LayoutOrigins.describe(null));
        assertTrue(LayoutOrigins.framework("Foo"));
        assertFalse(LayoutOrigins.framework("com.android.systemui.Foo"));
        assertFalse(LayoutOrigins.framework("com.other.module.Hook")); // third-party modules are named
    }

    @Test
    public void countsSplitByVisibilityAndSortsByTotal() {
        LayoutOrigins origins = new LayoutOrigins(2);
        assertTrue(origins.add("A", false));
        assertFalse(origins.add("A", false));
        assertTrue(origins.add("B", true));
        origins.add("B", true);
        origins.add("B", false);
        assertTrue(origins.add("C", true)); // over capacity: counted as "other"
        assertFalse(origins.add("D", true));
        List<String> top = origins.top(5);
        assertEquals("B · hidden 1 · open 2", top.get(0));
        assertTrue(top.contains("A · hidden 2 · open 0"));
        assertTrue(top.contains("other · hidden 0 · open 2"));
        assertEquals(1, origins.top(1).size());
        origins.clear();
        assertTrue(origins.top(5).isEmpty());
    }
}
