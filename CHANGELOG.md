# Changelog

The release workflow uses the section named after the version as the release notes.

## Unreleased

- Battery can show connected Bluetooth devices, and Macs running the helper in `companion/` with their own Bluetooth accessories. Both are off until turned on under Settings, Dashboard, Battery devices.
- Customize with preview shows Home again when Settings was opened from search, the app drawer, the dashboard or Pocket.
- Titles in Settings use the accent colour where it is readable on the background.

## 0.6.0

- The app ID is now `np.com.manjultamrakar.glance`, so Android installs it as a new app beside the old one. Export the settings from the old one, import them here, choose Glance as the Home app again and then remove the old one.

## 0.5.0

- The Action Wheel shares its circle between the actions you have, from one to eight. Empty directions are gone; existing ones are removed and the rest close the gap.
- A set of apps opens as a wheel of its own. Let go on it and choose, or pause on it and keep dragging. From Home and search it opens the same way.
- Apps on the wheel show their icon, in grey until pointed at.
- A set of apps can have a line icon or an emoji.
- Drag to arrange: hold an item on the open wheel, or use Arrange in Settings, for the wheel and for each set. Dropping one item on another swaps the two.
- While the wheel stays open, it can be dragged as well as tapped.
- Settings: an arrow at the top goes back, in place of "Done".

## 0.4.0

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
