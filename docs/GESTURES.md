# Gestures

`Workspace.onInterceptTouchEvent` decides who owns a drag; everything else belongs to the surface
under the finger.

| On Home                | Does                                                   |
|------------------------|--------------------------------------------------------|
| Swipe up               | App drawer                                             |
| Swipe down             | Search (configurable)                                  |
| Swipe right / left     | Dashboard / Pocket (can be swapped)                    |
| Hold empty space       | Action Wheel; keep holding, drag and release to choose |
| Double tap empty space | Search (configurable)                                  |
| Pinch in               | Customize                                              |

- Axis lock: past touch slop, one axis must lead by 1.2x. Diagonals wait until 3x slop.
- Drawer, down while the list is at its top: drags it closed. Otherwise the list scrolls.
- Touching a moving drawer, page or list catches it.
- Release: a flick over 400dp/s decides; otherwise the nearer side wins.
- A second finger ends arbitration for that gesture. A cancelled drag returns to where it began.
- Holding and letting go without moving leaves the wheel open: tap a direction to use it, hold it to
  change it.
- The wheel opens in tap mode when reached without holding, such as from TalkBack.

BACK closes, in order: sheet, wheel, settings, search text, drawer, side page. HOME closes
everything.

Every gesture has an alternative: TalkBack offers the surfaces as actions on Home, and arrow keys,
Tab, Enter and Menu work on every surface.
