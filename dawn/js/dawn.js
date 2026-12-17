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
  ['glass', 'Glass', 'Bright chime'],
  ['orbit', 'Orbit', 'Slow, warm swell'],
  ['rise', 'Rise', 'Climbing notes'],
  ['pulse', 'Pulse', 'Soft double tap'],
  ['beacon', 'Beacon', 'Loud classic beep'],
  ['phone', 'Phone', "Your phone's alarm tone"],
];
const SNOOZES = [5, 9, 10, 15];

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
} : {
  async getState(){ return mock.state(mock.load()); },
  async saveAlarm(a){ const s = mock.load(); a = Object.assign({}, a, { snoozeUntil: 0, lastFired: 0, skip: 0 }); const i = s.alarms.findIndex(x => x.id === a.id); if (i >= 0) s.alarms[i] = a; else s.alarms.push(a); mock.save(s); return mock.state(s); },
  async setOn(id, on){ const s = mock.load(); const a = s.alarms.find(x => x.id === id); if (a){ a.on = on; a.snoozeUntil = 0; a.skip = 0; } mock.save(s); return mock.state(s); },
  async skipNext(id){ const s = mock.load(); const a = s.alarms.find(x => x.id === id); if (a){ a.skip = a.skip > Date.now() ? 0 : nextFire(a, Date.now()); } mock.save(s); return mock.state(s); },
  async deleteAlarm(id){ const s = mock.load(); s.alarms = s.alarms.filter(x => x.id !== id); mock.save(s); return mock.state(s); },
  async setSettings(x){ const s = mock.load(); s.settings = Object.assign(s.settings || {}, x); mock.save(s); return mock.state(s); },
  async test(){ toast('Test alarms ring in the Android app'); return mock.state(mock.load()); },
  async preview(sound){ try { if (audio) audio.pause(); if (sound === 'phone') sound = 'glass'; audio = new Audio('sounds/' + sound + '.wav'); audio.loop = true; audio.play(); setTimeout(() => audio && audio.pause(), 6000); } catch(e){} },
  async stopPreview(){ if (audio) audio.pause(); },
  async allow(){},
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
function tick(){
  const d = new Date(), f = fmt(d.getHours(), d.getMinutes());
  $('time').innerHTML = f.t + (set().sec ? '<span class="s">' + pad(d.getSeconds()) + '</span>' : '') + (f.ap ? '<span class="ap">' + f.ap + '</span>' : '');
  $('date').textContent = d.toLocaleDateString(undefined, { weekday: 'long', month: 'long', day: 'numeric' });
  if (d.getSeconds() === 0) renderNext();
}

function renderNext(){
  const el = $('next'), now = Date.now();
  let best = 0;
  visible().forEach(a => { const t = nextFire(a, now); if (t && (!best || t < best)) best = t; });
  el.classList.toggle('paused', !!set().paused);
  if (set().paused){ el.hidden = false; el.innerHTML = '<span class="dot"></span>Alarms paused. Tap to turn them back on'; el.onclick = () => change(api.setSettings({ paused: false }), 'Alarms are back on'); return; }
  if (!best){ el.hidden = true; return; }
  el.hidden = false;
  const f = fmt(new Date(best).getHours(), new Date(best).getMinutes());
  el.innerHTML = '<span class="dot"></span>' + dayWord(best) + ' ' + f.t + (f.ap ? ' ' + f.ap : '') + ' · in ' + untilText(best - now);
  el.onclick = null;
}

function render(){
  const list = $('list'); list.innerHTML = '';
  const all = visible().sort((a, b) => (a.h * 60 + a.m) - (b.h * 60 + b.m));
  $('count').textContent = all.length ? all.filter(a => a.on).length + ' on' : '';
  if (!all.length) list.innerHTML = '<div class="empty">No alarms yet. Tap + to set one.</div>';
  const now = Date.now();
  all.forEach(a => {
    const f = fmt(a.h, a.m);
    const el = document.createElement('div');
    el.className = 'alarm glass' + (a.on && !set().paused ? '' : ' off');
    let extra = '';
    if (a.on && a.snoozeUntil > now){ const s = new Date(a.snoozeUntil), sf = fmt(s.getHours(), s.getMinutes()); extra = ' · <i>Snoozed to ' + sf.t + (sf.ap ? ' ' + sf.ap : '') + '</i>'; }
    const nf = nextFire(a, now);
    const canSkip = a.on && a.days && a.days.length && !(a.snoozeUntil > now);
    const skipping = a.skip && a.skip > now;
    el.innerHTML = '<div class="main"><div class="t">' + f.t + '<small>' + f.ap + '</small></div><div class="meta"></div>' +
      (canSkip ? '<button class="skip' + (skipping ? ' on' : '') + '"></button>' : '') + '</div><label class="sw"><input type="checkbox"' + (a.on ? ' checked' : '') + '><i></i></label>';
    const meta = el.querySelector('.meta');
    meta.innerHTML = '';
    meta.append(document.createTextNode((a.label || 'Alarm') + ' · ' + repeatText(a.days)));
    if (extra) meta.insertAdjacentHTML('beforeend', extra);
    if (canSkip){
      const b = el.querySelector('.skip');
      b.textContent = skipping ? 'Skipping ' + DAYN[new Date(a.skip).getDay()] + ' · undo' : 'Skip ' + (nf ? dayWord(nf).replace('Today', 'today').replace('Tomorrow', 'tomorrow') : 'next');
      b.onclick = e => { e.stopPropagation(); change(api.skipNext(a.id), skipping ? 'Back on for ' + DAYN[new Date(a.skip).getDay()] : 'Skipping just that one'); };
    }
    el.querySelector('.main').onclick = () => openEditor(a.id);
    el.querySelector('input').onchange = e => {
      const on = e.target.checked;
      change(api.setOn(a.id, on), on ? setToast({ ...a, on: true, snoozeUntil: 0, skip: 0, lastFired: 0 }) : 'Alarm off');
    };
    list.appendChild(el);
  });
  renderNext();
  renderSetup();
}

function setToast(a){
  if (set().paused) return 'Saved. Alarms are paused';
  const t = nextFire(a, Date.now());
  return t ? 'Rings in ' + untilText(t - Date.now()) : 'Saved';
}

async function refresh(){ try { S = await api.getState(); } catch(e){} render(); tick(); }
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
function renderSetup(){
  const el = $('setup');
  if (!NATIVE){ el.hidden = true; $('foot').textContent = 'This is a preview. Alarms ring from the Android app.'; return; }
  const rows = permRows(false);
  el.hidden = !rows;
  if (rows) el.innerHTML = '<h3>So your alarms always ring</h3><p>Android needs a few things allowed. Each opens the right setting.</p>' + rows;
  el.querySelectorAll('[data-allow]').forEach(b => b.onclick = () => api.allow(b.dataset.allow));
  $('stPerms').innerHTML = permRows(true);
  $('stPerms').querySelectorAll('[data-allow]').forEach(b => b.onclick = () => api.allow(b.dataset.allow));
}

// ---------- editor ----------
let ed = null;
const uid = () => Math.random().toString(36).slice(2, 10);
const ITEM = 56;

function buildWheel(el, items, value, onPick){
  el.innerHTML = '<div class="pad"></div>' + items.map(i => '<div>' + i[1] + '</div>').join('') + '<div class="pad"></div>';
  const kids = [...el.children].slice(1, -1);
  const idx = Math.max(0, items.findIndex(i => i[0] === value));
  const mark = () => {
    const i = Math.min(items.length - 1, Math.max(0, Math.round(el.scrollTop / ITEM)));
    kids.forEach((k, j) => k.classList.toggle('sel', j === i));
    return i;
  };
  requestAnimationFrame(() => { el.scrollTop = idx * ITEM; mark(); });
  let t;
  el.onscroll = () => { mark(); clearTimeout(t); t = setTimeout(() => { const i = mark(); onPick(items[i][0]); }, 90); };
  kids.forEach((k, j) => k.onclick = () => el.scrollTo({ top: j * ITEM, behavior: 'smooth' }));
}
function drawWheels(){
  const h24 = s24();
  const hours = h24 ? [...Array(24)].map((_, i) => [i, pad(i)]) : [...Array(12)].map((_, i) => [i + 1, String(i + 1)]);
  const hv = h24 ? ed.h : (ed.h % 12 || 12);
  buildWheel($('wH'), hours, hv, v => { ed.h = h24 ? v : (v % 12) + (ed.h >= 12 ? 12 : 0); inWhen(); });
  buildWheel($('wM'), [...Array(60)].map((_, i) => [i, pad(i)]), ed.m, v => { ed.m = v; inWhen(); });
  $('wA').style.display = h24 ? 'none' : '';
  if (!h24) buildWheel($('wA'), [['AM', 'AM'], ['PM', 'PM']], ed.h >= 12 ? 'PM' : 'AM', v => { const pm = v === 'PM'; if (pm && ed.h < 12) ed.h += 12; if (!pm && ed.h >= 12) ed.h -= 12; inWhen(); });
  inWhen();
}
function inWhen(){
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
  const k = [...ed.days].sort().join('');
  $('edQuick').querySelectorAll('button').forEach(b => b.classList.toggle('on', b.dataset.q === k));
}
let playing = null;
function drawSounds(){
  const c = $('edSounds'); c.innerHTML = '';
  SOUNDS.forEach(([k, name, sub]) => {
    const b = document.createElement('button');
    b.className = (ed.sound === k ? 'on' : '') + (playing === k ? ' playing' : '');
    b.innerHTML = '<b>' + name + '</b><span>' + sub + '</span>';
    b.onclick = () => {
      ed.sound = k;
      if (playing === k){ playing = null; api.stopPreview(); }
      else { playing = k; api.preview(k).catch(() => {}); clearTimeout(drawSounds.t); drawSounds.t = setTimeout(() => { playing = null; drawSounds(); }, 6000); }
      drawSounds();
    };
    c.appendChild(b);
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
function openEditor(id){
  const src = id ? visible().find(a => a.id === id) : null;
  ed = src ? JSON.parse(JSON.stringify(src)) : { id: uid(), h: 7, m: 0, label: '', days: [1,2,3,4,5], sound: 'glass', snooze: 9, fade: true, vibrate: true, challenge: false, on: true };
  if (!ed.days) ed.days = [];
  $('edTitle').textContent = src ? 'Edit alarm' : 'New alarm';
  $('edDel').style.display = src ? '' : 'none';
  $('edLabel').value = ed.label || '';
  $('edFade').checked = ed.fade !== false; $('edVib').checked = ed.vibrate !== false; $('edChal').checked = !!ed.challenge;
  drawDays(); drawSounds(); drawSnooze();
  open('ed');
  drawWheels();
}
function readEditor(){
  ed.label = $('edLabel').value.trim();
  ed.fade = $('edFade').checked; ed.vibrate = $('edVib').checked; ed.challenge = $('edChal').checked;
  return ed;
}
$('edQuick').querySelectorAll('button').forEach(b => b.onclick = () => { ed.days = b.dataset.q ? b.dataset.q.split('').map(Number) : []; drawDays(); inWhen(); });
$('edSave').onclick = () => {
  const a = { ...readEditor(), on: true };
  stopPlaying(); close('ed');
  change(api.saveAlarm(a), setToast({ ...a, snoozeUntil: 0, lastFired: 0, skip: 0 }));
};
$('edCancel').onclick = () => { stopPlaying(); close('ed'); };
$('edDel').onclick = () => { stopPlaying(); close('ed'); change(api.deleteAlarm(ed.id), 'Alarm deleted'); };
$('edTest').onclick = () => { stopPlaying(); const a = readEditor(); change(api.test({ ...a }), NATIVE ? 'Test rings in 10 seconds. Lock the phone to see it' : ''); };
function stopPlaying(){ if (playing){ playing = null; api.stopPreview(); } }

// ---------- settings ----------
$('setBtn').onclick = () => {
  $('stPause').checked = !!set().paused; $('st24').checked = s24(); $('stSec').checked = !!set().sec;
  renderSetup(); fillVersion(); open('st');
};
$('stClose').onclick = () => close('st');
$('stPause').onchange = e => change(api.setSettings({ paused: e.target.checked }), e.target.checked ? 'All alarms paused' : 'Alarms are back on');
$('st24').onchange = e => change(api.setSettings({ s24: e.target.checked }));
$('stSec').onchange = e => change(api.setSettings({ sec: e.target.checked }));
$('stTest').onclick = () => { close('st'); change(api.test({ label: 'Test alarm', sound: 'glass', fade: false, vibrate: true, snooze: 9 }), NATIVE ? 'Test rings in 10 seconds. Lock the phone to see it' : ''); };

// ---------- sheets ----------
function open(id){ $(id).classList.add('open'); }
function close(id){ $(id).classList.remove('open'); }
['ed', 'st'].forEach(id => $(id).addEventListener('click', e => { if (e.target === $(id)){ stopPlaying(); close(id); } }));
$('addBtn').onclick = () => openEditor();
window.rcBack = () => {   // Android's back: close an open sheet first
  for (const id of ['ed', 'st']) if ($(id).classList.contains('open')){ stopPlaying(); close(id); return true; }
  return false;
};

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
function toast(msg){ if (!msg) return; const t = $('toast'); t.textContent = msg; t.classList.add('show'); clearTimeout(tt); tt = setTimeout(() => t.classList.remove('show'), 2600); }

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
})();
