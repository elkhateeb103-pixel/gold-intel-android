# Gold Intel 17.2 - the polish

17.2 . versionCode 50.

## What changed in 17.2

- Pull to refresh on the overview page: SwipeRefreshLayout around the page, the same refresh()
  the button calls, in the app's own colours.
- The risk calculator's inputs open in a Material bottom sheet, from a single button on the
  risk card; the account line, the fields, the lot calculation and every number it prints are
  the same as 17.1.
- A Material snackbar confirms every save, export and copy: the same sentence the card already
  shows, said on screen as it happens.
- The type scale is widened to the Material 3 steps (title 22, headline 16, body 13.5, label 12,
  caption 11) while prices, lot sizes and every other number keep their own tabular monospace
  sizes, so a tick still never shifts a digit.
- The dark scheme now also sets the navigation bar and the bar's active indicator, so no
  component falls back to a Material default colour.

## Still hand-built and unverified

- Cards use 16dp padding and a 12dp gap from the tokens, as they already did in 16.2; the page
  inset is the same 16dp - nothing was re-measured, so this is a token, not a new layout.
- The diagnostic tags are still the wrapping pill (a Material Chip would cut a long line).
- No device here: pull to refresh, the bottom sheet, the snackbar and the wider type are backed
  by the green build, not by a run on a phone.
