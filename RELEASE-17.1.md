# Gold Intel 17.1 - the Material shell

17.1 . versionCode 49.

## What changed in 17.1

- The bottom bar is a Material BottomNavigationView with five items - the overview, the chart,
  the signals, the analysis and the risk page - each with its own ripple and active state.
- The thin app bar is a MaterialToolbar: the app name, the live price and the source dot in the
  same row, the same colours, the same 3 second update.
- The chart now has the page of its own that the bar names: the same ChartView, the same 240dp,
  the same analysis toggle, the same four drawing tools, the same three oscillators and the same
  hint line, all inside a card on the chart page instead of inside the price card.
- Every card is a MaterialCardView with a 16dp radius, real elevation and its 1dp edge; the
  best-candidate card and the accepted signal cards glow through the card itself.
- Every button is a MaterialButton with a real ripple, the same 46dp height and the same two
  looks; the drawing-tool and oscillator rows are real Material Chips.
- Every number, threshold, indicator, strategy, the 20 second refresh, the 3 second ticker, the
  notifications, the probability and the calibration are untouched.

## Still hand-built

- The diagnostic tags are still the wrapping pill (a Material Chip would cut a long line).
- The page switching still re-parents the same views with the same cross-fade.
- No device here: opening the app, the ripple and the elevation are backed by the green build,
  not by a run on a phone.
