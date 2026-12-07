#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK_DEBUG="${ROOT_DIR}/app/build/outputs/apk/debug/app-debug.apk"
APK_RELEASE="${ROOT_DIR}/app/build/outputs/apk/release/app-release.apk"
APK="${1:-}"

if [[ -z "$APK" ]]; then
  if [[ -f "$APK_RELEASE" ]]; then
    APK="$APK_RELEASE"
  elif [[ -f "$APK_DEBUG" ]]; then
    APK="$APK_DEBUG"
  else
    echo "APK not found. Building release APK first..."
    (cd "$ROOT_DIR" && ./gradlew assembleRelease)
    APK="$APK_RELEASE"
  fi
fi

echo "Using APK: $APK"

if command -v waydroid >/dev/null 2>&1 && waydroid status 2>/dev/null | grep -q "Session:.*RUNNING"; then
  echo "[Waydroid] Installing $APK..."
  waydroid app install "$APK"
  echo "[Waydroid] Launching com.lesonos.launcher..."
  waydroid app launch com.lesonos.launcher || true
fi

if command -v adb >/dev/null 2>&1; then
  DEVICES=$(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  if [[ -n "$DEVICES" ]]; then
    for DEV in $DEVICES; do
      echo "[ADB:$DEV] Installing $APK..."
      adb -s "$DEV" install -r "$APK"
      adb -s "$DEV" shell am start -n com.lesonos.launcher/.MainActivity
    done
  else
    echo "[ADB] No authorized USB/Wi-Fi devices currently connected."
    echo "      Подключите телефон/планшет по USB с включённой Отладкой по USB и выполните:"
    echo "      adb install -r \"$APK\""
  fi
fi
