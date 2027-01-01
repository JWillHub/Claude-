// Beam: one remote for the Roku TV and the VIZIO TV, over the home Wi-Fi.
// On the phone the TvNet plugin does the talking (Roku on port 8060, VIZIO on 7345 with its own certificate).
// In a browser it runs as a preview with two pretend TVs, so the screens can be looked at.
(() => {
'use strict';
const $ = id => document.getElementById(id);
const C = window.Capacitor;
const NATIVE = !!(C && C.isNativePlatform && C.isNativePlatform());
const APP_BUILD = parseInt('__BUILDNUM__', 10) || 0;
const REL = 'https://github.com/JWillHub/Claude-/releases/download/beam-latest/';
const LUMEN_CAST = 'D7E9FAAB';           // Lumen's TV screen (Cast receiver)
const LUMEN_PKG = 'io.github.jwillhub.lumen';
const plug = name => NATIVE ? ((C.Plugins && C.Plugins[name]) || C.registerPlugin(name)) : null;
const Net = plug('TvNet');

// ---------- saved state ----------
const K = 'beam.';
const load = (k, d) => { try { const v = JSON.parse(localStorage.getItem(K + k)); return v == null ? d : v; } catch(e){ return d; } };
const save = (k, v) => { try { localStorage.setItem(K + k, JSON.stringify(v)); } catch(e){} };
let TVS = load('tvs', []);
let CUR = load('cur', null);
let OPT = Object.assign({ vol: true, hap: true, pad: false }, load('opt', {}));
let QUICK = load('quick', {});            // quick buttons, per TV: [{ type: 'app' | 'input', id, ns, name }]
const QUICK_MAX = 6;
let DEVID = load('devid', null);
if (!DEVID) { DEVID = 'beam-' + Math.random().toString(36).slice(2, 10); save('devid', DEVID); }
const cur = () => TVS.find(t => t.id === CUR) || null;
const saveTvs = () => { save('tvs', TVS); save('cur', CUR); syncWidget(); };
// The home screen widgets read the saved TVs, and each TV's favorites with their logos, from the phone side
function syncWidget(){
  if (!Net || !Net.syncWidget) return;
  const favOf = t => quickOf(t).slice(0, 4).map(q => ({ type: q.type, id: q.id, ns: q.ns == null ? null : q.ns, name: q.name,
    logo: q.type === 'app' ? bundledLogo(q.name) : '' }));
  const tvs = TVS.map(t => ({ id: t.id, kind: t.kind, ip: t.ip, port: t.port || 0, name: t.name, token: t.token || '', fav: favOf(t) }));
  Net.syncWidget({ data: JSON.stringify({ tvs, cur: CUR, hap: !!OPT.hap }) }).catch(() => {});
}

// ---------- talking to the TVs ----------
async function req(url, opt = {}){
  if (!NATIVE) return demoReq(url, opt);
  return Net.request(Object.assign({ url, method: 'GET', timeout: 3500 }, opt));
}
const gi = (o, k) => { if (!o || typeof o !== 'object') return undefined; if (k in o) return o[k]; const f = Object.keys(o).find(x => x.toLowerCase() === k.toLowerCase()); return f ? o[f] : undefined; };
const xmlTag = (x, t) => { const m = new RegExp('<' + t + '>([^<]*)</' + t + '>', 'i').exec(x || ''); return m ? m[1].replace(/&amp;/g, '&').replace(/&apos;/g, "'") : ''; };

const ROKU_KEYS = { up:'Up', down:'Down', left:'Left', right:'Right', ok:'Select', back:'Back', home:'Home', options:'Info',
  play:'Play', rew:'Rev', fwd:'Fwd', volup:'VolumeUp', voldown:'VolumeDown', mute:'VolumeMute',
  replay:'InstantReplay', skipfwd:'Right', poweron:'PowerOn', poweroff:'PowerOff' };
const VIZIO_KEYS = { up:[3,8], down:[3,0], left:[3,1], right:[3,7], ok:[3,2], back:[4,0], home:[4,15], options:[4,8],
  play:[2,3], pause:[2,2], rew:[2,1], fwd:[2,0], volup:[5,1], voldown:[5,0], mute:[5,4], power:[11,2], input:[7,1],
  replay:[2,1], skipfwd:[2,0], poweron:[11,1], poweroff:[11,0] };
// The VIZIO's own app list (from its SmartCast app catalog). Logos come from the same apps on the phone, when installed.
const VIZIO_APPS = [
  ['Netflix', 3, '1'], ['YouTube', 5, '1'], ['Prime Video', 2, '4'], ['Disney+', 2, '75'], ['Hulu', 2, '3'],
  ['Max', 2, '128'], ['Peacock', 2, '88'], ['Paramount+', 2, '37'], ['Plex', 2, '9'], ['Tubi', 2, '61'],
  ['YouTube TV', 5, '3'], ['Apple TV', 3, '4'],
];
// the phone apps whose icons stand in as logos (first one installed wins)
const PHONE_PKGS = {
  'Netflix': ['com.netflix.mediaclient'], 'YouTube': ['com.google.android.youtube'], 'Prime Video': ['com.amazon.avod.thirdpartyclient'],
  'Disney+': ['com.disney.disneyplus'], 'Hulu': ['com.hulu.plus'], 'Max': ['com.wbd.stream', 'com.hbo.hbonow'],
  'Peacock': ['com.peacocktv.peacockandroid'], 'Paramount+': ['com.cbs.app'], 'Plex': ['com.plexapp.android'], 'Tubi': ['com.tubitv'],
  'YouTube TV': ['com.google.android.apps.youtube.unplugged'], 'Apple TV': ['com.apple.atve.android.appletv'],
};

const roku = {
  base: t => 'http://' + t.ip + ':8060',
  async key(t, k){
    const name = k === 'power' ? (t._power === 'off' ? 'PowerOn' : 'PowerOff') : ROKU_KEYS[k];
    if (!name) return;
    const pw = k === 'power' || k === 'poweron' || k === 'poweroff';
    const r = await req(this.base(t) + '/keypress/' + name, { method: 'POST' });
    if (r.status === 403) throw new Error('roku-locked');
    if (pw && r.status >= 400) await req(this.base(t) + '/keypress/Power', { method: 'POST' });
    if (pw) t._power = name === 'PowerOn' ? 'on' : 'off';
  },
  char(t, ch){ return req(this.base(t) + '/keypress/Lit_' + encodeURIComponent(ch), { method: 'POST' }); },
  // Roku's own search, with the words already filled in
  async search(t, words){
    const r = await req(this.base(t) + '/search/browse?keyword=' + encodeURIComponent(words), { method: 'POST' });
    if (r.status >= 400){ for (const ch of words) await this.char(t, ch); }
  },
  press(t, name){ return req(this.base(t) + '/keypress/' + name, { method: 'POST' }); },
  async state(t){
    const r = await req(this.base(t) + '/query/device-info', { timeout: 2500 });
    if (r.status !== 200) throw new Error('no answer');
    const pm = xmlTag(r.body, 'power-mode');
    t._power = pm === 'PowerOn' ? 'on' : 'off';
    return t._power === 'on' ? 'On' : 'Standby';
  },
  async apps(t){
    const r = await req(this.base(t) + '/query/apps');
    const out = []; const re = /<app id="([^"]+)"[^>]*?type="([^"]*)"[^>]*>([^<]*)<\/app>/g; let m;
    while ((m = re.exec(r.body || ''))) out.push({ id: m[1], type: m[2], name: m[3].replace(/&amp;/g, '&').replace(/&apos;/g, "'") });
    return out;
  },
  async active(t){
    try { const r = await req(this.base(t) + '/query/active-app'); const m = /<app id="([^"]+)"/.exec(r.body || ''); return m ? m[1] : ''; } catch(e){ return ''; }
  },
  launch(t, id){ return req(this.base(t) + '/launch/' + encodeURIComponent(id), { method: 'POST' }); },
};

const vizio = {
  base: t => 'https://' + t.ip + ':' + (t.port || 7345),
  async call(t, path, method = 'GET', body){
    const headers = { 'Content-Type': 'application/json' };
    if (t.token) headers.AUTH = t.token;
    const r = await req(this.base(t) + path, { method, headers, body: body ? JSON.stringify(body) : undefined });
    let j = {}; try { j = JSON.parse(r.body || '{}'); } catch(e){}
    const res = String(gi(gi(j, 'STATUS'), 'RESULT') || '').toUpperCase();
    if (res && res !== 'SUCCESS') { const e = new Error(res); e.code = res; throw e; }
    if (r.status >= 400) { const e = new Error('HTTP ' + r.status); e.code = r.status === 401 || r.status === 403 ? 'REQUIRES_PAIRING' : 'HTTP'; throw e; }
    return j;
  },
  playing: true,
  async key(t, k){
    if (k === 'play') { k = this.playing ? 'pause' : 'play'; this.playing = !this.playing; }
    const c = VIZIO_KEYS[k]; if (!c) return;
    try { await this.call(t, '/key_command/', 'PUT', { KEYLIST: [{ CODESET: c[0], CODE: c[1], ACTION: 'KEYPRESS' }] }); }
    catch(e){ if (/AUTH|PAIR|DENIED|BLOCK/.test(e.code || '')) throw new Error('vizio-unpaired'); throw e; }
    if (k === 'poweron') t._power = 'on'; if (k === 'poweroff') t._power = 'off';
  },
  // Typing: each letter is sent as its ASCII code (code set 0), one at a time, into whatever box is open on the TV
  async type(t, words){
    for (const ch of words){
      const code = ch.charCodeAt(0); if (code < 32 || code > 126) continue;
      await this.call(t, '/key_command/', 'PUT', { KEYLIST: [{ CODESET: 0, CODE: code, ACTION: 'KEYPRESS' }] });
    }
  },
  async state(t){
    const j = await this.call(t, '/state/device/power_mode');
    const it = (gi(j, 'ITEMS') || [])[0];
    const on = !!(it && +gi(it, 'VALUE'));
    t._power = on ? 'on' : 'off';
    return on ? 'On' : 'Standby';
  },
  async inputs(t){
    const j = await this.call(t, '/menu_native/dynamic/tv_settings/devices/name_input');
    return (gi(j, 'ITEMS') || []).filter(i => String(gi(i, 'CNAME')).toLowerCase() !== 'current_input').map(i => {
      const v = gi(i, 'VALUE'); const label = (v && typeof v === 'object') ? gi(v, 'NAME') : v;
      return { name: gi(i, 'NAME'), label: label || gi(i, 'NAME') };
    });
  },
  async currentInput(t){
    const j = await this.call(t, '/menu_native/dynamic/tv_settings/devices/current_input');
    const it = (gi(j, 'ITEMS') || [])[0] || {};
    return { name: gi(it, 'VALUE'), hash: gi(it, 'HASHVAL') };
  },
  async setInput(t, name){
    const c = await this.currentInput(t);
    return this.call(t, '/menu_native/dynamic/tv_settings/devices/current_input', 'PUT', { REQUEST: 'MODIFY', VALUE: name, HASHVAL: c.hash });
  },
  launch(t, ns, id, msg){ return this.call(t, '/app/launch', 'PUT', { VALUE: { MESSAGE: msg == null ? null : msg, NAME_SPACE: ns, APP_ID: id } }); },
  async pairStart(t){
    const j = await this.call(t, '/pairing/start', 'PUT', { DEVICE_ID: DEVID, DEVICE_NAME: 'Beam' });
    const it = gi(j, 'ITEM') || {};
    return { token: gi(it, 'PAIRING_REQ_TOKEN'), type: gi(it, 'CHALLENGE_TYPE') || 1 };
  },
  async pairFinish(t, p, pin){
    const j = await this.call(t, '/pairing/pair', 'PUT', { DEVICE_ID: DEVID, CHALLENGE_TYPE: +p.type || 1, RESPONSE_VALUE: String(pin), PAIRING_REQ_TOKEN: +p.token });
    return gi(gi(j, 'ITEM') || {}, 'AUTH_TOKEN');
  },
  pairCancel(t){ return this.call(t, '/pairing/cancel', 'PUT', { DEVICE_ID: DEVID, DEVICE_NAME: 'Beam' }).catch(() => {}); },
};
const drv = t => t.kind === 'roku' ? roku : vizio;

// One press at a time per TV, in order; held buttons don't pile up
let queue = Promise.resolve(), waiting = 0;
function send(fn, repeat){
  if (repeat && waiting > 2) return;
  waiting++;
  queue = queue.then(fn).catch(onFail).finally(() => { waiting--; });
}
let failShown = 0;
function onFail(e){
  const t = cur(); if (!t) return;
  const m = (e && e.message) || '';
  if (Date.now() - failShown < 2500) return; failShown = Date.now();
  if (m === 'roku-locked') toast('The Roku is blocking phone control', 'How to fix', () => open('set'));
  else if (m === 'vizio-unpaired') { toast('The VIZIO needs pairing', 'Pair', () => startPair(t)); }
  else { setStatus('away', 'Can\'t reach ' + t.name); toast('Can\'t reach ' + t.name + '. Is it on the same Wi-Fi?'); }
}

// ---------- haptics ----------
const tick = strong => { if (!OPT.hap) return; if (Net) Net.haptic({ strong: !!strong }).catch(() => {}); else if (navigator.vibrate) navigator.vibrate(strong ? 18 : 6); };

// ---------- buttons: press on touch, repeat while held ----------
function bindPress(el, fire, rep){
  let t1 = 0, t2 = 0, down = false;
  const stop = () => { if (!down) return; down = false; el.classList.remove('pressed'); clearTimeout(t1); clearInterval(t2); };
  el.addEventListener('pointerdown', e => {
    e.preventDefault(); down = true; el.classList.add('pressed'); tick(); fire(false);
    if (rep) t1 = setTimeout(() => { t2 = setInterval(() => { if (down) fire(true); }, 140); }, 420);
  });
  ['pointerup', 'pointerleave', 'pointercancel'].forEach(ev => el.addEventListener(ev, stop));
  el.addEventListener('contextmenu', e => e.preventDefault());
}
function pressKey(k, rep){
  const t = cur(); if (!t) { open('tvs'); return false; }
  if (t.kind === 'vizio' && !t.token) { startPair(t); return false; }
  send(() => drv(t).key(t, k), rep);
  if (/^power/.test(k)) setTimeout(refreshState, 2500);
  return true;
}
const esc = x => String(x == null ? '' : x).replace(/&/g, '&amp;').replace(/</g, '&lt;');

// ---------- power: tap turns the TV on; while it's on, hold for about a second to turn it off ----------
(function(){
  const b = $('pwrBtn'), hint = $('pwrHint');
  let hold = 0, done = false, down = false, ht = 0;
  const showHint = () => { hint.classList.add('show'); clearTimeout(ht); ht = setTimeout(() => hint.classList.remove('show'), 1700); };
  b.addEventListener('pointerdown', e => {
    e.preventDefault(); down = true; done = false; tick();
    const t = cur(); if (!t){ down = false; open('tvs'); return; }
    if (POWER === 'on'){
      b.classList.add('holding');
      hold = setTimeout(() => {
        done = true; b.classList.remove('holding'); tick(true);
        if (pressKey('poweroff')) setStatus('off', t.name);
      }, 900);
    } else b.classList.add('pressed');
  });
  const up = cancel => {
    if (!down) return; down = false; clearTimeout(hold); b.classList.remove('holding', 'pressed');
    if (done || cancel) return;
    if (POWER === 'on'){ showHint(); return; }
    if (pressKey(POWER === 'away' ? 'power' : 'poweron')) toast('Turning on ' + cur().name);
  };
  b.addEventListener('pointerup', () => up(false));
  b.addEventListener('pointerleave', () => up(true));
  b.addEventListener('pointercancel', () => up(true));
  b.addEventListener('contextmenu', e => e.preventDefault());
})();

// ---------- voice search: the phone listens, the TV gets the words ----------
$('micBtn').onclick = async () => {
  tick();
  const t = cur(); if (!t){ open('tvs'); return; }
  if (t.kind === 'vizio' && !t.token){ startPair(t); return; }
  if (t.kind === 'vizio' && !OPT.micTip){ OPT.micTip = true; save('opt', OPT); toast('On ' + t.name + ', open an app\'s search box first, then tap the mic'); return; }
  let words = '';
  if (NATIVE){
    try { const r = await Net.listen({ prompt: t.kind === 'roku' ? 'Say a show, movie or app' : 'Say what to type on the TV' }); words = ((r && r.text) || '').trim(); }
    catch(e){ toast('This phone has no speech to text'); return; }
  } else words = 'the office';
  if (!words) return;
  if (t.kind === 'roku'){ toast('Searching for \u201c' + words + '\u201d'); send(() => roku.search(t, words)); }
  else { toast('Typing \u201c' + words + '\u201d on ' + t.name); send(() => vizio.type(t, words)); }
};
document.querySelectorAll('.key[data-k]').forEach(el => {
  bindPress(el, rep => pressKey(el.dataset.k, rep), el.dataset.rep === '1');
});

// ---------- swipe pad ----------
// Each swipe moves one step; a longer drag moves more steps; keeping the finger down after a swipe keeps going. A tap is OK.
const pad = $('pad'), padDot = $('padDot'), padGlow = $('padGlow');
const STEP = 44;
let P = null;
function padFire(k, rep){
  if (!pressKey(k, rep)){ padStopRepeat(); P = null; pad.classList.remove('touch'); return; }
  tick();
  padGlow.dataset.dir = k;
  padGlow.classList.remove('on'); void padGlow.offsetWidth; padGlow.classList.add('on');
}
function padStopRepeat(){ if (!P) return; clearTimeout(P.hold); clearInterval(P.rep); P.hold = 0; P.rep = 0; }
function padDotAt(x, y){ const r = pad.getBoundingClientRect(); padDot.style.transform = 'translate(' + (x - r.left) + 'px,' + (y - r.top) + 'px)'; }
pad.addEventListener('pointerdown', e => {
  e.preventDefault();
  try { pad.setPointerCapture(e.pointerId); } catch(x){}
  P = { sx: e.clientX, sy: e.clientY, ax: e.clientX, ay: e.clientY, moved: false, dir: null, hold: 0, rep: 0 };
  pad.classList.add('touch'); padDotAt(e.clientX, e.clientY);
});
pad.addEventListener('pointermove', e => {
  if (!P) return;
  padDotAt(e.clientX, e.clientY);
  if (Math.hypot(e.clientX - P.sx, e.clientY - P.sy) > 12) P.moved = true;
  const dx = e.clientX - P.ax, dy = e.clientY - P.ay;
  if (Math.max(Math.abs(dx), Math.abs(dy)) < STEP) return;
  const dir = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 'right' : 'left') : (dy > 0 ? 'down' : 'up');
  P.ax = e.clientX; P.ay = e.clientY; P.dir = dir;
  padStopRepeat();
  padFire(dir, false);
  // finger stays put after the swipe: keep going that way
  P.hold = setTimeout(() => { if (P) P.rep = setInterval(() => padFire(dir, true), 160); }, 480);
});
function padEnd(cancelled){
  if (!P) return;
  padStopRepeat();
  if (!cancelled && !P.moved) padFire('ok', false);
  P = null; pad.classList.remove('touch');
}
pad.addEventListener('pointerup', () => padEnd(false));
pad.addEventListener('pointercancel', () => padEnd(true));
pad.addEventListener('contextmenu', e => e.preventDefault());
function drawPad(){
  $('dpad').hidden = !!OPT.pad; pad.hidden = !OPT.pad;
}

// ---------- quick buttons: the apps used most on each TV ----------
const quickOf = t => (t && QUICK[t.id]) || [];
const quickKey = q => q.type + ':' + (q.ns == null ? '' : q.ns + ':') + q.id;
const isQuick = (t, q) => quickOf(t).some(x => quickKey(x) === quickKey(q));
function toggleQuick(t, q){
  let L = quickOf(t).slice();
  if (isQuick(t, q)) L = L.filter(x => quickKey(x) !== quickKey(q));
  else { if (L.length >= QUICK_MAX){ toast('Quick buttons are full. Tap one to remove it first'); return false; } L.push(q); }
  QUICK[t.id] = L; save('quick', QUICK); drawQuick(); syncWidget(); if ($('set').classList.contains('open')) drawFavs(); return true;
}
function launchQuick(t, q){
  if (t.kind === 'roku'){ send(() => roku.launch(t, q.id)); }
  else {
    if (!t.token){ startPair(t); return; }
    if (q.type === 'input') send(() => vizio.setInput(t, q.id));
    else send(() => vizio.launch(t, q.ns, q.id));
  }
  toast((q.type === 'input' ? 'Switching to ' : 'Opening ') + q.name);
}
function drawQuick(){
  const box = $('quick'); [...box.children].forEach(c => { if (!c.classList.contains('minus')) c.remove(); });
  const t = cur(); if (!t) return;
  const L = quickOf(t);
  if (!L.length){
    const a = document.createElement('button'); a.className = 'qempty'; a.textContent = 'Add favorite apps in Settings';
    a.onclick = () => { tick(); open('set'); };
    box.appendChild(a); return;
  }
  L.forEach(q => {
    const b = document.createElement('button'); b.className = 'qchip glass'; b.setAttribute('aria-label', q.name);
    b.textContent = q.name;
    logoFor(t, q, b);
    b.onclick = () => { tick(); launchQuick(t, q); };
    box.appendChild(b);
  });
}

// ---------- status: the power button glows red while the TV is on ----------
let POWER = '';  // 'on', 'off' or 'away'
function setStatus(kind, text){
  POWER = kind === 'on' ? 'on' : (kind === 'away' ? 'away' : 'off');
  const b = $('pwrBtn'); b.classList.toggle('on', POWER === 'on'); b.classList.toggle('away', POWER === 'away');
  b.setAttribute('aria-label', (text || 'TV') + (POWER === 'on' ? '. Hold to turn off' : '. Tap to turn on'));
}
let stateBusy = false;
async function refreshState(){
  const t = cur(); if (!t || stateBusy || document.hidden) return;
  if (t.kind === 'vizio' && !t.token) { setStatus('away', t.name + ' · not paired yet'); return; }
  stateBusy = true;
  try {
    const st = await drv(t).state(t);
    setStatus(st === 'On' ? 'on' : '', t.name + ' · ' + st);
  } catch(e){
    if (e && /AUTH|PAIR|DENIED/.test(e.code || '')) setStatus('away', t.name + ' · needs pairing again');
    else setStatus('away', t.name + (t.kind === 'vizio' ? ' · off or not answering' : ' · not answering'));
  } finally { stateBusy = false; }
}

// ---------- drawing ----------
function brand(t){ return t.kind === 'roku' ? 'Roku' : 'VIZIO'; }
function render(){
  $('welcome').hidden = !!TVS.length;
  $('remote').hidden = !TVS.length;
  const t = cur();
  $('lumenBtn').classList.toggle('off', !t);
  drawQuick(); drawPad();
  if (Net) Net.setVolumeKeys({ on: !!(OPT.vol && t) }).catch(() => {});
}

// ---------- sheets ----------
const openStack = [];
function open(id){ const s = $(id); if (s.classList.contains('open')) return; s.classList.add('open'); openStack.push(id); if (id === 'tvs') drawTvs(); if (id === 'set') drawSet(); }
function close(id){ const s = $(id); s.classList.remove('open'); const i = openStack.lastIndexOf(id); if (i >= 0) openStack.splice(i, 1); if (id === 'pair' && pairing && pairing.t) vizio.pairCancel(pairing.t); if (id === 'pair') pairing = null; }
window.rcBack = () => { if (!openStack.length) return false; close(openStack[openStack.length - 1]); return true; };
document.querySelectorAll('.scrim').forEach(s => {
  s.addEventListener('click', e => { if (e.target === s) close(s.id); });
  s.querySelectorAll('[data-close]').forEach(b => b.onclick = () => close(s.id));
});
$('tvsBtn').onclick = () => { tick(); open('tvs'); };
$('setBtn').onclick = () => open('set');

// ---------- your TVs ----------
let FOUND = [], scanning = false;
function tvRow(t, saved){
  const r = document.createElement('div'); r.className = 'tvrow' + (saved && t.id === CUR ? ' cur' : '');
  const d = document.createElement('i'); d.className = 'dot'; r.appendChild(d);
  const info = document.createElement('div'); info.className = 'info';
  const b = document.createElement('b'); b.textContent = saved ? t.name : (t.name || brand(t) + ' TV');
  const s = document.createElement('span'); s.textContent = [brand(t), t.model, t.ip].filter(Boolean).join(' · ');
  info.append(b, s); r.appendChild(info);
  if (saved){
    info.onclick = () => { CUR = t.id; saveTvs(); render(); drawTvs(); refreshState(); };
    if (t.kind === 'vizio' && !t.token){ const p = document.createElement('button'); p.className = 'act warn'; p.textContent = 'Pair'; p.onclick = () => startPair(t); r.appendChild(p); }
    const rn = document.createElement('button'); rn.className = 'act'; rn.textContent = 'Rename'; rn.onclick = () => startRename(t); r.appendChild(rn);
    const rm = document.createElement('button'); rm.className = 'act'; rm.textContent = 'Remove';
    rm.onclick = () => {
      if (rm.dataset.arm !== '1'){ rm.dataset.arm = '1'; rm.textContent = 'Sure?'; setTimeout(() => { rm.dataset.arm = ''; rm.textContent = 'Remove'; }, 3000); return; }
      delete QUICK[t.id]; save('quick', QUICK);
      TVS = TVS.filter(x => x.id !== t.id); if (CUR === t.id) CUR = TVS[0] ? TVS[0].id : null; saveTvs(); render(); drawTvs(); refreshState();
    };
    r.appendChild(rm);
  } else {
    const a = document.createElement('button'); a.className = 'act go'; a.textContent = 'Add'; a.onclick = () => addTv(t); r.appendChild(a);
  }
  return r;
}
function drawTvs(){
  const L = $('tvList'); L.innerHTML = '';
  if (!TVS.length){ const n = document.createElement('div'); n.className = 'note'; n.textContent = 'No TVs saved yet.'; L.appendChild(n); }
  TVS.forEach(t => L.appendChild(tvRow(t, true)));
  const F = $('foundList'); F.innerHTML = '';
  if (scanning){ const s = document.createElement('div'); s.className = 'scan'; s.innerHTML = '<i></i><span>Looking for TVs on this Wi-Fi</span>'; F.appendChild(s); }
  const fresh = FOUND.filter(f => !TVS.some(t => t.ip === f.ip));
  fresh.forEach(f => F.appendChild(tvRow(f, false)));
  if (!scanning && !fresh.length){
    const n = document.createElement('div'); n.className = 'note';
    n.textContent = FOUND.length ? 'Every TV found is already saved.' : (scanned ? 'No new TVs answered. Check that they\'re on and on the same Wi-Fi, or add one by its address.' : 'Tap Find to look for TVs.');
    F.appendChild(n);
  }
  $('findBtn').disabled = scanning;
}
let scanned = false;
async function scan(){
  if (scanning) return;
  scanning = true; drawTvs();
  try {
    if (NATIVE){ const r = await Net.discover({ seconds: 6 }); FOUND = r.tvs || []; }
    else { await new Promise(r => setTimeout(r, 1800)); FOUND = DEMO_TVS.map(x => Object.assign({}, x)); }
  } catch(e){ toast('Couldn\'t look for TVs'); }
  scanning = false; scanned = true; drawTvs();
  // first run: add what's found straight away
  if (!TVS.length && FOUND.length){ for (const f of FOUND) await addTv(f, true); }
}
$('findBtn').onclick = scan;
$('welcomeFind').onclick = () => { open('tvs'); scan(); };
$('ipBtn').onclick = () => { $('ipBox').hidden = !$('ipBox').hidden; if (!$('ipBox').hidden) setTimeout(() => $('ipIn').focus(), 50); };
$('ipGo').onclick = async () => {
  const ip = $('ipIn').value.trim();
  if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(ip)){ toast('That doesn\'t look like an address'); return; }
  $('ipGo').disabled = true;
  try {
    const f = NATIVE ? await Net.identify({ ip }) : Object.assign({}, DEMO_TVS[0], { ip });
    $('ipIn').value = ''; $('ipBox').hidden = true; await addTv(f);
  } catch(e){ toast((e && e.message) || 'No TV answered there'); }
  $('ipGo').disabled = false;
};
function defaultName(f){
  const taken = n => TVS.some(t => t.name === n);
  // the VIZIO is upstairs and the Roku is downstairs at home
  const want = f.kind === 'vizio' ? 'Upstairs' : 'Downstairs';
  if (!taken(want)) return want;
  const b = f.name || brand(f) + ' TV'; if (!taken(b)) return b;
  let i = 2; while (taken(b + ' ' + i)) i++; return b + ' ' + i;
}
async function addTv(f, quiet){
  if (TVS.some(t => t.ip === f.ip)) return;
  const t = { id: (f.kind + '-' + f.ip).replace(/\W/g, '-'), kind: f.kind, ip: f.ip, port: f.port, model: f.model || '', name: defaultName(f) };
  TVS.push(t); if (!CUR) CUR = t.id; saveTvs(); render(); drawTvs(); refreshState();
  if (!quiet) toast(t.name + ' added');
  if (t.kind === 'vizio') startPair(t);
}

// ---------- VIZIO pairing ----------
let pairing = null;
async function startPair(t){
  pairing = { t };
  $('pairNote').textContent = 'Asking ' + t.name + ' for a PIN';
  $('pinIn').value = ''; $('pinGo').disabled = true;
  open('pair');
  try {
    pairing.p = await vizio.pairStart(t);
    $('pairNote').textContent = 'Look at the TV. It\'s showing a PIN.';
    $('pinGo').disabled = false; setTimeout(() => $('pinIn').focus(), 200);
  } catch(e){
    $('pairNote').textContent = (e && e.code === 'BLOCKED') ? 'The TV is busy with another pairing. Tap Show a new PIN in a moment.' : 'The TV didn\'t answer. Turn it on, then tap Show a new PIN.';
  }
}
$('pinAgain').onclick = async () => { const t = pairing && pairing.t; if (!t) return; await vizio.pairCancel(t); startPair(t); };
$('pinGo').onclick = async () => {
  const pin = $('pinIn').value.replace(/\D/g, '');
  if (!pairing || !pairing.p || pin.length < 4) return;
  $('pinGo').disabled = true;
  try {
    const tok = await vizio.pairFinish(pairing.t, pairing.p, pin);
    if (!tok) throw new Error('no token');
    const t = TVS.find(x => x.id === pairing.t.id); if (t){ t.token = tok; saveTvs(); }
    pairing = null; close('pair'); tick(true); toast('Paired with ' + (t ? t.name : 'the TV')); drawTvs(); refreshState();
  } catch(e){
    $('pinGo').disabled = false;
    $('pairNote').textContent = 'That PIN didn\'t work. Check the TV and try again, or tap Show a new PIN.';
  }
};
$('pinIn').addEventListener('keydown', e => { if (e.key === 'Enter') $('pinGo').click(); });

// ---------- rename ----------
let renaming = null;
function startRename(t){ renaming = t; $('renIn').value = t.name; open('ren'); setTimeout(() => { $('renIn').focus(); $('renIn').select(); }, 200); }
$('renGo').onclick = () => {
  const v = $('renIn').value.trim(); if (!v || !renaming) return;
  const t = TVS.find(x => x.id === renaming.id); if (t){ t.name = v; saveTvs(); }
  close('ren'); render(); drawTvs();
};
$('renIn').addEventListener('keydown', e => { if (e.key === 'Enter') $('renGo').click(); });

// ---------- Lumen ----------
bindPress($('lumenBtn'), () => openLumen(), false);
async function openLumen(){
  const t = cur(); if (!t){ open('tvs'); return; }
  if (t.kind === 'vizio'){
    toast('Opening Lumen on ' + t.name);
    let ok = false;
    try { if (NATIVE){ await Net.castLaunch({ ip: t.ip, appId: LUMEN_CAST }); } ok = true; } catch(e){}
    if (!ok && t.token){ try { await vizio.launch(t, 0, LUMEN_CAST, null); ok = true; } catch(e){} }
    if (ok) toast('Lumen is open on ' + t.name, 'Pick on phone', openLumenPhone);
    else toast('The TV didn\'t open Lumen. Is it on?');
  } else {
    let apps = [];
    try { apps = await roku.apps(t); } catch(e){ onFail(e); return; }
    const lum = apps.find(a => a.id === 'dev') || apps.find(a => /lumen/i.test(a.name));
    if (lum){ send(() => roku.launch(t, lum.id)); toast('Opening Lumen on ' + t.name); }
    else toast('Lumen isn\'t installed on this Roku', 'Open on phone', openLumenPhone);
  }
}
async function openLumenPhone(){
  if (!Net){ toast('Opens Lumen on the phone'); return; }
  try { const r = await Net.openApp({ pkg: LUMEN_PKG }); if (!r.opened) toast('Lumen isn\'t installed on this phone'); } catch(e){}
}

// ---------- apps and inputs ----------
const iconCache = {};
async function rokuIcon(t, id, el){
  const key = t.ip + '/' + id;
  if (iconCache[key]){ el.style.backgroundImage = iconCache[key]; el.textContent = ''; el.classList.add('logo-wide'); return; }
  if (!NATIVE) return;
  try {
    const r = await Net.request({ url: roku.base(t) + '/query/icon/' + encodeURIComponent(id), binary: true, timeout: 5000 });
    if (r.status !== 200 || !r.base64) return;
    iconCache[key] = 'url(data:' + (r.type || 'image/png') + ';base64,' + r.base64 + ')';
    el.style.backgroundImage = iconCache[key]; el.textContent = ''; el.classList.add('logo-wide');
  } catch(e){}
}
// VIZIO apps: the icon of the same app on the phone, when it's installed there
async function phoneIcon(name, el){
  const pk = PHONE_PKGS[name]; if (!pk) return;
  const key = 'phone/' + name;
  if (iconCache[key] === null) return;
  const apply = () => { el.style.backgroundImage = iconCache[key]; el.textContent = ''; el.classList.add('logo-sq'); };
  if (iconCache[key]) return apply();
  if (!Net || !Net.appIcon) return;
  try {
    const r = await Net.appIcon({ pkgs: pk });
    if (!r || !r.base64){ iconCache[key] = null; return; }
    iconCache[key] = 'url(data:image/png;base64,' + r.base64 + ')'; apply();
  } catch(e){}
}
// Logos kept inside the app (img/apps/, added at build time), matched by the app's name on either TV
let LOGOS = {};
const logoKey = n => String(n || '').toLowerCase().replace(/\+/g, 'plus').replace(/[^a-z0-9]/g, '');
const LOGO_ALIAS = { hbomax: 'max', maxhbo: 'max', peacocktv: 'peacock', paramount: 'paramountplus', amazonprimevideo: 'primevideo',
  amazonvideo: 'primevideo', prime: 'primevideo', disney: 'disneyplus', appletvplus: 'appletv', plutotv: 'pluto', fubo: 'fubotv',
  slingtv: 'sling', amcplus: 'amc', spotifymusic: 'spotify', youtubetvlive: 'youtubetv' };
function bundledLogo(name){
  const k = logoKey(name);
  if (LOGOS[k]) return LOGOS[k];
  if (LOGO_ALIAS[k] && LOGOS[LOGO_ALIAS[k]]) return LOGOS[LOGO_ALIAS[k]];
  return '';
}
fetch('img/apps/logos.json').then(r => r.json()).then(j => {
  (j.apps || []).forEach(k => { LOGOS[k] = 'img/apps/' + k + '.png'; });
  drawQuick(); syncWidget(); if ($('apps').classList.contains('open') && appsData) drawApps();
}).catch(() => {});
function logoFor(t, q, el){
  if (!q || q.type !== 'app') return;
  const b = bundledLogo(q.name);
  if (b){
    const name = el.textContent;
    // the logo sits in a glass frame: a soft sheen and a bright rim over the app's own icon
    const w = document.createElement('span'); w.className = 'lgw';
    const img = new Image(); img.className = 'lg'; img.alt = ''; img.src = b; w.appendChild(img);
    img.onerror = () => { el.classList.remove('haslg'); el.textContent = name; if (t.kind === 'roku') rokuIcon(t, q.id, el); };
    el.textContent = ''; el.appendChild(w); el.classList.add('haslg');
    return;
  }
  if (t.kind === 'roku') rokuIcon(t, q.id, el); else phoneIcon(q.name, el);
}
function tile(label, sub, fn, cls, q, t){
  const b = document.createElement('button'); b.className = 'tile' + (cls ? ' ' + cls : '');
  const p = document.createElement('div'); p.className = 'pic'; p.textContent = label;
  b.append(p);
  if (sub && sub.toLowerCase() !== String(label).toLowerCase()){ const e = document.createElement('em'); e.textContent = sub; b.append(e); }
  if (appsEdit && q){
    const mark = () => b.classList.toggle('pinned', isQuick(t, q));
    const pin = document.createElement('i'); pin.className = 'pin'; b.append(pin);
    mark(); b.classList.add('pickable');
    b.onclick = () => { tick(); if (toggleQuick(t, q)) mark(); };
  } else if (appsEdit){ b.classList.add('nopick'); b.onclick = () => {}; }
  else b.onclick = () => { tick(); fn(); };
  return { b, p };
}
function section(title, items){
  const body = $('appsBody');
  if (!items.length) return;
  const l = document.createElement('div'); l.className = 'lab'; l.textContent = title; body.appendChild(l);
  const g = document.createElement('div'); g.className = 'grid'; items.forEach(i => g.appendChild(i.b)); body.appendChild(g);
}
let appsEdit = false, appsData = null;
async function openApps(edit){
  const t = cur(); if (!t){ open('tvs'); return; }
  if (t.kind === 'vizio' && !t.token){ startPair(t); return; }
  appsEdit = !!edit;
  const body = $('appsBody'); body.innerHTML = '<div class="scan"><i></i><span>Asking ' + t.name.replace(/</g, '') + ' what it has</span></div>';
  drawAppsHead(t);
  open('apps'); tick();
  appsData = { t, fail: false };
  if (t.kind === 'roku'){
    try { [appsData.apps, appsData.act] = await Promise.all([roku.apps(t), roku.active(t)]); } catch(e){ appsData.fail = true; }
  } else {
    try { [appsData.ins, appsData.curIn] = await Promise.all([vizio.inputs(t), vizio.currentInput(t).catch(() => null)]); } catch(e){ appsData.ins = []; }
  }
  if (appsData.t === cur()) drawApps();
}
function drawAppsHead(t){
  $('appsTitle').textContent = appsEdit ? 'Quick buttons' : t.name;
  $('appsEdit').textContent = appsEdit ? 'Back' : 'Edit';
  $('appsEditNote').hidden = !appsEdit;
}
$('appsEdit').onclick = () => { if (!appsData) return; appsEdit = !appsEdit; tick(); drawAppsHead(appsData.t); drawApps(); };
function drawApps(){
  const D = appsData; if (!D) return; const t = D.t;
  const body = $('appsBody'); body.innerHTML = '';
  const lumenTile = tile('Lumen', 'Lumen', () => { close('apps'); openLumen(); }, 'lum');
  if (t.kind === 'roku'){
    if (D.fail){ const n = document.createElement('p'); n.className = 'note big'; n.textContent = 'Couldn\'t reach ' + t.name + '.'; body.appendChild(n); return; }
    const apps = D.apps || [], act = D.act || '';
    const go = a => () => { close('apps'); send(() => roku.launch(t, a.id)); toast('Opening ' + a.name); };
    const qOf = a => ({ type: a.type === 'tvin' ? 'input' : 'app', id: a.id, name: a.type === 'tvin' ? a.name.replace(/^HDMI\s*/i, 'HDMI ') : a.name });
    const ins = apps.filter(a => a.type === 'tvin').map(a => { const x = tile(a.name.replace(/^HDMI\s*/i, 'HDMI '), a.name, go(a), a.id === act ? 'cur' : '', qOf(a), t); x.p.classList.add('word'); return x; });
    const chans = apps.filter(a => a.type !== 'tvin').map(a => { const x = tile(a.name.slice(0, 2), a.name, go(a), a.id === act ? 'cur' : '', qOf(a), t); logoFor(t, { type: 'app', id: a.id, name: a.name }, x.p); return x; });
    if (!appsEdit) section('Lumen', [lumenTile]);
    section('Inputs', ins);
    section('Channels', chans);
  } else {
    const ins = D.ins || [], curIn = D.curIn;
    if (!appsEdit) section('Lumen', [lumenTile]);
    section('Inputs', ins.map(i => {
      const x = tile(i.label, i.name, () => { close('apps'); send(() => vizio.setInput(t, i.name)); toast('Switching to ' + i.label); }, curIn && curIn.name === i.name ? 'cur' : '', { type: 'input', id: i.name, name: i.label }, t);
      x.p.classList.add('word'); return x;
    }));
    if (!ins.length && !appsEdit){ const x = tile('Next input', 'Input', () => send(() => vizio.key(t, 'input'))); x.p.classList.add('word'); section('Inputs', [x]); }
    section('Apps', VIZIO_APPS.map(([n, ns, id]) => {
      const x = tile(n, n, () => { close('apps'); send(() => vizio.launch(t, ns, id)); toast('Opening ' + n); }, '', { type: 'app', ns, id, name: n }, t);
      x.p.classList.add('word'); logoFor(t, { type: 'app', ns, id, name: n }, x.p); return x;
    }));
  }
}
$('appsBtn').onclick = () => openApps(false);

// ---------- phone volume buttons ----------
if (Net){ try { Net.addListener('volumeKey', e => { const t = cur(); if (!t) return; if (t.kind === 'vizio' && !t.token) return; send(() => drv(t).key(t, e.key === 'up' ? 'volup' : 'voldown'), true); }); } catch(e){} }

// ---------- settings (a full page) ----------
function drawSet(){ drawSetTop(); drawFavs(); drawInputs(); fillVersion(); }
function drawSetTop(){
  const card = $('tvCard'); card.innerHTML = '';
  if (!TVS.length){ const n = document.createElement('div'); n.className = 'note in'; n.textContent = 'No TVs yet. Tap Pair a TV below.'; card.appendChild(n); }
  TVS.forEach(t => {
    const b = document.createElement('button'); b.className = 'tvpick' + (t.id === CUR ? ' on' : '');
    b.innerHTML = '<span class="nm"><b></b><span></span></span><i class="radio"></i>';
    b.querySelector('b').textContent = t.name; b.querySelector('.nm span').textContent = brand(t);
    b.onclick = () => { if (CUR === t.id) return; CUR = t.id; saveTvs(); tick(); render(); drawSet(); refreshState(); };
    card.appendChild(b);
  });
  $('padSeg').querySelectorAll('button').forEach(b => b.classList.toggle('on', (b.dataset.v === '1') === !!OPT.pad));
  $('optVol').checked = !!OPT.vol; $('optHap').checked = !!OPT.hap;
  $('widgetBtn').hidden = !NATIVE;
}
$('padSeg').querySelectorAll('button').forEach(b => b.onclick = () => { OPT.pad = b.dataset.v === '1'; save('opt', OPT); tick(); drawPad(); drawSetTop(); });
function drawFavs(){
  const box = $('favChips'); box.innerHTML = '';
  const t = cur(); if (!t) return;
  const L = quickOf(t);
  L.forEach(q => {
    const b = document.createElement('button'); b.className = 'chip'; b.textContent = q.name;
    b.onclick = () => {
      tick();
      if (b.dataset.arm !== '1'){ b.dataset.arm = '1'; b.textContent = 'Remove?'; b.classList.add('arm');
        setTimeout(() => { if (b.isConnected){ b.dataset.arm = ''; b.textContent = q.name; b.classList.remove('arm'); } }, 2500); return; }
      toggleQuick(t, q);
    };
    box.appendChild(b);
  });
  if (L.length < QUICK_MAX){ const a = document.createElement('button'); a.className = 'chip add'; a.textContent = '+ Add'; a.onclick = () => openApps(true); box.appendChild(a); }
}
let inSeq = 0;
async function drawInputs(){
  const box = $('inChips'); const t = cur(); const my = ++inSeq;
  if (!t){ box.innerHTML = '<div class="note">No TV yet</div>'; return; }
  if (t.kind === 'vizio' && !t.token){ box.innerHTML = '<div class="note">Pair the VIZIO first</div>'; return; }
  box.innerHTML = '<div class="note">Asking ' + esc(t.name) + '</div>';
  let list = [], now = '';
  try {
    if (t.kind === 'roku'){
      const [apps, act] = await Promise.all([roku.apps(t), roku.active(t)]);
      list = apps.filter(a => a.type === 'tvin').map(a => ({ id: a.id, label: a.name.replace(/^HDMI\s*/i, 'HDMI ') })); now = act;
    } else {
      const [ins, c] = await Promise.all([vizio.inputs(t), vizio.currentInput(t).catch(() => null)]);
      list = ins.map(i => ({ id: i.name, label: i.label })); now = c ? c.name : '';
    }
  } catch(e){ if (my === inSeq) box.innerHTML = '<div class="note">Couldn\'t reach ' + esc(t.name) + '</div>'; return; }
  if (my !== inSeq) return;
  box.innerHTML = '';
  if (!list.length && t.kind === 'vizio') list = [{ id: '', label: 'Next input' }];
  if (!list.length){ box.innerHTML = '<div class="note">No inputs on this TV</div>'; return; }
  list.forEach(i => {
    const b = document.createElement('button'); b.className = 'chip' + (i.id && i.id === now ? ' on' : ''); b.textContent = i.label;
    b.onclick = () => {
      tick();
      if (t.kind === 'roku') send(() => roku.launch(t, i.id));
      else if (!i.id) send(() => vizio.key(t, 'input'));
      else send(() => vizio.setInput(t, i.id));
      if (i.id){ box.querySelectorAll('.chip').forEach(x => x.classList.remove('on')); b.classList.add('on'); }
      toast('Switching to ' + i.label);
    };
    box.appendChild(b);
  });
}
$('optVol').onchange = () => { OPT.vol = $('optVol').checked; save('opt', OPT); render(); };
$('optHap').onchange = () => { OPT.hap = $('optHap').checked; save('opt', OPT); tick(); syncWidget(); };
$('widgetBtn').onclick = async () => {
  tick();
  try { const r = await Net.pinWidget(); if (!r.asked) toast('Your home screen doesn\'t allow this. Add it from the Widgets list'); }
  catch(e){ toast('Add it from the Widgets list on your home screen'); }
};

// ---------- updates ----------
let latest = 0;
async function checkForUpdate(){
  if (!NATIVE || !APP_BUILD) return;
  try { const r = await fetch(REL + 'version.json?t=' + Date.now()); latest = +JSON.parse(await r.text()).build || 0; } catch(e){ return; }
  fillVersion();
  if (latest > APP_BUILD) toast('A new Beam is out', 'Update', () => { open('set'); });
}
function fillVersion(){
  $('appver').textContent = 'Beam ' + (APP_BUILD ? 'build ' + APP_BUILD : 'preview') + (latest > APP_BUILD ? ' · build ' + latest + ' is out' : '');
  const b = $('updBtn'); b.hidden = !(NATIVE && latest > APP_BUILD);
  b.onclick = async () => {
    b.textContent = 'Downloading';
    const P = plug('BeamUpdate');
    try {
      P.addListener && P.addListener('progress', p => { if (p.pct >= 0) b.textContent = p.pct + '%'; });
      const r = await P.install({ url: REL + 'beam.apk' });
      b.textContent = r && r.needsPermission ? 'Allow, then tap again' : 'Update';
    } catch(e){ toast((e && e.message) || 'Update failed'); b.textContent = 'Open in browser'; b.onclick = () => P.openInBrowser({ url: REL + 'beam.apk' }); }
  };
}

// ---------- toast ----------
let tt;
function toast(msg, act, fn){
  if (!msg) return; const t = $('toast'), b = $('toastAct');
  $('toastMsg').textContent = msg;
  b.hidden = !act; b.textContent = act || ''; b.onclick = () => { t.classList.remove('show'); clearTimeout(tt); if (fn) fn(); };
  t.classList.toggle('act', !!act); t.classList.add('show');
  clearTimeout(tt); tt = setTimeout(() => t.classList.remove('show'), act ? 5000 : 2400);
}

// ---------- light and dark follow the phone ----------
const mq = window.matchMedia ? matchMedia('(prefers-color-scheme: light)') : null;
const bars = () => { if (Net) Net.setBars({ light: !!(mq && mq.matches) }).catch(() => {}); };
if (mq && mq.addEventListener) mq.addEventListener('change', bars);
bars();

// ---------- browser preview: two pretend TVs ----------
const DEMO_TVS = [
  { kind: 'vizio', ip: '192.168.1.40', port: 7345, model: 'M55Q7-J01', name: '' },
  { kind: 'roku', ip: '192.168.1.41', port: 8060, model: 'TCL Roku TV', name: '' },
];
async function demoReq(url, opt){
  await new Promise(r => setTimeout(r, 60));
  if (/pairing\/start/.test(url)) return { status: 200, body: '{"STATUS":{"RESULT":"SUCCESS"},"ITEM":{"PAIRING_REQ_TOKEN":1,"CHALLENGE_TYPE":1}}' };
  if (/pairing\/pair/.test(url)) return { status: 200, body: '{"STATUS":{"RESULT":"SUCCESS"},"ITEM":{"AUTH_TOKEN":"demo"}}' };
  if (/power_mode/.test(url)) return { status: 200, body: '{"STATUS":{"RESULT":"SUCCESS"},"ITEMS":[{"VALUE":1}]}' };
  if (/name_input/.test(url)) return { status: 200, body: '{"STATUS":{"RESULT":"SUCCESS"},"ITEMS":[{"NAME":"CAST","VALUE":"CAST"},{"NAME":"HDMI-1","VALUE":{"NAME":"Xbox"}},{"NAME":"HDMI-2","VALUE":"HDMI-2"}]}' };
  if (/current_input/.test(url)) return { status: 200, body: '{"STATUS":{"RESULT":"SUCCESS"},"ITEMS":[{"VALUE":"CAST","HASHVAL":1}]}' };
  if (/device-info/.test(url)) return { status: 200, body: '<device-info><power-mode>PowerOn</power-mode></device-info>' };
  if (/query\/apps/.test(url)) return { status: 200, body: '<apps><app id="tvinput.hdmi1" type="tvin">HDMI 1</app><app id="tvinput.hdmi2" type="tvin">HDMI 2</app><app id="12" type="appl">Netflix</app><app id="837" type="appl">YouTube</app><app id="13" type="appl">Prime Video</app><app id="291097" type="appl">Disney Plus</app></apps>' };
  return { status: 200, body: '{"STATUS":{"RESULT":"SUCCESS"}}' };
}

// ---------- arrange the main screen: hold to edit, everything wiggles, drag to move, minus to hide ----------
// The layout is a list of rows (arrays of up to 5 small buttons), big blocks (Lumen, favorites) by name,
// and the arrows block, which has a column on each side: one tall bar (volume, skip) or up to 3 small buttons.
const ROW_MAX = 5, SIDE_MAX = 3;
const SMALL = ['replay', 'power', 'mic', 'set', 'back', 'home', 'options', 'apps'];
const TALL = ['vol', 'skip'];
const BIG = ['lumen', 'pad', 'quick'];
const ALL = SMALL.concat(TALL, BIG);
const ITEM_NAME = { replay: 'Back 10 sec', power: 'Power', mic: 'Voice', set: 'Settings', back: 'Back', home: 'Home',
  options: 'Options', apps: 'All apps', lumen: 'Lumen', pad: 'Arrows', quick: 'Favorites', vol: 'Volume', skip: 'Skip 10 sec' };
const TALL_SIDE = { vol: 'r', skip: 'l' };
const isPad = e => !!(e && typeof e === 'object' && !Array.isArray(e) && e.pad);
const DEF_LAYOUT = [['replay', 'power', 'mic'], ['set', 'back', 'home', 'options', 'apps'], 'lumen', { pad: 1, l: ['skip'], r: ['vol'] }, 'quick'];
const clone = L => JSON.parse(JSON.stringify(L));
function cleanLayout(L){
  if (!Array.isArray(L)) return clone(DEF_LAYOUT);
  const seen = new Set(), out = [];
  const take = id => ALL.includes(id) && !seen.has(id) && seen.add(id);
  const col = c => {
    const a = (Array.isArray(c) ? c : []).filter(id => (SMALL.includes(id) || TALL.includes(id)) && take(id));
    const t = a.find(id => TALL.includes(id));
    return t ? [t] : a.slice(0, SIDE_MAX);
  };
  L.forEach(e => {
    if (Array.isArray(e)){
      const r = e.filter(id => SMALL.includes(id) && take(id)).slice(0, ROW_MAX);
      if (r.length) out.push(r);
    } else if (isPad(e)){ if (take('pad')) out.push({ pad: 1, l: col(e.l), r: col(e.r) }); }
    else if (e === 'lumen' || e === 'quick'){ if (take(e)) out.push(e); }
  });
  return out;
}
// layouts saved by builds 14 and 15 had no side columns: give them the new volume and skip bars
function loadLayout(){
  const v2 = load('layout2', null); if (v2) return cleanLayout(v2);
  const old = load('layout', null); if (!Array.isArray(old)) return cleanLayout(null);
  return cleanLayout(old.map(e => e === 'pad' ? { pad: 1, l: ['skip'], r: ['vol'] } : e));
}
let LAYOUT = loadLayout();
// each button is looked up once, so it can be found even while it is being moved between rows
const EL = {}; ALL.forEach(id => { EL[id] = document.querySelector('[data-item="' + id + '"]'); });
const itemEl = id => EL[id];
const padE = () => LAYOUT.find(isPad);
const shown = () => { const s = new Set(); LAYOUT.forEach(e => Array.isArray(e) ? e.forEach(i => s.add(i)) : isPad(e) ? (s.add('pad'), e.l.forEach(i => s.add(i)), e.r.forEach(i => s.add(i))) : s.add(e)); return s; };
const tallSpot = id => { const p = padE(); if (!p) return ''; const a = TALL_SIDE[id], b = a === 'l' ? 'r' : 'l'; return !p[a].length ? a : !p[b].length ? b : ''; };
const hiddenItems = () => { const s = shown(); return ALL.filter(i => !s.has(i)); };
const remote = $('remote');
const stash = document.createElement('div'); stash.hidden = true; document.body.appendChild(stash);
// the arrows block and its two side columns stay the same elements, so a drag can hold on to them
const padRow = document.createElement('div'); padRow.className = 'padrow';
const sideL = document.createElement('div'); sideL.className = 'side l';
const sideR = document.createElement('div'); sideR.className = 'side r';
let EDIT = false;

function renderLayout(){
  const nodes = [];
  LAYOUT.forEach(e => {
    if (Array.isArray(e)){
      const r = document.createElement('div');
      r.className = 'row erow ' + (e.length >= 4 ? 'five' : 'top3');
      e.forEach(id => r.appendChild(itemEl(id)));
      if (e.includes('power')) r.appendChild($('pwrHint'));
      nodes.push(r);
    } else if (isPad(e)){
      [[sideL, e.l], [sideR, e.r]].forEach(([c, ids]) => {
        c.replaceChildren(...ids.map(itemEl)); c.hidden = !ids.length;
        c.classList.toggle('hastall', ids.some(i => TALL.includes(i)));
        if (ids.includes('power')) c.appendChild($('pwrHint'));
      });
      padRow.replaceChildren(sideL, itemEl('pad'), sideR);
      padRow.classList.toggle('sided', !!(e.l.length || e.r.length));
      nodes.push(padRow);
    } else nodes.push(itemEl(e));
  });
  hiddenItems().forEach(id => stash.appendChild(itemEl(id)));
  if (!shown().has('power')) stash.appendChild($('pwrHint'));
  remote.replaceChildren(...nodes);
}
// moves with a short slide so the other buttons glide into their new places
function relayout(skip){
  const skipSet = new Set([skip]); const p = padE();
  if (skip === 'pad' && p) p.l.concat(p.r).forEach(i => skipSet.add(i));
  const ids = ALL.filter(i => !skipSet.has(i)), before = {};
  ids.forEach(i => { const el = itemEl(i); if (el.isConnected && remote.contains(el)) before[i] = el.getBoundingClientRect(); });
  renderLayout();
  ids.forEach(i => {
    const a = before[i]; if (!a) return; const el = itemEl(i); if (!remote.contains(el)) return;
    const b = el.getBoundingClientRect(), dx = a.left - b.left, dy = a.top - b.top;
    if (Math.abs(dx) < 1 && Math.abs(dy) < 1) return;
    el.style.transition = 'none'; el.style.translate = dx + 'px ' + dy + 'px';
    el.getBoundingClientRect();
    el.style.transition = 'translate .28s cubic-bezier(.2,.8,.2,1)'; el.style.translate = '0px 0px';
  });
}
const saveLayout = () => save('layout2', LAYOUT);

function enterEdit(){
  if (EDIT) return; EDIT = true; tick(true);
  remote.classList.add('editing'); $('ebar').hidden = false;
  ALL.forEach(id => {
    const el = itemEl(id);
    el.style.animationDelay = (-Math.random() * .3).toFixed(2) + 's';
    if (!el.querySelector(':scope > .minus')){ const m = document.createElement('i'); m.className = 'minus'; m.setAttribute('aria-label', 'Remove ' + ITEM_NAME[id]); el.appendChild(m); }
  });
  renderLayout();
}
function exitEdit(){
  if (!EDIT) return; EDIT = false; tick();
  remote.classList.remove('editing'); $('ebar').hidden = true;
  document.querySelectorAll('[data-item] > .minus').forEach(m => m.remove());
  if ($('addBack').classList.contains('open')) close('addBack');
  saveLayout(); renderLayout();
}
function removeItem(id){
  const strip = a => a.filter(i => i !== id);
  LAYOUT = cleanLayout(LAYOUT.map(e => Array.isArray(e) ? strip(e) : isPad(e) ? (id === 'pad' ? null : { pad: 1, l: strip(e.l), r: strip(e.r) }) : (e === id ? null : e)).filter(e => e !== null));
  tick(); relayout(); saveLayout();
}
function addBack(id){
  if (SMALL.includes(id)){
    let r = null;
    for (let i = LAYOUT.length - 1; i >= 0; i--) if (Array.isArray(LAYOUT[i]) && LAYOUT[i].length < ROW_MAX){ r = LAYOUT[i]; break; }
    if (r) r.push(id); else LAYOUT.push([id]);
  } else if (TALL.includes(id)){ const s = tallSpot(id); if (!s) return; padE()[s] = [id]; }
  else if (id === 'pad') LAYOUT.push({ pad: 1, l: [], r: [] });
  else LAYOUT.push(id);
  LAYOUT = cleanLayout(LAYOUT); tick(); relayout(); saveLayout(); drawAddBack();
}
function drawAddBack(){
  const box = $('addChips'); box.innerHTML = '';
  hiddenItems().filter(id => !TALL.includes(id) || tallSpot(id)).forEach(id => {
    const b = document.createElement('button'); b.className = 'chip'; b.textContent = ITEM_NAME[id];
    b.onclick = () => addBack(id); box.appendChild(b);
  });
}
$('eAdd').onclick = () => { drawAddBack(); open('addBack'); };
$('eDone').onclick = exitEdit;
$('eReset').onclick = () => { LAYOUT = cleanLayout(null); tick(); relayout(); saveLayout(); close('addBack'); };
$('arrBtn').onclick = () => { close('set'); setTimeout(enterEdit, 250); };
const prevBack = window.rcBack;
window.rcBack = () => { if (prevBack()) return true; if (EDIT){ exitEdit(); return true; } return false; };

// where a dragged button would go, worked out from where the finger is.
// A plan either swaps two buttons or puts a marker '@' where the button should land.
const rectOf = i => itemEl(i).getBoundingClientRect();
const entryNodes = () => [...remote.children].filter(n => n.classList.contains('erow') || n.classList.contains('padrow') || n.hasAttribute('data-item'));
const withMark = (others, idx) => { const a = others.slice(); a.splice(idx, 0, '@'); return a; };
function dropPlan(id, x, y){
  const kind = TALL.includes(id) ? 'tall' : SMALL.includes(id) ? 'small' : 'big';
  const nodes = entryNodes();
  const self = e => kind === 'big' && (e === id || (id === 'pad' && isPad(e)));
  const alone = e => Array.isArray(e) && e.length === 1 && e[0] === id;
  const edge = (k, r) => {
    const rel = (y - r.top) / r.height;
    if (rel < .3) return { key: 'n' + k + 'a', ins: C => C.splice(k, 0, '@') };
    if (rel > .7) return { key: 'n' + k + 'z', ins: C => C.splice(k + 1, 0, '@') };
    return null;
  };
  for (let k = 0; k < LAYOUT.length; k++){
    const e = LAYOUT[k], n = nodes[k]; if (!n || self(e) || alone(e)) continue;
    const r = n.getBoundingClientRect();
    if (y < r.top || y > r.bottom) continue;
    if (kind === 'big'){ const top = y < r.top + r.height / 2; return { key: 'b' + k + (top ? 'a' : 'z'), ins: C => C.splice(top ? k : k + 1, 0, '@') }; }
    if (Array.isArray(e)){
      if (kind === 'tall') return null;
      const others = e.filter(i => i !== id);
      if (others.length < ROW_MAX){
        const idx = others.filter(i => { const b = rectOf(i); return b.left + b.width / 2 < x; }).length;
        return { key: 'r' + k + ':' + idx, ins: C => { C[k] = withMark(others, idx); } };
      }
      const T = others.find(i => { const b = rectOf(i); return x >= b.left && x <= b.right; });
      return T ? { key: 's' + T, swap: T } : null;
    }
    if (isPad(e)){
      const pr = rectOf('pad'), w = pr.width;
      const side = x < pr.left + w * .22 ? 'l' : x > pr.right - w * .22 ? 'r' : '';
      if (side){
        const others = e[side].filter(i => i !== id), hasTall = others.some(i => TALL.includes(i));
        if (kind === 'tall'){
          if (!others.length) return { key: 'c' + side, ins: C => { C[k][side] = ['@']; } };
          return others.length === 1 && hasTall ? { key: 's' + others[0], swap: others[0] } : null;
        }
        if (hasTall) return null;
        if (others.length < SIDE_MAX){
          const idx = others.filter(i => { const b = rectOf(i); return b.top + b.height / 2 < y; }).length;
          return { key: 'c' + side + ':' + idx, ins: C => { C[k][side] = withMark(others, idx); } };
        }
        const T = others.find(i => { const b = rectOf(i); return y >= b.top && y <= b.bottom; });
        return T ? { key: 's' + T, swap: T } : null;
      }
      return kind === 'small' ? edge(k, r) : null;
    }
    return kind === 'small' ? edge(k, r) : null;
  }
  if (kind === 'tall') return null;
  // in a gap or past the ends: go before or after the nearest block
  let best = null;
  for (let k = 0; k < LAYOUT.length; k++){
    const e = LAYOUT[k], n = nodes[k]; if (!n || self(e) || alone(e)) continue;
    const r = n.getBoundingClientRect(), dist = y < r.top ? r.top - y : y - r.bottom;
    if (!best || dist < best.dist) best = { k, dist, before: y < r.top };
  }
  if (!best || best.dist > 120) return null;
  const b = best;
  return { key: 'g' + b.k + (b.before ? 'a' : 'z'), ins: C => C.splice(b.before ? b.k : b.k + 1, 0, '@') };
}
function applyPlan(id, p){
  const C = clone(LAYOUT);
  const lists = () => { const out = []; C.forEach(e => { if (Array.isArray(e)) out.push(e); else if (isPad(e)){ out.push(e.l, e.r); } }); return out; };
  if (p.swap){
    let A = null, B = null;
    lists().forEach(a => { if (a.includes(id)) A = a; if (a.includes(p.swap)) B = a; });
    if (!A || !B) return LAYOUT;
    const ia = A.indexOf(id), ib = B.indexOf(p.swap); A[ia] = p.swap; B[ib] = id;
    return cleanLayout(C);
  }
  p.ins(C);
  if (BIG.includes(id)){
    const i = C.findIndex(e => id === 'pad' ? isPad(e) : e === id); if (i < 0) return LAYOUT;
    const orig = C[i]; C.splice(i, 1); C[C.indexOf('@')] = orig;
  } else {
    lists().forEach(a => { const i = a.indexOf(id); if (i >= 0) a.splice(i, 1); });
    const top = C.indexOf('@'); if (top >= 0) C[top] = [id];
    lists().forEach(a => { const i = a.indexOf('@'); if (i >= 0) a[i] = id; });
  }
  return cleanLayout(C);
}

// hold anywhere (except power, volume and the arrows, which use holding already) to start arranging
let holdT = 0, hx = 0, hy = 0, holdEl = null, holdPid = 0, drag = null;
const startDrag = (el, x, y) => {
  const id = el.dataset.item, dEl = id === 'pad' ? padRow : el, r = dEl.getBoundingClientRect();
  drag = { id, el: dEl, x0: x, y0: y, gx: x - r.left, gy: y - r.top, tx: 0, ty: 0, on: false, pend: '', pendT: 0, last: '' };
};
const isHoldy = t => t.closest && t.closest('#pwrBtn, #padWrap, [data-item=vol]');
remote.addEventListener('contextmenu', e => e.preventDefault());
remote.addEventListener('pointerdown', e => {
  if (!EDIT){
    if (isHoldy(e.target)) return;
    hx = e.clientX; hy = e.clientY; clearTimeout(holdT);
    holdEl = e.target.closest && e.target.closest('[data-item]'); holdPid = e.pointerId;
    // keep holding after the wiggle starts and the button you're on can be dragged straight away
    holdT = setTimeout(() => { holdT = 0; enterEdit(); if (holdEl && remote.contains(holdEl)){ startDrag(holdEl, hx, hy); drag.fromHold = true; try { remote.setPointerCapture(holdPid); } catch(_){} } }, 550);
    return;
  }
  e.preventDefault(); e.stopPropagation();
  if (e.target.classList.contains('minus')){ removeItem(e.target.parentElement.dataset.item); drag = { done: true }; return; }
  const el = e.target.closest('[data-item]');
  if (!el || !remote.contains(el)){ drag = { empty: true, x: e.clientX, y: e.clientY }; return; }
  startDrag(el, e.clientX, e.clientY);
  try { remote.setPointerCapture(e.pointerId); } catch(_){}
}, true);
function follow(x, y){
  const d = drag, el = d.el;
  const r = el.getBoundingClientRect(), bl = r.left - d.tx, bt = r.top - d.ty;
  d.tx = x - d.gx - bl; d.ty = y - d.gy - bt;
  el.style.translate = d.tx + 'px ' + d.ty + 'px';
}
remote.addEventListener('pointermove', e => {
  if (!EDIT){ if (holdT && Math.hypot(e.clientX - hx, e.clientY - hy) > 10){ clearTimeout(holdT); holdT = 0; } return; }
  if (!drag || !drag.el) { if (drag) e.stopPropagation(); return; }
  e.stopPropagation();
  const d = drag, x = e.clientX, y = e.clientY;
  if (!d.on){
    // a finger resting after the hold drifts a little; only a real move picks the button up
    if (Math.hypot(x - d.x0, y - d.y0) < (d.fromHold ? 18 : 10)) return;
    d.on = true; d.el.classList.add('dragging'); d.el.style.transition = 'none'; tick();
  }
  follow(x, y);
  const p = dropPlan(d.id, x, y), key = p ? p.key : '';
  if (key !== d.pend){ d.pend = key; clearTimeout(d.pendT); d.pendT = 0;
    if (p && key !== d.last) d.pendT = setTimeout(() => {
      if (!drag || drag !== d) return;
      const L = applyPlan(d.id, p);
      if (JSON.stringify(L) !== JSON.stringify(LAYOUT)){ LAYOUT = L; relayout(d.id); follow(x, y); tick(); }
      d.last = key;
    }, 170);
  }
}, true);
function endDrag(e){
  if (!EDIT){ clearTimeout(holdT); holdT = 0; return; }
  if (!drag) return;
  if (e) e.stopPropagation();
  const d = drag; drag = null;
  if (d.empty){ if (e && e.type === 'pointerup' && Math.hypot(e.clientX - d.x, e.clientY - d.y) < 8) exitEdit(); return; }
  if (!d.el) return;
  clearTimeout(d.pendT);
  if (d.on){
    d.el.classList.remove('dragging');
    d.el.style.transition = 'translate .26s cubic-bezier(.2,.8,.2,1)'; d.el.style.translate = '0px 0px';
    saveLayout();
  }
}
remote.addEventListener('pointerup', endDrag, true);
remote.addEventListener('pointercancel', endDrag, true);
// while arranging, taps do nothing on the TV
remote.addEventListener('click', e => { if (EDIT){ e.preventDefault(); e.stopPropagation(); } }, true);
renderLayout();

// ---------- start ----------
render();
syncWidget();
refreshState();
setInterval(refreshState, 9000);
document.addEventListener('visibilitychange', () => { if (!document.hidden){ refreshState(); render(); } });
if (!TVS.length) setTimeout(() => { open('tvs'); scan(); }, 500);
if (NATIVE) setTimeout(checkForUpdate, 2500);
})();
