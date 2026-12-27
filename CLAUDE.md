# Glance

A typography-first Android launcher in pure Kotlin on Canvas. Read `PROGRESS.md` next; it says where work stopped.

## Hard constraints
- 100% Kotlin. No Compose, XML layouts, inflation, WebViews, native code, DI frameworks, UI or animation libraries.
- XML only where Android demands it: manifest, starting-window theme, app icon.
- No runtime dependencies beyond the Kotlin standard library. Test-only dependencies are fine.
- No ads, no analytics that leave the phone (`Diagnostics` is local only), no accessibility service, device admin or `QUERY_ALL_PACKAGES`.
- Out of scope: Glyph, Collector, icon packs, folders (one exception, asked for by the owner: sets of apps, opened from the Action Wheel, Home and search), widgets (one exception, asked for by the owner: the Digital Wellbeing widget is read, never shown), hidden apps, a replacement calendar, expense tracker or notes app.
- Olauncher is GPL-3. It is a reference for ideas only; never copy its code.

## Working rules
- Never commit, push or `git init`; the owner does that.
- Never change the owner's phone's default launcher. Use the `Resizable` or `Glance_API29` emulators; leave `Veel_Emulator` alone.
- Never submit a real transaction to Cashew in a test. Never log amounts.
- No fake data, dead buttons or unmeasured performance claims.
- After each phase: build, unit tests, lint, look at the screen on an emulator, update `PROGRESS.md`.

## Commands
- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- `./gradlew :app:assembleRelease` (R8, unsigned)
- Instrumentation: `:app:assembleDebugAndroidTest`, `adb install -r` both APKs, then `adb shell am instrument -w np.com.manjultamrakar.glance.debug.test/androidx.test.runner.AndroidJUnitRunner`. Do not use `connectedAndroidTest`; it runs on every connected device and uninstalls Glance.

## Code conventions
- Main thread owns all state. Disk and PackageManager work goes to `GlanceApplication.io`, one thread, in order.
- Paints, strings and geometry are made in `layoutContent()`; `draw*` functions allocate nothing.
- Every touchable thing is a `Target` with a spoken label and at least 48dp.
- Apps are identified by `AppKey` (component + profile serial), never by name.
- Names given to `Diagnostics` are fixed words. Never pass app names, typed text, amounts or exception messages.
- Money is never `Float` or `Double`.
- New settings go in `GlanceConfig` with a default and a round-trip test; bump `VERSION` only for incompatible changes.
