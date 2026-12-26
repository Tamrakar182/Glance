# Performance

Targets: 8.33 ms frames at 120 Hz, cold start under 200 ms on a Phone (2a), release APK under 2 MB, no work while idle.

## Measured, 2026-12-24
Release build signed with the debug key, on emulators on a Mac at 60 Hz. **These do not show how the phone behaves.**

| | API 37 | API 29 |
| --- | --- | --- |
| Cold start, `am start -W`, median of 12 (range) | 136 ms (110–172) | 108 ms (87–143) |
| Frames drawn in 12 s idle on Home | 0 | 0 |
| CPU ticks in the same 12 s | 0 | 0 |
| Frame time p50 / p90 / p99 while opening, scrolling and paging | 17 / 18 / 28 ms | 6 / 13 / 26 ms |
| Janky frames (`gfxinfo`) | 62 of 1011 | 35 of 779 |
| Memory (PSS) after that | 21 MB | 21 MB |

- Signed release APK: 428 KB.
- With 500 added test apps, a debug build on API 37 drew a drawer frame in about 0.6 ms on the main thread.

With diagnostics recording (0.2.0) the same script gave 114 and 109 ms cold starts, 6.0% and 4.3% janky frames and no idle frames, so recording has no measurable cost there. The APK grew to 460 KB.

## Diagnostics on the phone
Settings, System: "Speed, crashes and errors" shows a summary, and the full report can be saved or shared. Kept for 14 days in `no_backup/diagnostics/log.json`; it cannot reach the network by itself and is not in backups.

- **Builds** are kept apart by version and install time, so a change can be compared with what came before it.
- **Start**: process start until Home has drawn its apps. Only real cold starts count; one that takes over 15 s, or that is interrupted, was not in front of anybody. This is a little longer than what `am start -W` reports.
- **Frames**: per surface, from `FrameMetrics`. Slow means past the deadline Android gave that frame (Android 12+), or past one refresh before that. The report names the part that took longest: main thread busy, input, animation, layout, drawing, upload, or render thread and GPU.
- **start.return**: coming back from an app until the first frame.
- **Main thread busy** names the measured work that overlapped the wait, or "unknown" when Glance measured nothing there.
- **io.wait**: how long tasks queued for the one background thread. `apps.load.*` names why apps were read: start, changed, language or profile.
- **Work**: loading apps, index, font, settings, calendar, screen time, weather and GitHub, search, and each surface's layout. Percentiles are bucket edges, so read them as "at most".
- **Handled errors**: counted by place and exception type.
- **Crashes and freezes**: type and stack, never the message, which could quote a note or an amount. Freezes come from Android's exit records and need Android 11; a freeze that recovers only shows as a very slow frame.

Totals stay in memory and are written when Glance leaves the screen or crashes. A kill by the system loses what came after the last write.

Release stacks are shortened by R8. `retrace mapping.txt report.txt` (Android command-line tools) restores them, with the `mapping.txt` of that exact build, so both are kept in `releases/` (ignored by git). Never leave them in `app/build`; Gradle empties it. The mapping of 0.2.0 was lost that way.

## On the phone, 0.3.0, 2026-12-25 to 26
Nothing A142, Android 17, from the owner's report: 64,603 frames, about 0.2% slow, no crashes. The one usable cold start took 1022 ms. It also showed the work below.

## Less repeated work, 2026-12-26
The same script on the API 37 emulator, debug builds: ten returns to Home, a rotation, dark mode on and off, one app disabled and enabled. Counts carry over to a phone; times do not.

| | 0.3.0 | 0.4.0 |
| --- | --- | --- |
| Reads of the whole app list | 7 | 1, and 2 of a single app |
| Calendar queries | 11 | 1 |
| Layouts of Home | 20 | 11 |

The Digital Wellbeing widget is built once per process (32 ms there); each later return to the dashboard took under 1 ms.

## Not measured
The effect of 0.4.0 on the phone, enough cold starts to judge, and battery use. A baseline profile waits for those.

## Found and fixed
- StrictMode showed the bundled font being read on the main thread at first layout. It now loads on the io thread.
- The dashboard asked `isShown` in `onStart`, where it is still false, so it kept old numbers for up to a minute after coming back.
- Stores kept a callback into a destroyed activity. They now report through one listener that is cleared.
