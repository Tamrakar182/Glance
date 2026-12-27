# Glance

[![CI](https://github.com/Tamrakar182/Glance/actions/workflows/ci.yml/badge.svg)](https://github.com/Tamrakar182/Glance/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-DFFF00)](LICENSE)
![Android 10+](https://img.shields.io/badge/Android-10%2B-lightgrey)

A typography-first Android launcher, written in Kotlin and drawn entirely on Canvas. No icons on
Home or in the app list, no ads, no tracking, and no runtime dependencies beyond the Kotlin standard
library. The APK is about 500 KB.

|                                                                  Home                                                                  |                                                        Dashboard                                                         |                                                       App drawer                                                       |
|:--------------------------------------------------------------------------------------------------------------------------------------:|:------------------------------------------------------------------------------------------------------------------------:|:----------------------------------------------------------------------------------------------------------------------:|
|    <img src="docs/images/home.png" width="250" alt="Home: a large clock, the date, the next event and six app names as plain text">    | <img src="docs/images/dashboard.png" width="250" alt="Dashboard: events for today and tomorrow, a note and the weather"> | <img src="docs/images/drawer.png" width="250" alt="App drawer: an alphabetical list of app names with a search field"> |
|                                                            **Action Wheel**                                                            |                                                        **Pocket**                                                        |                                                    **Light theme**                                                     |
| <img src="docs/images/wheel.png" width="250" alt="Action Wheel: eight actions in a circle around the finger, with New event selected"> |      <img src="docs/images/pocket.png" width="250" alt="Pocket: an amount, categories, accounts and a number pad">       |                      <img src="docs/images/light.png" width="250" alt="Home in the light theme">                       |

<sub>Taken on an emulator. The events, note and amount are examples; the weather is real.</sub>

**Status:** early. It is tested on emulators with Android 10 and Android 17 (API 29 and 37), and in
everyday use on a Nothing Phone (2a). See [PROGRESS.md](PROGRESS.md) and
the [changelog](CHANGELOG.md).

## Install

Download `glance-<version>.apk` from [Releases](https://github.com/Tamrakar182/Glance/releases) and
open it on a phone with Android 10 or later. You can also [build it yourself](#build).

Then tap **Set as default launcher** on Home. To go back, choose another home app in Android's
settings.

`SHA256SUMS` in each release holds the checksums.

## What it does

- **Home:** a clock, the date and up to 10 favourite apps or sets as plain text.
- **App drawer:** an alphabetical list with fuzzy search.
- **Dashboard:** today's and tomorrow's events, pinned notes, screen time and battery. Weather,
  GitHub and the batteries of Bluetooth devices and [Macs](companion/README.md) are optional.
- **Pocket:** enter an expense and hand it to [Cashew](https://cashewapp.web.app).
- **Sets of apps:** name a group such as Payments, then open it from the wheel, Home or search. A
  set can offer to add an expense afterwards.
- **Action Wheel:** hold, drag and release to reach actions, apps, shortcuts and sets of apps. It
  fits itself to one to eight actions, and a set opens as a wheel of its own. To change an action,
  let go without dragging, then hold it; drag it onto another to swap them.

Glance doesn't replace your calendar, expense tracker or notes app. It reads from them or hands off
to them.

## Gestures

These are the defaults on Home. Some can be changed in settings.

| Gesture                | Opens        |
|------------------------|--------------|
| Swipe up               | App drawer   |
| Swipe down             | Search       |
| Swipe right            | Dashboard    |
| Swipe left             | Pocket       |
| Hold empty space       | Action Wheel |
| Double tap empty space | Search       |
| Pinch in               | Customize    |

For settings, search for "settings" and choose **Glance settings**, or pinch in and choose **All
settings**.

Everything can also be reached with TalkBack or a keyboard.

## Privacy

- No ads and no analytics. Diagnostics stay on the phone unless you save or share a report.
- The Internet is used only by Weather (Open-Meteo) and GitHub, and your own network only by devices
  you pair for their battery. All are off by default.
- No accessibility service, device admin or `QUERY_ALL_PACKAGES`.

[PRIVACY.md](PRIVACY.md) lists what is stored, what is sent and to whom.

| Permission        | Why                                                                             |
|-------------------|---------------------------------------------------------------------------------|
| Calendar (read)   | Shows your events. Asked for only when you turn events on.                      |
| Usage access      | Only if Glance measures screen time itself. You grant it in Android's settings. |
| Internet          | Only for Weather, GitHub and paired devices.                                    |
| Local network     | Android 17 and later. Only to ask paired devices for their battery.             |
| Bluetooth         | Shows the batteries of connected Bluetooth devices, if you turn that on.        |
| Set alarm         | Opens your alarms when you tap the clock.                                       |
| Request uninstall | Starts Android's own uninstall dialog from the app menu.                        |

## Build

You need JDK 17 or later and the Android SDK with API 37. Gradle downloads the JDK it runs on.
Glance runs on Android 10 (API 29) and later.

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If more than one device is connected, choose one with `adb -s <serial>`. To use Glance as your
launcher, select it as the default home app in Android's settings.

Unit tests and lint:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
```

`./gradlew :app:assembleRelease` builds a minified APK, which stays unsigned until you add a
key. [Releasing](docs/RELEASING.md) explains signing and publishing.

## Documentation

- [Product](docs/PRODUCT.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Decisions](docs/DECISIONS.md)
- [Design system](docs/DESIGN_SYSTEM.md)
- [Gestures](docs/GESTURES.md)
- [Integrations](docs/INTEGRATIONS.md)
- [Performance](docs/PERFORMANCE.md)
- [Roadmap](docs/ROADMAP.md)
- [Releasing](docs/RELEASING.md)

## Contributing

Bug reports and fixes are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first; the scope is small
on purpose.

## Licence

Glance is under the [MIT License](LICENSE).

It ships the [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) typeface (SIL Open Font
License 1.1) and the [Kotlin](https://kotlinlang.org) standard library (Apache License
2.0). [Weather data by Open-Meteo.com](https://open-meteo.com/) and place names
from [GeoNames](https://www.geonames.org) are under CC BY 4.0. Details are
in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and in the app under Settings, Licences.

Glance is not affiliated with Cashew, GitHub or Google.
