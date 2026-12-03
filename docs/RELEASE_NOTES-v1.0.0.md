First release of this fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch): a
libxposed API 102 module that reduces the work Samsung One UI's System UI does while Quick
Settings is open. It comes with an app to check that it is running, choose a preset, tune each
optimisation and benchmark the result on your phone.

## What's new
- **Three independent optimisations**, each switchable live with no reboot:
  - **Media wave sampling:** the media player's progress wave computes fewer points per frame
    (step 10 / 8 instead of 2).
  - **Panel blur radius:** scales Samsung's Quick Settings window blur (0–100%).
  - **Album-art colour cache:** reuses the extracted palette while the cover art is unchanged.
- **Profiling probes** that measure the shade without changing it: frame pacing while the shade
  moves, layout passes, notification stack, QS expansion, blur animation. They also show **which
  code keeps re-laying out the shade**, including other Xposed modules.
- **Basic mode:** status banner (Active / Partially active / System UI restart required / Not
  active), four presets with plain-English trade-offs, one-tap **Quick Health Check**.
- **Advanced mode:** granular controls synced with the presets (edits show *Custom*), per-module
  verbose logging, guided before/after **benchmark**, method timings, **Hook Inspector**, logs
  with copy and export.
- New adaptive launcher icon with themed-icon support.

## What makes Quick Settings lag (measured on a Galaxy S23 Ultra, One UI 9.0)
Share of System UI main-thread samples while pulling the shade with media playing:

| Factor | Share | ShadeSwitch |
| --- | --- | --- |
| Shade expansion and layout | 14.2% | measures |
| Notification stack | 13.3% | measures |
| Samsung QS (Compose) | 9.8% | measures |
| Media player card (wave 4.9%, colours 0.4%) | 5.4% | **optimises** |
| Panel blur | 0.6% CPU, plus GPU | **optimises** |
| QS tile state refresh | 0.2% | not worth changing |

- Tile refresh is a negligible cost, so tile-loading tweaks alone can't fix shade lag.
- On the test phone, **another Xposed module** (OneUIX's network-speed indicator) made System UI
  re-lay out the whole shade about 1.2 times a second, about 18 ms each time. The Hook Inspector's
  layout-request view shows this kind of problem on your own phone.

**Measured with ShadeSwitch:**

| | Stock | ShadeSwitch |
| --- | --- | --- |
| Colourful wave draw, mean / p95 | 182 / 499 µs | 104 / 178 µs |
| Blur radius (Maximum smoothness) | 250 | 125 |
| Missed vsyncs on System UI's UI thread while the shade moves | 13.9% | 10.1–11.1% |
| Whole-pipeline `gfxinfo` janky frames | 14.48% | 14.75% (within noise) |

Expect less work in System UI, not a transformed shade. Results vary by phone, firmware and the
other modules you run. Use the built-in benchmark.

## Presets
| Preset | Changes | Trade-off |
| --- | --- | --- |
| **Balanced** (default) | Wave step 10 / 8, colour cache, Samsung's blur | Wave slightly less detailed up close |
| **Maximum smoothness** | Wave 16 / 8, blur radius 50%, colour cache | Wallpaper behind the panel less blurred |
| **Battery + performance** | Wave 20 / 8, blur 25%, colour cache | Busy wallpapers show through more |
| **Stock / Off** | Everything back to Samsung's values, live | Stock performance |

Advanced controls: master switch; wave on/off with legacy step 2–32 and colourful step 1–8;
blur on/off with 0–100% in 5% steps; colour cache on/off; profiling; verbose logging per module.

## Install
1. Root with an LSPosed implementation that supports **libxposed API 102** (tested: Vector 2.2,
   KernelSU + Zygisk Next).
2. Download `ShadeSwitch-v1.0.0.apk` below and check the SHA-256.
3. Install it, enable **ShadeSwitch** in your LSPosed manager, scope **System UI**.
4. Restart System UI (reboot, or `adb shell su -c killall com.android.systemui`).
5. Open ShadeSwitch. The banner should say **Active**. Tap **Run Quick Health Check**, then play
   media and open Quick Settings once.

If you installed an upstream build signed with a different key, uninstall it first.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.0.0.apk` (174,154 bytes) |
| SHA-256 | `010377b668beb4fa25f39bb3e43b125c11997755980164a9f7b50083004501f6` |
| Package | `com.samsung.music.qs.lagfix`, version 1.0.0 (code 4) |
| Signing certificate | `CN=Android Debug` (maintainer's own key), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
| Build | Release variant: R8-minified, non-debuggable, APK signature v2 + v3 |

```sh
shasum -a 256 ShadeSwitch-v1.0.0.apk
apksigner verify --print-certs ShadeSwitch-v1.0.0.apk
```

## Compatibility
- **Verified:** Galaxy S23 Ultra (SM-S918U1), One UI 9.0, Android 17, System UI 17 (37).
- **Expected:** other One UI 9 devices with the same System UI classes.
- **Unknown:** One UI 6–8 and later builds. Hooks that don't resolve are skipped and shown as
  *not on this build* in the Hook Inspector. Nothing is forced.
- Requires libxposed API 102. The legacy Xposed API is not supported.

Problems? Export the log (Advanced → Logs → Export) and open a bug report.
