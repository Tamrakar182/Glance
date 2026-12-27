# Architecture

One module, one activity, one root view.

    GlanceApplication   type, config, apps, io thread; draft, notes, calendar and the rest on first use
      MainActivity      connects state, platform intents and surfaces
        Workspace       owns drags and surface positions
          DashboardView, HomeView, PocketView, DrawerView (TextInput + AppListView), SettingsView, WheelView, Sheet

## Rendering
- `CanvasSurface`: one View drawing everything. Handles hit testing, press, long press, double tap, keyboard focus and a virtual accessibility tree from its `Target` list.
- `ScrollSurface`: adds scrolling, fling, edge resistance and culling bounds.
- Layout runs on size, inset or content change. Drawing reuses its results.
- Surfaces move by translation and scale, so transitions composite existing RenderNodes instead of redrawing.

- Android scales the whole window when Recents opens. `Workspace` therefore fades its dimming out when it loses focus and back in with it; otherwise the dimmed window shows as a darker card.
- On the API 37 emulator, closing an app shows black behind Home until the animation ends. Shell logs show Glance flagged `SHOW_WALLPAPER` and the wallpaper brought forward, so this is the system's default animation.

## State
- `GlanceConfig` is one immutable object, saved as versioned JSON. `ConfigStore.update {}` replaces it and notifies.
- Unreadable stored configuration is kept under `config_rejected`, not overwritten.
- The `cache` preferences hold app labels and recents and can be deleted at any time.

- Stores outlive the activity and report through `GlanceApplication.dataListener`, which the activity clears when destroyed. `LauncherTest` checks that a recreated activity is freed.
- `AppSet` lives in the configuration. Its `key` is an `AppKey` with the package `set`, so favourites and search treat it like an app; `MainActivity.launch` opens it as a wheel instead.
- `WheelView` shows the wheel, a set, or either one being arranged. It works on its own copy of the configuration while open and reports each swap, which `GlanceConfig.withSwapped` then saves.
- `AppIcons` reads the icons of apps on the wheel and in sets on the io thread, after Home is drawn. They stay in memory only, and are read again after the app changes.
- App changes are read per package. The whole list is read only at the start, when the language changes and when a work profile changes.
- The calendar observer stays registered while Glance is off screen, but only notes that something changed.
- `HomeView.batch` turns several changes into one layout.
- The dashboard does nothing until it comes into view, and then reads only what its visible sections need.

## Debugging
- `Inspector` shows frame times, redraws, touch targets and gesture paths, and can slow or stop animations or add 500 test apps. Hold the version in Settings, About, debug builds only.
- Every use sits behind `BuildConfig.DEBUG`; R8 leaves nothing of it in release.
- Traces show `Glance layout` and `Glance draw` sections.

## Startup
The font, configuration and cached app labels load on the io thread. Nothing is laid out until the font is ready.
The full app list then refreshes behind the cached one.
