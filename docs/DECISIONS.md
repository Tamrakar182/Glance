# Decisions

- **No AndroidX at runtime.** Framework APIs cover everything so far.
- **One io thread, no coroutines.** Ordering makes saves safe, and there is little to run in parallel.
- **One View per surface, not per row.** Accessibility is provided by a virtual node tree.
- **Native EditText for text entry.** Keyboard, cursor and selection are not worth reimplementing.
- **Fixed-height drawer rows.** Finding visible rows is arithmetic, whatever the number of apps.
- **Double tap to lock is not offered.** It needs an accessibility service or device admin.
- **Weather from Open-Meteo.** It needs no key or account, so there is no secret to ship.
- **GitHub without scraping.** The public contribution page has no API; the official one needs a token, so the map is optional.
- **The inspector lives in the main source set.** One constant removes it from release, without a second copy of its interface.
- **Diagnostics stay on the phone.** The brief rules out analytics, and one user does not need a server. Android's own exit records cover freezes without a watchdog thread.
- **Wallpaper on by default.** Recents and system animations always show it, so a solid Home looked like a black card in front of it. Solid is one tap away in Settings.
- **Sets of apps instead of folders.** Asked for by the owner after days of use: apps are needed by situation, like paying or getting a ride. The drawer's list still has no folders.
- **A set has an `AppKey`.** Its package is `set`, which no real app can have, so favourites and search needed no second kind of item.
- **Favourites start empty.** Glance does not guess which apps matter.
- **Bundled typeface by default.** The question was left open in the plan; the system font is one tap away.
- **MIT for the code.** Chosen by the owner. The typeface keeps its own licence, and no GPL code may be copied in.
- **Licences are written by hand.** Three bundled works do not justify a licence plugin; `CreditsTest` keeps the app and `THIRD_PARTY_NOTICES.md` in step.
