// Ledger: a dark, one-day-at-a-time work calendar. Everything is kept on the phone (localStorage).
(() => {
'use strict';
const KEY = 'ledger.v1';
const BUILD = '__BUILD__';
const ZOOM = { compact: 1, normal: 1.25, large: 1.6 }; // pixels per minute
const PALETTE = ['#F5F5F5','#9CA3AF','#52525B','#FB923C','#F87171','#FACC15','#4ADE80','#2DD4BF','#60A5FA','#A78BFA','#F472B6','#C08457'];
const DEFAULTS = () => ({
  settings: {
    start: 480, end: 990, mode: 'quick', label: 'title', minGap: 10,
    workdays: [1, 2, 3, 4, 5], clock24: false, zoom: 'normal', startAt: 'now', weekFoot: true, vibrate: true,
    presets: [15, 30, 45, 60, 90, 120],
    types: [
      { id: 'appt', name: 'Appointment', color: '#F5F5F5', len: 60 },
      { id: 'paper', name: 'Paperwork', color: '#9CA3AF', len: 30 },
      { id: 'meet', name: 'Meeting', color: '#A78BFA', len: 60 },
      { id: 'group', name: 'Group', color: '#60A5FA', len: 60 },
      { id: 'lunch', name: 'Lunch', color: '#52525B', len: 30 }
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
const save = () => { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch (e) {} };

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
function dur(m) { m = Math.max(0, Math.round(m)); const h = Math.floor(m / 60), r = m % 60; return h ? h + ' h' + (r ? ' ' + r + ' min' : '') : r + ' min'; }
const toInput = (m) => pad(Math.floor(m / 60) % 24) + ':' + pad(m % 60);
const fromInput = (v) => { const p = /^(\d{1,2}):(\d{2})/.exec(v || ''); return p ? (+p[1]) * 60 + (+p[2]) : null; };
const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
function inkFor(hex) {
  const n = parseInt(hex.slice(1), 16), r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
  return (0.299 * r + 0.587 * g + 0.114 * b) > 150 ? '#0A0A0A' : '#F5F5F5';
}
const typeOf = (id) => S.settings.types.find((t) => t.id === id) || { id, name: 'Removed type', color: '#3F3F46', len: 30 };
const dayData = (k) => S.days[k] || { items: [], clock: [] };
const dateOf = (k) => { const [a, b, c] = k.split('-').map(Number); return new Date(a, b - 1, c); };
function itemsFor(k) {
  const dow = dateOf(k).getDay();
  const reps = S.repeats.filter((r) => r.dow === dow && k >= r.from && (!r.until || k < r.until) && !(r.skip || []).includes(k))
    .map((r) => ({ id: 'r:' + r.id, rep: r.id, type: r.type, s: r.s, e: r.e, title: r.title }));
  return dayData(k).items.concat(reps);
}
const isWorkday = (k) => S.settings.workdays.includes(dateOf(k).getDay()) || !!dayData(k).work || itemsFor(k).length > 0;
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
  if (k && !isWorkday(k)) return []; const sorted = items.slice().sort((a, b) => a.s - b.s);
  const gaps = []; let t = st.start;
  sorted.forEach((it) => { if (it.s > t) gaps.push({ s: t, e: Math.min(it.s, st.end) }); t = Math.max(t, it.e); });
  if (st.end > t) gaps.push({ s: t, e: st.end });
  return gaps.filter((g) => g.e - g.s >= st.minGap && g.s < st.end);
}
function clockInfo(k, today) {
  const c = dayData(k).clock || [];
  const now = nowMin();
  let total = 0, open = null;
  c.forEach((x) => { if (x.o == null) { open = x; if (today) total += Math.max(0, now - x.i); } else total += Math.max(0, x.o - x.i); });
  return { list: c, open, total, first: c.length ? Math.min(...c.map((x) => x.i)) : null, last: c.filter((x) => x.o != null).map((x) => x.o).sort((a, b) => b - a)[0] };
}

// ---------- render ----------
function renderHeader() {
  const k = keyOf(cur), today = isToday(cur), diff = Math.round((cur - midnight(new Date())) / 864e5);
  const rel = today ? 'TODAY' : diff === 1 ? 'TOMORROW' : diff === -1 ? 'YESTERDAY' : WEEKDAYS[cur.getDay()].toUpperCase();
  $('kicker').textContent = rel + ' · ' + MONTHS[cur.getMonth()].toUpperCase() + ' ' + cur.getFullYear();
  $('kicker').classList.toggle('today', today);
  $('date').textContent = WEEKDAYS[cur.getDay()] + ' ' + cur.getDate();
  $('todayBtn').hidden = today;
  const ci = clockInfo(k, today);
  $('clockDot').classList.toggle('on', !!ci.open && today);
  if (ci.open && today) { $('clockStatus').textContent = 'Clocked in ' + fmt(ci.open.i); $('clockSub').textContent = dur(ci.total) + ' so far today'; }
  else if (ci.open) { $('clockStatus').textContent = 'Clocked in ' + fmt(ci.open.i) + ', no clock out'; $('clockSub').textContent = 'Tap to fix the times'; }
  else if (ci.list.length) { $('clockStatus').textContent = 'Clocked ' + dur(ci.total); $('clockSub').textContent = fmt(ci.first) + ' – ' + fmt(ci.last) + (ci.list.length > 1 ? ' · ' + ci.list.length + ' punches' : ''); }
  else { $('clockStatus').textContent = today ? 'Not clocked in' : 'No clock times'; $('clockSub').textContent = today ? '' : 'Tap to add them'; }
  const b = $('clockBtn');
  b.hidden = !today;
  b.textContent = ci.open ? 'Clock out' : 'Clock in';
  b.classList.toggle('out', !!ci.open);
}

function renderDay() {
  const st = S.settings, k = keyOf(cur), today = isToday(cur), now = nowMin();
  const items = itemsFor(k);
  const PX = ZOOM[st.zoom] || 1.25;
  const work = isWorkday(k);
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
  if (!work) h += '<button class="dayoff" id="planDay" style="top:' + (y(st.start) + 24) + 'px"><span class="dt">Day off</span><span class="ds">Tap to plan work on this day</span></button>';
  gapsFor(items, k).forEach((g) => {
    const top = y(g.s) + 2, hh = Math.max(22, y(g.e) - y(g.s) - 4);
    const past = today ? g.e <= now : cur < midnight(new Date());
    h += '<button class="gap' + (past ? ' past' : '') + (hh < 34 ? ' tiny' : '') + '" data-gap="' + g.s + '-' + g.e + '" style="top:' + top + 'px;height:' + hh + 'px" aria-label="Open time ' + esc(range(g.s, g.e)) + ', tap to fill">'
      + '<span class="plus">+</span><span>' + (hh < 34 ? esc(hm(g.s)) + ' open' : 'Open · ' + esc(range(g.s, g.e))) + '</span><span class="len">' + dur(g.e - g.s) + '</span></button>';
  });
  lanes(items).forEach((it) => {
    const t = typeOf(it.type), top = y(it.s) + 1, hh = Math.max(24, y(it.e) - y(it.s) - 2);
    const label = (st.label === 'title' && it.title) ? it.title : t.name;
    const sub = (it.rep ? '↻ ' : '') + range(it.s, it.e) + ((st.label === 'title' && it.title) ? ' · ' + t.name : (it.title ? ' · ' + it.title : ''));
    const past = today ? it.e <= now : cur < midnight(new Date());
    const curNow = today && it.s <= now && it.e > now;
    const w = 'calc((100% - 76px) / ' + it._n + ' - ' + (it._n > 1 ? 4 : 0) + 'px)';
    const left = 'calc(66px + (100% - 76px) * ' + it._col + ' / ' + it._n + ')';
    h += '<button class="blk' + (hh < 44 ? ' short' : '') + (past ? ' past' : '') + (curNow ? ' cur' : '') + '" data-item="' + esc(it.id) + '" style="top:' + top + 'px;height:' + hh + 'px;left:' + left + ';width:' + w + ';background:' + t.color + ';color:' + inkFor(t.color) + '">'
      + '<span class="t">' + esc(label) + '</span><span class="s">' + esc(sub) + '</span><span class="rz" aria-hidden="true"></span></button>';
  });
  if (today && now >= r0 && now <= r1) {
    h += '<div class="now" style="top:' + y(now) + 'px"></div><div class="nowl" style="top:' + y(now) + 'px">' + hm(now) + '</div>';
  }
  h += '</div>';
  const el = $('day');
  el.innerHTML = h;
  if (scrolledFor !== k) {
    scrolledFor = k;
    const target = today ? Math.max(0, y(now) - el.clientHeight * 0.3) : Math.max(0, y(st.start) - 12);
    el.scrollTop = target;
  }
  // footer
  const open = gapsFor(items, k).reduce((a, g) => a + (today ? Math.max(0, g.e - Math.max(g.s, now)) : g.e - g.s), 0);
  const left = work ? '<span><b>' + items.length + '</b> scheduled · <b>' + dur(open) + '</b> open' + (today ? ' left' : '') + '</span>' : '<span>Day off</span>';
  let right = work ? 'Off ' + fmt(st.end) : '';
  if (st.weekFoot) {
    const mon = addDays(cur, -((cur.getDay() + 6) % 7)); let wk = 0;
    for (let i = 0; i < 7; i++) { const d = addDays(mon, i); wk += clockInfo(keyOf(d), isToday(d)).total; }
    right = 'Week <b>' + (wk / 60).toFixed(1) + ' h</b>';
  }
  $('foot').innerHTML = left + '<span>' + right + '</span>';
}
function render() { renderHeader(); renderDay(); }

// ---------- day change and swipe ----------
let busy = false;
function go(delta) {
  if (busy) return; busy = true;
  const el = $('day');
  el.classList.add('slide');
  el.style.transform = 'translateX(' + (-delta * 40) + '%)'; el.style.opacity = '0';
  setTimeout(() => {
    cur = addDays(cur, delta);
    el.classList.remove('slide');
    el.style.transform = 'translateX(' + (delta * 40) + '%)';
    render();
    void el.offsetWidth;
    el.classList.add('slide');
    el.style.transform = ''; el.style.opacity = '1';
    setTimeout(() => { el.classList.remove('slide'); busy = false; }, 230);
  }, 180);
}
function jumpToday() { if (isToday(cur)) return; const d = Math.round((midnight(new Date()) - cur) / 864e5); cur = addDays(cur, d - Math.sign(d)); go(Math.sign(d)); }
(function swipe() {
  const vp = $('viewport'), el = $('day');
  let x0 = 0, y0 = 0, t0 = 0, dx = 0, mode = '';
  vp.addEventListener('touchstart', (e) => { if (busy || e.touches.length > 1) return; x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; t0 = Date.now(); dx = 0; mode = ''; }, { passive: true });
  vp.addEventListener('touchmove', (e) => {
    if (busy) return;
    const ddx = e.touches[0].clientX - x0, ddy = e.touches[0].clientY - y0;
    if (dragOn) { mode = ''; return; }
    if (!mode) { if (Math.abs(ddx) > 12 && Math.abs(ddx) > Math.abs(ddy) * 1.3) mode = 'h'; else if (Math.abs(ddy) > 12) mode = 'v'; }
    if (mode === 'h') { e.preventDefault(); dx = ddx; el.style.transform = 'translateX(' + dx + 'px)'; el.style.opacity = String(1 - Math.min(0.6, Math.abs(dx) / 500)); }
  }, { passive: false });
  vp.addEventListener('touchend', () => {
    if (mode !== 'h') return;
    const fast = Math.abs(dx) / Math.max(1, Date.now() - t0) > 0.5;
    if (Math.abs(dx) > 80 || (fast && Math.abs(dx) > 30)) go(dx < 0 ? 1 : -1);
    else { el.classList.add('slide'); el.style.transform = ''; el.style.opacity = '1'; setTimeout(() => el.classList.remove('slide'), 230); }
    mode = '';
  });
})();

// ---------- drag a slot: hold to move it, drag the bottom edge to change its length ----------
(function dragSlots() {
  const day = $('day');
  let p = null, timer = null, scrollTimer = null;
  const stop = () => { clearTimeout(timer); clearInterval(scrollTimer); scrollTimer = null; };
  day.addEventListener('touchstart', (e) => {
    stop(); p = null;
    const b = e.target.closest('.blk'); if (!b || e.touches.length > 1) return;
    const it = itemsFor(keyOf(cur)).find((i) => i.id === b.dataset.item); if (!it) return;
    const t = e.touches[0];
    p = { b, it, rz: !!e.target.closest('.rz'), y0: t.clientY, x0: t.clientX, sc0: day.scrollTop, top0: b.offsetTop, h0: b.offsetHeight, ns: it.s, ne: it.e, active: false, lastY: t.clientY };
    timer = setTimeout(() => { if (!p) return; p.active = true; dragOn = true; b.classList.add('dragging'); buzz(); }, p.rz ? 160 : 380);
  }, { passive: true });
  const update = () => {
    const dy = (p.lastY - p.y0) + (day.scrollTop - p.sc0);
    const dm = Math.round(dy / layout.PX / 5) * 5;
    const len = p.it.e - p.it.s;
    if (p.rz) { p.ns = p.it.s; p.ne = Math.min(1440, Math.max(p.it.s + 5, p.it.e + dm)); }
    else { p.ns = Math.min(1440 - len, Math.max(0, p.it.s + dm)); p.ne = p.ns + len; }
    if (p.rz) p.b.style.height = Math.max(24, (p.ne - p.ns) * layout.PX - 2) + 'px';
    else p.b.style.top = ((p.ns - layout.r0) * layout.PX + 1) + 'px';
    const sEl = p.b.querySelector('.s'); if (sEl) sEl.textContent = range(p.ns, p.ne) + ' · ' + dur(p.ne - p.ns);
  };
  day.addEventListener('touchmove', (e) => {
    if (!p) return;
    const t = e.touches[0];
    if (!p.active) { if (Math.abs(t.clientY - p.y0) > 8 || Math.abs(t.clientX - p.x0) > 8) { stop(); p = null; } return; }
    e.preventDefault();
    p.lastY = t.clientY; update();
    // scroll the day when dragging near the top or bottom edge
    const r = day.getBoundingClientRect(), edge = 56;
    const v = t.clientY < r.top + edge ? -8 : t.clientY > r.bottom - edge ? 8 : 0;
    clearInterval(scrollTimer); scrollTimer = null;
    if (v) scrollTimer = setInterval(() => { day.scrollTop += v; if (p) update(); }, 16);
  }, { passive: false });
  const end = () => {
    stop();
    if (!p) return;
    const q = p; p = null;
    if (!q.active) return;
    dragOn = false; suppressClick = Date.now();
    q.b.classList.remove('dragging');
    if (q.ns === q.it.s && q.ne === q.it.e) { render(); return; }
    const k = keyOf(cur); snapshot(k);
    if (q.it.rep) {
      const r = S.repeats.find((x) => x.id === q.it.rep);
      if (r) { const copy = restOf(r, k, { s: q.ns, e: q.ne }); endSeries(r, k); S.repeats.push(copy); }
    } else {
      const it = dayRef(k).items.find((i) => i.id === q.it.id); if (it) { it.s = q.ns; it.e = q.ne; }
    }
    save(); render(); buzz();
    toast((q.rz ? 'Now ' : 'Moved to ') + range(q.ns, q.ne) + (q.it.rep ? ', every ' + WEEKDAYS[cur.getDay()] : ''), true);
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
  sheetCtx = null;
}
$('scrim').addEventListener('click', closeSheet);

function startForGap(gs, ge) {
  if (!isToday(cur) || S.settings.startAt === 'gap') return gs;
  const n = Math.ceil(nowMin() / 5) * 5;
  return (n > gs && n < ge - 5) ? n : gs;
}
function quickSheet(gs, ge) {
  const s = startForGap(gs, ge);
  sheetCtx = { kind: 'quick', gs, ge, s };
  const types = S.settings.types.map((t, i) => {
    const len = Math.min(t.len, ge - s);
    return '<button class="tbtn" data-qt="' + i + '"><span class="sw" style="background:' + t.color + '"></span><span class="tl">' + esc(t.name) + '</span><span class="tm">' + dur(len) + '</span></button>';
  }).join('');
  openSheet('<div class="sk">OPEN TIME · ' + dur(ge - gs).toUpperCase() + '</div><div class="sh">' + esc(range(gs, ge)) + '</div>'
    + (s !== gs ? '<div class="note">Starts at ' + fmt(s) + ', the next open time from now.</div>' : '')
    + '<div class="types" style="margin-top:12px">' + types + '</div>'
    + '<button class="link" id="toDetail">Add with a name, initials or a different length</button>');
}
function detailSheet(opts) {
  // opts: {item} to edit, or {gs, ge} to add into a gap
  const st = S.settings;
  const editing = !!opts.item;
  const it = opts.item;
  const s = editing ? it.s : startForGap(opts.gs, opts.ge);
  const firstType = editing ? it.type : (opts.type || st.types[0].id);
  const len = editing ? it.e - it.s : Math.min(typeOf(firstType).len, opts.ge - s);
  const rep0 = editing && it.rep ? it.rep : null;
  sheetCtx = { kind: 'detail', editing, id: editing ? it.id : null, rep: rep0, repeat: !!rep0, gs: opts.gs, ge: opts.ge, type: firstType, s, len, fill: false };
  const types = st.types.map((t) => '<button class="tbtn' + (t.id === firstType ? ' sel' : '') + '" data-dt="' + esc(t.id) + '"><span class="sw" style="background:' + t.color + '"></span><span class="tl">' + esc(t.name) + '</span></button>').join('');
  openSheet('<div class="sk">' + (editing ? 'EDIT' : 'ADD TO OPEN TIME · ' + dur(opts.ge - opts.gs).toUpperCase()) + '</div>'
    + '<div class="sh" id="dHead"></div>'
    + '<div class="lab">Type</div><div class="types">' + types + '</div>'
    + '<div class="lab">Name or client initials (optional)</div><input id="dTitle" maxlength="40" autocomplete="off" autocapitalize="characters" placeholder="e.g. J.D. or Team huddle" value="' + esc(editing ? (it.title || '') : '') + '">'
    + '<div class="lab">Starts</div><input id="dStart" type="time" step="300" value="' + toInput(s) + '">'
    + '<div class="lab">Length</div><div class="chips" id="dLens"></div>'
    + '<button class="toggle" id="dRepeat" role="switch" aria-checked="' + (rep0 ? 'true' : 'false') + '"><span><span class="rt">Repeat every ' + WEEKDAYS[cur.getDay()] + '</span><span class="rs" id="dRepNote">' + (rep0 ? 'Changes apply to this ' + WEEKDAYS[cur.getDay()] + ' and the ones after it' : 'Off') + '</span></span><span class="knob"></span></button>'
    + '<div class="note" id="dNote"></div>'
    + (rep0
      ? '<div class="btns"><button class="dangerbtn" id="dDelOne">Delete this day</button><button class="dangerbtn" id="dDelAll">Delete from now on</button></div><div class="btns" style="margin-top:8px"><button class="primary" id="dSave">Save</button></div>'
      : '<div class="btns">' + (editing ? '<button class="dangerbtn" id="dDel">Delete</button>' : '<button class="ghost" id="dCancel">Cancel</button>') + '<button class="primary" id="dSave">' + (editing ? 'Save' : 'Add') + '</button></div>'));
  if (!editing && st.mode === 'detailed') setTimeout(() => { const i = $('dTitle'); if (i) i.focus(); }, 260);
  refreshDetail();
}
function refreshDetail() {
  const c = sheetCtx; if (!c || c.kind !== 'detail') return;
  const st = S.settings, k = keyOf(cur);
  if (c.fill && c.ge != null) c.len = Math.max(5, c.ge - c.s);
  const lens = st.presets.slice();
  if (!lens.includes(c.len) && !c.fill) lens.push(c.len);
  lens.sort((a, b) => a - b);
  let chips = lens.map((m) => '<button class="chip' + (!c.fill && m === c.len ? ' sel' : '') + '" data-len="' + m + '">' + dur(m) + '</button>').join('');
  if (!c.editing && c.ge != null) chips += '<button class="chip' + (c.fill ? ' sel' : '') + '" data-fill="1">Fill the gap</button>';
  $('dLens').innerHTML = chips;
  $('dHead').textContent = range(c.s, c.s + c.len);
  const others = itemsFor(k).filter((i) => i.id !== c.id && i.s < c.s + c.len && i.e > c.s);
  const note = $('dNote');
  if (others.length) { note.className = 'note warn'; note.textContent = 'Overlaps ' + others.map((o) => (o.title || typeOf(o.type).name) + ' at ' + fmt(o.s)).join(', ') + '. You can still save it.'; }
  else if (c.s + c.len > st.end) { note.className = 'note'; note.textContent = 'Runs past the end of your workday (' + fmt(st.end) + ').'; }
  else { note.className = 'note'; note.textContent = ''; }
}
// a weekly repeat stops before day k; a series that hadn't started yet is removed
function endSeries(r, k) { if (r.from >= k) S.repeats = S.repeats.filter((x) => x !== r); else r.until = k; }
// the rest of a series from day k, keeping its skipped days and end date
function restOf(r, k, fields) { const c = Object.assign({ id: uid(), dow: r.dow, from: k, skip: (r.skip || []).filter((d) => d >= k), type: r.type, title: r.title, s: r.s, e: r.e }, fields); if (r.until) c.until = r.until; return c; }
function addItem(type, s, e, title) {
  const k = keyOf(cur); snapshot(k);
  dayRef(k).items.push({ id: uid(), type, s, e, title: title || '' });
  save(); render(); buzz();
  toast('Added ' + (title || typeOf(type).name) + ', ' + range(s, e), true);
}

function clockSheet() {
  const k = keyOf(cur);
  const list = JSON.parse(JSON.stringify(dayData(k).clock || []));
  sheetCtx = { kind: 'clock', list };
  drawClockSheet();
}
function drawClockSheet() {
  const c = sheetCtx;
  const rows = c.list.map((x, i) => '<div class="two" style="grid-template-columns:1fr 1fr 40px;margin-top:10px;align-items:center">'
    + '<input type="time" data-ci="' + i + '" aria-label="Clocked in" value="' + toInput(x.i) + '">'
    + '<input type="time" data-co="' + i + '" aria-label="Clocked out" value="' + (x.o == null ? '' : toInput(x.o)) + '">'
    + '<button class="xbtn" data-cdel="' + i + '" aria-label="Remove these times">×</button></div>').join('');
  openSheet('<div class="sk">CLOCK TIMES</div><div class="sh">' + esc(WEEKDAYS[cur.getDay()] + ', ' + MONTHS[cur.getMonth()] + ' ' + cur.getDate()) + '</div>'
    + '<div class="two" style="grid-template-columns:1fr 1fr 40px"><div class="lab" style="margin:0">In</div><div class="lab" style="margin:0">Out</div><span></span></div>'
    + (rows || '<div class="note">No clock times for this day.</div>')
    + '<button class="addbtn" id="cAdd" style="width:100%;margin-top:14px">Add clock times</button>'
    + '<div class="note">Leave Out empty if you are still clocked in.</div>'
    + '<div class="btns"><button class="ghost" id="cCancel">Cancel</button><button class="primary" id="cSave">Save</button></div>');
}
function readClockInputs() {
  const c = sheetCtx;
  document.querySelectorAll('[data-ci]').forEach((inp) => { const v = fromInput(inp.value); if (v != null) c.list[+inp.dataset.ci].i = v; });
  document.querySelectorAll('[data-co]').forEach((inp) => { const v = fromInput(inp.value); c.list[+inp.dataset.co].o = v; });
}

$('sheet').addEventListener('click', (e) => {
  const c = sheetCtx; if (!c) return;
  const b = e.target.closest('button'); if (!b) return;
  if (c.kind === 'quick') {
    if (b.dataset.qt != null) {
      const t = S.settings.types[+b.dataset.qt];
      const len = Math.min(t.len, c.ge - c.s);
      closeSheet(); addItem(t.id, c.s, c.s + len, '');
    } else if (b.id === 'toDetail') { const g = { gs: c.gs, ge: c.ge }; detailSheet(g); }
    return;
  }
  if (c.kind === 'detail') {
    if (b.dataset.dt) {
      c.type = b.dataset.dt;
      document.querySelectorAll('[data-dt]').forEach((x) => x.classList.toggle('sel', x === b));
      if (!c.editing && !c.fill) c.len = Math.min(typeOf(c.type).len, c.ge != null ? Math.max(5, c.ge - c.s) : 480);
      refreshDetail();
    } else if (b.dataset.len) { c.fill = false; c.len = +b.dataset.len; refreshDetail(); }
    else if (b.dataset.fill) { c.fill = true; refreshDetail(); }
    else if (b.id === 'dRepeat') { c.repeat = !c.repeat; b.setAttribute('aria-checked', String(c.repeat)); $('dRepNote').textContent = c.repeat ? 'Every ' + WEEKDAYS[cur.getDay()] + ' from this one on' : (c.rep ? 'This ' + WEEKDAYS[cur.getDay()] + ' only; the ones after it are removed' : 'Off'); }
    else if (b.id === 'dDelOne' || b.id === 'dDelAll') {
      const k = keyOf(cur); snapshot(k);
      const r = S.repeats.find((x) => x.id === c.rep);
      if (r) { if (b.id === 'dDelOne') r.skip = (r.skip || []).concat(k); else endSeries(r, k); }
      save(); closeSheet(); render(); buzz();
      toast(b.id === 'dDelOne' ? 'Removed from this day' : 'Removed from this day on', true);
    }
    else if (b.id === 'dCancel') closeSheet();
    else if (b.id === 'dDel') {
      const k = keyOf(cur); snapshot(k);
      const d = dayRef(k); const gone = d.items.find((i) => i.id === c.id);
      d.items = d.items.filter((i) => i.id !== c.id); save(); closeSheet(); render();
      toast('Deleted ' + (gone ? (gone.title || typeOf(gone.type).name) : 'item'), true);
    } else if (b.id === 'dSave') {
      const title = $('dTitle').value.trim();
      const s = c.s, e2 = c.s + c.len;
      const k = keyOf(cur); snapshot(k);
      const fields = { type: c.type, title, s, e: e2 };
      if (c.rep) {
        const r = S.repeats.find((x) => x.id === c.rep);
        const rest = r && c.repeat ? restOf(r, k, fields) : null;
        if (r) endSeries(r, k);
        if (c.repeat) S.repeats.push(rest || Object.assign({ id: uid(), dow: cur.getDay(), from: k, skip: [] }, fields));
        else dayRef(k).items.push(Object.assign({ id: uid() }, fields));
      } else if (c.editing) {
        const d = dayRef(k);
        if (c.repeat) { d.items = d.items.filter((i) => i.id !== c.id); S.repeats.push(Object.assign({ id: uid(), dow: cur.getDay(), from: k, skip: [] }, fields)); }
        else { const it = d.items.find((i) => i.id === c.id); if (it) Object.assign(it, fields); }
      } else if (c.repeat) S.repeats.push(Object.assign({ id: uid(), dow: cur.getDay(), from: k, skip: [] }, fields));
      else dayRef(k).items.push(Object.assign({ id: uid() }, fields));
      save(); closeSheet(); render(); buzz();
      toast((c.editing ? 'Saved ' : 'Added ') + (title || typeOf(c.type).name) + (c.repeat ? ', every ' + WEEKDAYS[cur.getDay()] : ', ' + range(s, e2)), true);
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
        save(); closeSheet(); drawSettings(); scrolledFor = ''; render(); toast('Backup restored');
      } catch (err) { toast('That doesn\'t look like a Ledger backup'); }
    } else if (b.id === 'bDoErase') {
      const d = DEFAULTS(); Object.keys(S).forEach((x) => delete S[x]); Object.assign(S, d);
      save(); closeSheet(); drawSettings(); scrolledFor = ''; render(); toast('Everything erased');
    }
    return;
  }
  if (c.kind === 'clock') {
    if (b.id === 'cAdd') { readClockInputs(); const last = c.list[c.list.length - 1]; const st = S.settings; c.list.push({ i: last && last.o != null ? last.o : st.start, o: st.end }); drawClockSheet(); }
    else if (b.dataset.cdel != null) { readClockInputs(); c.list.splice(+b.dataset.cdel, 1); drawClockSheet(); }
    else if (b.id === 'cCancel') closeSheet();
    else if (b.id === 'cSave') {
      readClockInputs();
      const k = keyOf(cur);
      const clean = c.list.filter((x) => x.i != null).map((x) => ({ i: x.i, o: x.o != null && x.o < x.i ? x.i : x.o }));
      const opens = clean.filter((x) => x.o == null);
      // only one punch can stay open
      opens.slice(0, -1).forEach((x) => { x.o = x.i; });
      snapshot(k); dayRef(k).clock = clean.sort((a, b2) => a.i - b2.i); save(); closeSheet(); render(); toast('Clock times saved', true);
    }
  }
});
$('sheet').addEventListener('input', (e) => {
  const c = sheetCtx; if (!c || c.kind !== 'detail') return;
  if (e.target.id === 'dStart') { const v = fromInput(e.target.value); if (v != null) { c.s = v; refreshDetail(); } }
});

// ---------- day taps ----------
$('day').addEventListener('click', (e) => {
  if (Date.now() - suppressClick < 450) return;
  const g = e.target.closest('[data-gap]');
  if (g) {
    const [gs, ge] = g.dataset.gap.split('-').map(Number);
    if (S.settings.mode === 'quick') quickSheet(gs, ge); else detailSheet({ gs, ge });
    return;
  }
  const b = e.target.closest('[data-item]');
  if (b) { const it = itemsFor(keyOf(cur)).find((i) => i.id === b.dataset.item); if (it) detailSheet({ item: it }); return; }
  if (e.target.closest('#planDay')) { dayRef(keyOf(cur)).work = true; save(); render(); }
});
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
$('todayBtn').onclick = jumpToday;
$('clockInfo').onclick = clockSheet;
$('clockBtn').onclick = () => {
  const k = keyOf(cur); if (!isToday(cur)) return;
  const d = dayRef(k); d.clock = d.clock || [];
  const open = d.clock.find((x) => x.o == null);
  snapshot(k);
  if (open) { open.o = Math.max(open.i, nowMin()); toast('Clocked out at ' + fmt(open.o) + ', ' + dur(clockInfo(k, true).total) + ' today', true); }
  else { d.clock.push({ i: nowMin(), o: null }); toast('Clocked in at ' + fmt(nowMin()), true); }
  save(); render(); buzz();
};

// ---------- settings ----------
let palOpen = -1;
function openSettings() { palOpen = -1; drawSettings(); const p = $('settings'); p.hidden = false; requestAnimationFrame(() => p.classList.add('show')); }
function closeSettings() { const p = $('settings'); if (p.hidden) return; p.classList.remove('show'); setTimeout(() => { p.hidden = true; }, 220); scrolledFor = ''; render(); }
function sw(name, on, title, sub) { return '<div class="rowi"><div class="grow"><div class="rt">' + title + '</div>' + (sub ? '<div class="rs">' + sub + '</div>' : '') + '</div><button class="toggle" data-sw="' + name + '" role="switch" aria-label="' + title + '" aria-checked="' + (on ? 'true' : 'false') + '"><span class="knob"></span></button></div>'; }
function seg(name, val, opts) { return '<div class="seg">' + opts.map(([v, l]) => '<button data-seg="' + name + '" data-v="' + v + '" class="' + (String(val) === String(v) ? 'sel' : '') + '">' + l + '</button>').join('') + '</div>'; }
function drawSettings() {
  const st = S.settings;
  const lenOpts = (sel) => st.presets.concat(st.presets.includes(sel) ? [] : [sel]).sort((a, b) => a - b).map((m) => '<option value="' + m + '"' + (m === sel ? ' selected' : '') + '>' + dur(m) + '</option>').join('');
  const qa = st.types.map((t, i) => '<div class="qa">'
    + '<button class="swbtn" data-pal="' + i + '" style="background:' + t.color + '" aria-label="Change color for ' + esc(t.name) + '"></button>'
    + '<input data-tname="' + i + '" value="' + esc(t.name) + '" maxlength="24" aria-label="Name">'
    + '<select data-tlen="' + i + '" aria-label="Default length">' + lenOpts(t.len) + '</select>'
    + '<button class="xbtn" data-tdel="' + i + '" aria-label="Remove ' + esc(t.name) + '"' + (st.types.length < 2 ? ' disabled' : '') + '>×</button>'
    + (palOpen === i ? '<div class="palette">' + PALETTE.map((p) => '<button data-color="' + p + '" data-ti="' + i + '" class="' + (p === t.color ? 'sel' : '') + '" style="background:' + p + '" aria-label="Color ' + p + '"></button>').join('') + '</div>' : '')
    + '</div>').join('');
  const presets = st.presets.map((m) => '<span class="pchip">' + dur(m) + '<button data-pdel="' + m + '" aria-label="Remove ' + dur(m) + '"' + (st.presets.length < 2 ? ' disabled' : '') + '>×</button></span>').join(' ');
  $('settings').innerHTML = '<div class="phead"><button class="iconbtn" id="sBack" aria-label="Back">&#8249;</button><h2>Settings</h2></div>'
    + '<div class="sec"><h3>WORKDAY</h3><div class="card">'
    + '<div class="rowi"><div class="grow"><div class="rt">Starts</div></div><input type="time" id="sStart" value="' + toInput(st.start) + '"></div>'
    + '<div class="rowi"><div class="grow"><div class="rt">Ends</div><div class="rs">Open time is counted between these</div></div><input type="time" id="sEnd" value="' + toInput(st.end) + '"></div>'
    + '</div>'
    + '<h3>WORKDAYS</h3><div class="days7">' + [1, 2, 3, 4, 5, 6, 0].map((d) => '<button data-wd="' + d + '" aria-pressed="' + st.workdays.includes(d) + '" class="' + (st.workdays.includes(d) ? 'sel' : '') + '" aria-label="' + WEEKDAYS[d] + '">' + WEEKDAYS[d].slice(0, 2) + '</button>').join('') + '</div>'
    + '<div class="note">Other days show as a day off. You can still plan work on one from the day itself.</div>'
    + '<h3>WHEN I TAP OPEN TIME</h3>' + seg('mode', st.mode, [['quick', 'Quick add'], ['detailed', 'Add with details']])
    + '<div class="note">' + (st.mode === 'quick' ? 'One tap on a type fills the slot at its usual length. You can still add a name or initials from the same screen.' : 'Opens the full form so you can add a name or client initials, the start time and the length.') + '</div>'
    + '<h3>A NEW SLOT TODAY STARTS AT</h3>' + seg('startAt', st.startAt, [['now', 'Next open time from now'], ['gap', 'Start of the gap']])
    + '<h3>SLOTS SHOW</h3>' + seg('label', st.label, [['title', 'Name or initials'], ['type', 'Type only']])
    + '<h3>HIDE OPEN TIME SHORTER THAN</h3>' + seg('minGap', st.minGap, [[5, '5 min'], [10, '10 min'], [15, '15 min'], [30, '30 min']])
    + '<h3>LOOK</h3>' + seg('clock24', st.clock24 ? 1 : 0, [[0, '12 hour'], [1, '24 hour']])
    + '<div style="height:10px"></div>' + seg('zoom', st.zoom, [['compact', 'Compact'], ['normal', 'Normal'], ['large', 'Large']])
    + '<div class="card" style="margin-top:10px">' + sw('weekFoot', st.weekFoot, "This week's clocked hours", 'Shown at the bottom of each day') + sw('vibrate', st.vibrate, 'Vibrate', 'A short buzz when you add, move or clock in') + '</div>'
    + '<div class="note">Press and hold a slot to move it. Drag its bottom edge to change the length.</div>'
    + '<h3>QUICK ADDS · COLOR, NAME, USUAL LENGTH</h3><div class="card">' + qa
    + '<div class="addrow"><button class="addbtn" id="tAdd" style="width:100%">Add a quick add</button></div></div>'
    + '<h3>SLOT LENGTHS</h3><div class="card" style="padding:12px"><div class="chips">' + presets + '</div>'
    + '<div class="addrow" style="padding:12px 0 0"><input id="pNew" type="number" inputmode="numeric" min="5" max="480" step="5" placeholder="Minutes, e.g. 20"><button class="addbtn" id="pAdd">Add</button></div></div>'
    + '<h3>BACKUP</h3><div class="card">'
    + '<div class="rowi"><div class="grow"><div class="rt">Copy a backup</div><div class="rs">Copies everything as text you can paste into a note or a message to yourself</div></div><button class="addbtn" id="bCopy">Copy</button></div>'
    + '<div class="rowi"><div class="grow"><div class="rt">Restore a backup</div><div class="rs">Paste a backup to replace what is on this phone</div></div><button class="addbtn" id="bRestore">Paste</button></div>'
    + '<div class="rowi"><div class="grow"><div class="rt">Erase everything</div><div class="rs">Removes all slots, clock times and settings</div></div><button class="addbtn" id="bErase" style="color:var(--danger)">Erase</button></div>'
    + '</div>'
    + '<h3>ABOUT</h3><div class="note">Everything you enter, including client initials, stays on this phone. Nothing is sent anywhere.</div>'
    + '<div class="ver">Ledger · build ' + esc(BUILD) + '</div></div>';
}
$('gear').onclick = openSettings;
$('settings').addEventListener('click', (e) => {
  const b = e.target.closest('button'); if (!b) return;
  const st = S.settings;
  if (b.id === 'sBack') return closeSettings();
  if (b.dataset.seg) { const n = b.dataset.seg, v = b.dataset.v; st[n] = n === 'minGap' ? +v : n === 'clock24' ? v === '1' : v; save(); drawSettings(); return; }
  if (b.dataset.sw) { st[b.dataset.sw] = !st[b.dataset.sw]; save(); drawSettings(); return; }
  if (b.dataset.wd != null) { const d = +b.dataset.wd; st.workdays = st.workdays.includes(d) ? st.workdays.filter((x) => x !== d) : st.workdays.concat(d); save(); drawSettings(); return; }
  if (b.id === 'bCopy') {
    const txt = JSON.stringify({ app: 'ledger', v: 1, at: new Date().toISOString(), data: S });
    const done = () => toast('Backup copied. Paste it somewhere safe.');
    const fallback = () => { sheetCtx = { kind: 'backup' }; openSheet('<div class="sk">BACKUP</div><div class="sh">Copy this text</div><textarea id="bText" readonly></textarea><div class="btns"><button class="primary" id="bClose">Done</button></div>'); $('bText').value = txt; $('bText').select(); };
    try { navigator.clipboard.writeText(txt).then(done, fallback); } catch (e2) { fallback(); }
    return;
  }
  if (b.id === 'bRestore') { sheetCtx = { kind: 'backup' }; openSheet('<div class="sk">RESTORE</div><div class="sh">Paste your backup</div><textarea id="bText" placeholder="Paste the backup text here"></textarea><div class="note">This replaces everything on this phone.</div><div class="btns"><button class="ghost" id="bClose">Cancel</button><button class="primary" id="bDoRestore">Restore</button></div>'); return; }
  if (b.id === 'bErase') { sheetCtx = { kind: 'backup' }; openSheet('<div class="sk">ERASE</div><div class="sh">Erase everything?</div><div class="note">All slots, repeats, clock times and settings on this phone will be removed. This can\'t be undone, so copy a backup first if you might want it.</div><div class="btns"><button class="ghost" id="bClose">Cancel</button><button class="dangerbtn" id="bDoErase" style="border:1px solid var(--danger)">Erase everything</button></div>'); return; }
  if (b.dataset.pal != null) { palOpen = palOpen === +b.dataset.pal ? -1 : +b.dataset.pal; drawSettings(); return; }
  if (b.dataset.color) { st.types[+b.dataset.ti].color = b.dataset.color; palOpen = -1; save(); drawSettings(); return; }
  if (b.dataset.tdel != null) { if (st.types.length > 1) { st.types.splice(+b.dataset.tdel, 1); palOpen = -1; save(); drawSettings(); } return; }
  if (b.id === 'tAdd') { const used = st.types.map((t) => t.color); const col = PALETTE.find((p) => !used.includes(p)) || PALETTE[0]; st.types.push({ id: 't' + uid(), name: 'New type', color: col, len: st.presets.includes(30) ? 30 : st.presets[0] }); palOpen = st.types.length - 1; save(); drawSettings(); const inp = document.querySelector('[data-tname="' + (st.types.length - 1) + '"]'); if (inp) { inp.focus(); inp.select(); } return; }
  if (b.dataset.pdel) { if (st.presets.length > 1) { st.presets = st.presets.filter((m) => m !== +b.dataset.pdel); save(); drawSettings(); } return; }
  if (b.id === 'pAdd') { const v = Math.round(+$('pNew').value); if (v >= 5 && v <= 480 && !st.presets.includes(v)) { st.presets.push(v); st.presets.sort((a, c) => a - c); save(); drawSettings(); } else { toast('Pick a length from 5 to 480 minutes that isn\'t already listed'); } return; }
});
$('settings').addEventListener('change', (e) => {
  const t = e.target, st = S.settings;
  if (t.id === 'sStart' || t.id === 'sEnd') {
    const a = fromInput($('sStart').value), z = fromInput($('sEnd').value);
    if (a != null && z != null && z > a) { st.start = a; st.end = z; save(); }
    else { toast('The workday has to end after it starts'); drawSettings(); }
  } else if (t.dataset.tname != null) { const v = t.value.trim(); if (v) { st.types[+t.dataset.tname].name = v; save(); } else drawSettings(); }
  else if (t.dataset.tlen != null) { st.types[+t.dataset.tlen].len = +t.value; save(); }
});

// ---------- Android back button and refresh ----------
window.rcBack = () => {
  if (!$('sheet').hidden) { closeSheet(); return true; }
  if (!$('settings').hidden) { closeSettings(); return true; }
  return false;
};
setInterval(() => { if ($('sheet').hidden && $('settings').hidden && isToday(cur)) { const sc = $('day').scrollTop; render(); $('day').scrollTop = sc; } }, 30000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) { const sc = $('day').scrollTop; render(); $('day').scrollTop = sc; } });

render();
window.__ledger = { S, render, go, get layout() { return layout; }, get key() { return keyOf(cur); } };
})();
