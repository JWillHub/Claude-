"""Runs on the emulator for one look (glass or shade): opens two real pages in two tabs, then wipes,
and checks in the app's log that no tabs, history, cookies or site data are left. Takes screenshots."""
import os, re, subprocess, sys, time
look = sys.argv[1]
P = 'io.github.jwillhub.' + look
os.makedirs('shots', exist_ok=True)
def run(*a): return subprocess.run(list(a), capture_output=True, text=True).stdout
def sh(*a): return run('adb', 'shell', *a)
def shot(n): open(f'shots/{look}-{n}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout); print('shot', n)
def screen():
    for _ in range(6):
        sh('rm', '-f', '/sdcard/u.xml'); sh('uiautomator', 'dump', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
        if "isn't responding" in x:
            m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
            if m:
                a, b, c, d = map(int, m.groups()); sh('input', 'tap', str((a + c) // 2), str((b + d) // 2)); time.sleep(2); continue
        if '<node' in x: return x
        time.sleep(1.5)
    return ''
def find(word, x):
    for node in re.findall(r'<node [^>]*>', x):
        if f'text="{word}"' in node or f'content-desc="{word}"' in node:
            a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            return (a + c) // 2, (b + d) // 2
    return None
def tap(word, tries=6):
    for _ in range(tries):
        x = screen(); p = find(word, x)
        if p: sh('input', 'tap', str(p[0]), str(p[1])); return True
        time.sleep(1.5)
    print('not on screen:', word, re.findall(r'(?:text|content-desc)="([^"]+)"', x)[:40]); return False
def hold(word, ms=1500):
    p = find(word, screen())
    if not p: print('cannot hold', word); return False
    sh('input', 'swipe', str(p[0]), str(p[1]), str(p[0]), str(p[1]), str(ms)); return True
def log(): return sh('logcat', '-d', '-s', 'Browser:*', 'AndroidRuntime:E')
def go(text):
    tap('Address'); time.sleep(1)
    sh('input', 'text', text); time.sleep(0.5)
    sh('input', 'keyevent', '66')

ok = {}
sh('settings', 'put', 'global', 'hide_error_dialogs', '1')
sh('logcat', '-c')
sh('am', 'start', '-n', f'{P}/io.github.jwillhub.browser.MainActivity'); time.sleep(6); shot('1-home')
ok['home has the address bar'] = find('Address', screen()) is not None
go('example.com'); time.sleep(10); shot('2-page')
ok['first page loaded'] = 'page https://example.com' in log()
tap('Tabs'); time.sleep(2)
if look == 'glass':
    shot('3-tabs')
    tap('New tab'); time.sleep(1.5)
go('en.wikipedia.org/wiki/Wren'); time.sleep(12); shot('4-second-tab')
ok['second page loaded'] = 'wikipedia.org' in log()
if look == 'shade':
    tap('Tabs'); time.sleep(2); shot('5-tab-cards')
    sh('input', 'keyevent', '4'); time.sleep(2)
    tap('Shade'); time.sleep(2); shot('6-shade')
    tap('Wipe')
else:
    hold('Wipe')
time.sleep(1.2); shot('7-wiping')
time.sleep(4); shot('8-after')
L = log()
print(L[-3000:])
start = re.findall(r'wipe start (.*)', L)
done = re.findall(r'wiped (.*)', L)
ok['two tabs were open before the wipe'] = bool(start) and 'tabs=2' in start[-1]
ok['nothing left after the wipe'] = bool(done) and done[-1].strip() == 'tabs=0 pages=0 cookies=0 data=0'
ok['no crash'] = 'FATAL EXCEPTION' not in L
for k, v in ok.items(): print(('PASS ' if v else 'FAIL ') + k)
sys.exit(0 if all(ok.values()) else 1)
