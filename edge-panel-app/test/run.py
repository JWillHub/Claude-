"""Runs on the emulator: lets the app draw over other apps, checks the handle, opens the panel and walks its tabs."""
import os, re, subprocess, sys, time
os.makedirs('shots', exist_ok=True)
P = 'io.github.jwillhub.edgepanel'
def sh(*a): return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True).stdout
def shot(n): open(f'shots/{n}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def screen():
    for _ in range(6):
        sh('rm', '-f', '/sdcard/u.xml'); sh('uiautomator', 'dump', '--windows', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
        if '<node' in x: return x
        time.sleep(1.5)
    return ''
def has(word, tries=4):
    for _ in range(tries):
        if f'text="{word}"' in screen(): return True
        time.sleep(1.5)
    return False
def tap(word, tries=6):
    for _ in range(tries):
        x = screen()
        for node in re.findall(r'<node [^>]*>', x):
            if f'text="{word}"' in node or f'content-desc="{word}"' in node:
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
                sh('input', 'tap', str((a + c) // 2), str((b + d) // 2)); return True
        time.sleep(1.5)
    print('not on screen:', word, re.findall(r'text="([^"]+)"', x)); return False
def log(): return sh('logcat', '-d', '-s', 'Edge:*', 'AndroidRuntime:E')
ok = {}
sh('settings', 'put', 'global', 'hide_error_dialogs', '1'); time.sleep(25)
w, h = map(int, re.search(r'(\d+)x(\d+)', sh('wm', 'size')).groups()); print('screen', w, h)
sh('appops', 'set', P, 'SYSTEM_ALERT_WINDOW', 'allow'); sh('pm', 'grant', P, 'android.permission.POST_NOTIFICATIONS')
sh('logcat', '-c')
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(5); shot('1-settings')
ok['settings page'] = has('Glass Edge')
for i in range(2, 6):
    sh('input', 'swipe', str(w // 2), str(h * 3 // 4), str(w // 2), str(h // 4), '400'); time.sleep(1.5); shot(f'{i}-settings')
def handle_up(): return 'Glass Edge handle' in sh('dumpsys', 'window', 'windows')
ok['handle shows'] = handle_up()
sh('input', 'keyevent', 'HOME'); time.sleep(3); shot('6-home-handle')
y = int(h * 0.38)
sh('input', 'swipe', str(w - 6), str(y), str(w - 260), str(y), '250'); time.sleep(2); shot('7-open')
ok['swipe opens panel'] = has('Quick tools') and has('Flashlight', 1)
x = screen()
ok['no tabs'] = 'text="Tools"' not in x and 'text="Apps"' not in x
ok['no app names'] = 'text="Camera"' not in x or x.count('text="Camera"') == 1  # the Camera tool pill only
ok['all tools'] = has('Bluetooth', 1) and has('Volume', 1)
ok['add person'] = 'content-desc="Add a person"' in x
sh('input', 'tap', str(w // 5), str(h // 2)); time.sleep(2); shot('10-closed')
ok['tap outside closes'] = not has('Quick tools', 2)
# a short slow pull slides back; a long slow pull stays open
sh('input', 'swipe', str(w - 6), str(y), str(w - 90), str(y), '900'); time.sleep(2); shot('10b-short-pull')
ok['short pull slides back'] = not has('Quick tools', 2)
sh('input', 'swipe', str(w - 6), str(y), str(w - 700), str(y), '1400'); time.sleep(2); shot('10c-long-pull')
ok['long pull opens'] = has('Quick tools')
sh('input', 'keyevent', 'BACK'); time.sleep(2)
sh('input', 'tap', str(w - 8), str(y)); time.sleep(2)
ok['tap opens panel'] = has('Quick tools')
ok['app opens'] = tap('Settings') and (time.sleep(3) or 'settings' in sh('dumpsys activity activities | grep -i ResumedActivity').lower())
shot('11-app-opened')
sh('input', 'keyevent', 'HOME'); time.sleep(2)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(3)
for _ in range(5): sh('input', 'swipe', str(w // 2), str(h // 4), str(w // 2), str(h * 3 // 4), '300'); time.sleep(.5)
tap('Left'); time.sleep(1); sh('input', 'keyevent', 'HOME'); time.sleep(2); shot('12-left-handle')
sh('input', 'swipe', '6', str(y), '260', str(y), '250'); time.sleep(2); shot('13-left-open')
ok['left side opens'] = has('Quick tools')
sh('input', 'keyevent', 'BACK'); time.sleep(2)
ok['back closes'] = not has('Quick tools', 2)
l = log(); print(l[-4000:])
ok['no crash'] = 'FATAL EXCEPTION' not in l
print(ok)
sys.exit(0 if all(ok.values()) else 1)
