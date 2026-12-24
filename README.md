# Glance

A typography-first Android launcher, written in Kotlin and drawn entirely on Canvas. It has no runtime dependencies beyond the Kotlin standard library.

**Status:** version 0.2.0. All planned features are built and tested on emulators (API 29 and 37), but not yet on a real phone. See [PROGRESS.md](PROGRESS.md).

## What it does

- **Home:** a clock, the date and up to 10 favourite apps as plain text.
- **App drawer:** an alphabetical list with fuzzy search.
- **Dashboard:** today's and tomorrow's events, pinned notes, screen time and battery. Weather and GitHub are optional.
- **Pocket:** enter an expense and hand it to [Cashew](https://cashewapp.web.app).
- **Action Wheel:** hold, drag and release to reach actions, apps and shortcuts.

Glance doesn't replace your calendar, expense tracker or notes app. It reads from them or hands off to them.

## Gestures

These are the defaults on Home. Some can be changed in settings.

| Gesture | Opens |
| --- | --- |
| Swipe up | App drawer |
| Swipe down | Search |
| Swipe right | Dashboard |
| Swipe left | Pocket |
| Hold empty space | Action Wheel |
| Double tap empty space | Search |
| Pinch in | Customize |

Everything can also be reached with TalkBack or a keyboard.

## Privacy

- No ads and no analytics. Diagnostics stay on the phone unless you save or share a report.
- The network is used only by Weather (Open-Meteo) and GitHub, both off by default.
- Calendar access is read-only and requested only when you turn events on. Screen time needs usage access, which you grant in system settings.
- No accessibility service, device admin or `QUERY_ALL_PACKAGES`.

## Build

You need the Android SDK with API 37. Glance runs on Android 10 (API 29) and later.

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If more than one device is connected, choose one with `adb -s <serial>`. To use Glance as your launcher, select it as the default home app in Android's settings.

Unit tests and lint:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
```

`./gradlew :app:assembleRelease` builds a minified APK, which is unsigned and must be signed before it can be installed.

## Documentation

- [Product](docs/PRODUCT.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Decisions](docs/DECISIONS.md)
- [Design system](docs/DESIGN_SYSTEM.md)
- [Gestures](docs/GESTURES.md)
- [Integrations](docs/INTEGRATIONS.md)
- [Performance](docs/PERFORMANCE.md)
- [Roadmap](docs/ROADMAP.md)

Working on the code? Start with [CLAUDE.md](CLAUDE.md) for the project's constraints and conventions.

## Credits

The typeface is Hanken Grotesk, under the [SIL Open Font License](app/src/main/assets/fonts/OFL.txt).
