#!/usr/bin/env bash
set -euo pipefail
# SDK platform 35, build-tools 35, and Eclipse ECJ (or javac) are required.
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_JAR:?Set ANDROID_JAR to API 35 android.jar}"
BT="${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the build-tools directory}"
OUT="${OUT_DIR:-$ROOT/build}"
MAIN="$ROOT/app/src/main"
mkdir -p "$OUT"
OUT="$(cd "$OUT" && pwd)"
# Never mix generated code or DEX files from successive builds.
WORK="$(mktemp -d "$OUT/.build-XXXXXX")"
trap 'rm -rf -- "$WORK"' EXIT
mkdir -p "$WORK"/{generated,classes,dex}
"$BT/aapt2" compile --dir "$MAIN/res" -o "$WORK/resources.zip"
"$BT/aapt2" link -I "$SDK" --manifest "$MAIN/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 35 --java "$WORK/generated" -o "$WORK/base.apk" "$WORK/resources.zip"
mapfile -d '' -t sources < <(find "$MAIN/java" "$WORK/generated" -name '*.java' -print0 | sort -z)
if [[ -n "${ECJ_JAR:-}" ]]; then java -jar "$ECJ_JAR" -1.8 -nowarn -classpath "$SDK" -d "$WORK/classes" "${sources[@]}"
else javac --release 8 -classpath "$SDK" -d "$WORK/classes" "${sources[@]}"; fi
mapfile -d '' -t classes < <(find "$WORK/classes" -name '*.class' -print0 | sort -z)
"$BT/d8" --min-api 26 --lib "$SDK" --output "$WORK/dex" "${classes[@]}"
cp "$WORK/base.apk" "$WORK/unaligned.apk"
(cd "$WORK/dex"; zip -q "$WORK/unaligned.apk" classes*.dex)
"$BT/zipalign" -f -P 16 4 "$WORK/unaligned.apk" "$WORK/aligned.apk"
if [[ "${BUILD_UNSIGNED:-0}" == 1 ]]; then
    mv "$WORK/aligned.apk" "$OUT/DiveHubPlayer-unsigned.apk"
    printf 'Built unsigned APK: %s\n' "$OUT/DiveHubPlayer-unsigned.apk"
    exit 0
fi
KEY="${KEYSTORE:-$OUT/debug.keystore}"
if [[ ! -f "$KEY" ]]; then
    if [[ -n "${KEYSTORE:-}" ]]; then printf 'Signing keystore does not exist: %s\n' "$KEY" >&2; exit 1; fi
    keytool -genkeypair -keystore "$KEY" -storepass android -alias androiddebugkey -keypass android -dname "CN=Dive Hub Player, O=Personal Android, C=TR" -keyalg RSA -keysize 2048 -validity 10000
fi
"$BT/apksigner" sign --ks "$KEY" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$OUT/DiveHubPlayer.apk" "$WORK/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/DiveHubPlayer.apk"
