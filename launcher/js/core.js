'use strict';
// Tiles core: the phone bridge, saved state, colors, the tile layout model and small UI helpers.

const C = window.Capacitor;
const NATIVE = !!(C && C.isNativePlatform && C.isNativePlatform());
const T = NATIVE ? ((C.Plugins && C.Plugins.Tiles) || C.registerPlugin('Tiles')) : null;
const BUILD = '__BUILDNUM__';
const APP_BUILD = /^\d+$/.test(BUILD) ? +BUILD : 0;
const REL = 'https://github.com/JWillHub/Claude-/releases/download/launcher-latest/';
const INK = '#F3F1EC', DARK = '#1B1B1B';
if (!NATIVE) document.body.classList.add('browser');

const $ = id => document.getElementById(id);
function el(tag, attrs, ...kids) {
  const e = document.createElement(tag);
  if (attrs) for (const k in attrs) {
    const v = attrs[k];
    if (v == null || v === false) continue;
    if (k === 'class') e.className = v;
    else if (k === 'style' && typeof v === 'object') Object.assign(e.style, v);
    else if (k === 'text') e.textContent = v;
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
    else if (k === 'html') e.innerHTML = v;
    else e.setAttribute(k, v === true ? '' : v);
  }
  for (const c of kids.flat()) if (c != null && c !== false) e.append(c.nodeType ? c : document.createTextNode(String(c)));
  return e;
}
function call(name, args) {
  if (!T || !T[name]) return Promise.reject(new Error('Only works on the phone'));
  return T[name](args || {});
}
const fileSrc = p => (NATIVE && p && C.convertFileSrc) ? C.convertFileSrc(p) : (p || '');
const uid = () => Math.random().toString(36).slice(2, 9) + Date.now().toString(36).slice(-3);
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const ICONS = {
  back: '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 6l-6 6 6 6"/></svg>',
  gear: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/></svg>',
  out: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 4h6v6"/><path d="M20 4l-9 9"/><path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/></svg>',
  down: '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M6 9l6 6 6-6"/></svg>',
};

// ---------- colors ----------
const PALETTES = {
  earth: ['#8E4535', '#57633A', '#2E4561', '#5E4456', '#4A5560', '#B9A274', '#8A9A82', '#B07F72'],
  dusk: ['#6A4A63', '#3E5470', '#7C5A55', '#4B4F6B', '#55606E', '#B59C8A', '#8C8FA8', '#A97F8E'],
  forest: ['#3F5B45', '#5E6B3A', '#2F4F55', '#6B5A3E', '#4A5A52', '#A8A070', '#7F9A82', '#9C8468'],
};
const COLOR_NAMES = ['rust', 'olive', 'navy', 'plum', 'slate', 'sand', 'sage', 'rose'];
let wallPal = null;
const hex2rgb = h => { h = h.replace('#', ''); return [0, 2, 4].map(i => parseInt(h.substr(i, 2), 16)); };
const rgb2hex = c => '#' + c.map(v => clamp(Math.round(v), 0, 255).toString(16).padStart(2, '0')).join('').toUpperCase();
function lum(hex) {
  const [r, g, b] = hex2rgb(hex).map(v => { v /= 255; return v <= .03928 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); });
  return .2126 * r + .7152 * g + .0722 * b;
}
function rgb2hsl([r, g, b]) {
  r /= 255; g /= 255; b /= 255;
  const mx = Math.max(r, g, b), mn = Math.min(r, g, b); let h = 0, s = 0; const l = (mx + mn) / 2;
  if (mx !== mn) {
    const d = mx - mn; s = l > .5 ? d / (2 - mx - mn) : d / (mx + mn);
    h = mx === r ? (g - b) / d + (g < b ? 6 : 0) : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h /= 6;
  }
  return [h, s, l];
}
function hsl2rgb([h, s, l]) {
  if (!s) return [l * 255, l * 255, l * 255];
  const f = (p, q, t) => { if (t < 0) t += 1; if (t > 1) t -= 1; if (t < 1 / 6) return p + (q - p) * 6 * t; if (t < 1 / 2) return q; if (t < 2 / 3) return p + (q - p) * (2 / 3 - t) * 6; return p; };
  const q = l < .5 ? l * (1 + s) : l + s - l * s, p = 2 * l - q;
  return [f(p, q, h + 1 / 3) * 255, f(p, q, h) * 255, f(p, q, h - 1 / 3) * 255];
}
// Eight muted tile colors from the wallpaper's main colors (never bright)
function paletteFromWall(colors) {
  if (!colors || !colors.length) return null;
  const base = colors.map(c => rgb2hsl(hex2rgb(c)));
  const out = [];
  const lights = [.30, .38, .26, .34, .42, .62, .55, .50];
  for (let i = 0; i < 8; i++) {
    const [h, s] = base[i % base.length];
    const hh = (h + (i >= base.length ? (i % 3 - 1) * .06 : 0) + 1) % 1;
    out.push(rgb2hex(hsl2rgb([hh, clamp(s, .12, .34), lights[i]])));
  }
  return out;
}
function pal() { return (S.palette === 'wall' && wallPal) ? wallPal : (PALETTES[S.palette] || PALETTES.earth); }
function colorOf(c) { const p = pal(); return p[((c | 0) % p.length + p.length) % p.length]; }
function textOn(hex) {
  if (S.labelColor === 'light') return INK;
  if (S.labelColor === 'dark') return DARK;
  return lum(hex) > .2 ? DARK : INK;
}
function hashColor(s) { let h = 0; for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0; return Math.abs(h) % 8; }

// ---------- saved state ----------
const DEF = {
  // look
  palette: 'earth', corners: 'soft', spacing: 'normal', font: 'inter', dim: 0,
  // home screen
  grid: '4x6', lock: false, addNew: false, rotate: false, effect: 'slide', loop: false, dockCount: 4, dockBg: 'none',
  // drawer
  drawerOpen: 'both', sort: 'az', drawerCols: 4, drawerSearch: true, groupColor: false, drawerDim: 82, folderStyle: 'grid', folderInDrawer: false,
  // icons and labels
  icons: false, iconShape: 'squircle', iconSize: 100, iconTint: false, labels: true, labelSize: 'm', labelColor: 'auto', clock24: false, clockStyle: 'big',
  // gestures
  g_up: 'apps', g_down: 'notifications', g_right: 'today', g_left: 'none', g_two: 'quick', g_double: 'lock', g_hold: 'edit', g_home: 'first', buzz: true,
  // search and badges
  s_settings: true, s_web: true, engine: 'google', kbNow: false, badges: 'dot', badgeFolders: true,
  // hidden apps
  hideLock: false, hideSearch: false,
  // backup, system
  weekly: true, lastBackup: 0, settingsTile: false,
  // wallpaper
  wpWhich: 'both', wpBlur: 0, wpMatch: false, wpShuffle: false,
};
const LS = 'tiles.v1';
let S = Object.assign({}, DEF);
let L = null;               // { pages: [[item]], dock: [item] }
let X = { groups: {}, groupNames: ['Work', 'Money', 'Fun'], hidden: [], counts: {}, known: [], tour: false };
function loadState() {
  try {
    const j = JSON.parse(localStorage.getItem(LS) || 'null');
    if (j) { S = Object.assign({}, DEF, j.S || {}); L = j.L || null; X = Object.assign(X, j.X || {}); }
  } catch (e) {}
}
let saveT = 0;
function save() { clearTimeout(saveT); saveT = setTimeout(saveNow, 150); }
function saveNow() { try { localStorage.setItem(LS, JSON.stringify({ S, L, X })); } catch (e) {} }
function gridDims() { const [c, r] = String(S.grid).split('x').map(Number); return { cols: c || 4, rows: r || 6 }; }

// ---------- apps ----------
let APPS = [], APPMAP = {}, PKGMAP = {};
const DEMO = ['Banking+', 'Beam', 'Calendar', 'Camera', 'Chrome', 'Dawn', 'Gallery', 'Gmail', 'Ledger', 'Lumen', 'Maps', 'Messages', 'Phone', 'Settings', 'Spotify', 'YouTube', 'Outlook', 'UA Desk', 'Common Ground', 'Resource Map', 'Clock', 'Car mode']
  .map((n, i) => ({ key: 'demo.' + n.toLowerCase().replace(/\W/g, '') + '/.Main', pkg: 'demo.' + n.toLowerCase().replace(/\W/g, ''), label: n, icon: '', installed: i }));
async function loadApps() {
  let list = DEMO;
  if (NATIVE) { try { list = (await call('getApps')).apps || []; } catch (e) { list = APPS.length ? APPS : []; } }
  APPS = list.filter(a => !a.self).sort((a, b) => a.label.localeCompare(b.label, undefined, { sensitivity: 'base' }));
  APPMAP = {}; PKGMAP = {};
  for (const a of APPS) { APPMAP[a.key] = a; (PKGMAP[a.pkg] = PKGMAP[a.pkg] || []).push(a); }
}
const app = k => APPMAP[k];
const appLabel = k => (APPMAP[k] && APPMAP[k].label) || 'App';
const isHidden = k => X.hidden.includes(k);

// ---------- status from the phone ----------
let ST = { alarm: 0, battery: -1, charging: false, isDefault: !NATIVE, notifAccess: false, lockAccess: false, build: '', badges: { counts: {}, connected: false } };
let BADGES = {};
async function refreshStatus() {
  if (!NATIVE) return;
  try { ST = await call('getStatus'); BADGES = (ST.badges && ST.badges.counts) || {}; } catch (e) {}
}

// ---------- layout model ----------
function newItem(t, extra) { return Object.assign({ id: uid(), t, w: 1, h: 1, c: 0, shows: 'name' }, extra || {}); }
function appItem(key, w, h, shows, c) { return newItem('app', { key, w: w || 1, h: h || 1, shows: shows || 'name', c: c == null ? hashColor(key) : c }); }
function visible(items) { return items.filter(it => !(it.t === 'app' && isHidden(it.key))); }
// First-fit packing in reading order, like a CSS grid with dense flow
function pack(items, cols) {
  const occ = [], pos = [];
  const free = (x, y, w, h) => { for (let j = y; j < y + h; j++) for (let i = x; i < x + w; i++) if (occ[j] && occ[j][i]) return false; return true; };
  for (const it of items) {
    const w = Math.min(it.w || 1, cols), h = it.h || 1;
    let done = false;
    for (let y = 0; !done && y < 400; y++) for (let x = 0; x + w <= cols && !done; x++) {
      if (free(x, y, w, h)) {
        for (let j = y; j < y + h; j++) { occ[j] = occ[j] || []; for (let i = x; i < x + w; i++) occ[j][i] = 1; }
        pos.push({ x, y, w, h }); done = true;
      }
    }
  }
  return pos;
}
let holdPage = -1;
// Keeps every page within its rows: tiles that don't fit move to the next page
function reflow() {
  const { cols, rows } = gridDims();
  if (!L.pages.length) L.pages.push([]);
  for (let p = 0; p < L.pages.length; p++) {
    const items = L.pages[p];
    items.forEach(it => { it.w = Math.min(it.w || 1, cols); it.h = Math.min(it.h || 1, rows); });
    const vis = visible(items), pos = pack(vis, cols), over = new Set();
    vis.forEach((it, i) => { if (pos[i].y + pos[i].h > rows) over.add(it); });
    if (over.size) {
      L.pages[p] = items.filter(it => !over.has(it));
      if (!L.pages[p + 1]) L.pages.push([]);
      L.pages[p + 1] = [...over, ...L.pages[p + 1]];
    }
  }
  for (let p = L.pages.length - 1; p > 0; p--) if (!L.pages[p].length && p !== holdPage) L.pages.splice(p, 1);
  const cap = dockCap();
  L.dock.forEach(it => { it.w = 1; it.h = 1; });
  if (L.dock.length > cap) { const extra = L.dock.splice(cap); L.pages[L.pages.length - 1].push(...extra); }
}
function dockCap() { return Math.max(0, S.dockCount - (S.drawerOpen === 'swipe' ? 0 : 1)); }
// Where an item lives: { arr, idx, where: 'page' | 'dock' | 'folder', p }
function locate(id) {
  for (let p = 0; p < L.pages.length; p++) { const i = L.pages[p].findIndex(x => x.id === id); if (i >= 0) return { arr: L.pages[p], idx: i, where: 'page', p }; }
  const d = L.dock.findIndex(x => x.id === id);
  if (d >= 0) return { arr: L.dock, idx: d, where: 'dock', p: -1 };
  return null;
}
function findItem(id) { const l = locate(id); return l ? l.arr[l.idx] : null; }
function allItems() { return [...L.pages.flat(), ...L.dock]; }
function onHome(key) { return allItems().some(it => (it.t === 'app' && it.key === key) || (it.t === 'folder' && it.apps.includes(key))); }
function addToHome(key) {
  const it = appItem(key);
  const { cols, rows } = gridDims();
  for (const pg of L.pages) {
    const pos = pack(visible([...pg, it]), cols), last = pos[pos.length - 1];
    if (last && last.y + last.h <= rows) { pg.push(it); return it; }
  }
  L.pages.push([it]);
  return it;
}

// Keeps the home layout in step with the apps on the phone
function syncApps() {
  if (!APPS.length) return;
  const fix = it => {
    if (it.t !== 'app') return true;
    if (APPMAP[it.key]) return true;
    const pkg = it.key.split('/')[0], alt = PKGMAP[pkg];
    if (alt && alt.length) { it.key = alt[0].key; return true; }
    return false;
  };
  const fixFolder = f => {
    f.apps = f.apps.map(k => APPMAP[k] ? k : ((PKGMAP[k.split('/')[0]] || [])[0] || {}).key).filter(Boolean);
    f.apps = [...new Set(f.apps)];
  };
  const clean = arr => {
    const out = [];
    for (const it of arr) {
      if (it.t === 'folder') {
        fixFolder(it);
        if (it.apps.length >= 2) out.push(it);
        else if (it.apps.length === 1) out.push(appItem(it.apps[0], it.w, it.h, 'name', it.c));
      } else if (fix(it)) out.push(it);
    }
    return out;
  };
  L.pages = L.pages.map(clean);
  L.dock = clean(L.dock);
  const keys = APPS.map(a => a.key);
  if (X.known.length && S.addNew) for (const k of keys) if (!X.known.includes(k) && !onHome(k)) addToHome(k);
  X.known = keys;
  X.hidden = X.hidden.filter(k => APPMAP[k]);
  reflow();
  save();
}

// The first layout: his own apps first, then common ones, laid out like the mockup
function buildDefault(defs) {
  const byPkg = (...pkgs) => { for (const p of pkgs) if (p && PKGMAP[p]) return PKGMAP[p][0].key; return null; };
  const byName = (...names) => { for (const n of names) { const a = APPS.find(x => x.label.toLowerCase() === n.toLowerCase()); if (a) return a.key; } return null; };
  const used = new Set();
  const pick = k => (k && !used.has(k)) ? (used.add(k), k) : null;
  const dock = [];
  for (const k of [byPkg(defs.dial, 'com.samsung.android.dialer', 'com.google.android.dialer') || byName('Phone'),
                   byPkg(defs.sms, 'com.samsung.android.messaging', 'com.google.android.apps.messaging') || byName('Messages'),
                   byPkg(defs.camera, 'com.sec.android.app.camera', 'com.google.android.GoogleCamera') || byName('Camera')]) {
    const kk = k && !used.has(k) ? k : null;
    if (kk) { used.add(kk); dock.push(appItem(kk, 1, 1, 'name', 4)); }
  }
  const page = [];
  const add = (k, w, h, shows, c) => { if (k) page.push(appItem(k, w, h, shows, c)); };
  add(pick(byPkg('io.github.jwillhub.dawn', defs.clock, 'com.sec.android.app.clockpackage', 'com.google.android.deskclock') || byName('Dawn', 'Clock')), 2, 2, 'alarm', 0);
  add(pick(byPkg('io.github.jwillhub.ledger') || byName('Ledger')), 2, 1, 'name', 1);
  add(pick(byPkg('com.samsung.android.calendar', 'com.google.android.calendar') || byName('Calendar')), 2, 1, 'date', 5);
  add(pick(byPkg('io.github.jwillhub.lumen') || byName('Lumen')), 4, 1, 'name', 2);
  add(pick(byPkg('io.github.jwillhub.beam') || byName('Beam')), 1, 1, 'name', 7);
  add(pick(byPkg('io.github.jwillhub.bankingplus') || byName('Banking+')), 2, 1, 'name', 3);
  const work = ['io.github.jwillhub.uadesk', 'com.microsoft.office.outlook', 'com.microsoft.teams']
    .map(p => byPkg(p)).filter(k => k && !used.has(k));
  if (work.length >= 2) { work.forEach(k => used.add(k)); page.push(newItem('folder', { name: 'Work', apps: work, c: 4, shows: 'count' })); }
  const common = [defs.browser, 'com.android.chrome', 'com.google.android.gm', 'com.google.android.youtube', 'com.spotify.music', 'com.google.android.apps.maps', 'com.sec.android.gallery3d', 'com.google.android.apps.photos', 'com.android.settings'];
  for (const p of common) { if (page.length >= 12) break; const k = pick(byPkg(p)); if (k) add(k, 1, 1, 'name'); }
  for (const a of APPS) { if (page.length >= 8) break; const k = pick(a.key); if (k) add(k, 1, 1, 'name'); }
  L = { pages: [page], dock };
  reflow();
}

// ---------- small UI helpers ----------
let tt = 0;
function toast(msg, act, fn) {
  const t = $('toast');
  t.innerHTML = '';
  t.append(el('span', { text: msg }));
  if (act) t.append(el('button', { text: act, onclick: () => { t.classList.remove('show'); fn && fn(); } }));
  t.classList.add('show');
  clearTimeout(tt);
  tt = setTimeout(() => t.classList.remove('show'), act ? 5200 : 2600);
}
function haptic(kind) { if (S.buzz && T) call('haptic', { kind: kind || 'tick' }).catch(() => {}); }

// Overlay stack: each open layer gets a close function, so Back closes the top one
const layers = [];
function pushLayer(name, close) { layers.push({ name, close }); }
function popLayer(name) { const i = layers.map(l => l.name).lastIndexOf(name); if (i >= 0) layers.splice(i, 1); }
function closeTop() { const l = layers[layers.length - 1]; if (l) { l.close(); return true; } return false; }
function closeAll() { while (layers.length) layers[layers.length - 1].close(); }

function openOverlay(name, build, cls) {
  const o = el('div', { class: 'overlay open ' + (cls || '') });
  const close = () => { o.remove(); popLayer(name); };
  const bd = el('div', { class: 'backdrop', onclick: close });
  o.append(bd);
  build(o, close);
  document.body.append(o);
  pushLayer(name, close);
  return close;
}
function actionSheet(title, items) {
  return openOverlay('menu', (o, close) => {
    const list = el('div', { class: 'menu-list' });
    for (const it of items) if (it) list.append(el('button', { class: it.danger ? 'danger' : '', text: it.label, onclick: () => { close(); it.fn(); } }));
    o.append(el('div', { class: 'panel bottom' }, title ? el('h2', { text: title }) : null, list));
  });
}
function confirmBox(title, text, ok, fn, danger) {
  return openOverlay('confirm', (o, close) => {
    o.append(el('div', { class: 'panel center' },
      el('h2', { text: title }), text ? el('p', { class: 'note', text }) : null,
      el('div', { class: 'btnrow' },
        el('button', { class: 'pill ghosty', text: 'Cancel', onclick: close }),
        el('button', { class: 'pill ' + (danger ? 'danger' : 'sand'), text: ok, onclick: () => { close(); fn(); } }))));
  });
}
function promptBox(title, value, fn) {
  return openOverlay('prompt', (o, close) => {
    const f = el('input', { class: 'field', value: value || '', maxlength: 40 });
    const done = () => { const v = f.value.trim(); close(); if (v) fn(v); };
    f.addEventListener('keydown', e => { if (e.key === 'Enter') done(); });
    o.append(el('div', { class: 'panel bottom' }, el('h2', { text: title }), f,
      el('div', { class: 'btnrow' }, el('button', { class: 'pill ghosty', text: 'Cancel', onclick: close }), el('button', { class: 'pill sand', text: 'Save', onclick: done }))));
    setTimeout(() => f.focus(), 60);
  });
}
function fmtTime(ms, withAp) {
  const d = new Date(ms);
  if (S.clock24) return d.getHours().toString().padStart(2, '0') + ':' + d.getMinutes().toString().padStart(2, '0');
  let h = d.getHours() % 12 || 12; const m = d.getMinutes().toString().padStart(2, '0');
  return h + ':' + m + (withAp ? (d.getHours() < 12 ? ' AM' : ' PM') : '');
}

// Insets from the phone: status bar, navigation bar and keyboard
window.setInsets = (t, b, l, r, k) => {
  const s = document.documentElement.style;
  s.setProperty('--st', (t || 0) + 'px'); s.setProperty('--sb', (b || 0) + 'px');
  s.setProperty('--sl', (l || 0) + 'px'); s.setProperty('--sr', (r || 0) + 'px'); s.setProperty('--kb', (k || 0) + 'px');
  if (window.sizeRows) requestAnimationFrame(window.sizeRows);
};
