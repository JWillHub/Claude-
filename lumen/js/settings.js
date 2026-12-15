'use strict';
// Lumen: settings, backup and restore. Loaded in order by index.html; all files share one global scope.
/* ================= settings ================= */
const LANGS = [['en', 'English'], ['es', 'Spanish'], ['fr', 'French'], ['de', 'German'], ['it', 'Italian'], ['pt', 'Portuguese'], ['ja', 'Japanese'], ['ko', 'Korean'], ['zh', 'Chinese'], ['hi', 'Hindi'], ['ru', 'Russian']];
const tgl = (id, label, sub, on) => `<button class="tg ${on ? 'on' : ''}" id="${id}"><span>${label}<small>${sub}</small></span><i class="sw2"></i></button>`;
const sel = (id, label, v, opts) => `<label class="selr"><span>${label}</span><select id="${id}">${opts.map(([k, l]) => `<option value="${k}" ${k === v ? 'selected' : ''}>${l}</option>`).join('')}</select></label>`;
function drawSettings(){
  const b = $('#setbody'), rk = store.get(K_RD, ''), tk = store.get(K_TM, ''), n = titles().length;
  const mobile = IS_ANDROID || IS_IOS;
  b.innerHTML = `
  <button class="navrow glass press" data-sub="conn"><span><b>Connections</b><small>${rk ? 'Real-Debrid connected' : 'Real-Debrid not connected'} · ${tk ? 'TMDB connected' : 'TMDB not connected'}</small></span>${CHEV}</button>
  <button class="navrow glass press" data-sub="player"><span><b>${NATIVE ? 'Player' : 'Playback'}</b><small>${NATIVE ? 'Episodes, sound and subtitles' : 'In-browser player and VLC'}</small></span>${CHEV}</button>
  <button class="navrow glass press" data-sub="appear"><span><b>Appearance</b><small>Light colour and background</small></span>${CHEV}</button>
  <button class="navrow glass press" data-sub="data"><span><b>Your data</b><small>Back up, restore and storage</small></span>${CHEV}</button>
  ${NATIVE ? `<button class="navrow glass press" data-sub="roku"><span><b>Roku</b><small>Watch your library on your Roku TV</small></span>${CHEV}</button>` : ''}
  <div id="sp-appear" hidden>
  <div class="card glass">
    <div class="sub">Light</div><div class="sws" id="swl">${LIGHTS.map(([n, cd, cl]) => `<button class="swc ${(OLD_LIGHT[store.get(K_THEME, {}).light] || store.get(K_THEME, {}).light || 'Mono') === n ? 'on' : ''}" data-n="${n}" style="--c:${document.documentElement.classList.contains('light') ? cl : cd}"><i></i>${n}</button>`).join('')}</div>
    <div class="sub">Background</div><div class="seg glass" id="swb">${BGS.map(([n]) => `<button data-n="${n}" class="${(BGS.some(b => b[0] === store.get(K_THEME, {}).bg) ? store.get(K_THEME, {}).bg : 'Midnight') === n ? 'on' : ''}">${n}</button>`).join('')}</div></div>
  </div>
  <div id="sp-conn" hidden>
  <div class="card glass"><h3>Real-Debrid</h3><p>Your API token from <a href="https://real-debrid.com/apitoken" target="_blank" rel="noopener">real-debrid.com/apitoken</a>. It stays on this device.</p>
    <div class="fld"><input id="rdk" type="password" placeholder="Paste token" value="${esc(rk)}" autocomplete="off"><button id="rdshow">Show</button><button class="sv" id="rdsave">Save</button></div>
    <div class="stat" id="rdstat">${rk ? (n ? n + ' titles · ' : '') + (lib.synced ? 'synced ' + ago(lib.synced) : 'not synced yet') : 'Not connected'}</div></div>
  <div class="card glass"><h3>TMDB</h3><p>Used for posters, names and episode titles. Your free key or read token from themoviedb.org.</p>
    <div class="fld"><input id="tmk" type="password" placeholder="Paste key" value="${esc(tk)}" autocomplete="off"><button id="tmshow">Show</button><button class="sv" id="tmsave">Save</button></div></div>
  <div class="card glass"><h3>OMDb</h3><p>Optional. Adds the Rotten Tomatoes score on the TV when casting. A free key from omdbapi.com.</p>
    <div class="fld"><input id="omk" type="password" placeholder="Paste key" value="${esc(store.get(K_OMDB, ''))}" autocomplete="off"><button class="sv" id="omsave">Save</button></div></div>
  </div>
  <div id="sp-player" hidden>
  ${NATIVE ? `<div class="card glass"><h3>Player</h3>
    <div class="sub">Episodes</div>
    ${tgl('pauto', 'Play next episode', 'A countdown when the credits start', store.get(K_PL_AUTO, true))}
    ${tgl('pskip', 'Skip intros', 'Jumps past intros and recaps, with a tap to undo', store.get(K_PL_SKIP, false))}
    <div class="sub">Sound</div>
    ${sel('pal', 'Audio language', store.get(K_PL_AUD, ''), [['', 'Last used'], ...LANGS])}
    <div class="sub">Subtitles</div>
    ${sel('ptl', 'Language', store.get(K_PL_TXT, ''), [['', 'Last used'], ['off', 'Off'], ...LANGS])}
    ${sel('pts', 'Size', store.get(K_PL_SIZE, 'm'), [['s', 'Small'], ['m', 'Medium'], ['l', 'Large'], ['xl', 'Extra large']])}
    ${sel('pst', 'Style', store.get(K_PL_STYLE, 'shadow'), [['shadow', 'Shadow'], ['outline', 'Outline'], ['box', 'Dark box'], ['yellow', 'Yellow']])}
    <div class="subprev ${store.get(K_PL_STYLE, 'shadow')} s-${store.get(K_PL_SIZE, 'm')}" id="subprev"><span>This is how subtitles will look.</span></div>
    <button class="tg" id="tclear" style="margin-top:16px"><span>Clear watch progress<small>Resume points and watched marks</small></span></button></div>`
  : `<div class="card glass"><h3>Playback</h3><p>Videos play here when the format allows. 4K and HEVC files open in VLC automatically on phones.</p>
    ${mobile ? `<button class="tg ${store.get(K_VLC, false) ? 'on' : ''}" id="tvlc"><span>Always open in VLC<small>Skip the built-in player</small></span><i class="sw2"></i></button>` : ''}
    <button class="tg" id="tclear" style="margin-top:${mobile ? 12 : 0}px"><span>Clear watch progress<small>Resume points and watched marks</small></span></button></div>`}
  </div>
  <div id="sp-roku" hidden>
  <div class="card glass"><h3>Roku</h3><p>Open Lumen on your Roku TV, enter the address it shows, then tap Send keys. Your phone and TV need to be on the same Wi-Fi. This sends your Real-Debrid and TMDB keys to the TV once, so you don't have to type them with the remote.</p>
    <div class="fld"><input id="rkip" type="text" inputmode="decimal" placeholder="e.g. 192.168.1.20" value="${esc(store.get(K_ROKU, ''))}" autocomplete="off"><button class="sv" id="rksend">Send keys</button></div>
    <div class="stat" id="rkstat"></div></div>
  </div>
  <div id="sp-data" hidden>
  <div class="card glass"><p>Watch progress and settings, in one file. Your tokens are never included.</p>
    <div class="row2b"><button class="wide glass press" id="bkexp">Back up</button><button class="wide glass press" id="bkimp">Restore</button></div>
    <input type="file" id="bkfile" accept="application/json,.json" hidden>
    <div class="tg" style="margin-top:16px;pointer-events:none"><span>Storage<small id="stinfo">Measuring…</small><i class="stbar"><b id="stfill"></b></i></span></div>
    <button class="wide glass press acc" id="stclr" style="margin-top:12px">Clear cache</button></div>
  </div>
  ${NATIVE ? '<div id="appver"></div>' : ''}
  <div class="ver">LUMEN${APP_BUILD ? ' · BUILD ' + APP_BUILD : ''}</div>`;
  if(NATIVE){
    fillVersion();
    [['pauto', K_PL_AUTO, true], ['pskip', K_PL_SKIP, false]].forEach(([id, k, d]) => $('#' + id).onclick = e => { const on = !store.get(k, d); store.set(k, on); e.currentTarget.classList.toggle('on', on); });
    [['pal', K_PL_AUD], ['ptl', K_PL_TXT], ['pts', K_PL_SIZE], ['pst', K_PL_STYLE]].forEach(([id, k]) => $('#' + id).onchange = e => {
      store.set(k, e.target.value); $('#subprev').className = `subprev ${store.get(K_PL_STYLE, 'shadow')} s-${store.get(K_PL_SIZE, 'm')}`; });
  }
  $$('.navrow[data-sub]', b).forEach(x => x.onclick = () => openSub(x.dataset.sub));
  // Roku: hand the keys to Lumen on the TV through the Roku's own remote-control service (port 8060)
  if($('#rksend')) $('#rksend').onclick = async () => {
    const st = $('#rkstat'), ip = $('#rkip').value.trim().replace(/^https?:\/\//, '').replace(/[:\/].*$/, '');
    if(!/^\d{1,3}(\.\d{1,3}){3}$/.test(ip)){ st.textContent = 'Enter the address shown on the TV, like 192.168.1.20.'; return; }
    if(!rk){ st.textContent = 'Add your Real-Debrid token under Connections first.'; return; }
    store.set(K_ROKU, ip); st.textContent = 'Sending…';
    try{
      const r = await fetch(`http://${ip}:8060/launch/dev?rd=${encodeURIComponent(rk)}&tmdb=${encodeURIComponent(tk)}`, { method:'POST' });
      st.textContent = r.ok ? 'Sent. Lumen on the TV will load your library.'
        : r.status === 403 ? 'The TV blocked it. On the Roku, go to Settings, System, Advanced system settings, Control by mobile apps, and set Network access to Permissive. Then try again.'
        : r.status === 404 ? "The TV doesn't have Lumen installed yet." : 'The TV answered with an error (' + r.status + ').';
    }catch(e){ st.textContent = "Couldn't reach the TV. Check the address and that your phone is on the same Wi-Fi."; }
  };
  if(curSub && $('#sub').classList.contains('open')) showSub(curSub);
  $$('#swl .swc').forEach(x => x.onclick = () => { store.set(K_THEME, { ...store.get(K_THEME, {}), light:x.dataset.n }); applyTheme(); if(document.documentElement.classList.contains('tinted')) return drawSettings(); $$('#swl .swc').forEach(y => y.classList.toggle('on', y === x)); });
  $$('#swb button').forEach(x => x.onclick = () => { store.set(K_THEME, { ...store.get(K_THEME, {}), bg:x.dataset.n }); applyTheme(); drawSettings(); });
  const show = (i, btn) => { const x = $(i); x.type = x.type === 'password' ? 'text' : 'password'; $(btn).textContent = x.type === 'password' ? 'Show' : 'Hide'; };
  $('#rdshow').onclick = () => show('#rdk', '#rdshow'); $('#tmshow').onclick = () => show('#tmk', '#tmshow');
  $('#rdsave').onclick = () => {
    const k = $('#rdk').value.trim(); store.set(K_RD, k); if(!k){ drawSettings(); return; }
    $('#rdstat').textContent = 'Checking…';
    sync().then(() => { toast('Real-Debrid connected'); if($('#set').classList.contains('open')) drawSettings(); }).catch(e => { $('#rdstat').textContent = errMsg(e); });
  };
  $('#omsave').onclick = () => { store.set(K_OMDB, $('#omk').value.trim()); toast('OMDb key saved'); };
  $('#tmsave').onclick = () => {
    const k = $('#tmk').value.trim(); store.set(K_TM, k);
    tmdb('/configuration').then(() => { toast('TMDB key saved'); if(store.get(K_RD, '')) sync().catch(() => {}); }).catch(e => toast(errMsg(e)));
  };
  if($('#tvlc')) $('#tvlc').onclick = e => { const on = !store.get(K_VLC, false); store.set(K_VLC, on); e.currentTarget.classList.toggle('on', on); };
  $('#tclear').onclick = () => { if(!confirmTap('#tclear')) return; prog = {}; done = {}; saveProg(); refresh(); toast('Watch progress cleared'); };
  dataCard();
}
// Connections and Player open as their own page over Settings (same cards, just one level in)
let curSub = null;
function showSub(name){
  const n = $('#setbody #sp-' + name); if(!n) return;
  $('#subbody').innerHTML = ''; n.hidden = false; $('#subbody').appendChild(n);
}
function openSub(name){
  curSub = name; $('#subt').textContent = ({ conn:'Connections', appear:'Appearance', data:'Your data', app:'App', roku:'Roku', player:NATIVE ? 'Player' : 'Playback' })[name];
  showSub(name); $('#subbody').scrollTop = 0;
  const el = $('#sub'); el.classList.add('open');
  pushLayer('sub', () => { el.classList.remove('open'); curSub = null; if($('#set').classList.contains('open')) setTimeout(drawSettings, 450); });
}
$('#subback').onclick = back;
// backup, restore and storage
const BACKUP_KEYS = [K_PROG, K_DONE, K_THEME, K_SORT, K_KIND, K_VLC, K_PL_AUTO, K_PL_SKIP, K_PL_MID, K_PL_AUD, K_PL_TXT, K_PL_SIZE, K_PL_STYLE];
const isCacheKey = k => k.startsWith(P + 'd.');
function dataCard(){
  const measure = () => {
    let mine = 0, cache = 0;
    for(let i = 0; i < localStorage.length; i++){ const k = localStorage.key(i), n = (k.length + (localStorage.getItem(k) || '').length) * 2; if(isCacheKey(k)) cache += n; else mine += n; }
    const mb = n => n < 1e6 ? Math.max(1, Math.round(n / 1e3)) + ' KB' : (n / 1e6).toFixed(1) + ' MB';
    if(!$('#stinfo')) return;
    $('#stinfo').textContent = `Yours ${mb(mine)} · Cache ${mb(cache)} · 5 MB max`;
    requestAnimationFrame(() => { $('#stfill').style.width = Math.min(100, (mine + cache) / 5e6 * 100).toFixed(1) + '%'; });
  };
  measure();
  $('#stclr').onclick = () => {
    for(let i = localStorage.length - 1; i >= 0; i--){ const k = localStorage.key(i); if(isCacheKey(k)) localStorage.removeItem(k); }
    Object.keys(linkMem).forEach(k => delete linkMem[k]); Object.keys(infoMem).forEach(k => delete infoMem[k]);
    measure(); toast('Cache cleared. Your progress is untouched.');
  };
  $('#bkexp').onclick = async () => {
    const data = { app:'lumen', v:1, at:Date.now(), keys:{} };
    BACKUP_KEYS.forEach(k => { const v = localStorage.getItem(k); if(v != null) data.keys[k] = v; });
    const json = JSON.stringify(data), name = `lumen-backup-${new Date().toISOString().slice(0, 10)}.json`;
    if(NATIVE){ try{ const r = await callNative('RCFiles', 'save', { name, data:json, mime:'application/json' }); if(r && r.saved) toast('Backup saved'); return; }catch(e){} }
    const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([json], { type:'application/json' })); a.download = name; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 4000);
  };
  $('#bkimp').onclick = () => $('#bkfile').click();
  $('#bkfile').onchange = async e => {
    const f = e.target.files[0]; if(!f) return;
    try{
      const d = JSON.parse(await f.text()); if(d.app !== 'lumen' || !d.keys) throw 0;
      Object.entries(d.keys).forEach(([k, v]) => { if(BACKUP_KEYS.includes(k)) localStorage.setItem(k, v); });
      prog = store.get(K_PROG, {}); done = store.get(K_DONE, {}); applyTheme(); refresh(); drawSettings(); toast('Backup restored');
    }catch(err){ toast("That file isn't a Lumen backup"); }
  };
}
// a second tap confirms (no pop-up dialogs)
function confirmTap(sel){ const el = $(sel); if(el.dataset.arm){ delete el.dataset.arm; return true; } el.dataset.arm = 1; const s = $('span', el).firstChild; const old = s.textContent; s.textContent = 'Tap again to confirm'; setTimeout(() => { delete el.dataset.arm; if(s.isConnected) s.textContent = old; }, 2600); return false; }

