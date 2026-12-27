# Design system

- Typeface: Hanken Grotesk variable (OFL, licence in `assets/fonts/OFL.txt`), or the system font by setting.
- Clock 88sp/300 with tabular figures. App names 30sp/500 on Home, 26sp/450 in the drawer. Titles 40sp/400. Labels 20sp/450. Small headings 13sp/600.
- Spacing in multiples of 4dp. Side margin 28dp. Rows at least 48dp.
- Colours live in `Palette`. The accent marks one thing at a time and is replaced by the primary colour as text on the light theme, where lime is unreadable.
- `muted` (#686868) is under 4.5:1 on the background; use it only for unavailable items, never for instructions.
- Icons only on the wheel, in its menus and as arrows in Settings. Line drawings use a 24dp grid, round caps and a 1.5dp stroke (arrows 1.75dp).
- App icons are 30dp circles, older ones in their own shape. They and emoji are grey, and show their colours only while pointed at.
- No cards, shadows, gradients or rounded rectangles.
- Motion: critically damped spring, stiffness 420 (sheets 700). Follows the finger, keeps its velocity, can be caught mid-flight. Jumps to the end when animations are off in Android or in Glance. The speed setting changes transitions, never scrolling.
- High contrast swaps in pure black or white and lifts every grey; `PaletteTest` holds the ratios. An own text colour must reach 4.5:1.
- Charts are flat bars and one line in the accent, always with the numbers as text.
