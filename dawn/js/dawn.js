// Dawn: the alarm list and editor. On the phone, alarms are kept and rung by the native side (Dawn plugin),
// so they ring with the app closed. In a browser this runs on a stand-in that saves to the page, for previewing only.
(() => {
'use strict';
const $ = id => document.getElementById(id);
const C = window.Capacitor;
const NATIVE = !!(C && C.isNativePlatform && C.isNativePlatform());
const APP_BUILD = parseInt('__BUILDNUM__', 10) || 0;
const REL = 'https://github.com/JWillHub/Claude-/releases/download/dawn-latest/';
const DAYS = ['S','M','T','W','T','F','S'], DAYN = ['Sun','Mon','Tue','Wed','Thu','Fri','Sat'];
const SOUNDS = [
  ['bowl', 'Singing bowl', 'Low, humming bowl'],
  ['orbit', 'Orbit', 'Slow, warm swell'],
  ['cello', 'Cello', 'Slow bowed tune'],
  ['organ', 'Organ', 'Warm, low chords'],
  ['gong', 'Gong', 'Deep, swelling strikes'],
  ['bells', 'Bells', 'Deep ringing bells'],
  ['harp', 'Harp', 'Soft plucked rise'],
  ['marimba', 'Marimba', 'Warm wooden notes'],
  ['rise', 'Rise', 'Climbing notes'],
  ['pulse', 'Pulse', 'Soft double tap'],
  ['drums', 'Drums', 'Low, steady march'],
  ['horn', 'Horn', 'Deep horn calls'],
  ['lowbeep', 'Low beep', 'Classic alarm beep, low pitched'],
  ['phone', 'Phone', "Your phone's alarm tone"],
];
const SND_OLD = { glass: 'bowl', chimes: 'gong', musicbox: 'organ', birds: 'cello', retro: 'drums', digital: 'lowbeep', beacon: 'horn' };   // high sounds swapped for deeper ones
const sndKey = k => SND_OLD[k] || k;
const CALMS = [
  ['rain', 'Rain', 'Steady rainfall'],
  ['storm', 'Thunderstorm', 'Rain with distant thunder'],
  ['brown', 'Brown noise', 'Deep, soft rumble'],
  ['deep', 'Deep brown noise', 'Darker, lower rumble'],
  ['heavy', 'Heavy rain', 'Downpour heard from indoors'],
  ['thunder', 'Distant thunder', 'Far-off rolls over soft rain'],
  ['ocean', 'Ocean waves', 'Slow rolling surf'],
  ['falls', 'Waterfall', 'Deep, steady roar'],
  ['cabin', 'Plane cabin', 'Low engine drone'],
  ['fan', 'Fan', 'Box fan hum'],
];
const CALM_OLD = { pink: 'brown', white: 'brown', wind: 'falls', fire: 'cabin', stream: 'falls' };   // sounds that were swapped for deeper ones
const calmKey = k => CALM_OLD[k] || k;
const TIMERS = [[0, 'Off'], [30, '30 min'], [60, '1 hr'], [120, '2 hr'], [-1, 'Until alarm']];
// appearance choices
const FONTS = [
  ['sora', 'Sora', "'Sora'"], ['outfit', 'Outfit', "'Outfit'"], ['grotesk', 'Grotesk', "'Space Grotesk'"],
  ['mono', 'Mono', "'JetBrains Mono'"], ['orbitron', 'Orbitron', "'Orbitron'"], ['system', 'Phone', 'system-ui'],
];
const ACCENTS = [
  ['white', 'White', '255,255,255'], ['ice', 'Ice', '196,228,255'], ['sky', 'Sky', '108,178,255'], ['mint', 'Mint', '112,232,186'],
  ['amber', 'Amber', '255,188,96'], ['rose', 'Rose', '255,138,172'], ['violet', 'Violet', '176,150,255'], ['red', 'Red', '255,92,92'],
];
const BGS = [
  ['black', 'Black', '#000000', '255,255,255', '255,236,214'], ['graphite', 'Graphite', '#0f1012', '210,215,225', '255,255,255'],
  ['midnight', 'Midnight', '#04060f', '90,120,255', '150,110,255'], ['forest', 'Forest', '#030a07', '80,200,150', '200,230,170'],
  ['plum', 'Plum', '#0b050f', '200,110,255', '255,120,180'], ['ember', 'Ember', '#0d0705', '255,140,70', '255,200,140'],
];
const LOOK0 = { font: 'sora', weight: 200, size: 1, accent: 'white', bg: 'black', tint: false, glow: true, orbs: true };
const SNOOZES = [5, 10, 15];
const MAXSNZ = [[1, '1 snooze', ''], [2, '2 snoozes', ''], [3, '3 snoozes', ''], [5, '5 snoozes', '']];
const RINGFOR = [[1, '1 minute', ''], [5, '5 minutes', ''], [10, '10 minutes', ''], [15, '15 minutes', ''], [30, '30 minutes', '']];
const NAPS = [20, 30, 45];

function callNative(method, opts){
  const P = (C.Plugins && C.Plugins.Dawn) || (C.registerPlugin && C.registerPlugin('Dawn'));
  return P[method](opts || {});
}

// ---------- browser stand-in ----------
const KEY = 'dawn.preview.v1';
const mock = {
  load(){ try { return JSON.parse(localStorage.getItem(KEY)) || { alarms: [], settings: {} }; } catch(e){ return { alarms: [], settings: {} }; } },
  save(s){ try { localStorage.setItem(KEY, JSON.stringify(s)); } catch(e){} },
  state(s){ return Object.assign({ perms: { notifications: true, fullScreen: true, exact: true, battery: true, alarmVolume: 80 }, ringing: false }, s); },
};
let audio = null;
const api = NATIVE ? {
  getState: () => callNative('getState'),
  saveAlarm: alarm => callNative('saveAlarm', { alarm }),
  setOn: (id, on) => callNative('setOn', { id, on }),
  skipNext: id => callNative('skipNext', { id }),
  deleteAlarm: id => callNative('deleteAlarm', { id }),
  setSettings: settings => callNative('setSettings', { settings }),
  test: alarm => callNative('test', { seconds: 10, alarm }),
  preview: sound => callNative('preview', { sound }),
  stopPreview: () => callNative('stopPreview'),
  allow: what => callNative('allow', { what }),
  calmPlay: o => callNative('calmPlay', o),
  calmStop: () => callNative('calmStop'),
  calmVolume: volume => callNative('calmVolume', { volume }),
  calmMix: (kind2, volume2) => callNative('calmMix', { kind2: kind2 || '', volume2 }),
  nap: (minutes, alarm) => callNative('nap', { minutes, alarm }),
} : {
  async getState(){ return mock.state(mock.load()); },
  async saveAlarm(a){ const s = mock.load(); a = Object.assign({}, a, { snoozeUntil: 0, lastFired: 0, skip: 0 }); const i = s.alarms.findIndex(x => x.id === a.id); if (i >= 0) s.alarms[i] = a; else s.alarms.push(a); mock.save(s); return mock.state(s); },
  async setOn(id, on){ const s = mock.load(); const a = s.alarms.find(x => x.id === id); if (a){ a.on = on; a.snoozeUntil = 0; a.skip = 0; } mock.save(s); return mock.state(s); },
  async skipNext(id){ const s = mock.load(); const a = s.alarms.find(x => x.id === id); if (a){ a.skip = a.skip > Date.now() ? 0 : nextFire(a, Date.now()); } mock.save(s); return mock.state(s); },
  async deleteAlarm(id){ const s = mock.load(); s.alarms = s.alarms.filter(x => x.id !== id); mock.save(s); return mock.state(s); },
  async setSettings(x){ const s = mock.load(); s.settings = Object.assign(s.settings || {}, x); mock.save(s); return mock.state(s); },
  async test(){ toast('Test alarms ring in the Android app'); return mock.state(mock.load()); },
  async preview(sound){ try { if (audio) audio.pause(); sound = sndKey(sound); if (sound === 'phone') sound = 'bowl'; audio = new Audio('sounds/' + sound + '.wav'); audio.loop = true; audio.play(); setTimeout(() => audio && audio.pause(), 6000); } catch(e){} },
  async stopPreview(){ if (audio) audio.pause(); },
  async allow(){},
  async calmPlay(o){ const s = mock.load(); s.calm = { kind: o.kind, volume: o.volume, endsAt: o.minutes > 0 ? Date.now() + o.minutes * 60000 : 0, untilAlarm: !!o.untilAlarm }; mock.save(s); toast('Calming sounds play in the Android app'); return mock.state(s); },
  async calmStop(){ const s = mock.load(); s.calm = { kind: null }; mock.save(s); return mock.state(s); },
  async calmVolume(){},
  async calmMix(k2, v2){ const s = mock.load(); if (s.calm) { s.calm.kind2 = k2 || null; s.calm.volume2 = v2; } mock.save(s); return mock.state(s); },
  async nap(minutes, alarm){ const s = mock.load(); const t = new Date(Date.now() + minutes * 60000); s.alarms = s.alarms.filter(x => x.id !== 'nap'); s.alarms.push(Object.assign({}, alarm, { id: 'nap', nap: true, label: 'Nap', h: t.getHours(), m: t.getMinutes(), days: [], on: true, snoozeUntil: t.getTime(), lastFired: 0 })); mock.save(s); return mock.state(s); },
};

// ---------- state ----------
let S = { alarms: [], settings: {}, perms: {} };
const set = () => S.settings || {};
const s24 = () => !!set().s24;
const pad = n => String(n).padStart(2, '0');
function fmt(h, m){ return s24() ? { t: pad(h) + ':' + pad(m), ap: '' } : { t: (h % 12 || 12) + ':' + pad(m), ap: h < 12 ? 'AM' : 'PM' }; }
function repeatText(days){
  if (!days || !days.length) return 'Once';
  if (days.length === 7) return 'Every day';
  const k = [...days].sort().join('');
  if (k === '12345') return 'Weekdays';
  if (k === '06') return 'Weekends';
  return [...days].sort().map(d => DAYN[d]).join(' ');
}
// same rule as the native side: a snooze wins, else the next matching day after now (and after the last ring)
function nextFire(a, now){
  if (!a.on) return 0;
  if (a.snoozeUntil > now) return a.snoozeUntil;
  const after = Math.max(now, a.lastFired || 0);
  const d = new Date(now); d.setSeconds(0, 0);
  for (let i = 0; i < 9; i++){
    const c = new Date(d); c.setDate(d.getDate() + i); c.setHours(a.h, a.m, 0, 0);
    const t = c.getTime();
    if (t > after && (!a.days || !a.days.length || a.days.includes(c.getDay())) && t !== (a.skip || 0)) return t;
  }
  return 0;
}
function untilText(ms){
  const mins = Math.max(1, Math.round(ms / 60000)), h = Math.floor(mins / 60), m = mins % 60, d = Math.floor(h / 24);
  if (d >= 1) return d + (d === 1 ? ' day ' : ' days ') + (h % 24) + ' hr';
  return (h ? h + ' hr ' : '') + (m || !h ? m + ' min' : '').trim();
}
function dayWord(t){
  const d = new Date(t), n = new Date(), tm = new Date(); tm.setDate(n.getDate() + 1);
  if (d.toDateString() === n.toDateString()) return 'Today';
  if (d.toDateString() === tm.toDateString()) return 'Tomorrow';
  return d.toLocaleDateString(undefined, { weekday: 'long' });
}
const visible = () => (S.alarms || []).filter(a => !a.test);

// ---------- clock ----------
// shrink the clock (AM/PM and seconds included) so it always fits the screen, whatever font, size and weight are picked
function fit(el){
  if (!el || !el.offsetParent) return;
  el.style.fontSize = '';
  const room = el.parentElement.clientWidth - 6, w = el.offsetWidth;   // offsetWidth ignores the press and swap animations' scaling
  if (w > room) el.style.fontSize = (parseFloat(getComputedStyle(el).fontSize) * room / w) + 'px';
}
let fitKey = '';
function fitClock(force){
  const el = $('time'), r = document.documentElement.style;
  const k = el.innerHTML.replace(/\d/g, '0') + '|' + r.getPropertyValue('--cf') + r.getPropertyValue('--cw') + r.getPropertyValue('--cs') + '|' + innerWidth;
  if (force || k !== fitKey){ fitKey = k; fit(el); }
}
addEventListener('resize', () => { fitClock(true); fit($('pvTime')); });
if (document.fonts){ document.fonts.ready.then(() => fitClock(true)); document.fonts.addEventListener && document.fonts.addEventListener('loadingdone', () => { fitClock(true); fit($('pvTime')); }); }
function tick(){
  const d = new Date(), f = fmt(d.getHours(), d.getMinutes()), stk = stacked(), te = $('time');
  if (!te.querySelector('.hh')) te.innerHTML = '<span class="hh"></span><span class="co">:</span><span class="mm"></span><span class="s"></span><span class="ap"></span>';
  const q = c => te.querySelector(c), hh = q('.hh'), mm = q('.mm');
  const put = () => {
    const H = f.t.split(':')[0], txt = { hh: stk ? pad(+H) : H, mm: pad(d.getMinutes()), s: pad(d.getSeconds()), ap: f.ap };
    Object.keys(txt).forEach(k => { const e = q('.' + k); if (e.textContent !== txt[k]) e.textContent = txt[k]; });
    q('.s').hidden = !set().sec; q('.ap').hidden = !f.ap;
  };
  if (te.classList.contains('stk') !== stk && te.offsetParent){
    // glide between one line and stacked: the hours and minutes move and scale from where they were to where they land
    const parts = [hh, mm], before = parts.map(e => e.getBoundingClientRect()), h0 = te.offsetHeight;
    te.classList.toggle('stk', stk); put(); fitClock(true);
    const after = parts.map(e => e.getBoundingClientRect()), h1 = te.offsetHeight;
    parts.forEach((e, i) => {
      const a = before[i], b = after[i], k = a.height / (b.height || 1);
      e.style.transition = 'none';
      e.style.transform = 'translate(' + ((a.left + a.width / 2) - (b.left + b.width / 2)) + 'px,' + ((a.top + a.height / 2) - (b.top + b.height / 2)) + 'px) scale(' + k + ')';
    });
    te.style.transition = 'none'; te.style.height = h0 + 'px'; void te.offsetWidth;
    requestAnimationFrame(() => {
      parts.forEach(e => { e.style.transition = 'transform .7s var(--float)'; e.style.transform = ''; });
      te.style.transition = 'height .7s var(--float)'; te.style.height = h1 + 'px';
    });
    clearTimeout(tick.t); tick.t = setTimeout(() => { te.style.height = ''; te.style.transition = ''; parts.forEach(e => e.style.transition = ''); }, 760);
  } else { te.classList.toggle('stk', stk); put(); }
  fitClock();
  $('date').textContent = d.toLocaleDateString(undefined, { weekday: 'long', month: 'long', day: 'numeric' });
  $('date').hidden = !!set().hideDate;
  if (d.getSeconds() === 0) renderNext();
}

function renderNext(){}   // the next-alarm pill is gone; the list shows each alarm

function render(){
  island();
  const list = $('list'); list.innerHTML = '';
  const all = visible().sort((a, b) => (a.h * 60 + a.m) - (b.h * 60 + b.m));
  if (!all.length) list.innerHTML = '<div class="empty">No alarms yet. Tap + to set one.</div>';
  const now = Date.now();
  all.forEach(a => {
    const f = fmt(a.h, a.m);
    const row = document.createElement('div'); row.className = 'arow';
    row.innerHTML = '<div class="del"><svg class="ico" viewBox="0 0 24 24"><path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/></svg></div>';
    const el = document.createElement('div');
    el.className = 'alarm glass' + (a.on && !set().paused ? '' : ' off');
    el.innerHTML = '<div class="main"><div class="t">' + f.t + '<small>' + f.ap + '</small></div><div class="meta"></div></div><label class="sw"><input type="checkbox"' + (a.on ? ' checked' : '') + '><i></i></label>';
    const meta = el.querySelector('.meta');
    let txt = a.nap ? 'Nap · rings in ' + untilText(Math.max(0, (a.snoozeUntil || nextFire(a, now)) - now)) : (a.label || '');
    if (a.on && a.snoozeUntil > now && !a.nap){ const sn = new Date(a.snoozeUntil), sf = fmt(sn.getHours(), sn.getMinutes()); txt = (txt ? txt + ' · ' : '') + 'Snoozed to ' + sf.t + (sf.ap ? ' ' + sf.ap : ''); }
    meta.textContent = txt; meta.hidden = !txt;
    el.querySelector('.main').onclick = () => { if (gest.block) return; openEditor(a.id); };
    el.querySelector('input').onchange = e => {
      const on = e.target.checked;
      change(api.setOn(a.id, on), on ? setToast({ ...a, on: true, snoozeUntil: 0, skip: 0, lastFired: 0 }) : 'Alarm off');
    };
    cardGestures(row, el, a);
    row.appendChild(el);
    list.appendChild(row);
  });
  renderSetup();
  renderCalm();
}

// on an alarm: hold to add a label, swipe left to delete
const gest = { block: false };
function cardGestures(row, el, a){
  let x0, y0, dx = 0, t0, mode = null, hold;
  const del = row.querySelector('.del');
  el.addEventListener('touchstart', e => {
    if (e.target.closest('.sw')) { mode = 'none'; return; }
    x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; dx = 0; t0 = Date.now(); mode = null; gest.block = false;
    clearTimeout(hold);
    hold = setTimeout(() => { if (mode === null){ mode = 'hold'; gest.block = true; try { navigator.vibrate && navigator.vibrate(12); } catch(_){} el.classList.add('held'); openLabel(a); } }, 480);
  }, { passive: true });
  el.addEventListener('touchmove', e => {
    if (mode === 'none' || mode === 'hold') return;
    const mx = e.touches[0].clientX - x0, my = e.touches[0].clientY - y0;
    if (mode === null){
      if (Math.abs(mx) < 9 && Math.abs(my) < 9) return;
      clearTimeout(hold);
      mode = (mx < 0 && Math.abs(mx) > Math.abs(my) * 1.2) ? 'swipe' : 'none';
      if (mode === 'swipe'){ gest.block = true; el.classList.add('drag'); }
    }
    if (mode === 'swipe'){
      dx = Math.min(0, mx);
      el.style.transform = 'translateX(' + dx + 'px)';
      del.style.opacity = Math.min(1, -dx / 90);
      del.classList.toggle('arm', -dx > el.offsetWidth * 0.38);
      if (e.cancelable) e.preventDefault();
    }
  }, { passive: false });
  const end = e => {
    clearTimeout(hold); el.classList.remove('held');
    if (mode === 'hold' && e && e.cancelable) e.preventDefault();   // no tap lands on the label card that just opened
    if (mode === 'swipe'){
      el.classList.remove('drag');
      const fast = -dx > 50 && -dx / Math.max(1, Date.now() - t0) > 0.7;
      if (-dx > el.offsetWidth * 0.38 || fast){
        el.style.transform = 'translateX(-110%)'; el.style.opacity = '0'; row.classList.add('gone');
        setTimeout(() => deleteWithUndo(a), 320);
      } else { el.style.transform = ''; del.style.opacity = ''; }
    }
    setTimeout(() => { gest.block = false; }, 60);
    mode = null;
  };
  el.addEventListener('touchend', end, { passive: false }); el.addEventListener('touchcancel', end);
  el.addEventListener('contextmenu', e => e.preventDefault());
}
function deleteWithUndo(a){
  const keep = JSON.parse(JSON.stringify(a));
  change(api.deleteAlarm(a.id));
  toast('Alarm deleted', 'Undo', () => change(api.saveAlarm(keep), 'Alarm restored'));
}

// label: added by holding an alarm
let lblFor = null, lblAt = 0;
function openLabel(a){
  lblFor = a; lblAt = Date.now(); $('lblIn').value = a.label || ''; open('lbl');
  setTimeout(() => { $('lblIn').focus(); }, 260);
}
function saveLabel(){
  if (!lblFor) return;
  const a = { ...lblFor, label: $('lblIn').value.trim() };
  $('lblIn').blur(); close('lbl');
  change(api.saveAlarm(a), a.label ? 'Label saved' : 'Label removed');
  lblFor = null;
}
$('lblSave').onclick = saveLabel;
$('lblIn').onkeydown = e => { if (e.key === 'Enter') saveLabel(); };
$('lblCancel').onclick = () => { $('lblIn').blur(); close('lbl'); lblFor = null; };

function setToast(a){
  if (set().paused) return 'Saved. Alarms are paused';
  const t = nextFire(a, Date.now());
  return t ? 'Rings in ' + untilText(t - Date.now()) : 'Saved';
}

async function refresh(){ try { S = await api.getState(); } catch(e){} applyLook(look()); render(); tick(); if (calmOn()) calmPoll(); }
async function change(p, msg){ try { S = await p; } catch(e){ toast('That didn\'t work: ' + ((e && e.message) || e)); return; } render(); if (msg) toast(msg); }

// ---------- what Android needs allowed ----------
const NEEDS = [
  ['notifications', 'Notifications', 'Shows the alarm and its Snooze and Dismiss buttons', true],
  ['fullScreen', 'Full-screen alarms', 'Lets the alarm fill the screen when the phone is locked', true],
  ['exact', 'Alarms and reminders', 'Rings on the exact minute', true],
  ['battery', 'Unrestricted battery', "Keeps Samsung's battery saver from putting Dawn to sleep", false],
];
function permRows(showOk){
  const p = S.perms || {};
  let html = '';
  NEEDS.forEach(([k, name, why, req]) => {
    if (p[k] && !showOk) return;
    html += '<div class="prow"><div><b>' + name + (req ? '' : ' <span style="display:inline;color:var(--faint)">(recommended)</span>') + '</b><span>' + why + '</span></div>' +
      (p[k] ? '<span class="ok">On</span>' : '<button class="pill small white" data-allow="' + k + '">Allow</button>') + '</div>';
  });
  if ((p.alarmVolume ?? 100) < 25) html += '<div class="prow"><div><b>Alarm volume is ' + (p.alarmVolume === 0 ? 'off' : 'low') + '</b><span>Dawn raises it a little when an alarm rings, but setting it yourself is better</span></div><button class="pill small" data-allow="sound">Sound</button></div>';
  return html;
}
function needCount(){
  const p = S.perms || {};
  return NEEDS.filter(([k]) => !p[k]).length + ((p.alarmVolume ?? 100) < 25 ? 1 : 0);
}
function renderSetup(){
  if (!NATIVE) $('foot').textContent = 'This is a preview. Alarms ring from the Android app.';
  const n = needCount(), pill = $('setupPill'), sub = $('stSuSub');
  pill.hidden = !n;
  if (n) pill.innerHTML = '<span class="warn"></span>Finish setup · ' + n + ' left<svg class="ico chev" viewBox="0 0 24 24"><path d="M9 6l6 6-6 6"/></svg>';
  sub.textContent = n ? n + ' to allow so alarms always ring' : 'All set';
  sub.classList.toggle('need', !!n);
  $('suRows').innerHTML = permRows(true);
  $('suRows').querySelectorAll('[data-allow]').forEach(b => b.onclick = () => api.allow(b.dataset.allow));
}
$('setupPill').onclick = () => { renderSetup(); open('su'); };
$('stSu').onclick = () => { renderSetup(); open('su'); };


// ---------- editor ----------
let ed = null;
const uid = () => Math.random().toString(36).slice(2, 10);
const ITEM = 56;

// loop: the numbers repeat above and below, so the wheel turns forever with no blank space at either end
const REP = 7;
function buildWheel(el, items, value, onPick, loop){
  const n = items.length, idx = Math.max(0, items.findIndex(i => i[0] === value));
  const rows = loop ? Array.from({ length: n * REP }, (_, j) => items[j % n]) : items;
  el.innerHTML = (loop ? '' : '<div class="pad"></div>') + rows.map(i => '<div>' + i[1] + '</div>').join('') + (loop ? '' : '<div class="pad"></div>');
  const kids = loop ? [...el.children] : [...el.children].slice(1, -1);
  const off = loop ? 1 : 0;   // with no pad on top, the row in the band is one below the top row
  const rowAt = () => Math.min(kids.length - 1, Math.max(0, Math.round(el.scrollTop / ITEM) + off));
  const topFor = r => (r - off) * ITEM;
  let last = -1;
  const mark = () => { const r = rowAt(); if (r !== last){ if (kids[last]) kids[last].classList.remove('sel'); kids[r].classList.add('sel'); last = r; } return r; };
  const start = loop ? Math.floor(REP / 2) * n + idx : idx;
  requestAnimationFrame(() => { el.scrollTop = topFor(start); mark(); });
  let t;
  el.onscroll = () => {
    mark(); clearTimeout(t);
    t = setTimeout(() => {
      let r = mark();
      if (loop && (r < 2 * n || r >= (REP - 2) * n)){ r = Math.floor(REP / 2) * n + (r % n); el.scrollTop = topFor(r); mark(); }
      onPick(rows[r][0]);
    }, 110);
  };
  kids.forEach((k, j) => k.onclick = () => el.scrollTo({ top: topFor(j), behavior: 'smooth' }));
}
function drawWheels(){
  const h24 = s24();
  const hours = h24 ? [...Array(24)].map((_, i) => [i, pad(i)]) : [...Array(12)].map((_, i) => [i + 1, String(i + 1)]);
  const hv = h24 ? ed.h : (ed.h % 12 || 12);
  buildWheel($('wH'), hours, hv, v => { ed.h = h24 ? v : (v % 12) + (ed.h >= 12 ? 12 : 0); inWhen(); }, true);
  buildWheel($('wM'), [...Array(60)].map((_, i) => [i, pad(i)]), ed.m, v => { ed.m = v; inWhen(); }, true);
  $('wA').style.display = h24 ? 'none' : '';
  if (!h24) buildWheel($('wA'), [['AM', 'AM'], ['PM', 'PM']], ed.h >= 12 ? 'PM' : 'AM', v => { const pm = v === 'PM'; if (pm && ed.h < 12) ed.h += 12; if (!pm && ed.h >= 12) ed.h -= 12; inWhen(); });
  inWhen();
}
function inWhen(){ return;
  const t = nextFire({ ...ed, on: true, snoozeUntil: 0, lastFired: 0, skip: 0 }, Date.now());
  $('inWhen').textContent = t ? 'Rings ' + dayWord(t).replace('Today', 'today').replace('Tomorrow', 'tomorrow') + ', in ' + untilText(t - Date.now()) : '';
}
function drawDays(){
  const c = $('edDays'); c.innerHTML = '';
  DAYS.forEach((l, i) => {
    const b = document.createElement('button'); b.textContent = l; b.className = ed.days.includes(i) ? 'on' : '';
    b.onclick = () => { ed.days = ed.days.includes(i) ? ed.days.filter(x => x !== i) : [...ed.days, i].sort(); drawDays(); inWhen(); };
    c.appendChild(b);
  });
}
let playing = null;
// a dropdown: the chosen item on top, the rest folding open underneath it
function dropdown(el, o){
  const cur = o.items.find(i => i[0] === o.cur) || o.items[0];
  el.innerHTML = '<button class="ddhead"><div><b></b><span></span></div><svg class="ico chev" viewBox="0 0 24 24"><path d="M6 9l6 6 6-6"/></svg></button><div class="ddwrap"><div class="ddlist"></div></div>';
  el.querySelector('.ddhead b').textContent = o.name || cur[1];
  const hs = el.querySelector('.ddhead span'); hs.textContent = o.sub !== undefined ? o.sub : (cur[2] || '');
  el.classList.toggle('live', !!o.live);
  const list = el.querySelector('.ddlist');
  o.items.forEach(([k, name, sub]) => {
    const b = document.createElement('button');
    const live = o.active && o.active(k);
    b.className = (k === o.cur ? 'on' : '') + (live ? ' live' : '');
    b.innerHTML = '<i></i><b></b><span></span>';
    b.querySelector('b').textContent = name; b.querySelector('span').textContent = live ? (o.liveText || 'Playing') : (sub || '');
    b.onclick = () => { if (!o.stay) el.classList.remove('open'); o.onPick(k); };
    list.appendChild(b);
  });
  // a small stop button at the end of the row, shown while something is playing
  if (o.onStop){
    el.insertAdjacentHTML('beforeend', '<button class="ddstop" aria-label="Stop"><i></i></button>');
    el.querySelector('.ddstop').onclick = e => { e.stopPropagation(); o.onStop(); };
  }
  el.classList.toggle('canstop', !!(o.onStop && o.showStop));
  el.querySelector('.ddhead').onclick = () => {
    const opening = !el.classList.contains('open');
    document.querySelectorAll('.dd.open').forEach(d => d.classList.remove('open'));
    if (opening) el.classList.add('open');
  };
}
function drawSounds(){
  dropdown($('edSounds'), {
    items: SOUNDS, cur: ed.sound, stay: true, active: k => playing === k, liveText: 'Playing a sample',
    showStop: !!playing, onStop: () => { playing = null; api.stopPreview(); clearTimeout(drawSounds.t); drawSounds(); },
    onPick: k => {
      ed.sound = k;
      if (playing === k){ playing = null; api.stopPreview(); }
      else { playing = k; api.preview(k).catch(() => {}); clearTimeout(drawSounds.t); drawSounds.t = setTimeout(() => { playing = null; if (ed) drawSounds(); }, 6000); }
      drawSounds();
    },
  });
}
function drawSnooze(){
  const c = $('edSnooze'); c.innerHTML = '';
  SNOOZES.forEach(n => {
    const b = document.createElement('button'); b.textContent = n + ' min'; b.className = ed.snooze === n ? 'on' : '';
    b.onclick = () => { ed.snooze = n; drawSnooze(); };
    c.appendChild(b);
  });
}
function drawLimits(){   // snooze limit and ring length are app-wide settings
  // each row: a switch, and its value in the accent color under the name; tapping the value opens a small pop-up of choices
  const snz = set().maxSnooze || 0, snzPick = snz || set().maxSnoozePick || 3;
  const ring = set().ringFor ?? 10, ringPick = ring || set().ringForPick || 10;
  const name = (list, v) => (list.find(x => x[0] === v) || list[0])[1];
  $('stSnzOn').checked = snz > 0; $('stRingOn').checked = ring > 0;
  $('stSnzSub').textContent = snz > 0 ? name(MAXSNZ, snz) : 'Off, snooze as often as you like';
  $('stRingSub').textContent = ring > 0 ? name(RINGFOR, ring) : 'Off, rings until you stop it';
  $('stSnzSub').classList.toggle('val', snz > 0); $('stRingSub').classList.toggle('val', ring > 0);
  $('stSnzPk').onclick = () => popMenu($('stSnzSub'), MAXSNZ, snzPick, v => change(api.setSettings({ maxSnooze: v, maxSnoozePick: v })).then(drawLimits));
  $('stRingPk').onclick = () => popMenu($('stRingSub'), RINGFOR, ringPick, v => change(api.setSettings({ ringFor: v, ringForPick: v })).then(drawLimits));
}
$('stSnzOn').onchange = e => { const p = set().maxSnoozePick || 3; change(api.setSettings({ maxSnooze: e.target.checked ? p : 0, maxSnoozePick: p })).then(drawLimits); };
$('stRingOn').onchange = e => { const p = set().ringForPick || set().ringFor || 10; change(api.setSettings({ ringFor: e.target.checked ? p : 0, ringForPick: p })).then(drawLimits); };
// small pop-up of choices beside the tapped text; a tap anywhere outside closes it
function popMenu(anchor, items, cur, onPick){
  const pop = $('pop'); pop.innerHTML = '';
  items.forEach(([k, label]) => {
    const b = document.createElement('button'); b.textContent = label; if (k === cur) b.className = 'on';
    b.onclick = () => { popClose(); onPick(k); };
    pop.appendChild(b);
  });
  const r = anchor.getBoundingClientRect();
  pop.style.left = Math.max(16, Math.min(r.left - 6, innerWidth - 16 - 180)) + 'px';
  pop.classList.add('show'); document.body.classList.add('popping');
  const h = pop.offsetHeight, below = r.bottom + 8;
  pop.style.top = (below + h > innerHeight - 16 ? Math.max(16, r.top - 8 - h) : below) + 'px';
  pop.style.transformOrigin = (below + h > innerHeight - 16 ? 'bottom' : 'top') + ' left';
  requestAnimationFrame(() => pop.classList.add('in'));
}
function popClose(){ const pop = $('pop'); pop.classList.remove('in', 'show'); document.body.classList.remove('popping'); }
$('popBg').addEventListener('pointerdown', e => { e.preventDefault(); popClose(); });
function openEditor(id){
  const src = id ? visible().find(a => a.id === id) : null;
  ed = src ? JSON.parse(JSON.stringify(src)) : { id: uid(), h: 7, m: 0, label: '', days: [1,2,3,4,5], sound: 'bowl', snooze: 10, challenge: false, on: true };
  if (!SNOOZES.includes(ed.snooze)) ed.snooze = 10;
  ed.sound = sndKey(ed.sound || 'bowl');
  $('edSounds').classList.remove('open'); $('ed').scrollTop = 0;
  if (!ed.days) ed.days = [];
  $('edTitle').textContent = src ? 'Edit alarm' : 'New alarm';
  $('edDel').style.display = src ? '' : 'none';
  $('edChal').checked = !!ed.challenge;
  drawDays(); drawSounds(); drawSnooze();
  drawWheels();
  open('ed');
}
function readEditor(){
  ed.challenge = $('edChal').checked;
  return ed;
}
$('edSave').onclick = () => {
  const a = { ...readEditor(), on: true };
  stopPlaying(); close('ed');
  change(api.saveAlarm(a), setToast({ ...a, snoozeUntil: 0, lastFired: 0, skip: 0 }));
};
$('edCancel').onclick = () => { stopPlaying(); close('ed'); };
$('edDel').onclick = () => { stopPlaying(); close('ed'); change(api.deleteAlarm(ed.id), 'Alarm deleted'); };
function stopPlaying(){ if (playing){ playing = null; api.stopPreview(); } }

// ---------- settings ----------
$('setBtn').onclick = () => {
  $('stPause').checked = !!set().paused; $('st24').checked = s24(); $('stSec').checked = !!set().sec; $('stDate').checked = !!set().hideDate;
  $('stSunrise').checked = set().sunrise !== false; $('stVib').checked = set().vibrate !== false; $('stVolSnz').checked = set().volSnooze !== false; { const v = set().volLog || ''; $('stVolLog').hidden = !v; $('stVolLog').textContent = v ? 'Last alarm: ' + v : ''; } calmSub(); drawLimits();
  renderSetup(); fillVersion(); apSub(); open('st');
};
$('stDate').onchange = e => { change(api.setSettings({ hideDate: e.target.checked })); };
$('stSunrise').onchange = e => change(api.setSettings({ sunrise: e.target.checked }));
$('stVib').onchange = e => change(api.setSettings({ vibrate: e.target.checked }));
$('stVolSnz').onchange = e => change(api.setSettings({ volSnooze: e.target.checked }));
$('stPause').onchange = e => change(api.setSettings({ paused: e.target.checked }), e.target.checked ? 'All alarms paused' : 'Alarms are back on');
$('st24').onchange = e => change(api.setSettings({ s24: e.target.checked }));
$('stSec').onchange = e => change(api.setSettings({ sec: e.target.checked }));

// ---------- sheets ----------
// open on a fresh frame, after the content is built and laid out, so the fade starts smoothly instead of dropping its first frames
const PAGES = ['ed', 'st', 'ap', 'su', 'calm'];
function cover(){ document.body.classList.toggle('cover', PAGES.some(p => $(p).classList.contains('open'))); }
function open(id){
  const el = $(id); el.classList.add('pre');
  requestAnimationFrame(() => requestAnimationFrame(() => { if (!el.classList.contains('pre')) return; el.classList.remove('pre'); el.classList.add('open'); setTimeout(cover, 480); }));
}
function close(id){ $(id).classList.remove('open', 'pre'); cover(); }
const SHEETS = ['lbl', 'nap', 'ap', 'su', 'calm', 'ed', 'st'];   // top-most first; ed, ap, su, calm and st are full pages, the rest slide up
$('lbl').addEventListener('click', e => { if (e.target === $('lbl') && Date.now() - lblAt > 500){ $('lblIn').blur(); close('lbl'); } });
['nap'].forEach(id => {
  const scrim = $(id), sh = scrim.querySelector('.sheet');
  scrim.addEventListener('click', e => { if (e.target === scrim){ stopPlaying(); close(id); } });
  // swipe the sheet down to close it (from its top, or anywhere once it's scrolled to the top)
  let y0 = null, dy = 0, t0 = 0;
  sh.addEventListener('touchstart', e => {
    if (e.target.closest('.wheel, input[type=range], .ddlist, .chips')) { y0 = null; return; }
    if (sh.scrollTop > 0 && !e.target.closest('.grab, .shead')) { y0 = null; return; }
    y0 = e.touches[0].clientY; dy = 0; t0 = Date.now();
  }, { passive: true });
  sh.addEventListener('touchmove', e => {
    if (y0 === null) return;
    dy = e.touches[0].clientY - y0;
    if (dy > 0){ sh.classList.add('drag'); sh.style.transform = 'translateY(' + dy + 'px)'; if (e.cancelable) e.preventDefault(); }
  }, { passive: false });
  sh.addEventListener('touchend', () => {
    if (y0 === null) return;
    const fast = dy > 40 && dy / Math.max(1, Date.now() - t0) > 0.6;
    sh.classList.remove('drag'); sh.style.transform = '';
    if (dy > 120 || fast){ stopPlaying(); close(id); }
    y0 = null; dy = 0;
  });
});
document.querySelectorAll('[data-back]').forEach(b => b.onclick = () => close(b.dataset.back));
$('addBtn').onclick = () => openEditor();
window.rcBack = () => {   // Android's back: close the top sheet first
  if (cEdit){ clockEdit(false); return true; }
  if ($('pop').classList.contains('show')){ popClose(); return true; }
  for (const id of SHEETS) if ($(id).classList.contains('open')){ stopPlaying(); close(id); return true; }
  return false;
};

// ---------- appearance ----------
const LOOKKEY = 'dawn.look';
const pick = (list, k) => list.find(x => x[0] === k) || list[0];
function look(){
  const s = set(), o = {};
  Object.keys(LOOK0).forEach(k => { const v = s['look_' + k]; o[k] = v === undefined ? LOOK0[k] : v; });
  return o;
}
function applyLook(L){
  const r = document.documentElement.style, a = pick(ACCENTS, L.accent), b = pick(BGS, L.bg), f = pick(FONTS, L.font);
  r.setProperty('--ac', a[2]);
  r.setProperty('--bg', b[2]); r.setProperty('--orb1', b[3]); r.setProperty('--orb2', b[4]);
  r.setProperty('--cf', f[2] + ",'Sora',system-ui,-apple-system,Roboto,sans-serif");
  r.setProperty('--cw', L.weight); r.setProperty('--cs', L.size);
  try { tick(); } catch(e){}
  fitClock(true); fit($('pvTime'));
  r.setProperty('--glow', L.glow ? (L.accent === 'white' ? .18 : .32) : 0);
  r.setProperty('--clk', L.tint ? 'color-mix(in srgb, rgb(' + a[2] + ') 70%, #fff)' : '#f2f2f2');
  document.querySelector('.bg').style.display = L.orbs ? '' : 'none';
  const m = document.querySelector('meta[name=theme-color]'); if (m) m.content = b[2];
  try { localStorage.setItem(LOOKKEY, JSON.stringify(L)); } catch(e){}
}
try { const c = JSON.parse(localStorage.getItem(LOOKKEY)); if (c) applyLook(Object.assign({}, LOOK0, c)); } catch(e){}
function setLook(k, v, quiet){
  const L = look(); L[k] = v; applyLook(L);
  S.settings = Object.assign({}, set(), { ['look_' + k]: v });
  if (quiet) return;   // while a slider is moving: show it, save when it's let go
  drawAppearance();
  api.setSettings({ ['look_' + k]: v }).then(st => { S = st; }).catch(() => {});
}
const fillP = el => el.style.setProperty('--p', ((el.value - el.min) / (el.max - el.min) * 100) + '%');
[['apWeight', 'weight'], ['apSize', 'size']].forEach(([id, k]) => {
  $(id).oninput = e => { fillP(e.target); const was = stacked(); setLook(k, +e.target.value, true); if (k === 'size' && was !== stacked()) drawAppearance(); };
  $(id).onchange = e => setLook(k, +e.target.value);
});
function apSub(){ const L = look(); $('stApSub').textContent = pick(FONTS, L.font)[1] + ' · ' + pick(ACCENTS, L.accent)[1] + ' on ' + pick(BGS, L.bg)[1].toLowerCase(); }
function seg(el, list, cur, fn){
  el.innerHTML = '';
  list.forEach(([v, name]) => { const b = document.createElement('button'); b.textContent = name; b.className = v === cur ? 'on' : ''; b.onclick = () => fn(v); el.appendChild(b); });
}
function drawAppearance(){
  const L = look(), d = new Date(), f = fmt(d.getHours(), d.getMinutes());
  const stk = stacked(); $('pvTime').classList.toggle('stk', stk);
  $('pvTime').innerHTML = stk ? '<span>' + pad(s24() ? d.getHours() : (d.getHours() % 12 || 12)) + '</span><span>' + pad(d.getMinutes()) + '</span>' : f.t + (f.ap ? '<small>' + f.ap + '</small>' : '');
  requestAnimationFrame(() => fit($('pvTime')));
  const fe = $('apFont'); fe.innerHTML = '';
  FONTS.forEach(([k, name, fam]) => {
    const b = document.createElement('button'); b.className = L.font === k ? 'on' : '';
    b.innerHTML = '<b style="font-family:' + fam + ',system-ui">7:30</b><span>' + name + '</span>';
    b.onclick = () => setLook('font', k); fe.appendChild(b);
  });
  $('apWeight').value = L.weight; fillP($('apWeight'));
  $('apSize').value = L.size; fillP($('apSize'));
  $('pvDate').textContent = set().hideDate ? '' : d.toLocaleDateString(undefined, { weekday: 'long', month: 'long', day: 'numeric' });
  const sw = (el, list, cur, key, color) => {
    el.innerHTML = '';
    list.forEach(x => { const b = document.createElement('button'); b.className = x[0] === cur ? 'on' : ''; b.innerHTML = '<i style="background:' + color(x) + '"></i>' + x[1]; b.onclick = () => setLook(key, x[0]); el.appendChild(b); });
  };
  sw($('apAccent'), ACCENTS, L.accent, 'accent', x => 'rgb(' + x[2] + ')');
  sw($('apBg'), BGS, L.bg, 'bg', x => 'radial-gradient(circle at 35% 30%,rgba(' + x[3] + ',.35),' + x[2] + ' 70%)');
  $('apTint').checked = !!L.tint; $('apGlow').checked = !!L.glow; $('apOrbs').checked = !!L.orbs;
  apSub();
}
$('apTint').onchange = e => setLook('tint', e.target.checked);
$('apGlow').onchange = e => setLook('glow', e.target.checked);
$('apOrbs').onchange = e => setLook('orbs', e.target.checked);
$('stAp').onclick = () => { drawAppearance(); open('ap'); };
$('apReset').onclick = () => {
  const x = {}; Object.keys(LOOK0).forEach(k => x['look_' + k] = LOOK0[k]);
  S.settings = Object.assign({}, set(), x); applyLook(LOOK0); drawAppearance();
  api.setSettings(x).then(st => { S = st; }).catch(() => {}); toast('Back to the original look');
};

// ---------- calming sounds ----------
const calm = () => S.calm || {};
const calmOn = () => !!calm().kind;
const calmPrefs = () => ({ kind: calmKey(set().calmKind || 'rain'), vol: set().calmVol ?? 60, timer: set().calmTimer ?? 0, kind2: calmKey(set().calmKind2 || ''), vol2: set().calmVol2 ?? 50 });
function calmWhen(){
  const c = calm();
  if (!c.endsAt) return c.untilAlarm ? 'Plays until your next alarm' : 'Plays until you stop it';
  const d = new Date(c.endsAt), f = fmt(d.getHours(), d.getMinutes());
  return (c.untilAlarm ? 'Stops when your alarm rings, ' : 'Stops at ') + f.t + (f.ap ? ' ' + f.ap : '');
}
function calmSub(){
  const on = calmOn(), el = $('stCalmSub');
  el.textContent = on ? pick(CALMS, calm().kind)[1] + (calm().kind2 ? ' + ' + pick(CALMS, calm().kind2)[1].toLowerCase() : '') + ' playing' : 'Rain, brown noise and more to mask ringing';
  el.classList.toggle('live', on);
}
function renderCalm(){
  const on = calmOn(), c = calm(), pr = calmPrefs();
  calmSub();
  if (!$('calm').matches('.open, .pre')) return;   // the page gets .open a couple of frames after .pre, so count both
  const cur = on ? calmKey(c.kind) : pr.kind;
  dropdown($('calmGrid'), {
    items: CALMS, cur, stay: true, live: on, active: k => on && calmKey(c.kind) === k, liveText: 'Playing · tap to stop',
    sub: on ? 'Playing · ' + calmWhen().replace(/^./, x => x.toLowerCase()) : 'Not playing. Open to choose and play',
    onPick: k => (on && calmKey(c.kind) === k) ? calmStop() : calmPlay(k),
    showStop: on, onStop: () => calmStop(),
  });
  seg($('calmTimer'), TIMERS, pr.timer, v => { saveCalm({ calmTimer: v }); if (calmOn()) calmPlay(calm().kind); else renderCalm(); });
  dropdown($('calmMix'), {
    items: [['', 'None', 'Just one sound'], ...CALMS.filter(x => x[0] !== cur)], cur: pr.kind2 === cur ? '' : pr.kind2,
    onPick: k => { saveCalm({ calmKind2: k }); if (calmOn()) api.calmMix(k, pr.vol2 / 100).then(st => { S = st; renderCalm(); }).catch(() => {}); renderCalm(); },
  });
  const v2 = $('calmVol2'); if (document.activeElement !== v2) v2.value = pr.vol2; v2.style.setProperty('--p', ((v2.value - 5) / 95 * 100) + '%');
  $('calmVol2Row').classList.toggle('off', !pr.kind2 || pr.kind2 === cur);
  const vol = $('calmVol'); if (document.activeElement !== vol) vol.value = pr.vol; vol.style.setProperty('--p', ((vol.value - 5) / 95 * 100) + '%');
}
function saveCalm(x){ S.settings = Object.assign({}, set(), x); api.setSettings(x).then(st => { S = st; renderCalm(); }).catch(() => {}); }
async function calmPlay(kind){
  const pr = calmPrefs();
  saveCalm({ calmKind: kind });
  const k2 = pr.kind2 === kind ? '' : pr.kind2;
  await change(api.calmPlay({ kind, volume: pr.vol / 100, minutes: pr.timer > 0 ? pr.timer : 0, untilAlarm: pr.timer === -1, kind2: k2, volume2: pr.vol2 / 100 }));
  renderCalm(); calmPoll(); setTimeout(refresh, 700);
}
// show it stopped the moment it's pressed, then tell the phone (the sound itself stops within a few hundredths of a second)
async function calmStop(){ S.calm = { kind: null }; renderCalm(); island(); await change(api.calmStop()); S.calm = { kind: null }; renderCalm(); island(); }
let calmT;
function calmPoll(){ clearInterval(calmT); calmT = setInterval(() => { if (!calmOn()) { clearInterval(calmT); return; } refresh(); }, 15000); }
$('island').onclick = () => $('stCalm').onclick();
// the island shows what's playing, or just its name when nothing is
function island(){
  const on = calmOn(), el = $('island');
  el.classList.toggle('live', on);
  $('islandTxt').textContent = on ? pick(CALMS, calm().kind)[1] + (calm().kind2 ? ' + ' + pick(CALMS, calm().kind2)[1].toLowerCase() : '') : 'Calming sounds';
}
$('stCalm').onclick = () => { document.querySelectorAll('#calm .dd').forEach(d => d.classList.remove('open')); open('calm'); renderCalm(); };
$('calmVol').oninput = e => { const v = +e.target.value; e.target.style.setProperty('--p', ((v - 5) / 95 * 100) + '%'); if (calmOn()) api.calmVolume(v / 100).catch(() => {}); };
$('calmVol').onchange = e => saveCalm({ calmVol: +e.target.value });
$('calmVol2').oninput = e => { const v = +e.target.value; e.target.style.setProperty('--p', ((v - 5) / 95 * 100) + '%'); if (calmOn() && calmPrefs().kind2) api.calmMix(calmPrefs().kind2, v / 100).catch(() => {}); };
$('calmVol2').onchange = e => saveCalm({ calmVol2: +e.target.value });

// ---------- nap ----------
function drawNap(){
  const c = $('napList'); c.innerHTML = '';
  NAPS.forEach(n => {
    const t = new Date(Date.now() + n * 60000), f = fmt(t.getHours(), t.getMinutes());
    const b = document.createElement('button');
    b.innerHTML = '<b>' + n + '</b><span>min · ' + f.t + (f.ap ? ' ' + f.ap : '') + '</span>';
    b.onclick = () => {
      close('nap');
      const base = { sound: set().napSound || 'orbit', snooze: 5, challenge: false, maxSnooze: 0, ringFor: 10 };
      change(api.nap(n, base), 'Nap alarm set for ' + f.t + (f.ap ? ' ' + f.ap : ''));
    };
    c.appendChild(b);
  });
  const nap = visible().find(a => a.nap && a.on);
  $('napNote').textContent = nap ? 'This replaces the nap you already set. It rings once, then it\'s gone.' : 'Rings once, then it\'s gone.';
}
$('napBtn').onclick = () => { drawNap(); open('nap'); };

// ---------- updates ----------
let latest = 0;
async function checkForUpdate(){
  if (!NATIVE || !APP_BUILD) return;
  try { const r = await fetch(REL + 'version.json?t=' + Date.now()); latest = +JSON.parse(await r.text()).build || 0; } catch(e){ return; }
  fillVersion();
}
function fillVersion(){
  $('appver').textContent = 'Dawn ' + (APP_BUILD ? 'build ' + APP_BUILD : 'preview') + (latest > APP_BUILD ? ' · build ' + latest + ' is out' : '');
  const b = $('updBtn'); b.hidden = !(NATIVE && latest > APP_BUILD);
  b.onclick = async () => {
    b.textContent = 'Downloading';
    const P = (C.Plugins && C.Plugins.DawnUpdate) || C.registerPlugin('DawnUpdate');
    try {
      P.addListener && P.addListener('progress', p => { if (p.pct >= 0) b.textContent = p.pct + '%'; });
      const r = await P.install({ url: REL + 'dawn.apk' });
      b.textContent = r && r.needsPermission ? 'Allow, then tap again' : 'Update';
    } catch(e){ toast((e && e.message) || 'Update failed'); b.textContent = 'Open in browser'; b.onclick = () => P.openInBrowser({ url: REL + 'dawn.apk' }); }
  };
}

// ---------- toast ----------
let tt;
function toast(msg, act, fn){
  if (!msg) return; const t = $('toast'), b = $('toastAct');
  $('toastMsg').textContent = msg;
  b.hidden = !act; b.textContent = act || ''; b.onclick = () => { t.classList.remove('show'); clearTimeout(tt); if (fn) fn(); };
  t.classList.toggle('act', !!act); t.classList.add('show');
  clearTimeout(tt); tt = setTimeout(() => t.classList.remove('show'), act ? 5000 : 2600);
}

// ---------- start ----------
if (NATIVE){
  const P = (C.Plugins && C.Plugins.Dawn) || C.registerPlugin('Dawn');
  try { P.addListener('changed', st => { S = st; render(); }); } catch(e){}
  setTimeout(checkForUpdate, 2500);
}
document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
refresh();
setInterval(tick, 500);
setInterval(renderNext, 30000);
// ---------- resize the clock right on the home screen: long-press it, then drag the corner ----------
// past full width the hours stack over the minutes, so the clock can keep growing (like the iPhone lock screen)
const STACK = 1.4, SMIN = 0.7, SMAX = 2.2;
let stkNow;   // a little give either side of the switch point, so a finger resting near it doesn't flip the layout back and forth
function stacked(){
  try {
    const v = look().size;
    if (stkNow === undefined) stkNow = v > STACK; else if (v > STACK + .03) stkNow = true; else if (v < STACK - .03) stkNow = false;
    return stkNow;
  } catch(e){ return false; }
}
let cEdit = false;
(function(){
  const clk = document.querySelector('.clock');
  clk.insertAdjacentHTML('beforeend', '<div class="cframe"><i class="hdl" id="cHdl"></i><div class="chint">Drag the corner to resize</div></div>');
  document.body.insertAdjacentHTML('beforeend', '<div class="ctop"><span>Clock</span><button id="cDone">Done</button></div>');
  window.clockEdit = on => {
    cEdit = on; document.body.classList.toggle('cedit', on);
    if (on){ try { navigator.vibrate && navigator.vibrate(12); } catch(_){} }
    else setLook('size', look().size);
  };
  let t = null, x0 = 0, y0 = 0;
  clk.addEventListener('pointerdown', e => {
    if (cEdit || document.body.classList.contains('cover')) return;
    x0 = e.clientX; y0 = e.clientY; clearTimeout(t); clk.classList.add('pressing');
    t = setTimeout(() => { t = null; clk.classList.remove('pressing'); clockEdit(true); }, 480);
  });
  const stop = () => { clearTimeout(t); t = null; clk.classList.remove('pressing'); };
  clk.addEventListener('pointermove', e => { if (t && Math.hypot(e.clientX - x0, e.clientY - y0) > 10) stop(); });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => clk.addEventListener(n, stop));
  clk.addEventListener('contextmenu', e => e.preventDefault());
  // the corner handle: down and to the right grows it, up and to the left shrinks it
  // the size eases toward the finger every frame, so it grows and shrinks smoothly instead of in steps
  const h = $('cHdl'); let s0 = 1, hx = 0, hy = 0, drag = false, cur = 1, goal = 1, raf = 0;
  const step = () => {
    const d = goal - cur;
    if (Math.abs(d) < .002){ cur = goal; raf = 0; } else { cur += d * .22; raf = requestAnimationFrame(step); }
    const was = look().size > STACK;
    setLook('size', Math.round(cur * 1000) / 1000, true);
    if (was !== cur > STACK) try { navigator.vibrate && navigator.vibrate(8); } catch(_){}
    if (!raf && !drag) setLook('size', Math.round(cur * 100) / 100);
  };
  h.addEventListener('pointerdown', e => { if (!cEdit) return; e.preventDefault(); e.stopPropagation(); drag = true; h.setPointerCapture(e.pointerId); hx = e.clientX; hy = e.clientY; s0 = cur = goal = look().size; clk.classList.add('sizing'); });
  h.addEventListener('pointermove', e => {
    if (!drag) return;
    goal = Math.max(SMIN, Math.min(SMAX, s0 + ((e.clientX - hx) + (e.clientY - hy)) / 260));
    if (!raf) raf = requestAnimationFrame(step);
  });
  const up = () => { if (!drag) return; drag = false; clk.classList.remove('sizing'); if (!raf) setLook('size', Math.round(cur * 100) / 100); };
  h.addEventListener('pointerup', up); h.addEventListener('pointercancel', up);
  $('cDone').onclick = () => clockEdit(false);
  // a tap anywhere outside the clock also finishes
  document.addEventListener('pointerdown', e => { if (cEdit && !e.target.closest('.clock, .ctop')){ e.preventDefault(); e.stopPropagation(); clockEdit(false); } }, true);
})();
tick();
})();
