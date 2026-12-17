'use strict';
// Lumen: title page, episodes, quick actions. Loaded in order by index.html; all files share one global scope.
/* ================= warm-up ================= */
// touching a poster fetches its details, so the title page opens complete
document.addEventListener('pointerdown', e => {
  const el = e.target.closest('[data-id]'), ci = e.target.closest('.ci');
  const t = el ? titleById(el.dataset.id) : ci && carList.length ? carList[+ci.dataset.i % carN] : null;
  if(t && !t.raw && store.get(K_TM, '')) details(t).catch(() => {});
}, { passive:true });
// opening a title gets its stream ready in the background, so Play starts right away
function warm(f){ if(f && f.link && store.get(K_RD, '')) setTimeout(() => stream(f.link).catch(() => {}), 350); }

/* ================= title page ================= */
let cur = null;
async function openTitle(id, src){
  const t = titleById(id); if(!t) return;
  cur = { t, season:null, ver:null };
  const el = $('#title'), b = $('#tbody'); b.scrollTop = 0;
  b.innerHTML = `<div class="tp2"><div class="tart" id="tart"></div><div class="tglow" id="tglow"></div>
    <button class="ibtn glass press bk" id="tback" aria-label="Back"><svg class="ico" viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg></button>
    <div class="thead"><div id="tname"><h1 class="tname">${esc(t.title)}</h1></div>
      <div class="tmeta2" id="tmeta">${esc([t.year, t.tv ? 'Series' : 'Film'].filter(Boolean).join(' · '))}</div><div id="tact"></div></div>
    <div class="tdesc" id="tdesc" hidden><p class="ov" id="tov"></p><div class="cast" id="tcast"></div></div>
    <div id="tmore"></div></div>`;
  $('#tback').onclick = back;
  b.style.setProperty('--tdim', 0);
  let dimRaf = 0;   // the picture darkens as you scroll: worked out once per frame, not on every scroll event
  b.onscroll = () => { if(!dimRaf) dimRaf = requestAnimationFrame(() => { dimRaf = 0; b.style.setProperty('--tdim', Math.min(.7, b.scrollTop / (innerHeight * .9)).toFixed(3)); }); };
  if(!el.classList.contains('open')){
    el.classList.add('open'); document.body.classList.add('tp'); coverState();
    pushLayer('title', () => { el.classList.remove('open'); document.body.classList.remove('tp'); cur = null; coverState(); document.documentElement.style.setProperty('--tamb', 'rgba(0,0,0,0)'); });
  }
  if(false){ const tg = $('#tglow'), im = new Image(); im.onload = () => { if(!cur || cur.t !== t) return; tg.style.backgroundImage = `url(${im.src})`; tg.classList.add('in'); }; im.src = poster(t.poster, 'w154'); }
  // src may be a list: the next one is tried if a picture won't load
  const art = src => { const list = [].concat(src), u = list.shift(), im = new Image();
    im.onload = () => { if(!cur || cur.t !== t) return; const a = $('#tart'); a.style.backgroundImage = `url(${u})`; a.classList.add('in'); };
    im.onerror = () => { if(list.length && cur && cur.t === t) art(list); };
    im.src = u; };
  // the poster fills the top at its natural shape (sharp, nothing cropped); the wide backdrop is only a fallback
  // textless key art at full quality (falls back to the normal poster); shown once, never swapped
  const WIDE = matchMedia('(min-width:900px) and (orientation:landscape)');
  if(t.raw || !store.get(K_TM, '')){ if(t.poster) art(poster(t.poster, 'w780')); }
  else details(t).then(d => {
    if(!d || !cur || cur.t !== t) return;
    // 1280 pixels wide is as sharp as a phone or iPad screen shows here, at a fraction of the full-size file
    const big = p => [IMG + 'w1280' + p, IMG + 'original' + p];
    if(WIDE.matches && d.backdrop) art(big(d.backdrop));   // landscape iPad: the wide picture fits the screen without cropping
    else if(d.art) art(big(d.art)); else if(t.poster) art(big(t.poster)); else if(d.backdrop) art(IMG + 'w1280' + d.backdrop);
    if(d.logo){
      const lg = new Image(); lg.className = 'tlogo' + (d.logoAr && d.logoAr < 1.6 ? ' tall' : ''); lg.alt = t.title;
      lg.onload = () => { if(!cur || cur.t !== t) return; const n = $('#tname'); n.innerHTML = ''; n.appendChild(lg); requestAnimationFrame(() => lg.classList.add('in')); };
      lg.src = IMG + (d.logo.endsWith('.svg') ? 'original' : 'w500') + d.logo;
    }
    const mt = $('#tmeta'), parts = [t.year, ...d.genres.slice(0, 2), t.tv ? (d.seasons ? d.seasons + (d.seasons === 1 ? ' season' : ' seasons') : '') : d.runtime ? Math.floor(d.runtime / 60) + 'h ' + d.runtime % 60 + 'm' : ''].filter(Boolean);
    const drawMeta = r => { let ps = parts.slice();
      const html = () => ps.map(x => `<span>${esc(String(x))}</span>`).join('<i>·</i>') + (r ? '<i>·</i>' + r : '');
      mt.innerHTML = html();
      while(mt.scrollWidth > mt.clientWidth + 1 && ps.length > 2){ ps.splice(ps.length - 2, 1); mt.innerHTML = html(); }   // keep it on one line: drop genres first
    };
    drawMeta(d.vote ? `<span class="rt tm"><b>TMDB</b>${d.vote.toFixed(1)}</span>` : '');
    if(d.imdb) imdbRating(d.imdb, t.tv).then(x => { if(x && cur && cur.t === t) drawMeta(`<span class="rt"><b>IMDb</b>${x.toFixed(1)}</span>`); });
    const ov = $('#tov'); ov.textContent = d.overview; ov.onclick = () => ov.classList.toggle('full');
    if(d.cast && d.cast.length) $('#tcast').textContent = 'With ' + d.cast.slice(0, 4).join(', ');
    $('#tdesc').hidden = !d.overview && !(d.cast && d.cast.length);
  }).catch(() => { if(t.poster) art(poster(t.poster, 'w780')); });
  $('#tact').innerHTML = `<button class="play acc glass busy press" disabled>${PLAY}Loading</button><div class="psub"></div>`;
  let all;
  try{ all = (await Promise.all(t.tors.map(files))).flat(); }
  catch(e){ if(cur && cur.t === t) $('#tact').innerHTML = `<div class="empty">${esc(errMsg(e))}</div>`; return; }
  if(!cur || cur.t !== t) return;
  cur.files = all;
  const eps = all.filter(f => epOf(f.path));
  if(t.tv || eps.length > 1) drawShow(eps.length ? eps : all); else drawMovie(all);
}
function drawMovie(all){
  const t = cur.t;
  if(!all.length){ $('#tact').innerHTML = '<div class="empty">No playable video files in this item.</div>'; return; }
  // one version per torrent: the largest file in it
  const vers = t.tors.map(tid => all.filter(f => f.tid === tid).sort((a, b) => b.bytes - a.bytes)[0]).filter(Boolean);
  const withProg = vers.find(f => prog[f.tid + '|' + f.path]);
  if(!cur.ver) cur.ver = withProg || vers.slice().sort((a, b) => b.bytes - a.bytes)[0];
  const f = cur.ver, k = f.tid + '|' + f.path, p = prog[k];
  warm(f);
  $('#tact').innerHTML = `<button class="play acc glass on press" id="pbtn">${PLAY}${p ? 'Resume' : 'Play'}</button>
    <div class="psub">${p ? left(p) + ' · ' : done[k] ? 'Watched · ' : ''}${[qualOf(f.path), fmtSize(f.bytes)].filter(Boolean).join(' · ')}</div>
    ${p ? '<div class="row2"><button class="glass press" id="over">Start over</button></div>' : ''}`;
  $('#tmore').innerHTML = vers.length > 1 ? `<div class="lbl">Version</div><div class="chips">${vers.map((v, i) => `<button class="chip glass press ${v === f ? 'on' : ''}" data-i="${i}">${esc([qualOf(v.path) || 'Copy ' + (i + 1), fmtSize(v.bytes)].filter(Boolean).join(' · '))}</button>`).join('')}</div>` : '';
  $('#pbtn').onclick = () => play({ f, title:t.title, id:t.id, poster:t.poster });
  if($('#over')) $('#over').onclick = () => { delete prog[k]; saveProg(); play({ f, title:t.title, id:t.id, poster:t.poster }); };
  $$('#tmore .chip').forEach(c => c.onclick = () => { cur.ver = vers[+c.dataset.i]; drawMovie(all); });
}
function epList(eps){
  const seen = new Map();
  eps.slice().sort((a, b) => b.bytes - a.bytes).forEach(f => { const e = epOf(f.path) || { s:0, e:seen.size + 1 }; const key = e.s + ':' + e.e; if(!seen.has(key)) seen.set(key, { ...f, ep:e }); });
  return [...seen.values()].sort((a, b) => a.ep.s - b.ep.s || a.ep.e - b.ep.e);
}
function drawShow(eps){
  const t = cur.t, list = epList(eps); cur.list = list;
  const seasons = [...new Set(list.map(x => x.ep.s))];
  const last = Object.entries(prog).filter(([, p]) => t.tors.includes(p.tid)).sort((a, b) => b[1].at - a[1].at)[0];
  // the episode to play: the one in progress, else the first not yet watched
  const target = (last && list.find(x => x.tid + '|' + x.path === last[0])) || list.find(x => !done[x.tid + '|' + x.path]) || list[0];
  if(cur.season == null){ cur.season = target ? target.ep.s : seasons[0]; warm(target); }
  const p = target && prog[target.tid + '|' + target.path];
  $('#tact').innerHTML = target ? `<button class="play acc glass on press" id="pbtn">${PLAY}${p && p.t ? 'Resume' : 'Play'} ${target.ep.s ? 'S' + target.ep.s + ' E' + target.ep.e : ''}</button><div class="psub">${p && p.t ? left(p) : p ? 'Up next' : ''}</div>` : '';
  if(target) $('#pbtn').onclick = () => playEp(target);
  const sl = s => s === 0 ? 'Extras' : 'Season ' + s;
  $('#tmore').innerHTML = `${seasons.length > 1 ? `<div class="lbl">Seasons</div><div class="chips">${seasons.map(s => `<button class="chip glass press ${s === cur.season ? 'on' : ''}" data-s="${s}">${sl(s)}</button>`).join('')}</div>` : ''}
    <div class="lbl">${seasons.length > 1 ? 'Episodes' : sl(seasons[0])}</div><div class="eps" id="eps"></div>`;
  $$('#tmore .chip').forEach(c => c.onclick = () => { cur.season = +c.dataset.s; drawShow(eps); });
  const inS = list.filter(x => x.ep.s === cur.season);
  let ir = {}, lastMeta = {};
  const draw = meta => { lastMeta = meta;
    $('#eps').innerHTML = inS.map(x => { const k = x.tid + '|' + x.path, pr = prog[k] && prog[k].t ? prog[k] : null, m = meta[x.ep.e] || {};
      return `<button class="ep glass press" data-k="${esc(k)}"><div class="th">${m.still ? `<img src="${IMG}w300${m.still}" alt="" loading="lazy" decoding="async">` : ''}${pr ? `<div class="pb"><i style="width:${(pr.t / pr.d * 100).toFixed(1)}%"></i></div>` : ''}</div>
        <div class="et"><b>${x.ep.e}. ${esc(m.name || 'Episode ' + x.ep.e)}</b><span>${pr ? left(pr) : m.rt ? m.rt + 'm' : ''}${ir[x.ep.e] ? `<em class="er${pr || m.rt ? '' : ' solo'}"><b>IMDb</b>${ir[x.ep.e].toFixed(1)}</em>` : ''}</span></div>${done[k] ? CHECK : ''}</button>`; }).join('');
    $$('#eps .ep').forEach(b => {
      const x = inS.find(y => y.tid + '|' + y.path === b.dataset.k);
      b.onclick = () => { if(b._held){ b._held = false; return; } playEp(x); };
      // hold an episode to read its full description
      let tm = 0, sx = 0, sy = 0;
      b.onpointerdown = e => { sx = e.clientX; sy = e.clientY; clearTimeout(tm); tm = setTimeout(() => { b._held = true; buzz(12); epInfo(x, meta[x.ep.e] || {}, ir[x.ep.e]); }, 420); };
      b.onpointermove = e => { if(Math.abs(e.clientX - sx) + Math.abs(e.clientY - sy) > 10) clearTimeout(tm); };
      b.onpointerup = b.onpointercancel = b.onpointerleave = () => clearTimeout(tm);
      b.oncontextmenu = e => e.preventDefault();
    });
  };
  draw({});
  // each episode's IMDb rating, from the same nightly data as the show's badge
  if(t.tv && t.tid && cur.season > 0){ const s = cur.season; details(t).then(d => d && d.imdb ? imdbShow(d.imdb) : null).then(sh => { if(sh && sh.s[s] && cur && cur.t === t && cur.season === s){ ir = sh.s[s]; draw(lastMeta); } }).catch(() => {}); }
  if(t.tv && t.tid && cur.season > 0){ const s = cur.season; seasonEps(t.tid, s).then(m => { if(cur && cur.t === t && cur.season === s) draw(m); }).catch(() => {}); }
}
// press and hold (about 0.4 s, finger still): fn runs, and the tap that follows is swallowed
// the finger lifting after a hold lands on the card that just opened: ignore taps on it for a moment
$('#epx').addEventListener('click', e => { if(Date.now() - (+$('#epx').dataset.at || 0) < 650){ e.stopImmediatePropagation(); e.preventDefault(); } }, true);
function holdable(el, fn){
  let tm = 0, sx = 0, sy = 0;
  el.addEventListener('pointerdown', e => { el._held = false; sx = e.clientX; sy = e.clientY; clearTimeout(tm); tm = setTimeout(() => { el._held = true; setTimeout(() => { el._held = false; }, 900); buzz(12); fn(); }, 420); });
  el.addEventListener('pointermove', e => { if(Math.abs(e.clientX - sx) + Math.abs(e.clientY - sy) > 10) clearTimeout(tm); });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => el.addEventListener(n, () => clearTimeout(tm)));
  el.addEventListener('click', e => { if(el._held){ el._held = false; e.stopImmediatePropagation(); e.preventDefault(); } }, true);
  el.oncontextmenu = e => e.preventDefault();
}
// quick actions for a title, from holding its poster: resume, open, start over, watched, remove from Watching
async function titleActions(t, src){
  const el = $('#epx'), keys = Object.keys(prog).filter(k => t.tors.includes(prog[k].tid)).sort((a, b) => prog[b].at - prog[a].at);
  const k0 = keys[0], p0 = k0 ? prog[k0] : null;
  let movieKey = !t.tv ? k0 || Object.keys(done).find(k => t.tors.includes(k.split('|')[0])) || null : null;
  let d = store.get(P + 'd.' + t.id, null);
  const draw = () => {
    const seen = movieKey && done[movieKey];
    const art = d && d.backdrop ? IMG + 'w780' + d.backdrop : t.poster ? poster(t.poster, 'w500') : '';
    const meta = [t.tv ? 'Series' : 'Film', t.year].filter(Boolean).join(' · ');
    el.innerHTML = `<div class="epc glass pv"><div class="pvi"${art ? ` style="background-image:url('${art}')"` : ''}><div class="pvt"><small>${esc(meta)}</small>${d && d.logo ? `<div><img class="lg" src="${IMG}w500${d.logo}" alt="${esc(t.title)}"></div>` : `<h4>${esc(t.title)}</h4>`}</div></div><div class="epcb">
      ${d && d.overview ? `<p>${esc(d.overview)}</p>` : ''}
      <button class="play acc glass on press" data-a="play">${PLAY}${p0 ? (p0.t ? 'Resume' : 'Play') + (p0.label ? ' ' + esc(p0.label.split(' · ')[0]) : '') + (p0.t ? ' · ' + esc(left(p0)) : '') : 'Play'}</button>
      <div class="pvs">
        <button class="tab glass press" data-a="open">Details</button>
        ${p0 && !t.tv ? '<button class="tab glass press" data-a="over">Start over</button>' : ''}
        ${!t.tv ? `<button class="tab glass press" data-a="seen">${seen ? 'Unwatched' : 'Watched'}</button>` : ''}
        ${keys.length ? '<button class="tab glass press" data-a="drop">Remove</button>' : ''}
      </div></div></div>`;
    $$('[data-a]', el).forEach(b => b.onclick = () => act(b.dataset.a));
  };
  // Play straight from the preview: what's in progress, else the first unwatched episode, else the film
  const playNow = async () => {
    if(k0) return resume(k0);
    let all; try{ all = (await Promise.all(t.tors.map(files))).flat(); }catch(e){ toast(errMsg(e)); return; }
    const eps = all.filter(f => epOf(f.path));
    if(t.tv || eps.length > 1){
      const list = epList(eps.length ? eps : all), i = Math.max(0, list.findIndex(x => !done[x.tid + '|' + x.path])), x = list[i];
      if(!x) return toast('No playable video files in this item.');
      return play({ f:x, title:t.title, id:t.id, poster:t.poster, label:x.ep.s ? `S${x.ep.s} E${x.ep.e}` : '', tv:true, tmdbId:t.tid || 0, ep:x.ep, queue:list.slice(i + 1, i + 41).filter(y => y.ep && y.ep.s), all:list });
    }
    const f = all.slice().sort((a, b) => b.bytes - a.bytes)[0];
    if(!f) return toast('No playable video files in this item.');
    play({ f, title:t.title, id:t.id, poster:t.poster });
  };
  const act = async a => {
    if(a === 'play'){ back(); setTimeout(playNow, 250); return; }
    if(a === 'open'){ back(); setTimeout(() => openTitle(t.id), 250); return; }
    if(a === 'over'){ prog[k0].t = 0; saveProg(); back(); setTimeout(() => resume(k0), 250); return; }
    if(a === 'drop'){ keys.forEach(k => delete prog[k]); saveProg(); back(); toast('Removed from Watching'); refreshAfter(); return; }
    if(a === 'seen'){
      if(!movieKey){ try{ const fs = (await Promise.all(t.tors.map(files))).flat().sort((x, y) => y.bytes - x.bytes); if(fs[0]) movieKey = fs[0].tid + '|' + fs[0].path; }catch(e){ toast(errMsg(e)); return; } }
      if(!movieKey) return;
      if(done[movieKey]) delete done[movieKey]; else { done[movieKey] = Date.now(); delete prog[movieKey]; }
      saveProg(); back(); toast(done[movieKey] ? 'Marked watched' : 'Marked unwatched'); refreshAfter();
    }
  };
  const refreshAfter = () => setTimeout(() => { try{ if(isOpen('lib')) drawLib(true); if(isOpen('watch')) drawWatch(); drawHome(); }catch(e){} }, 300);
  draw();
  // grow out of the poster that was held
  const card = $('.epc', el);
  if(src && card){
    const r = src.getBoundingClientRect();
    card.style.transition = 'none'; card.style.transform = 'none';
    const c = card.getBoundingClientRect(), sc = Math.max(.2, r.width / c.width);
    card.style.transform = `translate(${r.left + r.width / 2 - (c.left + c.width / 2)}px,${r.top + r.height / 2 - (c.top + c.height / 2)}px) scale(${sc})`;
    card.style.opacity = '.35';
    card.getBoundingClientRect();
    card.style.transition = 'transform .5s cubic-bezier(.2,.9,.25,1),opacity .3s ease';
    card.style.transform = ''; card.style.opacity = '';
    setTimeout(() => { card.style.transition = ''; }, 520);
  }
  el.classList.add('open');
  pushLayer('epx', () => el.classList.remove('open'));
  el.dataset.at = Date.now();
  el.onclick = e => { if(!e.target.closest('.epc')) back(); };
  // fill in the backdrop, logo and description if they weren't saved yet
  const t0 = Date.now();
  if(!(d && d.overview !== undefined)) details(t).then(x => { if(!x) return; setTimeout(() => { if(el.classList.contains('open') && $('.pv', el)){ d = x; draw(); } }, Math.max(0, 560 - (Date.now() - t0))); }).catch(() => {});
}
// the full description of one episode, in a glass card over the page; tap anywhere or go back to close
function epInfo(x, m, r){
  const el = $('#epx'), pr0 = prog[x.tid + '|' + x.path], pr = pr0 && pr0.t ? pr0 : null;
  const when = m.air ? new Date(m.air + 'T12:00').toLocaleDateString(undefined, { month:'short', day:'numeric', year:'numeric' }) : '';
  el.innerHTML = `<div class="epc glass">${m.still ? `<img src="${IMG}w780${m.still}" alt="">` : ''}<div class="epcb">
    <small>${x.ep.s ? 'S' + x.ep.s + ' E' + x.ep.e : 'Episode ' + x.ep.e}</small><h4>${esc(m.name || 'Episode ' + x.ep.e)}</h4>
    <div class="epm">${[when, m.rt ? m.rt + 'm' : '', pr ? left(pr) : ''].filter(Boolean).map(esc).join(' · ')}${r ? `<em class="er"><b>IMDb</b>${r.toFixed(1)}</em>` : ''}</div>
    <p>${esc(m.ov || 'No description yet.')}</p>
    <button class="play acc glass press" id="epxp">${PLAY}${pr ? 'Resume' : 'Play'}</button></div></div>`;
  el.classList.add('open');
  const close = () => el.classList.remove('open');
  pushLayer('epx', close);
  el.dataset.at = Date.now();
  el.onclick = e => { if(!e.target.closest('.epc')) back(); };
  $('#epxp').onclick = () => { back(); setTimeout(() => playEp(x), 250); };
}
function playEp(x){
  const t = cur.t, i = cur.list.indexOf(x), nx = cur.list[i + 1];
  play({ f:x, title:t.title, id:t.id, poster:t.poster, label:x.ep.s ? `S${x.ep.s} E${x.ep.e}` : '', next:nx ? () => playEp(nx) : null,
    tv:true, tmdbId:t.tid || 0, ep:x.ep, queue:cur.list.slice(i + 1, i + 41).filter(y => y.ep && y.ep.s), all:cur.list });
}
function resume(k){
  const p = prog[k]; if(!p) return;
  const t = titleOfTor(p.tid);
  const path = k.slice(k.indexOf('|') + 1);
  const o = { f:{ tid:p.tid, path, link:p.link }, title:t ? t.title : p.title, id:t ? t.id : p.id, poster:t ? t.poster : p.poster, label:p.label || '' };
  const ep = epOf(path);
  if(!(t && t.tv && ep)) return play(o);
  // an episode: hand the player the show, season and episode (for Skip intro / recap) and the episodes after it
  Object.assign(o, { tv:true, tmdbId:t.tid || 0, ep });
  Promise.all(t.tors.map(files)).then(all => {
    const list = epList(all.flat().filter(f => epOf(f.path))), i = list.findIndex(x => x.tid + '|' + x.path === k);
    if(i >= 0) Object.assign(o, { ep:list[i].ep, queue:list.slice(i + 1, i + 41).filter(y => y.ep && y.ep.s), all:list });
  }).catch(() => {}).then(() => play(o));
}

