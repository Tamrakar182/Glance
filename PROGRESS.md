# Progress

Last updated: 2026-12-27. All eight phases are built. 0.5.0 is out and 0.6.0 is ready to tag.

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

- **0.3.0, public release.** MIT licence, Settings → Licences, linked Open-Meteo credit, README with screenshots, privacy page, CI and a signed release workflow. Built, signed and published by GitHub.
- **Debug name.** Debug builds are called "Glance Debug", to tell them from the release app beside them. They already had their own app ID.
- **0.4.0.** Sets of apps on the wheel, Home and in search, with an optional "Add expense?" afterwards. The offer fills in a matching account. Hold a direction to change it, directions can be empty, Settings gone from the middle but found by search. Settings split into pages. The "random shortcut" bug was a wheel drag that never ended when the finger lifted without moving; `LauncherTest` covers it.
- **0.4.0, performance.** From the owner's first report: fewer app, calendar and layout passes, and clearer diagnostics. Numbers in `docs/PERFORMANCE.md`. Needs a new report from the phone.
- **0.5.0.** The wheel fits the number of actions, sets open as a wheel inside it, app icons and set icons replace letters on the wheel, items are arranged by dragging, and settings have a back arrow instead of "Done". Covered by `WheelMathTest`, `GlanceConfigTest` and `LauncherTest`.
- **0.6.0.** New app ID, `np.com.manjultamrakar.glance`: it installs beside the old app, so settings move by export and import.
- **Unreleased, device batteries.** Battery lists connected Bluetooth devices and Macs running `companion/mac`. Each device is a group with its own accessories under it and a level bar; the Mac helper reports its Bluetooth accessories. Groups checked on API 37, also at 1.5 text size.
- **Unreleased, settings.** Customize closes whatever covers Home, so the preview is visible; covered by `LauncherTest`. Settings titles use the accent. Pairing, wrong code, an unreachable Mac and removal checked on API 37; pairing by address on API 29. Covered by `BatteryLinkTest` and `BluetoothBatteriesTest`.

Tested on emulators at API 37 (gestures) and API 29 (three buttons).

## Not tested
- Bluetooth battery levels on a phone: the owner's phone lists the devices, their readings are not confirmed yet.
- The Mac helper after a new login. Installed with `install.sh`, it runs and the owner's phone paired with it.
- 0.5.0 on a real phone. Near a screen edge, a set opened by resting leaves little room to drag that way; letting go and tapping works. The owner has used 0.3.0 on a Phone (2a); its report is summed up in `docs/PERFORMANCE.md`.
- Pocket's instant add, and a Cashew signed by someone else.
- The GitHub contribution map, which needs a token. Its parser is unit tested only.
- Sending a note to Google Keep, which is not on either emulator.
- The calendar picker and the sheet shown after calendar access is refused twice.
- A TalkBack session by a person. Labels and target sizes are checked by `LauncherTest`.
- Work profiles.

## Questions for the owner
- Which Cashew version is on the phone, and the exact account and category names in it?

## Next steps
1. Tag `v0.6.0` (`docs/RELEASING.md`).
2. Use it on the phone for a few days.
3. Save the diagnostics report from Settings, System. Compare it with 0.3.0, and use its frame times and cold start to decide whether a baseline profile is worth adding.
