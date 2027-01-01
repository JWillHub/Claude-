"""Runs on the emulator against the pretend mail server: sets up both profiles, reads, searches, replies,
writes, deletes, and takes screenshots of each screen. Nothing reaches a real account."""
import imaplib, os, re, subprocess, time, email
os.makedirs('shots', exist_ok=True)
P = 'io.github.jwillhub.mail'
def run(*a): return subprocess.run(list(a), capture_output=True, text=True).stdout
def sh(*a): return run('adb', 'shell', *a)
def shot(n): open(f'shots/{n}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout); print('shot', n)
def screen():
    for _ in range(6):
        sh('rm', '-f', '/sdcard/u.xml'); sh('uiautomator', 'dump', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
        if '<node' in x: return x
        time.sleep(1.5)
    return ''
def find(word, x):
    for node in re.findall(r'<node [^>]*>', x):
        if f'text="{word}"' in node or f'content-desc="{word}"' in node or (word.startswith('~') and word[1:] in node):
            a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            return (a + c) // 2, (b + d) // 2
    return None
def has(word, tries=8):
    for _ in range(tries):
        if find(word, screen()): return True
        time.sleep(1.5)
    return False
def tap(word, tries=8):
    x = ''
    for _ in range(tries):
        x = screen(); p = find(word, x)
        if p: sh('input', 'tap', str(p[0]), str(p[1])); time.sleep(1); return True
        time.sleep(1.5)
    print('NOT ON SCREEN:', word, re.findall(r'(?:text|content-desc)="([^"]+)"', x)[:50]); return False
def typ(s): sh('input', 'text', s.replace(' ', '%s').replace("'", "\\'")); time.sleep(.5)
def back(): sh('input', 'keyevent', '4'); time.sleep(1.2)
def crashed():
    l = sh('logcat', '-d', '-s', 'AndroidRuntime:E')
    return 'FATAL' in l and P in l
def imap(user):
    m = imaplib.IMAP4('127.0.0.1', 3143); m.login(user, 'pass'); return m
def subjects(user, box='INBOX'):
    m = imap(user); t, _ = m.select(box)
    if t != 'OK': return []
    _, ids = m.search(None, 'ALL'); out = []
    for i in ids[0].split():
        _, d = m.fetch(i, '(BODY.PEEK[HEADER.FIELDS (SUBJECT)])')
        out.append(str(email.message_from_bytes(d[0][1]).get('Subject')))
    m.logout(); return out

ok = {}
def check(name, cond): ok[name] = bool(cond); print(('PASS ' if cond else 'FAIL ') + name)

sh('settings', 'put', 'global', 'hide_error_dialogs', '1')
sh('pm', 'grant', P, 'android.permission.POST_NOTIFICATIONS')
time.sleep(10)
w, h = map(int, re.search(r'(\d+)x(\d+)', sh('wm', 'size')).groups()); print('screen', w, h)

sh('am', 'start', '-n', P + '/.MainActivity'); time.sleep(5)
check('gmail setup card shows', has('Set up Gmail')); shot('01-empty-gmail')
tap('Set up Gmail'); time.sleep(2); shot('02-setup-gmail'); check('gmail steps show', has('Open App passwords')); back()
tap('Outlook'); time.sleep(1); check('outlook setup card shows', has('Set up Outlook')); shot('03-empty-outlook')
tap('Set up Outlook'); time.sleep(2); shot('04-setup-outlook'); check('outlook IT steps show', has('Copy the request')); back()

for pid, user in (('g', 'josh@test.local'), ('o', 'work@test.local')):
    print(run('adb', 'shell', 'am', 'broadcast', '-a', P + '.TEST_ACCOUNT', '-n', P + '/.TestHook', '--es', 'id', pid,
              '--es', 'email', user, '--es', 'pass', 'pass', '--es', 'host', '10.0.2.2'))
sh('am', 'force-stop', P); time.sleep(1)
sh('am', 'start', '-n', P + '/.MainActivity'); time.sleep(3)
tap('Gmail')
check('gmail inbox lists mail', has('Dinner tonight?', 15)); time.sleep(4); shot('05-inbox-gmail')
check('preview line loads', has('~Want to try the new place'))
check('school mail listed', has('Early dismissal Friday'))

tap('Dinner tonight?'); time.sleep(4); shot('06-read')
check('read screen shows body', has('~Let me know by 5', 10))
tap('Reply'); time.sleep(2)
typ('Sounds good see you at 6'); time.sleep(1); shot('07-reply')
tap('Send'); time.sleep(6)
check('reply reached the sender', any('Re: Dinner tonight?' in s for s in subjects('nicole@test.local')))
check('back on the message after sending', has('Reply', 4)); back()

tap('Early dismissal Friday'); time.sleep(5); shot('08-read-html'); back()
tap('Your plan documents'); time.sleep(4); check('attachment chip shows', has('plan-summary.pdf')); shot('09-attachment'); back()

tap('~Search Gmail'); typ('dinner'); sh('input', 'keyevent', '66'); time.sleep(5)
shot('10-search'); check('search finds dinner', has('~Results for')); check('search result listed', has('Dinner tonight?'))
tap('~Clear'); time.sleep(3)

tap('Write'); time.sleep(2)
tap('To'); typ('nicole@test.local')
tap('Subject'); typ('Test from Glass Mail')
tap('Write your message'); typ('Hello from the new app'); time.sleep(1); shot('11-write')
tap('Send'); time.sleep(6)
check('new mail reached nicole', 'Test from Glass Mail' in subjects('nicole@test.local'))

tap('New release published'); time.sleep(4)
tap('Move to Trash'); time.sleep(5)
check('deleted mail left the inbox', 'New release published' not in subjects('josh@test.local'))
check('deleted mail is in Trash', 'New release published' in subjects('josh@test.local', 'Trash'))
shot('12-after-delete')

tap('Outlook'); time.sleep(2)
check('outlook inbox separate', has('Holiday hours', 15)); time.sleep(3); shot('13-inbox-outlook')
check('gmail mail not in outlook', not has('Dinner tonight?', 2))
tap('Folders and settings'); time.sleep(1); shot('14-menu'); tap('Settings'); time.sleep(2); shot('15-settings'); back()

check('no crash', not crashed())
print(sh('logcat', '-d', '-s', 'AndroidRuntime:E')[-3000:])
print('RESULTS', ok)
if not all(ok.values()): raise SystemExit('some checks failed: ' + ', '.join(k for k, v in ok.items() if not v))
