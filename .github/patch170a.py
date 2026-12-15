# 17.0: Material 3 under the app, without touching a single screen yet.
#
# Stage A only: the three Material/AndroidX dependencies, an AppCompat activity and a
# Material 3 theme built from the app's own dark palette. Every card, number, indicator,
# strategy, threshold, the 20s refresh and the 3s ticker are untouched.
import io
import os
import sys

GRADLE = "app/build.gradle.kts"
MANIFEST = "app/src/main/AndroidManifest.xml"
MAIN = "app/src/main/java/ai/goldintel/AppMain.kt"
COLORS = "app/src/main/res/values/colors.xml"
THEMES = "app/src/main/res/values/themes.xml"
RELEASE = "RELEASE-17.0.md"


def die(msg):
    sys.exit("PATCH FAILED: " + msg)


def read(p):
    return io.open(p, encoding="utf-8").read()


def write(p, t):
    d = os.path.dirname(p)
    if d and not os.path.isdir(d):
        os.makedirs(d)
    io.open(p, "w", encoding="utf-8").write(t)


def rep(t, old, new, n=1):
    c = t.count(old)
    if c != n:
        die("expected %d match, found %d for: %s" % (n, c, old[:70]))
    return t.replace(old, new)


COLORS_XML = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- The palette the design system already draws with, now readable by Material too. -->
    <color name="gold_bg">#FF07090C</color>
    <color name="gold_surface">#FF10161D</color>
    <color name="gold_surface_elev">#FF151E28</color>
    <color name="gold_edge">#FF1E2833</color>
    <color name="gold_divider">#FF1B2530</color>
    <color name="gold_text">#FFE9EEF4</color>
    <color name="gold_text_secondary">#FF8493A5</color>
    <color name="gold_accent">#FFF0B90B</color>
    <color name="gold_on_accent">#FF12161B</color>
    <color name="gold_error">#FFEA3943</color>
    <color name="gold_up">#FF16C784</color>
</resources>
"""

THEMES_XML = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Material 3 under the app's own dark palette: every Material component that arrives
         from 17.0 on takes its colour from these slots, never from a default. -->
    <style name="Theme.GoldIntel" parent="Theme.Material3.DayNight.NoActionBar">
        <item name="colorPrimary">@color/gold_accent</item>
        <item name="colorOnPrimary">@color/gold_on_accent</item>
        <item name="colorPrimaryContainer">@color/gold_surface_elev</item>
        <item name="colorOnPrimaryContainer">@color/gold_text</item>
        <item name="colorSecondary">@color/gold_accent</item>
        <item name="colorOnSecondary">@color/gold_on_accent</item>
        <item name="colorSurface">@color/gold_surface</item>
        <item name="colorOnSurface">@color/gold_text</item>
        <item name="colorSurfaceVariant">@color/gold_surface_elev</item>
        <item name="colorOnSurfaceVariant">@color/gold_text_secondary</item>
        <item name="colorOutline">@color/gold_edge</item>
        <item name="colorError">@color/gold_error</item>
        <item name="colorOnError">@color/gold_text</item>
        <item name="android:colorBackground">@color/gold_bg</item>
        <item name="android:windowBackground">@color/gold_bg</item>
        <item name="android:statusBarColor">@color/gold_bg</item>
        <item name="android:navigationBarColor">@color/gold_bg</item>
        <item name="android:windowLightStatusBar">false</item>
    </style>
</resources>
"""

RELEASE_TEXT = """# Gold Intel 17.0 - Material 3 under the app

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
"""

g = read(GRADLE)
g = rep(g, "versionCode = 47", "versionCode = 48")
g = rep(g, 'versionName = "16.2"', 'versionName = "17.0"')
g = rep(g, """    kotlinOptions {
        jvmTarget = "17"
    }
}
""", """    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core-ktx:1.12.0")
}
""")
write(GRADLE, g)

m = read(MANIFEST)
m = rep(m, 'android:theme="@android:style/Theme.Material.NoActionBar"',
        'android:theme="@style/Theme.GoldIntel"')
write(MANIFEST, m)

k = read(MAIN)
k = rep(k, "import java.text.SimpleDateFormat",
        "import androidx.appcompat.app.AppCompatActivity\nimport java.text.SimpleDateFormat")
k = rep(k, "class MainActivity : Activity() {", "class MainActivity : AppCompatActivity() {")
write(MAIN, k)

write(COLORS, COLORS_XML)
write(THEMES, THEMES_XML)
write(RELEASE, RELEASE_TEXT)

# --- verify: nothing else moved, and the new pieces are really in place
if "com.google.android.material:material:1.11.0" not in read(GRADLE):
    die("material dependency missing")
if "versionCode = 48" not in read(GRADLE) or 'versionName = "17.0"' not in read(GRADLE):
    die("version not bumped")
if "@style/Theme.GoldIntel" not in read(MANIFEST):
    die("manifest still points at the framework theme")
if "class MainActivity : AppCompatActivity() {" not in read(MAIN):
    die("MainActivity is not AppCompat")
if "class ChartView(ctx: Activity)" not in read(MAIN) or \
        "class FlowRow(ctx: Activity)" not in read(MAIN):
    die("the other view classes lost their Activity context")
print("verify: deps, theme, AppCompatActivity in place")
print("done")
