# One UI 9 APK findings

Inspected 2026-10-31. Supplied file: `SystemUI(1).apk` / `SystemUI.apk`.
Package `com.android.systemui`, version name `17`, version code `37`.
SHA-256: `81a9e975a9a88a92a94f855c1c4a69dc68dcff28b5e28adfac5adc8ebebc68b4`.

All five DEX files were enumerated with Androguard 4.1.4. Relevant methods were disassembled and decompiled with DAD. Where DAD produces ambiguous control flow/types, DEX instructions are authoritative. The proprietary APK/decompiled Samsung source is not redistributed.

## Existing patch and changes

Starting main: `68fd7d47cc6b466690874bab1057e2eb59815e75`.
It contains exactly one optimization: after constructing the legacy media renderer, set its integer stepX from 2 to 10. There are no existing blur, notification layout, panel animation or general QS patches.

| APK class | Verified contract | Result |
| --- | --- | --- |
| `com.android.systemui.media.audiovisseekbar.renderer.track.auto.MultiWaveAreaTrackRenderer` | `<init>(android.view.View, AudioVisSeekBarConfig)`; `stepX:int` | Present in classes2.dex; original hook still matches. |
| `com.android.systemui.media.colorfulwave.renderer.MultiWaveAreaTrackRenderer$WaveStyle` | `<init>(int,int,int,PorterDuff.Mode,float,float,float,float,float,float,float,int)`; `stepX:int` | The additional wave path stores sampling step per style. |
| `com.android.systemui.media.colorfulwave.renderer.MultiWaveAreaTrackRenderer` | `waveStyles:java.util.List`; `setWaveStyles(java.util.List):void`; `draw(android.graphics.Canvas):void` | draw clamps stepX to 1..8. Style updates copy mutable fields into existing instances. |

Main retains a minimum of 10 on the legacy renderer and uses a minimum of 8 on colourful styles. Values already higher are preserved. The colourful draw path clamps values to 8, so 10 would not give a larger effective step. Hook the concrete style constructor (the Kotlin default constructor delegates to it), and reapply after setWaveStyles. Nothing hooks draw, frame callbacks or a repeating timer.

This extends the upstream sampling strategy; it is not evidence that wave sampling causes all QS stutters. Which renderer is active depends on Samsung's media-player path/settings. No older Samsung APK was supplied for a full version-to-version diff.

## Panel switching contracts for the separate branch

Verified in classes3.dex:
- `SecPanelSplitHelper`: `currentState:int`, `stateOnDown:int`, `stateToChange:int`, `panelExpanded:boolean`, `draggedFraction:float`, `panelSlideEventHandler`; `onIntercept(MotionEvent)`, `handleTouch(MotionEvent)`, `slide(float,Direction,boolean)`, `slide$1(int)`, `updateState(int)`, `setDraggedFraction(float)`, `isReversed()`.
- `PanelTransitionState`: state 0 is QS, 1 is Notifications, 2 is transition, 3 is combined shade.
- `PanelSlideEventHandler` owns the pointer, initial coordinates, scaled touch slop, divider, header lookup, direction and `sliderAnimator:ValueAnimator`.
- `initiateSlide(MotionEvent)` uses `ShadeHeaderController.header.getMeasuredHeight()` as the existing vertical boundary and the divider/reversed state to restrict the second downward pull to the opposite side.
- `SecPanelSplitHelper.isReversed()` combines Samsung's reverse setting and layout direction. Closed-panel routing must remain with Samsung.
- `slide$1(int)` calls updateState and sends a completed DOWN transition to SecQSImplAnimatorManager. updateState notifies listeners, updates SplitStateRepository and visibility. Reuse this; do not substitute a private panel boolean.
- `PanelTransitionAnimator.slide(...)` publishes Compose slide fraction and view transforms. Horizontal gestures otherwise drive repeated updates through the drag/fling animator.

## Framework API

Uses `io.github.libxposed:api:102.0.0`, the latest release verified during this work. Modern no-argument XposedModule entry, onModuleLoaded/onPackageReady, interceptor chains, compileOnly dependency, META-INF metadata/scope, protective exception mode and R8 rules follow:
- https://github.com/libxposed/api
- https://libxposed.github.io/api/io/github/libxposed/api/package-summary.html
- https://github.com/LSPosed/LSPosed/wiki/Develop-Xposed-Modules-Using-Modern-Xposed-API

The installed LSPosed implementation must support API 102. Hot reload is disabled; restart SystemUI/reboot after changing branches.

## Limits

Static contract and APK/build checks do not establish device performance, battery savings, appearance or future-firmware compatibility. There is no connected S25 here. Device checks are documented separately for the gesture branch.

## Galaxy S23 Ultra check (2026-12-02)

Device: SM-S918U1 (dm3q), One UI 9.0 (`ro.build.version.oneui=90000`), Android 17 / SDK 37,
firmware `CP2A.260605.016.S918U1UEU8GZIF`, patch 2026-10-05. Framework: Vector 2.2 (3080),
libxposed API 102, on Zygisk Next / KernelSU.
System UI pulled from `/system_ext/priv-app/SystemUI/SystemUI.apk`: version `17` / code `37`,
SHA-256 `02a2f8a86cfeb644721e2e60c5e7e6b3d37d0f6f937040e19ff16ddda3003f08` (a different region
build from the APK above, same version). Read with `dexdump` from build-tools 37.0.0.

| Class (classes2.dex) | Members | Notes |
| --- | --- | --- |
| `audiovisseekbar…MultiWaveAreaTrackRenderer` extends `audiovisseekbar.renderer.BaseRenderer` | `<init>(View, AudioVisSeekBarConfig)`, `stepX:int` (written in `<init>`), `onLayout(RectF)`, `onThumbLocationChanged(float)` | No draw method. |
| `audiovisseekbar.AudioVisSeekBarProgressDrawable` | `draw(Canvas)` reads `MultiWaveAreaTrackRenderer.stepX` | This is where the legacy wave is sampled per frame. The profiler times it. |
| `colorfulwave…MultiWaveAreaTrackRenderer$WaveStyle` | `<init>(int,int,int,PorterDuff.Mode,float×7,int)` and the Kotlin `$default` `<init>(…, int, DefaultConstructorMarker)`, `stepX:int` | Both constructors are hooked. |
| `colorfulwave…MultiWaveAreaTrackRenderer` extends `colorfulwave.renderer.BaseRenderer` | `<init>(View)`, `waveStyles:List`, `setWaveStyles(List)` (writes `WaveStyle.stepX`), `onDraw(Canvas)` (reads `WaveStyle.stepX`) | Per-frame method is `onDraw`, not `draw`. |
| `colorfulwave.config.WaveTuning` | `stepX:int` | Tuning source, copied into styles. Not hooked: the style-level hooks already cover the values `onDraw` uses. |

On-device result: the module loaded in System UI and all three `stepX` hooks attached (1/1, 2/2
constructors and `setWaveStyles`). The status report round trip works. Other modules
scoped to System UI on this phone: `io.github.soclear.oneuix`, `dev.android.dynamicisland`.

### Measured on the S23 Ultra (2026-12-02, Spotify playing, screen unlocked)
In use: the colourful renderer only (legacy renderer: 0 constructions). One UI 9 builds new
`WaveStyle` objects many times a second while the player animates (~360 in 5 s), and each is
raised 2 → 8. No interceptor errors.

**Renderer draw time** (`MultiWaveAreaTrackRenderer.onDraw`, in-app profiler, 1024 frames per
state, three alternating OFF/ON rounds with QS open 8 s each):

| | mean | p50 | p95 | max |
| --- | --- | --- | --- | --- |
| Optimisation OFF (stepX 2) | 225 µs | 244 µs | 312 µs | 1395 µs |
| Optimisation ON (stepX 8) | 148 µs | 158 µs | 189 µs | 271 µs |
| Change | −34% | −35% | −39% | |

**Whole shade** (`scripts/qs-bench.sh compare 20`, System UI gfxinfo, two runs):

| Run | OFF janky | ON janky | p95 OFF → ON | p99 OFF → ON |
| --- | --- | --- | --- | --- |
| 1 | 12.62% | 12.31% | 29 → 29 ms | 42 → 42 ms |
| 2 | 12.67% | 11.87% | 30 → 28 ms | 46 → 44 ms |

The module cuts the wave's own draw cost by about a third, roughly 77 µs per frame against an
8.3 ms budget at 120 Hz. Whole-shade jank improved slightly in both runs, but by an amount
comparable to the noise. Most of the expand-animation jank comes from elsewhere. Two other
modules hooked System UI during these runs (`oneuix`, `dynamicisland`).

## Multi-factor targets (S23 Ultra build above, 2026-12-02)
Same SystemUI.apk (SHA-256 `02a2f8a8…3f08`) and the device's `/system/framework/framework.jar`,
read with `dexdump`. Every class/method below exists in that build; nothing was taken from
another source.

| Class | Member | dex | Used by |
| --- | --- | --- | --- |
| `com.android.systemui.blur.domain.interactor.SecPanelWindowBlurInteractor` | `getSemBlurInfoBuilder(int): SemBlurInfo$Builder` | classes2 | `window_blur` (scales the int radius) |
| `com.android.systemui.media.MediaShaderColorExtractor` | `extractColorsFromDrawable(Drawable): ExtractedColors` | classes2 | `media_colors` (cache) |
| `com.android.systemui.blur.SecQpBlurController` | `doBlur(float, SecPanelBlurBinding$BlurType)` | classes2 | probe |
| `com.android.systemui.qs.QSImpl` | `setQsExpansion(float,float,float,float)` | classes3 | probe; starts frame pacing |
| `com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout` | `applyCurrentState()`, `onMeasure(int,int)` | classes3 | probes |
| `com.android.systemui.shade.NotificationShadeWindowView` | `onMeasure(int,int)`; root of the shade window | classes3 | probe; window filter |
| `android.view.ViewRootImpl` (framework.jar) | `doTraversal(long)` on Android 17 (`doTraversal()` on older releases), `requestLayout()`, `getView()` | framework | shade traversal + layout-request probes |

Observed on the phone: the stock panel blur radius is 250 when the shade expands and 0 on
collapse; `ExtractedColors` is immutable (four final ints), so caching it is safe. The panel's
own `dispatchDraw` is not called per frame on One UI 9 (2 draws over 6 pull-downs); the window
traversal is, which is why frame timing uses `ViewRootImpl`.

Measurements and the third-party relayout finding (OneUIX network-speed text) are summarised in
CLAUDE.md under "Bottleneck research".
