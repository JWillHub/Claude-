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
function drawWatch(){
  const b = $('#watchbody');
  const tFor = titleOfTor;
  // one row per show: only the most recently played episode
  const showOf = (k, p) => { const t = tFor(p.tid); return t ? 't:' + t.id : 'f:' + k; };
  const seenShow = new Set(), inProg = [];
  Object.entries(prog).sort((a, c) => c[1].at - a[1].at).forEach(([k, p]) => { const g = showOf(k, p); if(!seenShow.has(g)){ seenShow.add(g); inProg.push([k, p, g]); } });
  // a title's wide backdrop (from its saved details), else its poster; fetch the details once if they aren't saved yet
  const wArt = (t, p) => {
    const d = t && store.get(P + 'd.' + t.id, null);
    if(d && d.backdrop) return IMG + 'w780' + d.backdrop;
    if(t && !wantArt.has(t.id)){ wantArt.add(t.id); details(t).then(x => { if(x && x.backdrop && isOpen('watch')) drawWatch(); }).catch(() => {}); }
    const img = p.poster || (t && t.poster); return img ? poster(img, 'w342') : '';
  };
  const pct = p => p.d > 0 ? Math.min(100, p.t / p.d * 100).toFixed(1) : '0';
  const lf = p => p.t ? left(p) : 'Up next';   // a finished episode's next one, not started yet
  const bg = u => u ? ` style="background-image:url('${u}')"` : '';
  if(!inProg.length){ b.innerHTML = '<div class="empty">Nothing in progress. Anything you start playing shows up here.</div>'; return; }
  const [[k0, p0, g0], ...rest] = inProg, t0 = tFor(p0.tid);
  b.innerHTML = `<div class="sw" data-g="${esc(g0)}"><div class="swx">Remove</div><button class="wr wh press" data-k="${esc(k0)}"${bg(wArt(t0, p0))}><span class="k">Pick up where you left off</span><span class="pp">${PLAY}</span><span class="tx"><b>${esc(t0 ? t0.title : p0.name || p0.title)}</b><span class="s">${esc(p0.label || (t0 && t0.year ? String(t0.year) : 'Movie'))}</span><span class="row"><span class="wbar"><i style="width:${pct(p0)}%"></i></span><em>${esc(lf(p0))}</em></span></span></button></div>`
    + (rest.length ? `<div class="wsh">Also watching</div><div class="wg">${rest.map(([k, p], i) => { const t = tFor(p.tid);
        return `<button class="wc press" data-k="${esc(k)}" style="animation-delay:${Math.min(i, 10) * 30}ms"><div class="im"${bg(wArt(t, p))}><div class="wbar"><i style="width:${pct(p)}%"></i></div></div><b>${esc(t ? t.title : p.name || p.title)}</b><span>${esc([(p.label || '').split(' · ')[0], lf(p)].filter(Boolean).join(' · '))}</span></button>`; }).join('')}</div>` : '');
  $$('.wc', b).forEach(c => { c.onclick = () => resume(c.dataset.k); const t = tFor(prog[c.dataset.k].tid); if(t) holdable(c, () => titleActions(t, $('.im', c))); });
  if(t0) holdable($('.wh', b), () => titleActions(t0, $('.wh', b)));
  $$('.sw', b).forEach(sw => {
    const r = $('.wr', sw); let x0 = null, y0 = 0, dx = 0, on = false;
    r.onclick = e => { if(sw.dataset.moved){ delete sw.dataset.moved; e.preventDefault(); return; } resume(r.dataset.k); };
    r.addEventListener('touchstart', e => { x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; dx = 0; on = false; r.style.transition = 'none'; }, { passive:true });
    r.addEventListener('touchmove', e => {
      if(x0 == null) return;
      const mx = e.touches[0].clientX - x0, my = e.touches[0].clientY - y0;
      if(!on){ if(Math.abs(mx) < 10 && Math.abs(my) < 10) return; if(Math.abs(my) > Math.abs(mx) || mx > 0){ x0 = null; return; } on = true; }
      dx = Math.min(0, mx); r.style.transform = `translateX(${dx}px)`; sw.style.setProperty('--sx', Math.min(1, -dx / (sw.offsetWidth * .35)));
    }, { passive:true });
    const end = () => {
      if(x0 == null && !on) return; x0 = null;
      if(!on) return; sw.dataset.moved = 1; on = false;
      r.style.transition = 'transform .35s cubic-bezier(.3,1.3,.5,1)';
      if(-dx > sw.offsetWidth * .35){
        // gone: drop every in-progress entry for this show
        r.style.transition = 'transform .25s ease-in'; r.style.transform = 'translateX(-110%)';
        Object.keys(prog).forEach(k => { if(showOf(k, prog[k]) === sw.dataset.g) delete prog[k]; }); saveProg();
        sw.style.height = sw.offsetHeight + 'px';
        setTimeout(() => { sw.classList.add('gone'); sw.style.height = '0px'; }, 200);
        setTimeout(() => { sw.remove(); if(!$('.sw', b)) drawWatch(); if(typeof drawHome === 'function') try{ drawHome(); }catch(e){} }, 520);
      } else { r.style.transform = ''; sw.style.setProperty('--sx', 0); }
      setTimeout(() => delete sw.dataset.moved, 400);
    };
    r.addEventListener('touchend', end); r.addEventListener('touchcancel', end);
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

