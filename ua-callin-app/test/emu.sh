#!/usr/bin/env bash
# Installs the APK on the emulator and opens it. Screenshots go to shots/.
set -x
mkdir -p shots
adb install -r ua-callin.apk
adb shell am start -n io.github.jwillhub.uacallin/.MainActivity
sleep 12
adb exec-out screencap -p > shots/emu-1-open.png
adb shell dumpsys package io.github.jwillhub.uacallin | grep -E "versionName" | head
true
