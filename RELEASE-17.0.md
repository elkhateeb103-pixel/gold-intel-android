# Gold Intel 17.0 - Material 3 under the app

17.0 . versionCode 48.

## What changed in 17.0

- The app now runs on Material 3: material 1.11.0, appcompat 1.6.1 and core-ktx 1.12.0 are
  in the build.
- MainActivity is an AppCompatActivity, and the app theme is Theme.GoldIntel, a Material 3
  DayNight NoActionBar theme in res/values/themes.xml built from the app's own dark palette
  in res/values/colors.xml.
- No screen was touched in 17.0: every card, number, indicator, strategy, threshold, the
  20-second refresh, the 3-second ticker, the chart, the drawing tools, the probability and
  the calibration are exactly as they were in 16.2.

## Still hand-built

- The toolkit underneath (Th) still draws its own cards, buttons and tab bar; the shell moves
  to Material in 17.1 and the polish lands in 17.2.
- No device here: the app opening and its screens are backed by the green build of the same
  tree plus the unchanged screen code, not by a run on a phone.
