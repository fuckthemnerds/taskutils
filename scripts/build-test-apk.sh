#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="$ROOT_DIR/release-out"

VERSION="$(sed -n 's/.*versionName *= *"\([^"]*\)".*/\1/p' "$ROOT_DIR/androidApp/build.gradle.kts" | head -n 1)"
if [[ -z "$VERSION" ]]; then
  echo "Could not read versionName from androidApp/build.gradle.kts" >&2
  exit 1
fi

echo "Building signed test APK (staging) for TaskUtil v${VERSION}-test..."
bash "$ROOT_DIR/scripts/nix-gradle.sh" :androidApp:assembleStaging

APK_DIR="$ROOT_DIR/androidApp/build/outputs/apk/staging"
RAW_APK="$(find "$APK_DIR" -maxdepth 2 -name '*.apk' | sort | head -n 1)"
if [[ -z "$RAW_APK" ]]; then
  echo "No APK found under $APK_DIR" >&2
  exit 1
fi

mkdir -p "$OUT_DIR"
OUT_APK="$OUT_DIR/tasks-v${VERSION}-test-android.apk"
cp -f "$RAW_APK" "$OUT_APK"

nix develop "$ROOT_DIR" --command bash -c '
  set -euo pipefail
  bt_dir="$(ls -1d "$ANDROID_HOME"/build-tools/* | sort | tail -n 1)"
  "$bt_dir/apksigner" verify --print-certs "$1"
' -- "$OUT_APK"

echo ""
echo "Signed test APK ready: release-out/tasks-v${VERSION}-test-android.apk"
echo "Install side-by-side with: adb install -r release-out/tasks-v${VERSION}-test-android.apk"
