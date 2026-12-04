#!/usr/bin/env bash
# Installs the APK on the emulator, opens the app and a channel, and saves screenshots
# and the crash log. Fails if the app crashed.
APK="$1"
mkdir -p test-output
adb install -r "$APK"
adb logcat -c
adb shell am start -W -n com.albin.iptv/.MainActivity
sleep 25
adb exec-out screencap -p > test-output/1-main.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml test-output/ui.xml >/dev/null 2>&1
# Open the first channel card, if one is on screen.
BOUNDS=$(grep -o 'resource-id="com.albin.iptv:id/name"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' test-output/ui.xml 2>/dev/null | head -1 | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]')
echo "Main screen: $(adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity')"
echo "Texts on screen: $(grep -o 'text="[^"]*"' test-output/ui.xml 2>/dev/null | head -15 | tr '\n' ' ')"
[ -s test-output/ui.xml ] || echo "Screen dump failed: $(adb shell uiautomator dump /sdcard/ui.xml 2>&1 | head -2)"
echo "Channel cards found: $(grep -o 'com.albin.iptv:id/name' test-output/ui.xml 2>/dev/null | wc -l)"
if [ -n "$BOUNDS" ]; then
  read X1 Y1 X2 Y2 <<<"$(echo "$BOUNDS" | tr -c '0-9' ' ')"
  adb shell input tap $(( (X1 + X2) / 2 )) $(( (Y1 + Y2) / 2 ))
  sleep 20
  echo "After tapping a channel: $(adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity')"
  adb exec-out screencap -p > test-output/2-player.png
  adb shell input keyevent KEYCODE_BACK
  sleep 3
fi
adb exec-out screencap -p > test-output/3-after.png
adb logcat -d > test-output/logcat.txt
adb logcat -d -b crash > test-output/crash.txt
echo "---- crash log ----"
cat test-output/crash.txt
echo "---- app errors ----"
grep -E "AndroidRuntime|com.albin.iptv" test-output/logcat.txt | grep -iE "exception|error|fatal" | head -40
if grep -q "com.albin.iptv" test-output/crash.txt; then
  echo "APP CRASHED:"
  cat test-output/crash.txt
  exit 1
fi
echo "No crash."
