#!/usr/bin/env bash
# Installs the APK on the emulator, opens it, then opens Add client and taps First name to check the
# keyboard doesn't cover it. Screenshots go to shots/.
set -x
mkdir -p shots
adb install -r ua-callin.apk
adb shell am start -n io.github.jwillhub.uacallin/.MainActivity
sleep 12
adb exec-out screencap -p > shots/emu-1-open.png
# tap a node on screen by its text, using the accessibility tree
tapText() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY'
import re,sys,subprocess
t=sys.argv[1];x=open('ui.xml',encoding='utf-8').read()
for m in re.finditer(r'<node [^>]*>',x):
    n=m.group(0)
    if re.search(r'(text|content-desc|hint)="[^"]*'+re.escape(t),n):
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
        if b:
            a=list(map(int,b.groups()));subprocess.run(['adb','shell','input','tap',str((a[0]+a[2])//2),str((a[1]+a[3])//2)]);print('tapped',t,a);break
else: print('not found',t)
PY
}
tapText "Wait"; sleep 2   # an emulator "isn't responding" box can cover the app
tapText "Clients"; sleep 2
tapText "+ Add client"; sleep 2
adb exec-out screencap -p > shots/emu-2-add.png
tapText "First name"; sleep 3
adb exec-out screencap -p > shots/emu-3-keyboard.png
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 1
tapText "Done"; sleep 2
tapText "Settings"; sleep 2
tapText "Blue glass"; sleep 1
tapText "Home"; sleep 2
adb exec-out screencap -p > shots/emu-4-glass.png
tapText "Settings"; sleep 2
tapText "Friendly"; sleep 1
tapText "Home"; sleep 2
adb exec-out screencap -p > shots/emu-5-friendly.png
tapText "Settings"; sleep 2
tapText "Dark mode"; sleep 2
adb exec-out screencap -p > shots/emu-6-dark-settings.png
tapText "Blue glass"; sleep 1
tapText "Home"; sleep 2
adb exec-out screencap -p > shots/emu-7-dark-glass.png
adb shell dumpsys package io.github.jwillhub.uacallin | grep -E "versionName" | head
true
