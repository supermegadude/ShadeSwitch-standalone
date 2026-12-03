# Contributing

Thanks for helping. ShadeSwitch runs inside System UI, so a bad hook can break someone's phone.
These rules keep it safe.

## Reporting
- **Bugs:** use the bug report template. Include the device model, One UI version, firmware,
  your preset or settings, the Quick Health Check (**Copy**) and the exported log
  (Advanced → Logs → **Export**).
- **New One UI builds:** if the Hook Inspector shows a hook as *not on this build*, say which
  firmware it is. If you can, attach the class/method names from that build's System UI dex.
  Don't attach the APK, because it is Samsung's proprietary code.

## Building
JDK 17+, Android SDK platform 37, build-tools 37.0.0.
```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease
```
The only expected lint warning is `OldTargetApi` (targetSdk stays 36 until Android 17 behaviour
changes are checked on a device).

## Rules for code
Read [CLAUDE.md](CLAUDE.md) first. In short:
- Never throw into System UI. Resolve classes, methods and fields in try/catch, hook only after a
  target's whole contract resolves, catch inside interceptors and return `chain.proceed()`'s result.
- Only add class names you have seen in a real System UI dex. Put them in
  `core/HookTargets.java` as an extra candidate and record the source firmware in `docs/`.
- New optimisations go in their own `HookModule` with a config switch, a Hook Inspector entry
  and, where it changes behaviour, a measurement that shows it helps. Don't skip frames, layout
  passes or tile refreshes.
- No blocking IPC on System UI's main thread. Track renderer objects by identity, never in a `HashMap`.
- `core/` stays free of Android imports and gets JVM unit tests.
- Don't change the application ID or package name.

## Pull requests
- One change per PR, with a description of what you tested and on which device and firmware.
- CI must pass (tests, lint, both APK builds).
- Performance claims need numbers: in-app benchmark or `scripts/qs-bench.sh compare`, several runs.

By contributing you agree that your contribution is licensed under the Apache License 2.0.
