# Dive Hub Player

Offline native Android music and video player built with Java and Android SDK. No internet permission, ads or accounts.

## Download

[Latest Android APK](https://github.com/hakanberat/Dive-Hub-Player/releases/latest) · Android 8 (API 26) or newer.

Version 1.4 installs separately from v1.3 because it uses a new package identity and signing key. It appears as **Dive Hub Player New** in the launcher; no need to uninstall v1.3. Give it permission to access your local music and videos. The older v1.3 remains available on [Releases](https://github.com/hakanberat/Dive-Hub-Player/releases).

## Features

- Automatic local music/video indexing with separate lists, search, shuffle and repeat.
- Retro player controls; background audio and Android media notification/lock-screen controls.
- Fullscreen video follows portrait/landscape orientation with tap-to-show controls.
- v1.4 improves seek accessibility, list/scan feedback, surface handoff and playback audio-focus handling.

## Build and test

On Linux or WSL, set the Android SDK 35 platform and Build Tools 35 paths. Install JDK 17+ (or set `ECJ_JAR` to an Eclipse compiler JAR).

```bash
export ANDROID_JAR=/path/to/sdk/platforms/android-35/android.jar
export ANDROID_BUILD_TOOLS=/path/to/sdk/build-tools/35.0.0
./build-apk.sh
```

The signed APK is `build/DiveHubPlayer.apk`. Keep your signing key private and retain it for upgrades. Use `BUILD_UNSIGNED=1 ./build-apk.sh` for unsigned compile-only verification.

Run the pure-Java checks with the same SDK configuration:

```bash
./test-rules.sh
```

**Verified:** 5,860 Java rule checks and Android SDK 35 APK build. Physical-device playback and layout verification are pending.
