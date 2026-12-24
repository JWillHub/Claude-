'use strict';
// Lumen: library and Watching tabs, pull to sync. Loaded in order by index.html; all files share one global scope.
/* ================= library ================= */
let libSig = '';
function drawLib(quiet){
  const kind = store.get(K_KIND, 'all'), sort = store.get(K_SORT, 'added');
  let list = titles();
  $('#libn').textContent = list.length ? list.length : '';
  if(kind !== 'all') list = list.filter(t => kind === 'tv' ? t.tv : !t.tv);
  list.sort(sort === 'az' ? (a, b) => a.title.localeCompare(b.title, undefined, { numeric:true })
    : sort === 'watched' ? ((lw = new Map(list.map(t => [t, lastWatched(t)]))) => (a, b) => lw.get(b) - lw.get(a) || b.added.localeCompare(a.added))()
    : (a, b) => b.added.localeCompare(a.added));
  const SORTS = { added:'Recent', watched:'Watched', az:'A–Z' };
  const b = $('#libbody');
  const key = store.get(K_RD, '');
  const pr = list.map(progOf);   // each title's progress, worked out once for the check below and the tiles
  const sig = [kind, sort, list.map((t, i) => t.id + ':' + (pr[i] ? Math.round(pr[i].t) : '')).join(','), key ? 1 : 0, !list.length && syncing ? 1 : 0].join('|');
  if(quiet && sig === libSig) return;           // nothing changed: leave the grid alone
  libSig = sig;
  b.classList.toggle('quiet', !!quiet);
  b.innerHTML = `<div class="ctrls"><div class="seg glass">${[['all', 'All'], ['movie', 'Films'], ['tv', 'Shows']].map(([k, l]) => `<button data-k="${k}" class="${k === kind ? 'on' : ''}">${l}</button>`).join('')}</div>
    <button class="sortb glass press" id="sortb"><svg class="ico" viewBox="0 0 24 24"><path d="M7 5v14M4 16l3 3 3-3M17 19V5M14 8l3-3 3 3"/></svg>${SORTS[sort]}</button></div>
    ${!key ? '<div class="empty">Add your Real-Debrid token in Settings and your library appears here.</div>'
      : !list.length ? `<div class="empty">${syncing ? 'Reading your library…' : 'Nothing here yet.'}</div>`
      : `<div class="pg">${list.map((t, i) => { const p = pr[i];
        return `<button class="pt press" data-id="${esc(t.id)}" style="animation-delay:${Math.min(i, 15) * 20}ms"><div class="pf">${t.poster ? `<img src="${poster(t.poster)}" alt="" loading="lazy" decoding="async">` : `<div class="np">${esc(t.title)}</div>`}${p ? `<div class="pb"><i style="width:${(p.t / p.d * 100).toFixed(1)}%"></i></div>` : ''}</div></button>`; }).join('')}</div>`}`;
  $$('.seg button', b).forEach(x => x.onclick = () => { store.set(K_KIND, x.dataset.k); drawLib(); });
  $('#sortb').onclick = () => { const ks = Object.keys(SORTS); store.set(K_SORT, ks[(ks.indexOf(sort) + 1) % ks.length]); drawLib(); };
}
// taps and holds on library posters, handled once for the whole grid
$('#libbody').addEventListener('click', e => { const x = e.target.closest('.pt'); if(x) openTitle(x.dataset.id, $('.pf', x)); });
holdIn($('#libbody'), '.pt', x => { const t = titleById(x.dataset.id); if(t) titleActions(t, $('.pf', x)); });
/* ================= watching ================= */
/* Android home screen widget: the same list as Watching (one per show, newest first), up to four, sent to the
   native widget whenever progress is saved. Tapping one on the home screen opens Lumen and resumes it. */
let widgetT = 0;
const widgetArt = new Set();
function widgetSoon(){ if(!NATIVE) return; clearTimeout(widgetT); widgetT = setTimeout(widgetPush, 1200); }
function widgetPush(){
  if(!NATIVE) return;
  const tFor = titleOfTor, seen = new Set(), items = [];
  Object.entries(prog).sort((a, c) => c[1].at - a[1].at).forEach(([k, p]) => {
    const t = tFor(p.tid), g = t ? 't:' + t.id : 'f:' + k;
    if(seen.has(g) || items.length >= 4) return;
    seen.add(g);
    const d = t && store.get(P + 'd.' + t.id, null);
    if(t && !(d && d.backdrop) && !widgetArt.has(t.id)){ widgetArt.add(t.id); details(t).then(x => { if(x && x.backdrop) widgetSoon(); }).catch(() => {}); }
    const art = d && d.backdrop ? IMG + 'w780' + d.backdrop : poster(p.poster || (t && t.poster), 'w342');
    const what = (p.label || '').split(' · ')[0] || (t && t.year ? String(t.year) : '');
    items.push({ k, title:t ? t.title : p.name || p.title || '', sub:[what, p.t ? left(p) : 'Up next'].filter(Boolean).join(' · '),
      pct:p.d > 0 ? Math.min(1, p.t / p.d) : 0, art });
  });
  const accent = getComputedStyle(document.documentElement).getPropertyValue('--lc').trim();
  callNative('RCWidget', 'update', { items, accent }).catch(() => {});
}
const wantArt = new Set();
// Watching, "cinema" layout: the show in focus fills the top of the screen with its backdrop, title and Resume;
// everything else in progress sits in a sideways row below. Tapping a card brings it up top; its play button resumes it.
let watchFocus = null;
function drawWatch(){
  const b = $('#watchbody'), sheet = $('#watch');
  const tFor = titleOfTor;
  // one entry per show: only the most recently played episode
  const showOf = (k, p) => { const t = tFor(p.tid); return t ? 't:' + t.id : 'f:' + k; };
  const seenShow = new Set(), inProg = [];
  Object.entries(prog).sort((a, c) => c[1].at - a[1].at).forEach(([k, p]) => { const g = showOf(k, p); if(!seenShow.has(g)){ seenShow.add(g); inProg.push([k, p, g]); } });
  // a title's saved details; fetch them once if they aren't saved yet, then draw again
  const det = t => {
    const d = t && store.get(P + 'd.' + t.id, null);
    if(t && !(d && d.backdrop) && !wantArt.has(t.id)){ wantArt.add(t.id); details(t).then(x => { if(x && x.backdrop && isOpen('watch')) drawWatch(); }).catch(() => {}); }
    return d;
  };
  const wArt = (t, p, size) => { const d = det(t); if(d && d.backdrop) return IMG + size + d.backdrop; const img = p.poster || (t && t.poster); return img ? poster(img, 'w780') : ''; };
  const pct = p => p.d > 0 ? Math.min(100, p.t / p.d * 100).toFixed(1) : '0';
  const lf = p => p.t ? left(p) : 'Up next';   // a finished episode's next one, not started yet
  const bg = u => u ? ` style="background-image:url('${u}')"` : '';
  const name = (t, p) => t ? t.title : p.name || p.title || '';
  sheet.classList.toggle('cine', inProg.length > 0);
  if(!inProg.length){ b.innerHTML = '<div class="empty">Nothing in progress. Anything you start playing shows up here.</div>'; return; }
  if(!inProg.some(x => x[2] === watchFocus)) watchFocus = inProg[0][2];
  const [k0, p0] = inProg.find(x => x[2] === watchFocus), t0 = tFor(p0.tid), d0 = det(t0);
  const rest = inProg.filter(x => x[2] !== watchFocus);
  const sub = p0.label || (t0 && t0.year ? String(t0.year) : '');
  b.innerHTML = `<section class="wcin" data-g="${esc(watchFocus)}"><div class="wcbg"${bg(wArt(t0, p0, 'w1280'))}></div>
    <div class="wctop"><h2>Continue watching</h2></div>
    <div class="wctx">
      ${d0 && d0.logo ? `<img class="lg" src="${IMG}w500${d0.logo}" alt="${esc(name(t0, p0))}">` : `<b>${esc(name(t0, p0))}</b>`}
      ${sub ? `<span class="s">${esc(sub)}</span>` : ''}
      ${p0.t ? `<span class="row"><span class="wbar"><i style="width:${pct(p0)}%"></i></span><em>${esc(lf(p0))}</em></span>` : '<span class="row"><em>New episode, not started</em></span>'}
      <span class="btns"><button class="go press" aria-label="${p0.t ? 'Resume' : 'Play'}"><svg class="ring" viewBox="0 0 68 68"><circle cx="34" cy="34" r="31"/><circle class="on" cx="34" cy="34" r="31" style="stroke-dashoffset:${(194.78 * (1 - pct(p0) / 100)).toFixed(1)}"/></svg><span class="in">${PLAY}</span></button><span class="gt"><b>${p0.t ? 'Resume' : 'Play'}</b><small>${esc(p0.t ? lf(p0) : (t0 && t0.tv ? 'New episode' : 'Start the film'))}</small></span>${t0 && t0.tv ? '<button class="gl glass press" data-a="eps">Episodes</button>' : ''}${t0 ? '<button class="gl glass rd press" data-a="more" aria-label="More options"><svg viewBox="0 0 24 24"><circle cx="5" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="19" cy="12" r="1.8"/></svg></button>' : ''}</span>
    </div></section>`
    + (rest.length ? `<div class="wsh">Also watching</div><div class="wrail">${rest.map(([k, p, g], i) => { const t = tFor(p.tid);
        return `<div class="wc" data-g="${esc(g)}" style="animation-delay:${Math.min(i, 10) * 30}ms"><button class="wo press" aria-label="Show ${esc(name(t, p))}"><div class="im"${bg(wArt(t, p, 'w780'))}>${p.t ? '' : '<span class="nw">NEW</span>'}<div class="wbar"><i style="width:${pct(p)}%"></i></div></div><b>${esc(name(t, p))}</b><span>${esc([(p.label || '').split(' · ')[0], lf(p)].filter(Boolean).join(' · '))}</span></button><button class="wp" aria-label="${p.t ? 'Resume' : 'Play'} ${esc(name(t, p))}">${PLAY}</button></div>`; }).join('')}</div>` : '');
  const wtop = $('.wctop', b), shade = () => wtop.classList.toggle('sc', b.scrollTop > 6);
  b.onscroll = shade; shade();
  $('.go', b).onclick = () => resume(k0); $('.gt', b).onclick = () => resume(k0);
  const eps = $('[data-a="eps"]', b); if(eps) eps.onclick = () => openTitle(t0.id);
  const more = $('[data-a="more"]', b); if(more) more.onclick = () => titleActions(t0, $('.wcin', b));
  $$('.wc', b).forEach(c => {
    const g = c.dataset.g, [k, p] = inProg.find(x => x[2] === g), t = tFor(p.tid), o = $('.wo', c);
    o.onclick = () => { watchFocus = g; drawWatch(); b.scrollTo({ top:0, behavior:'smooth' }); };
    $('.wp', c).onclick = () => resume(k);
    if(t) holdable(o, () => titleActions(t, $('.im', c)));
  });
}

function syncNow(quiet){
  const before = new Set(titles().map(t => String(t.id)));
  const ptr = $('#ptr'); ptr.classList.add('busy'); $('#libbody').classList.add('syncing'); $('#sync').classList.add('spin');
  return sync().then(() => {
    const n = titles().filter(t => !before.has(String(t.id))).length;
    if(n || !quiet) toast(n ? n + (n === 1 ? ' new title' : ' new titles') : 'Library up to date');
  }).catch(e => toast(errMsg(e))).finally(() => { ptr.classList.remove('busy'); $('#libbody').classList.remove('syncing'); });
}
$('#sync').onclick = () => syncNow();
// pull down from the top of the library to sync with Real-Debrid
(() => {
  const body = $('#libbody'), ptr = $('#ptr'); let y0 = null, pull = 0;
  body.addEventListener('touchstart', e => { y0 = body.scrollTop <= 0 && !syncing ? e.touches[0].clientY : null; pull = 0; }, { passive:true });
  body.addEventListener('touchmove', e => {
    if(y0 == null) return;
    const dy = e.touches[0].clientY - y0 - 10;   // ignore the first 10px: a tap that wobbles is still a tap
    if(dy <= 0 && !pull) return;
    if(dy <= 0 || body.scrollTop > 0){ if(pull){ pull = 0; body.style.transform = ''; ptr.style.cssText = ''; } return; }
    if(e.cancelable) e.preventDefault();
    pull = Math.min(110, dy * 0.45);
    body.classList.add('drag'); ptr.classList.add('drag');
    body.style.transform = `translateY(${pull}px)`;
    ptr.style.opacity = Math.min(1, pull / 60);
    ptr.style.transform = `translateY(${pull * 0.45 - 30}px) rotate(${pull * 4}deg) scale(${0.6 + Math.min(.4, pull / 150)})`;
    if((pull > 64) !== ptr.classList.contains('on')) buzz(pull > 64 ? 10 : 4);
    ptr.classList.toggle('on', pull > 64);
  }, { passive:false });
  body.addEventListener('touchend', () => {
    if(y0 == null) return; y0 = null;
    body.classList.remove('drag'); ptr.classList.remove('drag', 'on'); body.style.transform = ''; ptr.style.cssText = '';
    if(pull > 64) syncNow();
    pull = 0;
  });
})();

