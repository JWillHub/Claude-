'use strict';
// Lumen: start-up (runs last). Loaded in order by index.html; all files share one global scope.
/* ================= start ================= */
function refresh(){
  drawHome(); if(qi.value) drawResults();
  if($('#lib').classList.contains('open')) drawLib(true);
  if($('#watch').classList.contains('open')) drawWatch();
  if(cur && $('#title').classList.contains('open') && cur.files){ const eps = cur.files.filter(f => epOf(f.path)); if(cur.t.tv || eps.length > 1) drawShow(eps.length ? eps : cur.files); else drawMovie(cur.files); }
}
// opened from a setup link: bring in the keys, progress and settings, then drop them from the address bar
if(/[#&]setup=/.test(location.hash)){
  const ok = useSetup(location.hash); history.replaceState(null, '', location.pathname + location.search);
  setTimeout(() => toast(ok ? 'All set. Syncing your library…' : "That setup link didn't work"), 900);
}
document.body.classList.add('launch'); setTimeout(() => document.body.classList.remove('launch'), 1900);
drawHome(); indexAll();
if(store.get(K_RD, '') && Date.now() - lib.synced > 10 * 60e3) sync().catch(e => { if(!titles().length) $('#hint').textContent = errMsg(e); });
document.addEventListener('visibilitychange', () => { if(!document.hidden && !pl && store.get(K_RD, '') && Date.now() - lib.synced > 30 * 60e3) sync().catch(() => {}); });
if(!NATIVE && 'serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => {});
// Home screen widget: refresh it on start and whenever Lumen goes to the background; a tap on it opens what was tapped
if(NATIVE){
  widgetSoon();
  document.addEventListener('visibilitychange', () => { if(document.hidden) widgetPush(); });
  try{
    const C = window.Capacitor, W = (C.Plugins && C.Plugins.RCWidget) || C.registerPlugin('RCWidget');
    W.addListener('open', e => { const k = e && e.k; setTimeout(() => { if(k && prog[k]) resume(k); else openSheet('watch'); }, 450); });
  }catch(e){}
}
// iPad and iPhone in Safari: a one-time tip for installing Lumen as a Home Screen app (full screen, its own icon)
if(!NATIVE && IS_IOS && !navigator.standalone && Date.now() - store.get(P + 'a2hs', 0) > 14 * 864e5){
  store.set(P + 'a2hs', Date.now());
  setTimeout(() => { const t = $('#toast'); t.textContent = 'Tip: tap Share, then Add to Home Screen, to keep Lumen as an app'; t.classList.add('show'); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove('show'), 7000); }, 2600);
}
