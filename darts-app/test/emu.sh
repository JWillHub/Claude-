#!/usr/bin/env bash
# Installs the APK on the emulator, opens it, starts a game and taps the bull. Screenshots go to shots/.
set -x
mkdir -p shots
adb install -r darts.apk
adb shell am start -n io.github.jwillhub.darts/.MainActivity
sleep 12
adb exec-out screencap -p > shots/emu-1-setup.png
read W H < <(adb shell wm size | tail -1 | sed 's/.*: //; s/x/ /')
adb shell input tap $((W/2)) $((H*95/100))
sleep 3
adb exec-out screencap -p > shots/emu-2-game.png
adb shell input tap $((W/2)) $((H*52/100))
sleep 2
adb exec-out screencap -p > shots/emu-3-dart.png
adb shell dumpsys package io.github.jwillhub.darts | grep -E "versionName|VIBRATE" | head
true
