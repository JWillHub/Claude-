// Ledger: a dark, one-day-at-a-time work calendar. Everything is kept on the phone (localStorage).
(() => {
'use strict';
const KEY = 'ledger.v1';
const BUILD = '__BUILD__';
const ZOOM = { compact: 1, normal: 1.25, large: 1.6 }; // pixels per minute
// no grays: every choice is a clear color, and purple is a strong purple (the old lavender #A78BFA read as gray)
const PURPLE = '#A855F7';
const BROWN = '#C08457'; // was a choice until Dec 23; Josh had it taken out
const PALETTE = ['#FB923C','#F87171','#FACC15','#4ADE80','#2DD4BF','#60A5FA',PURPLE,'#F472B6'];
// a color from outside the picker (one Outlook sends) becomes the nearest picker color, never orange, which marks now
function snapColor(hex) {
  const h = String(hex || '').toUpperCase(); if (!h || PALETTE.includes(h)) return h;
  if (!/^#[0-9A-F]{6}$/.test(h)) return '';
  const rgb = (x) => { const n = parseInt(x.slice(1), 16); return [(n >> 16) & 255, (n >> 8) & 255, n & 255]; };
  const a = rgb(h); let best = '', bd = Infinity;
  PALETTE.filter((c) => c !== '#FB923C').forEach((c) => { const b = rgb(c), dd = (a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2 + (a[2] - b[2]) ** 2; if (dd < bd) { bd = dd; best = c; } });
  return best;
}
const DEFAULTS = () => ({
  settings: {
    start: 480, end: 1140, label: 'title',
    clock24: false, zoom: 'normal', vibrate: true,
    presets: [60, 120, 180, 240],
    types: [
      { id: 'appt', name: 'Appointment', color: '#2DD4BF' },
      { id: 'paper', name: 'Paperwork', color: '#FACC15' },
      { id: 'meet', name: 'Meeting', color: PURPLE },
      { id: 'group', name: 'Group', color: '#60A5FA' },
      { id: 'lunch', name: 'Lunch', color: '#F472B6' }
    ]
  },
  days: {},
  repeats: []
});

// ---------- storage ----------
let S;
try { S = JSON.parse(localStorage.getItem(KEY)); } catch (e) { S = null; }
if (!S || !S.settings || !S.days) S = DEFAULTS();
S.settings = Object.assign(DEFAULTS().settings, S.settings);
S.repeats = S.repeats || [];
// the day always runs 8 AM to 7 PM, and every new slot starts at 30 minutes
S.settings.start = 480; S.settings.end = 1140;
// lengths now default to whole hours
if (S.settings.presets.join() === '15,30,45,60,90,120') S.settings.presets = [60, 120, 180, 240];
S.settings.types.forEach((t) => { if (t.color.toUpperCase() === '#F5F5F5') { const used = S.settings.types.map((x) => x.color); t.color = ['#2DD4BF', '#F472B6', '#4ADE80', '#FACC15', '#F87171'].find((c) => !used.includes(c)) || '#2DD4BF'; } });
['mode', 'minGap', 'workdays', 'startAt', 'weekFoot'].forEach((k) => delete S.settings[k]);
// once: the old lavender becomes the new purple everywhere, gray types get a free color, and slots set to gray follow their type
function migrateColors() {
  if (S.settings.palV >= 3) return;
  if (S.settings.palV !== 2) {
  const OLD_PURPLE = '#A78BFA', GRAYS = ['#9CA3AF', '#52525B'];
  const up = (c) => String(c || '').toUpperCase();
  S.settings.types.forEach((t) => { if (up(t.color) === OLD_PURPLE) t.color = PURPLE; });
  S.settings.types.forEach((t) => {
    if (!GRAYS.includes(up(t.color))) return;
    const used = S.settings.types.map((x) => up(x.color));
    t.color = ['#FACC15', '#F472B6', '#F87171', '#4ADE80'].find((c) => !used.includes(c)) || '#F472B6';
  });
  const fix = (x) => { if (up(x.color) === OLD_PURPLE) x.color = PURPLE; else if (GRAYS.includes(up(x.color))) x.color = ''; };
  Object.values(S.days).forEach((d) => (d.items || []).forEach(fix));
  S.repeats.forEach(fix);
  }
  // Dec 23: brown is no longer a choice; brown types get a free picker color, slots set to brown follow their type,
  // and any other color from outside the picker becomes the nearest picker color
  const up = (c) => String(c || '').toUpperCase();
  S.settings.types.forEach((t) => {
    if (up(t.color) !== BROWN) return;
    const used = S.settings.types.map((x) => up(x.color));
    const pick = t.id === 'outlook' ? ['#4ADE80', '#60A5FA', '#2DD4BF', PURPLE, '#F472B6'] : ['#F472B6', '#4ADE80', '#F87171', '#FACC15', '#2DD4BF', '#60A5FA', PURPLE];
    t.color = pick.find((c) => !used.includes(c)) || pick[0];
  });
  const fix3 = (x) => { if (!x.color) return; x.color = up(x.color) === BROWN ? '' : snapColor(x.color); };
  Object.values(S.days).forEach((d) => (d.items || []).forEach(fix3));
  S.repeats.forEach(fix3);
  S.settings.palV = 3;
}
migrateColors();
const NEW_LEN = 30;
const store = () => { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch (e) {} };
const save = () => { store(); if (S.sync) schedSync(); };

// ---------- helpers ----------
const $ = (id) => document.getElementById(id);
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const pad = (n) => (n < 10 ? '0' : '') + n;
const keyOf = (d) => d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
const midnight = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
const addDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);
const nowMin = () => { const n = new Date(); return n.getHours() * 60 + n.getMinutes(); };
const isToday = (d) => keyOf(d) === keyOf(new Date());
function hm(m) { m = Math.round(m); let h = Math.floor(m / 60) % 24, mi = m % 60; if (S.settings.clock24) return pad(h) + ':' + pad(mi); const h12 = ((h + 11) % 12) + 1; return h12 + ':' + pad(mi); }
const ampm = (m) => (S.settings.clock24 ? '' : (Math.floor(m / 60) % 24 >= 12 ? 'PM' : 'AM'));
const fmt = (m) => (S.settings.clock24 ? hm(m) : hm(m) + ' ' + ampm(m));
const range = (a, b) => (S.settings.clock24 || ampm(a) !== ampm(b) ? fmt(a) : hm(a)) + ' – ' + fmt(b);
const hourLabel = (m) => (S.settings.clock24 ? hm(m) : hm(m).replace(':00', '') + ' ' + ampm(m));
const buzz = () => { try { if (S.settings.vibrate && navigator.vibrate) navigator.vibrate(12); } catch (e) {} };
function dur(m) { m = Math.max(0, Math.round(m)); const h = Math.floor(m / 60), r = m % 60; const hs = h + (h === 1 ? ' hour' : ' hours'), rs = r + (r === 1 ? ' minute' : ' minutes'); return h ? hs + (r ? ' ' + rs : '') : rs; }
const toInput = (m) => pad(Math.floor(m / 60) % 24) + ':' + pad(m % 60);
const fromInput = (v) => { const p = /^(\d{1,2}):(\d{2})/.exec(v || ''); return p ? (+p[1]) * 60 + (+p[2]) : null; };
const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
// every color Ledger offers gets the same dark text; only a dark color from elsewhere (an Outlook color, a removed
// type) switches to light text so it stays readable
function inkFor(hex) {
  if (PALETTE.includes(String(hex).toUpperCase())) return '#0A0A0A';
  const n = parseInt(hex.slice(1), 16), r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
  return (0.299 * r + 0.587 * g + 0.114 * b) > 150 ? '#0A0A0A' : '#F5F5F5';
}
const typeOf = (id) => S.settings.types.find((t) => t.id === id) || { id, name: 'Removed type', color: '#3F3F46' };
// a slot can have its own color; otherwise it uses its type's color
const colorOf = (it) => it.color || typeOf(it.type).color;
const dayData = (k) => S.days[k] || { items: [], clock: [] };
const dateOf = (k) => { const [a, b, c] = k.split('-').map(Number); return new Date(a, b - 1, c); };
// a repeating slot runs on the weekdays in days (0 = Sunday); older ones kept one day in dow
const repDays = (r) => (r.days && r.days.length ? r.days : [r.dow]);
const SHORTDAY = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
function daysText(days) {
  const d = days.slice().sort((a, b) => ((a + 6) % 7) - ((b + 6) % 7));
  if (d.join() === '1,2,3,4,5') return 'every weekday';
  if (d.length === 7) return 'every day';
  if (d.length === 1) return 'every ' + WEEKDAYS[d[0]];
  return 'every ' + d.map((x) => SHORTDAY[x]).join(', ');
}
// Monday to Friday circles, like Dawn's; a weekend day shows too when the slot is on one
function repCircles(today) {
  const list = [1, 2, 3, 4, 5].concat(today === 6 || today === 0 ? [today] : []);
  return list.map((d) => '<button class="rday" data-rd="' + d + '" aria-label="' + WEEKDAYS[d] + '">' + 'SMTWTFS'[d] + '</button>').join('');
}
function itemsFor(k) {
  const dow = dateOf(k).getDay();
  const reps = S.repeats.filter((r) => repDays(r).includes(dow) && k >= r.from && (!r.until || k < r.until) && !(r.skip || []).includes(k))
    .map((r) => ({ id: 'r:' + r.id, rep: r.id, type: r.type, s: r.s, e: r.e, title: r.title, color: r.color || '' }));
  return dayData(k).items.concat(reps);
}
const dayRef = (k) => (S.days[k] = S.days[k] || { items: [], clock: [] });
const MONTHS = ['January','February','March','April','May','June','July','August','September','October','November','December'];
const WEEKDAYS = ['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'];

// ---------- state ----------
let cur = midnight(new Date());
let scrolledFor = '';
let sheetCtx = null;
let undoState = null;
let layout = { r0: 0, PX: 1.25 };
let dragOn = false, suppressClick = 0;

// ---------- layout of one day ----------
function lanes(items) {
  const sorted = items.slice().sort((a, b) => a.s - b.s || b.e - a.e);
  const out = []; let cluster = [], clusterEnd = -1;
  const flush = () => {
    const cols = [];
    cluster.forEach((it) => { let c = cols.findIndex((end) => end <= it.s); if (c < 0) { c = cols.length; cols.push(0); } cols[c] = it.e; it._col = c; });
    cluster.forEach((it) => { it._n = cols.length; out.push(it); });
    cluster = [];
  };
  sorted.forEach((it) => { const x = Object.assign({}, it); if (x.s >= clusterEnd && cluster.length) { flush(); clusterEnd = -1; } cluster.push(x); clusterEnd = Math.max(clusterEnd, x.e); });
  if (cluster.length) flush();
  return out;
}
function gapsFor(items, k) {
  const st = S.settings;
  const sorted = items.slice().sort((a, b) => a.s - b.s);
  const gaps = []; let t = st.start;
  sorted.forEach((it) => { if (it.s > t) gaps.push({ s: t, e: Math.min(it.s, st.end) }); t = Math.max(t, it.e); });
  if (st.end > t) gaps.push({ s: t, e: st.end });
  return gaps.filter((g) => g.e - g.s >= 5 && g.s < st.end);
}
// ---------- render ----------
function renderHeader() {
  const today = isToday(cur), diff = Math.round((cur - midnight(new Date())) / 864e5);
  const rel = today ? 'TODAY · ' : diff === 1 ? 'TOMORROW · ' : diff === -1 ? 'YESTERDAY · ' : '';
  $('kicker').textContent = rel + MONTHS[cur.getMonth()].toUpperCase() + ' ' + cur.getFullYear();
  $('kicker').classList.toggle('today', today);
  $('date').textContent = WEEKDAYS[cur.getDay()] + ' ' + cur.getDate();
  fitText($('date'), 34, 18); fitText($('kicker'), 12, 9);
}
// shrink text until it fits its box, so nothing is ever cut short
function fitText(el, max, min) {
  if (!el) return;
  let f = max; el.style.fontSize = f + 'px';
  const box = el.parentElement;
  while (f > min && (el.scrollWidth > el.clientWidth + 1 || el.scrollWidth > box.clientWidth + 1)) { f -= 1; el.style.fontSize = f + 'px'; }
}
function fitBlock(b) {
  const t = b.querySelector('.t'), sEl = b.querySelector('.s'); if (!t) return;
  let f = 15, g = 12; t.style.fontSize = f + 'px'; if (sEl) sEl.style.fontSize = g + 'px';
  const over = () => b.scrollHeight > b.clientHeight + 1 || t.scrollWidth > t.clientWidth + 1 || (sEl && sEl.scrollWidth > sEl.clientWidth + 1);
  while (over() && f > 10) { f -= 1; g = Math.max(9, g - (f % 2 ? 1 : 0)); t.style.fontSize = f + 'px'; if (sEl) sEl.style.fontSize = g + 'px'; }
}

function renderDay() {
  const st = S.settings, k = keyOf(cur), today = isToday(cur), now = nowMin();
  const items = itemsFor(k);
  const PX = ZOOM[st.zoom] || 1.25;
  let r0 = Math.min(st.start, ...items.map((i) => i.s)), r1 = Math.max(st.end, ...items.map((i) => i.e));
  r0 = Math.floor(r0 / 60) * 60; r1 = Math.ceil(r1 / 60) * 60;
  layout = { r0, PX };
  const y = (m) => (m - r0) * PX;
  const H = y(r1);
  let h = '<div class="grid" style="height:' + (H + 2) + 'px">';
  if (st.start > r0) h += '<div class="offhours" style="top:0;height:' + y(st.start) + 'px"></div>';
  if (st.end < r1) h += '<div class="offhours" style="top:' + y(st.end) + 'px;height:' + (H - y(st.end)) + 'px"></div>';
  for (let m = r0; m <= r1; m += 30) {
    h += '<div class="hr' + (m % 60 ? ' half' : '') + '" style="top:' + y(m) + 'px;left:' + (m % 60 ? 60 : 56) + 'px"></div>';
    if (m % 60 === 0) h += '<div class="hl" style="top:' + y(m) + 'px">' + hourLabel(m) + '</div>';
  }
  // the times and lines above stay put; the day's slots sit in their own layer, which is what slides between days
  h += '<div class="lane">';
  gapsFor(items, k).forEach((g) => {
    const top = y(g.s), hh = Math.max(22, y(g.e) - y(g.s));
    h += '<button class="gap" data-gap="' + g.s + '-' + g.e + '" style="top:' + top + 'px;height:' + hh + 'px" aria-label="Open time ' + esc(range(g.s, g.e)) + ', press and hold to fill"></button>';
  });
  lanes(items).forEach((it) => {
    const t = typeOf(it.type), col = colorOf(it), top = y(it.s), hh = Math.max(24, y(it.e) - y(it.s));
    const label = (st.label === 'title' && it.title) ? it.title : t.name;
    const sub = (it.rep ? '↻ ' : '') + range(it.s, it.e) + ((st.label === 'title' && it.title) ? ' · ' + t.name : (it.title ? ' · ' + it.title : ''));
    const past = today ? it.e <= now : cur < midnight(new Date());
    const curNow = today && it.s <= now && it.e > now;
    const lw = '((100% - 56px - ' + (it._n - 1) * 3 + 'px) / ' + it._n + ')';
    const w = 'calc' + lw;
    const left = 'calc(56px + (' + lw + ' + 3px) * ' + it._col + ')';
    h += '<button class="blk' + (hh < 44 ? ' short' : '') + (past ? ' past' : '') + (curNow ? ' cur' : '') + '" data-item="' + esc(it.id) + '" style="top:' + top + 'px;height:' + hh + 'px;left:' + left + ';width:' + w + ';background:' + col + ';color:' + inkFor(col) + '">'
      + '<span class="rzt" aria-hidden="true"></span><span class="t">' + esc(label) + '</span><span class="s">' + esc(sub) + '</span><span class="rz" aria-hidden="true"></span></button>';
  });
  if (today && now >= r0 && now <= r1) {
    h += '<div class="now" style="top:' + y(now) + 'px"></div><div class="nowl" style="top:' + y(now) + 'px">' + hm(now) + '</div>';
  }
  h += '</div></div>';
  const el = $('day');
  el.innerHTML = h;
  if (scrolledFor !== k) {
    scrolledFor = k;
    const target = today ? Math.max(0, y(now) - el.clientHeight * 0.3) : Math.max(0, y(st.start) - 12);
    el.scrollTop = target;
  }
  el.querySelectorAll('.blk').forEach(fitBlock);
}
function render() { renderHeader(); renderDay(); drawPick(); }

// ---------- day change and swipe ----------
let busy = false;
const laneEl = () => $('day').querySelector('.lane');
function go(delta) {
  if (busy) return; busy = true;
  const old = laneEl();
  if (old) { old.classList.add('slide'); old.style.transform = 'translateX(' + (-delta * 40) + '%)'; old.style.opacity = '0'; }
  setTimeout(() => {
    cur = addDays(cur, delta); schedSync(250);
    scrolledFor = keyOf(cur); // keep the timeline where it is, so the times and lines don't move
    render();
    const el = laneEl();
    if (!el) { busy = false; return; }
    el.style.transform = 'translateX(' + (delta * 40) + '%)'; el.style.opacity = '0';
    void el.offsetWidth;
    el.classList.add('slide');
    el.style.transform = ''; el.style.opacity = '1';
    setTimeout(() => { el.classList.remove('slide'); busy = false; }, 230);
  }, 180);
}
(function swipe() {
  const vp = $('viewport');
  let x0 = 0, y0 = 0, t0 = 0, dx = 0, mode = '', el = null;
  vp.addEventListener('touchstart', (e) => { if (busy || e.touches.length > 1) return; x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; t0 = Date.now(); dx = 0; mode = ''; }, { passive: true });
  vp.addEventListener('touchmove', (e) => {
    if (busy) return;
    const ddx = e.touches[0].clientX - x0, ddy = e.touches[0].clientY - y0;
    if (dragOn) { mode = ''; return; }
    if (!mode) { if (Math.abs(ddx) > 12 && Math.abs(ddx) > Math.abs(ddy) * 1.3) mode = 'h'; else if (Math.abs(ddy) > 12) mode = 'v'; }
    if (mode === 'h') { e.preventDefault(); dx = ddx; el = laneEl(); if (!el) return; el.style.transform = 'translateX(' + dx + 'px)'; el.style.opacity = String(1 - Math.min(0.6, Math.abs(dx) / 500)); }
  }, { passive: false });
  vp.addEventListener('touchend', () => {
    if (mode !== 'h') return;
    const fast = Math.abs(dx) / Math.max(1, Date.now() - t0) > 0.5;
    if (Math.abs(dx) > 80 || (fast && Math.abs(dx) > 30)) go(dx < 0 ? 1 : -1);
    else if (el) { const l = el; l.classList.add('slide'); l.style.transform = ''; l.style.opacity = '1'; setTimeout(() => l.classList.remove('slide'), 230); }
    mode = '';
  });
})();

// ---------- drag a slot: hold to move it, drag its top or bottom edge to change its length ----------
(function dragSlots() {
  // the slot follows your finger exactly; its time snaps to 5 minutes, and it glides there when you let go
  const day = $('day');
  let p = null, timer = null, raf = 0, scrollRaf = 0, scrollV = 0;
  const stop = () => { clearTimeout(timer); cancelAnimationFrame(scrollRaf); scrollRaf = 0; scrollV = 0; };
  day.addEventListener('touchstart', (e) => {
    stop(); p = null;
    const b = e.target.closest('.blk'); if (!b || e.touches.length > 1) return;
    const it = itemsFor(keyOf(cur)).find((i) => i.id === b.dataset.item); if (!it) return;
    const t = e.touches[0];
    p = { b, it, rz: e.target.closest('.rz') ? 'end' : e.target.closest('.rzt') ? 'start' : '', y0: t.clientY, x0: t.clientX, sc0: day.scrollTop, top0: (it.s - layout.r0) * layout.PX, h0: (it.e - it.s) * layout.PX, ns: it.s, ne: it.e, active: false, lastY: t.clientY };
    timer = setTimeout(() => {
      if (!p) return; p.active = true; dragOn = true; b.classList.add('dragging'); buzz();
    }, 450); // moving or changing the length needs a deliberate half-second hold
  }, { passive: true });
  const draw = (q) => {
    if (!q || !q.active) return;
    const PX = layout.PX, dy = (q.lastY - q.y0) + (day.scrollTop - q.sc0);
    const minH = 5 * PX, len = q.it.e - q.it.s;
    let top = q.top0, h = q.h0;
    if (q.rz === 'end') h = Math.max(minH, q.h0 + dy);
    else if (q.rz === 'start') { const d = Math.min(dy, q.h0 - minH); top = q.top0 + d; h = q.h0 - d; }
    else top = q.top0 + dy;
    q.b.style.top = top + 'px'; q.b.style.height = h + 'px';
    // the time it will land on
    const snap = (px) => Math.round((layout.r0 + (px - 1) / PX) / 5) * 5;
    if (q.rz === 'end') { q.ns = q.it.s; q.ne = Math.min(1440, Math.max(q.ns + 5, snap(top + h + 2))); }
    else if (q.rz === 'start') { q.ne = q.it.e; q.ns = Math.max(0, Math.min(q.ne - 5, snap(top))); }
    else { q.ns = Math.min(1440 - len, Math.max(0, snap(top))); q.ne = q.ns + len; }
    const sEl = q.b.querySelector('.s'); if (sEl) sEl.textContent = range(q.ns, q.ne) + ' · ' + dur(q.ne - q.ns);
  };
  const queue = () => { if (!raf) raf = requestAnimationFrame(() => { raf = 0; draw(p); }); };
  const scrollLoop = () => {
    if (!p || !scrollV) { scrollRaf = 0; return; }
    day.scrollTop += scrollV; draw(p);
    scrollRaf = requestAnimationFrame(scrollLoop);
  };
  day.addEventListener('touchmove', (e) => {
    if (!p) return;
    const t = e.touches[0];
    if (!p.active) { if (Math.abs(t.clientY - p.y0) > 10 || Math.abs(t.clientX - p.x0) > 10) { stop(); p = null; } return; }
    e.preventDefault();
    p.lastY = t.clientY; queue();
    // scroll the day when you drag near the top or bottom, faster the closer you get
    const r = day.getBoundingClientRect(), edge = 72;
    const into = t.clientY < r.top + edge ? -(r.top + edge - t.clientY) : t.clientY > r.bottom - edge ? t.clientY - (r.bottom - edge) : 0;
    scrollV = Math.max(-16, Math.min(16, into / 5));
    if (scrollV && !scrollRaf) scrollRaf = requestAnimationFrame(scrollLoop);
  }, { passive: false });
  const end = () => {
    stop(); cancelAnimationFrame(raf); raf = 0;
    if (!p) return;
    const q = p; p = null;
    if (!q.active) return;
    draw(q);
    dragOn = false; suppressClick = Date.now();
    // glide into the snapped spot, then save
    q.b.classList.add('settle');
    q.b.style.top = ((q.ns - layout.r0) * layout.PX) + 'px';
    q.b.style.height = Math.max(24, (q.ne - q.ns) * layout.PX) + 'px';
    setTimeout(() => {
      q.b.classList.remove('dragging', 'settle');
      if (q.ns === q.it.s && q.ne === q.it.e) { render(); return; }
      const k = keyOf(cur); snapshot(k);
      if (q.it.rep) {
        const r = S.repeats.find((x) => x.id === q.it.rep);
        if (r) { const copy = restOf(r, k, { s: q.ns, e: q.ne }); endSeries(r, k); S.repeats.push(copy); }
      } else {
        const it = dayRef(k).items.find((i) => i.id === q.it.id); if (it) { it.s = q.ns; it.e = q.ne; }
      }
      save(); render(); buzz();
      toast((q.rz ? 'Now ' : 'Moved to ') + range(q.ns, q.ne) + (q.it.rep ? ', ' + daysText(repDays(S.repeats.find((x) => x.id === q.it.rep) || { dow: cur.getDay() })) : ''), true);
    }, 150);
  };
  day.addEventListener('touchend', end);
  day.addEventListener('touchcancel', end);
  day.addEventListener('contextmenu', (e) => { if (e.target.closest('.blk')) e.preventDefault(); });
})();

// ---------- toast with undo ----------
let toastTimer = null;
function toast(msg, canUndo) {
  const t = $('toast');
  t.innerHTML = '<span>' + esc(msg) + '</span>' + (canUndo ? '<button id="undoBtn">Undo</button>' : '');
  t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.hidden = true; undoState = null; }, 4500);
  if (canUndo) $('undoBtn').onclick = () => { if (undoState) { S.days[undoState.k] = JSON.parse(undoState.d); S.repeats = JSON.parse(undoState.r); save(); render(); } undoState = null; t.hidden = true; };
}
function snapshot(k) { undoState = { k, d: JSON.stringify(dayData(k)), r: JSON.stringify(S.repeats) }; }

// ---------- sheets ----------
function openSheet(html) {
  const sh = $('sheet'), sc = $('scrim');
  sh.innerHTML = '<div class="grab"></div>' + html;
  sh.hidden = false; sc.hidden = false;
  requestAnimationFrame(() => { sh.classList.add('show'); sc.classList.add('show'); });
}
function closeSheet() {
  const sh = $('sheet'), sc = $('scrim');
  if (sh.hidden) return;
  sh.classList.remove('show'); sc.classList.remove('show');
  setTimeout(() => { sh.hidden = true; sc.hidden = true; sh.innerHTML = ''; }, 220);
  sheetCtx = null; closePop();
  setTimeout(() => sh.classList.remove('edit'), 220);
  clearPick();
}
$('scrim').addEventListener('click', closeSheet);
// pull a card down to close it, like a phone's own sheets
(function sheetSwipe() {
  const sh = $('sheet'), sc = $('scrim'); let p = null;
  sh.addEventListener('touchstart', (e) => {
    p = null;
    if (e.touches.length > 1 || $('pop') || e.target.closest('textarea')) return;
    const t = e.touches[0];
    p = { y0: t.clientY, x0: t.clientX, t0: Date.now(), top: sh.scrollTop <= 0, on: false, dy: 0, h: sh.offsetHeight || 400 };
  }, { passive: true });
  sh.addEventListener('touchmove', (e) => {
    if (!p || !p.top) return;
    const t = e.touches[0], dy = t.clientY - p.y0, dx = t.clientX - p.x0;
    if (!p.on) {
      if (dy > 10 && dy > Math.abs(dx) * 1.2) { p.on = true; p.t0 = Date.now(); p.y0 = t.clientY - 10; sh.style.transition = 'none'; sc.style.transition = 'none'; if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); }
      else { if (Math.abs(dx) > 10 || dy < -10) p = null; return; }
    }
    p.dy = Math.max(0, t.clientY - p.y0);
    sh.style.transform = 'translateY(' + p.dy + 'px)';
    sc.style.opacity = String(Math.max(0, 1 - p.dy / p.h));
    if (e.cancelable) e.preventDefault();
  }, { passive: false });
  const end = () => {
    const q = p; p = null;
    if (!q || !q.on) return;
    const v = q.dy / Math.max(1, Date.now() - q.t0);
    sh.style.transition = ''; sc.style.transition = '';
    suppressClick = Date.now();
    if (q.dy > q.h * 0.25 || (q.dy > 50 && v > 0.6)) {
      sh.style.transform = 'translateY(100%)'; sc.style.opacity = '';
      closeSheet();
      setTimeout(() => { sh.style.transform = ''; }, 240);
    } else { sh.style.transform = ''; sc.style.opacity = ''; }
  };
  sh.addEventListener('touchend', end); sh.addEventListener('touchcancel', end);
})();

function quickSheet(gs, ge, s) {
  sheetCtx = { kind: 'quick', gs, ge, s };
  const len = Math.min(NEW_LEN, ge - s);
  const types = S.settings.types.map((t, i) => '<button class="tbtn" data-qt="' + i + '"><span class="sw" style="background:' + t.color + '"></span><span class="tl">' + esc(t.name) + '</span><span class="tm">' + dur(len) + '</span></button>').join('');
  openSheet('<div class="sk">NEW SLOT · OPEN UNTIL ' + esc(fmt(ge)) + '</div><div class="sh">Starts at ' + esc(fmt(s)) + '</div>'
    + '<div class="types">' + types + '</div>'
    + '<button class="link" id="toDetail">Expanded details</button>');
}
function detailSheet(opts) {
  // opts: {item} to edit, or {gs, ge, s} to add into open time
  const st = S.settings;
  const editing = !!opts.item;
  const it = opts.item;
  const s = editing ? it.s : opts.s;
  const firstType = editing ? it.type : (opts.type || st.types[0].id);
  const len = editing ? it.e - it.s : Math.max(5, Math.min(NEW_LEN, opts.ge - s));
  const rep0 = editing && it.rep ? it.rep : null;
  const r0 = rep0 ? S.repeats.find((x) => x.id === rep0) : null;
  sheetCtx = { kind: 'detail', editing, id: editing ? it.id : null, rep: rep0, days: r0 ? repDays(r0).slice() : [], gs: opts.gs, ge: opts.ge, type: firstType, color: editing ? (it.color || '') : '', s, len, fill: false };
  const day = WEEKDAYS[cur.getDay()];
  const dots = PALETTE.map((p) => '<button class="tdot" data-dc="' + p + '" style="background:' + p + '" aria-label="Color ' + p + '"></button>').join('');
  openSheet('<div class="hero" id="dHero"><div class="grab"></div>'
    + '<div class="htype" id="dType"></div>'
    + '<input id="dTitle" class="hname" maxlength="40" autocomplete="off" autocapitalize="characters" placeholder="Add a name or initials" value="' + esc(editing ? (it.title || '') : '') + '">'
    + '<div class="hwhen" id="dHead"></div>'
    + (editing ? '<button class="htrash" id="dTrash" aria-label="Delete"><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/></svg></button>' : '')
    + '</div>'
    + '<div class="erows">'
    + '<button class="erow" id="dTypeBtn"><span class="rt">Type</span><span class="val" id="dTypeVal"></span></button>'
    + '<div class="erow stack"><span class="rt">Color</span><span class="tdots">' + dots + '</span></div>'
    + '<button class="erow" id="dStartBtn"><span class="rt">Starts</span><span class="val" id="dStartVal"></span></button>'
    + '<input id="dStart" type="time" step="300" class="jump" value="' + toInput(s) + '" tabindex="-1" aria-hidden="true">'
    + '<button class="erow" id="dLenBtn"><span class="rt">Length</span><span class="val" id="dLenVal"></span></button>'
    + '<div class="erow"><span class="rt">Repeat</span><span class="rdays">' + repCircles(cur.getDay()) + '</span></div>'
    + '</div>'
    + '<div class="note" id="dNote"></div>'
    + '<div class="ebar">' + (editing ? '<button class="ebtn go" id="dSave">Save</button>' : '<button class="ebtn" id="dCancel">Cancel</button><button class="ebtn go" id="dSave">Add</button>') + '</div>');
  $('sheet').classList.add('edit');
  refreshDetail();
}
function lenChoices(c) {
  const lens = S.settings.presets.slice();
  if (!lens.includes(c.len)) lens.push(c.len);
  return lens.sort((a, b) => a - b);
}
function refreshDetail() {
  const c = sheetCtx; if (!c || c.kind !== 'detail') return;
  const st = S.settings, k = keyOf(cur), t = typeOf(c.type);
  if (c.fill && c.ge != null) c.len = Math.max(5, c.ge - c.s);
  const col = c.color || t.color;
  const hero = $('dHero'); hero.style.background = col; hero.style.color = inkFor(col);
  $('dTypeVal').textContent = t.name;
  $('dType').textContent = t.name.toUpperCase();
  $('dHead').textContent = range(c.s, c.s + c.len) + ' · ' + dur(c.len);
  $('dStartVal').textContent = fmt(c.s);
  $('dLenVal').textContent = c.fill ? 'Fill the open time · ' + dur(c.len) : dur(c.len);
  document.querySelectorAll('.rday').forEach((x) => x.classList.toggle('on', c.days.includes(+x.dataset.rd)));
  document.querySelectorAll('.tdot').forEach((x) => x.classList.toggle('on', x.dataset.dc.toUpperCase() === col.toUpperCase()));
  const others = itemsFor(k).filter((i) => i.id !== c.id && i.s < c.s + c.len && i.e > c.s);
  const note = $('dNote');
  if (others.length) { note.className = 'note warn'; note.textContent = 'Overlaps ' + others.map((o) => (o.title || typeOf(o.type).name) + ' at ' + fmt(o.s)).join(', ') + '. You can still save it.'; }
  else if (c.s + c.len > st.end) { note.className = 'note'; note.textContent = 'Runs past ' + fmt(st.end) + '.'; }
  else if (c.days.length && !c.days.includes(cur.getDay())) { note.className = 'note'; note.textContent = 'Stays on this ' + WEEKDAYS[cur.getDay()] + ' once, then repeats on the days you picked.'; }
  else if (c.rep && !c.days.length) { note.className = 'note'; note.textContent = 'Saving keeps this ' + WEEKDAYS[cur.getDay()] + ' only and removes the ones after it.'; }
  else { note.className = 'note'; note.textContent = ''; }
}
// a small list that opens beside a row, like the alarm app's options
function popList(anchor, items, pick) {
  closePop();
  const bg = document.createElement('div'); bg.id = 'popBg'; document.body.appendChild(bg);
  const pop = document.createElement('div'); pop.className = 'pop'; pop.id = 'pop';
  pop.innerHTML = items.map((x, i) => '<button data-pi="' + i + '" class="' + (x.on ? 'on' : '') + (x.danger ? ' danger' : '') + '">' + esc(x.label) + '</button>').join('');
  document.body.appendChild(pop);
  const r = anchor.getBoundingClientRect(), ph = pop.offsetHeight, vh = window.innerHeight;
  pop.style.right = Math.max(12, window.innerWidth - r.right + 8) + 'px';
  pop.style.top = Math.max(12, Math.min(vh - ph - 12, r.top - ph / 2 + r.height / 2)) + 'px';
  bg.onclick = closePop;
  pop.onclick = (e) => { const b = e.target.closest('button'); if (!b) return; closePop(); pick(items[+b.dataset.pi]); };
  requestAnimationFrame(() => pop.classList.add('in'));
}
function lenPop(anchor) {
  const c = sheetCtx;
  const items = lenChoices(c).map((m) => ({ label: dur(m), on: !c.fill && m === c.len, len: m }));
  if (!c.editing && c.ge != null) items.push({ label: 'Fill the open time', on: c.fill, fill: true });
  popList(anchor, items, (x) => { if (x.fill) c.fill = true; else { c.fill = false; c.len = x.len; } refreshDetail(); });
}
function closePop() { ['pop', 'popBg'].forEach((id) => { const x = $(id); if (x) x.remove(); }); }
// a weekly repeat stops before day k; a series that hadn't started yet is removed
function endSeries(r, k) { if (r.from >= k) S.repeats = S.repeats.filter((x) => x !== r); else r.until = k; }
// the rest of a series from day k, keeping its skipped days and end date
function restOf(r, k, fields) { const c = Object.assign({ id: uid(), days: repDays(r).slice(), from: k, skip: (r.skip || []).filter((d) => d >= k), type: r.type, title: r.title, color: r.color || '', s: r.s, e: r.e }, fields); if (r.until) c.until = r.until; return c; }
function addItem(type, s, e, title, color) {
  closePop();
  const k = keyOf(cur); snapshot(k);
  dayRef(k).items.push({ id: uid(), type, s, e, title: title || '', color: color || '' });
  save(); render(); buzz();
  toast('Added ' + (title || typeOf(type).name) + ', ' + range(s, e), true);
}

$('sheet').addEventListener('click', (e) => {
  const c = sheetCtx; if (!c) return;
  const b = e.target.closest('button'); if (!b) return;
  if (c.kind === 'quick') {
    if (b.dataset.qt != null) {
      const t = S.settings.types[+b.dataset.qt];
      const len = Math.min(NEW_LEN, c.ge - c.s);
      closeSheet(); addItem(t.id, c.s, c.s + len, '');
    } else if (b.id === 'toDetail') { const g = { gs: c.gs, ge: c.ge, s: c.s }; detailSheet(g); }
    return;
  }
  if (c.kind === 'detail') {
    if (b.dataset.dc) { c.color = b.dataset.dc.toUpperCase() === typeOf(c.type).color.toUpperCase() ? '' : b.dataset.dc; refreshDetail(); }
    else if (b.id === 'dTypeBtn') popList(b, S.settings.types.map((t) => ({ label: t.name, on: t.id === c.type, id: t.id })), (x) => { const keep = c.color || ''; c.type = x.id; c.color = keep.toUpperCase() === typeOf(x.id).color.toUpperCase() ? '' : keep; refreshDetail(); });
    else if (b.id === 'dLenBtn') lenPop(b);
    else if (b.id === 'dStartBtn') { const inp = $('dStart'); inp.value = toInput(c.s); try { inp.showPicker(); } catch (err) { inp.focus(); inp.click(); } }
    else if (b.dataset.rd != null) { const n = +b.dataset.rd; c.days = c.days.includes(n) ? c.days.filter((x) => x !== n) : c.days.concat(n); refreshDetail(); }
    else if (b.id === 'dTrash') {
      if (c.rep) popList(b, [{ label: 'Delete this day', danger: true, one: true }, { label: 'Delete from now on', danger: true }], (x) => {
        const k = keyOf(cur); snapshot(k);
        const r = S.repeats.find((y) => y.id === c.rep);
        if (r) { if (x.one) r.skip = (r.skip || []).concat(k); else endSeries(r, k); }
        save(); closeSheet(); render(); buzz();
        toast(x.one ? 'Removed from this day' : 'Removed from this day on', true);
      });
      else {
        const k = keyOf(cur); snapshot(k);
        const d = dayRef(k); const gone = d.items.find((i) => i.id === c.id);
        d.items = d.items.filter((i) => i.id !== c.id); save(); closeSheet(); render(); buzz();
        toast('Deleted ' + (gone ? (gone.title || typeOf(gone.type).name) : 'slot'), true);
      }
    }
    else if (b.id === 'dCancel') closeSheet();
    else if (b.id === 'dSave') {
      const title = $('dTitle').value.trim();
      const s = c.s, e2 = c.s + c.len;
      const k = keyOf(cur); snapshot(k);
      const fields = { type: c.type, title, color: c.color || '', s, e: e2 };
      const days = c.days.slice().sort(), on = days.length > 0;
      // when this day isn't one of the picked days, the slot stays here once and the repeat starts on the next picked day
      const keepHere = !on || !days.includes(cur.getDay());
      const series = () => Object.assign({ id: uid(), days, from: k, skip: [] }, fields);
      if (c.rep) {
        const r = S.repeats.find((x) => x.id === c.rep);
        const rest = r && on ? restOf(r, k, Object.assign({ days }, fields)) : null;
        if (r) endSeries(r, k);
        if (on) { if (rest) delete rest.dow; S.repeats.push(rest || series()); }
        if (keepHere) dayRef(k).items.push(Object.assign({ id: uid() }, fields));
      } else if (c.editing) {
        const d = dayRef(k);
        if (on) S.repeats.push(series());
        if (on && !keepHere) d.items = d.items.filter((i) => i.id !== c.id);
        else { const it = d.items.find((i) => i.id === c.id); if (it) Object.assign(it, fields); }
      } else {
        if (on) S.repeats.push(series());
        if (keepHere) dayRef(k).items.push(Object.assign({ id: uid() }, fields));
      }
      save(); closeSheet(); render(); buzz();
      toast((c.editing ? 'Saved ' : 'Added ') + (title || typeOf(c.type).name) + (c.days.length ? ', ' + daysText(c.days) : ', ' + range(s, e2)), true);
    }
    return;
  }
  if (c.kind === 'backup') {
    if (b.id === 'bClose') closeSheet();
    else if (b.id === 'bDoRestore') {
      try {
        const o = JSON.parse($('bText').value.trim()); const d = o.data || o;
        if (!d.settings || !d.days) throw new Error('not a backup');
        Object.keys(S).forEach((x) => delete S[x]); Object.assign(S, d);
        S.settings = Object.assign(DEFAULTS().settings, S.settings); S.repeats = S.repeats || [];
        if (!d.settings.palV) S.settings.palV = 0;
        migrateColors(); save(); closeSheet(); drawSettings(); scrolledFor = ''; render(); toast('Backup restored');
      } catch (err) { toast('That doesn\'t look like a Ledger backup'); }
    } else if (b.id === 'bDoErase') {
      const d = DEFAULTS(); Object.keys(S).forEach((x) => delete S[x]); Object.assign(S, d);
      save(); closeSheet(); drawSettings(); scrolledFor = ''; render(); toast('Everything erased');
    }
    return;
  }
});
$('sheet').addEventListener('input', (e) => {
  const c = sheetCtx; if (!c || c.kind !== 'detail') return;
  if (e.target.id === 'dStart') { const v = fromInput(e.target.value); if (v != null) { c.s = v; refreshDetail(); } }
});

// ---------- day taps ----------
$('day').addEventListener('click', (e) => {
  if (Date.now() - suppressClick < 450) return;
  const b = e.target.closest('[data-item]');
  if (b) { clearPick(); const it = itemsFor(keyOf(cur)).find((i) => i.id === b.dataset.item); if (it) detailSheet({ item: it }); return; }
});
// open time: one tap marks an hour and a second tap on it opens the card; a medium press opens the card on release
let pickAt = null;
function drawPick(fresh) {
  const grid = $('day').querySelector('.lane') || $('day').querySelector('.grid'); if (!grid) return null;
  const old = grid.querySelector('.pick'); if (old) old.remove();
  if (!pickAt || pickAt.k !== keyOf(cur)) return null;
  const pk = document.createElement('div'); pk.className = 'pick';
  pk.style.top = ((pickAt.s0 - layout.r0) * layout.PX) + 'px'; pk.style.height = Math.max(20, (pickAt.e0 - pickAt.s0) * layout.PX) + 'px';
  pk.innerHTML = '<span class="pplus">+</span><span>New slot</span><span class="prng">' + esc(range(pickAt.s0, pickAt.e0)) + '</span>';
  if (!fresh) pk.style.animation = 'none';
  grid.appendChild(pk); return pk;
}
function clearPick() { pickAt = null; const pk = document.querySelector('#day .pick'); if (pk) pk.remove(); }
function markHour(g, y) {
  const [gs, ge] = g.dataset.gap.split('-').map(Number);
  const grid = $('day').querySelector('.grid');
  const m = layout.r0 + (y - grid.getBoundingClientRect().top) / layout.PX;
  let s0 = Math.floor(m / 30) * 30;
  s0 = Math.max(gs, Math.min(s0, ge - 5));
  pickAt = { k: keyOf(cur), gs, ge, s0, e0: Math.min(s0 + NEW_LEN, ge), m };
  drawPick(true); buzz();
}
(function gapPress() {
  const day = $('day'); let p = null;
  const clear = () => { if (p && p.timer) clearTimeout(p.timer); p = null; };
  day.addEventListener('touchstart', (e) => {
    const g = e.target.closest('[data-gap]'); clear();
    if (!g || e.touches.length > 1) return;
    const t = e.touches[0];
    p = { g, x0: t.clientX, y0: t.clientY, sc0: day.scrollTop, t0: Date.now(), on: false };
    p.timer = setTimeout(() => { if (!p) return; markHour(g, p.y0); p.on = true; }, 380);
  }, { passive: true });
  day.addEventListener('touchmove', (e) => {
    if (!p) return; const t = e.touches[0];
    if (Math.abs(t.clientX - p.x0) > 10 || Math.abs(t.clientY - p.y0) > 10 || Math.abs(day.scrollTop - p.sc0) > 6) { if (p.on) clearPick(); clear(); }
  }, { passive: true });
  day.addEventListener('touchend', (e) => {
    if (!p) return;
    const q = p; clear();
    if (q.on) { e.preventDefault(); suppressClick = Date.now(); const a = pickAt; quickSheet(a.gs, a.ge, a.s0); return; }
    // a tap: open the card if it lands on the marked hour, otherwise mark the hour under the finger
    e.preventDefault(); suppressClick = Date.now();
    const grid = day.querySelector('.grid');
    const m = layout.r0 + (q.y0 - grid.getBoundingClientRect().top) / layout.PX;
    if (pickAt && pickAt.k === keyOf(cur) && m >= pickAt.s0 && m < pickAt.e0) { const a = pickAt; buzz(); quickSheet(a.gs, a.ge, a.s0); return; }
    markHour(q.g, q.y0);
  });
  day.addEventListener('touchcancel', clear);
  day.addEventListener('contextmenu', (e) => { if (e.target.closest('.gap')) e.preventDefault(); });
})();
$('date').onclick = () => {
  const inp = $('jump'); inp.value = keyOf(cur);
  try { inp.showPicker(); } catch (e) { inp.focus(); inp.click(); }
};
$('jump').addEventListener('change', (e) => {
  if (!e.target.value) return;
  const d = dateOf(e.target.value); const diff = Math.round((d - cur) / 864e5);
  if (!diff) return; cur = addDays(d, -Math.sign(diff)); go(Math.sign(diff));
});
$('prev').onclick = () => go(-1);
$('next').onclick = () => go(1);

// ---------- settings: a list, and each row opens its own page ----------
let palOpen = -1, sPage = 'main';
const TRASH = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/></svg>';
const PAGES = { look: 'Appearance', types: 'Slot types', lens: 'Slot lengths', sync: 'Outlook sync', backup: 'Backup' };
function openSettings() { palOpen = -1; sPage = 'main'; drawSettings(); const p = $('settings'); p.hidden = false; requestAnimationFrame(() => p.classList.add('show')); }
function closeSettings() { const p = $('settings'); if (p.hidden) return; p.classList.remove('show'); setTimeout(() => { p.hidden = true; }, 220); scrolledFor = ''; render(); }
function settingsBack() { if (sPage !== 'main') { sPage = 'main'; palOpen = -1; drawSettings(); $('settings').scrollTop = 0; } else closeSettings(); }
function sw(name, on, title, sub) { return '<div class="rowi"><div class="grow"><div class="rt">' + title + '</div>' + (sub ? '<div class="rs">' + sub + '</div>' : '') + '</div><button class="toggle" data-sw="' + name + '" role="switch" aria-label="' + title + '" aria-checked="' + (on ? 'true' : 'false') + '"><span class="knob"></span></button></div>'; }
function seg(name, val, opts) { return '<div class="seg">' + opts.map(([v, l]) => '<button data-seg="' + name + '" data-v="' + v + '" class="' + (String(val) === String(v) ? 'sel' : '') + '">' + l + '</button>').join('') + '</div>'; }
const ZOOM_NAMES = { compact: 'Compact', normal: 'Normal', large: 'Large' };
function navRow(page, sub) { return '<button class="navrow" data-page="' + page + '"><span class="grow"><span class="rt">' + PAGES[page] + '</span><span class="rs">' + sub + '</span></span><span class="chev">&#8250;</span></button>'; }
function drawSettings() {
  const st = S.settings;
  let body = '';
  if (sPage === 'main') {
    body = '<div class="card" style="margin-top:16px">'
      + navRow('look', (st.clock24 ? '24 hour' : '12 hour') + ' time · ' + ZOOM_NAMES[st.zoom] + ' size')
      + navRow('types', st.types.map((t) => esc(t.name)).join(', '))
      + navRow('lens', st.presets.map(dur).join(', '))
      + (CALP() ? navRow('sync', S.sync.on ? (S.sync.cal != null ? 'On · ' + esc(S.sync.calName) : 'On · pick a calendar') : 'Off') : '')
      + navRow('backup', 'Copy, restore or erase')
      + '</div>'
      + '<div class="note" style="margin-top:18px">Your day runs from 8:00 AM to 7:00 PM. New slots start at 30 minutes; drag a slot\'s top or bottom edge to change it.</div>'
      + '<div class="note">' + (S.sync.on ? 'Your slots, including client initials, also go to your Outlook calendar through this phone.' : 'Everything you enter, including client initials, stays on this phone. Nothing is sent anywhere.') + '</div>'
      + '<div class="ver">Ledger · build ' + esc(BUILD) + '</div>';
  } else if (sPage === 'look') {
    body = '<h3>TIME</h3>' + seg('clock24', st.clock24 ? 1 : 0, [[0, '12 hour'], [1, '24 hour']])
      + '<h3>TIMELINE SIZE</h3>' + seg('zoom', st.zoom, [['compact', 'Compact'], ['normal', 'Normal'], ['large', 'Large']])
      + '<h3>SLOTS SHOW</h3>' + seg('label', st.label, [['title', 'Name or initials'], ['type', 'Type only']])
      + '<div class="card" style="margin-top:22px">' + sw('vibrate', st.vibrate, 'Vibrate', 'A short buzz when you add or move a slot') + '</div>'
      + '<div class="note">Press and hold a slot to move it. Drag its top or bottom edge to change how long it is.</div>';
  } else if (sPage === 'types') {
    const rows = st.types.map((t, i) => '<div class="srow" data-sdel="t' + i + '"><div class="sdel">' + TRASH + '</div><div class="sfg qa">'
      + '<button class="swbtn" data-pal="' + i + '" style="background:' + t.color + '" aria-label="Change color for ' + esc(t.name) + '"></button>'
      + '<input data-tname="' + i + '" value="' + esc(t.name) + '" maxlength="24" aria-label="Name">'
      + (palOpen === i ? '<div class="palette">' + PALETTE.map((p) => '<button data-color="' + p + '" data-ti="' + i + '" class="' + (p === t.color ? 'sel' : '') + '" style="background:' + p + '" aria-label="Color ' + p + '"></button>').join('') + '</div>' : '')
      + '</div></div>').join('');
    body = '<h3>COLOR AND NAME</h3><div class="card">' + rows
      + '<div class="addrow"><button class="addbtn" id="tAdd" style="width:100%">Add a slot type</button></div></div>'
      + '<div class="note">These show when you press and hold open time. Tap a color to change it, or swipe a row left to remove it.</div>';
  } else if (sPage === 'lens') {
    const rows = st.presets.map((m) => '<div class="srow" data-sdel="p' + m + '"><div class="sdel">' + TRASH + '</div><div class="sfg rowi"><div class="grow"><div class="rt">' + dur(m) + '</div></div></div></div>').join('');
    body = '<h3>LENGTHS TO PICK FROM</h3><div class="card">' + rows
      + '<div class="addrow"><input id="pNew" type="number" inputmode="numeric" min="5" max="480" step="5" placeholder="Minutes, for example 20"><button class="addbtn" id="pAdd">Add</button></div></div>'
      + '<div class="note">These show when you tap Length on a slot. Swipe a row left to remove it.</div>';
  } else if (sPage === 'sync') {
    const on = S.sync.on;
    const lostNote = (S.sync.lost && S.sync.lost.length) ? '<div class="note warn">A bug in the last version of Ledger removed these slots: ' + S.sync.lost.map(esc).join(', ') + '. It also put broken entries in your calendar, which are now deleted. You can add the slots again.<div style="margin-top:10px"><button class="addbtn" id="lostOk">Got it</button></div></div>' : '';
    body = lostNote + '<div class="card" style="margin-top:16px"><div class="rowi"><div class="grow"><div class="rt">Sync with Outlook</div><div class="rs">Outlook events show here, and slots you add here go to Outlook</div></div><button class="toggle" id="syncToggle" role="switch" aria-label="Sync with Outlook" aria-checked="' + (on ? 'true' : 'false') + '"><span class="knob"></span></button></div></div>';
    if (on) {
      if (calList == null) { body += '<div class="note">Looking for your calendars</div>'; loadCalendars().then(() => { if (sPage === 'sync') drawSettings(); }); }
      else if (!calList.length) body += '<div class="note warn">No calendars found. In the Outlook app, open Settings, tap your account, and turn on Sync calendars. Then come back here.</div>';
      else {
        body += '<h3>CALENDAR</h3><div class="card">' + calList.map((c) => '<button class="navrow calrow" data-calpick="' + c.id + '"><span class="cdot" style="background:' + esc(c.color) + '"></span><span class="grow"><span class="rt">' + esc(c.name) + '</span><span class="rs">' + esc(c.account || '') + (c.count != null ? ' · ' + c.count + (c.count === 1 ? ' event' : ' events') + ' in the next 7 days' : '') + (c.writable ? '' : ' · Ledger can only show its events') + '</span></span><span class="chk">' + (c.id === S.sync.cal ? '&#10003;' : '') + '</span></button>').join('') + '</div>';
        body += '<div class="card" style="margin-top:16px"><div class="rowi"><div class="grow"><div class="rt">Sync now</div><div class="rs">' + syncLine() + '</div></div><button class="addbtn" id="syncNow">Sync</button></div></div>';
      }
    }
    body += '<div class="note">Ledger works with the copy of Outlook that the Outlook app keeps on this phone. In the Outlook app, Sync calendars has to be on for your account.</div>'
      + '<div class="note">Ledger syncs when you open it, change a day, or add or change a slot. Events that last all day stay in Outlook only.</div>';
  } else if (sPage === 'backup') {
    body = '<div class="card" style="margin-top:16px">'
      + '<div class="rowi"><div class="grow"><div class="rt">Copy a backup</div><div class="rs">Copies everything as text you can paste into a note or a message to yourself</div></div><button class="addbtn" id="bCopy">Copy</button></div>'
      + '<div class="rowi"><div class="grow"><div class="rt">Restore a backup</div><div class="rs">Paste a backup to replace what is on this phone</div></div><button class="addbtn" id="bRestore">Paste</button></div>'
      + '<div class="rowi"><div class="grow"><div class="rt">Erase everything</div><div class="rs">Removes all slots, repeats and settings</div></div><button class="addbtn" id="bErase" style="color:var(--danger)">Erase</button></div>'
      + '</div>';
  }
  $('settings').innerHTML = '<div class="phead"><button class="iconbtn" id="sBack" aria-label="Back">&#8249;</button><h2>' + (sPage === 'main' ? 'Settings' : PAGES[sPage]) + '</h2></div><div class="sec">' + body + '</div>';
}
$('gear').onclick = openSettings;
$('settings').addEventListener('click', (e) => {
  const b = e.target.closest('button'); if (!b) return;
  const st = S.settings;
  if (b.id === 'sBack') return settingsBack();
  if (b.dataset.page) { sPage = b.dataset.page; palOpen = -1; drawSettings(); $('settings').scrollTop = 0; return; }
  if (b.dataset.seg) { const n = b.dataset.seg, v = b.dataset.v; st[n] = n === 'clock24' ? v === '1' : v; save(); drawSettings(); return; }
  if (b.dataset.sw) { st[b.dataset.sw] = !st[b.dataset.sw]; save(); drawSettings(); return; }
  if (b.id === 'syncToggle') { if (S.sync.on) { S.sync.on = false; save(); drawSettings(); } else turnSyncOn(); return; }
  if (b.dataset.calpick) {
    const c = (calList || []).find((x) => String(x.id) === b.dataset.calpick); if (!c) return;
    if (c.id !== S.sync.cal) { if (S.sync.cal != null) resetSync(); S.sync.cal = c.id; S.sync.calName = c.name; S.sync.ro = !c.writable; save(); render(); }
    drawSettings(); schedSync(0); return;
  }
  if (b.id === 'lostOk') { S.sync.lost = []; store(); drawSettings(); return; }
  if (b.id === 'syncNow') { calList = null; schedSync(0); toast('Syncing with Outlook'); drawSettings(); return; }
  if (b.id === 'bCopy') {
    const txt = JSON.stringify({ app: 'ledger', v: 1, at: new Date().toISOString(), data: S });
    const done = () => toast('Backup copied. Paste it somewhere safe.');
    const fallback = () => { sheetCtx = { kind: 'backup' }; openSheet('<div class="sk">BACKUP</div><div class="sh">Copy this text</div><textarea id="bText" readonly></textarea><div class="btns"><button class="primary" id="bClose">Done</button></div>'); $('bText').value = txt; $('bText').select(); };
    try { navigator.clipboard.writeText(txt).then(done, fallback); } catch (e2) { fallback(); }
    return;
  }
  if (b.id === 'bRestore') { sheetCtx = { kind: 'backup' }; openSheet('<div class="sk">RESTORE</div><div class="sh">Paste your backup</div><textarea id="bText" placeholder="Paste the backup text here"></textarea><div class="note">This replaces everything on this phone.</div><div class="btns"><button class="ghost" id="bClose">Cancel</button><button class="primary" id="bDoRestore">Restore</button></div>'); return; }
  if (b.id === 'bErase') { sheetCtx = { kind: 'backup' }; openSheet('<div class="sk">ERASE</div><div class="sh">Erase everything?</div><div class="note">All slots, repeats and settings on this phone will be removed. This can\'t be undone, so copy a backup first if you might want it.</div><div class="btns"><button class="ghost" id="bClose">Cancel</button><button class="dangerbtn" id="bDoErase" style="border:1px solid var(--danger)">Erase everything</button></div>'); return; }
  if (b.dataset.pal != null) { palOpen = palOpen === +b.dataset.pal ? -1 : +b.dataset.pal; drawSettings(); return; }
  if (b.dataset.color) { st.types[+b.dataset.ti].color = b.dataset.color; palOpen = -1; save(); drawSettings(); return; }
  if (b.id === 'tAdd') { const used = st.types.map((t) => t.color); const col = PALETTE.find((p) => !used.includes(p)) || PALETTE[0]; st.types.push({ id: 't' + uid(), name: 'New type', color: col }); palOpen = st.types.length - 1; save(); drawSettings(); const inp = document.querySelector('[data-tname="' + (st.types.length - 1) + '"]'); if (inp) { inp.focus(); inp.select(); } return; }
  if (b.id === 'pAdd') { const v = Math.round(+$('pNew').value); if (v >= 5 && v <= 480 && !st.presets.includes(v)) { st.presets.push(v); st.presets.sort((a, c) => a - c); save(); drawSettings(); } else { toast('Pick a length from 5 to 480 minutes that isn\'t already listed'); } return; }
});
// swipe a row left to remove it, like the alarm app
(function settingsSwipe() {
  const pg = $('settings');
  let g = null;
  pg.addEventListener('touchstart', (e) => {
    const fg = e.target.closest('.sfg'); g = null; if (!fg) return;
    g = { fg, row: fg.parentElement, del: fg.parentElement.querySelector('.sdel'), x0: e.touches[0].clientX, y0: e.touches[0].clientY, t0: Date.now(), dx: 0, mode: null };
  }, { passive: true });
  pg.addEventListener('touchmove', (e) => {
    if (!g || g.mode === 'none') return;
    const mx = e.touches[0].clientX - g.x0, my = e.touches[0].clientY - g.y0;
    if (!g.mode) {
      if (Math.abs(mx) < 9 && Math.abs(my) < 9) return;
      g.mode = (mx < 0 && Math.abs(mx) > Math.abs(my) * 1.2) ? 'swipe' : 'none';
      if (g.mode === 'swipe') { g.fg.classList.add('drag'); if (document.activeElement && document.activeElement.blur) document.activeElement.blur(); }
      else return;
    }
    g.dx = Math.min(0, mx);
    g.fg.style.transform = 'translateX(' + g.dx + 'px)';
    g.del.style.opacity = Math.min(1, -g.dx / 90);
    g.del.classList.toggle('arm', -g.dx > g.fg.offsetWidth * 0.38);
    if (e.cancelable) e.preventDefault();
  }, { passive: false });
  const end = () => {
    if (!g) return; const q = g; g = null;
    if (q.mode !== 'swipe') return;
    q.fg.classList.remove('drag');
    const fast = -q.dx > 50 && -q.dx / Math.max(1, Date.now() - q.t0) > 0.7;
    if (-q.dx > q.fg.offsetWidth * 0.38 || fast) {
      q.fg.style.transform = 'translateX(-110%)'; q.fg.style.opacity = '0'; q.row.classList.add('gone');
      setTimeout(() => removeSetting(q.row.dataset.sdel), 300);
    } else { q.fg.style.transform = ''; q.del.style.opacity = ''; }
  };
  pg.addEventListener('touchend', end); pg.addEventListener('touchcancel', end);
})();
function removeSetting(id) {
  const st = S.settings, kind = id[0], v = id.slice(1);
  const list = kind === 't' ? 'types' : 'presets';
  if (st[list].length < 2) { drawSettings(); toast(kind === 't' ? 'Keep at least one slot type' : 'Keep at least one length'); return; }
  const before = JSON.stringify(st[list]);
  let name;
  if (kind === 't') { name = st.types[+v].name; st.types.splice(+v, 1); palOpen = -1; }
  else { name = dur(+v); st.presets = st.presets.filter((m) => m !== +v); }
  save(); drawSettings(); buzz();
  toast('Removed ' + name, true);
  $('undoBtn').onclick = () => { st[list] = JSON.parse(before); save(); drawSettings(); $('toast').hidden = true; };
}
$('settings').addEventListener('change', (e) => {
  const t = e.target, st = S.settings;
  if (t.dataset.tname != null) { const v = t.value.trim(); if (v) { st.types[+t.dataset.tname].name = v; save(); } else drawSettings(); }
});

// ---------- Outlook sync ----------
// The Outlook app keeps a copy of Outlook in the phone's own calendar. Ledger reads and writes that copy,
// and the Outlook app carries the changes back. What was last agreed with the calendar is kept in S.sync,
// so each side's changes can be told apart: sy for single events, rs for weekly slots, known for what each day held.
const CALP = () => {
  const C = window.Capacitor;
  if (!C || !C.isNativePlatform || !C.isNativePlatform()) return null;
  return (C.Plugins && C.Plugins.LedgerCal) || (C.registerPlugin && C.registerPlugin('LedgerCal')) || null;
};
S.sync = Object.assign({ on: false, cal: null, calName: '', ro: false, known: {}, sy: {}, rs: {}, gone: {}, found: null, last: 0, err: '' }, S.sync || {});
S.sync.gone = S.sync.gone || {};
let syncTimer = null, syncing = false, syncAgain = false, calList = null;
function schedSync(ms) {
  if (!S.sync.on || S.sync.cal == null || !CALP()) return;
  clearTimeout(syncTimer); syncTimer = setTimeout(runSync, ms == null ? 700 : ms);
}
const uiBusy = () => dragOn || !$('sheet').hidden;
const msOf = (k, m) => { const d = dateOf(k); d.setMinutes(m); return d.getTime(); };
function minOf(k, ms) {
  const d = new Date(ms), k2 = keyOf(d);
  if (k2 < k) return 0; if (k2 > k) return 1440;
  return d.getHours() * 60 + d.getMinutes();
}
const sendTitle = (it) => it.title || typeOf(it.type).name;
const takeTitle = (it, t) => (t === typeOf(it.type).name ? '' : t);
const DAYCODE = ['SU', 'MO', 'TU', 'WE', 'TH', 'FR', 'SA'];
function utcStamp(ms) { const d = new Date(ms); return d.getUTCFullYear() + pad(d.getUTCMonth() + 1) + pad(d.getUTCDate()) + 'T' + pad(d.getUTCHours()) + pad(d.getUTCMinutes()) + pad(d.getUTCSeconds()) + 'Z'; }
const ruleOf = (r) => 'FREQ=WEEKLY;BYDAY=' + repDays(r).slice().sort().map((d) => DAYCODE[d]).join(',') + (r.until ? ';UNTIL=' + utcStamp(msOf(r.until, 0) - 1000) : '');
// orange marks the time now and the picked hour, so Outlook events get a cool color that can't be mistaken for it
const COOL = ['#4ADE80', '#60A5FA', '#2DD4BF', PURPLE, '#F472B6'];
function freeColor() { const used = S.settings.types.map((x) => x.color.toUpperCase()); return COOL.find((p) => !used.includes(p)) || '#4ADE80'; }
if (S.sync.recolored !== 2) { const t = S.settings.types.find((x) => x.id === 'outlook'); if (t && ['#FB923C', '#F87171', '#FACC15', '#C08457'].includes(t.color.toUpperCase())) t.color = freeColor(); S.sync.recolored = 2; }
function outlookType() {
  let t = S.settings.types.find((x) => x.id === 'outlook');
  if (!t) { t = { id: 'outlook', name: 'Outlook', color: freeColor() }; S.settings.types.push(t); }
  return t.id;
}

async function runSync() {
  const P = CALP(); if (!S.sync.on || S.sync.cal == null || !P) return;
  if (syncing) { syncAgain = true; return; }
  if (uiBusy()) { schedSync(1500); return; }
  syncing = true; let changed = false;
  try {
    const g = await P.check();
    if (!g.granted) throw new Error('Ledger no longer has calendar access');
    if (!S.sync.v2) await repairSync(P);
    changed = (await syncRepeats(P)) || changed;
    const today = keyOf(new Date()), keys = new Set([keyOf(cur)]);
    for (let i = 0; i < 7; i++) keys.add(keyOf(addDays(cur, i)));
    Object.keys(S.days).forEach((k) => { if (k >= today && S.days[k].items.length) keys.add(k); });
    for (const k of keys) changed = (await syncDay(P, k)) || changed;
    S.sync.last = Date.now(); S.sync.err = '';
  } catch (e) { S.sync.err = String((e && e.message) || e); }
  store(); syncing = false;
  if (S.sync.fixed) { S.sync.fixed = false; store(); changed = true; toast(S.sync.lost && S.sync.lost.length ? 'Outlook sync fixed. Some slots need adding again, see Settings' : 'Outlook sync fixed'); }
  if (changed && !uiBusy()) { const sc = $('day').scrollTop; render(); $('day').scrollTop = sc; }
  if (!$('settings').hidden && sPage === 'sync') drawSettings();
  if (syncAgain) { syncAgain = false; schedSync(300); }
}

// weekly slots go to Outlook as weekly events
async function syncRepeats(P) {
  let changed = false;
  if (S.sync.ro) return false; // a calendar Ledger can only read gets nothing from Ledger
  const ids = new Set(S.repeats.map((r) => r.id));
  for (const id of Object.keys(S.sync.rs)) {
    if (ids.has(id)) continue;
    const st = S.sync.rs[id]; delete S.sync.rs[id];
    if (st.ev) { try { await P.remove({ id: st.ev }); } catch (e) {} }
  }
  for (const r of S.repeats.slice()) {
    const st = S.sync.rs[r.id];
    const want = { s: r.s, e: r.e, t: sendTitle(r), until: r.until || '', from: r.from, d: repDays(r).slice().sort().join() };
    // the event starts on the first picked day on or after the slot's start, so Outlook shows no extra day
    let f0 = r.from; for (let i = 0; i < 7 && !repDays(r).includes(dateOf(f0).getDay()); i++) f0 = keyOf(addDays(dateOf(f0), 1));
    const ev = { begin: msOf(f0, r.s), end: msOf(f0, r.e), title: want.t, rrule: ruleOf(r) };
    if (!st) {
      if (r.until && r.until <= keyOf(new Date())) continue; // already finished, nothing to send
      const res = await P.insert(Object.assign({ cal: S.sync.cal }, ev));
      S.sync.rs[r.id] = Object.assign({ ev: res.id, skip: [] }, want);
    } else {
      if (!(await P.exists({ id: st.ev })).found) { // the whole series was deleted in Outlook
        S.repeats = S.repeats.filter((x) => x !== r); delete S.sync.rs[r.id]; changed = true; continue;
      }
      if (st.s !== want.s || st.e !== want.e || st.t !== want.t || st.until !== want.until || st.from !== want.from || (st.d !== undefined && st.d !== want.d)) {
        await P.update(Object.assign({ id: st.ev }, ev)); Object.assign(st, want);
      }
    }
    const done = S.sync.rs[r.id];
    for (const k of (r.skip || [])) {
      if (done.skip.includes(k)) continue;
      if (k >= r.from) { try { await P.exception({ id: done.ev, original: msOf(k, r.s), cancel: true }); } catch (e) {} }
      done.skip.push(k);
    }
  }
  return changed;
}

async function syncDay(P, k) {
  const from = msOf(k, 0), to = msOf(k, 1440);
  const res = await P.day({ cal: S.sync.cal, from, to });
  if (res.from !== from || res.to !== to) throw new Error('The phone calendar did not read the day Ledger asked for');
  const bySeries = {}; Object.keys(S.sync.rs).forEach((id) => { bySeries[S.sync.rs[id].ev] = S.repeats.find((r) => r.id === id); });
  const evs = new Map(), seen = new Set();
  let changed = false;
  for (const x of (res.events || [])) {
    if (x.allDay || x.canceled) continue;
    const s = minOf(k, x.begin), e = minOf(k, x.end);
    if (e <= s) continue;
    const r = bySeries[x.id];
    if (r) { // a day of a weekly Ledger slot: pick up a new time or name set for the whole series in Outlook
      seen.add(x.id);
      const st = S.sync.rs[r.id];
      if (s !== st.s || e !== st.e || x.title !== st.t) { r.s = s; r.e = e; r.title = takeTitle(r, x.title); Object.assign(st, { s, e, t: x.title }); changed = true; }
      continue;
    }
    const key = x.recurring ? 'i' + x.id + '@' + x.begin : 'e' + x.id;
    evs.set(key, { key, id: x.id, begin: x.begin, s, e, title: x.title || '', color: x.color || '', inst: x.recurring, base: x.orig != null ? bySeries[x.orig] : null });
  }
  // a day of a weekly Ledger slot that Outlook moved or deleted: this day stops following the series
  const dow = dateOf(k).getDay();
  for (const r of S.repeats) {
    const st = S.sync.rs[r.id];
    if (!st || seen.has(st.ev) || !repDays(r).includes(dow) || k < r.from || (r.until && k >= r.until) || (r.skip || []).includes(k)) continue;
    r.skip = (r.skip || []).concat(k); st.skip.push(k); changed = true;
  }
  if (k === keyOf(cur)) S.sync.found = (res.events || []).filter((x) => !x.allDay && !x.canceled).length;
  const ro = S.sync.ro;
  const day = dayRef(k), known = new Set(S.sync.known[k] || []);
  // Outlook can save a slot Ledger sent under a new event number. Find it by its time and name, so the slot keeps its
  // own type and color instead of being taken as deleted and coming back as a plain Outlook event.
  const tied = new Set(day.items.map((x) => x.ev).filter(Boolean));
  const loose = () => Array.from(evs.values()).filter((E) => !tied.has(E.key) && !known.has(E.key) && !S.sync.gone[E.key]);
  for (const it of day.items) {
    if (!it.ev || evs.has(it.ev) || !known.has(it.ev)) continue;
    const sy = S.sync.sy[it.ev] || {}, names = [sy.t, sendTitle(it)];
    const E = loose().find((x) => x.s === it.s && x.e === it.e && names.includes(x.title));
    if (!E) continue;
    delete S.sync.sy[it.ev]; it.ev = E.key; tied.add(E.key);
    S.sync.sy[E.key] = { s: E.s, e: E.e, t: E.title, c: E.color }; changed = true;
  }
  for (const it of day.items.slice()) {
    if (!it.ev) continue;
    const E = evs.get(it.ev), sy = S.sync.sy[it.ev];
    if (E) {
      evs.delete(it.ev);
      // a color Outlook gives an event takes over only when it changes in Outlook, never on the first read back of a
      // slot Ledger sent, so a color picked in Ledger (such as purple) stays
      const fresh = sy && sy.c === undefined;
      if (fresh) sy.c = E.color;
      else if (sy && E.color && E.color !== sy.c) { it.color = snapColor(E.color); sy.c = E.color; changed = true; } // color set in Outlook
      if (!sy || E.s !== sy.s || E.e !== sy.e || E.title !== sy.t) { // changed in Outlook
        it.s = E.s; it.e = E.e; it.title = takeTitle(it, E.title);
        if (E.color && (!sy || E.color !== sy.c)) it.color = snapColor(E.color);
        S.sync.sy[it.ev] = { s: E.s, e: E.e, t: E.title, c: E.color }; changed = true;
      } else if (!ro && (it.s !== sy.s || it.e !== sy.e || sendTitle(it) !== sy.t)) { // changed in Ledger
        const t = sendTitle(it), b = msOf(k, it.s), en = msOf(k, it.e);
        if (E.inst) { const x = await P.exception({ id: E.id, original: E.begin, begin: b, end: en, title: t }); delete S.sync.sy[it.ev]; it.ev = 'e' + x.id; }
        else await P.update({ id: E.id, begin: b, end: en, title: t });
        S.sync.sy[it.ev] = { s: it.s, e: it.e, t, c: E.color };
      }
    } else if (known.has(it.ev)) { // deleted in Outlook
      day.items = day.items.filter((x) => x !== it); delete S.sync.sy[it.ev]; changed = true;
    } else { delete S.sync.sy[it.ev]; it.ev = ''; } // brought back with Undo: send it again
  }
  for (const it of day.items) {
    if (it.ev || ro) continue;
    const t = sendTitle(it);
    const x = await P.insert({ cal: S.sync.cal, begin: msOf(k, it.s), end: msOf(k, it.e), title: t });
    it.ev = 'e' + x.id; S.sync.sy[it.ev] = { s: it.s, e: it.e, t };
  }
  for (const E of evs.values()) {
    if (S.sync.gone[E.key]) continue;
    if (known.has(E.key) && ro) { S.sync.gone[E.key] = 1; continue; } // hidden in Ledger, left alone in Outlook
    if (known.has(E.key)) { // deleted in Ledger
      if (E.inst) await P.exception({ id: E.id, original: E.begin, cancel: true }); else await P.remove({ id: E.id });
      delete S.sync.sy[E.key];
    } else { // new in Outlook
      const b = E.base;
      const it = { id: uid(), type: b ? b.type : outlookType(), s: E.s, e: E.e, title: '', color: snapColor(E.color) || (b ? (b.color || '') : ''), ev: E.key, imp: true };
      it.title = takeTitle(it, E.title);
      day.items.push(it); S.sync.sy[E.key] = { s: E.s, e: E.e, t: E.title, c: E.color }; changed = true;
    }
  }
  S.sync.known[k] = day.items.filter((x) => x.ev).map((x) => x.ev);
  return changed;
}

// switching calendars: events from the old one leave Ledger, and Ledger's own slots go to the new one
function resetSync() {
  Object.keys(S.days).forEach((k) => {
    const d = S.days[k];
    d.items = d.items.filter((x) => !x.imp);
    d.items.forEach((x) => { delete x.ev; });
  });
  S.sync.known = {}; S.sync.sy = {}; S.sync.rs = {}; S.sync.gone = {}; S.sync.found = null; S.sync.last = 0; S.sync.err = '';
}
// The first sync build sent times the phone could not read: its events were saved at the start of 1970, and Ledger then
// took them for deleted and removed those slots. This runs once: it deletes those events, puts weekly slots' days back,
// notes the names of the slots that were removed, and starts the sync over.
async function repairSync(P) {
  const had = Object.keys(S.sync.sy).length || Object.keys(S.sync.rs).length || Object.keys(S.sync.known).length;
  if (had && S.sync.cal != null) {
    const res = await P.cleanup({ cal: S.sync.cal });
    const live = new Set(); Object.values(S.days).forEach((d) => d.items.forEach((x) => live.add(sendTitle(x))));
    const lost = (res.titles || []).filter((t) => !t.weekly && t.title && !live.has(t.title)).map((t) => t.title);
    S.sync.lost = Array.from(new Set((S.sync.lost || []).concat(lost)));
    S.repeats.forEach((r) => { const st = S.sync.rs[r.id]; if (st && r.skip) r.skip = r.skip.filter((k) => !(st.skip.includes(k) && k >= '2026-12-18')); });
    resetSync();
    const list = await loadCalendars(), best = bestCal(list);
    if (best && best.id !== S.sync.cal) { S.sync.cal = best.id; S.sync.calName = best.name; S.sync.ro = !best.writable; }
    S.sync.fixed = true;
  }
  S.sync.v2 = true; store();
}
const bestCal = (list) => list.find((c) => isOutlookCal(c) && c.writable && (c.primary || (c.owner && c.owner === c.account)))
  || list.find((c) => isOutlookCal(c) && c.writable) || list.find(isOutlookCal) || null;
const isOutlookCal = (c) => /outlook|microsoft|exchange|office/i.test((c.type || '') + ' ' + (c.account || ''));
function syncLine() {
  if (S.sync.err) return 'Could not sync: ' + esc(S.sync.err);
  if (!S.sync.last) return 'Not synced yet';
  const d = new Date(S.sync.last), n = S.sync.found;
  return 'Last synced at ' + fmt(d.getHours() * 60 + d.getMinutes()) + (n == null ? '' : ', with ' + n + (n === 1 ? ' event' : ' events') + ' in this calendar on ' + WEEKDAYS[cur.getDay()] + ', ' + MONTHS[cur.getMonth()] + ' ' + cur.getDate());
}
async function loadCalendars() {
  const P = CALP(); if (!P) return [];
  try {
    const r = await P.calendars(); const list = r.calendars || [];
    try { const t0 = msOf(keyOf(new Date()), 0), n = await P.counts({ from: t0, to: t0 + 7 * 864e5 }); list.forEach((c) => { c.count = n[String(c.id)] || 0; }); } catch (e) {}
    calList = list.slice().sort((a, b) => (isOutlookCal(b) - isOutlookCal(a)) || ((b.count || 0) - (a.count || 0)) || (!!b.writable - !!a.writable));
  } catch (e) { calList = []; }
  return calList;
}
async function turnSyncOn() {
  const P = CALP(); if (!P) return;
  const g = await P.request();
  if (!g.granted) { toast('Ledger needs calendar access to sync with Outlook'); return; }
  S.sync.on = true;
  const list = await loadCalendars();
  if (S.sync.cal == null || !list.some((c) => c.id === S.sync.cal)) {
    const pick = bestCal(list);
    if (pick) { if (S.sync.cal != null) resetSync(); S.sync.cal = pick.id; S.sync.calName = pick.name; S.sync.ro = !pick.writable; }
  }
  save(); drawSettings(); schedSync(0);
}

// ---------- Android back button and refresh ----------
window.rcBack = () => {
  if ($('pop')) { closePop(); return true; }
  if (!$('sheet').hidden) { closeSheet(); return true; }
  if (!$('settings').hidden) { settingsBack(); return true; }
  return false;
};
setInterval(() => { if ($('sheet').hidden && $('settings').hidden && isToday(cur)) { const sc = $('day').scrollTop; render(); $('day').scrollTop = sc; } }, 30000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) { const sc = $('day').scrollTop; render(); $('day').scrollTop = sc; schedSync(150); } });

render();
schedSync(400);
window.__ledger = { S, render, go, sync: () => runSync(), get layout() { return layout; }, get key() { return keyOf(cur); } };
})();
