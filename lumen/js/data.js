'use strict';
// Lumen: TMDB metadata, IMDb ratings, Real-Debrid library and streams. Loaded in order by index.html; all files share one global scope.
/* ================= TMDB ================= */
let inF = 0; const waitQ = [];
const slot = () => inF < 6 ? (inF++, Promise.resolve()) : new Promise(r => waitQ.push(r));
const release = () => { const n = waitQ.shift(); if(n) n(); else inF--; };
async function tmdb(path, params = {}){
  const key = store.get(K_TM, ''); if(!key) throw new Error('nokey');
  const url = new URL('https://api.themoviedb.org/3' + path);
  Object.entries(params).forEach(([k, v]) => url.searchParams.set(k, v));
  const opts = {};
  if(key.length > 40) opts.headers = { Authorization:'Bearer ' + key, accept:'application/json' }; else url.searchParams.set('api_key', key);
  for(let i = 0; ; i++){
    await slot(); let r;
    try{ r = await fetch(url, opts); }catch(e){ release(); throw new Error('blocked'); }
    release();
    if(r.status === 401) throw new Error('badkey');
    if((r.status === 429 || r.status >= 500) && i < 3){ await new Promise(res => setTimeout(res, 700 * (i + 1))); continue; }
    if(!r.ok) throw new Error('http ' + r.status);
    return r.json();
  }
}
// small details for a title page, kept for a week
// Genres and cast for every title, so search can find "Ryan Gosling" or "sci-fi". Kept until the title leaves the library.
const K_IDX = P + 'idx';
let idx = store.get(K_IDX, {}), idxT = null;
const saveIdx = () => { clearTimeout(idxT); idxT = setTimeout(() => store.set(K_IDX, idx), 800); };
let indexing = null;
function indexAll(){
  if(indexing || !store.get(K_TM, '')) return indexing;
  const need = titles().filter(t => !t.raw && !idx[t.id]);
  if(!need.length) return null;
  indexing = Promise.all(need.map(t => details(t).catch(() => {}))).finally(() => { indexing = null; busy(); store.set(K_IDX, idx); if(qi.value) drawResults(); });
  busy(); return indexing;
}
function busy(){ $('.sw').classList.toggle('busy', !!(syncing || indexing)); }
// IMDb ratings from the nightly dataset Rolling Credits uses (movies: shards by the id's last 3 digits; shows: one file each)
const IMDB_DATA = 'https://raw.githubusercontent.com/JWillHub/Claude-/imdb-data/';
async function imdbRating(tt, tv){
  const k = P + 'imdb.' + tt, c = store.get(k, null);
  if(c && Date.now() - c.at < 3 * 864e5) return c.r;
  try{
    let r = null;
    if(tv){ const sh = await imdbShow(tt); r = sh ? sh.r : null; }
    else { const x = await fetch(`${IMDB_DATA}m/${tt.slice(-3)}.json`); if(x.ok){ const m = (await x.json())[tt]; r = m ? m[0] : null; } }
    store.set(k, { r, at:Date.now() }); return r;
  }catch(e){ return null; }
}
// a show's IMDb file: overall rating plus every episode's ({ r, s:{ season:{ episode:rating } } })
const showMem = {};
async function imdbShow(tt){
  if(showMem[tt]) return showMem[tt];
  const k = P + 'imdbs.' + tt, c = store.get(k, null);
  if(c && Date.now() - c.at < 3 * 864e5) return showMem[tt] = c;
  try{
    const x = await fetch(`${IMDB_DATA}tv/${tt.slice(-2)}/${tt}.json`); if(!x.ok) return null;
    const j = await x.json(), out = { r:j.r || null, s:{}, at:Date.now() };
    for(const [sn, eps] of Object.entries(j.s || {})){ out.s[sn] = {}; for(const e of eps) if(e[1]) out.s[sn][e[0]] = e[1]; }
    store.set(k, out); return showMem[tt] = out;
  }catch(e){ return null; }
}
async function details(m){
  const k = P + 'd.' + m.id, c = store.get(k, null);
  if(c && c.v === 5 && Date.now() - c.at < 7 * 864e5) return c;
  if(typeof m.id !== 'number' && !m.tv) return null;
  const d = await tmdb(m.tv ? '/tv/' + m.tid : '/movie/' + m.id, { append_to_response:(m.tv ? 'aggregate_credits' : 'credits') + ',images,external_ids', include_image_language:'en,null' });
  const cr = (m.tv ? d.aggregate_credits : d.credits) || {};
  const logos = ((d.images || {}).logos || []).sort((a, b) => (b.iso_639_1 === 'en') - (a.iso_639_1 === 'en') || b.vote_average - a.vote_average);
  const bestImg = a => (a || []).slice().sort((p, q) => (q.vote_average - p.vote_average) || (q.vote_count - p.vote_count))[0];
  const clean = bestImg(((d.images || {}).posters || []).filter(x => !x.iso_639_1));   // textless key art
  const dir = m.tv ? (d.created_by || []).map(x => x.name) : ((cr.crew || []).filter(x => x.job === 'Director').map(x => x.name));
  const out = { v:5, at:Date.now(), dir:[...new Set(dir)].slice(0, 2), imdb:d.imdb_id || (d.external_ids || {}).imdb_id || null, art:clean ? clean.file_path : null, logo:logos[0] ? logos[0].file_path : null, logoAr:logos[0] ? logos[0].aspect_ratio : 0, backdrop:d.backdrop_path, overview:d.overview || '', runtime:d.runtime || (d.episode_run_time || [])[0] || 0,
    genres:(d.genres || []).map(g => g.name), cast:(cr.cast || []).slice(0, 12).map(c => c.name), vote:d.vote_average || 0, seasons:(d.seasons || []).filter(s => s.season_number > 0).length };
  store.set(k, out);
  idx[m.id] = { g:out.genres, c:out.cast }; saveIdx();
  return out;
}
async function seasonEps(tid, n){
  const k = P + 'd.s' + tid + '.' + n, c = store.get(k, null);
  if(c && c.v === 2 && Date.now() - c.at < 3 * 864e5) return c.eps;
  const d = await tmdb(`/tv/${tid}/season/${n}`);
  const eps = {}; (d.episodes || []).forEach(e => { eps[e.episode_number] = { name:e.name, still:e.still_path, rt:e.runtime, ov:e.overview || '', air:e.air_date || '' }; });
  store.set(k, { v:2, at:Date.now(), eps }); return eps;
}

/* ================= Real-Debrid ================= */
// Browsers can't call Real-Debrid directly; requests go through the rc-relay worker (allowed for jwillhub.github.io)
const RD_API = NATIVE ? 'https://api.real-debrid.com/rest/1.0' : 'https://rc-relay-3cfe.jwill-personalacc.workers.dev/rd';
async function rd(path, opt = {}){
  const key = store.get(K_RD, ''); if(!key) throw new Error('rdnokey');
  const u = new URL(RD_API + path); Object.entries(opt.q || {}).forEach(([k, v]) => u.searchParams.set(k, v));
  // the app calls Real-Debrid directly with the token in the address; in a browser the relay that is live only reads
  // the token from the Authorization header (it answers 401 "No token" otherwise), so send it there
  const init = {};
  if(NATIVE) u.searchParams.set('auth_token', key); else init.headers = { Authorization:'Bearer ' + key };
  if(opt.form){ init.method = 'POST'; init.body = new URLSearchParams(opt.form).toString(); init.headers = { ...(init.headers || {}), 'Content-Type':'application/x-www-form-urlencoded' }; }
  let r; try{ r = await fetch(u, init); }catch(e){ throw new Error('rdblocked'); }
  if(r.status === 401) throw new Error('rdbadkey');
  if(r.status === 403) throw new Error('rddenied');
  if(r.status === 204) return null;
  if(!r.ok){ let m = 'http ' + r.status; try{ const j = await r.json(); if(j.error) m = String(j.error).replace(/_/g, ' '); }catch(e){} throw new Error(m); }
  return r.json();
}
const errMsg = e => ({ rdnokey:'Add your Real-Debrid token in Settings.', rdbadkey:'Real-Debrid rejected the token. Check it in Settings.',
  rddenied:'Real-Debrid refused the request. Check your subscription.', rdblocked:'Could not reach Real-Debrid. Check your connection.',
  nokey:'Add your TMDB key in Settings.', badkey:'TMDB rejected the key. Check it in Settings.', blocked:'Could not reach TMDB.' })[e.message] || 'Something went wrong (' + e.message + ').';

const VIDEO = /\.(mkv|mp4|m4v|avi|mov|webm|ts|wmv)$/i;
// CUT: tags that end a title wherever they are. SOFT: tag words that can also be part of a title
// ("The Web", "Extended Family"), so they end it only when no year does and never as its first word.
const CUT = /\b(S\d{1,2}(E\d{1,3})*|Season\s*\d+|\d{1,2}x\d{2}|(the )?complete series|2160p|1080p|720p|480p|4k|uhd|blu ?ray|brrip|bdrip|web ?dl|webrip|hdtv|dvdrip|remux|x26[45]|h ?26[45]|hevc|10bit)\b/i;
const SOFT = /\b(web|complete|proper|repack|extended|unrated|imax|hdr|multi)\b/gi;
function parseName(n){
  let t = String(n || '').replace(VIDEO, '').replace(/^\s*(\[[^\]]*\]|www\.\S+)\s*[-–]?\s*/i, '').replace(/[._]+/g, ' ').replace(/\s+/g, ' ').trim();
  const tv = /\bS\d{1,2}(E\d{1,3})*\b|\bSeason\s*\d+|\b\d{1,2}x\d{2}\b|\bComplete Series\b/i.test(t);
  const c = t.search(CUT); let head = c > 0 ? t.slice(0, c) : t, year = null, at = -1;
  for(const m of head.matchAll(/(?:^|[\s(\[])((?:19|20)\d{2})(?=[\s)\]]|$)/g)) if(m.index > 0){ year = m[1]; at = m.index; }
  if(at > 0) head = head.slice(0, at);
  else for(const m of head.matchAll(SOFT)) if(m.index > 0){ head = head.slice(0, m.index); break; }
  return { title:head.replace(/[\[(][^\])]*[\])]/g, ' ').replace(/[\s\-–:(\[]+$/, '').replace(/\s+/g, ' ').trim() || t, year, tv };
}
const epOf = p => { const m = String(p).match(/S(\d{1,2})\s?E(\d{1,3})/i) || String(p).match(/\b(\d{1,2})x(\d{2})\b/); return m ? { s:+m[1], e:+m[2] } : null; };
const qualOf = n => { const m = String(n).match(/2160p|1080p|720p|480p|\b4k\b/i); return m ? m[0].toLowerCase().replace('4k', '2160p') : ''; };

let lib = store.get(K_LIB, null) || { synced:0, items:{} };
let prog = store.get(K_PROG, {}), done = store.get(K_DONE, {});
const saveLib = () => store.set(K_LIB, lib);
function saveProg(){ Object.keys(prog).sort((a, b) => prog[b].at - prog[a].at).slice(60).forEach(k => delete prog[k]); store.set(K_PROG, prog); store.set(K_DONE, done); if(typeof widgetSoon === 'function') widgetSoon(); }
// An episode was watched to the end. seq: the show's episodes in order ({ key, tid, link, label }), or null for a film.
// Continue Watching then points at the next episode, from its start, instead of falling back to an older
// half-watched one (or dropping the show); episodes before this one that were left part-way are dropped.
function finishEp(key, seq, d, o){
  done[key] = Date.now(); delete prog[key];
  const list = Array.isArray(seq) ? seq : [], i = list.findIndex(x => x && x.key === key);
  if(i < 0) return;
  list.slice(0, i).forEach(x => { delete prog[x.key]; });
  const nx = list[i + 1]; if(!nx || !nx.key || !nx.tid) return;
  if(prog[nx.key]){ prog[nx.key].at = Date.now(); return; }
  o = o || {};
  prog[nx.key] = { t:0, d:d > 0 ? d : 0, at:Date.now(), tid:nx.tid, id:o.id, title:o.title, name:o.title, label:nx.label || '', link:nx.link || null, poster:o.poster || null, next:true };
}

async function matchItem(it){
  const q = parseName(it.name), path = q.tv ? '/search/tv' : '/search/movie', yk = q.tv ? 'first_air_date_year' : 'year';
  for(const params of (q.year ? [{ query:q.title, [yk]:q.year }, { query:q.title }] : [{ query:q.title }])){
    const r = ((await tmdb(path, { include_adult:'false', ...params })).results || [])[0];
    if(r) return q.tv ? { id:'tv' + r.id, tid:r.id, tv:true, title:r.name, year:(r.first_air_date || '').slice(0, 4), poster:r.poster_path }
                      : { id:r.id, title:r.title, year:(r.release_date || '').slice(0, 4), poster:r.poster_path };
  }
  return null;
}
let syncing = null;
function sync(){
  if(syncing) return syncing;
  $('#sync').classList.add('spin');
  setTimeout(busy);
  syncing = (async () => {
    const all = [];
    for(let page = 1; page <= 40; page++){ const l = await rd('/torrents', { q:{ page, limit:500 } }) || []; all.push(...l); if(l.length < 500) break; }
    const items = {};
    all.filter(t => t.status === 'downloaded').forEach(t => { const o = lib.items[t.id]; items[t.id] = o && o.name === t.filename ? o : { name:t.filename, bytes:t.bytes, added:t.added }; });
    lib.items = items;
    Object.keys(prog).forEach(k => { if(prog[k].tid && !items[prog[k].tid]) delete prog[k]; }); saveProg();
    let fatal = null;
    if(store.get(K_TM, '')) await Promise.all(Object.values(items).filter(it => it.m === undefined).map(async it => {
      if(fatal) return;
      try{ it.m = await matchItem(it); }catch(e){ if(['nokey', 'badkey', 'blocked'].includes(e.message)) fatal = e; }
    }));
    lib.synced = Date.now(); saveLib();
    if(fatal) throw fatal;
  })();
  syncing.finally(() => { syncing = null; $('#sync').classList.remove('spin'); busy(); refresh(); indexAll(); }).catch(() => {});
  return syncing;
}
// One entry per title; a film or show with several torrents (copies, seasons) shows once.
// Worked out once and reused until the library changes (a sync swaps lib.items and stamps lib.synced).
function titles(){
  const c = titles._c;
  if(c && c.items === lib.items && c.synced === lib.synced) return c.list.slice();
  const at = new Map();
  Object.entries(lib.items).forEach(([tid, it]) => {
    const m = it.m || (() => { const q = parseName(it.name); return { id:'rd:' + tid, title:q.title, year:q.year || '', tv:q.tv, poster:null, raw:true }; })();
    // unmatched copies of one title (same name, year and kind) group together too
    const key = m.raw ? 'raw|' + m.title.toLowerCase() + '|' + m.year + '|' + (m.tv ? 1 : 0) : m.id;
    const t = at.get(key) || { ...m, tors:[], added:'' };
    t.tors.push(tid); if((it.added || '') > t.added) t.added = it.added || '';
    at.set(key, t);
  });
  const list = [...at.values()], byId = new Map(), byTor = new Map();
  list.forEach(t => { byId.set(String(t.id), t); t.tors.forEach(x => byTor.set(x, t)); });
  titles._c = { items:lib.items, synced:lib.synced, list, byId, byTor };
  return list.slice();
}
const titleById = id => (titles(), titles._c.byId.get(String(id)));
// the title a torrent belongs to
const titleOfTor = tid => (titles(), titles._c.byTor.get(tid));
const progOf = t => Object.values(prog).filter(p => t.tors.includes(p.tid)).sort((a, b) => b.at - a.at)[0] || null;
const lastWatched = t => Math.max(0, ...Object.values(prog).filter(p => t.tors.includes(p.tid)).map(p => p.at),
  ...Object.entries(done).filter(([k]) => t.tors.includes(k.split('|')[0])).map(([, v]) => v));

const infoMem = {};
async function files(tid){
  const c = infoMem[tid]; if(c) return c;
  const info = await rd('/torrents/info/' + encodeURIComponent(tid));
  const sel = (info.files || []).filter(f => f.selected), links = info.links || [];
  let fs = sel.length === links.length ? sel.map((f, i) => ({ path:f.path, bytes:f.bytes, link:links[i] })) : links.length === 1 ? [{ path:info.filename, bytes:info.bytes, link:links[0] }] : [];
  fs = fs.filter(f => VIDEO.test(f.path) && !/(^|[\W_])sample([\W_]|$)/i.test(f.path)).map(f => ({ ...f, tid }));
  return infoMem[tid] = fs;
}
const linkMem = {};
const pickUrl = o => !o ? null : typeof o === 'string' ? o : o.full || Object.values(o).find(x => typeof x === 'string') || null;
async function stream(link, fresh){
  const c = linkMem[link]; if(!fresh && c && Date.now() - c.at < 3 * 3600e3) return c;
  const u = await rd('/unrestrict/link', { form:{ link } });
  return linkMem[link] = { url:u.download, name:u.filename, size:u.filesize, id:u.id, streamable:u.streamable, at:Date.now(), tc:null };
}
async function transcode(s){
  if(s.tc) return s.tc; s.tc = {};
  if(s.streamable && s.id) try{ const t = await rd('/streaming/transcode/' + encodeURIComponent(s.id)); s.tc = { hls:pickUrl(t && t.apple), mp4:pickUrl(t && t.liveMP4) }; }catch(e){}
  return s.tc;
}

