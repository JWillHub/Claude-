'use strict';
// Lumen: web player, native player hand-off, "On the TV" island, app version. Loaded in order by index.html; all files share one global scope.
/* ================= player ================= */
const IS_IOS = /iP(hone|ad|od)/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
const IS_ANDROID = /Android/i.test(navigator.userAgent);
const needsVLC = n => /2160p|\b4k\b|\buhd\b|hevc|[xh]\.?265|10.?bit|\bhdr\b|dolby.?vision|\bdv\b/i.test(n || '') && !/\.(mp4|m4v|webm)$/i.test(n || '');
const isDirect = n => /\.(mp4|m4v|webm)$/i.test(n || ''), isH264 = n => /x\.?264|h\.?264|\bavc\b/i.test(n || '');
function vlcLink(url, title, at){
  if(IS_IOS) return 'vlc-x-callback://x-callback-url/stream?url=' + encodeURIComponent(url);
  if(IS_ANDROID) return `intent://${url.replace(/^https?:\/\//, '')}#Intent;scheme=https;type=video/*;package=org.videolan.vlc;S.title=${encodeURIComponent(title)}${at > 20 ? ';l.position=' + Math.floor(at * 1000) : ''};end`;
  return url;
}
const v = $('#vid');
let pl = null, hideT;
function showTop(){ $('#ptop').classList.remove('hide'); clearTimeout(hideT); hideT = setTimeout(() => { if(!v.paused) $('#ptop').classList.add('hide'); }, 3200); }
$('#player').addEventListener('pointermove', showTop); $('#player').addEventListener('touchstart', showTop, { passive:true });
v.addEventListener('pause', showTop);

async function play(o, fresh){
  if(NATIVE) return nativePlay(o);
  const key = o.f.tid + '|' + o.f.path, full = o.title + (o.label ? ' · ' + o.label : '');
  if(pl) stopPlayer(true);
  pl = { ...o, key, full, busy:false, finished:false, lastSave:0 };
  const me = pl;
  document.body.classList.add('playing');
  $('#ptitle').textContent = full; $('#pnext').classList.remove('show');
  $('#pmsg').innerHTML = '<div class="dots"></div><br>Getting the stream'; $('#pmsg').style.display = '';
  v.removeAttribute('src'); v.load();
  if(!layers.length || layers[layers.length - 1].name !== 'player') pushLayer('player', () => stopPlayer());
  showTop();
  let link = o.f.link, s;
  try{
    if(!link){ const fs = await files(o.f.tid); const f = fs.find(x => x.path === o.f.path); if(!f) throw new Error('This file is no longer in your Real-Debrid account.'); link = f.link; }
    s = await stream(link, fresh);
  }catch(e){ if(pl === me) $('#pmsg').textContent = e.message.startsWith('rd') || ['nokey', 'badkey', 'blocked'].includes(e.message) ? errMsg(e) : e.message; return; }
  if(pl !== me) return;
  me.link = link; me.s = s;
  const start = prog[key] && prog[key].t > 20 ? prog[key].t : 0;
  me.start = start;
  const vlc = vlcLink(s.url, full, start);
  $('#pvlc').href = vlc;
  $('#pvlc').onclick = e => { if(IS_IOS){ e.preventDefault(); toVLC(me); } else saveNow(); };
  if((IS_ANDROID || IS_IOS) && (store.get(K_VLC, false) || needsVLC(s.name))){
    if(IS_IOS){ askVLC(me, needsVLC(s.name) ? 'This file plays best in VLC.' : 'Lumen is set to open videos in VLC.', true); return; }
    $('#pmsg').innerHTML = `Opening in VLC${start ? ' at ' + clock(start) : ''}…<br><small style="font-size:12px">${esc(s.name || '')}</small>`;
    location.href = vlc; return;
  }
  startHere(me);
}
// Safari can't open MKV, AVI or WMV files at all, so on iPad and iPhone those go straight to Real-Debrid's converted stream
const noSafari = n => IS_IOS && /\.(mkv|avi|wmv)$/i.test(n || '');
const DEV = /iPhone/.test(navigator.userAgent) ? 'iPhone' : 'iPad';
async function startHere(me){
  const s = me.s;
  const hlsOk = !!v.canPlayType('application/vnd.apple.mpegurl');
  me.srcs = (isDirect(s.name) || (isH264(s.name) && !noSafari(s.name))) ? [s.url] : [];
  me.tried = new Set();
  if(!me.srcs.length){
    if(IS_IOS){ $('#pmsg').style.display = ''; $('#pmsg').innerHTML = `<div class="dots"></div><br>Getting a version your ${DEV} can play<br><small style="font-size:12px">${esc(s.name || '')}</small>`; }
    const tc = await transcode(s); if(pl !== me) return;
    me.srcs = [hlsOk ? tc.hls : null, tc.mp4, s.url].filter(Boolean);
  }
  nextSrc();
}

/* iPad and iPhone: VLC there starts from the beginning and can't tell Lumen where you stopped,
   so Lumen asks before it goes, says so if VLC didn't open, and asks again when you come back */
const VLC_STORE = 'https://apps.apple.com/app/vlc-media-player/id650377962';
function pcard(title, text, btns){
  const c = $('#pcard');
  if(!title){ c.classList.remove('show'); c.innerHTML = ''; return; }
  c.innerHTML = `<div class="pc glass"><b>${esc(title)}</b>${text ? `<p>${esc(text)}</p>` : ''}<div class="pr">${btns.map((b, i) =>
    b.href ? `<a class="pill glass press${i ? '' : ' on'}" data-i="${i}" href="${esc(b.href)}" target="_blank" rel="noopener">${esc(b.label)}</a>`
           : `<button class="pill glass press${i ? '' : ' on'}" data-i="${i}">${esc(b.label)}</button>`).join('')}</div></div>`;
  c.querySelectorAll('[data-i]').forEach(el => el.addEventListener('click', e => { const b = btns[+el.dataset.i]; if(b.go){ e.preventDefault(); b.go(); } }));
  c.classList.add('show'); $('#pmsg').style.display = 'none';
}
const resumeNote = at => at > 20 ? ` VLC starts from the beginning, and you were at ${clock(at)}.` : '';
const here = me => v.currentTime > 1 ? v.currentTime : (me.start || 0);
function askVLC(me, why, canTry){
  pcard('Open in VLC?', why + resumeNote(here(me)), [
    { label:'Open in VLC', go:() => toVLC(me) },
    canTry ? { label:'Try here', go:() => tryHere(me) } : { label:'Close', go:() => { pcard(); back(); } }]);
}
function toVLC(me){
  if(pl !== me || !me.s) return;
  saveNow();
  const at = here(me);
  pcard(); v.pause();
  me.vlc = { at, left:false };
  location.href = vlcLink(me.s.url, me.full, at);
  setTimeout(() => {
    if(pl !== me || !me.vlc || me.vlc.left || document.hidden) return;
    me.vlc = null;
    pcard("VLC didn't open", `It may not be installed on this ${DEV}.`, [
      { label:'Get VLC', href:VLC_STORE },
      me.failed ? { label:'Close', go:() => { pcard(); back(); } } : { label:'Try here', go:() => tryHere(me) }]);
  }, 3000);
}
function tryHere(me){
  if(pl !== me) return;
  pcard(); me.vlc = null;
  $('#pmsg').style.display = ''; $('#pmsg').innerHTML = '<div class="dots"></div><br>Getting the stream';
  startHere(me);
}
document.addEventListener('visibilitychange', () => {
  const me = pl; if(!IS_IOS || !me || !me.vlc) return;
  if(document.hidden){ me.vlc.left = true; pcard(); return; }
  if(!me.vlc.left) return;
  const at = me.vlc.at; me.vlc = null;
  pcard('Back from VLC', me.full, [
    { label:'Finished it', go:() => {
      pcard(); me.finished = true;
      finishEp(me.key, webSeq(me), (v.duration && isFinite(v.duration)) ? v.duration : ((prog[me.key] && prog[me.key].d) || 0), me);
      saveProg(); toast('Marked as watched'); back(); } },
    { label:at > 20 ? 'Keep ' + clock(at) : 'Not finished', go:() => { pcard(); back(); } }]);
});
async function nextSrc(why){
  const me = pl; if(!me || me.busy) return; me.busy = true;
  if(!me.srcs.length && me.s && !me.s.tc){ const tc = await transcode(me.s); [v.canPlayType('application/vnd.apple.mpegurl') ? tc.hls : null, tc.mp4].filter(x => x && !me.tried.has(x)).forEach(x => me.srcs.push(x)); }
  if(pl !== me) return;
  const src = me.srcs.shift();
  if(!src){
    me.busy = false;
    if(!me.retried && Date.now() - me.s.at > 10000){ me.retried = true; delete linkMem[me.link]; return play(me, true); }   // link may have expired
    if(IS_IOS){ me.failed = true; askVLC(me, why || "This file can't play here.", false); return; }
    $('#pmsg').style.display = ''; $('#pmsg').innerHTML = esc(why || "This file can't play here.") + '<br><br>Tap VLC at the top to open it there.';
    if(IS_ANDROID){ saveNow(); location.href = vlcLink(me.s.url, me.full, v.currentTime || me.start); }
    return;
  }
  me.tried.add(src);
  const at = v.currentTime > 1 ? v.currentTime : me.start;
  v.src = src;
  v.addEventListener('loadedmetadata', () => { if(at) try{ v.currentTime = at; }catch(e){} }, { once:true });
  v.play().catch(() => {});
  me.busy = false;
}
v.addEventListener('playing', () => {
  $('#pmsg').style.display = 'none'; showTop();
  setTimeout(() => { if(pl && !v.paused && v.readyState >= 2 && !v.videoWidth) nextSrc("This browser can't show this video's picture."); }, 2500);
});
v.addEventListener('error', () => { if(pl && v.getAttribute('src')) nextSrc("This file's format can't play in the browser."); });
// the show's episodes in order, for finishEp
const webSeq = me => (me.all || []).filter(y => y.ep).map(y => ({ key:y.tid + '|' + y.path, tid:y.tid, link:y.link, label:y.ep.s ? `S${y.ep.s} E${y.ep.e}` : '' }));
function saveNow(){
  const me = pl; if(!me || me.finished || !v.duration || !isFinite(v.duration) || v.currentTime < 5) return;
  prog[me.key] = { t:v.currentTime, d:v.duration, at:Date.now(), tid:me.f.tid, id:me.id, title:me.title, name:me.title, label:me.label || '', link:me.link, poster:me.poster || null };
  saveProg();
}
v.addEventListener('timeupdate', () => {
  const me = pl; if(!me || !v.duration || !isFinite(v.duration)) return;
  if(!me.finished && v.currentTime / v.duration >= 0.92){ me.finished = true; finishEp(me.key, webSeq(me), v.duration, me); saveProg(); }
  if(me.next && v.duration - v.currentTime < Math.max(60, v.duration * .04)) $('#pnext').classList.add('show');
  if(Date.now() - me.lastSave > 5000){ me.lastSave = Date.now(); saveNow(); }
});
v.addEventListener('pause', saveNow);
v.addEventListener('ended', () => { if(pl && pl.next) $('#pnext').classList.add('show'); });
addEventListener('pagehide', saveNow);
document.addEventListener('visibilitychange', () => { if(document.hidden) saveNow(); });
function stopPlayer(keepLayer){
  saveNow(); v.pause(); v.removeAttribute('src'); v.load();
  if(pl) pl.vlc = null;
  pcard();
  pl = null; document.body.classList.remove('playing');
  if(!keepLayer){ refresh(); }
}
$('#pclose').onclick = back;
$('#pnext').onclick = () => { const n = pl && pl.next; if(n){ saveNow(); n(); } };

/* ================= native player (Android app) ================= */
const K_INPL = P + 'inplayer';
let launching = 0;
// Rotten Tomatoes critics score through OMDb (free key in Settings); cached for a week
async function rtScore(tt){
  const key = store.get(K_OMDB, ''); if(!key || !tt) return null;
  const k = P + 'rt.' + tt, c = store.get(k, null);
  if(c && Date.now() - c.at < 7 * 864e5) return c.v;
  try {
    const r = await fetch(`https://www.omdbapi.com/?apikey=${encodeURIComponent(key)}&i=${encodeURIComponent(tt)}`); const j = await r.json();
    const v = ((j.Ratings || []).find(x => x.Source === 'Rotten Tomatoes') || {}).Value || null;
    store.set(k, { at:Date.now(), v }); return v;
  } catch(e){ return null; }
}
async function castInfo(o){
  const t = titleById(o.id); if(!t) return { art:o.poster ? IMG + 'w780' + o.poster : '' };
  const d = await details(t).catch(() => null);
  const art = d && (d.art || d.backdrop) ? IMG + 'w1280' + (d.art || d.backdrop) : t.poster ? IMG + 'w780' + t.poster : '';
  let sub = t.year ? String(t.year) : '', names = {};
  if(t.tv && t.tid && o.ep && o.ep.s){
    const sns = [...new Set([o.ep.s, ...(o.queue || []).map(x => x.ep && x.ep.s).filter(Boolean)])].slice(0, 3);
    (await Promise.all(sns.map(sn => seasonEps(t.tid, sn).catch(() => ({}))))).forEach((eps, i) => Object.entries(eps || {}).forEach(([e, m]) => { if(m.name) names[sns[i] + ':' + e] = m.name; }));
    sub = names[o.ep.s + ':' + o.ep.e] || '';
  }
  // for the TV's loading screen: the wide backdrop, the title logo, and a movie's description
  // the TV's title lines: year, IMDb, Rotten Tomatoes, director, the main cast
  let tvMeta = null;
  if(d){
    const [im, rt] = await Promise.all([d.imdb ? imdbRating(d.imdb, t.tv).catch(() => null) : null, d.imdb ? rtScore(d.imdb) : null]);
    tvMeta = { year:t.year || '', imdb:im ? im.toFixed(1) : '', rt:rt || '', dir:d.dir || [], cast:(d.cast || []).slice(0, 3), tv:!!t.tv };
  }
  const tvArt = d && d.backdrop ? IMG + 'w1280' + d.backdrop : '', tvLogo = d && d.logo ? IMG + 'w500' + d.logo : '', tvOv = d && !t.tv ? (d.overview || '').slice(0, 320) : '';
  // for the TV's idle screen: wide artwork from up to 24 titles in the library (from what's already been looked up)
  const idle = titles().map(x => { const c = store.get(P + 'd.' + x.id, null); return c && c.backdrop ? { a:IMG + 'w1280' + c.backdrop, t:x.title || '' } : null; })
    .filter(Boolean).sort(() => Math.random() - .5).slice(0, 24);
  return { art, sub, names, tvArt, tvLogo, tvOv, tvMeta, idle };
}
// every episode of the show for the player's All episodes row: name, small still and runtime from TMDB (cached), watched or not
async function allEps(o){
  const t = titleById(o.id), list = (o.all || []).filter(y => y.ep && y.ep.s);
  if(!list.length) return null;
  const meta = {};
  if(t && t.tid){
    const sns = [...new Set(list.map(y => y.ep.s))].slice(0, 30);
    await Promise.race([
      Promise.all(sns.map(sn => seasonEps(t.tid, sn).then(eps => Object.entries(eps || {}).forEach(([e, m]) => meta[sn + ':' + e] = m)).catch(() => {}))),
      new Promise(r => setTimeout(r, 1500))]);
  }
  return list.map(x => { const k = x.tid + '|' + x.path, m = meta[x.ep.s + ':' + x.ep.e] || {};
    return { link:x.link, key:k, tid:x.tid, s:x.ep.s, e:x.ep.e, label:`S${x.ep.s} E${x.ep.e}`, url:'',
      startMs:prog[k] && prog[k].t > 20 ? Math.floor(prog[k].t * 1000) : 0,
      name:m.name || '', still:m.still ? IMG + 'w300' + m.still : '', rt:m.rt || 0, ov:(m.ov || '').slice(0, 320), w:!!done[k] }; });
}
function showVeil(o){
  const v = $('#veil'), t = titleById(o.id), d = t && store.get(P + 'd.' + t.id, null);
  const art = d && d.backdrop ? IMG + 'w780' + d.backdrop : o.poster ? poster(o.poster, 'w500') : '';
  $('i', v).style.backgroundImage = art ? `url('${art}')` : 'none';
  const b = v.querySelector('b, img'), lg = d && d.logo ? IMG + 'w500' + d.logo : '';
  b.outerHTML = lg ? `<img src="${lg}" alt="">` : `<b>${esc(o.title || '')}</b>`;
  v.classList.add('on');
}
function hideVeil(){ $('#veil').classList.remove('on'); }
async function nativePlay(o, retry = false){
  if(!retry && Date.now() - launching < 4000) return;   // ignore a double tap
  launching = Date.now();
  if(!retry) showVeil(o);
  const castP = castInfo(o).catch(() => ({})), veilAt = Date.now();   // the TV's info is fetched alongside, not before
  try{ const { next, ...keep } = o; store.set(K_CASTO, keep); }catch(e){}
  const key = o.f.tid + '|' + o.f.path, full = o.title + (o.label ? ' · ' + o.label : '');
  try{
    let link = o.f.link;
    if(!link){ const f = (await files(o.f.tid)).find(x => x.path === o.f.path); if(!f) throw new Error('This file is no longer in your Real-Debrid account.'); link = f.link; }
    const s = await stream(link, retry);
    const remembered = !retry && Date.now() - s.at > 10000;
    const startT = !o.fromStart && prog[key] && prog[key].t > 20 ? prog[key].t : 0;
    const queue = (o.queue || []).map(x => { const k = x.tid + '|' + x.path;
      return { link:x.link, key:k, tid:x.tid, s:x.ep.s, e:x.ep.e, label:`S${x.ep.s} E${x.ep.e}`, url:'', startMs:prog[k] && prog[k].t > 20 ? Math.floor(prog[k].t * 1000) : 0 }; });
    // what a Chromecast shows while loading and paused: wide art, plus the episode name (or the year)
    const cast = await Promise.race([castP, new Promise(r => setTimeout(() => r({}), 500))]).catch(() => ({}));   // usually cached: never hold the player up
    await new Promise(r => setTimeout(r, Math.max(0, 300 - (Date.now() - veilAt))));   // let the dim finish first
    queue.forEach(q => { q.name = cast.names && cast.names[q.s + ':' + q.e] || ''; });
    const eps = o.tv ? await allEps(o).catch(() => null) : null, epIndex = eps ? eps.findIndex(x => x.key === key) : -1;
    const opts = { ...playerPrefs(), castArt:cast.art || '', castSub:cast.sub || '', tvArt:cast.tvArt || '', tvLogo:cast.tvLogo || '', tvOv:cast.tvOv || '', tvMeta:cast.tvMeta ? JSON.stringify(cast.tvMeta) : '', tvIdle:cast.idle && cast.idle.length ? JSON.stringify(cast.idle) : '', url:s.url, title:full, startMs:Math.floor(startT * 1000), key, rdToken:store.get(K_RD, ''), rdId:s.id || '', light:getComputedStyle(document.documentElement).getPropertyValue('--lc').trim() || '255,255,255' };
    if(o.tv) Object.assign(opts, { show:o.title, tmdbId:+o.tmdbId || 0, season:o.ep ? +o.ep.s : 0, episode:o.ep ? +o.ep.e : 0,
      queue:JSON.stringify(queue), rdToken:store.get(K_RD, ''), autoplay:store.get(K_PL_AUTO, true) });
    if(eps && epIndex >= 0) Object.assign(opts, { episodes:JSON.stringify(eps), epIndex });
    const ctx = { key, tid:o.f.tid, link, o:{ id:o.id, title:o.title, label:o.label || '', poster:o.poster || null }, queue:eps && epIndex >= 0 ? eps : queue, at:Date.now() };
    store.set(K_INPL, ctx);
    let r;
    try{ r = await callNative('RCPlayer', 'play', opts); }
    catch(e){ store.set(K_INPL, null); toast('Could not open the player'); return; }
    finally{ setTimeout(hideVeil, 350); }
    if(r.error && remembered && (!r.lastKey || r.lastKey === key)){ delete linkMem[link]; launching = 0; return nativePlay({ ...o, f:{ ...o.f, link } }, true); }
    if(r.error) toast(r.error === 'NEXT_EPISODE_UNAVAILABLE' ? "Couldn't load the next episode" : "The player couldn't play this file");
    applyResult(r, ctx);
  }catch(e){ toast(e.message && e.message.startsWith('This file') ? e.message : errMsg(e)); }
  finally{ launching = 0; if(!retry) setTimeout(hideVeil, 350); }
}
// what the player reports when it closes: episodes it finished on its own, and where you stopped
function applyResult(r, ctx){
  const byKey = {}; (ctx.queue || []).forEach(q => byKey[q.key] = q);
  // the episodes in order, with the one that was opened (the short queue starts after it)
  const seq = ctx.o && ctx.queue && ctx.queue.length ? (byKey[ctx.key] ? ctx.queue : [{ key:ctx.key, tid:ctx.tid, link:ctx.link, label:ctx.o.label }, ...ctx.queue]) : null;
  let played = r.played; if(typeof played === 'string'){ try{ played = JSON.parse(played); }catch(e){ played = []; } }
  // episodes finished in the player count as watched; ones left part-way (picked another from All episodes) keep their spot
  (Array.isArray(played) ? played : []).forEach(x => {
    if(!x || !x.key) return;
    if(x.finished){ finishEp(x.key, seq, x.durationMs / 1000, ctx.o); return; }
    const q = byKey[x.key] || (x.key === ctx.key ? { tid:ctx.tid, link:ctx.link, label:ctx.o.label } : null);
    if(q && x.positionMs > 5000 && x.durationMs > 0 && x.positionMs / x.durationMs < 0.92)
      prog[x.key] = { t:x.positionMs / 1000, d:x.durationMs / 1000, at:Date.now(), tid:q.tid, id:ctx.o.id, title:ctx.o.title, name:ctx.o.title, label:q.label, link:q.link, poster:ctx.o.poster };
  });
  let key = ctx.key, tid = ctx.tid, link = ctx.link, label = ctx.o.label;
  if(r.lastKey && r.lastKey !== key && byKey[r.lastKey]){ const q = byKey[r.lastKey]; key = q.key; tid = q.tid; link = q.link; label = q.label; }
  const t = (r.positionMs || 0) / 1000, d = (r.durationMs || 0) / 1000;
  if(d > 0){
    if(r.finished || r.ended || t / d >= 0.92) finishEp(key, seq, d, ctx.o);
    else if(t > 5) prog[key] = { t, d, at:Date.now(), tid, id:ctx.o.id, title:ctx.o.title, name:ctx.o.title, label, link, poster:ctx.o.poster };
  }
  saveProg(); store.set(K_INPL, null); callNative('RCPlayer', 'clearSaved', {}).catch(() => {});
  refresh();
}
// the player wrote its spot down but the app was closed before it could report back
async function recoverSpot(){
  if(!NATIVE || launching) return;
  const ctx = store.get(K_INPL, null); if(!ctx || !ctx.key) return;
  if(Date.now() - (ctx.at || 0) > 14 * 864e5){ store.set(K_INPL, null); return; }
  let r; try{ r = await callNative('RCPlayer', 'saved', {}); }catch(e){ return; }
  if(launching) return;
  if(!r || !r.lastKey || !r.durationMs){ store.set(K_INPL, null); return; }
  if(r.at && r.at < ctx.at - 60000) return;
  applyResult(r, ctx);
}
/* "On the TV" island: shows while the TV is playing something from Lumen; tap it to bring back the remote */
const K_CASTO = P + 'casto';
const ISL_PAUSE = '<svg viewBox="0 0 24 24"><rect x="6" y="5" width="4" height="14" rx="1.2"/><rect x="14" y="5" width="4" height="14" rx="1.2"/></svg>', ISL_PLAY = '<svg viewBox="0 0 24 24"><path d="M7.5 4.5v15l12-7.5z"/></svg>';
let isl = null, islHeld = 0;
function islDraw(){
  const on = !!(isl && isl.on && isl.media);
  document.body.classList.toggle('isl-on', on);
  if(!on) return;
  const el = $('#isl');
  el.querySelector('b').textContent = isl.title || 'On the TV';
  el.querySelector('.bar i').style.width = (isl.durMs > 0 ? Math.min(100, isl.posMs / isl.durMs * 100) : 0) + '%';
  const pp = el.querySelector('.pp'); if(pp.dataset.on !== String(!!isl.playing)){ pp.dataset.on = String(!!isl.playing); pp.innerHTML = isl.playing ? ISL_PAUSE : ISL_PLAY; pp.setAttribute('aria-label', isl.playing ? 'Pause' : 'Play'); }
  el.classList.toggle('paused', !isl.playing);
}
async function islPoll(){
  if(!NATIVE || document.hidden || launching){ if(launching && isl){ isl = null; islDraw(); } return; }
  try{ const r = await callNative('RCPlayer', 'castNow', {}); if(launching) return;
    if(Date.now() - islHeld < 1500 && isl && r) r.playing = isl.playing;   // just tapped pause: don't flick back
    isl = r; islDraw(); }catch(e){}
}
// the TV's episode may have moved on from the one that was opened: find it in that show's episodes
function islOpen(){
  const key = isl && isl.key, o = store.get(K_CASTO, null);
  if(o && o.f && key && o.f.tid + '|' + o.f.path !== key && Array.isArray(o.all)){
    const i = o.all.findIndex(x => x.tid + '|' + x.path === key), x = o.all[i];
    if(x) return nativePlay({ ...o, f:x, label:x.ep && x.ep.s ? `S${x.ep.s} E${x.ep.e}` : '', ep:x.ep, queue:o.all.slice(i + 1, i + 41).filter(y => y.ep && y.ep.s) });
  }
  if(o && o.f) return nativePlay(o);
  if(key && prog[key]) return resume(key);
  toast('Open it from your library to get the remote');
}
if(NATIVE){
  $('#isl').onclick = e => {
    if(e.target.closest('.pp')){ e.stopPropagation(); if(!isl) return; isl.playing = !isl.playing; islHeld = Date.now(); islDraw(); callNative('RCPlayer', 'castToggle', {}).catch(() => {}); return; }
    islOpen();
  };
  // every second while a TV is connected; otherwise only when the app tells us a TV joined, when coming back to the app,
  // and a slow 30-second safety check (the old every-5-seconds check woke the native side for nothing)
  let islLast = 0, islHear = false;
  const islTick = () => { islLast = Date.now(); islPoll(); };
  setInterval(() => { if((isl && isl.on) || Date.now() - islLast >= (islHear ? 30000 : 5000)) islTick(); }, 1000); islTick();
  document.addEventListener('visibilitychange', () => { if(!document.hidden) islTick(); });
  try{ const C = window.Capacitor || {}, Pl = (C.Plugins && C.Plugins.RCPlayer) || (C.registerPlugin && C.registerPlugin('RCPlayer'));
    if(Pl && Pl.addListener) Promise.resolve(Pl.addListener('castState', () => islTick())).then(() => { islHear = true; }).catch(() => {}); }catch(e){}
}
if(NATIVE){ setTimeout(recoverSpot, 1500); document.addEventListener('visibilitychange', () => { if(!document.hidden) setTimeout(recoverSpot, 1500); }); }
// app version, with an Update button when a newer build is out
let updating = false;
function fillVersion(){
  const box = $('#appver'); if(!box || updating) return;
  const newer = latestBuild > APP_BUILD;
  // always there: "Update to N" when a newer build is out, otherwise "Check for updates"
  box.innerHTML = `<button class="play acc glass press" id="updbtn">${newer ? 'Update to version ' + latestBuild : 'Check for updates'}</button>`;
  if(!newer){ const b = $('#updbtn'); b.onclick = async () => {
    b.disabled = true; b.classList.add('busy'); b.textContent = 'Checking…';
    updating = true; await checkForUpdate(); updating = false; if(latestBuild > APP_BUILD) return fillVersion();
    b.classList.remove('busy'); b.textContent = latestBuild ? 'Up to date' : 'Couldn\'t check'; if(!latestBuild && updErr) toast('Update check failed: ' + updErr); setTimeout(() => { if(b.isConnected) fillVersion(); }, 1800); };
    return; }
  const btn = $('#updbtn'); if(!btn) return;
  btn.onclick = async () => {
    const url = REL + 'lumen.apk?v=' + latestBuild;
    btn.disabled = true; btn.classList.add('busy'); btn.textContent = 'Downloading…'; updating = true;
    const C = window.Capacitor || {}, Pl = (C.Plugins && C.Plugins.RCUpdate) || (C.registerPlugin && C.registerPlugin('RCUpdate'));
    let h = null;
    try{ if(Pl && Pl.addListener) h = await Pl.addListener('progress', e => { btn.textContent = e.pct >= 0 ? `Downloading… ${e.pct}%` : `Downloading… ${e.mb} MB`; }); }catch(e){}
    try{
      const r = await callNative('RCUpdate', 'install', { url });
      if(r && r.needsPermission){ toast('Turn on "Allow from this source", come back, then tap Update again'); btn.textContent = 'Update to ' + latestBuild; btn.disabled = false; }
      else btn.textContent = 'Installing…';
    }catch(e){ toast(((e && e.message) || 'Update failed') + '. You can download it in the browser instead.'); btn.textContent = 'Download in browser'; btn.disabled = false; btn.onclick = () => callNative('RCUpdate', 'openInBrowser', { url }).catch(() => { location.href = url; }); }
    finally{ updating = false; btn.classList.remove('busy'); h && h.remove && h.remove(); }
  };
}

