"""Runs on the emulator: makes Messages the texting app, has the emulator's fake radio deliver a few texts,
opens each screen, sends a reply back to the fake radio (it reaches no one) and takes screenshots."""
import os, re, subprocess, sys, time
os.makedirs('shots', exist_ok=True)
P = 'io.github.jwillhub.messages'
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
def has(word, tries=4):
    for _ in range(tries):
        if find(word, screen()): return True
        time.sleep(1.5)
    return False
def tap(word, tries=6):
    for _ in range(tries):
        x = screen(); p = find(word, x)
        if p: sh('input', 'tap', str(p[0]), str(p[1])); return True
        time.sleep(1.5)
    print('not on screen:', word, re.findall(r'(?:text|content-desc)="([^"]+)"', x)[:40]); return False
def where(word):
    return find(word, screen())
def last(word):
    """the lowest match on screen: chat rows sit below the round circles at the top, which can show the same name"""
    got = None
    for node in re.findall(r'<node [^>]*>', screen()):
        if f'text="{word}"' in node or f'content-desc="{word}"' in node or (word.startswith('~') and word[1:] in node):
            a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            if got is None or (b + d) // 2 > got[1]: got = ((a + c) // 2, (b + d) // 2)
    return got
def hold(word):
    p = last(word)
    if not p: print('cannot hold', word); return False
    sh('input', 'swipe', str(p[0]), str(p[1]), str(p[0]), str(p[1]), '900'); return True
def swipe_left(word):
    p = last(word)
    if not p: print('cannot swipe', word); return False
    sh('input', 'swipe', str(w - 80), str(p[1]), str(60), str(p[1]), '250'); return True
def swipe_right(word):
    p = last(word)
    if not p: print('cannot swipe', word); return False
    sx = max(200, p[0] - 250); sh('input', 'swipe', str(sx), str(p[1]), str(min(w - 60, sx + w // 2)), str(p[1]), '350'); return True
info = {}
def log(): return sh('logcat', '-d', '-s', 'Comic:*', 'AndroidRuntime:E')
def provider(uri, cols): return sh('content', 'query', '--uri', uri, '--projection', cols)

ok = {}
sh('settings', 'put', 'global', 'hide_error_dialogs', '1'); time.sleep(20)
w, h = map(int, re.search(r'(\d+)x(\d+)', sh('wm', 'size')).groups()); print('screen', w, h)
def pixel(x, y):
    raw = subprocess.run(['adb', 'exec-out', 'screencap'], capture_output=True).stdout
    ww, hh = int.from_bytes(raw[0:4], 'little'), int.from_bytes(raw[4:8], 'little')
    off = len(raw) - ww * hh * 4 + (y * ww + x) * 4
    return tuple(raw[off:off + 3])
def full_screen(name):
    top, side = pixel(w // 2, 8), pixel(2, h // 2)
    print(name, 'top pixel', top, 'side pixel', side)
    return sum(top) < 200
sh('logcat', '-c')
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(4); shot('01-setup')
ok['setup card'] = has('Make it my texting app')
print(sh('cmd', 'role', 'add-role-holder', 'android.app.role.SMS', P))
for perm in ['READ_CONTACTS', 'POST_NOTIFICATIONS', 'READ_PHONE_STATE', 'READ_PHONE_NUMBERS', 'SEND_SMS', 'READ_SMS', 'RECEIVE_SMS', 'RECEIVE_MMS']:
    sh('pm', 'grant', P, f'android.permission.{perm}')
time.sleep(2)
ok['is default'] = P in sh('cmd', 'role', 'get-role-holders', 'android.app.role.SMS')
sh('am', 'force-stop', P)
# a contact so a name shows
sh('content', 'insert', '--uri', 'content://com.android.contacts/raw_contacts', '--bind', 'account_type:n:', '--bind', 'account_name:n:')
rid = re.findall(r'_id=(\d+)', provider('content://com.android.contacts/raw_contacts', '_id'))
if rid:
    r = rid[-1]
    sh('content', 'insert', '--uri', 'content://com.android.contacts/data', '--bind', f'raw_contact_id:i:{r}', '--bind', 'mimetype:s:vnd.android.cursor.item/name', '--bind', "data1:s:Nicole")
    sh('content', 'insert', '--uri', 'content://com.android.contacts/data', '--bind', f'raw_contact_id:i:{r}', '--bind', 'mimetype:s:vnd.android.cursor.item/phone_v2', '--bind', 'data1:s:5551234', '--bind', 'data2:i:2')
# texts arrive from the emulator's pretend cell network
for num, msg in [('5559876', 'Dentist reminder: Tuesday at 9'), ('5551234', 'Can you grab her from school today?'), ('5551234', 'She has practice till 4:30')]:
    print(run('adb', 'emu', 'sms', 'send', num, msg)); time.sleep(4)
time.sleep(4)
inbox = provider('content://sms/inbox', 'address:body')
print(inbox)
ok['texts saved'] = 'practice' in inbox
notes = sh('dumpsys', 'notification', '--noredact')
ok['notification posted'] = P in notes and 'practice' in notes
sh('cmd', 'statusbar', 'expand-notifications'); time.sleep(2); shot('02-notification')
sh('cmd', 'statusbar', 'collapse'); time.sleep(1)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(4); shot('03-list')
ok['list full screen'] = full_screen('list')
ok['list shows chat'] = has('Nicole') or has('~123-4567')
ok['unread badge'] = has('2', 2)
ok['search bar'] = has('Search', 2)
ok['open chat'] = tap('Nicole') or tap('~123-4567')
time.sleep(3); shot('04-chat')
ok['chat full screen'] = full_screen('chat')
ok['balloon'] = has('She has practice till 4:30')
ok['call button'] = has('Call', 2) and not has('~Episode', 1)
ok['type'] = tap('Text message')
sh('input', 'text', 'Yep%sleaving%swork%sat%s3'); time.sleep(1)
tap('Send'); time.sleep(0.7)
ok['shows right away'] = has('Yep leaving work at 3', 1); shot('05a-right-away')
time.sleep(7); shot('05-sent')
sh('input', 'text', 'Highlight%sthis%sword'); time.sleep(1)
hold('Highlight this word'); time.sleep(1.5); shot('05h-highlight')
sh('input', 'keyevent', 'MOVE_END'); time.sleep(.5)
for _ in range(25): sh('input', 'keyevent', 'DEL')
time.sleep(1)
sent = provider('content://sms', 'address:body:type')
print(sent)
ok['reply saved as sent'] = re.search(r'body=Yep leaving work at 3, type=2', sent) is not None
ok['read after open'] = 'address=5551234, read=0' not in provider('content://sms/inbox', 'address:read')
sh('input', 'keyevent', 'BACK'); time.sleep(1)
if has('Send', 1): sh('input', 'keyevent', 'BACK'); time.sleep(2)
# pick several chats, select all, then stop picking
ok['hold picks chat'] = hold('~555-9876') and has('1 picked')
shot('05b-picked-chat')
tap('Select all'); time.sleep(1)
ok['select all chats'] = has('2 picked'); shot('05c-all-chats')
tap('Stop picking'); time.sleep(1)
# swipe the dentist chat away, undo it, then swipe it again for real
_sw = swipe_left('~555-9876'); time.sleep(.6); _u = find('Chat deleted  ·  Undo', screen())
ok['swipe shows undo'] = _sw and _u is not None
if _u: sh('input', 'tap', str(_u[0]), str(_u[1]))
time.sleep(2); shot('05d-undone')
ok['undo brings it back'] = has('~555-9876')
swipe_left('~555-9876'); time.sleep(7)
ok['swipe deletes chat'] = not has('~555-9876', 1) and '5559876' in provider('content://sms', 'address')
shot('05e-after-delete')
# a chat opened the way a notification opens it, with the app closed, then Back
th = re.findall(r'thread_id=(\d+)', provider('content://sms', 'thread_id:address'))
sh('am', 'force-stop', P); time.sleep(1)
sh('am', 'start', '-n', f'{P}/.ChatActivity', '--el', 'thread', th[0] if th else '1', '-f', '0x14000000'); time.sleep(4); shot('05f-from-notification')
sh('input', 'keyevent', 'BACK'); time.sleep(3); shot('05g-back-lands-on-list')
top = sh('dumpsys', 'activity', 'activities')
resumed = [l for l in top.splitlines() if 'ResumedActivity' in l]
print(resumed)
ok['back goes to list'] = any('MainActivity' in l for l in resumed) and has('Messages')
sh('input', 'keyevent', 'BACK'); time.sleep(2)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(3)
# ----- reactions, codes, replies, quick replies, mute, archive, share -----
print(run('adb', 'emu', 'sms', 'send', '5551234', 'Loved "Yep leaving work at 3"')); time.sleep(4)
print(run('adb', 'emu', 'sms', 'send', '5552468', 'Your Acme login code is 482913. Do not share it.')); time.sleep(5)
notes = sh('dumpsys', 'notification', '--noredact')
ok['code button on notification'] = 'Copy code 482913' in notes
tap('Nicole') or tap('~123-4567'); time.sleep(3)
ok['their reaction shows on my balloon'] = has('~Reactions', 2) and not has('~Loved', 1)
ok['quick replies'] = has('On my way', 1)
shot('20-reaction-badge')
hold('She has practice till 4:30'); time.sleep(1)
ok['reaction strip'] = has('~React ', 2); shot('21-reaction-strip')
tap('~React &#128077;'); time.sleep(5)
ok['reaction sent as text'] = 'Liked' in provider('content://sms', 'body')
ok['swipe right replies'] = swipe_right('Can you grab her from school today?') and has('~Replying to', 3)
shot('22-replying')
tap('Text message'); sh('input', 'text', 'Yes%sI%scan'); time.sleep(1); tap('Send'); time.sleep(5)
ok['reply sent with quote'] = '↪' in provider('content://sms', 'body')
shot('23-reply-bubble')
ok['plus button'] = has('Add a photo or picture', 2)
_x = screen(); _ns = re.findall(r'<node [^>]*>', _x)
def _box(desc=None, cls=None):
    for n in _ns:
        if (desc and f'content-desc="{desc}"' in n) or (cls and cls in n):
            return list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()))
_e = _box(cls='android.widget.EditText')
if _e: print('text bar width', _e[2] - _e[0], 'of', w); ok['long text bar'] = _e[2] - _e[0] > w * 0.55
ok['no separate picture buttons'] = not has('Add a picture', 1) and not has('Take a photo', 1)
tap('Add a photo or picture'); time.sleep(1)
ok['plus offers camera and photos'] = has('Camera', 2) and has('Photos', 1); shot('23a-plus-menu')
tap('Camera'); time.sleep(6); shot('23b-camera')
res = [l for l in sh('dumpsys', 'activity', 'activities').splitlines() if 'ResumedActivity' in l]
print(res)
ok['camera opens'] = bool(res) and not any(P in l for l in res)
sh('input', 'keyevent', 'CAMERA'); time.sleep(4); shot('23c-camera-shot')
if not tap('~Done', 2): tap('~shutter', 1); time.sleep(3); tap('~Done', 2)
time.sleep(3)
info['photo attached'] = has('Remove picture', 2); shot('23d-photo-attached')
for _ in range(3):
    if any(P in l for l in [l for l in sh('dumpsys', 'activity', 'activities').splitlines() if 'ResumedActivity' in l]): break
    sh('input', 'keyevent', 'BACK'); time.sleep(2)
tap('Remove picture', 1); time.sleep(1)
tap('More'); time.sleep(1); tap('Mute notifications'); time.sleep(1); tap('For 1 hour'); time.sleep(1)
sh('input', 'keyevent', 'BACK'); time.sleep(1)
if has('Send', 1): sh('input', 'keyevent', 'BACK'); time.sleep(2)
ok['muted shows'] = has('Muted', 2); shot('24-list-muted')
tap('~555-2468'); time.sleep(3)
ok['copy code button'] = has('~Copy code 482913', 2); shot('25-code')
tap('~Copy code 482913'); time.sleep(1)
sh('input', 'keyevent', 'BACK'); time.sleep(2)
hold('~555-2468'); time.sleep(1); tap('Archive'); time.sleep(2)
ok['archive hides chat'] = not has('~555-2468', 1) and has('Archived chats (1)', 2)
shot('26-archived-link')
tap('Archived chats (1)'); time.sleep(3)
ok['archived list'] = has('~555-2468', 2); shot('27-archived')
sh('input', 'keyevent', 'BACK'); time.sleep(2)
sh('am', 'start', '-a', 'android.intent.action.SEND', '-t', 'text/plain', '--es', 'android.intent.extra.TEXT', '"Look at this"', '-n', f'{P}/.ShareActivity'); time.sleep(3)
ok['share picker'] = has('Send to...', 2); shot('28-share')
tap('Nicole'); time.sleep(3)
ok['shared words in box'] = has('Look at this', 2); shot('29-shared')
p = where('Look at this')
if p:
    sh('input', 'tap', str(p[0]), str(p[1])); sh('input', 'keyevent', 'MOVE_END')
    for _ in range(14): sh('input', 'keyevent', 'DEL')
sh('input', 'keyevent', 'BACK'); time.sleep(1)
if has('Send', 1): sh('input', 'keyevent', 'BACK'); time.sleep(2)
tap('More'); time.sleep(1); tap('Mark all as read'); time.sleep(2)
# the Deleted folder: the dentist chat swiped away earlier waits there; put it back, delete it again, then erase it
tap('More'); time.sleep(1); tap('Deleted'); time.sleep(3)
ok['deleted folder shows chat'] = has('~555-9876', 2); shot('40-deleted')
tap('~555-9876'); time.sleep(1); tap('Put it back'); time.sleep(3)
sh('input', 'keyevent', 'BACK'); time.sleep(2)
ok['put back'] = has('~555-9876', 3); shot('41-put-back')
hold('~555-9876'); time.sleep(1); tap('Delete'); time.sleep(1); tap('Delete'); time.sleep(3)
tap('More'); time.sleep(1); tap('Deleted'); time.sleep(3)
tap('~555-9876'); time.sleep(1); tap('Delete forever'); time.sleep(1); tap('Delete forever'); time.sleep(4)
ok['delete forever'] = '5559876' not in provider('content://sms', 'address') and not has('~555-9876', 1); shot('42-erased')
sh('input', 'keyevent', 'BACK'); time.sleep(2)
def page(name):
    tap('Settings'); time.sleep(2); tap(name); time.sleep(2)
def home():
    for _ in range(3):
        if has('New chat', 1): return
        sh('input', 'keyevent', 'BACK'); time.sleep(2)
def scroll_to(word):
    for _ in range(8):
        if where(word): return True
        sh('input', 'swipe', str(w // 2), str(h * 2 // 3), str(w // 2), str(h // 3), '600'); time.sleep(1)
    return False
tap('Settings'); time.sleep(3); shot('06-settings')
ok['settings sections'] = has('Colors') and has('Chats', 1) and has('Notifications', 1) and has('Backup', 1) and not has('Their bubbles', 1)
tap('Colors'); time.sleep(2); shot('06b-colors')
ok['settings'] = has('Their bubbles') and not has('~Back to', 1)
for _ in range(2): sh('input', 'swipe', str(w // 2), str(h * 3 // 4), str(w // 2), str(h // 4), '400'); time.sleep(1)
shot('07-settings-more')
for _ in range(4): sh('input', 'swipe', str(w // 2), str(h // 4), str(w // 2), str(h * 3 // 4), '300'); time.sleep(.5)
tap('Your bubbles'); time.sleep(2); shot('08-picker')
ok['picker'] = has('Use it')
tap('#FFC2D6'); time.sleep(1); tap('Use it'); time.sleep(3); shot('09-pink-mine')
sh('input', 'swipe', str(w * 3 // 4), str(h // 2), str(w // 4), str(h // 2), '300'); time.sleep(1); shot('10-purple-preset')
home(); shot('11-list-purple')
ok['circles shown'] = has('N', 2)
page('Chats')
ok['circles switch'] = scroll_to('Picture circles in the chat list') and tap('Picture circles in the chat list'); time.sleep(1); shot('11b-circles-off')
home(); time.sleep(1); shot('11c-list-no-circles')
ok['circles hidden'] = not has('N', 1)
# font: the name sits at the right of its row; the choices come up on a card that slides down to close
page('Chats')
ok['font name on row'] = has('Sora', 2)
tap('Font'); time.sleep(2)
ok['font choices'] = has('~Font Easy to read', 2) and has('~Font Handwritten', 1); shot('45-fonts')
sh('input', 'swipe', str(w // 2), str(h * 2 // 3), str(w // 2), str(h - 20), '250'); time.sleep(2)
ok['font card slides away'] = not has('~Font Handwritten', 1); shot('45b-slid-away')
tap('Font'); time.sleep(2)
tap('~Font Easy to read'); time.sleep(3)
ok['font picked'] = has('Easy to read', 2); shot('46-font-easy')
tap('Font'); time.sleep(2); tap('~Font Sora'); time.sleep(3)
# dots behind chats, and a backup saved through Android's file picker
scroll_to('Chat background')
tap('Chat background'); time.sleep(1); tap('Dots'); time.sleep(2)
home()
page('Backup')
if tap('Save a backup', 2):
    time.sleep(4); shot('30-save-picker')
    tap('SAVE', 3) or tap('Save', 2); time.sleep(5); shot('31-saved')
    info['backup saved'] = has('~Saved ', 3)
    sh('input', 'keyevent', 'BACK'); time.sleep(1)
home()
tap('New chat'); time.sleep(3); shot('12-new-chat')
ok['new chat'] = has('New chat')
sh('input', 'text', '5550000'); time.sleep(2); shot('13-new-number')
sh('input', 'keyevent', 'BACK'); sh('input', 'keyevent', 'BACK'); time.sleep(1)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(2)
page('Colors'); tap('~Drift'); time.sleep(2); shot('14a-drift-settings')
home(); shot('14b-drift-list')
page('Colors'); tap('~Night'); time.sleep(2)
home()
tap('Nicole') or tap('~123-4567'); time.sleep(2); shot('14-chat-teal')
# words typed but not sent stay in the chat as a draft, even after the app is closed
tap('Text message'); sh('input', 'text', 'Draft%sstays%shere'); time.sleep(1)
sh('input', 'keyevent', 'BACK'); time.sleep(1)
if has('Send', 1): sh('input', 'keyevent', 'BACK'); time.sleep(2)
ok['draft on chat list'] = has('~Draft: Draft stays here', 3); shot('43-draft-list')
sh('am', 'force-stop', P); time.sleep(1)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(4)
tap('Nicole') or tap('~123-4567'); time.sleep(3)
ok['draft back in box'] = has('Draft stays here', 3); shot('44-draft-back')
p = where('Draft stays here')
if p:
    sh('input', 'tap', str(p[0]), str(p[1])); sh('input', 'keyevent', 'MOVE_END')
    for _ in range(18): sh('input', 'keyevent', 'DEL')
sh('input', 'keyevent', 'BACK'); time.sleep(1)
if has('Send', 1): sh('input', 'keyevent', 'BACK'); time.sleep(2)
ok['draft cleared'] = not has('~Draft:', 1)
tap('Nicole') or tap('~123-4567'); time.sleep(2)
# pick texts in a chat: hold one, select all, delete
ok['hold picks text'] = hold('She has practice till 4:30') and has('1 picked')
shot('15-picked-text')
tap('Select all'); time.sleep(1)
ok['select all texts'] = has('4 picked'); shot('16-all-texts')
tap('Delete'); time.sleep(1); shot('17-confirm')
tap('Delete'); time.sleep(4); shot('18-after-multi-delete')
ok['multi delete'] = not has('She has practice till 4:30', 1) and '5551234' in provider('content://sms', 'address')
# a group text: two numbers, one text; it's saved as a picture message with plain numbers the carrier can read
sh('input', 'keyevent', 'BACK'); time.sleep(1)
if has('Send', 1): sh('input', 'keyevent', 'BACK'); time.sleep(2)
sh('am', 'start', '-n', f'{P}/.MainActivity'); time.sleep(3)
tap('New chat'); time.sleep(3)
for num in ('5550001', '5550002'):
    tap('Name or number', 3); time.sleep(1)
    sh('input', 'text', num); time.sleep(1)
    sh('input', 'keyevent', 'ENTER'); time.sleep(2)
shot('47-group-picked')
ok['group chat button'] = tap('~Start group chat', 2); time.sleep(3)
tap('Text message'); sh('input', 'text', 'Group%shello'); time.sleep(1); tap('Send'); time.sleep(8)
ok['group text saved'] = has('Group hello', 3)
addrs = provider('content://mms-sms/canonical-addresses', 'address'); print(addrs)
ok['group numbers plain'] = 'address=5550001' in addrs and 'address=5550002' in addrs
info['group send result'] = 'Didn' if has('~Didn', 1) else 'no failure shown'
shot('48-group-sent')
sh('input', 'keyevent', 'BACK'); time.sleep(1)
sh('input', 'keyevent', 'HOME'); time.sleep(2)
sh('input', 'swipe', str(w // 2), str(h * 4 // 5), str(w // 2), str(h // 5), '300'); time.sleep(3); shot('49-app-icon')
l = log(); print(l[-5000:])
ok['no crash'] = 'FATAL EXCEPTION' not in l
print(info)
print(ok)
sys.exit(0 if all(ok.values()) else 1)
