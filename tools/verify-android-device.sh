#!/usr/bin/env bash
set -euo pipefail

# This entry point runs on the fresh emulator used by CI.
apk=${1:?missing preview APK path}
package=game.jinghua.app
mkdir -p dist
trap 'adb logcat -d -t 1600 > dist/ANDROID-LOGCAT.txt || true' EXIT

(cd dist && sha256sum -c SHA256SUMS.txt)
adb install -r "$apk"
adb shell am start -W -n "$package/.MainActivity" | tee dist/PREVIEW-START.txt
grep -q 'Status: ok' dist/PREVIEW-START.txt
adb shell uiautomator dump /sdcard/jinghua-preview.xml
adb shell cat /sdcard/jinghua-preview.xml | grep -F '创建人物与世界' > /dev/null
adb shell am force-stop "$package"
bash build-apk.sh --device-only
