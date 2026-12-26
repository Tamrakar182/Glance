# Changelog

The release workflow uses the section named after the version as the release notes.

## Unreleased

- Sets of apps, such as Payments: open them from the Action Wheel, Home or search.
- A set can offer to add an expense after one of its apps was opened.
- The account is filled in when its name matches the app that was opened.
- Settings are split into pages, and searching for "settings" finds them.
- Action Wheel: hold a direction to change it. A direction can be empty. Settings is no longer in the middle.
- Less work in the background: only a changed app is read again, the calendar only after a change, and the Digital Wellbeing widget is kept.
- Diagnostics keep builds apart, measure returning to Home, and name what kept the main thread busy.
- Fixed: diagnostics could report a start of many minutes.
- Fixed: the dashboard showed old numbers for up to a minute after coming back to it.
- Fixed: after holding still and letting go, a tap on the wheel could run a different action from the one tapped.

## 0.3.0

- Settings, Licences: what Glance is made of, with every licence readable offline.
- The weather credit now links to Open-Meteo, as its licence asks.
- Glance is released under the MIT License.

## 0.2.2

- "Open Cashew" works.
- Screen time can be read from the Digital Wellbeing widget, without usage access.
- Swipes survive a slow frame.

## 0.2.1

- The wallpaper is shown by default, and its dimming fades around Recents.

## 0.2.0

- Diagnostics: a local record of speed, crashes and errors.
