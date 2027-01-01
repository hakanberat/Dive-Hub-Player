#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_JAR:?Set ANDROID_JAR to API 35 android.jar}"
WORK="$(mktemp -d)"
trap 'rm -rf -- "$WORK"' EXIT
SOURCES=("$ROOT/app/src/main/java/com/hbd/divehubplayer/PlaybackRules.java" "$ROOT/app/src/main/java/com/hbd/divehubplayer/MediaItem.java" "$ROOT/tests/com/hbd/divehubplayer/RulesTest.java")
if [[ -n "${ECJ_JAR:-}" ]]; then
    java -jar "$ECJ_JAR" -1.8 -nowarn -classpath "$SDK" -d "$WORK" "${SOURCES[@]}"
else
    javac --release 8 -classpath "$SDK" -d "$WORK" "${SOURCES[@]}"
fi
java -cp "$WORK:$SDK" com.hbd.divehubplayer.RulesTest
