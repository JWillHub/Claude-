'use strict';
// Lumen: home carousel and search. Loaded in order by index.html; all files share one global scope.
/* ================= home + search ================= */
const qi = $('#q');
// distance to move the stage so the search bar sits at the top; kept right if the keyboard resizes the screen
function liftStage(){
  const stg = $('.stage'), cur = parseFloat(stg.style.getPropertyValue('--lift')) || 0;
  const now = document.body.classList.contains('q') ? cur : 0;
  stg.style.setProperty('--lift', (safeTop() + 18 - ($('.sw').getBoundingClientRect().top - now)) + 'px');
}
addEventListener('resize', () => { if(document.body.classList.contains('q')){ const stg = $('.stage'); stg.style.transition = 'none'; liftStage(); stg.offsetWidth; stg.style.transition = ''; } });
const safeTop = () => { const d = document.createElement('div'); d.style.cssText = 'position:fixed;top:0;height:env(safe-area-inset-top,0px)'; document.body.appendChild(d); const h = d.offsetHeight; d.remove(); return h; };
const GEN = { 'sci fi':'science fiction', 'scifi':'science fiction', 'sf':'science fiction', 'rom com':'romance', 'romcom':'romance', 'romantic':'romance',
  'doc':'documentary', 'docs':'documentary', 'animated':'animation', 'anime':'animation', 'cartoon':'animation', 'scary':'horror', 'funny':'comedy',
  'kids':'family', 'thrillers':'thriller', 'war movies':'war', 'crime drama':'crime', 'detective':'mystery', 'western':'western' };
// titles, genres and cast names are tidied once and remembered, so each letter typed doesn't redo the whole library
const normMem = new Map();
const norm = s => { s = String(s || ''); let n = normMem.get(s);
  if(n === undefined){ n = s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^a-z0-9]+/g, ' ').trim(); if(normMem.size > 20000) normMem.clear(); normMem.set(s, n); }
  return n; };
// each title's search words, worked out once and kept until its title, genres or cast change
const srchMem = new Map();
function srchOf(t){
  const ix = idx[t.id] || {}, e = srchMem.get(t.id);
  if(e && e.title === t.title && e.ix === ix) return e;
  const n = norm(t.title), split = x => { const nx = norm(x); return [x, nx, nx.split(' ')]; };
  const out = { title:t.title, ix, n, nw:n.split(' '), g:(ix.g || []).map(split), c:(ix.c || []).map(split) };
  if(srchMem.size > 20000) srchMem.clear();
  srchMem.set(t.id, out); return out;
}
function drawHome(){
  const all = titles(), key = store.get(K_RD, '');
  $('#hint').textContent = !key ? 'Add your Real-Debrid token in Settings to begin' : all.length ? '' : syncing ? 'Reading your library…' : 'Your library is empty';
  $('#hint').style.display = $('#hint').textContent ? '' : 'none';
  const list = all.sort((a, b) => b.added.localeCompare(a.added));
  const sig = list.map(t => t.id).join(',');
  const tr = $('#ctrack');
  if(tr.dataset.sig !== sig){
    tr.dataset.sig = sig; carList = list; carN = list.length;
    const reps = carN >= 3 ? 3 : 1;
    let h = '';
    for(let r = 0; r < reps; r++) h += list.map((t, i) => `<button class="ci" data-i="${r * carN + i}">${t.poster ? `<img src="${poster(t.poster, 'w342')}" alt="" ${Math.abs(r * carN + i - carN) > 8 && Math.abs(r * carN + i - 2 * carN) > 8 ? 'loading="lazy"' : ''}>` : `<div class="np">${esc(t.title)}</div>`}</button>`).join('');
    tr.innerHTML = h; carLoop = reps === 3;
    carMid = -1;
    requestAnimationFrame(() => { tr.scrollLeft = (carLoop ? carN : 0) * CAR_STEP; carPaint(); carGlow(); });
  }
  $('#car').style.display = list.length ? '' : 'none';
  requestAnimationFrame(carPaint);
}
// taps and holds on carousel posters, handled once for the whole row (it can hold three copies of the library)
$('#ctrack').addEventListener('click', e => {
  const c = e.target.closest('.ci'); if(!c) return;
  const i = +c.dataset.i;
  if(i === carMid) openTitle(carList[i % carN].id); else $('#ctrack').scrollTo({ left:i * CAR_STEP, behavior:noAnim() ? 'auto' : 'smooth' });
});
holdIn($('#ctrack'), '.ci', c => titleActions(carList[+c.dataset.i % carN], c));
// posters grow and brighten toward the middle, and fade out evenly on both sides
const CAR_STEP = 120 + 30;
let carList = [], carN = 0, carLoop = false, carMid = -1, carRaf = 0, capT, carSettle;
let carTouched = false;
$('#ctrack').addEventListener('touchstart', () => { carTouched = true; }, { passive:true });
// a soft colour from the poster, for the light behind it (kept dim so it never competes with the search bar)
// colour is read from a tiny separate copy of the poster, so the posters you see never depend on it
const ambMem = {};
let ambT;
function ambientFrom(path, apply, wait = 220){
  clearTimeout(ambT);
  ambT = setTimeout(() => {
    if(ambMem[path]) return apply(ambMem[path]);
    const img = new Image(); img.crossOrigin = 'anonymous';
    img.onload = () => {
      try{
        const c = document.createElement('canvas'); c.width = c.height = 12;
        const x = c.getContext('2d', { willReadFrequently:true }); x.drawImage(img, 0, 0, 12, 12);
        const d = x.getImageData(0, 0, 12, 12).data; let r = 0, g = 0, b = 0, n = 0;
        for(let i = 0; i < d.length; i += 4){ const mx = Math.max(d[i], d[i + 1], d[i + 2]), mn = Math.min(d[i], d[i + 1], d[i + 2]); const w = 1 + (mx - mn) / 32; r += d[i] * w; g += d[i + 1] * w; b += d[i + 2] * w; n += w; }
        const m = Math.max(r / n, g / n, b / n, 1), k = 235 / m;   // same hue, brightened, so the glow is colour rather than grey
        apply(ambMem[path] = [Math.round(r / n * k), Math.round(g / n * k), Math.round(b / n * k)]);
      }catch(e){}
    };
    img.src = IMG + 'w92' + path;
  }, wait);
}
let glowT;
// off the moment the carousel moves, back once it has settled on a poster
function carGlow(){ const g = $('#cglow'); g.classList.remove('on'); clearTimeout(glowT); glowT = setTimeout(() => g.classList.add('on'), 260); }
function carPaint(){
  carRaf = 0;
  const tr = $('#ctrack'), items = tr.children; if(!items.length) return;
  const pos = tr.scrollLeft / CAR_STEP, lo = Math.max(0, Math.floor(pos) - 5), hi = Math.min(items.length - 1, Math.ceil(pos) + 5);
  for(let i = lo; i <= hi; i++){
    const d = Math.min(Math.abs(i - pos), 4);
    items[i].style.transform = `scale(${(1.28 - d * 0.2).toFixed(3)})`;
    items[i].style.opacity = (1 - d * 0.2).toFixed(3);
    // the middle poster a touch brighter, its neighbours a touch dimmer and greyer, so it lifts out of the row
    items[i].style.filter = d < 0.5 ? `brightness(${(1.07 - d * 0.14).toFixed(3)})` : `brightness(${(1 - d * 0.2).toFixed(3)}) saturate(${(1 - d * 0.16).toFixed(3)})`;
    items[i].style.zIndex = String(10 - Math.round(d));
  }
  const mid = Math.max(0, Math.min(items.length - 1, Math.round(pos)));
  if(mid !== carMid){
    if(items[carMid]) items[carMid].classList.remove('mid');
    items[mid].classList.add('mid'); carMid = mid;
    if(carTouched) buzz(6);
  }
}
$('#ctrack').addEventListener('scroll', () => {
  if(!carRaf) carRaf = requestAnimationFrame(carPaint);
  carGlow();
  clearTimeout(carSettle);
  carSettle = setTimeout(() => {   // after the swipe settles, hop to the same poster in the middle copy
    const tr = $('#ctrack'); if(!carLoop) return;
    const i = Math.round(tr.scrollLeft / CAR_STEP);
    if(i < carN || i >= 2 * carN){ const j = carN + ((i % carN) + carN) % carN; tr.style.scrollSnapType = 'none'; tr.scrollLeft = j * CAR_STEP; tr.style.scrollSnapType = ''; carMid = -1; carPaint(); }
  }, 140);
}, { passive:true });
function drawResults(){
  const q = norm(qi.value);
  document.body.classList.toggle('typed', !!qi.value);
  if(!!q !== document.body.classList.contains('q')){
    // slide the whole stage up as one piece so the bar rises straight into place and the title fades above it
    if(q) liftStage();
    document.body.classList.toggle('q', !!q);
  }
  if(!q){ $('#resin').innerHTML = ''; return; }
  const words = q.split(' ');
  const gq = GEN[q] || q, yr = /^\d{4}$/.test(q) ? q : null, dec = q.match(/^(19|20)?(\d)0 ?s$/);
  const decRange = dec ? (dec[1] ? +(dec[1] + dec[2] + '0') : +dec[2] < 3 ? 2000 + +dec[2] * 10 : 1900 + +dec[2] * 10) : null;
  const list = titles().map(t => {
    const e = srchOf(t), n = e.n;
    if(words.every(w => n.includes(w))) return [n === q ? 0 : n.startsWith(q) ? 1 : e.nw.some(w => w.startsWith(words[0])) ? 2 : 3, t, ''];
    if(yr && t.year === yr) return [4, t, ''];
    if(decRange && +t.year >= decRange && +t.year < decRange + 10) return [4, t, ''];
    const g = q.length >= 3 && e.g.find(([, ng, gw]) => ng === gq || ng.startsWith(gq) || gw.includes(gq));
    if(g) return [5, t, g[0]];
    const c = q.length >= 3 && e.c.find(([, , cw]) => words.every(w => cw.some(p => p.startsWith(w))));
    if(c) return [6, t, 'with ' + c[0]];
    return null;
  }).filter(Boolean).sort((a, b) => a[0] - b[0] || a[1].title.localeCompare(b[1].title)).slice(0, 60);
  $('#resin').innerHTML = list.length ? list.map(([, t, why], i) => { const p = progOf(t);
    return `<button class="ri glass press" data-id="${esc(t.id)}" style="animation-delay:${Math.min(i, 8) * 35}ms">${t.poster ? `<img src="${poster(t.poster, 'w154')}" alt="" loading="lazy" decoding="async">` : '<div class="np"></div>'}
      <div class="t"><b>${esc(t.title)}</b><span>${esc([t.year, t.tv ? 'Series' : 'Film', why || (p ? left(p) : '')].filter(Boolean).join(' · '))}</span></div>${CHEV}</button>`; }).join('')
    : `<div class="empty">${indexing ? 'Still learning your library’s cast and genres…' : `Nothing in your library matches “${esc(qi.value.trim())}”.`}</div>`;
  $$('.ri').forEach(b => b.onclick = () => { qi.blur(); openTitle(b.dataset.id, $('img', b)); });
}
// the first letter (and clearing) shows straight away; while typing on, the list waits for a short pause
let resRaf = 0, resT = 0;
const resNow = () => { clearTimeout(resT); resT = 0; if(!resRaf) resRaf = requestAnimationFrame(() => { resRaf = 0; drawResults(); }); };
qi.addEventListener('input', () => {
  clearTimeout(resT);
  if(!qi.value.trim() || !document.body.classList.contains('q')) resNow();
  else resT = setTimeout(resNow, 140);
});
qi.addEventListener('keydown', e => { if(e.key === 'Enter'){ if(resT || resRaf){ clearTimeout(resT); resT = 0; cancelAnimationFrame(resRaf); resRaf = 0; drawResults(); } qi.blur(); const f = $('.ri'); if(f && $$('.ri').length === 1) f.click(); } });
qi.addEventListener('focus', () => document.body.classList.add('kb'));
qi.addEventListener('blur', () => setTimeout(() => document.body.classList.remove('kb'), 120));
$('#clr').onclick = e => { e.preventDefault(); clearTimeout(resT); resT = 0; qi.value = ''; drawResults(); qi.focus(); };

