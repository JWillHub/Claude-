'use strict';
// Tiles settings: the hub (launcher sections, quick tiles, phone sections), each launcher section,
// the wallpaper screen, hidden apps, backups and system.

const sv = $('settings');
const sstack = [];
let hiddenUnlocked = false;

function openSettings(page) {
  if (!sstack.length) {
    if (drawer.classList.contains('open')) closeDrawer();
    sv.classList.add('open');
    pushLayer('settings', settingsBack);
    sstack.push('hub');
    if (page && page !== 'hub') sstack.push(page);
  } else if (page) sstack.push(page);
  showPage();
}
function settingsBack() {
  sstack.pop();
  if (!sstack.length) { sv.classList.remove('open'); popLayer('settings'); $('sview').innerHTML = ''; return; }
  showPage();
}
function closeSettings() { sstack.length = 0; sv.classList.remove('open'); popLayer('settings'); $('sview').innerHTML = ''; }

// ---------- building blocks ----------
function set(k, v) { S[k] = v; save(); applySetting(k); }
function applySetting(k) {
  if (k === 'rotate' && NATIVE) call('setRotate', { on: S.rotate }).catch(() => {});
  if (k === 'palette' && S.palette === 'wall') loadWallColors();
  if (['grid', 'dockCount', 'drawerOpen'].includes(k)) reflow();
  if (k === 'settingsTile') {
    const has = allItems().find(x => x.t === 'settings');
    if (S.settingsTile && !has) { L.pages[0].push(newItem('settings', { c: 4 })); reflow(); }
    if (!S.settingsTile && has) { const l = locate(has.id); l.arr.splice(l.idx, 1); }
  }
  renderHome();
}
function seg(k, opts, onset) {
  const box = el('div', { class: 'seg' });
  const draw = () => { box.innerHTML = ''; for (const [v, lbl] of opts) box.append(el('button', { class: String(S[k]) === String(v) ? 'on' : '', text: lbl, onclick: () => { set(k, v); draw(); onset && onset(v); } })); };
  draw();
  return box;
}
function rowSeg(title, k, opts, sub, onset) { return el('div', { class: 'srow' }, el('div', null, el('div', { class: 't', text: title }), sub ? el('div', { class: 's', text: sub }) : null), seg(k, opts, onset)); }
function tog(k, onset) {
  const t = el('button', { class: 'tog' + (S[k] ? ' on' : ''), 'aria-label': k });
  t.addEventListener('click', () => { const v = !S[k]; if (onset && onset(v) === false) return; set(k, v); t.classList.toggle('on', !!S[k]); });
  return t;
}
function rowTog(title, k, sub, onset) { return el('div', { class: 'srow line' }, el('div', { class: 'grow' }, el('div', { class: 't', text: title }), sub ? el('div', { class: 's', text: sub }) : null), tog(k, onset)); }
function rowSlider(title, k, min, max, step, fmt, live) {
  const v = el('span', { class: 'v', text: fmt(S[k]) });
  const r = el('input', { type: 'range', min, max, step, value: S[k] });
  r.addEventListener('input', () => { S[k] = +r.value; v.textContent = fmt(S[k]); if (live) live(S[k]); });
  r.addEventListener('change', () => set(k, +r.value));
  return el('div', { class: 'srow' }, el('div', { class: 't', text: title }), el('div', { class: 'slide-row' }, r, v));
}
function rowLink(title, sub, fn, opts) {
  opts = opts || {};
  return el('button', { class: 'srow line', onclick: fn },
    opts.letter ? el('span', { class: 'av', style: { background: opts.color || colorOf(4) }, text: opts.letter }) : null,
    el('div', { class: 'grow' }, el('div', { class: 't', text: title }), sub ? el('div', { class: 's', text: sub }) : null),
    opts.value != null ? el('span', { class: 'v', text: opts.value }) : null,
    el('span', { class: 'out', html: opts.phone ? ICONS.out : '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M9 6l6 6-6 6"/></svg>' }));
}
function rowPick(title, k, choices) {
  const val = () => (choices.find(c => c[0] === S[k]) || ['', 'Nothing'])[1];
  const b = rowLink(title, null, () => actionSheet(title, choices.map(([v, lbl]) => ({ label: (S[k] === v ? '\u2713  ' : '') + lbl, fn: () => { set(k, v); b.querySelector('.v').textContent = val(); } }))), { value: val() });
  return b;
}
const group = (label, ...rows) => el('div', { class: 'grp' }, label ? el('span', { class: 'cap', text: label }) : null, el('div', { class: 'box' }, ...rows));

// ---------- pages ----------
const PAGES = {
  hub: { title: 'Settings', build: buildHub },
  look: { title: 'Look', sub: 'Wallpaper, colors, font, corners', letter: 'L', build: () => [
    group('Wallpaper', rowLink('Wallpaper', 'Pick a photo or a color, dim, blur', () => openSettings('wallpaper')),
      rowSlider('Dim the wallpaper on home', 'dim', 0, 70, 5, v => v + '%', v => { $('dim').style.opacity = (v / 100).toFixed(2); })),
    group('Tile colors', rowSeg('Colors', 'palette', [['earth', 'Earth'], ['dusk', 'Dusk'], ['forest', 'Forest'], ['wall', 'Wallpaper']], 'Wallpaper picks muted colors from your picture'),
      rowLink('Mix up the colors', 'Gives every tile a new color from the set', () => { allItems().forEach((it, i) => { it.c = (i * 3 + Math.floor(Math.random() * 8)) % 8; }); renderHome(); save(); toast('Colors mixed up'); })),
    group('Shape', rowSeg('Corners', 'corners', [['square', 'Square'], ['soft', 'Soft'], ['round', 'Round']]),
      rowSeg('Spacing', 'spacing', [['tight', 'Tight'], ['normal', 'Normal'], ['roomy', 'Roomy']])),
    group('Text', rowSeg('Font for labels', 'font', [['inter', 'Inter'], ['fraunces', 'Fraunces'], ['system', 'Phone']])),
  ] },
  home: { title: 'Home screen', sub: 'Grid, dock, layout', letter: 'H', build: () => [
    group('Layout', rowSeg('Grid', 'grid', [['4x5', '4 x 5'], ['4x6', '4 x 6'], ['5x6', '5 x 6'], ['6x7', '6 x 7']]),
      rowTog('Lock layout', 'lock', 'Stops tiles moving by accident'),
      rowTog('Add new apps to home', 'addNew'),
      rowTog('Rotate to landscape', 'rotate', 'Follows your phone\u2019s auto-rotate')),
    group('Pages', rowSeg('Page scroll effect', 'effect', [['slide', 'Slide'], ['fade', 'Fade'], ['off', 'Off']]),
      rowTog('Loop back to first page', 'loop'),
      rowLink('Add a page', null, () => { L.pages.push([]); holdPage = L.pages.length - 1; save(); closeSettings(); renderHome(); setPage(L.pages.length - 1, true); toast('New page added. Drag tiles to it.'); })),
    group('Dock', rowSeg('Spots in the dock', 'dockCount', [[3, '3'], [4, '4'], [5, '5']], 'The All apps button takes one spot'),
      rowSeg('Dock background', 'dockBg', [['none', 'None'], ['glass', 'Glass'], ['solid', 'Solid']])),
  ] },
  drawer: { title: 'App drawer', sub: 'Sort, search, folders', letter: 'A', build: () => [
    group('Drawer', rowSeg('Open with', 'drawerOpen', [['swipe', 'Swipe up'], ['button', 'Button'], ['both', 'Both']], 'Button means the All apps tile in the dock'),
      rowSeg('Sort apps', 'sort', [['az', 'A to Z'], ['used', 'Most used'], ['new', 'Newest']], 'Most used counts what you open from Tiles'),
      rowSeg('Columns', 'drawerCols', [[4, '4'], [5, '5'], [6, '6']]),
      rowTog('Search bar at top', 'drawerSearch'),
      rowTog('Group by tile color', 'groupColor'),
      rowSlider('Background', 'drawerDim', 40, 100, 2, v => v + '%')),
    group('Folders', rowSeg('Folder tile style', 'folderStyle', [['grid', 'Mini tiles'], ['tile', 'Name and count']]),
      rowTog('Show folders in drawer', 'folderInDrawer')),
    group('Groups', rowLink('Edit groups', X.groupNames.join(', '), () => editGroups())),
  ] },
  icons: { title: 'Icons and labels', sub: 'Icons, size, clock', letter: 'I', build: () => [
    group('Icons', rowTog('Show app icons on tiles', 'icons', 'The mockup look has names only'),
      rowSeg('Icon shape', 'iconShape', [['circle', 'Circle'], ['squircle', 'Squircle'], ['square', 'Square'], ['asis', 'As is']]),
      rowSlider('Icon size', 'iconSize', 70, 140, 5, v => v + '%'),
      rowTog('Use tile color on icons', 'iconTint', 'Tints icons to match')),
    group('Labels', rowTog('Show app names', 'labels'),
      rowSeg('Label size', 'labelSize', [['s', 'Small'], ['m', 'Medium'], ['l', 'Large']]),
      rowSeg('Label color', 'labelColor', [['light', 'Light'], ['dark', 'Dark'], ['auto', 'Auto']])),
    group('Clock', rowSeg('Clock', 'clock24', [[false, '12 hour'], [true, '24 hour']], null, () => tickClock()),
      rowSeg('Clock style', 'clockStyle', [['big', 'Big'], ['thin', 'Thin'], ['stacked', 'Stacked']], null, () => tickClock())),
  ] },
  gestures: { title: 'Gestures', sub: 'Swipes and taps', letter: 'G', build: () => {
    const all = Object.entries(ACTIONS).filter(([k]) => k !== 'first').map(([k, v]) => [k, v[0]]);
    return [
      el('p', { class: 'note', text: 'Pick what each one does on the home screen.' }),
      group('Swipes', rowPick('Swipe up', 'g_up', all), rowPick('Swipe down', 'g_down', all),
        rowPick('Swipe right on the first page', 'g_right', all), rowPick('Swipe left on the last page', 'g_left', all),
        rowPick('Two-finger swipe down', 'g_two', all)),
      group('Taps', rowPick('Double-tap empty space', 'g_double', all), rowPick('Hold on empty space', 'g_hold', all),
        rowPick('Home button while on home', 'g_home', [['first', 'Go to first page'], ...all])),
      group('Feel', rowTog('Buzz on gestures', 'buzz')),
      S.g_double === 'lock' ? el('p', { class: 'note', text: 'Double-tap to lock needs Tiles switched on under Accessibility. System, Permissions shows whether it\u2019s on.' }) : null,
    ];
  } },
  search: { title: 'Search and badges', sub: 'What it finds, dots', letter: 'S', build: () => [
    group('Search looks in', el('div', { class: 'srow line' }, el('div', { class: 'grow' }, el('div', { class: 't', text: 'Apps' })), el('span', { class: 'v', text: 'Always' })),
      rowTog('Phone and Tiles settings', 's_settings'), rowTog('Web', 's_web')),
    group('Web search', rowSeg('Search engine', 'engine', [['google', 'Google'], ['duck', 'DuckDuckGo'], ['bing', 'Bing']]),
      rowTog('Open keyboard right away', 'kbNow', 'When All apps opens')),
    group('Notification badges', rowSeg('Show as', 'badges', [['dot', 'Dot'], ['number', 'Number'], ['off', 'Off']]),
      rowTog('Show on folders', 'badgeFolders'),
      rowLink('Notification access', ST.notifAccess ? 'On. Dots show on tiles.' : 'Off. Dots need it.', () => call('openNotifAccess'), { value: ST.notifAccess ? 'On' : 'Off' })),
  ] },
  hidden: { title: 'Hidden apps', sub: 'Hide and lock', letter: 'H', build: buildHidden },
  backup: { title: 'Backup', sub: 'Save and restore layout', letter: 'B', build: buildBackup },
  system: { title: 'System', sub: 'Default home, permissions, version', letter: 'S', build: buildSystem },
  wallpaper: { title: 'Wallpaper', build: buildWallpaper },
};
const LAUNCHER_SECTIONS = ['look', 'home', 'drawer', 'icons', 'gestures', 'search', 'hidden', 'backup'];

// Android's own settings pages. Each tries the closest page first; Samsung-only pages fall back to Settings.
const PHONE = [
  ['Connections', 'Wi-Fi, Bluetooth, airplane mode', [{ action: 'android.settings.WIRELESS_SETTINGS' }, { action: 'android.settings.WIFI_SETTINGS' }]],
  ['Connected devices', 'Quick Share, Android Auto', [{ action: 'com.samsung.android.settings.CONNECTED_DEVICES' }, { action: 'android.settings.BLUETOOTH_SETTINGS' }]],
  ['Modes and Routines', 'Sleep, driving, work', [{ pkg: 'com.samsung.android.app.routines' }, { action: 'android.settings.ZEN_MODE_SETTINGS' }]],
  ['Sounds and vibration', 'Ringtone, volume, buzz', [{ action: 'android.settings.SOUND_SETTINGS' }]],
  ['Notifications', 'App alerts, Do not disturb', [{ action: 'android.settings.NOTIFICATION_SETTINGS' }, { action: 'android.settings.ALL_APPS_NOTIFICATION_SETTINGS' }]],
  ['Display', 'Brightness, dark mode, refresh rate', [{ action: 'android.settings.DISPLAY_SETTINGS' }]],
  ['Battery', 'Power saving, charging', [{ action: 'android.intent.action.POWER_USAGE_SUMMARY' }, { action: 'android.settings.BATTERY_SAVER_SETTINGS' }]],
  ['Wallpaper and style', 'Samsung\u2019s wallpaper picker', [], () => call('systemWallpaper').catch(e => toast(e.message))],
  ['Themes', 'Galaxy Themes', [{ pkg: 'com.samsung.android.themestore' }]],
  ['Lock screen and AOD', 'Always On Display, clock', [{ action: 'com.samsung.android.settings.LOCKSCREEN_SETTINGS' }, { action: 'android.settings.LOCK_SCREEN_SETTINGS' }, { action: 'android.settings.SECURITY_SETTINGS' }]],
  ['Security and privacy', 'Screen lock, fingerprint', [{ action: 'android.settings.SECURITY_SETTINGS' }]],
  ['Location', 'Who can see where you are', [{ action: 'android.settings.LOCATION_SOURCE_SETTINGS' }]],
  ['Safety and emergency', 'Emergency SOS, medical info', [{ pkg: 'com.samsung.android.emergency' }, { pkg: 'com.google.android.apps.safetyhub' }]],
  ['Accounts and backup', 'Samsung and Google accounts', [{ action: 'android.settings.SYNC_SETTINGS' }]],
  ['Google services', 'Google account settings', [{ action: 'com.google.android.gms.settings.GOOGLE_SETTINGS' }, { action: 'com.android.settings.action.EXTRA_SETTINGS' }]],
  ['Digital Wellbeing', 'Screen time, bedtime', [{ pkg: 'com.samsung.android.forest' }, { pkg: 'com.google.android.apps.wellbeing' }]],
  ['Device care', 'Storage, memory', [{ pkg: 'com.samsung.android.lool' }, { action: 'android.settings.INTERNAL_STORAGE_SETTINGS' }]],
  ['Apps', 'Default apps, permissions', [{ action: 'android.settings.MANAGE_APPLICATIONS_SETTINGS' }, { action: 'android.settings.APPLICATION_SETTINGS' }]],
  ['Default apps', 'Home, browser, phone, texts', [{ action: 'android.settings.MANAGE_DEFAULT_APPS_SETTINGS' }, { action: 'android.settings.HOME_SETTINGS' }]],
  ['General management', 'Language, date, keyboard', [{ action: 'android.settings.LOCALE_SETTINGS' }]],
  ['Accessibility', 'Vision, hearing, interaction', [{ action: 'android.settings.ACCESSIBILITY_SETTINGS' }]],
  ['Software update', 'Download and install', [{ action: 'android.settings.SYSTEM_UPDATE_SETTINGS' }, { action: 'android.settings.DEVICE_INFO_SETTINGS' }]],
  ['About phone', 'Model, storage, software', [{ action: 'android.settings.DEVICE_INFO_SETTINGS' }]],
  ['All phone settings', 'Opens Android Settings', []],
];
function openPhone(p) { if (p[3]) { p[3](); return; } call('openSettings', { tries: p[2] }).catch(e => toast(e.message)); }

// Search across Tiles and phone settings (used by the hub and by All apps)
const SETTING_WORDS = {
  look: 'wallpaper dim colors palette corners spacing font', home: 'grid lock layout new apps rotate landscape pages effect loop dock',
  drawer: 'drawer open sort columns search color background folders groups', icons: 'icons shape size tint labels names clock 12 24 hour',
  gestures: 'gestures swipe double tap hold two finger home button buzz lock', search: 'search web engine google keyboard badges dots notification',
  hidden: 'hidden hide lock fingerprint', backup: 'backup save restore share reset import', system: 'default home permissions notification accessibility version update',
  wallpaper: 'wallpaper photo picture color blur dim lock screen shuffle daily',
};
function settingsMatches(q) {
  q = q.toLowerCase();
  const out = [];
  for (const k of [...LAUNCHER_SECTIONS, 'system', 'wallpaper']) {
    const p = PAGES[k];
    if ((p.title + ' ' + (p.sub || '') + ' ' + SETTING_WORDS[k]).toLowerCase().includes(q)) out.push({ title: p.title, where: 'Tiles settings', go: () => openSettings(k) });
  }
  for (const p of PHONE) if ((p[0] + ' ' + p[1]).toLowerCase().includes(q)) out.push({ title: p[0], where: 'Phone settings', phone: true, go: () => openPhone(p) });
  return out;
}

function showPage() {
  const key = sstack[sstack.length - 1];
  const p = PAGES[key] || PAGES.hub;
  const view = $('sview');
  view.innerHTML = '';
  view.classList.remove('slide'); void view.offsetWidth; view.classList.add('slide');
  const root = key === 'hub';
  view.append(el('div', { class: 'stitle' + (root ? ' root' : '') },
    el('button', { class: 'back', html: ICONS.back, 'aria-label': 'Back', onclick: settingsBack }),
    el('h1', { text: p.title })));
  const body = el('div', { id: 'sbody', class: 'scroll' });
  view.append(body);
  const r = p.build(body);
  if (r && r.then) r.then(parts => parts && body.append(...[].concat(parts).filter(Boolean)));
  else if (r) body.append(...[].concat(r).filter(Boolean));
}

// ---------- hub ----------
function buildHub(body) {
  const q = el('input', { class: 'search', type: 'search', placeholder: 'Search launcher and phone settings' });
  const results = el('div', { class: 'grp' });
  const main = el('div', { class: 'grp', style: { gap: '14px' } });
  q.addEventListener('input', () => {
    const s = q.value.trim();
    results.innerHTML = ''; main.hidden = !!s;
    if (!s) return;
    const m = settingsMatches(s);
    results.append(el('div', { class: 'box' }, ...(m.length ? m.map(r => rowLink(r.title, r.where, r.go, { phone: r.phone })) : [el('div', { class: 'srow', text: 'Nothing matches.' })])));
  });
  if (NATIVE && !ST.isDefault) main.append(el('div', { class: 'callout' },
    el('div', { class: 'grow' }, el('div', { class: 't', text: 'Make Tiles your home app' }), el('div', { class: 's', text: 'Then the Home button opens Tiles' })),
    el('button', { class: 'pill', text: 'Set', onclick: makeDefault })));
  const quick = el('div', { class: 'quick' });
  main.append(el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Quick' }), quick));
  fillQuick(quick);
  main.append(group('Launcher', ...LAUNCHER_SECTIONS.map((k, i) => rowLink(PAGES[k].title, PAGES[k].sub, () => openSettings(k), { letter: PAGES[k].letter, color: colorOf(i) }))));
  main.append(group('Phone settings open Android\u2019s own page', ...PHONE.map((p, i) => rowLink(p[0], p[1], () => openPhone(p), { letter: p[0][0], color: colorOf(i + 3), phone: true }))));
  main.append(group('This launcher', rowLink('System', 'Default home, permissions, version', () => openSettings('system'), { letter: 'S', color: colorOf(4) })));
  return [q, results, main];
}
async function fillQuick(box) {
  let q = {};
  if (NATIVE) { try { q = await call('getQuick'); } catch (e) {} }
  const onoff = v => v == null ? '' : v ? 'On' : 'Off';
  const items = [
    ['Wi-Fi', onoff(q.wifi), q.wifi, [{ action: 'android.settings.panel.action.WIFI' }, { action: 'android.settings.WIFI_SETTINGS' }]],
    ['Bluetooth', onoff(q.bt), q.bt, [{ action: 'android.settings.BLUETOOTH_SETTINGS' }]],
    ['Volume', q.volume >= 0 && q.volume != null ? q.volume + '%' : '', false, [{ action: 'android.settings.panel.action.VOLUME' }, { action: 'android.settings.SOUND_SETTINGS' }]],
    ['Brightness', q.autoBright == null ? '' : q.autoBright ? 'Auto' : 'Manual', false, [{ action: 'android.settings.DISPLAY_SETTINGS' }]],
    ['Dark mode', onoff(q.dark), q.dark, [{ action: 'android.settings.DARK_THEME_SETTINGS' }, { action: 'android.settings.DISPLAY_SETTINGS' }]],
    ['Do not disturb', onoff(q.dnd), q.dnd, [{ action: 'android.settings.ZEN_MODE_SETTINGS' }, { action: 'android.settings.SOUND_SETTINGS' }]],
  ];
  for (const [t, s, on, tries] of items) box.append(el('button', { class: on ? 'on' : '', onclick: () => call('openSettings', { tries }).catch(e => toast(e.message)) }, el('span', { class: 't', text: t }), el('span', { class: 's', text: s })));
}
async function makeDefault() {
  if (!NATIVE) return;
  try {
    const r = await call('makeDefault');
    if (r && r.isDefault) { toast('Tiles is your home app now'); await refreshStatus(); if (sstack.length) showPage(); }
    else if (r && r.isDefault === false) toast('Still another home app. Pick Tiles under Default apps, Home app.', 'Open', () => call('makeDefault', { page: true }));
  } catch (e) { toast(e.message); }
}

// ---------- groups ----------
function editGroups() {
  actionSheet('Groups', [
    ...X.groupNames.map(n => ({ label: n, fn: () => actionSheet(n, [
      { label: 'Rename', fn: () => promptBox('Rename group', n, v => { X.groupNames = X.groupNames.map(x => x === n ? v : x); for (const k in X.groups) X.groups[k] = X.groups[k].map(x => x === n ? v : x); save(); showPage(); }) },
      { label: 'Delete group', danger: true, fn: () => { X.groupNames = X.groupNames.filter(x => x !== n); for (const k in X.groups) X.groups[k] = X.groups[k].filter(x => x !== n); save(); showPage(); } },
    ]) })),
    { label: '+ New group', fn: () => promptBox('New group', '', v => { if (!X.groupNames.includes(v)) X.groupNames.push(v); save(); showPage(); }) },
  ]);
}

// ---------- hidden apps ----------
async function buildHidden(body) {
  if (S.hideLock && !hiddenUnlocked && NATIVE) {
    const r = await call('unlock', { title: 'Unlock hidden apps' }).catch(() => ({ ok: false }));
    if (r.ok) hiddenUnlocked = true;
    else if ([11, 12, 14].includes(r.code)) { hiddenUnlocked = true; toast('No fingerprint or screen lock is set up, so this opened without one'); }
    else { setTimeout(settingsBack, 50); return []; }
  }
  const list = el('div', { class: 'box' });
  const q = el('input', { class: 'search', type: 'search', placeholder: 'Find an app' });
  const draw = () => {
    list.innerHTML = '';
    const s = q.value.trim().toLowerCase();
    const apps = APPS.filter(a => !s || a.label.toLowerCase().includes(s)).sort((a, b) => (isHidden(b.key) - isHidden(a.key)) || a.label.localeCompare(b.label));
    for (const a of apps.slice(0, 200)) {
      const t = el('button', { class: 'tog' + (isHidden(a.key) ? ' on' : ''), onclick: () => { toggleHidden(a.key); t.classList.toggle('on', isHidden(a.key)); } });
      list.append(el('div', { class: 'srow line' }, el('span', { class: 'av', style: { background: colorOf(hashColor(a.key)) }, text: a.label[0] }), el('div', { class: 'grow' }, el('div', { class: 't', text: a.label })), t));
    }
  };
  q.addEventListener('input', draw);
  draw();
  return [
    el('p', { class: 'note', text: 'Hidden apps leave home and the drawer.' }),
    group('Protection', rowTog('Lock with fingerprint', 'hideLock', 'Asked when you open this page'), rowTog('Hide from search too', 'hideSearch')),
    el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Apps' }), q, list),
    el('p', { class: 'note', text: 'Switched on means hidden. You can still open a hidden app by typing its full name in search, unless Hide from search is on.' }),
  ];
}

// ---------- backups ----------
function backupText() { return JSON.stringify({ app: 'tiles', v: 1, time: Date.now(), S, L, X }); }
async function saveBackupNow(quiet) {
  if (!NATIVE) { if (!quiet) toast('Backups save on the phone'); return; }
  try { await call('saveBackup', { text: backupText() }); S.lastBackup = Date.now(); save(); if (!quiet) toast('Backup saved'); }
  catch (e) { if (!quiet) toast(e.message); }
}
function restoreFrom(text) {
  let j;
  try { j = JSON.parse(text); } catch (e) { toast('That file isn\u2019t a Tiles backup'); return; }
  if (!j || j.app !== 'tiles' || !j.L || !Array.isArray(j.L.pages)) { toast('That file isn\u2019t a Tiles backup'); return; }
  S = Object.assign({}, DEF, j.S || {}); L = j.L; X = Object.assign({ groups: {}, groupNames: [], hidden: [], counts: {}, known: [] }, j.X || {});
  syncApps(); saveNow(); renderHome(); closeSettings();
  toast('Layout restored');
}
async function buildBackup() {
  let list = [];
  if (NATIVE) { try { list = (await call('listBackups')).backups || []; } catch (e) {} }
  const when = t => new Date(t).toLocaleString(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' });
  return [
    group('Your layout',
      rowLink('Save a backup now', S.lastBackup ? 'Last: ' + when(S.lastBackup) : 'None yet', async () => { await saveBackupNow(); showPage(); }),
      rowLink('Restore from a backup', list.length + ' saved', () => {
        if (!list.length) { toast('No backups yet'); return; }
        actionSheet('Pick a backup', list.slice(0, 12).map(b => ({ label: when(b.time), fn: () => confirmBox('Restore this backup?', 'Your home screen goes back to how it was on ' + when(b.time) + '.', 'Restore', async () => {
          try { restoreFrom((await call('readBackup', { name: b.name })).text); } catch (e) { toast(e.message); }
        }) })));
      }),
      rowTog('Back up every week', 'weekly', 'Saved on your phone')),
    group('Move in and out',
      rowLink('Share layout as a file', 'Send it to yourself or another phone', () => call('shareBackup', { text: backupText() }).catch(e => toast(e.message))),
      rowLink('Restore from a file', 'A Tiles layout file you saved', async () => {
        try { const r = await call('pickBackupFile'); if (r && r.text) confirmBox('Restore this file?', 'Your home screen changes to the layout in the file.', 'Restore', () => restoreFrom(r.text)); }
        catch (e) { toast(e.message); }
      })),
    group('Start over', rowLink('Reset home to default', 'Tiles, folders and colors go back to the start', () => confirmBox('Reset home?', 'Your tiles and folders go back to the first layout. Settings stay. Save a backup first if you might want this layout again.', 'Reset', async () => {
      let defs = {}; if (NATIVE) { try { defs = await call('defaults'); } catch (e) {} }
      buildDefault(defs); saveNow(); renderHome(); closeSettings(); toast('Home reset');
    }, true))),
    el('p', { class: 'note', text: 'Backups hold your tiles, folders, colors and settings. They stay on your phone unless you share the file. Importing a layout from One UI or Nova isn\u2019t in this build yet.' }),
  ];
}

// ---------- system ----------
let latestBuild = 0;
async function checkUpdate(quiet) {
  if (!NATIVE || !APP_BUILD) { if (!quiet) toast('Updates check on the phone'); return; }
  try { const r = await fetch(REL + 'version.json?t=' + Date.now()); latestBuild = +JSON.parse(await r.text()).build || 0; } catch (e) { if (!quiet) toast('Couldn\u2019t check right now'); return; }
  if (latestBuild > APP_BUILD) toast('A new Tiles is out (build ' + latestBuild + ')', 'Update', installUpdate);
  else if (!quiet) toast('You have the newest build');
}
async function installUpdate() {
  try {
    if (T.addListener) T.addListener('progress', p => { if (p.pct >= 0) toast('Downloading ' + p.pct + '%'); });
    const r = await call('installUpdate');
    if (r && r.needsPermission) toast('Allow installs from Tiles, then tap Update again');
  } catch (e) { toast(e.message, 'Browser', () => call('openUrl', { url: REL + 'launcher.apk' })); }
}
async function buildSystem() {
  await refreshStatus();
  return [
    group('Home app',
      rowLink('Default home app', ST.isDefault ? 'This launcher' : 'Another app right now', makeDefault, { value: ST.isDefault ? 'Tiles' : 'Set' }),
      rowTog('Show Settings tile on home', 'settingsTile')),
    group('Permissions',
      rowLink('Notification access', 'For dots on tiles', () => call('openNotifAccess'), { value: ST.notifAccess ? 'On' : 'Off' }),
      rowLink('Accessibility', 'For double-tap to lock', () => call('openAccessibility'), { value: ST.lockAccess ? 'On' : 'Off' }),
      rowLink('App info for Tiles', 'Allow restricted settings is under the three dots', () => call('appInfo', { pkg: 'io.github.jwillhub.tiles' }))),
    el('p', { class: 'note', text: 'Android blocks notification access and accessibility for apps installed from a download until you allow it. If a switch is grayed out: open App info for Tiles, tap the three dots at the top, pick Allow restricted settings, then try the switch again.' }),
    group('About',
      el('div', { class: 'srow line' }, el('div', { class: 'grow' }, el('div', { class: 't', text: 'Version' })), el('span', { class: 'v', text: APP_BUILD ? 'build ' + APP_BUILD : 'preview' })),
      rowLink('Check for updates', 'From GitHub', () => checkUpdate(false)),
      rowLink('Download page', 'Opens the newest APK in your browser', () => call('openUrl', { url: REL + 'launcher.apk' }), { phone: true })),
  ];
}

// ---------- wallpaper ----------
const WP = { path: null, color: null, picks: [] };
async function loadWallColors() {
  if (!NATIVE) return;
  try { const r = await call('getWallColors'); wallPal = paletteFromWall(r.colors); } catch (e) {}
  if (S.palette === 'wall') renderHome();
}
async function buildWallpaper() {
  if (NATIVE) { try { WP.picks = (await call('listPicks')).paths || []; } catch (e) { WP.picks = []; } }
  const hp = el('div', { class: 'wp' }), lp = el('div', { class: 'wp' });
  const hImg = el('div', { class: 'img' }), lImg = el('div', { class: 'img' });
  const hShade = el('div', { class: 'shade' }), lShade = el('div', { class: 'shade' });
  const mini = el('div', { class: 'mg' });
  [[2, 2, 0], [2, 1, 1], [2, 1, 5], [4, 1, 2], [1, 1, 7], [2, 1, 3], [1, 1, 4]].forEach(([w, h, c]) => mini.append(el('i', { style: { gridColumn: 'span ' + w, gridRow: 'span ' + h, background: colorOf(c) } })));
  const now = new Date();
  hp.append(hImg, hShade, el('div', { class: 'fg' }, el('div', { class: 'mt', text: fmtTime(now.getTime()) }), mini), el('span', { class: 'lbl', text: 'Home' }));
  lp.append(lImg, lShade, el('div', { class: 'fg lk' }, el('div', { class: 'mt', text: fmtTime(now.getTime()) }), el('div', { style: { fontSize: '11px', fontWeight: 600 }, text: now.toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' }) })), el('span', { class: 'lbl', text: 'Lock screen' }));
  const drop = el('span', { class: 'drop', text: 'Tap to pick a picture' });
  hp.append(drop);
  hp.addEventListener('click', pickPhoto);
  const paint = () => {
    const bg = WP.path ? `url("${fileSrc(WP.path)}")` : 'none';
    const col = WP.color || 'transparent';
    for (const i of [hImg, lImg]) { i.style.backgroundImage = bg; i.style.backgroundColor = WP.path ? 'transparent' : col; i.style.filter = WP.path && S.wpBlur ? `blur(${(S.wpBlur * .35).toFixed(1)}px)` : 'none'; }
    hShade.style.opacity = (S.dim / 100).toFixed(2);
    lShade.style.opacity = '0';
    drop.hidden = !!(WP.path || WP.color);
    lp.style.opacity = S.wpWhich === 'home' ? '.35' : '1';
    hp.style.opacity = S.wpWhich === 'lock' ? '.35' : '1';
    thumbs.querySelectorAll('button').forEach(b => b.classList.toggle('on', b.dataset.p === WP.path));
    setBtn.disabled = !(WP.path || WP.color);
    setBtn.style.opacity = setBtn.disabled ? '.45' : '1';
  };
  async function pickPhoto() {
    if (!NATIVE) { toast('Picking photos works on the phone'); return; }
    try {
      const r = await call('pickImage');
      if (r && r.path) { WP.path = r.path; WP.color = null; WP.picks = [r.path, ...WP.picks.filter(p => p !== r.path)]; drawThumbs(); paint(); }
    } catch (e) { toast(e.message); }
  }
  const thumbs = el('div', { class: 'thumbs' });
  const drawThumbs = () => {
    thumbs.innerHTML = '';
    for (const p of WP.picks) {
      const b = el('button', { 'data-p': p, style: { backgroundImage: `url("${fileSrc(p)}")` } });
      let lpT = 0, held = false;
      b.addEventListener('pointerdown', () => { held = false; lpT = setTimeout(() => { held = true; confirmBox('Remove this picture?', 'It leaves your recent picks and the daily shuffle.', 'Remove', async () => { await call('removePick', { path: p }).catch(() => {}); WP.picks = WP.picks.filter(x => x !== p); if (WP.path === p) WP.path = null; drawThumbs(); paint(); }, true); }, 500); });
      b.addEventListener('pointerup', () => { clearTimeout(lpT); if (!held) { WP.path = p; WP.color = null; paint(); } });
      b.addEventListener('pointercancel', () => clearTimeout(lpT));
      thumbs.append(b);
    }
  };
  drawThumbs();
  const colors = el('div', { class: 'swatches', style: { flexWrap: 'wrap', justifyContent: 'flex-start', gap: '10px' } });
  ['#2B2E33', '#3A3F46', '#1C1E22', ...PALETTES.earth, '#6F6A60', '#3E4A3D'].forEach(c => {
    const b = el('button', { class: 'sw', style: { background: c } });
    b.addEventListener('click', () => { WP.color = c; WP.path = null; colors.querySelectorAll('.sw').forEach(s => s.classList.remove('on')); b.classList.add('on'); paint(); });
    colors.append(b);
  });
  const colorBox = el('div', { class: 'srow', hidden: true }, el('div', { class: 't', text: 'Pick a color' }), colors);
  const setBtn = el('button', { class: 'pill sand wide', text: 'Set wallpaper', onclick: async () => {
    if (!NATIVE) { toast('Setting the wallpaper works on the phone'); return; }
    setBtn.textContent = 'Setting...';
    try {
      await call('setWallpaper', { path: WP.path || undefined, color: WP.color || '#3A3F46', which: S.wpWhich, blur: WP.path ? S.wpBlur : 0 });
      toast('Wallpaper set' + (S.wpWhich === 'both' ? ' on home and lock screen' : S.wpWhich === 'home' ? ' on home' : ' on the lock screen'));
      if (S.wpMatch) { setTimeout(async () => { await loadWallColors(); if (S.palette !== 'wall') { set('palette', 'wall'); } }, 1500); }
    } catch (e) { toast(e.message); }
    setBtn.textContent = 'Set wallpaper';
  } });
  const blurRow = rowSlider('Blur (added when you set it)', 'wpBlur', 0, 25, 1, v => v ? String(v) : 'Off', () => paint());
  const dimRow = rowSlider('Dim (on home, changes right away)', 'dim', 0, 70, 5, v => v + '%', v => { $('dim').style.opacity = (v / 100).toFixed(2); paint(); });
  const out = [
    el('div', { class: 'wps' }, hp, lp),
    WP.picks.length ? el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Your recent picks' }), thumbs) : thumbs,
    group('Pick from',
      el('div', { class: 'srow' }, el('div', { class: 'optgrid', style: { '--n': 3 } },
        el('button', { class: 'opt soft', text: 'Your photos', onclick: pickPhoto }),
        el('button', { class: 'opt soft', text: 'Samsung', onclick: () => call('systemWallpaper').catch(e => toast(e.message)) }),
        el('button', { class: 'opt soft', text: 'Solid color', onclick: () => { colorBox.hidden = !colorBox.hidden; } }))),
      colorBox),
    group('Use it on', el('div', { class: 'srow' }, seg('wpWhich', [['home', 'Home'], ['lock', 'Lock screen'], ['both', 'Both']], () => paint()))),
    group('Make tiles easy to read', dimRow, blurRow),
    group('Extras',
      rowTog('Match tile colors to wallpaper', 'wpMatch', 'Uses muted colors from the picture', v => { if (v) { loadWallColors().then(() => set('palette', 'wall')); } else if (S.palette === 'wall') set('palette', 'earth'); }),
      rowTog('New picture every day', 'wpShuffle', 'Rotates through your recent picks at 4 AM', v => {
        if (v && WP.picks.length < 2) { toast('Pick at least 2 photos first'); return false; }
        call('setShuffle', { on: v, which: S.wpWhich, blur: S.wpBlur }).catch(() => {});
      })),
    setBtn,
    el('p', { class: 'note', text: 'Samsung opens the phone\u2019s own wallpaper picker. Blur is baked into the picture when you press Set wallpaper. Dim only darkens home, not the lock screen.' }),
  ];
  setTimeout(paint, 0);
  return out;
}
