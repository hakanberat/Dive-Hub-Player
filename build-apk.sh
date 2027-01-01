#!/usr/bin/env bash
set -euo pipefail
# SDK platform 35, build-tools 35, and Eclipse ECJ (or javac) are required.
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_JAR:?Set ANDROID_JAR to API 35 android.jar}"
BT="${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the build-tools directory}"
OUT="${OUT_DIR:-$ROOT/build}"
MAIN="$ROOT/app/src/main"
mkdir -p "$OUT"/{generated,classes,dex}
rm -f "$OUT"/{resources.zip,base.apk,unaligned.apk,aligned.apk,DiveHubPlayer.apk}
"$BT/aapt2" compile --dir "$MAIN/res" -o "$OUT/resources.zip"
"$BT/aapt2" link -I "$SDK" --manifest "$MAIN/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 35 --java "$OUT/generated" -o "$OUT/base.apk" "$OUT/resources.zip"
find "$MAIN/java" "$OUT/generated" -name '*.java' > "$OUT/sources.txt"
if [[ -n "${ECJ_JAR:-}" ]]; then java -jar "$ECJ_JAR" -1.8 -nowarn -classpath "$SDK" -d "$OUT/classes" @"$OUT/sources.txt"
else javac --release 8 -classpath "$SDK" -d "$OUT/classes" @"$OUT/sources.txt"; fi
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --min-api 26 --lib "$SDK" --output "$OUT/dex" @"$OUT/classes.txt"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex"; zip -q "$OUT/unaligned.apk" classes*.dex)
"$BT/zipalign" -f -P 16 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
KEY="${KEYSTORE:-$OUT/debug.keystore}"
if [[ ! -f "$KEY" ]]; then keytool -genkeypair -keystore "$KEY" -storepass android -alias androiddebugkey -keypass android -dname "CN=Dive Hub Player, O=Personal Android, C=TR" -keyalg RSA -keysize 2048 -validity 10000; fi
"$BT/apksigner" sign --ks "$KEY" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$OUT/DiveHubPlayer.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/DiveHubPlayer.apk"
