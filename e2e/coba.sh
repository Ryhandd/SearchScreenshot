#!/usr/bin/env bash
# Temporary: measures how well the text recognition reads at different sizes.
#   e2e/coba.sh <android api> <folder with the APKs> <folder for the results>
set -uo pipefail

API="$1"
APKS="$2"
OUT="$3"
APP=com.ryhandd.searchscreenshot
IMAGE="system-images;android-$API;google_apis;x86_64"
export ANDROID_USER_HOME="$HOME/.android" ANDROID_AVD_HOME="$HOME/.android/avd"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
mkdir -p "$OUT" "$ANDROID_AVD_HOME"

yes 2>/dev/null | sdkmanager --licenses >/dev/null
sdkmanager emulator platform-tools "$IMAGE" >/dev/null 2>&1
echo no | avdmanager create avd --force --name uji --package "$IMAGE" --device pixel_6 || exit 1
emulator -avd uji -no-window -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -camera-back none -camera-front none \
  -memory 4096 -cores 4 >"$OUT/emulator.txt" 2>&1 &
timeout 120 adb wait-for-device
for _ in $(seq 150); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
  sleep 2
done
sleep 10

adb install -r "$APKS/app-debug.apk" && adb install -r "$APKS/app-debug-androidTest.apk" || exit 1
adb push e2e/contoh /data/local/tmp/ >/dev/null
adb shell chmod -R a+rX /data/local/tmp/contoh
timeout 1500 adb shell am instrument -w -r -e class "$APP.OcrTrial" "$APP.test/androidx.test.runner.AndroidJUnitRunner" </dev/null | tr -d '\r' | tee "$OUT/coba.txt"
adb root >/dev/null
sleep 3
timeout 60 adb wait-for-device
adb pull "/data/media/0/Android/data/$APP/files/coba.tsv" "$OUT/coba.tsv"
adb emu kill >/dev/null 2>&1
grep -q '^INSTRUMENTATION_STATUS_CODE: 0' "$OUT/coba.txt"
