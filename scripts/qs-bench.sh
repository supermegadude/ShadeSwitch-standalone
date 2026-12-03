#!/usr/bin/env bash
# ShadeSwitch CLI diagnostics and Quick Settings frame-time benchmark over adb.
#
#   scripts/qs-bench.sh status                 # module verdict, hooks, device (from the app)
#   scripts/qs-bench.sh logs                   # System UI-side module log
#   scripts/qs-bench.sh ping                   # app -> System UI -> app round trip
#   scripts/qs-bench.sh preset smooth          # stock | balanced | smooth | battery
#   scripts/qs-bench.sh set blur_scale=50      # live config: enabled, opt_media_wave, legacy_step,
#                                              #   colorful_step, opt_window_blur, blur_scale,
#                                              #   opt_media_colors, verbose_logging,
#                                              #   verbose_modules (CSV), profiling
#   scripts/qs-bench.sh reset                  # reset System UI-side counters and timings
#   scripts/qs-bench.sh bench [cycles]         # expand/collapse QS N times, report SystemUI frame stats
#   scripts/qs-bench.sh compare [cycles]       # bench with optimisation OFF, then ON, side by side
#
# For a meaningful compare, start media playback first so the media player (and its wave
# renderer) is visible in Quick Settings. Keep the screen on and unlocked.
# Env: ADB (default adb), ANDROID_SERIAL to pick a device, SETTLE (seconds between steps, default 0.6).
set -euo pipefail

ADB="${ADB:-adb}"
SETTLE="${SETTLE:-0.6}"
URI="content://com.samsung.music.qs.lagfix.status"
SYSUI="com.android.systemui"

die() { echo "error: $*" >&2; exit 1; }

need_device() {
  command -v "$ADB" >/dev/null || die "adb not found"
  [[ "$("$ADB" get-state 2>/dev/null || true)" == "device" ]] || die "no device (check 'adb devices')"
}

# `content call` prints: Result: Bundle[{key=value, ...}]. status/logs return a single text= key.
call() {
  local method="$1"; shift
  "$ADB" shell content call --uri "$URI" --method "$method" "$@" \
    | sed -e 's/^Result: Bundle\[{//' -e 's/}\]$//' -e 's/^text=//' -e 's/\\n/\n/g'
}

shade_cycle() {
  "$ADB" shell cmd statusbar expand-settings >/dev/null
  sleep "$SETTLE"
  "$ADB" shell cmd statusbar collapse >/dev/null
  sleep "$SETTLE"
}

# Prints "frames janky p50 p90 p95 p99" for SystemUI since the last reset.
gfx_summary() {
  "$ADB" shell dumpsys gfxinfo "$SYSUI" | awk '
    /Total frames rendered:/ && !f { frames=$4; f=1 }
    /Janky frames:/ && !j { janky=$3 " " $4; j=1 }
    /^50th percentile:/ && !a { p50=$3; a=1 }
    /^90th percentile:/ && !b { p90=$3; b=1 }
    /^95th percentile:/ && !c { p95=$3; c=1 }
    /^99th percentile:/ && !d { p99=$3; d=1 }
    END { printf "frames=%s janky=%s p50=%s p90=%s p95=%s p99=%s\n", frames, janky, p50, p90, p95, p99 }'
}

bench() {
  local cycles="${1:-15}"
  "$ADB" shell cmd statusbar collapse >/dev/null
  sleep 1
  "$ADB" shell dumpsys gfxinfo "$SYSUI" reset >/dev/null
  for ((i = 1; i <= cycles; i++)); do shade_cycle; done
  gfx_summary
}

set_config() {
  local out
  out="$(call set --arg "$1")"
  [[ "$out" == *"delivered=true"* ]] || die "config not delivered to System UI ($out). Is the module enabled in LSPosed?"
}

need_device
case "${1:-status}" in
  status) call status ;;
  logs) call logs ;;
  ping) call ping ;;
  set) [[ $# -ge 2 ]] || die "usage: $0 set key=value"; call set --arg "$2" ;;
  preset) [[ $# -ge 2 ]] || die "usage: $0 preset stock|balanced|smooth|battery"; call preset --arg "$2" ;;
  reset) call reset ;;
  bench) bench "${2:-15}" ;;
  compare)
    cycles="${2:-15}"
    echo "Model: $("$ADB" shell getprop ro.product.model)  One UI: $("$ADB" shell getprop ro.build.version.oneui)"
    set_config enabled=false; sleep 1
    echo "OFF  $(bench "$cycles")"
    set_config enabled=true; sleep 1
    echo "ON   $(bench "$cycles")"
    echo "(Lower janky% and percentiles are better. Repeat 3+ times; thermal state and media content add noise.)"
    ;;
  *) die "unknown command $1 (status|logs|ping|preset|set|reset|bench|compare)" ;;
esac
