"""Runs on the emulator: sets the app up, puts the widget on the Home screen, taps it, checks that voice was pressed."""
import os, re, subprocess, sys, time
os.makedirs('shots', exist_ok=True)
P = 'io.github.jwillhub.talk'
def sh(*a): return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True).stdout
def shot(n): open(f'shots/{n}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def screen():
    for _ in range(6): # a failed dump must not leave an old screen behind
        sh('rm', '-f', '/sdcard/u.xml'); sh('uiautomator', 'dump', '--windows', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
        if '<node' in x: return x
        time.sleep(1.5)
    return ''
def tap(words, tries=8, off=''):
    for _ in range(tries):
        x = screen()
        for w in words:
            for node in re.findall(r'<node [^>]*>', x):
                if off and f'package="{off}"' in node: continue
                if f'text="{w}"' in node or f'content-desc="{w}"' in node:
                    a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
                    sh('input', 'tap', str((a + c) // 2), str((b + d) // 2)); return True
        time.sleep(1.5)
    print('not on screen:', words, re.findall(r'(?:text|content-desc)="([^"]+)"', x)); return False
def home():
    for _ in range(6):
        sh('input', 'keyevent', 'HOME'); time.sleep(2.5)
        if 'auncher' in sh('dumpsys activity activities | grep -i ResumedActivity'): return True
    print('not home', sh('dumpsys activity activities | grep -i ResumedActivity')); return False
def widget():
    # the launcher may have put it on the second page
    if not home(): return False
    if tap(['Start a live voice chat with Claude'], 1, off=P): return True
    sh('input', 'swipe', '900', '1300', '150', '1300', '200'); time.sleep(2)
    return tap(['Start a live voice chat with Claude'], 3, off=P)
def box():
    m = re.search(r'content-desc="Start a live voice chat with Claude"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen())
    return [int(v) for v in m.groups()] if m else None
def log(): return sh('logcat', '-d', '-s', 'Stub:I', 'Talk:I')
def voice(name):
    end = time.time() + 14
    while time.time() < end and 'VOICE STARTED' not in log(): time.sleep(.5)
    time.sleep(1); l = log(); print(name, l); shot(name)
    return l.count('VOICE STARTED') == 1 and 'WRONG' not in l and 'claude.ai/new' in l
S = f'{P}/{P}.PressService'; ok = {}
sh('settings', 'put', 'global', 'hide_error_dialogs', '1'); time.sleep(25) # let the phone settle after its start
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(4); shot('1-setup')
sh('settings', 'put', 'secure', 'enabled_accessibility_services', S); sh('settings', 'put', 'secure', 'accessibility_enabled', '1')
sh('input', 'keyevent', 'HOME'); time.sleep(2)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(3); shot('2-ready')
def placed(): return P in sh('dumpsys appwidget').split('Widgets:')[-1].split('Hosts:')[0]
ok['pin'] = False
sh('logcat', '-c')
for _ in range(4):
    if tap(['Add to Home screen'], 3): time.sleep(4); tap(['ADD TO HOME SCREEN', 'Add to home screen', 'Add automatically', 'ADD AUTOMATICALLY', 'Add'], 4); time.sleep(4)
    if placed(): ok['pin'] = True; break
    sh('input', 'keyevent', 'BACK'); time.sleep(1); sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(3)
shot('2b-pinned')
if not ok['pin']:
    print('PINLOG', '\nPINLOG '.join(l for l in sh('logcat', '-d').splitlines() if re.search(r'ActivityTaskManager|AndroidRuntime|AppWidget|ShortcutService|AddItem|auncher|Talk|InputDispatcher.*rop|jwillhub', l))[-9000:]); sys.exit(1)
ok['home'] = home(); time.sleep(3); shot('3-home')
# resize it by hand: long press, then drag the lower handle up
a = box()
ok['resized'] = False
if not a: sh('input', 'swipe', '900', '1300', '150', '1300', '200'); time.sleep(2); a = box()
if a:
    x, y = (a[0] + a[2]) // 2, (a[1] + a[3]) // 2
    sh('input', 'swipe', str(x), str(y), str(x), str(y), '1500'); time.sleep(1.5); shot('3b-handles')
    sh('input', 'swipe', str(x), str(a[3]), str(x), str(y - 40), '1200'); time.sleep(1.5); sh('input', 'tap', '540', '1500'); time.sleep(2); shot('3c-resized')
    c = box(); print('resize', a, c); ok['resized'] = bool(c) and c[3] - c[1] < a[3] - a[1]
sh('logcat', '-c')
ok['tap'] = widget()
ok['widget starts voice, cold'] = voice('4-voice')
sh('logcat', '-c')
ok['tap again'] = widget()
ok['widget starts voice, again'] = voice('5-voice-again')
# with no tap on Talk, nothing may be pressed
sh('input', 'keyevent', 'HOME'); time.sleep(1); sh('logcat', '-c')
sh('am', 'start', '-n', 'com.anthropic.claude/stub.Stub'); time.sleep(6)
ok['idle without a tap'] = 'STARTED' not in log()
# without access, the widget leads to the setup screen
sh('settings', 'put', 'secure', 'enabled_accessibility_services', '""'); ok['tap off'] = widget(); time.sleep(3); shot('6-off')
ok['leads to setup'] = 'talk/.MainActivity' in sh('dumpsys activity activities | grep -i ResumedActivity')
sh('am', 'start', '-n', 'com.anthropic.claude/stub.Sizes'); time.sleep(3); shot('7-sizes')
print(ok); sys.exit(0 if all(ok.values()) else 1)
