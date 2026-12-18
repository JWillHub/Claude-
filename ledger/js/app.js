// Ledger: a dark, one-day-at-a-time work calendar. Everything is kept on the phone (localStorage).
(() => {
'use strict';
const KEY = 'ledger.v1';
const BUILD = '__BUILD__';
const PX = 1.25; // pixels per minute (75 per hour)
const PALETTE = ['#F5F5F5','#9CA3AF','#52525B','#FB923C','#F87171','#FACC15','#4ADE80','#2DD4BF','#60A5FA','#A78BFA','#F472B6','#C08457'];
const DEFAULTS = () => ({
  settings: {
    start: 480, end: 990, mode: 'quick', label: 'title', minGap: 10,
    presets: [15, 30, 45, 60, 90, 120],
    types: [
      { id: 'appt', name: 'Appointment', color: '#F5F5F5', len: 60 },
      { id: 'paper', name: 'Paperwork', color: '#9CA3AF', len: 30 },
      { id: 'meet', name: 'Meeting', color: '#A78BFA', len: 60 },
      { id: 'group', name: 'Group', color: '#60A5FA', len: 60 },
      { id: 'lunch', name: 'Lunch', color: '#52525B', len: 30 }
    ]
  },
  days: {}
});

// ---------- storage ----------
let S;
try { S = JSON.parse(localStorage.getItem(KEY)); } catch (e) { S = null; }
if (!S || !S.settings || !S.days) S = DEFAULTS();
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
function hm(m) { m = Math.round(m); let h = Math.floor(m / 60) % 24, mi = m % 60; const h12 = ((h + 11) % 12) + 1; return h12 + ':' + pad(mi); }
const ampm = (m) => (Math.floor(m / 60) % 24 >= 12 ? 'PM' : 'AM');
const fmt = (m) => hm(m) + ' ' + ampm(m);
const range = (a, b) => (ampm(a) === ampm(b) ? hm(a) : fmt(a)) + ' – ' + fmt(b);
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
const dayRef = (k) => (S.days[k] = S.days[k] || { items: [], clock: [] });
const MONTHS = ['January','February','March','April','May','June','July','August','September','October','November','December'];
const WEEKDAYS = ['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'];

// ---------- state ----------
let cur = midnight(new Date());
let scrolledFor = '';
let sheetCtx = null;
let undoState = null;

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
function gapsFor(items) {
  const st = S.settings; const sorted = items.slice().sort((a, b) => a.s - b.s);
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
  const items = dayData(k).items;
  let r0 = Math.min(st.start, ...items.map((i) => i.s)), r1 = Math.max(st.end, ...items.map((i) => i.e));
  r0 = Math.floor(r0 / 60) * 60; r1 = Math.ceil(r1 / 60) * 60;
  const y = (m) => (m - r0) * PX;
  const H = y(r1);
  let h = '<div class="grid" style="height:' + (H + 2) + 'px">';
  if (st.start > r0) h += '<div class="offhours" style="top:0;height:' + y(st.start) + 'px"></div>';
  if (st.end < r1) h += '<div class="offhours" style="top:' + y(st.end) + 'px;height:' + (H - y(st.end)) + 'px"></div>';
  for (let m = r0; m <= r1; m += 30) {
    h += '<div class="hr' + (m % 60 ? ' half' : '') + '" style="top:' + y(m) + 'px;left:' + (m % 60 ? 60 : 56) + 'px"></div>';
    if (m % 60 === 0) h += '<div class="hl" style="top:' + y(m) + 'px">' + (hm(m).replace(':00', '') + ' ' + ampm(m)) + '</div>';
  }
  gapsFor(items).forEach((g) => {
    const top = y(g.s) + 2, hh = Math.max(22, y(g.e) - y(g.s) - 4);
    const past = today ? g.e <= now : cur < midnight(new Date());
    h += '<button class="gap' + (past ? ' past' : '') + (hh < 34 ? ' tiny' : '') + '" data-gap="' + g.s + '-' + g.e + '" style="top:' + top + 'px;height:' + hh + 'px" aria-label="Open time ' + esc(range(g.s, g.e)) + ', tap to fill">'
      + '<span class="plus">+</span><span>' + (hh < 34 ? esc(hm(g.s)) + ' open' : 'Open · ' + esc(range(g.s, g.e))) + '</span><span class="len">' + dur(g.e - g.s) + '</span></button>';
  });
  lanes(items).forEach((it) => {
    const t = typeOf(it.type), top = y(it.s) + 1, hh = Math.max(24, y(it.e) - y(it.s) - 2);
    const label = (st.label === 'title' && it.title) ? it.title : t.name;
    const sub = range(it.s, it.e) + ((st.label === 'title' && it.title) ? ' · ' + t.name : (it.title ? ' · ' + it.title : ''));
    const past = today ? it.e <= now : cur < midnight(new Date());
    const curNow = today && it.s <= now && it.e > now;
    const w = 'calc((100% - 76px) / ' + it._n + ' - ' + (it._n > 1 ? 4 : 0) + 'px)';
    const left = 'calc(66px + (100% - 76px) * ' + it._col + ' / ' + it._n + ')';
    h += '<button class="blk' + (hh < 44 ? ' short' : '') + (past ? ' past' : '') + (curNow ? ' cur' : '') + '" data-item="' + esc(it.id) + '" style="top:' + top + 'px;height:' + hh + 'px;left:' + left + ';width:' + w + ';background:' + t.color + ';color:' + inkFor(t.color) + '">'
      + '<span class="t">' + esc(label) + '</span><span class="s">' + esc(sub) + '</span></button>';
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
  const open = gapsFor(items).reduce((a, g) => a + (today ? Math.max(0, g.e - Math.max(g.s, now)) : g.e - g.s), 0);
  $('foot').innerHTML = '<span><b>' + items.length + '</b> scheduled · <b>' + dur(open) + '</b> open' + (today ? ' left' : '') + '</span><span>Off ' + fmt(st.end) + '</span>';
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

// ---------- toast with undo ----------
let toastTimer = null;
function toast(msg, canUndo) {
  const t = $('toast');
  t.innerHTML = '<span>' + esc(msg) + '</span>' + (canUndo ? '<button id="undoBtn">Undo</button>' : '');
  t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.hidden = true; undoState = null; }, 4500);
  if (canUndo) $('undoBtn').onclick = () => { if (undoState) { S.days[undoState.k] = JSON.parse(undoState.d); save(); render(); } undoState = null; t.hidden = true; };
}
function snapshot(k) { undoState = { k, d: JSON.stringify(dayData(k)) }; }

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
  if (!isToday(cur)) return gs;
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
  sheetCtx = { kind: 'detail', editing, id: editing ? it.id : null, gs: opts.gs, ge: opts.ge, type: firstType, s, len, fill: false };
  const types = st.types.map((t) => '<button class="tbtn' + (t.id === firstType ? ' sel' : '') + '" data-dt="' + esc(t.id) + '"><span class="sw" style="background:' + t.color + '"></span><span class="tl">' + esc(t.name) + '</span></button>').join('');
  openSheet('<div class="sk">' + (editing ? 'EDIT' : 'ADD TO OPEN TIME · ' + dur(opts.ge - opts.gs).toUpperCase()) + '</div>'
    + '<div class="sh" id="dHead"></div>'
    + '<div class="lab">Type</div><div class="types">' + types + '</div>'
    + '<div class="lab">Name or client initials (optional)</div><input id="dTitle" maxlength="40" autocomplete="off" autocapitalize="characters" placeholder="e.g. J.D. or Team huddle" value="' + esc(editing ? (it.title || '') : '') + '">'
    + '<div class="lab">Starts</div><input id="dStart" type="time" step="300" value="' + toInput(s) + '">'
    + '<div class="lab">Length</div><div class="chips" id="dLens"></div>'
    + '<div class="note" id="dNote"></div>'
    + '<div class="btns">' + (editing ? '<button class="dangerbtn" id="dDel">Delete</button>' : '<button class="ghost" id="dCancel">Cancel</button>') + '<button class="primary" id="dSave">' + (editing ? 'Save' : 'Add') + '</button></div>');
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
  const others = dayData(k).items.filter((i) => i.id !== c.id && i.s < c.s + c.len && i.e > c.s);
  const note = $('dNote');
  if (others.length) { note.className = 'note warn'; note.textContent = 'Overlaps ' + others.map((o) => (o.title || typeOf(o.type).name) + ' at ' + fmt(o.s)).join(', ') + '. You can still save it.'; }
  else if (c.s + c.len > st.end) { note.className = 'note'; note.textContent = 'Runs past the end of your workday (' + fmt(st.end) + ').'; }
  else { note.className = 'note'; note.textContent = ''; }
}
function addItem(type, s, e, title) {
  const k = keyOf(cur); snapshot(k);
  dayRef(k).items.push({ id: uid(), type, s, e, title: title || '' });
  save(); render();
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
    else if (b.id === 'dCancel') closeSheet();
    else if (b.id === 'dDel') {
      const k = keyOf(cur); snapshot(k);
      const d = dayRef(k); const gone = d.items.find((i) => i.id === c.id);
      d.items = d.items.filter((i) => i.id !== c.id); save(); closeSheet(); render();
      toast('Deleted ' + (gone ? (gone.title || typeOf(gone.type).name) : 'item'), true);
    } else if (b.id === 'dSave') {
      const title = $('dTitle').value.trim();
      const s = c.s, e2 = c.s + c.len;
      if (c.editing) {
        const k = keyOf(cur); snapshot(k);
        const it = dayRef(k).items.find((i) => i.id === c.id);
        if (it) Object.assign(it, { type: c.type, title, s, e: e2 });
        save(); closeSheet(); render(); toast('Saved ' + (title || typeOf(c.type).name), true);
      } else { closeSheet(); addItem(c.type, s, e2, title); }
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
  const g = e.target.closest('[data-gap]');
  if (g) {
    const [gs, ge] = g.dataset.gap.split('-').map(Number);
    if (S.settings.mode === 'quick') quickSheet(gs, ge); else detailSheet({ gs, ge });
    return;
  }
  const b = e.target.closest('[data-item]');
  if (b) { const it = dayData(keyOf(cur)).items.find((i) => i.id === b.dataset.item); if (it) detailSheet({ item: it }); }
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
  save(); render();
};

// ---------- settings ----------
let palOpen = -1;
function openSettings() { palOpen = -1; drawSettings(); const p = $('settings'); p.hidden = false; requestAnimationFrame(() => p.classList.add('show')); }
function closeSettings() { const p = $('settings'); if (p.hidden) return; p.classList.remove('show'); setTimeout(() => { p.hidden = true; }, 220); scrolledFor = ''; render(); }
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
    + '<h3>WHEN I TAP OPEN TIME</h3>' + seg('mode', st.mode, [['quick', 'Quick add'], ['detailed', 'Add with details']])
    + '<div class="note">' + (st.mode === 'quick' ? 'One tap on a type fills the slot at its usual length. You can still add a name or initials from the same screen.' : 'Opens the full form so you can add a name or client initials, the start time and the length.') + '</div>'
    + '<h3>SLOTS SHOW</h3>' + seg('label', st.label, [['title', 'Name or initials'], ['type', 'Type only']])
    + '<h3>HIDE OPEN TIME SHORTER THAN</h3>' + seg('minGap', st.minGap, [[5, '5 min'], [10, '10 min'], [15, '15 min'], [30, '30 min']])
    + '<h3>QUICK ADDS · COLOR, NAME, USUAL LENGTH</h3><div class="card">' + qa
    + '<div class="addrow"><button class="addbtn" id="tAdd" style="width:100%">Add a quick add</button></div></div>'
    + '<h3>SLOT LENGTHS</h3><div class="card" style="padding:12px"><div class="chips">' + presets + '</div>'
    + '<div class="addrow" style="padding:12px 0 0"><input id="pNew" type="number" inputmode="numeric" min="5" max="480" step="5" placeholder="Minutes, e.g. 20"><button class="addbtn" id="pAdd">Add</button></div></div>'
    + '<h3>ABOUT</h3><div class="note">Everything you enter, including client initials, stays on this phone. Nothing is sent anywhere.</div>'
    + '<div class="ver">Ledger · build ' + esc(BUILD) + '</div></div>';
}
$('gear').onclick = openSettings;
$('settings').addEventListener('click', (e) => {
  const b = e.target.closest('button'); if (!b) return;
  const st = S.settings;
  if (b.id === 'sBack') return closeSettings();
  if (b.dataset.seg) { const v = b.dataset.v; st[b.dataset.seg] = b.dataset.seg === 'minGap' ? +v : v; save(); drawSettings(); return; }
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
window.__ledger = { S, render, go };
})();
