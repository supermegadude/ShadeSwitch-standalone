# CLAUDE.md — ShadeSwitch / One UI QS Lag Fix

LSPosed module (modern **libxposed API 102**) that reduces Quick Settings lag on Samsung
One UI. It is built from independent hook modules, each switchable live from the companion
app: media-wave sampling, panel blur radius and album-art colour caching, plus profiling
probes that only measure. The app has Basic (presets) and Advanced (per-module controls,
Hook Inspector, benchmark, logs) modes.

Only `com.android.systemui` is hooked (`META-INF/xposed/scope.list`, `staticScope=true`).

## Bottleneck research (S23 Ultra, One UI 9.0, SystemUI 17, 2026-12-02)
Method: simpleperf/stack samples of System UI's main thread while pulling the shade
repeatedly with media playing, dexdump of the device's SystemUI.apk and framework.jar,
then on-device A/B with the module's own probes. Shares below are of System UI main-thread
samples (inclusive, so they overlap).

| Factor | Share | Classes / methods (verified in the device dex) | What ShadeSwitch does | Fallback |
| --- | --- | --- | --- | --- |
| Shade expansion / panel layout | 14.2% | `shade.NotificationShadeWindowView.onMeasure`, `android.view.ViewRootImpl.doTraversal(long)` (Android 17; `doTraversal()` before) | **Measures only** (probes). Skipping measure/layout passes leaves half-drawn panels. | Probe missing → not shown |
| Notification stack | 13.3% | `statusbar.notification.stack.NotificationStackScrollLayout.applyCurrentState()`, `onMeasure(int,int)` | Measures only | — |
| Kotlin flows / coroutines | 10.0% | many | Nothing (no safe single target) | — |
| Samsung QS Compose | 9.8% | `com.android.systemui.qs.QSImpl.setQsExpansion(float,float,float,float)` | Measures only; also starts the frame-pacing probe | — |
| Media card (all) | 5.4% | wave renderers 4.9%, colour extraction 0.4% | **media_wave** and **media_colors** modules | Class/field missing → hook not attached, stock behaviour |
| Status bar icons | 5.4% | (third-party: see below) | Measures who requests layout | — |
| Binder on main thread | 2.8% | various | Nothing | — |
| Blur | 0.6% CPU (GPU cost not in this number) | `blur.domain.interactor.SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` → `SemBlurInfo.Builder.setRadius`; animation `blur.SecQpBlurController.doBlur(float, SecPanelBlurBinding$BlurType)` | **window_blur** scales the radius (stock 250 on this phone) | Radius 0 (blur blocked) is left alone; method missing → not attached |
| QS tile state / binder refresh | 0.2% | `QSTileImpl.refreshState` / `handleUpdateState` | Nothing. A debounce would only make tiles show stale state. | — |
| Resource inflation (cold start) | 0.3% | — | Nothing | — |

**Biggest single finding:** hidden shade relayouts. With the shade *closed*, System UI
re-laid out the whole NotificationShadeWindowView about 1.2 times a second (~18 ms each,
16–23 ms of main-thread time per second). The layout-request probe traced them to the
third-party **OneUIX** module (`io.github.soclear.oneuix`): its `NetWorkSpeed.render` calls
`SwitchableDoubleShadowTextView.setText` on every network-speed tick, and the text change
propagates `requestLayout` up to the shade root. That is outside this module's scope; the app
reports it in the Hook Inspector (origins are prefixed with `[package root]` for non-Samsung code).
Other modules seen hooking System UI on this phone: Dynamic Island (~15% self CPU in one trace),
Dress Room Advanced (hooks View drawing).

**Measured results on the S23 Ultra** (Spotify playing):
- Colourful wave `onDraw`: mean −34…−43%, p95 −39…−64% (stepX 2 → 8).
- Blur: radius 250 → 125 under the Smooth preset, confirmed through the hook's report.
- UI-thread frame pacing while the shade moves (Choreographer, alternating Stock/Smooth blocks,
  16 pulls each): missed vsyncs 13.9% → 10.1–11.1%, frame interval p95 18.9 → 16.7 ms.
- Whole-pipeline gfxinfo (`scripts/qs-bench.sh compare 15`, profiling off): 14.48% stock vs 14.75%
  on, janky. **No measurable overall difference.** GPU/RenderThread and other modules dominate.
Claim reduced work, not "fixes lag". Gains must be measured per device.

## Hook modules
| Module id (`HookTargets.MOD_*`) | Config keys | Hook(s) | Effect |
| --- | --- | --- | --- |
| `media_wave` | `opt_media_wave`, `legacy_step` (2–32, default 10), `colorful_step` (1–8, default 8) | legacy `MultiWaveAreaTrackRenderer` constructors; colourful `MultiWaveAreaTrackRenderer$WaveStyle` constructors; colourful `setWaveStyles(List)` | `stepX` raised to ≥ step; switching off restores originals on live instances |
| `window_blur` | `opt_window_blur`, `blur_scale` (0–100 %) | `SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` | radius × scale; applies from the next panel expansion |
| `media_colors` | `opt_media_colors` | `MediaShaderColorExtractor.extractColorsFromDrawable(Drawable)` | returns cached immutable `ExtractedColors` while the artwork bitmap (identity + generationId) is unchanged |
| `probes` | `profiling` | `ViewRootImpl.doTraversal` / `requestLayout` (shade window only), NSSL `applyCurrentState` / `onMeasure`, shade window `onMeasure`, `SecQpBlurController.doBlur`, `QSImpl.setQsExpansion`, wave draw methods | timing, frame pacing, layout-request origins. Hooked only while profiling is on, unhooked after |
| `core` | `enabled`, `verbose_logging`, `verbose_modules` (CSV) | `Instrumentation.callApplicationOnCreate` (context capture) | master switch, logging |

Presets (`core/Presets`): **Stock** (enabled=false), **Balanced** (wave 10/8, blur stock,
colour cache on; the default), **Smooth** (legacy 16, blur 50%), **Battery saver**
(legacy 20, blur 25%). `Presets.match` maps any config to a preset or **Custom**; diagnostics keys
(verbose, profiling) never affect the match.

## Layout
```
app/src/main/java/com/samsung/music/qs/lagfix/
  SamsungMusicWavesHook.java   libxposed entry (META-INF/xposed/java_init.list); keep name
  core/      pure Java, no Android imports, unit-tested: ModuleConfig, Presets, StepPolicy,
             BlurPolicy, WeakKeyCache, InstanceTracker, LatencyStats, ShadeTiming, LayoutOrigins,
             LogBuffer, OneUiVersion, DeviceNames, HookTargets, StatusEvaluator, Contract
  hook/      runs inside SystemUI: HookRuntime (config, state, logs, reporter), HookModule (base:
             guarded install, defensive lookups), Modules (install order), ContextCapture,
             MediaWaveModule, BlurModule, MediaColorsModule, ProbeModule
  app/       companion app: ModuleApp (XposedService binding), ConfigStore, StatusProvider,
             StatusStore, Diagnostics, RootShell (optional System UI restart), Ui, MainActivity
app/src/main/res/drawable/ic_launcher_{background,foreground,monochrome}.xml   adaptive vector icon
app/src/test/java/...          JUnit 4 tests for core/
scripts/qs-bench.sh            adb CLI: status, presets, config, gfxinfo A/B benchmark
scripts/verify-apks.py         APK packaging checks used by CI
```

## IPC
- **App → SystemUI (config):** libxposed remote preferences, group `Contract.PREFS_GROUP`.
  The app writes through `io.github.libxposed:service`. SystemUI reads them read-only via
  `XposedInterface.getRemotePreferences` and listens for changes; `HookRuntime` notifies each
  module's `onConfigChanged(previous, next)`. `ping_nonce` / `reset_nonce` are commands
  ("report now", "reset counters"), not settings.
- **SystemUI → App (status):** `ContentResolver.call(content://<appId>.status, "report", bundle)`
  from the `ShadeSwitch-report` HandlerThread. `Contract.REPORT_PROTOCOL` = 2 (full config,
  per-hook module, timings, shade pacing, module extras). `StatusProvider` accepts `report` only
  from the `com.android.systemui` UID. `status` / `logs` / `ping` / `set` / `preset` / `reset` are
  allowed for shell (adb), root and the app itself.
- **Framework facts** (enabled, scope, SystemUI loaded/stale): `XposedService.getScope()` /
  `getRunningTargets()`. A stale target or a version mismatch → banner "System UI restart required".

## Conventions / rules
- Hook code must never throw into SystemUI: resolve everything in try/catch, hook only after the
  whole contract for a target resolves, catch inside interceptors. `module.prop` keeps
  `exceptionMode=protective` as a backstop.
- Interceptors return `chain.proceed()`'s result. The one deliberate exception is the colour cache,
  which returns a cached immutable result instead of calling Samsung's extractor.
- `HookModule.findDeclared` refuses ambiguous overloads: a new One UI that adds an overload shows
  as "not on this build" rather than hooking the wrong method.
- No blocking IPC on SystemUI's main thread. Field writes to renderer objects happen on the main looper.
- Track instances by **identity** (`InstanceTracker`, `WeakKeyCache`). `WaveStyle` may be a Kotlin
  data class whose `hashCode` changes with `stepX`: never put renderer/style objects in a `HashMap`.
- Don't add class names you haven't seen in a real SystemUI dex. New One UI builds get new
  candidates in `core/HookTargets.java`, plus a line in docs/ about which APK they came from.
- Don't add hooks that skip frames, layout passes or tile refreshes: measured gain was negligible
  and the failure mode is a stuck or stale panel.
- `core/` stays free of Android imports so `./gradlew :app:testDebugUnitTest` runs on the JVM.
- The xposed API dependency is `compileOnly` (never bundle it). The service library is `implementation`.
- Same applicationId for every branch/variant. Don't rename the package.

## Build / test
JDK 17+ (CI uses 21), SDK platform 37 + build-tools 37.0.0. AGP 9.5.3, Gradle 9.9.3 (checksum-pinned).
```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease
python3 scripts/verify-apks.py <debug.apk> <release.apk>   # needs ANDROID_HOME and JAVA_HOME (apkanalyzer)
```
targetSdk stays 36 on purpose (lint `OldTargetApi` is expected) until Android 17 behaviour
changes have been checked on a device.
Locally on this Mac: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`.

## Not verified here
Class contracts were verified against One UI 9 SystemUI 17 only (two region builds, see
docs/ONEUI9-ANALYSIS.md). On other builds, the in-app Hook Inspector reports per target whether
the class, method and hook resolved.
