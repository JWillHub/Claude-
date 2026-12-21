"""Runs on the emulator: sets the app up, puts the widget on the Home screen, taps it, checks that voice was pressed."""
import os, re, subprocess, sys, time
os.makedirs('shots', exist_ok=True)
def sh(*a): return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True).stdout
def shot(n): open(f'shots/{n}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def tap(words, tries=8):
    for _ in range(tries):
        sh('uiautomator', 'dump', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
        for w in words:
            for node in re.findall(r'<node [^>]*>', x):
                if f'text="{w}"' in node or f'content-desc="{w}"' in node:
                    a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
                    sh('input', 'tap', str((a + c) // 2), str((b + d) // 2)); return True
        time.sleep(1.5)
    print('not on screen:', words, re.findall(r'(?:text|content-desc)="([^"]+)"', x)); return False
def log(): return sh('logcat', '-d', '-s', 'Stub:I', 'Talk:I')
def voice(name):
    end = time.time() + 14
    while time.time() < end and 'VOICE STARTED' not in log(): time.sleep(.5)
    time.sleep(1); l = log(); print(name, l); shot(name)
    return l.count('VOICE STARTED') == 1 and 'WRONG' not in l and 'claude.ai/new' in l
P = 'io.github.jwillhub.talk'; S = f'{P}/{P}.PressService'; ok = {}
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(4); shot('1-setup')
sh('settings', 'put', 'secure', 'enabled_accessibility_services', S); sh('settings', 'put', 'secure', 'accessibility_enabled', '1')
sh('input', 'keyevent', 'HOME'); time.sleep(2)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(3); shot('2-ready')
ok['pin'] = tap(['Add to Home screen']) and tap(['Add to home screen', 'Add automatically', 'ADD AUTOMATICALLY', 'Add'])
time.sleep(3); sh('input', 'keyevent', 'HOME'); time.sleep(3); shot('3-home')
sh('logcat', '-c')
ok['tap'] = tap(['Start a live voice chat with Claude'], 3)
ok['widget starts voice, cold'] = voice('4-voice')
sh('input', 'keyevent', 'HOME'); time.sleep(3); sh('logcat', '-c')
tap(['Start a live voice chat with Claude'], 3)
ok['widget starts voice, again'] = voice('5-voice-again')
# with no tap on Talk, nothing may be pressed
sh('input', 'keyevent', 'HOME'); time.sleep(1); sh('logcat', '-c')
sh('am', 'start', '-n', 'com.anthropic.claude/stub.Stub'); time.sleep(6)
ok['idle without a tap'] = 'STARTED' not in log()
# without access, the widget leads to the setup screen
sh('settings', 'put', 'secure', 'enabled_accessibility_services', '""'); sh('input', 'keyevent', 'HOME'); time.sleep(2); sh('logcat', '-c')
tap(['Start a live voice chat with Claude'], 3); time.sleep(3); shot('6-off')
ok['leads to setup'] = 'talk/.MainActivity' in sh('dumpsys activity activities | grep -i ResumedActivity')
sh('am', 'start', '-n', 'com.anthropic.claude/stub.Sizes'); time.sleep(3); shot('7-sizes')
print(ok); sys.exit(0 if all(ok.values()) else 1)
