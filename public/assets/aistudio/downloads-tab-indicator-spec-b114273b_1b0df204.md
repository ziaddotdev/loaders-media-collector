# Downloads tab: the activity ring

## What we are changing

While a download is running, the Downloads tab in the bottom bar swaps its icon for the indicator the task card already uses, with the number of running jobs inside it. When nothing is running, the tab is exactly as it is today.

## Nothing running

The normal download icon, the yellow label, no count. The tab does not change at all.

## One job running

The download icon is gone. In its place, in the same 32dp slot, is the ring: the same indicator the task card shows during merging, drawn around a circle instead of along a line, so it turns at the same speed and in the same colour as the one in the card. The number of running jobs sits inside it.

So the tab does two jobs at once: it says work is running, and it says how many.

## Several jobs running

The same ring. The number inside goes up. Nothing else changes: the ring does not grow, change colour or get faster with the count.

## When the last one finishes

The ring goes away and the download icon comes back. There is no exit animation, and no colour is left behind.

## Measurements and colours

| What | Value |
| --- | --- |
| Ring | 34dp across, 2.6dp stroke, round ends |
| Inside the ring | 28.8dp across |
| Count, one digit | 14sp bold |
| Count, two digits | 11sp bold |
| Count above 99 | "99+" at 9sp |
| Count colour | #FFD400 |
| Ring colour | #FFD400 (the selected tab yellow) |
| Track behind the ring | #2E2E2E |
| Icon when idle | 24dp |
| Bar surface | #1D1D1D |
| Inactive icons and labels | #9A968C |
| Cycle | one turn per 1000ms, linear, repeats |

The count is the only thing inside the ring, which is why it can be larger than the old corner badge text: it no longer has to share the icon's space. The corner badge is not drawn while the ring is showing, because the count has moved inside; the two never appear together.

Nothing else moves. The slot stays 32dp, the label stays where it is, and the tap target does not change. With the phone's reduce-motion setting on, the ring is drawn but does not turn, the same way the rest of the app behaves.

## Acceptance

1. With no jobs, the tab is identical to today: icon, no count.
2. With a job running, the icon is gone, the ring is in its place, and its edge advances once per second.
3. The count sits inside the ring and stays legible at 1, 9, 10 and 99.
4. No icon and no corner badge are drawn while the ring is showing.
5. The tab does not shift and the tap target does not change.
6. Reduce-motion: the ring is drawn, the edge does not advance.
7. No change to any other tab, screen or component.

## For the developer

The indicator already exists. Do not build a new one.

- `LoadersExpressiveProgressBar` — `app/src/main/java/com/example/ui/components/LoadersMotion.kt`, line 137. This is what the task card calls.
- `ExpressiveWavyIndeterminateBar` — same file, line 196. This is the drawing itself, and it is currently private.

Make it visible, or give it a circular sibling that shares its constants, so the bar in the card and the ring in the nav cannot drift apart. The nav item is `TabIcon` in `MainActivity.kt`, line 697. The slot, the label and the tap target stay as they are; the only change is what is drawn in the icon slot and the count that goes inside it.
