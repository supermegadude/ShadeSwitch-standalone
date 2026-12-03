package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class StatusEvaluatorTest {
    private static StatusEvaluator.HookInfo attached(long hits) {
        return new StatusEvaluator.HookInfo(Contract.STATUS_ATTACHED, hits, 0, "");
    }

    private static StatusEvaluator.Input healthy() {
        StatusEvaluator.Input in = new StatusEvaluator.Input();
        in.serviceBound = true;
        in.frameworkName = "Vector";
        in.frameworkVersion = "2.2";
        in.apiVersion = 102;
        in.scope = List.of(Contract.SYSTEMUI);
        in.runningTargetsSupported = true;
        in.systemUiTargetState = "UP_TO_DATE";
        in.systemUiTargetPid = 1234;
        in.reportPresent = true;
        in.reportPid = 1234;
        in.reportProtocol = Contract.REPORT_PROTOCOL;
        in.reportAgeMillis = 500;
        in.reportModuleVersion = 4;
        in.appModuleVersion = 4;
        in.reportConfigSource = "remote preferences";
        in.hooks.put(HookTargets.LEGACY_WAVE, attached(3));
        in.hooks.put(HookTargets.COLORFUL_STYLE, attached(12));
        in.hooks.put(HookTargets.COLORFUL_UPDATES, attached(4));
        in.hooks.put(HookTargets.BLUR_RADIUS, attached(2));
        in.hooks.put(HookTargets.MEDIA_COLOR_CACHE, attached(1));
        return in;
    }

    private static boolean has(StatusEvaluator.Verdict v, StatusEvaluator.Result result, String titlePart) {
        return v.checks.stream().anyMatch(c -> c.result == result && c.title.contains(titlePart));
    }

    @Test
    public void healthyIsActive() {
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(healthy());
        assertEquals(v.format(), StatusEvaluator.Level.ACTIVE, v.level);
        assertTrue(has(v, StatusEvaluator.Result.PASS, "Intercepting"));
        assertTrue(has(v, StatusEvaluator.Result.PASS, "Media wave sampling"));
        assertTrue(has(v, StatusEvaluator.Result.INFO, "Panel blur radius: off"));
        assertTrue(v.headline, v.headline.contains("Balanced"));
    }

    @Test
    public void notEnabledIsInactive() {
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(new StatusEvaluator.Input());
        assertEquals(StatusEvaluator.Level.INACTIVE, v.level);
        assertTrue(has(v, StatusEvaluator.Result.FAIL, "Module not active"));
        assertTrue(has(v, StatusEvaluator.Result.FAIL, "No report"));
    }

    @Test
    public void missingScopeFails() {
        StatusEvaluator.Input in = healthy();
        in.scope = List.of("com.android.settings");
        assertEquals(StatusEvaluator.Level.INACTIVE, StatusEvaluator.evaluate(in).level);
    }

    @Test
    public void staleSystemUiNeedsRestart() {
        StatusEvaluator.Input in = healthy();
        in.systemUiTargetState = "STALE";
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.RESTART_REQUIRED, v.level);
        assertTrue(has(v, StatusEvaluator.Result.WARN, "older build"));
        assertEquals("System UI restart required", v.headline);
    }

    @Test
    public void notLoadedNeedsRestart() {
        StatusEvaluator.Input in = healthy();
        in.systemUiTargetState = null;
        in.reportPresent = false;
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertTrue(has(v, StatusEvaluator.Result.FAIL, "Not loaded"));
        assertEquals(StatusEvaluator.Level.RESTART_REQUIRED, v.level);
    }

    @Test
    public void moduleVersionMismatchNeedsRestart() {
        StatusEvaluator.Input in = healthy();
        in.reportModuleVersion = 3;
        assertEquals(StatusEvaluator.Level.RESTART_REQUIRED, StatusEvaluator.evaluate(in).level);
    }

    @Test
    public void protocolMismatchNeedsRestart() {
        StatusEvaluator.Input in = healthy();
        in.reportProtocol = Contract.REPORT_PROTOCOL - 1;
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertTrue(has(v, StatusEvaluator.Result.WARN, "format"));
        assertEquals(StatusEvaluator.Level.RESTART_REQUIRED, v.level);
    }

    @Test
    public void hardFailureWinsOverRestart() {
        StatusEvaluator.Input in = healthy();
        in.systemUiTargetState = "STALE";
        in.scope = List.of("com.android.settings");
        assertEquals(StatusEvaluator.Level.INACTIVE, StatusEvaluator.evaluate(in).level);
    }

    @Test
    public void reportFromPreviousProcessWarns() {
        StatusEvaluator.Input in = healthy();
        in.reportPid = 999;
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertTrue(has(v, StatusEvaluator.Result.WARN, "stale"));
        assertEquals(StatusEvaluator.Level.PARTIAL, v.level);
    }

    @Test
    public void noTargetsOnBuildFails() {
        StatusEvaluator.Input in = healthy();
        in.hooks.clear();
        in.hooks.put(HookTargets.LEGACY_WAVE, new StatusEvaluator.HookInfo(Contract.STATUS_MISSING, 0, 0, "class not found"));
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.INACTIVE, v.level);
        assertTrue(has(v, StatusEvaluator.Result.FAIL, "No hook targets"));
    }

    @Test
    public void partialWaveTargetsStillPass() {
        StatusEvaluator.Input in = healthy();
        in.hooks.put(HookTargets.COLORFUL_STYLE, new StatusEvaluator.HookInfo(Contract.STATUS_MISSING, 0, 0, ""));
        in.hooks.put(HookTargets.COLORFUL_UPDATES, new StatusEvaluator.HookInfo(Contract.STATUS_MISSING, 0, 0, ""));
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(v.format(), StatusEvaluator.Level.ACTIVE, v.level);
        assertTrue(v.format().contains("1/3 hooks attached"));
    }

    @Test
    public void enabledModuleMissingOnBuildWarns() {
        StatusEvaluator.Input in = healthy();
        in.config = ModuleConfig.builder().blur(true).blurScale(50).build();
        in.hooks.put(HookTargets.BLUR_RADIUS, new StatusEvaluator.HookInfo(Contract.STATUS_MISSING, 0, 0, ""));
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.PARTIAL, v.level);
        assertTrue(has(v, StatusEvaluator.Result.WARN, "Panel blur radius: not available"));
    }

    @Test
    public void attachedWithoutCallsIsInfoOnly() {
        StatusEvaluator.Input in = healthy();
        in.hooks.replaceAll((id, h) -> new StatusEvaluator.HookInfo(h.status, 0, 0, ""));
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.ACTIVE, v.level);
        assertTrue(has(v, StatusEvaluator.Result.INFO, "Waiting for a media player"));
    }

    @Test
    public void interceptorErrorsAndFailedHooksWarn() {
        StatusEvaluator.Input in = healthy();
        in.hooks.put(HookTargets.COLORFUL_UPDATES, new StatusEvaluator.HookInfo(Contract.STATUS_FAILED, 0, 2, "boom"));
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.PARTIAL, v.level);
        assertTrue(has(v, StatusEvaluator.Result.WARN, "failed"));
        assertTrue(has(v, StatusEvaluator.Result.WARN, "errors"));
    }

    @Test
    public void reportWithoutServiceIsPartial() {
        StatusEvaluator.Input in = healthy();
        in.serviceBound = false;
        in.scope = null;
        assertEquals(StatusEvaluator.Level.PARTIAL, StatusEvaluator.evaluate(in).level);
    }

    @Test
    public void stockIsActiveWithInfo() {
        StatusEvaluator.Input in = healthy();
        in.config = Presets.apply(Presets.STOCK, ModuleConfig.DEFAULTS);
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.ACTIVE, v.level);
        assertTrue(has(v, StatusEvaluator.Result.INFO, "Stock"));
        assertTrue(v.headline.contains("off"));
    }

    @Test
    public void healthCheckRoundTripAndEcho() {
        StatusEvaluator.Input in = healthy();
        in.pingAttempted = true;
        in.pingRoundTripMs = 180;
        in.reportConfig = ModuleConfig.DEFAULTS.toMap();
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.ACTIVE, v.level);
        assertTrue(has(v, StatusEvaluator.Result.PASS, "Live link"));
        assertTrue(has(v, StatusEvaluator.Result.PASS, "current settings"));

        in.reportConfig = ModuleConfig.DEFAULTS.withEnabled(false).toMap();
        assertTrue(has(StatusEvaluator.evaluate(in), StatusEvaluator.Result.WARN, "differ"));

        in.pingRoundTripMs = -1;
        StatusEvaluator.Verdict timeout = StatusEvaluator.evaluate(in);
        assertTrue(has(timeout, StatusEvaluator.Result.FAIL, "Live link"));
        assertEquals(StatusEvaluator.Level.RESTART_REQUIRED, timeout.level);
    }

    @Test
    public void defaultsInSystemUiWarn() {
        StatusEvaluator.Input in = healthy();
        in.reportConfigSource = "defaults (SecurityException)";
        assertTrue(has(StatusEvaluator.evaluate(in), StatusEvaluator.Result.WARN, "can't read settings"));
    }

    @Test
    public void oldApiWarns() {
        StatusEvaluator.Input in = healthy();
        in.apiVersion = 101;
        StatusEvaluator.Verdict v = StatusEvaluator.evaluate(in);
        assertEquals(StatusEvaluator.Level.PARTIAL, v.level);
        assertFalse(v.format().contains("restart"));
    }

    @Test
    public void ageFormatting() {
        assertEquals("", StatusEvaluator.age(-1));
        assertEquals("just now", StatusEvaluator.age(500));
        assertEquals("30 s ago", StatusEvaluator.age(30_000));
        assertEquals("5 min ago", StatusEvaluator.age(300_000));
        assertEquals("3 h ago", StatusEvaluator.age(3 * 3_600_000L));
    }
}
