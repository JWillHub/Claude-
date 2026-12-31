#!/usr/bin/env bash
# Installs the APK on the emulator, opens it, starts a game and taps the bull. Screenshots go to shots/.
set -x
mkdir -p shots
adb install -r darts.apk
adb shell am start -n io.github.jwillhub.darts/.MainActivity
sleep 12
adb exec-out screencap -p > shots/emu-1-home.png
read W H < <(adb shell wm size | tail -1 | sed 's/.*: //; s/x/ /')
# tap a button by its text, found in the screen's accessibility tree; fall back to a spot on screen
tapText() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  local b; b=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -m1 -E "(text|content-desc)=\"$1" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  if [ -n "$b" ]; then set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); else adb shell input tap $2 $3; fi
}
tapText "Play a game" $((W/2)) $((H*24/100))
sleep 3
adb exec-out screencap -p > shots/emu-2-setup.png
tapText "Start game" $((W/2)) $((H*93/100))
sleep 3
adb exec-out screencap -p > shots/emu-2b-game.png
adb shell input tap $((W/2)) $((H*52/100))
sleep 2
adb exec-out screencap -p > shots/emu-3-dart.png
adb shell dumpsys package io.github.jwillhub.darts | grep -E "versionName|VIBRATE" | head
true
