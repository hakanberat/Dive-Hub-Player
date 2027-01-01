# Dive Hub Player

A lightweight, native Android local music and video player inspired by classic desktop media players. Android 8.0 (API 26) or later; target Android 15 (API 35). No network permission, ads, accounts, or external runtime packages. Interface language: English. Expanded playlist with compact top controls, two-line song titles, on-demand FIND and VOL / MIX panels. Marine-navy metallic skin with gold and teal highlights, selected-row accent, seven-segment elapsed display, green-on-black playlist, separate play and pause keys, volume control, no equalizer panel.

## Use
1. Install the signed APK and allow access to audio and video. On Android 14+ choose full video access if you want to scan all videos.
2. Select Music or Video, then tap a file. Search, seek, previous/next, shuffle, repeat-one and Stop are available. Scan refreshes the device's MediaStore index; Access requests media permission again. Files hidden from Android's system media index are not listed.
3. Tap the video or FULLSCREEN to expand. Portrait media opens in portrait and landscape media in landscape, using embedded rotation metadata when available. The image is aspect-fit without cropping. Tap the video to show or hide controls; while playing they auto-hide after 3.5 seconds. Use −10/+10, play/pause, stop, previous/next, seek, or the top-right exit button. Android Back also exits full screen. Audio continues while the screen is locked, including audio from video. Android system notification and lock screen provide transport controls; Samsung Now Bar size is controlled by the operating system. Tap the left icon or empty area of the bar to expand on supported One UI versions. Stop ends the playback service.
4. Supported file formats depend on the Android device's installed media decoders (e.g. MP3, AAC, WAV, FLAC, MP4).

## Build
Set ANDROID_JAR to API 35 android.jar, ANDROID_BUILD_TOOLS to the Android SDK build-tools 35 directory. Java 21 was used for building; set ECJ_JAR to Eclipse ECJ 3.40.0 or use a JDK with javac. Run ./build-apk.sh on Linux with zip, Java and Android tools. This script uses aapt2, D8, zipalign and apksigner directly. The signing key is not included in this source archive; retain your own keystore for subsequent upgrades. A newly generated key cannot update an existing installation signed by a different key.

## Verification
- Compiled resources, Java classes and DEX against API 35.
- 5,849 deterministic Java checks for queue navigation, shuffle, previous threshold, search, duration formatting, rotated video dimensions, orientation, aspect-fit and relative seeking (tests/).
- APK ZIP integrity, zipalign, manifest permissions and service type, and signing scheme v2/v3 verified.
- MediaStore, background/lock-screen playback and layout still require physical Android-device testing; no emulator or connected Android device was available.
