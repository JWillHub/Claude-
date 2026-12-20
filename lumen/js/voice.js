'use strict';
// Lumen: voice search. Say a title (or "the next episode") and Lumen starts it on the TV you used last, after a short countdown.
// In the Android app: the phone's speech recognition and the Chromecast TVs on the network come from the RCVoice plugin.
// In a browser: the browser's own speech recognition (Chrome, Safari), and it plays on that screen. Loaded in order by index.html.
/* ================= voice search ================= */
const NUMW = { zero:0, one:1, won:1, two:2, to:2, too:2, three:3, four:4, for:4, five:5, six:6, seven:7, eight:8, nine:9, ten:10, eleven:11, twelve:12, thirteen:13,
  fourteen:14, fifteen:15, sixteen:16, seventeen:17, eighteen:18, nineteen:19, twenty:20, first:1, second:2, third:3, fourth:4, fifth:5, sixth:6, seventh:7, eighth:8, ninth:9, tenth:10 };
const numOf = w => /^\d+$/.test(w) ? +w : NUMW[w] != null ? NUMW[w] : null;
// What was said, worked out: { q: the title asked for, next: carry on (next episode / resume), s, e, where: 'phone' | 'tv' | null, tv: words naming the TV }
function parseVoice(text){
  let t = ' ' + String(text || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[’']/g, '').replace(/[^a-z0-9]+/g, ' ').trim() + ' ';
  const out = { q:'', next:false, s:0, e:0, where:null, tv:'' };
  // where to play it: "... on my phone", "... here", "... on the upstairs TV"
  let m = t.match(/ (?:on|to) (?:the |my |this )?(?:phone|cell|mobile)(?: please)? $/) || t.match(/ (?:right )?here(?: please)? $/);
  if(m){ out.where = 'phone'; t = t.slice(0, m.index) + ' '; }
  else if((m = t.match(/ (?:on|to) (?:the |my )?((?:(?!on |to )[a-z0-9]+ ){0,3}?)(?:tv|television|chromecast|telly)(?: please)? $/))){ out.where = 'tv'; out.tv = m[1].trim(); t = t.slice(0, m.index) + ' '; }
  // polite and wake words, then the verb
  const lead = / (?:hey |ok |okay )?(?:lumen |please |can you |could you |would you |i want to |i wanna |i would like to |id like to |lets |let s |go ahead and |just )+/y;
  for(let i = 0; i < 3; i++){ lead.lastIndex = 0; const lm = lead.exec(t); if(lm) t = ' ' + t.slice(lm[0].length); }
  t = t.replace(/ please $/, ' ');
  // carry on: "next episode", "the next one", "continue watching", "keep watching", "resume", "where i left off"
  // the plain words (resume, continue, next) only count at the start, so a title like "The Next Karate Kid" still works
  const NEXT = / (?:play |watch |start |put on )?(?:the )?(?:next episode|next ep|next one|continue watching|keep watching|pick up where i left off|where i left off|carry on watching|carry on)(?: (?:of|for|in|on))? /;
  const NEXT0 = /^ (?:play |watch |start |put on )?(?:the )?(?:(?:resume|continue)(?: (?:of|for|in|on))? |next (?:(?:of|for|in|on) |$))/;
  if((m = t.match(NEXT)) || (m = t.match(NEXT0))){ out.next = true; t = t.slice(0, m.index) + ' ' + t.slice(m.index + m[0].length); }
  // season and episode: "season 2 episode 3", "s2 e3", "episode 4"
  const W = '(\\d+|' + Object.keys(NUMW).join('|') + ')';
  if((m = t.match(new RegExp(' s ?(\\d{1,2}) ?e ?(\\d{1,3}) ')))){ out.s = +m[1]; out.e = +m[2]; t = t.replace(m[0], ' '); }
  if((m = t.match(new RegExp(' (?:the )?season ' + W + '(?: (?:and )?(?:episode|ep|chapter) ' + W + ')? ')))){ out.s = numOf(m[1]) || 0; out.e = m[2] ? numOf(m[2]) || 0 : 0; t = t.replace(m[0], ' '); }
  if(!out.e && (m = t.match(new RegExp(' (?:the )?(?:episode|ep|chapter) ' + W + '(?: of (?:the )?season ' + W + ')? ')))){ out.e = numOf(m[1]) || 0; if(m[2]) out.s = numOf(m[2]) || 0; t = t.replace(m[0], ' '); }
  if(!out.s && (m = t.match(new RegExp(' (?:of |from |in )?(?:the )?' + W + '(?:st|nd|rd|th)? season ')))){ out.s = numOf(m[1]) || 0; t = t.replace(m[0], ' '); }
  t = t.replace(/ (?:of|from|in)\s*$/, ' ');
  // the verb, if it's still there ("play dune", "watch the bear")
  t = t.replace(/^ (?:play|watch|put on|start|open|find|search for|search|show me|show|stream|load)\b/, ' ');
  t = t.replace(/^ (?:of|from|in) /, ' ').replace(/ (?:of|from|in) $/, ' ').replace(/ (?:movie|film|the show|show|series|tv show)\s*$/, ' ').replace(/^ (?:the movie|the film|the show|the series|movie|film) /, ' ');
  out.q = t.replace(/\s+/g, ' ').trim();
  return out;
}
// How well a title matches what was said: 0 (not at all) to 1 (exactly). Small mishearings and number words are allowed for.
function voiceScore(q, title){
  const toks = s => norm(s).split(' ').filter(w => w && !['the', 'a', 'an', 'and', 'of'].includes(w)).map(w => numOf(w) != null ? String(numOf(w)) : w);
  const a = toks(q), b = toks(title);
  if(!a.length || !b.length) return 0;
  if(a.join(' ') === b.join(' ')) return 1;
  const near = (x, y) => {
    if(x === y) return true;
    if(x.length >= 4 && y.length >= 4 && (x.startsWith(y) || y.startsWith(x))) return true;
    if(Math.min(x.length, y.length) < 5 || Math.abs(x.length - y.length) > 1) return false;
    let d = 0, i = 0, j = 0;   // one letter added, dropped or swapped
    while(i < x.length && j < y.length){ if(x[i] === y[j]){ i++; j++; continue; } if(++d > 1) return false; if(x.length > y.length) i++; else if(y.length > x.length) j++; else { i++; j++; } }
    return d + (x.length - i) + (y.length - j) <= 1;
  };
  const used = new Set(); let hit = 0;
  a.forEach(w => { const k = b.findIndex((y, i) => !used.has(i) && near(w, y)); if(k >= 0){ used.add(k); hit++; } });
  let sc = 2 * hit / (a.length + b.length);
  if(hit === a.length && b[0] && near(a[0], b[0])) sc = Math.max(sc, 0.62 + 0.3 * hit / b.length);   // said the start of a longer title
  return Math.round(sc * 1000) / 1000;
}
// the library's titles that best fit what was said (and the recogniser's other guesses), best first
function voiceFind(qs){
  const best = new Map();
  titles().forEach(t => {
    let s = 0; qs.forEach((q, i) => { if(q) s = Math.max(s, voiceScore(q, t.title) - i * 0.02); });
    if(s >= 0.5) best.set(t, s);
  });
  return [...best].sort((x, y) => y[1] - x[1] || lastWatched(y[0]) - lastWatched(x[0])).slice(0, 6).map(x => x[0]);
}
// shows watched most recently first (for "the next episode")
const recentShows = () => titles().filter(t => t.tv && lastWatched(t) > 0).sort((a, b) => lastWatched(b) - lastWatched(a));

// What to play for a title: { o (what play() takes), label, sub } or { err }
async function voicePlan(t, cmd){
  const all = (await Promise.all(t.tors.map(files))).flat();
  if(!all.length) return { err:`${t.title} has no video files in Real-Debrid` };
  const eps = all.filter(f => epOf(f.path));
  if(t.tv || eps.length > 1){
    const list = epList(eps.length ? eps : all);
    let x = null;
    if(cmd.s || cmd.e){
      const last = progOf(t), lastEp = last ? epOf(last.label || '') : null;
      const s = cmd.s || (lastEp ? lastEp.s : 0) || (list[0] && list[0].ep.s) || 1, e = cmd.e || 1;
      x = list.find(y => y.ep.s === s && y.ep.e === e);
      if(!x) return { err:`Season ${s} episode ${e} of ${t.title} isn't in your library` };
    } else {
      const last = Object.entries(prog).filter(([, p]) => t.tors.includes(p.tid)).sort((a, b) => b[1].at - a[1].at)[0];
      x = (last && list.find(y => y.tid + '|' + y.path === last[0])) || list.find(y => !done[y.tid + '|' + y.path]) || list[0];
    }
    if(!x) return { err:`Couldn't find an episode of ${t.title}` };
    const k = x.tid + '|' + x.path, p = prog[k], label = x.ep.s ? `S${x.ep.s} E${x.ep.e}` : '';
    const at = i => { const y = list[i], nx = list[i + 1];
      return { f:y, title:t.title, id:t.id, poster:t.poster, label:y.ep.s ? `S${y.ep.s} E${y.ep.e}` : '', next:nx ? () => play(at(i + 1)) : null,
        tv:true, tmdbId:t.tid || 0, ep:y.ep, queue:list.slice(i + 1, i + 41).filter(z => z.ep && z.ep.s), all:list }; };
    return { o:at(list.indexOf(x)), label, sub:p && p.t ? left(p) : p || cmd.next ? 'Up next' : '' };
  }
  const f = all.find(v => prog[v.tid + '|' + v.path]) || all.slice().sort((a, b) => b.bytes - a.bytes)[0], p = prog[f.tid + '|' + f.path];
  return { o:{ f, title:t.title, id:t.id, poster:t.poster }, label:t.year || '', sub:p && p.t ? left(p) : '' };
}

/* ---------- the overlay ---------- */
const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
const K_VWHERE = P + 'voice.where';
const V = { on:false, rec:null, tvs:[], last:'', connected:'', pick:null, picked:false, plan:null, t:null, cmd:null, alts:[], others:[], tick:0, left:0, busy:false };
const vbox = $('#vbox');
const VMIC = '<svg class="ico" viewBox="0 0 24 24"><rect x="9" y="3" width="6" height="11.5" rx="3"/><path d="M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"/></svg>';
let vPlug = null;
const voicePlug = () => { if(vPlug) return vPlug; const C = window.Capacitor || {}; try{ vPlug = (C.Plugins && C.Plugins.RCVoice) || C.registerPlugin('RCVoice'); }catch(e){ vPlug = null; } return vPlug; };
if(NATIVE || SR) $('#vmic').hidden = false;
$('#vmic').onclick = e => { e.preventDefault(); e.stopPropagation(); qi.blur(); voiceOpen(); };
if(NATIVE){
  const pl0 = voicePlug();
  if(pl0){
    pl0.addListener('partial', e => { if(V.on && V.rec && e && e.text) $('#vsaid') && ($('#vsaid').textContent = '“' + e.text + '”'); });
    pl0.addListener('level', e => { if(V.on && V.rec) $('#voice').style.setProperty('--vl', (e && e.v) || 0); });
    pl0.addListener('state', e => { const l = $('#vlab'); if(V.on && V.rec && l && e) l.textContent = e.state === 'thinking' ? 'One moment' : 'Listening'; });
    pl0.addListener('tvs', e => { if(!V.on) return; vTvs(e); });
  }
}
function vTvs(r){
  if(!r) return;
  V.tvs = Array.isArray(r.tvs) ? r.tvs : []; V.last = r.last || V.last; V.connected = r.connected || '';
  if(r.where) store.set(K_VWHERE, r.where);
  if(V.plan && !V.picked){ vDefault(); }
  if(V.plan) vDrawPills();
}
function voiceOpen(){
  if(V.on) return;
  if(!store.get(K_RD, '')){ toast('Add your Real-Debrid token in Settings first'); return; }
  V.on = true; V.plan = null; V.picked = false; V.pick = null; V.busy = false; clearInterval(V.tick);
  const el = $('#voice'); el.classList.add('open'); document.body.classList.add('voicing');
  pushLayer('voice', voiceShut);
  if(NATIVE){ const pl = voicePlug(); if(pl) pl.scan({ on:true }).then(vTvs).catch(() => {}); }
  vListen();
}
function voiceShut(){
  V.on = false; clearInterval(V.tick);
  if(V.rec){ try{ V.rec.abort ? V.rec.abort() : null; }catch(e){} V.rec = null; }
  if(NATIVE){ const pl = voicePlug(); if(pl){ pl.cancel().catch(() => {}); pl.scan({ on:false }).catch(() => {}); } }
  $('#voice').classList.remove('open'); document.body.classList.remove('voicing');
  $('#voice').style.removeProperty('--vl');
}
const vClose = () => { if(layers.length && layers[layers.length - 1].name === 'voice') back(); else voiceShut(); };
$('#voice').addEventListener('click', e => { if(e.target.id === 'voice') vClose(); });

function vListen(){
  V.plan = null; clearInterval(V.tick);
  vbox.innerHTML = `<div class="vring" id="vring">${VMIC}</div><div class="vlab" id="vlab">Listening</div>
    <div class="vsaid" id="vsaid">Say a title, or “the next episode”</div>
    <div class="vrow"><button class="vpill glass press" id="vcancel">Cancel</button></div>`;
  $('#vcancel').onclick = vClose;
  $('#vring').onclick = () => { if(NATIVE){ const pl = voicePlug(); if(pl) pl.stop().catch(() => {}); } else if(V.rec && V.rec.stop) V.rec.stop(); };
  if(NATIVE){
    const pl = voicePlug(); if(!pl){ vSay("Voice search isn't available in this version of the app"); return; }
    V.rec = { native:true };
    pl.listen({}).then(r => {
      if(!V.on) return; V.rec = null; $('#voice').style.removeProperty('--vl');
      if(!r || r.cancelled) return;
      if(r.error === 'nomatch') return vSay("I didn't catch that", true);
      if(r.error === 'nomic') return vSay('Lumen needs the microphone for voice search. You can allow it in Android Settings, Apps, Lumen.');
      if(r.error === 'network') return vSay("Speech recognition needs the internet, and it couldn't connect", true);
      if(r.error) return vSay("Speech recognition stopped. Try again?", true);
      vHeard(r.text || '', Array.isArray(r.alts) ? r.alts : []);
    }).catch(e => {
      if(!V.on) return; V.rec = null;
      const m = String(e && (e.message || e.code || e));
      vSay(/NO_MIC/.test(m) ? 'Lumen needs the microphone for voice search. Tap the mic again to allow it.' : /NO_SPEECH/.test(m) ? 'This phone has no speech recognition. The Google app provides it on most phones.' : "Voice search couldn't start", !/NO_SPEECH/.test(m));
    });
    return;
  }
  // browser
  let rec;
  try{ rec = new SR(); }catch(e){ vSay("This browser can't do voice search"); return; }
  V.rec = rec; rec.lang = navigator.language || 'en-US'; rec.interimResults = true; rec.maxAlternatives = 5; rec.continuous = false;
  let fin = null;
  rec.onresult = ev => {
    let txt = ''; for(let i = 0; i < ev.results.length; i++) txt += ev.results[i][0].transcript;
    const s = $('#vsaid'); if(s && txt) s.textContent = '“' + txt.trim() + '”';
    const last = ev.results[ev.results.length - 1];
    if(last && last.isFinal) fin = { text:txt.trim(), alts:Array.from({ length:last.length }, (_, i) => String(last[i].transcript || '').trim()) };
  };
  rec.onerror = ev => { if(!V.on || V.rec !== rec) return; V.rec = null;
    if(ev.error === 'aborted') return;
    vSay(ev.error === 'not-allowed' || ev.error === 'service-not-allowed' ? 'Allow the microphone for this site to use voice search' : ev.error === 'no-speech' ? "I didn't hear anything" : ev.error === 'network' ? "Speech recognition couldn't connect" : "Voice search stopped", ev.error !== 'not-allowed'); };
  rec.onend = () => { if(!V.on || V.rec !== rec) return; V.rec = null; if(fin) vHeard(fin.text, fin.alts); else vSay("I didn't catch that", true); };
  try{ rec.start(); }catch(e){ V.rec = null; vSay("Voice search couldn't start", true); }
}
// a message in the overlay, with Try again where that makes sense
function vSay(msg, again){
  clearInterval(V.tick); V.plan = null;
  vbox.innerHTML = `<div class="vring dim">${VMIC}</div><div class="vmsg">${esc(msg)}</div>
    <div class="vrow">${again ? '<button class="vpill glass on press" id="vagain">Try again</button>' : ''}<button class="vpill glass press" id="vcancel">Close</button></div>`;
  $('#vcancel').onclick = vClose;
  if($('#vagain')) $('#vagain').onclick = vListen;
}
async function vHeard(text, alts){
  const cmd = parseVoice(text);
  V.cmd = cmd;
  const qs = [cmd.q, ...alts.slice(1).map(a => parseVoice(a).q)].filter(Boolean);
  vbox.innerHTML = `<div class="vring dim spin">${VMIC}</div><div class="vlab">Finding it</div><div class="vsaid">“${esc(text)}”</div>`;
  let found;
  if(qs.length) found = voiceFind(qs);
  else if(cmd.next || cmd.s || cmd.e) found = recentShows();
  else return vSay(text ? `I heard “${text}”, but not a title` : "I didn't catch that", true);
  if(!found.length) return vSay(cmd.q ? `Nothing in your library sounds like “${cmd.q}”` : 'Nothing in Continue Watching yet', true);
  V.others = found.slice(1, 4);
  vChoose(found[0]);
}
async function vChoose(t){
  clearInterval(V.tick);
  V.t = t; V.plan = null;
  let plan;
  try{ plan = await voicePlan(t, V.cmd); }catch(e){ plan = { err:errMsg(e) }; }
  if(!V.on || V.t !== t) return;
  if(plan.err) return vSay(plan.err, true);
  V.plan = plan;
  if(!V.picked) vDefault();
  vDrawCard();
  vCount(V.cmd.where ? 3 : 4);
}
// where it plays unless you tap another: what you said, else what you picked last time, else the TV used last
function vDefault(){
  const c = V.cmd || {}, tvs = V.tvs;
  const byName = w => { const n = norm(w); return n ? tvs.find(x => norm(x.name).includes(n)) || tvs.find(x => n.split(' ').some(p => p.length > 2 && norm(x.name).includes(p))) : null; };
  let pick = null;
  if(!NATIVE) pick = 'phone';
  else if(c.where === 'phone') pick = 'phone';
  else if(c.where === 'tv') pick = (c.tv && byName(c.tv)) || tvs.find(x => x.name === V.connected) || tvs.find(x => x.name === V.last) || tvs[0] || { wait:c.tv || V.last || 'your TV' };
  else if(store.get(K_VWHERE, '') === 'phone') pick = 'phone';
  else pick = tvs.find(x => x.name === V.connected) || tvs.find(x => x.name === V.last) || (V.last ? { wait:V.last } : tvs.length === 1 ? tvs[0] : 'phone');
  if(pick && pick.wait && tvs.length){ const f = tvs.find(x => x.name === pick.wait); if(f) pick = f; }
  V.pick = pick;
}
function vDrawCard(){
  const t = V.t, p = V.plan;
  const art = t.poster ? `<img src="${poster(t.poster, 'w342')}" alt="">` : `<div class="np">${esc(t.title)}</div>`;
  vbox.innerHTML = `<div class="vpost">${art}</div>
    ${p.sub === 'Up next' ? '<div class="vlab">Up next</div>' : ''}<div class="vtitle">${esc(t.title)}</div>
    <div class="vlab">${esc([p.label, p.sub !== 'Up next' ? p.sub : ''].filter(Boolean).join(' · '))}</div>
    <div id="vwhere"></div>
    <button class="vgo glass press" id="vgo"><i id="vfill"></i><span id="vgot">Play</span></button>
    <div id="vmore"></div>`;
  $('#vgo').onclick = () => vGo();
  vDrawPills(); vDrawMore();
}
function vDrawPills(){
  const w = $('#vwhere'); if(!w) return;
  if(!NATIVE){ w.innerHTML = '<div class="vlab vsm">Plays on this screen</div>'; return; }
  const pk = V.pick, isP = pk === 'phone', waitName = pk && pk.wait;
  const tvs = V.tvs.slice(); if(waitName && !tvs.some(x => x.name === waitName)) tvs.unshift({ id:'', name:waitName, wait:true });
  w.innerHTML = `<div class="vlab vsm">Play on</div><div class="vrow wrap">${tvs.map(x => `<button class="vpill glass press ${!isP && pk && (pk.id ? pk.id === x.id : x.wait) ? 'on' : ''}" data-id="${esc(x.id)}">${esc(x.name)}${x.wait ? ' <small>looking…</small>' : ''}</button>`).join('')}
    <button class="vpill glass press ${isP ? 'on' : ''}" data-id="phone">This phone</button></div>`;
  $$('.vpill', w).forEach(b => b.onclick = () => {
    const id = b.dataset.id; if(id === '' ) return;
    V.picked = true; V.pick = id === 'phone' ? 'phone' : V.tvs.find(x => x.id === id) || V.pick;
    buzz(6); vDrawPills(); vCount(3);
  });
}
function vDrawMore(){
  const m = $('#vmore'); if(!m) return;
  const others = V.others.filter(x => x !== V.t);
  if(!others.length){ m.innerHTML = ''; return; }
  if(V.cmd.next && !V.cmd.q){
    m.innerHTML = `<div class="vlab vsm">Or keep going with</div><div class="vrow wrap">${others.slice(0, 2).map(x => `<button class="vpill glass press" data-id="${esc(x.id)}">${esc(x.title)}</button>`).join('')}</div>`;
  } else m.innerHTML = '<div class="vrow"><button class="vpill glass press" id="vnot">Not this one</button></div>';
  if($('#vnot')) $('#vnot').onclick = () => { clearInterval(V.tick); vCountText(''); m.innerHTML = `<div class="vlab vsm">Did you mean</div><div class="vrow wrap">${others.map(x => `<button class="vpill glass press" data-id="${esc(x.id)}">${esc(x.title)}${x.year ? ' <small>' + esc(x.year) + '</small>' : ''}</button>`).join('')}</div>`; vBindOthers(); };
  vBindOthers();
}
function vBindOthers(){ $$('#vmore .vpill[data-id]').forEach(b => b.onclick = () => { const t = titleById(b.dataset.id); if(t){ buzz(6); V.others = [V.t, ...V.others.filter(x => x !== t)]; vChoose(t); } }); }
function vCountText(s){ const g = $('#vgot'), f = $('#vfill'); if(g) g.textContent = s || 'Play'; if(f && !s){ f.style.transition = 'none'; f.style.width = '0'; } }
// the short countdown on the Play pill; tapping it starts straight away
function vCount(n){
  clearInterval(V.tick); if(!V.plan || V.busy) return;
  V.left = n; const f = $('#vfill');
  if(f){ f.style.transition = 'none'; f.style.width = '0'; f.offsetWidth; f.style.transition = noAnim() ? 'none' : `width ${n}s linear`; f.style.width = noAnim() ? '0' : '100%'; }
  const draw = () => { const g = $('#vgot'); if(g) g.textContent = 'Starting in ' + V.left; if(noAnim() && f) f.style.width = ((n - V.left) / n * 100) + '%'; };
  draw();
  V.tick = setInterval(() => { V.left--; if(V.left <= 0){ clearInterval(V.tick); vGo(); } else draw(); }, 1000);
}
async function vGo(){
  clearInterval(V.tick);
  if(V.busy || !V.plan) return;
  const o = V.plan.o, pk = V.pick, pl = voicePlug(), g = $('#vgot'), f = $('#vfill');
  if(f){ f.style.transition = 'none'; f.style.width = '100%'; }
  V.busy = true;
  try{
    if(NATIVE && pl && pk && pk !== 'phone'){
      let tv = pk;
      if(tv.wait){   // the TV you used last hasn't shown up yet: give it a few seconds
        if(g) g.textContent = 'Looking for ' + tv.wait;
        const until = Date.now() + 8000;
        while(Date.now() < until && V.on && !V.tvs.some(x => x.name === tv.wait)) await new Promise(r => setTimeout(r, 400));
        if(!V.on) return;
        const found = V.tvs.find(x => x.name === tv.wait);
        if(!found){ V.busy = false; vCountText(''); toast(`Couldn't find ${tv.wait}. Is it on?`); return; }
        tv = V.pick = found; vDrawPills();
      }
      if(g) g.textContent = 'Connecting to ' + tv.name;
      store.set(K_VWHERE, 'tv');
      try{ await pl.connect({ id:tv.id }); }
      catch(e){ if(!V.on) return; V.busy = false; vCountText(''); toast(`Couldn't connect to ${tv.name}`); return; }
    } else if(NATIVE && pl){
      store.set(K_VWHERE, 'phone');
      await pl.phone().catch(() => {});
    }
    if(!V.on) return;
    vClose();
    setTimeout(() => play(o), 250);
  } finally { V.busy = false; }
}
