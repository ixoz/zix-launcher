# Plain Home

Plain Home is a minimal Android launcher with a widget workspace and a searchable, text-first app drawer.

Home starts blank. Swipe up on Home to open the app drawer. Pull down at the top of the drawer to return Home. Swipe left and right to change home pages. While dragging a widget, hold it near the right edge until the next page opens, then release. At the last page, this creates a new page when you drop the widget. Hold empty space and choose Add widget. Hold a widget preview, drag it onto Home, and release to place it. Widgets beneath the drop move into nearby free space and keep their size. Tap a preview for automatic placement. Hold and drag an existing widget to move it. Each widget uses its provider’s controls and setup screen. The drawer lists apps by name. Tap an app to launch it, or type in Search apps to find it. Search the widget picker by widget or app name. Plain Home’s battery and clock widgets scale their text when resized.

Tap the three dots to open Settings. Under Icons, choose whether the drawer hides icons, uses themed colors, or shows the apps’ original colors. Under Display, set drawer text size on a 0–10 scale. Under Keyboard, choose whether to open the keyboard with the drawer and whether to auto-open a single match after typing at least two characters. Choose Light, Dark, or Pure AMOLED to theme the launcher and widget. Under Navigation, **Hide navigation bar** is off by default and applies only while the launcher is open. Swipe inward from the navigation edge to reveal the bar temporarily. Android manages gesture and button navigation.

Long-press an app in the drawer to rename it or add a resizable text shortcut to Home. Enable **Settings → Widgets → Lock Home layout** to protect widget and shortcut positions and sizes.

## MIUI 14 with native gestures

1. Keep System Launcher selected as the default home app.
2. Open Settings → Home screen → System navigation and choose Gestures.
Xiaomi’s System Launcher handles native gestures on MIUI 14. Its widget picker can also add Plain Home’s battery and clock widgets.

## Build and install

Use JDK 17, Android SDK Platform 35, and Android Build Tools 34. Set `JAVA_HOME`, `ANDROID_JAR` (the full path to the platform's `android.jar`), and `ANDROID_BUILD_TOOLS` (the full path to the build-tools directory). Run `./build.sh`. It produces a debug-signed `build/PlainHome.apk`.

Install with `adb install -r build/PlainHome.apk` or open the APK in the phone's file manager. The drawer shows Personal and Work tabs when a work profile is detected. Search applies to the selected profile. It requests no runtime permissions.
