<p align="center"><img src="docs/zix-logo.svg" alt="ZIX logo" width="96"></p>

# ZIX Launcher

ZIX Launcher is a minimalist Android home screen with a widget workspace, a searchable text-first app drawer, and separate Personal and Work tabs on devices with a work profile.

## Screenshot gallery

![ZIX Launcher Home, Personal app drawer, and Settings on a Redmi Note 11](docs/screenshot-gallery.png)

## Features

- **Widget-first Home** with horizontal pages, a searchable widget picker, drag placement, resizing, and a layout lock.
- **Text shortcuts** that you can rename, move, and resize. Swipe up to open the app drawer and pull down from the top of the list to return Home.
- **Personal and Work apps** in separate tabs when Android exposes a work profile.
- **Custom appearance** with Light, Dark, and Pure AMOLED themes, adjustable text size, and optional themed or full-color app icons.
- **Quick search** with optional keyboard focus and launch-on-single-match.
- **Built-in widgets** for battery level, time, and battery with a clock that shows seconds.
- **Optional double-tap lock** on supported devices after Android grants screen-lock permission.

## Install

[![Download](docs/download-apk.svg)](https://github.com/ixoz/zix-launcher/releases/download/v1.22/ZIXLauncher-1.22.apk)

[Release notes and other downloads](https://github.com/ixoz/zix-launcher/releases/latest)

**Android 9 or later.** One universal download supports 32-bit ARM (`armeabi-v7a`), 64-bit ARM (`arm64-v8a`), and x86/x86_64 Android devices. Open the downloaded file, install it, and select **ZIX Launcher** in Android’s default Home app settings.

On MIUI 14, Xiaomi’s System Launcher handles native full-screen navigation gestures. Its widget picker can also add ZIX Launcher’s battery and clock widgets.

## Build from source

Use JDK 17, Android SDK Platform 35, and Android SDK Build Tools 34. Set the paths for your installation and run the build script.

```sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_JAR=/path/to/android-sdk/platforms/android-35/android.jar
export ANDROID_BUILD_TOOLS=/path/to/android-sdk/build-tools/34.0.0
./build.sh
adb install -r build/ZIXLauncher.apk
```

The build generates a local debug signing key. Keep the same key for future updates to your installation. Generated APKs and the key stay in the local build folder.
