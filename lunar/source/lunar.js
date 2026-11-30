// Lunar: small additions on top of the shared Rolling Credits code
(function(){
  // Trending: thin progress lines showing which of the titles is up
  function prog(){
    const h = document.querySelector('#v-discover .hero.hstack'); if(!h) return;
    const cards = h.querySelectorAll('.hcard'); if(!cards.length) return;
    let p = h.querySelector('.lprog');
    if(!p){ p = document.createElement('div'); p.className = 'lprog'; p.setAttribute('aria-hidden', 'true');
      const fix = h.querySelector('.hfix'); (fix || h).appendChild(p); }
    if(p.children.length !== cards.length) p.innerHTML = Array.from(cards, () => '<i></i>').join('');
    const at = Array.from(cards).findIndex(c => c.dataset.p === '0');
    Array.from(p.children).forEach((x, i) => x.classList.toggle('on', i === at));
  }
  new MutationObserver(() => { clearTimeout(prog.t); prog.t = setTimeout(prog, 30); })
    .observe(document.documentElement, { subtree:true, attributes:true, attributeFilter:['data-p'], childList:true });
})();
// Genres tab: big serif heading, All / Movies / Series as buttons (instead of the filter pop-up)
(function(){
  const KINDS = [['all', 'All'], ['movie', 'Movies'], ['tv', 'Series']];
  function dressGenres(){
    const v = document.getElementById('v-genres'); if(!v) return;
    const top = v.querySelector('.gtop'); if(!top || top.querySelector('.lh1')) return;
    top.insertAdjacentHTML('afterbegin', '<h1 class="lh1">Genres</h1>');
    const seg = document.createElement('div'); seg.className = 'lseg'; seg.setAttribute('role', 'group'); seg.setAttribute('aria-label', 'Show');
    const kind = (typeof gb === 'object' && gb.kind) || 'all';
    seg.innerHTML = KINDS.map(([k, l]) => `<button type="button" data-k="${k}" class="${k === kind ? 'on' : ''}" aria-pressed="${k === kind}">${l}</button>`).join('');
    seg.onclick = e => { const b = e.target.closest('button'); if(!b || typeof gb !== 'object') return;
      gb.kind = b.dataset.k; buildGenreBrowse(); };
    top.appendChild(seg);
  }
  // Genre page: the genre's name in big serif at the top of the page; titles under the posters
  function dressGenrePage(){
    const v = document.getElementById('v-genre'); if(!v || v.hidden) return;
    const pad = v.querySelector('.pad'); if(!pad) return;
    const name = (typeof genrePageTitle === 'object' && genrePageTitle && genrePageTitle.big) || '';
    let h = pad.querySelector('.lgh1');
    if(!h){ h = document.createElement('h1'); h.className = 'lgh1'; pad.insertBefore(h, pad.firstChild); }
    if(h.textContent !== name) h.textContent = name;
    // keep the title and its options pinned under the back button while the posters scroll
    const opts = pad.querySelector('.gopts');
    let top = pad.querySelector('.lgtop');
    if(!top){ top = document.createElement('div'); top.className = 'lgtop'; pad.insertBefore(top, pad.firstChild); }
    if(h.parentNode !== top) top.appendChild(h);
    if(opts && opts.parentNode !== top) top.appendChild(opts);
    v.querySelectorAll('.grid .pc:not([data-lc])').forEach(pc => { pc.dataset.lc = 1;
      const img = pc.querySelector('img'); const t = img && (img.alt || img.title); if(t) pc.insertAdjacentHTML('beforeend', `<span class="lcap">${t.replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}</span>`); });
  }
  // See all / Rated / Watchlist / In library pages: same look as a genre page
  function dressListPage(){
    const v = document.getElementById('v-list'); if(!v || v.hidden) return;
    const pad = v.querySelector('.pad'); if(!pad) return;
    const name = (typeof listPageTitle === 'string' && listPageTitle) || '';
    let h = pad.querySelector('.lgh1');
    if(!h){ h = document.createElement('h1'); h.className = 'lgh1'; pad.insertBefore(h, pad.firstChild); }
    if(h.textContent !== name) h.textContent = name;
    v.querySelectorAll('.grid .pc:not([data-lc])').forEach(pc => { pc.dataset.lc = 1;
      const img = pc.querySelector('img'); const t = img && (img.alt || img.title); if(t) pc.insertAdjacentHTML('beforeend', `<span class="lcap">${t.replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}</span>`); });
  }
  // runs before the screen is drawn (no gap where the page shows without its heading), then once more after things settle
  const run = () => { dressGenres(); dressGenrePage(); dressListPage(); };
  let t; new MutationObserver(() => { run(); clearTimeout(t); t = setTimeout(run, 20); })
    .observe(document.body, { subtree:true, childList:true });
})();
// Library: serif heading with the sort button, counts, and Everything / Movies / Series
(function(){
  let kind = 'all';
  const KINDS = [['all', 'Everything'], ['movie', 'Movies'], ['tv', 'Series']];
  function dress(){
    const v = document.getElementById('v-library'); if(!v) return;
    const top = v.querySelector('.ltop'), grid = document.getElementById('lgrid'); if(!top || !grid) return;
    if(!top.querySelector('.llhead')){
      top.insertAdjacentHTML('afterbegin', '<div class="llhead"><h1 class="lh1">Library</h1></div><p class="lcount"></p>');
      const seg = document.createElement('div'); seg.className = 'lseg'; seg.setAttribute('role', 'group'); seg.setAttribute('aria-label', 'Show');
      seg.innerHTML = KINDS.map(([k, l]) => `<button type="button" data-k="${k}">${l}</button>`).join('');
      seg.onclick = e => { const b = e.target.closest('button'); if(!b) return; kind = b.dataset.k; dress(); };
      top.appendChild(seg);
    }
    top.querySelectorAll('.lseg button').forEach(b => { const on = b.dataset.k === kind; b.classList.toggle('on', on); b.setAttribute('aria-pressed', on); });
    grid.classList.toggle('lk-movie', kind === 'movie'); grid.classList.toggle('lk-tv', kind === 'tv');
    const m = grid.querySelectorAll('[data-lmov]').length, s = grid.querySelectorAll('[data-lshow]').length;
    const c = top.querySelector('.lcount'), txt = (m || s) ? `${m} movie${m === 1 ? '' : 's'} · ${s} series` : '';
    if(c.textContent !== txt) c.textContent = txt;
    const h = v.querySelector('.cwh'); if(h && h.lastChild && h.lastChild.nodeType === 3 && h.lastChild.textContent.trim() === 'Continue watching') h.lastChild.textContent = 'Keep watching';
    let lab = v.querySelector('.llabel');
    if(v.querySelector('.cwband') && !lab){ grid.insertAdjacentHTML('beforebegin', '<h2 class="llabel">Everything you have</h2>'); }
    if(!v.querySelector('.cwband') && lab) lab.remove();
  }
  // runs before the screen is drawn, so the heading and buttons are there on the first frame
  let t; new MutationObserver(() => { dress(); clearTimeout(t); t = setTimeout(dress, 20); }).observe(document.body, { subtree:true, childList:true });
})();
// Settings: your numbers at the top, a short line under each section
(function(){
  const SUB = { 'g-conn':'Real-Debrid and TMDB', 'g-look':'Start page', 'g-pref':'Filters, data saver and haptics', 'g-data':'Back up, restore and storage', 'g-player':'Episodes, sound and subtitles', 's-about':'Version and updates', 'g-roku':'Watch your library on your TV' };
  function dress(){
    const v = document.getElementById('v-settings'); if(!v) return;
    const page = v.querySelector('.setpage'), title = page && page.querySelector('.stitle'); if(!page || !title) return;
    if(!page.querySelector('.lstats') && title.textContent.trim() === 'Settings'){
      let r = 0, w = 0, l = 0;
      try{ r = Object.keys(ratings || {}).length; }catch(e){}
      try{ w = Object.keys(watch || {}).length; }catch(e){}
      try{ l = libTitles().length; }catch(e){}
      title.insertAdjacentHTML('afterend', `<section class="lstats" aria-label="Your numbers"><button type="button" data-k="rated"><b>${r}</b><span>Rated</span></button><button type="button" data-k="watch"><b>${w}</b><span>Watchlist</span></button><button type="button" data-k="lib"><b>${l}</b><span>In library</span></button></section>`);
      page.querySelector('.lstats').onclick = e => { const b = e.target.closest('button'); if(b) openStat(b.dataset.k); };
    }
    page.querySelectorAll('.srow[id]').forEach(row => { const s = SUB[row.id], lab = row.querySelector('.slab');
      if(s && lab && !lab.querySelector('.lsub')) lab.insertAdjacentHTML('beforeend', `<small class="lsub">${s}</small>`); });
  }
  // runs before the screen is drawn, so the heading and buttons are there on the first frame
  let t; new MutationObserver(() => { dress(); clearTimeout(t); t = setTimeout(dress, 20); }).observe(document.body, { subtree:true, childList:true });
})();

// Sharper pictures: posters load at w500 (they're shown big on a high-density screen), the Trending backdrop at full size
(function(){
  function sharpen(root){
    if(window.LDS) return;   // data saver keeps the smaller images
    (root.querySelectorAll ? root : document).querySelectorAll('img[src*="/t/p/w185/"],img[src*="/t/p/w342/"]').forEach(im => {
      if(im.closest('.rpbg')) return;
      im.src = im.src.replace(/\/t\/p\/w(185|342)\//, '/t/p/w500/'); });
    document.querySelectorAll('#v-discover .hcard[style*="/t/p/w780/"]').forEach(c => {
      c.style.backgroundImage = c.style.backgroundImage.replace('/t/p/w780/', '/t/p/original/'); });
  }
  let t; new MutationObserver(() => { clearTimeout(t); t = setTimeout(() => sharpen(document), 15); })
    .observe(document.body, { subtree:true, childList:true, attributes:true, attributeFilter:['src', 'style'] });
})();
// Ratings row on movie and show pages: IMDb · Critics · Your rating, as big numbers
(function(){
  const esc = s => String(s).replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
  function build(box){
    const sheetEl = box.closest('.sh') || document; const s5 = sheetEl.querySelector('.ratebar .s5');
    const im = box.querySelector('.imdbm'), rt = box.querySelector('.rt');
    let imN = '', imV = ''; if(im){ im.childNodes.forEach(n => { if(n.nodeType === 3 && n.textContent.trim()) imN = n.textContent.trim(); }); const sm = im.querySelector('.small'); imV = sm ? sm.textContent.replace(' votes', '') : ''; }
    const rtV = rt ? rt.textContent.trim() : '';
    const r = s5 ? +s5.dataset.r || 0 : 0;
    const cols = [];
    if(imN) cols.push(`<div class="lsc"><b>${esc(imN)}</b><span>IMDb${imV ? ' · ' + esc(imV) : ''}</span></div>`);
    if(rtV) cols.push(`<div class="lsc"><b>${esc(rtV)}</b><span>Critics</span></div>`);
    cols.push(`<div class="lsc lmine${r ? '' : ' dim'}"><b>${r ? (r % 1 ? r.toFixed(1) : r) : '—'}</b><span>Your rating</span></div>`);
    const html = cols.join('');
    let wrap = box.querySelector('.lscw');
    if(!wrap){ wrap = document.createElement('div'); wrap.className = 'lscw'; wrap.style.display = 'contents'; box.appendChild(wrap); }
    if(wrap.innerHTML !== html) wrap.innerHTML = html;
  }
  function all(){ document.querySelectorAll('#mimdb').forEach(build); }
  // series page: big serif episode numbers
  function eps(){ document.querySelectorAll('.shcard .epc:not([data-ln])').forEach(c => { c.dataset.ln = 1;
    const b = c.querySelector('.ept b'); const n = b ? b.textContent.trim() : '';
    c.insertAdjacentHTML('afterbegin', `<span class="lepn" aria-hidden="true">${n ? n.padStart(2, '0') : ''}</span>`); }); }
  let t; new MutationObserver(() => { clearTimeout(t); t = setTimeout(() => { all(); eps(); }, 25); })
    .observe(document.body, { subtree:true, childList:true, attributes:true, attributeFilter:['data-r'] });
})();

// Settings numbers open a page of those titles, with the usual back button
function openStat(k){
  try{
    if(k === 'watch'){ openStaticList('watch'); return; }
    if(k === 'rated'){
      const list = Object.entries(ratings || {}).sort((a, c) => (c[1].at || 0) - (a[1].at || 0));
      const b = openListPage('Rated', `${list.length} ${list.length === 1 ? 'title' : 'titles'}, newest first`);
      b.querySelector('.grid').innerHTML = list.map(([id, x]) => cardHTML({ id:pid(id), title:x.title, poster:x.poster })).join('');
      b.querySelector('.msg').textContent = list.length ? '' : 'Nothing rated yet.';
      setPageSource(list.length ? { title:'Rated', items:list.map(([id]) => ({ ...filmOf(pid(id)), id:pid(id) })) } : null);
      return;
    }
    if(k === 'lib'){
      const list = libSort(libTitles(), 'title');
      const b = openListPage('In library', `${list.length} ${list.length === 1 ? 'title' : 'titles'}`);
      b.querySelector('.grid').innerHTML = list.map(m => cardHTML(m)).join('');
      b.querySelector('.msg').textContent = list.length ? '' : 'Your library is empty.';
      setPageSource(list.length ? { title:'In library', items:list } : null);
    }
  }catch(e){ console.warn('stat page', e); }
}
// any leftover route to the rating card opens the title's page instead (rating lives there)
try{ openRatepad = id => openMovie(id); }catch(e){}
// The version and update button live on the About page, not the main Settings list
(function(){
  let home = null, keep = null;
  function place(){
    let a = document.getElementById('appupd');
    if(a) keep = a; else if(keep && home && home.isConnected) a = keep;   // About closed and took it along: bring it back
    if(!a) return;
    if(a.isConnected && a.closest('.smain')) home = a.parentNode;
    const about = [...document.querySelectorAll('.sh .stitle')].find(h => h.textContent.trim() === 'About' && h.closest('.sh:not(.closing)'));
    if(about){ if(!about.parentNode.contains(a)){ a.classList.add('labout'); about.after(a); } }
    else if(home && home.isConnected && !home.contains(a)){ a.classList.remove('labout'); home.insertBefore(a, home.firstChild); }
  }
  let t; new MutationObserver(() => { clearTimeout(t); t = setTimeout(place, 15); }).observe(document.body, { subtree:true, childList:true });
})();

// Content filters: anime, reality/talk shows and little-known titles stay out of browsing (never out of search)
(function(){
  if(typeof tmdb !== 'function') return;
  const orig = tmdb, get = (k, d) => { try{ const v = localStorage.getItem('lunar.f.' + k); return v == null ? d : JSON.parse(v); }catch(e){ return d; } };
  const REAL = [10763, 10764, 10766, 10767], recent = Date.now() - 75 * 864e5;
  tmdb = async function(path, params){
    const j = await orig(path, params);
    if(!j || !Array.isArray(j.results) || /^\/search/.test(path)) return j;
    const anime = get('anime', false), real = get('real', false), fv = +get('votes', 0) || 0, votes = fv >= 5000 ? Math.round(fv / 25) : fv;   // setting is in IMDb votes
    if(!anime && !real && !votes) return j;
    const keep = m => {
      const g = m.genre_ids || (m.genres || []).map(x => x.id);
      if(anime && g.includes(16) && m.original_language === 'ja') return false;
      if(real && g.some(x => REAL.includes(x))) return false;
      if(votes && m.media_type !== 'person'){
        const d = Date.parse(m.release_date || m.first_air_date || '') || 0;
        if(d < recent && (m.vote_count || 0) < votes) return false;   // new and upcoming titles haven't had time to collect votes
      }
      return true;
    };
    return { ...j, results:j.results.filter(keep) };
  };
})();
// Haptics: a light tick on taps, and a switch that silences every vibration
(function(){
  const on = () => { try{ const v = localStorage.getItem('lunar.f.hap'); return v == null ? true : JSON.parse(v) !== false; }catch(e){ return true; } };
  const vib = navigator.vibrate ? navigator.vibrate.bind(navigator) : null;
  if(vib) navigator.vibrate = p => on() ? vib(p) : false;
  // fires on real taps only (a click), so swiping up and down never buzzes
  document.addEventListener('click', e => {
    if(!vib || !on()) return;
    if(e.target.closest('.tabbar button,.tabbar a,.tb,#v-genres .gtile,.seg button,.lseg button,.pill,.srow:not(.static),.lstats button,.s5,#hback,#hcar')) vib(6);
  }, { passive:true, capture:true });
})();
// Bottom tab bar follows the finger: it slides down as the page scrolls down, back up as it scrolls up
(function(){
  let bar = null, off = 0, ly = scrollY, settleT = 0;
  const H = () => (bar ? bar.offsetHeight : 80) + 24;
  const paint = anim => {
    if(!bar) return;
    bar.style.transition = anim ? 'transform .45s cubic-bezier(.22,1,.36,1),opacity .45s ease' : 'none';
    bar.style.transform = off ? `translateY(${off}px)` : '';
    bar.style.opacity = off ? String(Math.max(0, 1 - off / H())) : '';
    bar.style.pointerEvents = off > H() * 0.6 ? 'none' : '';
  };
  addEventListener('scroll', () => {
    bar = bar && bar.isConnected ? bar : document.querySelector('.tabbar');
    const y = Math.max(0, scrollY), d = y - ly; ly = y;
    if(document.body.classList.contains('locked')) return;
    off = y < 4 ? 0 : Math.max(0, Math.min(H(), off + d));
    paint(false);
    clearTimeout(settleT);   // when the finger stops, finish the move it was making
    settleT = setTimeout(() => { if(off && off < H()){ off = off > H() / 2 ? H() : 0; paint(true); } }, 160);
  }, { passive:true });
  // a new page or a tap on the bar brings it back
  document.addEventListener('click', e => { if(e.target.closest('.tabbar') || e.target.closest('.pc,.gtile')){ setTimeout(() => { off = 0; ly = scrollY; paint(true); }, 0); } }, true);
  addEventListener('popstate', () => { off = 0; ly = scrollY; paint(true); });
})();
// Genre and list pages: placeholder tiles right away, then each poster fades in when it has loaded
(function(){
  document.addEventListener('load', e => { const im = e.target; if(im.tagName === 'IMG') im.classList.add('lin'); }, true);
  document.addEventListener('error', e => { const im = e.target; if(im.tagName === 'IMG') im.classList.add('lin'); }, true);
  const skel = '<div class="lskel" aria-hidden="true"></div>'.repeat(6);
  function fill(){
    ['v-genre', 'v-list'].forEach(id => {
      const v = document.getElementById(id); if(!v || v.hidden) return;
      const g = v.querySelector('.grid'), m = v.querySelector('.msg'); if(!g) return;
      // images that were already in the cache finish before the listener sees them
      g.querySelectorAll('img:not(.lin)').forEach(im => { if(im.complete && im.naturalWidth) im.classList.add('lin'); });
      const loading = m && /Loading/.test(m.textContent);
      if(loading && !g.children.length){ g.innerHTML = skel; if(m) m.style.visibility = 'hidden'; }
      else if(g.querySelector('.pc') && g.querySelector('.lskel')) g.querySelectorAll('.lskel').forEach(x => x.remove());
      else if(!loading && m) m.style.visibility = '';
    });
  }
  new MutationObserver(fill).observe(document.body, { subtree:true, childList:true, characterData:true });
})();
// ================= Search tab (replaces Genres) =================
// One search bar. Genre words ("comedy", "action comedy"), decades ("90s horror"), years, "movies"/"shows" and
// "best"/"new" turn into a browse of that genre; anything else is a normal title search.
(function(){
  if(typeof buildGenreBrowse !== 'function') return;
  // genre words -> [movie genre ids, series genre ids]; null means TMDB has no such series genre
  const G = {
    action:[[28],[10759]], adventure:[[12],[10759]], animation:[[16],[16]], animated:[[16],[16]], cartoon:[[16],[16]], anime:[[16],[16]],
    comedy:[[35],[35]], comedies:[[35],[35]], funny:[[35],[35]], crime:[[80],[80]], documentary:[[99],[99]], documentaries:[[99],[99]], docs:[[99],[99]],
    drama:[[18],[18]], family:[[10751],[10751]], kids:[[10751],[10762]], fantasy:[[14],[10765]], history:[[36],null], historical:[[36],null],
    horror:[[27],null], scary:[[27],null], music:[[10402],null], musical:[[10402],null], musicals:[[10402],null], mystery:[[9648],[9648]], mysteries:[[9648],[9648]],
    romance:[[10749],null], romantic:[[10749],null], romcom:[[10749, 35],null], 'rom-com':[[10749, 35],null],
    'sci-fi':[[878],[10765]], scifi:[[878],[10765]], 'sci fi':[[878],[10765]], 'science fiction':[[878],[10765]],
    thriller:[[53],null], thrillers:[[53],null], suspense:[[53],null], war:[[10752],[10768]], western:[[37],[37]], westerns:[[37],[37]],
    reality:[null,[10764]], soap:[null,[10766]], 'talk show':[null,[10767]], news:[null,[10763]]
  };
  const NAME = { 28:'Action', 12:'Adventure', 16:'Animation', 35:'Comedy', 80:'Crime', 99:'Documentary', 18:'Drama', 10751:'Family', 14:'Fantasy', 36:'History',
    27:'Horror', 10402:'Music', 9648:'Mystery', 10749:'Romance', 878:'Sci-Fi', 53:'Thriller', 10752:'War', 37:'Western', 10759:'Action', 10762:'Kids',
    10765:'Sci-Fi & Fantasy', 10768:'War', 10764:'Reality', 10766:'Soap', 10767:'Talk show', 10763:'News' };
  // the same words -> IMDb genres (used with Lunar's IMDb catalogs, which cover every genre for movies and series alike)
  const IG = { action:['Action'], adventure:['Adventure'], animation:['Animation'], animated:['Animation'], cartoon:['Animation'], anime:['Animation'],
    comedy:['Comedy'], comedies:['Comedy'], funny:['Comedy'], crime:['Crime'], documentary:['Documentary'], documentaries:['Documentary'], docs:['Documentary'],
    drama:['Drama'], family:['Family'], kids:['Family'], fantasy:['Fantasy'], history:['History'], historical:['History'], horror:['Horror'], scary:['Horror'],
    music:['Music'], musical:['Musical'], musicals:['Musical'], mystery:['Mystery'], mysteries:['Mystery'], romance:['Romance'], romantic:['Romance'],
    romcom:['Romance', 'Comedy'], 'rom-com':['Romance', 'Comedy'], 'sci-fi':['Sci-Fi'], scifi:['Sci-Fi'], 'sci fi':['Sci-Fi'], 'science fiction':['Sci-Fi'],
    thriller:['Thriller'], thrillers:['Thriller'], suspense:['Thriller'], war:['War'], western:['Western'], westerns:['Western'],
    reality:['Reality-TV'], 'talk show':['Talk-Show'], news:['News'], biography:['Biography'], biopic:['Biography'], biopics:['Biography'],
    sport:['Sport'], sports:['Sport'], noir:['Film-Noir'], 'film noir':['Film-Noir'], 'game show':['Game-Show'] };
  const SHOWN = { 'Sci-Fi':'Sci-Fi', 'Reality-TV':'Reality', 'Talk-Show':'Talk show', 'Film-Noir':'Film noir', 'Game-Show':'Game show' };
  const KIND = { movie:'movie', movies:'movie', film:'movie', films:'movie', show:'tv', shows:'tv', series:'tv', tv:'tv' };
  const SORT = { best:'rated', top:'rated', 'top rated':'rated', 'highest rated':'rated', new:'newest', newest:'newest', latest:'newest', recent:'newest' };
  const FILL = new Set(['and', '&', '+', 'with']);
  function parse(text){
    let w = text.toLowerCase().replace(/[’']/g, '').replace(/[^a-z0-9&+\- ]/g, ' ').trim().split(/\s+/).filter(Boolean);
    const out = { m:[], t:[], ig:[], tvOk:true, mvOk:true, names:[], kind:null, sort:'popular', decade:'', year:0, left:0 };
    for(let i = 0; i < w.length; i++){
      const two = w[i] + ' ' + (w[i + 1] || ''), one = w[i], sing = one.replace(/ies$/, 'y').replace(/s$/, '');
      let hit = null, used = 1;
      if(w[i + 1] && (IG[two] || SORT[two] || KIND[two])){ hit = two; used = 2; } else if(IG[one] || SORT[one] || KIND[one]) hit = one; else if(IG[sing]) hit = sing;
      if(hit && IG[hit]){ const [m, t] = G[hit] || [null, null];
        if(m) out.m.push(...m); else out.mvOk = false;
        if(t) out.t.push(...t); else out.tvOk = false;
        IG[hit].forEach(g => { if(!out.ig.includes(g)) out.ig.push(g); });
        out.names.push(IG[hit].map(g => SHOWN[g] || g).join(' '));
      } else if(hit && KIND[hit]) out.kind = KIND[hit];
      else if(hit && SORT[hit]) out.sort = SORT[hit];
      else if(/^(19|20)\d0s$/.test(one)) out.decade = one;
      else if(/^\d0s$/.test(one)){ const d = +one.slice(0, 2); out.decade = (d >= 30 ? '19' : '20') + one; }
      else if(/^(19[2-9]\d|20[0-3]\d)$/.test(one)) out.year = +one;
      else if(FILL.has(one)) {}
      else out.left++;
      i += used - 1;
    }
    out.browse = !out.left && (out.names.length || out.decade || out.year) ? true : false;
    return out;
  }
  function defFor(p, tv){
    const ids = [...new Set(tv ? p.t : p.m)].join(',');
    const d = genreDef(tv, ids, p.sort, p.decade);
    if(p.year){ if(tv) d.params.first_air_date_year = p.year; else d.params.primary_release_year = p.year; }
    return d;
  }
  // a browse across both movies and series: one page of each, interleaved
  const _pageOf = pageOf;
  const cat = {};   // IMDb catalogs, loaded once per session: { g:[genre names], r:[[id, year, votes, rating x10, bits]] }
  const catalog = kind => cat[kind] || (cat[kind] = fetch(`${IMDB_DATA}g/${kind}.json`).then(r => r.ok ? r.json() : Promise.reject(r.status))
    .catch(e => { delete cat[kind]; throw e; }));
  const fset = (k, d) => { try{ const v = localStorage.getItem('lunar.f.' + k); return v == null ? d : JSON.parse(v); }catch(e){ return d; } };
  const lists = new Map();   // query -> the matching IMDb ids in order
  async function imdbList(q){
    const key = JSON.stringify(q); if(lists.has(key)) return lists.get(key);
    const one = async kind => {
      const c = await catalog(kind), bit = g => 1 << c.g.indexOf(g);
      const want = q.genres.reduce((a, g) => a | (c.g.includes(g) ? bit(g) : 0), 0);
      const quiet = fset('real', false) && !q.genres.some(g => ['Reality-TV', 'Talk-Show', 'News', 'Game-Show'].includes(g))
        ? ['Reality-TV', 'Talk-Show', 'News', 'Game-Show'].reduce((a, g) => a | bit(g), 0) : 0;
      let fv = +fset('votes', 0) || 0; if(fv && fv < 5000) fv *= 25;          // older setting values were TMDB vote counts
      const y0 = q.year || (q.decade ? +q.decade.slice(0, 4) : 0), y1 = q.year || (q.decade ? y0 + 9 : 9999);
      let l = c.r.filter(x => (x[4] & want) === want && !(x[4] & quiet) && x[2] >= fv && (!y0 || (x[1] >= y0 && x[1] <= y1)));
      if(q.sort === 'rated'){ const m = kind === 'tv' ? 5000 : 10000, C = 65;
        const w = x => (x[2] / (x[2] + m)) * x[3] + (m / (x[2] + m)) * C; l = l.map(x => [x, w(x)]).sort((a, b) => b[1] - a[1]).map(a => a[0]); }
      else if(q.sort === 'newest') l = l.slice().sort((a, b) => b[1] - a[1] || b[2] - a[2]);
      return l.map(x => ['tt' + String(x[0]).padStart(7, '0'), kind]);
    };
    const parts = await Promise.all(q.kinds.map(one));
    let out = parts[0];
    if(parts.length > 1){ out = []; const [a, b] = parts; for(let i = 0; i < Math.max(a.length, b.length); i++){ if(a[i]) out.push(a[i]); if(b[i]) out.push(b[i]); } }
    lists.set(key, out); return out;
  }
  async function imdbPage(q, page){
    const l = await imdbList(q), per = 20, part = l.slice((page - 1) * per, page * per), anime = fset('anime', false);
    const found = await Promise.all(part.map(([id, kind]) => cached('find:' + id, 24*30, async () => {
      const d = await tmdb('/find/' + id, { external_source:'imdb_id' });
      const hit = ((kind === 'tv' ? d.tv_results : d.movie_results) || [])[0];
      return hit ? (kind === 'tv' ? slimTV(hit) : slim(hit)) : null;
    }).catch(() => null)));
    const results = found.filter(m => m && !m.video && !(anime && m.lang === 'ja' && (m.genres || []).includes(16))); remember(results);
    return { page, total:Math.max(1, Math.ceil(l.length / per)), count:l.length, results };
  }
  pageOf = async function(def, page){
    if(def && def.imdb){ try{ return await imdbPage(def.imdb, page); }catch(e){ return pageOf(def.fallback, page); } }
    if(!def || !def.mix) return _pageOf(def, page);
    const parts = await Promise.all(def.mix.map(d => _pageOf(d, page).catch(() => ({ page, total:0, results:[] }))));
    const out = [], a = parts[0].results, b = parts[1].results;
    for(let i = 0; i < Math.max(a.length, b.length); i++){ if(a[i]) out.push(a[i]); if(b[i]) out.push(b[i]); }
    return { page, total:Math.max(...parts.map(x => x.total || 0)), results:out };
  };
  const esc2 = s => String(s).replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
  const gf = { sort:'popular', decade:'', genre:'' };
  // ---- franchises: searchable by name or nickname ----
  if(typeof SAGAS !== 'undefined' && !SAGAS.some(x => x.k === 'dcu'))
    SAGAS.splice(SAGAS.findIndex(x => x.k === 'dceu') + 1, 0, { k:'dcu', name:'DC Universe', u:1,
      extra:[['Superman', 2025], ['Supergirl', 2026], ['Clayface', 2026], ['Man of Tomorrow', 2027]] });
  const NICK = { mcu:['mcu', 'marvel', 'marvel cinematic universe', 'avengers'], sw:['star wars', 'starwars'], ww:['wizarding world', 'harry potter', 'hp', 'fantastic beasts'],
    me:['middle earth', 'lord of the rings', 'lotr', 'the hobbit', 'hobbit', 'tolkien'], bond:['james bond', 'bond', '007'], ff:['fast and furious', 'fast furious', 'fast & furious', 'f&f', 'fast saga'],
    mi:['mission impossible'], jp:['jurassic park', 'jurassic world', 'jurassic'], dceu:['dceu', 'dc extended universe', 'snyderverse', 'snyder verse'],
    dcu:['dcu', 'dc universe', 'new dc', 'dc studios'], mvrs:['monsterverse', 'godzilla', 'king kong', 'kong'], conj:['conjuring', 'conjuring universe', 'annabelle', 'the nun'],
    xmen:['x-men', 'xmen', 'x men', 'deadpool', 'wolverine'], trek:['star trek', 'startrek'], indy:['indiana jones', 'indy'], bttf:['back to the future', 'bttf'],
    gf:['godfather'], dk:['dark knight', 'nolan batman', 'dark knight trilogy'], jw:['john wick'], mtx:['matrix'], alien:['alien', 'aliens', 'xenomorph'],
    term:['terminator'], potc:['pirates of the caribbean', 'pirates'], rocky:['rocky', 'creed'], hg:['hunger games'], dune:['dune'], avtr:['avatar'], madmax:['mad max', 'furiosa'],
    bourne:['bourne', 'jason bourne'], dh:['die hard'], mib:['men in black', 'mib'], apes:['planet of the apes', 'apes'], tf:['transformers'], ocean:['oceans', "ocean's"],
    spidey:['spider-man raimi', 'raimi', 'sam raimi spider-man'], sv:['spider-verse', 'spiderverse', 'spider verse'], toy:['toy story'], shrek:['shrek'],
    dm:['despicable me', 'minions'], httyd:['how to train your dragon', 'httyd'], kfp:['kung fu panda'], ice:['ice age'], twi:['twilight'], scream:['scream'],
    hallo:['halloween', 'michael myers'], saw:['saw', 'jigsaw'], fd:['final destination'], pred:['predator'], ed:['evil dead'], hang:['hangover'], kb:['kill bill'],
    before:['before trilogy', 'before sunrise'], padd:['paddington'] };
  const norm = x => String(x).toLowerCase().replace(/&/g, ' and ').replace(/[’'.:]/g, '').replace(/[^a-z0-9]+/g, ' ').trim().replace(/^the /, '');
  function franchiseHits(text){
    const q = norm(text); if(!q) return { list:[] };
    if(/^(franchises?|all franchises|sagas?|series of films)$/.test(q)) return { all:true, list:[] };
    const exact = [], starts = [];
    SAGAS.forEach(sg => {
      const names = [sg.name, ...(NICK[sg.k] || [])].map(norm);
      if(names.includes(q)) exact.push(sg);
      else if(q.length >= 3 && names.some(n => n.startsWith(q) || (q.length >= 5 && n.split(' ').some(w => w.startsWith(q))))) starts.push(sg);
    });
    const list = [...exact, ...starts].slice(0, 4);
    return { list, one:exact.length === 1 ? exact[0] : (!exact.length && starts.length === 1 && q.length >= 4 ? starts[0] : null) };
  }
  function showFranchises(box, list){
    box.hidden = false;
    box.innerHTML = list.map(sg => `<button type="button" class="lfrc" data-saga="${sg.k}"><span class="lfrp"><span class="ph"></span></span>
      <span class="lfrt"><b>${esc2(sg.name)}</b><small>Loading…</small><i class="lfrb"><i></i></i></span><svg viewBox="0 0 24 24"><path d="M9 6l6 6-6 6"/></svg></button>`).join('');
    list.forEach(sg => loadSaga(sg).then(films => {
      const el = box.querySelector(`[data-saga="${sg.k}"]`); if(!el) return;
      const rel = films.filter(released), done = rel.filter(f => getR(f.id)).length, pic = (rel.length ? rel : films).find(f => f.poster);
      if(pic) el.querySelector('.lfrp').innerHTML = poster(pic.poster, '', 'w185', pic.title);
      el.querySelector('small').textContent = `${rel.length} film${rel.length === 1 ? '' : 's'} · ${done ? done + ' rated' : 'not started'}` + (films.length > rel.length ? ` · ${films.length - rel.length} coming` : '');
      el.querySelector('.lfrb i').style.width = rel.length ? (done / rel.length * 100) + '%' : '0';
    }).catch(() => { const el = box.querySelector(`[data-saga="${sg.k}"] small`); if(el) el.textContent = 'Could not load'; }));
    box.onclick = e => { const b = e.target.closest('.lfrc'); if(b){ remember2(); openRun(sagaByK(b.dataset.saga)); } };
  }
  let remember2 = () => {};
  // a franchise's films as one page of results
  const _pg2 = pageOf;
  pageOf = async function(def, page){
    if(def && def.saga){ const films = page === 1 ? await loadSaga(def.saga) : []; return { page, total:1, results:films }; }
    return _pg2(def, page);
  };
  buildGenreBrowse = function(){
    const v = $('#v-genres'); built.genres = true; window.__gsOn = false;
    v.innerHTML = `<div class="pad ltop gtop lsrch"><h1 class="lh1">Search</h1>
      <div class="ltools"><label class="lsearch"><svg viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6.5"/><path d="M15.5 15.5 20 20"/></svg><input type="search" id="gq" autocomplete="off" enterkeyhint="search" placeholder="Titles, genres, decades"></label>
      <button class="lclr" type="button" hidden>Clear</button></div>
      <div class="lseg" role="group" aria-label="Show">${[['all', 'All'], ['movie', 'Movies'], ['tv', 'Series']].map(([k, l]) => `<button type="button" data-k="${k}" class="${k === gb.kind ? 'on' : ''}">${l}</button>`).join('')}<button type="button" class="lfbtn" aria-haspopup="true"><span>Filter</span><svg viewBox="0 0 24 24"><path d="M7 10l5 5 5-5"/></svg></button></div>
      <div class="lfmenu" hidden></div></div>
      <div class="pad"><div class="lrec" hidden></div><div class="lfr" hidden></div>
      <div class="lsum" hidden></div><div class="grid browse" id="gres1"></div><div class="sent" id="gsent1" style="height:1px"></div><div class="msg" id="gmsg1"></div>
      <div class="lsum" id="gsum2" hidden></div><div class="grid browse" id="gres2"></div><div class="sent" id="gsent2" style="height:30px"></div><div class="msg" id="gmsg2"></div></div>`;
    const q = $('#gq', v), clr = $('.lclr', v), sum = $('.lsum', v), sum2 = $('#gsum2', v);
    const g1 = $('#gres1', v), g2 = $('#gres2', v), m1 = $('#gmsg1', v), m2 = $('#gmsg2', v), s1 = $('#gsent1', v), s2 = $('#gsent2', v);
    const stop = g => { g._gen = (g._gen || 0) + 1; g._obs?.disconnect(); g.innerHTML = ''; };
    // recent searches: kept when you press Search or open a result, shown while the bar is empty
    const rec = $('.lrec', v), RK = 'lunar.recent';
    const recent = () => { try{ return JSON.parse(localStorage.getItem(RK) || '[]'); }catch(e){ return []; } };
    const saveRecent = l => { try{ localStorage.setItem(RK, JSON.stringify(l.slice(0, 8))); }catch(e){} };
    const remember = text => { const t = text.trim(); if(t.length < 2) return; saveRecent([t, ...recent().filter(x => x.toLowerCase() !== t.toLowerCase())]); };
    const drawRecent = () => { const l = recent(), show = !gb.q.trim() && !gf.genre && l.length;
      rec.hidden = !show; if(!show) return;
      rec.innerHTML = `<div class="lrech"><span>Recent</span><button type="button" class="lrecall">Clear all</button></div>` + l.map(x =>
        `<div class="lreci"><button type="button" class="lrecq" data-q="${esc2(x)}"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/></svg><span>${esc2(x)}</span></button><button type="button" class="lrecx" data-q="${esc2(x)}" aria-label="Remove ${esc2(x)}"><svg viewBox="0 0 24 24"><path d="M7 7l10 10M17 7 7 17"/></svg></button></div>`).join(''); };
    rec.onclick = e => { const b = e.target.closest('button'); if(!b) return;
      if(b.classList.contains('lrecall')){ saveRecent([]); return drawRecent(); }
      if(b.classList.contains('lrecx')){ saveRecent(recent().filter(x => x !== b.dataset.q)); return drawRecent(); }
      q.value = b.dataset.q; gb.q = q.value; remember(gb.q); scrollTo(0, 0); load(); };
    g1.addEventListener('click', e => { if(e.target.closest('.pc')) remember(gb.q); }, true);
    remember2 = () => remember(gb.q);
    const load = () => {
      const t = gb.q.trim(); clr.hidden = !t; sum.hidden = sum2.hidden = true; m1.textContent = m2.textContent = '';
      stop(g1); stop(g2); drawRecent();
      const fOn = gf.sort !== 'popular' || gf.decade || gf.genre;
      const fr = $('.lfr', v); fr.hidden = true; fr.innerHTML = '';
      if(t && !gf.genre){
        const hits = franchiseHits(t);
        if(hits.all || hits.list.length){
          showFranchises(fr, hits.all ? SAGAS : hits.list);
          if(hits.all) return;
          if(hits.one){   // one clear franchise: its films in release order, then everything else that matches the name
            setPageSource({ title:hits.one.name, def:{ saga:hits.one } });
            sum.innerHTML = `<b class="lsm">Films in release order</b>`; sum.hidden = false;
            feed(null, g1, s1, m1, { saga:hits.one });
            sum2.innerHTML = `<b>More results</b>`; sum2.hidden = false;
            feed(null, g2, s2, m2, { path:'/search/multi', params:{ query:t }, tv:false });
            return;
          }
        }
      }
      if(!t && !gf.genre) return;            // an empty search shows nothing, unless a genre is picked in Filter
      const p = parse(t || gf.genre), kind = p.kind || gb.kind;
      if(t && gf.genre && p.browse && !p.names.length){ const x = parse(gf.genre); Object.assign(p, { m:x.m, t:x.t, ig:x.ig, mvOk:x.mvOk, tvOk:x.tvOk, names:x.names }); }
      else if(t && gf.genre && p.browse){ const x = parse(gf.genre); p.m.push(...x.m); p.t.push(...x.t); x.ig.forEach(g => { if(!p.ig.includes(g)) p.ig.push(g); }); p.mvOk = p.mvOk && x.mvOk; p.tvOk = p.tvOk && x.tvOk; if(!p.names.includes(x.names[0])) p.names.push(x.names[0]); }
      if(p.sort === 'popular') p.sort = gf.sort;
      if(!p.decade && !p.year) p.decade = gf.decade;
      const search = { path:kind === 'all' ? '/search/multi' : '/search/' + kind, params:{ query:t }, tv:kind === 'tv' };
      let browse = null;
      if(p.browse){
        const useM = kind !== 'tv', useT = kind !== 'movie';
        // old TMDB browse, only used if the IMDb catalog can't be loaded
        const fm = useM && p.mvOk && (p.m.length || !p.names.length), ft = useT && p.tvOk && (p.t.length || !p.names.length);
        const fallback = fm && ft ? { mix:[defFor(p, false), defFor(p, true)] } : fm ? defFor(p, false) : ft ? defFor(p, true) : { path:'/search/multi', params:{ query:t || gf.genre } };
        browse = { imdb:{ kinds:[useM && 'movie', useT && 'tv'].filter(Boolean), genres:p.ig, decade:p.decade, year:p.year, sort:p.sort }, fallback };
        {
          const what = useM && useT ? 'Movies and series' : useM ? 'Movies' : 'Series';
          const bits = [p.names.join(' + '), p.year || (p.decade ? p.decade.replace(/^\d\d(\d0s)$/, "'$1") : ''), { rated:'Top rated', newest:'Newest', popular:'' }[p.sort]].filter(Boolean);
          sum.innerHTML = `<b>${esc2(bits.join(' · '))}</b><span>${what}</span>`; sum.hidden = false;
        }
      }
      if(browse){
        setPageSource({ title:'Search', def:browse });
        feed(null, g1, s1, m1, browse);   // the whole catalog, 20 more at a time as you scroll
      } else {
        setPageSource({ title:'Search', def:search });
        feed(null, g1, s1, m1, search);
        // not one of Lunar's franchises, but maybe a film series TMDB knows ("Paddington", "Final Destination")
        if(t.length >= 3 && !fr.childElementCount){
          const gen = g1._gen, want = norm(t);
          tmdb('/search/collection', { query:t }).then(d => {
            if(g1._gen !== gen || gb.q.trim() !== t) return;
            const cols = (d.results || []).filter(c => norm(c.name.replace(/ Collection$/i, '')).includes(want)).slice(0, 2);
            if(!cols.length) return;
            showFranchises(fr, cols.map(c => { const k = 'c' + c.id; adhoc[k] = adhoc[k] || { k, name:c.name.replace(/ Collection$/i, ''), cid:[c.id] }; return adhoc[k]; }));
          }).catch(() => {});
        }
      }
    };
    let tm; q.value = gb.q;
    q.oninput = () => { clearTimeout(tm); clr.hidden = !q.value; tm = setTimeout(() => { gb.q = q.value; load(); }, 280); };
    q.onkeydown = e => { if(e.key === 'Enter'){ clearTimeout(tm); gb.q = q.value; remember(gb.q); q.blur(); load(); } };
    clr.onclick = () => { clearTimeout(tm); q.value = ''; gb.q = ''; load(); q.focus(); };
    // Filter dropdown: sort, decade and genre. Words typed in the search still win over it.
    const fb = $('.lfbtn', v), menu = $('.lfmenu', v);
    const GEN = [['', 'Any'], ...['action','adventure','animation','biography','comedy','crime','documentary','drama','family','fantasy','history','horror','music','musical','mystery','romance','sci-fi','sport','thriller','war','western','reality'].map(k => [k, k === 'sci-fi' ? 'Sci-Fi' : k[0].toUpperCase() + k.slice(1)])];
    const SECT = [['sort', 'Sort by', [['popular', 'Popular'], ['rated', 'Top rated'], ['newest', 'Newest']]],
      ['decade', 'Decade', [['', 'Any'], ['2020s', '2020s'], ['2010s', '2010s'], ['2000s', '2000s'], ['1990s', '1990s'], ['1980s', '1980s'], ['1970s', '1970s'], ['1960s', '1960s']]],
      ['genre', 'Genre', GEN]];
    const fLabel = () => { const n = (gf.sort !== 'popular') + !!gf.decade + !!gf.genre;
      fb.querySelector('span').textContent = n ? `Filter · ${n}` : 'Filter'; fb.classList.toggle('on', !!n); };
    // sort: one segmented row; decade: one row you can swipe; genre: a tidy 3-column grid; Reset / Done stay at the bottom
    const drawMenu = () => {
      const opt = (k, val, l, cls) => `<button type="button" data-f="${k}" data-val="${val}" class="${cls}${gf[k] === val ? ' on' : ''}" aria-pressed="${gf[k] === val}">${l}</button>`;
      const [sortS, decS, genS] = SECT;
      menu.innerHTML = `<div class="lfscroll">
        <div class="lfh">Sort by</div><div class="lfseg">${sortS[2].map(([v2, l]) => opt('sort', v2, l, 'lfs')).join('')}</div>
        <div class="lfh">Decade</div><div class="lfdec nodrag">${decS[2].map(([v2, l]) => opt('decade', v2, l.replace(/^(\d\d)(\d0s)$/, (m, a, b) => a === '19' || a === '20' ? m : m), 'lfd')).join('')}</div>
        <div class="lfh">Genre</div><div class="lfgen">${genS[2].map(([v2, l]) => opt('genre', v2, l, 'lfg')).join('')}</div></div>
        <div class="lfend"><button type="button" class="lfreset">Reset</button><button type="button" class="lfdone">Done</button></div>`;
      const on = menu.querySelector('.lfdec .on'); if(on) on.scrollIntoView({ block:'nearest', inline:'center' });
    };
    const closeMenu = () => { menu.hidden = true; fb.setAttribute('aria-expanded', 'false'); };
    fb.onclick = e => { e.stopPropagation(); if(!menu.hidden) return closeMenu(); drawMenu(); menu.hidden = false; fb.setAttribute('aria-expanded', 'true'); };
    menu.onclick = e => { e.stopPropagation(); const b = e.target.closest('button'); if(!b) return;
      if(b.classList.contains('lfdone')) return closeMenu();
      if(b.classList.contains('lfreset')){ gf.sort = 'popular'; gf.decade = ''; gf.genre = ''; }
      else gf[b.dataset.f] = b.dataset.val;
      drawMenu(); fLabel(); scrollTo(0, 0); load(); };
    document.addEventListener('click', e => { if(!menu.hidden && !e.target.closest('.lfmenu,.lfbtn')) closeMenu(); });
    fLabel();
    $('.lseg', v).onclick = e => { const b = e.target.closest('button'); if(!b || !b.dataset.k || b.dataset.k === gb.kind) return; gb.kind = b.dataset.k;
      $$('.lseg button[data-k]', v).forEach(x => x.classList.toggle('on', x === b)); scrollTo(0, 0); load(); };
    load();
  };
  // the tab itself: "Search" with a magnifier
  const tab = document.querySelector('.tb[data-v="genres"]');
  if(tab) tab.innerHTML = '<svg viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6.5"/><path d="M15.5 15.5 20 20"/></svg>Search';
  if(document.querySelector('#v-genres .gtop')) buildGenreBrowse();   // already built at start-up (Genres as start page)
})();
// Pull down at the top of Discover to get fresh Trending and rows
(function(){
  if(typeof buildDiscover !== 'function') return;
  let y0 = null, pulled = 0, el = null, busy = false;
  const ready = () => view === 'discover' && !sheetStack.length && window.scrollY <= 0 && !busy;
  const bar = () => el || (el = Object.assign(document.createElement('div'), { className:'ptr lptr' }), document.body.appendChild(el), el);
  const hide = () => { const b = bar(); b.style.opacity = 0; b.style.transform = 'translate(-50%, 0)'; };
  document.addEventListener('touchstart', e => { y0 = ready() && e.touches.length === 1 ? e.touches[0].clientY : null; pulled = 0; }, { passive:true });
  document.addEventListener('touchmove', e => {
    if(y0 == null) return;
    pulled = Math.max(0, e.touches[0].clientY - y0);
    if(pulled < 8){ bar().style.opacity = 0; return; }
    const p = Math.min(pulled / 90, 1), b = bar();
    b.textContent = p >= 1 ? 'Release to refresh' : 'Pull to refresh';
    b.style.opacity = p; b.style.transform = `translate(-50%, ${Math.min(pulled * 0.5, 50)}px)`;
  }, { passive:true });
  document.addEventListener('touchend', () => {
    if(y0 == null) return;
    const go = pulled >= 90; y0 = null;
    if(!go) return hide();
    busy = true; bar().textContent = 'Refreshing…';
    // forget saved list pages (Trending, rows) so they come straight from TMDB; title details and posters stay saved
    try{
      [...mem.keys()].forEach(k => { if(String(k).includes('page=')) mem.delete(k); });
      Object.keys(localStorage).forEach(k => { if(k.startsWith(CK) && k.includes('page=')) localStorage.removeItem(k); });
      Object.keys(sessionStorage).forEach(k => { if(k.startsWith(CK) && k.includes('page=')) sessionStorage.removeItem(k); });
    }catch(e){}
    built.discover = false; buildDiscover();
    setTimeout(() => { busy = false; hide(); }, 900);
  }, { passive:true });
})();
// Discover: no series rows (Your series, Trending series, New episodes)
(function(){
  if(typeof TVROWS === 'undefined') return;
  for(let i = TVROWS.length - 1; i >= 0; i--) if(['Trending series this week', 'New episodes this week'].includes(TVROWS[i].title)) TVROWS.splice(i, 1);
  if(typeof built === 'object' && built.discover && typeof buildDiscover === 'function') buildDiscover();
})();
// Discover rows: no Popular right now / In theaters / Popular series; Coming soon = movies and series that aren't out yet
(function(){
  if(typeof ROWS === 'undefined' || typeof TVROWS === 'undefined') return;
  const drop = (arr, names) => { for(let i = arr.length - 1; i > 0; i--) if(names.includes(arr[i].title)) arr.splice(i, 1); };
  drop(ROWS, ['Popular right now', 'In theaters']); drop(TVROWS, ['Popular series']);
  const day = n => { const d = new Date(Date.now() + n * 864e5); d.setMinutes(d.getMinutes() - d.getTimezoneOffset()); return d.toISOString().slice(0, 10); };
  const cs = ROWS.find(r => r.title === 'Coming soon');
  if(cs){
    const from = day(1), to = day(365);
    Object.assign(cs, { page:'Coming soon', future:true, mix:[
      { path:'/discover/movie', params:{ 'primary_release_date.gte':from, 'primary_release_date.lte':to, sort_by:'popularity.desc', with_release_type:'2|3' } },
      { path:'/discover/tv', tv:true, params:{ 'first_air_date.gte':from, 'first_air_date.lte':to, sort_by:'popularity.desc' } }] });
    delete cs.path;
  }
  // anything already out is left out of a "future" row
  const _p = pageOf;
  pageOf = async function(def, page){
    const d = await _p(def, page);
    if(!def || !def.future) return d;
    const today = day(0);
    return { ...d, results:d.results.filter(m => m.date && m.date > today) };
  };
  if(typeof built === 'object' && built.discover && typeof buildDiscover === 'function') buildDiscover();
})();
// Trending: "Spider-Man: Brand New Day" -> big "Spider-Man", then "Brand New Day" on one line underneath, shrunk to fit
(function(){
  function fit(h2){
    if(!h2 || h2.querySelector('.lht') || !h2.clientWidth) return;   // only once it's on screen, so it can be measured
    const t = h2.textContent, m = t.match(/^(.+?)(?::\s+|\s+[-–—]\s+)(.+)$/);
    if(!m) return;
    h2.innerHTML = `<span class="lht"></span><span class="lhs"></span>`;
    h2.querySelector('.lht').textContent = m[1]; const s = h2.querySelector('.lhs'); s.textContent = m[2];
    let size = 26; s.style.fontSize = size + 'px';
    while(size > 13 && s.scrollWidth > s.clientWidth + 1){ size -= 1; s.style.fontSize = size + 'px'; }
  }
  let t; new MutationObserver(() => { const h = document.querySelector('#v-discover .htx h2'); fit(h); clearTimeout(t); t = setTimeout(() => fit(document.querySelector('#v-discover .htx h2')), 60); })
    .observe(document.body, { subtree:true, childList:true, characterData:true });
})();
// Casting: what the TV shows while a title loads or is paused - wide artwork plus the year or episode
async function lunarCastInfo(meta){
  try{
    const tv = typeof meta.id === 'string', id = tv ? String(meta.id).slice(2) : meta.id;
    if(!id) return {};
    const d = await Promise.race([cached((tv ? 'castd:tv' : 'castd:mv') + id, 24*7, () => tmdb((tv ? '/tv/' : '/movie/') + id)), new Promise(r => setTimeout(() => r(null), 1200))]);
    if(!d) return {};
    const art = d.backdrop_path ? IMG + 'w1280' + d.backdrop_path : '';
    const year = (d.release_date || d.first_air_date || '').slice(0, 4);
    return { castArt:art, castSub:meta.label || year };
  }catch(e){ return {}; }
}
// Tabs and pages cross-fade: the one you leave stays on screen for a moment, fading out over the one coming in
(function(){
  if(typeof setView !== 'function') return;
  const _sv = setView;
  setView = function(v, o){
    const from = view, el = document.getElementById('v-' + from);
    const r = el && !el.hidden ? el.getBoundingClientRect() : null;
    const out = _sv.apply(this, arguments);
    if(r && view !== from && el.hidden && !matchMedia('(prefers-reduced-motion: reduce)').matches){
      el.hidden = false;
      Object.assign(el.style, { top:r.top + 'px', left:r.left + 'px', width:r.width + 'px', opacity:'1' });
      el.classList.add('lghost');
      requestAnimationFrame(() => requestAnimationFrame(() => { el.style.opacity = '0'; }));
      clearTimeout(el._lg);
      el._lg = setTimeout(() => { el.classList.remove('lghost'); ['top', 'left', 'width', 'opacity'].forEach(k => el.style[k] = ''); if(view !== from) el.hidden = true; }, 300);
    }
    return out;
  };
})();
// Trending card: show each film's poster, preferring one without text (the big title is already written over it)
(function(){
  const pick = async (id, fallback) => {
    try{
      const d = await cached('lposters:' + id, 24*7, () => tmdb('/movie/' + id + '/images', { include_image_language:'null,en' }));
      const ps = (d.posters || []).slice().sort((a, b) => (b.vote_average || 0) - (a.vote_average || 0) || (b.vote_count || 0) - (a.vote_count || 0));
      const clean = ps.find(x => x.iso_639_1 == null);
      return (clean && clean.file_path) || fallback || (ps[0] && ps[0].file_path) || '';
    }catch(e){ return fallback || ''; }
  };
  const size = () => (window.LDS ? 'w500' : 'w780');
  function fill(){
    document.querySelectorAll('#v-discover .hero .hcard[data-id]:not([data-lp])').forEach(c => {
      c.dataset.lp = '1';
      pick(c.dataset.id, c.dataset.poster).then(fp => {
        if(!fp) return;
        const img = new Image();
        img.onload = () => { c.style.backgroundImage = `url(${IMG}${size()}${fp})`; c.classList.add('lpok'); };
        img.src = IMG + size() + fp;
      });
    });
  }
  let t; new MutationObserver(() => { clearTimeout(t); t = setTimeout(fill, 30); }).observe(document.body, { subtree:true, childList:true });
})();
