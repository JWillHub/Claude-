'use strict';
// Lumen: basics, haptics, Android app bridge, update check. Loaded in order by index.html; all files share one global scope.
/* ================= basics ================= */
const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;' }[c]));
const IMG = 'https://image.tmdb.org/t/p/';
const P = 'lumen.';
const K_OMDB = P + 'omdbkey';
const K_RD = P + 'rdkey', K_TM = P + 'tmdbkey', K_LIB = P + 'lib', K_PROG = P + 'progress', K_DONE = P + 'done', K_VLC = P + 'vlc', K_SORT = P + 'sort', K_KIND = P + 'kind';
const store = {
  get(k, d){ try{ const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); }catch(e){ return d; } },
  set(k, v){
    const j = JSON.stringify(v);
    try{ localStorage.setItem(k, j); return true; }catch(e){}
    // storage is full: clear the oldest saved title details a quarter at a time until it fits, instead of all of them
    try{
      const old = Object.keys(localStorage).filter(x => x.startsWith(P + 'd.') && x !== k)
        .map(x => { let at = 0; try{ at = +(JSON.parse(localStorage.getItem(x)) || {}).at || 0; }catch(e){} return [x, at]; })
        .sort((a, b) => a[1] - b[1]);
      const step = Math.max(5, Math.ceil(old.length / 4));
      for(let i = 0; i < old.length; i += step){
        old.slice(i, i + step).forEach(([x]) => localStorage.removeItem(x));
        try{ localStorage.setItem(k, j); return true; }catch(e){}
      }
      localStorage.setItem(k, j); return true;
    }catch(e){ return false; }
  }
};
// First launch: copy the keys, library list and resume points from the Rolling Credits library app on this site. Its data is only read.
(function importRC(){ try{
  if(localStorage.getItem(P + 'imported')) return;
  [['rclib.rdkey', K_RD], ['rclib.tmdbkey', K_TM], ['reellog.tmdbkey', K_TM], ['rclib.rdlib', K_LIB], ['rclib.progress', K_PROG], ['rclib.done', K_DONE]].forEach(([from, to]) => {
    const v = localStorage.getItem(from); if(v != null && localStorage.getItem(to) == null) localStorage.setItem(to, v);
  });
  localStorage.setItem(P + 'imported', String(Date.now()));
}catch(e){} })();

// appearance: the colour of the light, and the background
const K_THEME = P + 'theme';
// Settings > Appearance > No animations: no motion, fades or blur, for speed. Set straight away so the first screen is already still.
const K_NOANIM = P + 'noanim';
const noAnim = () => !!store.get(K_NOANIM, false);
document.documentElement.classList.toggle('noanim', noAnim());
// the Roku app was retired: forget the TV address it kept
try{ localStorage.removeItem(P + 'roku'); }catch(e){}
// accent: [name, on dark backgrounds, on the light background]
const LIGHTS = [['Mono', '255,255,255', '28,28,34'], ['Charcoal', '135,138,148', '60,62,70'], ['Cyan', '80,215,255', '0,125,170'], ['Blue', '95,145,255', '30,85,215'], ['Purple', '170,130,255', '105,60,215'],
  ['Pink', '255,105,195', '195,25,130'], ['Red', '255,85,95', '205,30,45'], ['Gold', '255,205,80', '170,115,0'],
  ['Green', '100,235,140', '20,140,70'], ['Teal', '60,225,200', '0,135,120']];
const OLD_LIGHT = { White:'Mono', Ice:'Cyan', Mint:'Green', Amber:'Gold', Violet:'Purple', Rose:'Pink', Orange:'Gold' };
// Midnight: pure black. Tinted: a deep, faint shade of the accent colour (worked out in applyTheme)
const BGS = [['Midnight', '#000000', '0,0,0'], ['Tinted', null, null]];
function applyTheme(){
  const th = store.get(K_THEME, {});
  const ln = OLD_LIGHT[th.light] || th.light, B0 = BGS.find(x => x[0] === th.bg) || BGS[0], light = false;
  const L = LIGHTS.find(x => x[0] === ln) || LIGHTS[0], h = document.documentElement;
  let B = B0;
  if(B0[0] === 'Tinted'){ const c = L[1].split(',').map(Number), k = L[0] === 'Mono' ? .075 : .11, rgb = c.map(v => Math.round(v * k));
    B = ['Tinted', '#' + rgb.map(v => v.toString(16).padStart(2, '0')).join(''), rgb.join(',')]; }
  h.classList.toggle('tinted', B0[0] === 'Tinted');
  h.classList.toggle('mono', L[0] === 'Mono');
  h.classList.toggle('light', light);
  h.classList.toggle('noanim', noAnim());
  h.style.setProperty('--lc', light ? L[2] : L[1]);
  h.style.setProperty('--bgc', B[1]); h.style.setProperty('--bgr', B[2]);
  h.style.setProperty('--text', light ? '#141418' : '#f2f2f2'); h.style.setProperty('--tr', light ? '20,20,24' : '242,242,242');
  const m = document.querySelector('meta[name=theme-color]'); if(m) m.content = B[1];
  const C = window.Capacitor; if(C && C.isNativePlatform && C.isNativePlatform()) callNative('RCUpdate', 'setBars', { light }).catch(() => {});
}
applyTheme();
let toastT;
function toast(msg){ const t = $('#toast'); t.textContent = msg; t.classList.add('show'); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove('show'), 2600); }
const clock = s => { s = Math.max(0, Math.floor(s)); const h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), x = s % 60; return (h ? h + ':' + String(m).padStart(2, '0') : m) + ':' + String(x).padStart(2, '0'); };
const left = p => { const m = Math.round((p.d - p.t) / 60); return m >= 60 ? Math.floor(m / 60) + 'h ' + (m % 60) + 'm left' : m + 'm left'; };
const fmtSize = x => x ? (x >= 1e9 ? (x / 1e9).toFixed(1) + ' GB' : Math.round(x / 1e6) + ' MB') : '';
const ago = t => { const s = (Date.now() - t) / 1000; return s < 90 ? 'just now' : s < 3600 ? Math.round(s / 60) + ' min ago' : s < 86400 ? Math.round(s / 3600) + ' h ago' : Math.round(s / 86400) + ' d ago'; };
const PLAY = '<svg viewBox="0 0 24 24"><path d="M7 4.5v15l12.5-7.5z"/></svg>';
const CHEV = '<svg class="ico chev" viewBox="0 0 24 24"><path d="M9 5l7 7-7 7"/></svg>';
const CHECK = '<svg class="ico ck" viewBox="0 0 24 24"><circle cx="12" cy="12" r="8.5"/><path d="m8.3 12.3 2.5 2.5 5-5.2"/></svg>';
const poster = (p, w = 'w342') => p ? IMG + w + p : '';

/* ================= haptics ================= */
// short, light taps (Android); silently nothing where the phone or browser has no vibration
const buzz = ms => { try{ if(navigator.vibrate) navigator.vibrate(ms); }catch(e){} };
document.addEventListener('click', e => { if(e.target.closest('.dk,.play,.navrow,.seg button,.chip,.swc')) buzz(5); }, true);

// the same press and hold for every tile in a grid or row, watched from the one container (no listeners per tile)
function holdIn(root, sel, fn){
  let tm = 0, sx = 0, sy = 0, el = null;
  root.addEventListener('pointerdown', e => {
    el = e.target.closest(sel); clearTimeout(tm); if(!el || !root.contains(el)){ el = null; return; }
    const t = el; t._held = false; sx = e.clientX; sy = e.clientY;
    tm = setTimeout(() => { t._held = true; setTimeout(() => { t._held = false; }, 900); buzz(12); fn(t); }, 420);
  });
  root.addEventListener('pointermove', e => { if(el && Math.abs(e.clientX - sx) + Math.abs(e.clientY - sy) > 10) clearTimeout(tm); });
  ['pointerup', 'pointercancel'].forEach(n => root.addEventListener(n, () => clearTimeout(tm)));
  root.addEventListener('pointerout', e => { if(el && !el.contains(e.relatedTarget)) clearTimeout(tm); });
  root.addEventListener('click', e => { const t = e.target.closest(sel); if(t && t._held){ t._held = false; e.stopImmediatePropagation(); e.preventDefault(); } }, true);
  root.addEventListener('contextmenu', e => { if(e.target.closest(sel)) e.preventDefault(); });
}

/* ================= Android app ================= */
// Inside the Lumen Android app: Real-Debrid is called directly and Play opens the native player.
const NATIVE = !!(window.Capacitor && window.Capacitor.isNativePlatform && window.Capacitor.isNativePlatform());
function callNative(plugin, method, opts){
  const C = window.Capacitor || {};
  if(C.Plugins && C.Plugins[plugin] && typeof C.Plugins[plugin][method] === 'function') return C.Plugins[plugin][method](opts);
  if(typeof C.registerPlugin === 'function') return C.registerPlugin(plugin)[method](opts);
  return Promise.reject(new Error('not available'));
}
const K_PL_AUTO = P + 'pl.autoplay', K_PL_SKIP = P + 'pl.autoskip', K_PL_MID = P + 'pl.midnight', K_PL_AUD = P + 'pl.audio', K_PL_TXT = P + 'pl.text', K_PL_SIZE = P + 'pl.subsize', K_PL_STYLE = P + 'pl.substyle';
const playerPrefs = () => ({ autoSkip:!!store.get(K_PL_SKIP, false), audioLang:store.get(K_PL_AUD, ''),
  textLang:store.get(K_PL_TXT, ''), subSize:store.get(K_PL_SIZE, 'm'), subStyle:store.get(K_PL_STYLE, 'shadow'), noAnim:noAnim() });
const APP_BUILD = parseInt('__BUILDNUM__', 10) || 0;
const REL = 'https://github.com/JWillHub/Claude-/releases/download/lumen-latest/';
let latestBuild = 0;
let updErr = '';   // why the last check or download failed, shown on the button's toast
async function checkForUpdate(){
  if(!NATIVE || !APP_BUILD) return;
  try{ const r = await fetch(REL + 'version.json?t=' + Date.now()); latestBuild = +JSON.parse(await r.text()).build || 0; updErr = ''; }catch(e){ updErr = (e && e.message) || String(e); return; }
  const d = $('.dk[data-sheet=set]'); if(d) d.classList.toggle('upd', latestBuild > APP_BUILD);
  if($('#set').classList.contains('open') && $('#appver')) fillVersion();
}
if(NATIVE){
  document.documentElement.classList.add('native');
  window.rcBack = () => false;   // nothing left to close: Android's back leaves the app
  setTimeout(applyTheme, 300);
  setTimeout(checkForUpdate, 2500);
  document.addEventListener('visibilitychange', () => { if(!document.hidden) checkForUpdate(); });
}

