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
Settings, Diagnostics: "Speed, crashes and errors" shows a summary, and the full report can be saved or shared. Kept for 14 days in `no_backup/diagnostics/log.json`; it cannot reach the network by itself and is not in backups.

- **Start**: process start until Home has drawn its apps. Only real cold starts count. This is a little longer than what `am start -W` reports.
- **Frames**: per surface, from `FrameMetrics`. Slow means past the deadline Android gave that frame (Android 12+), or past one refresh before that. The report names the part that took longest: main thread busy, input, animation, layout, drawing, upload, or render thread and GPU.
- **Work**: loading apps, index, font, settings, calendar, screen time, weather and GitHub, search, and each surface's layout. Percentiles are bucket edges, so read them as "at most".
- **Handled errors**: counted by place and exception type.
- **Crashes and freezes**: type and stack, never the message, which could quote a note or an amount. Freezes come from Android's exit records and need Android 11; a freeze that recovers only shows as a very slow frame.

Totals stay in memory and are written when Glance leaves the screen or crashes. A kill by the system loses what came after the last write.

Release stacks are shortened by R8. `retrace mapping.txt report.txt` (Android command-line tools) restores them, with the `mapping.txt` of that exact build, so both are kept in `releases/` (ignored by git). Never leave them in `app/build`; Gradle empties it. The mapping of 0.2.0 was lost that way.

## Not measured
Frame times at 120 Hz, cold start, and battery use on the phone. A baseline profile waits for those.

## Found and fixed
- StrictMode showed the bundled font being read on the main thread at first layout. It now loads on the io thread.
- Stores kept a callback into a destroyed activity. They now report through one listener that is cleared.
