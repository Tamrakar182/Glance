# Progress

Last updated: 2026-12-26. All eight phases are built. What remains needs the owner's phone or the owner's answers.

## Done
- **0–1.** Home, favourites, drawer, search, menus, rename, settings, install/remove handling, HOME role.
- **2.** Finger-tracked pages and drawer, live customize mode, wallpaper with dimming, letter strip, predictive back, import/export.
- **3.** Agenda, next event on Home, calendar choice, live refresh, event opening and creation.
- **4.** Pocket. Against real Cashew 5.3.4 on an emulator, amount, expense side, category and a title with `%` and `&` arrive in its form.
- **5.** Action Wheel: hold-drag-release, tap mode, slots for built-in actions, apps and shortcuts.
- **6.** Dashboard: screen time, battery with a local 24-hour line, pinned notes; sections can be hidden, moved and collapsed.
- **7.** Weather and GitHub, off by default, cached, shown offline.
- **8.** Developer inspector, trace sections, instrumentation tests, high contrast, animation speed, swipe mapping, release measurements.

- **Diagnostics (0.2.0).** Local record of start time, slow frames, slow work, errors, crashes and freezes, with a report to save or share. Checked with a real crash and a real freeze.

- **0.2.1.** Wallpaper on by default, also after updating; dimming fades around Recents; Background in the main settings list.
- **0.2.2.** "Open Cashew" works; screen time is read from the Digital Wellbeing widget (no usage access) or measured by Glance, as chosen. Swipes survive a slow frame: drags are measured from touch-down to lift.

- **0.3.0, public release.** MIT licence, Settings → Licences, linked Open-Meteo credit, README with screenshots, privacy page, CI and a signed release workflow. Signing was tried locally with a throwaway key; the workflows have not run on GitHub yet.
- **Debug name.** Debug builds are called "Glance Debug", to tell them from the release app beside them. They already had their own app ID.
- **Unreleased.** Sets of apps on the wheel, Home and in search, with an optional "Add expense?" afterwards. The offer fills in a matching account. Hold a direction to change it, directions can be empty, Settings gone from the middle but found by search. Settings split into pages. The "random shortcut" bug was a wheel drag that never ended when the finger lifted without moving; `LauncherTest` covers it.
- **Performance, unreleased.** From the owner's first report: fewer app, calendar and layout passes, and clearer diagnostics. Numbers in `docs/PERFORMANCE.md`. Needs a new report from the phone.

Tested on emulators at API 37 (gestures) and API 29 (three buttons).

## Not tested
- Any real phone. Emulator timings are in `docs/PERFORMANCE.md` and do not stand in for a Phone (2a).
- Pocket's instant add, and a Cashew signed by someone else.
- The GitHub contribution map, which needs a token. Its parser is unit tested only.
- Sending a note to Google Keep, which is not on either emulator.
- The calendar picker and the sheet shown after calendar access is refused twice.
- A TalkBack session by a person. Labels and target sizes are checked by `LauncherTest`.
- Work profiles.

## Questions for the owner
- Which Cashew version is on the phone, and the exact account and category names in it?

## Next steps
0. Create the release key and secrets (`docs/RELEASING.md`), then tag `v0.3.0`.
1. Install on the phone and use it for a day.
2. Save the diagnostics report from Settings. Use its frame times and cold start to decide whether a baseline profile is worth adding.
