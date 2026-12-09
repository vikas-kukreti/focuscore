#!/usr/bin/env bash
# Android emulator smoke test.
#
# Runs inside the reactivecircus/android-emulator-runner script step, with adb
# already pointed at the booted emulator.
#
# Under QEMU TCG the system server occasionally ANRs while the (emulated) device
# is still settling. The dialog belongs to the platform, not FocusCore, so it is
# dismissed before the assertions run. The assertions themselves are strict: a
# crash, a missing activity, or a UI that does not render the app's real text
# fails the job.

set -euo pipefail

APK="${1:-apk/app-release.apk}"
PKG="com.focuscore"

dump_ui() {
  local out="$1"
  rm -f "$out"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/ui.xml > "$out" 2>/dev/null || true
}

# Tap the "Wait" button of an ANR dialog ("… isn't responding"), if present.
# Returns 0 when a dialog was dismissed, 1 when there was nothing to dismiss.
dismiss_anr() {
  local xml="ui-anr.xml"
  dump_ui "$xml"
  python3 - "$xml" <<'PY'
import re, subprocess, sys
path = sys.argv[1]
try:
    xml = open(path, encoding="utf-8", errors="replace").read()
except OSError:
    sys.exit(1)
if "isn&#x27;t responding" not in xml and "isn't responding" not in xml:
    sys.exit(1)
# Prefer the "Wait" action so the platform keeps running; fall back to any button.
for label in ("Wait", "Close app"):
    for m in re.finditer(r'<node[^>]*text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % label, xml):
        x1, y1, x2, y2 = map(int, m.groups())
        subprocess.run(["adb", "shell", "input", "tap",
                        str((x1 + x2) // 2), str((y1 + y2) // 2)], check=False)
        sys.exit(0)
sys.exit(1)
PY
}

settle_ui() {
  # Bounded: dismiss at most 5 stacked system dialogs, then continue to the
  # assertions (which fail loudly if the app still is not on screen).
  for _ in 1 2 3 4 5; do
    if ! dismiss_anr; then
      return 0
    fi
    sleep 5
  done
}

restart_app() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity"
  sleep 60
  settle_ui
}

assert_app_ui() {
  local xml="$1"
  # Assert on stable text that only renders when Compose has drawn the real
  # shell: the drawer menu affordance, the Today top bar, the empty state,
  # and the phone bottom navigation bar.
  for needle in "Open navigation menu" "Today" "No tasks scheduled today" "Tasks" "Calendar" "Pomodoro" "Settings"; do
    if ! grep -q "\"$needle\"" "$xml"; then
      echo "::error::$needle missing from $xml (app UI did not render)"
      head -c 2000 "$xml" || true
      exit 1
    fi
  done
}

assert_drawer_ui() {
  local xml="$1"
  # The drawer provides Today, Inbox, Completed, search, and timer/sync status.
  for needle in "FocusCore" "Today" "Inbox" "Completed"; do
    if ! grep -q "\"$needle\"" "$xml"; then
      echo "::error::$needle missing from $xml (navigation drawer did not render)"
      head -c 2000 "$xml" || true
      exit 1
    fi
  done
}

open_drawer() {
  # The hamburger button is at the top-left; tapping its center avoids
  # depending on a particular uiautomator resource-id.
  adb shell input tap 30 32
  sleep 2
}

close_drawer() {
  adb shell input keyevent 4
  sleep 1
}

echo "abi: $(adb shell getprop ro.product.cpu.abi)"

# The package verifier can exceed its one-minute limit on TCG and fail the
# install before the app ever launches. This validates the adb transfer, not the
# app signature, so disable it explicitly rather than retrying the install.
adb shell settings put global verifier_verify_adb_installs 0
adb shell settings put global package_verifier_enable 0
adb shell settings put secure install_non_market_apps 1
sleep 30
adb install -r -g "$APK"

adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 2147483647
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

adb logcat -c
restart_app
adb logcat -d > logcat.txt

adb shell pidof "$PKG" || echo APP_NOT_RUNNING
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" || true
if grep -A 80 -B 5 "FATAL EXCEPTION" logcat.txt; then
  echo "::error::FocusCore crashed on launch"
  exit 1
fi
adb shell pidof "$PKG"
adb shell dumpsys activity activities | grep -q "topResumedActivity=.*$PKG"

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
settle_ui
dump_ui ui-light.xml
assert_app_ui ui-light.xml
open_drawer
dump_ui ui-light-drawer.xml
assert_drawer_ui ui-light-drawer.xml
close_drawer
mkdir -p screenshots
adb shell screencap -p /sdcard/today-light.png
adb pull /sdcard/today-light.png screenshots/today-light.png

adb shell cmd uimode night yes
restart_app
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
settle_ui
dump_ui ui-dark.xml
assert_app_ui ui-dark.xml
open_drawer
dump_ui ui-dark-drawer.xml
assert_drawer_ui ui-dark-drawer.xml
close_drawer
adb shell screencap -p /sdcard/today-dark.png
adb pull /sdcard/today-dark.png screenshots/today-dark.png
adb shell cmd uimode night no

echo "smoke test passed"
