# Integrations

## Cashew (source v5.4.3; form tested with the installed 5.3.4 release on 2026-12-24)
- Package `com.budget.tracker_app`, App Links on `https://cashewapp.web.app`.
- `/addTransactionRoute` opens a prefilled form. `/addTransaction` inserts immediately.
- The form reads `amount`, `category`, `subcategory`, `account` (or `wallet`), `date`, `title`, `notes`. It ignores `note` and `name`.
- Negative amount is an expense, positive is income.
- Names match exactly, then case-insensitively, then as a substring.
- Values are URL-decoded twice, so a literal `%` must be encoded twice.
- Links are ignored before onboarding is finished, and within 350 ms of the previous link.
- Its launcher activity lacks `CATEGORY_DEFAULT`, so it is opened with `getLaunchIntentForPackage`; an implicit intent never finds it.
- No result is returned, so Glance can never claim a transaction was saved.
- No broadcast receiver for creating transactions exists.
- Glance sends only to a Cashew signed by its developer (Play or GitHub certificate); any other signer needs the user's agreement once.
- The form is the default. Instant add is a setting. Nothing is retried, and the entry stays until the user confirms it was saved.

## Launcher
- Apps come from `LauncherApps` for every profile; visibility comes from a `<queries>` entry.
- Shortcuts need Glance to be the default launcher.
- Replacing the APK while Glance is the running launcher can crash it inside Android (`handleBindApplication`, seen twice on the API 37 emulator, no Glance code involved). Android then falls back to another launcher until Glance is chosen again.
- If the HOME app crashes, Android itself clears it as the default.

## Calendar
- Read-only through `CalendarContract.Instances`, with `READ_CALENDAR` asked for when events are switched on.
- Events are opened and created by the calendar app. Cancelled and declined events are hidden.

## Notes
- Up to 30 pinned notes live in the `notes` preferences. Nothing leaves the phone until the user sends it.
- Sending uses `ACTION_SEND` to the chosen app, Google Keep by default, else the share sheet. Glance never says a sent note was saved.

## Screen time
- Two sources, chosen in Settings or by holding the heading.
- **Digital Wellbeing** (default where installed): Glance hosts its screen time widget off screen and reads `total_screen_time`, `appN_name` and `appN_time` by resource name. Android asks once; no usage access. Checked with version 1.39 on API 37.
- It gives today's total and up to three apps, in Digital Wellbeing's own words. No history. Glance presses the widget's refresh button at most once a minute while the dashboard is open.
- If an update renames those parts, the section falls back to a row that opens Digital Wellbeing (`.action.APP_USAGE_DASHBOARD`, else `.action.HOME`; neither is documented by Google).
- **Measured by Glance** needs usage access and works as follows.
- Computed from `UsageEvents`, not from Android's daily totals, whose buckets do not follow local midnight.
- An app counts while its activity is the last one resumed and the screen is on. One app at a time, split at local midnight.
- Home screens, Glance included, are left out, so the total can be lower than Digital Wellbeing's.
- The average covers earlier days of the week that have any use. Finished days are computed once per process.
- Android keeps events for only some days, and can lose the last minutes before an abrupt restart.

## Battery
- From the sticky `ACTION_BATTERY_CHANGED`, registered only while Glance is visible and something shows it.
- The 24-hour line has readings only from when Glance was open, at most one per five minutes. Gaps over 90 minutes break the line.
- Everything about other devices is off until chosen under Battery devices, and is read only while the dashboard is open, about once a minute.
- **Bluetooth:** `BluetoothDevice.isConnected` and `getBatteryLevel` are not in the public SDK, so they are called by reflection. `BluetoothBatteriesTest` shows whether an Android version still has them. One number per device; a device that reports none says "No reading".
- **Computers and other devices:** a companion program answers on the local network. Protocol and installation: `companion/README.md`. Android 17 asks for local network access.
- **Mac accessories:** the helper asks IOKit for accessory power sources with `IOPSCopyPowerSourcesByType`, which is not in the public SDK. If it is gone, only the Mac is reported. Devices without a battery reading are left out.
- The last reading is kept and shown with its age when a device does not answer. If its address changed, it is found again by its Bonjour name.
- Pairing codes are encrypted with an Android Keystore key. Paired devices are not part of exported settings.

## Weather and GitHub
- Hidden by default. `OnlineSections`, its thread and its files are not created until a city or user is set.
- Fetched only while the dashboard is visible: weather after 30 minutes, GitHub after 60, retries at most once a minute. Cached results show at once.
- Weather: Open-Meteo, no key. It receives a city name while searching, then coordinates rounded to about a kilometre. No location permission.
- Open-Meteo's data is CC BY 4.0 and must have a link next to it, so the credit line under the forecast opens its site. The free service is for non-commercial use only.
- GitHub: public events without an account. The contribution map needs a token; one without any permissions is enough.
- The token is encrypted with an Android Keystore key, is not exported, and is never sent through a redirect.
- Requests are HTTPS only and carry a generic client name.
- On Android 10, an upgrade that first adds `INTERNET` can leave sockets refused with `EPERM` until a reboot. Fresh installs are fine.
