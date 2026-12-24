#!/usr/bin/env bash
# Starts a clean emulator without a network and runs every test on it.
#
#   e2e/jalankan.sh <android api> <folder with the APKs> <folder for the results> [part]
#
# CI runs the parts 1 to 5 side by side, because one after the other they take most of an hour. Without a part, all of them run.
# Needs a Linux machine with KVM and the Android SDK, which is what GitHub's runners are.
set -uo pipefail

API="$1"
APKS="$2"
OUT="$3"
PART="${4:-}"
[[ "$PART" =~ ^[1-5]?$ ]] || { echo "There is no part $PART"; exit 1; }
APP=com.ryhandd.searchscreenshot
IMAGE="system-images;android-$API;google_apis;x86_64"
export ANDROID_USER_HOME="$HOME/.android" ANDROID_AVD_HOME="$HOME/.android/avd"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
mkdir -p "$OUT" "$ANDROID_AVD_HOME"
FAILED=0

say() { echo; echo "== $*"; }
row() { echo "| $API | $1 | $2 | $3 |" | tee -a "$OUT/ringkasan.md"; }
part() { [ -z "$PART" ] || [ "$PART" = "$1" ]; }

# Waits until Android has started completely, but not forever.
wait_for_boot() {
  timeout 120 adb wait-for-device
  for _ in $(seq 150); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 2
  done
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != 1 ]; then
    tail -30 "$OUT/emulator.txt"
    row emulator "" "**TIDAK MENYALA**"
    exit 1
  fi
  adb root >/dev/null
  sleep 3
  timeout 60 adb wait-for-device
  sleep 10 # the media store and the launcher follow a little later
  adb shell input keyevent WAKEUP
  adb shell wm dismiss-keyguard
}

# Runs tests and writes one table row for each of them.
run() {
  local title="$1" runner="$2"
  shift 2
  local log="$OUT/$title.txt"
  say "$title"
  timeout 1500 adb shell am instrument -w -r "$@" "$runner" </dev/null | tr -d '\r' >"$log"
  awk -v api="$API" '
    /^INSTRUMENTATION_STATUS: class=/ { class = $0; sub(/.*\./, "", class) }
    /^INSTRUMENTATION_STATUS: test=/ { test = $0; sub(/.*test=/, "", test) }
    /^INSTRUMENTATION_STATUS_CODE: / && $2 != 1 {
      result = $2 == 0 ? "lolos" : ($2 == -3 || $2 == -4) ? "dilewati" : "**GAGAL**"
      printf "| %s | %s | %s | %s |\n", api, class, test, result
    }' "$log" | tee -a "$OUT/ringkasan.md"
  # A crash ends the run early, so a clean end has to be there as well, and at least one real result.
  if ! grep -q '^INSTRUMENTATION_CODE: -1' "$log" || grep -qE '^INSTRUMENTATION_STATUS_CODE: -[12]$' "$log" ||
    ! grep -q '^INSTRUMENTATION_STATUS_CODE: 0' "$log"; then
    FAILED=1
    row "$title" "" "**ADA YANG GAGAL**"
    grep -A 12 -E '^INSTRUMENTATION_(STATUS: stack|RESULT)' "$log" | head -150
  fi
}

say "Memasang Android $API"
yes 2>/dev/null | sdkmanager --licenses >/dev/null
sdkmanager emulator platform-tools "$IMAGE" >"$OUT/sdkmanager.txt" 2>&1
[ -d "$ANDROID_HOME/system-images/android-$API/google_apis/x86_64" ] || { tail -20 "$OUT/sdkmanager.txt"; exit 1; }
echo no | avdmanager create avd --force --name uji --package "$IMAGE" --device pixel_6 || exit 1

say "Menyalakan emulator"
emulator -avd uji -no-window -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -camera-back none -camera-front none \
  -memory 4096 -cores 4 -timezone Asia/Makassar >"$OUT/emulator.txt" 2>&1 &
wait_for_boot
echo "Android $(adb shell getprop ro.build.version.release), $(adb shell getprop ro.build.fingerprint)"

# From here on the phone has no connection at all. Everything has to work like that.
adb shell svc wifi disable
adb shell svc data disable
adb shell svc power stayon true
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb logcat -G 16M
adb logcat >"$OUT/logcat.txt" 2>/dev/null &

if part 1; then
  say "Mesin: baca teks, database, izin"
  adb install -r "$APKS/app-debug.apk" && adb install -r "$APKS/app-debug-androidTest.apk" || exit 1
  run mesin "$APP.test/androidx.test.runner.AndroidJUnitRunner"
  adb uninstall "$APP.test" >/dev/null
  adb uninstall "$APP" >/dev/null
fi

say "Fitur, lewat APK rilis"
adb install "$APKS/app-release.apk" && adb install "$APKS/e2e-release.apk" || exit 1

# The tests ask for a finger through the log, and this loop puts it on the sensor.
adb logcat -T 1 -s SSS-JARI:I 2>/dev/null | while read -r line; do
  case "$line" in
    *"jari "[0-9]*)
      finger="$(tr -dc '0-9' <<<"${line##*jari }")"
      adb emu finger touch "$finger" </dev/null >/dev/null
      sleep 0.7
      adb emu finger remove "$finger" </dev/null >/dev/null
      ;;
  esac
done &

RUNNER="$APP.e2e/androidx.test.runner.AndroidJUnitRunner"
classes=()
part 1 && classes+=(FirstStartTest SearchTest FilterTest DetailTest BackgroundTest)
part 2 && classes+=(LongScanTest)
part 3 && classes+=(LockTest LooksTest)
part 4 && classes+=(PickTest SwipeTest CopyTest CoverTest)
part 5 && classes+=(HistoryTest FolderTest ReceiveTest CleanupTest ThemeTest)
for class in "${classes[@]}"; do
  run "$class" "$RUNNER" -e class "$APP.e2e.$class"
done

# What the OCR made of the samples, to look up a word that was not found.
adb pull "/data/data/$APP/databases" "$OUT/database" >/dev/null

if part 3; then
  say "Restart HP, aplikasi tidak dibuka lagi"
  adb shell "locksettings clear --old 1234; am force-stop $APP; rm -f /data/data/$APP/shared_prefs/lock.xml"
  adb shell am start -W -n "$APP/.ui.MainActivity" >/dev/null
  sleep 8
  adb shell input keyevent HOME
  sleep 2
  # The way the power menu does it. `adb reboot` is more like pulling the battery: Android forgets that the app was ever used.
  adb shell setprop debug.sss.before 1
  timeout 60 adb shell svc power reboot </dev/null
  for _ in $(seq 60); do
    [ "$(timeout 5 adb shell getprop debug.sss.before 2>/dev/null </dev/null | tr -d '\r')" = 1 ] || break
    sleep 1
  done
  wait_for_boot
  adb shell setprop debug.sss.restarted 1
  adb logcat >>"$OUT/logcat.txt" 2>/dev/null &
  run setelah-restart "$RUNNER" -e class "$APP.e2e.BackgroundTest#keepsWatchingAfterARestartOfThePhone"

  say "APK rilis untuk HP (ARM), dijalankan lewat penerjemah milik Android"
  adb uninstall "$APP" >/dev/null
  if [ "$API" = 30 ]; then
    # Its translator crashes by itself on the arithmetic mode of the text recognition: "CHECK failed" in Arm64WriteToFpcr.
    row "APK ARM" "" "dilewati, penerjemah ARM di emulator Android 11 rusak"
  elif adb install "$APKS/app-release-arm.apk"; then
    run apk-arm "$RUNNER" -e class "$APP.e2e.SearchTest#findsWhatIsTyped,$APP.e2e.SearchTest#marksTheRightSpotOnTheScreenshot"
  else
    row "APK ARM" "" "dilewati, emulator ini tidak bisa"
  fi
fi

if part 4; then
  say "Update dari versi yang sudah dirilis"
  adb uninstall "$APP" >/dev/null
  if [ "$API" = 30 ]; then
    row UpdateTest "" "dilewati, penerjemah ARM di emulator Android 11 rusak"
  elif adb install "$APKS/app-lama-arm.apk"; then
    run sebelum-update "$RUNNER" -e class "$APP.e2e.UpdateTest#lastReleaseIsInUse"
    if adb install -r "$APKS/app-release-arm.apk"; then
      run sesudah-update "$RUNNER" -e class "$APP.e2e.UpdateTest#thisVersionGoesOnFromThere"
    else
      FAILED=1
      row UpdateTest "" "**TIDAK BISA DIPASANG DI ATAS VERSI LAMA**"
    fi
  else
    FAILED=1
    row UpdateTest "" "**VERSI LAMA TIDAK BISA DIPASANG**"
  fi
fi

say "Mengambil hasil"
adb pull "/data/media/0/Android/data/$APP.e2e/files/hasil" "$OUT/gambar" >/dev/null
CRASHES="$(grep -E -A 25 "FATAL EXCEPTION|ANR in $APP( |\$)|>>> $APP <<<" "$OUT/logcat.txt")"
if grep -qE "Process: $APP,|ANR in $APP( |\$)|>>> $APP <<<" <<<"$CRASHES"; then
  row aplikasi "" "**CRASH, lihat logcat.txt**"
  head -80 <<<"$CRASHES"
  FAILED=1
fi
adb emu kill >/dev/null 2>&1
exit $FAILED
