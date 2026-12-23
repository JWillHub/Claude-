'use strict';
// Tiles home: the clock, pages of tiles, the dock, swipes and taps, and dragging tiles around.

let cur = 0;            // current page
const pager = $('pager'), strip = $('strip');

// ---------- what a tile shows ----------
const SHOWS = [['name', 'Name only'], ['alarm', 'Next alarm'], ['date', 'Date'], ['battery', 'Battery'], ['badge', 'Alerts'], ['note', 'Note']];
function valueFor(it) {
  switch (it.shows) {
    case 'alarm': return ST.alarm ? { big: alarmText(ST.alarm), sub: 'Next alarm' } : { big: 'No alarm', sub: 'Next alarm' };
    case 'date': { const d = new Date(); return { big: d.toLocaleDateString(undefined, { weekday: 'short' }) + ' ' + d.getDate(), sub: d.toLocaleDateString(undefined, { month: 'long' }) }; }
    case 'battery': return ST.battery >= 0 ? { big: ST.battery + '%', sub: ST.charging ? 'Charging' : 'Battery' } : { big: '--', sub: 'Battery' };
    case 'badge': { const n = badgeCount(it); return { big: n ? n + ' new' : 'All clear', sub: 'Alerts' }; }
    case 'note': return it.note ? { big: it.note, sub: it.note2 || '' } : null;
    case 'count': return { big: String((it.apps || []).length), sub: '' };
    default: return null;
  }
}
function alarmText(ms) {
  const d = new Date(ms), now = new Date();
  const days = Math.floor((new Date(d.toDateString()) - new Date(now.toDateString())) / 864e5);
  const t = fmtTime(ms, true);
  if (days <= 0) return t;
  if (days === 1) return t;
  return d.toLocaleDateString(undefined, { weekday: 'short' }) + ' ' + t;
}
function badgeCount(it) {
  if (it.t === 'app') { const a = app(it.key); return a ? (BADGES[a.pkg] || 0) : 0; }
  if (it.t === 'folder') return it.apps.reduce((n, k) => n + ((app(k) && BADGES[app(k).pkg]) || 0), 0);
  return 0;
}
function itemLabel(it) {
  if (it.t === 'folder') return it.name || 'Folder';
  if (it.t === 'settings') return 'Settings';
  if (it.t === 'apps') return 'All apps';
  return it.name || appLabel(it.key);
}

function iconEl(key, bg, tc) {
  const a = app(key);
  if (!S.icons || !a || !a.icon) return null;
  const src = fileSrc(a.icon);
  const i = el('i', { class: 'ic ' + (S.iconTint ? 'tint' : S.iconShape) });
  i.style.setProperty('--isz', (S.iconSize / 100).toFixed(2));
  if (S.iconTint) i.style.setProperty('--icon', `url("${src}")`);
  else i.style.backgroundImage = `url("${src}")`;
  return i;
}

// One tile element. pos is its place in the grid (or null outside a grid)
function tileEl(it, pos, opts) {
  opts = opts || {};
  const bg = it.t === 'apps' ? colorOf(6) : colorOf(it.c);
  const tc = textOn(bg);
  const w = pos ? pos.w : (it.w || 1), h = pos ? pos.h : (it.h || 1);
  const e = el('div', { class: `tile w${w} h${h}`, 'data-id': it.id || '' });
  e.style.setProperty('--bg', bg);
  e.style.setProperty('--tc', tc);
  if (pos) { e.style.gridColumn = `${pos.x + 1} / span ${pos.w}`; e.style.gridRow = `${pos.y + 1} / span ${pos.h}`; }
  if (!S.labels && it.t === 'app' && !opts.forceLabel) e.classList.add('nolabel');
  const v = valueFor(it);
  const ic = it.t === 'app' ? iconEl(it.key, bg, tc) : null;
  const nm = el('span', { class: 'nm', text: itemLabel(it) });
  if (it.t === 'folder' && S.folderStyle === 'grid' && !(it.shows === 'note' && it.note)) {
    const minis = el('span', { class: 'minis' });
    it.apps.slice(0, w >= 2 ? 8 : 4).forEach(k => minis.append(el('i', { style: { background: colorOf(hashColor(k)) } })));
    e.append(el('span', { class: 'top' }, nm), minis);
  } else if (v) {
    e.append(el('span', { class: 'top' }, ic, nm), el('span', { class: 'val' }, el('span', { class: 'big', text: v.big }), v.sub ? el('span', { class: 'sub', text: v.sub }) : null));
  } else {
    e.classList.add('solo');
    if (w * h >= 2) e.classList.add('big-name');
    if (ic) e.append(ic);
    e.append(nm);
  }
  if (it.t === 'app' || it.t === 'folder') {
    const n = S.badges === 'off' || (it.t === 'folder' && !S.badgeFolders) ? 0 : badgeCount(it);
    if (n) e.append(S.badges === 'number' ? el('span', { class: 'num', text: n > 99 ? '99+' : String(n) }) : el('span', { class: 'dot' }));
  }
  return e;
}

// ---------- render ----------
function applyLook() {
  const r = document.documentElement.style, { cols } = gridDims();
  r.setProperty('--cols', cols);
  r.setProperty('--dcols', S.dockCount);
  r.setProperty('--rad', ({ square: '6px', soft: '18px', round: '28px' })[S.corners] || '18px');
  r.setProperty('--gap', ({ tight: '6px', normal: '10px', roomy: '14px' })[S.spacing] || '10px');
  r.setProperty('--label', ({ s: '11px', m: '12px', l: '14px' })[S.labelSize] || '12px');
  r.setProperty('--font', S.font === 'fraunces' ? 'Fraunces' : S.font === 'system' ? 'system-ui' : 'Inter');
  r.setProperty('--ddim', (S.drawerDim / 100).toFixed(2));
  r.setProperty('--acols', S.drawerCols);
  $('dim').style.opacity = (S.dim / 100).toFixed(2);
  const ck = $('clock');
  ck.className = S.clockStyle === 'thin' ? 'thin' : S.clockStyle === 'stacked' ? 'stacked' : '';
}

function renderHome() {
  applyLook();
  const { cols } = gridDims();
  strip.innerHTML = '';
  L.pages.forEach((items, pi) => {
    const vis = visible(items);
    const g = el('div', { class: 'grid' }), pos = pack(vis, cols);
    vis.forEach((it, i) => g.append(tileEl(it, pos[i])));
    strip.append(el('div', { class: 'page' + (vis.length ? '' : ' empty'), 'data-page': pi }, g));
  });
  const dock = $('dock');
  dock.innerHTML = '';
  dock.className = 'grid ' + (S.dockBg !== 'none' ? S.dockBg : '');
  const dv = visible(L.dock);
  dv.forEach((it, i) => dock.append(tileEl(it, { x: i, y: 0, w: 1, h: 1 })));
  if (S.drawerOpen !== 'swipe') dock.append(tileEl({ id: 'apps', t: 'apps', c: 6 }, { x: S.dockCount - 1, y: 0, w: 1, h: 1 }));
  dock.hidden = !dv.length && S.drawerOpen === 'swipe';
  cur = clamp(cur, 0, L.pages.length - 1);
  renderDots();
  setPage(cur, false);
  sizeRows();
}
function renderDots() {
  const d = $('dots');
  d.innerHTML = '';
  if (L.pages.length > 1) L.pages.forEach((_, i) => d.append(el('span', { class: i === cur ? 'on' : '' })));
}
window.sizeRows = function sizeRows() {
  const { rows, cols } = gridDims();
  const gap = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--gap')) || 10;
  const ph = pager.clientHeight, pw = pager.clientWidth - 2 * (parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--pad')) || 20);
  if (!ph) return;
  const cw = (pw - (cols - 1) * gap) / cols;
  const rh = Math.floor((ph - (rows - 1) * gap) / rows);
  document.documentElement.style.setProperty('--rowh', Math.max(40, Math.min(rh, Math.round(cw * 1.35))) + 'px');
};
window.addEventListener('resize', () => sizeRows());

// Updates the live numbers (clock, alarm, battery, dots): a quick rebuild, skipped while a tile is being dragged
function refreshTiles() { if (!D) renderHome(); }

// ---------- clock ----------
function tickClock() {
  const d = new Date(), t = $('time');
  if (S.clockStyle === 'stacked') {
    const hh = S.clock24 ? d.getHours().toString().padStart(2, '0') : String(d.getHours() % 12 || 12);
    t.innerHTML = `<span>${hh}</span><span>${d.getMinutes().toString().padStart(2, '0')}</span>`;
  } else t.textContent = fmtTime(d.getTime(), false);
  $('date').innerHTML = '';
  $('date').append(d.toLocaleDateString(undefined, { weekday: 'short' }), el('br'), d.toLocaleDateString(undefined, { month: 'short', day: 'numeric' }));
}
function startClock() {
  tickClock();
  const ms = 60000 - (Date.now() % 60000) + 50;
  setTimeout(() => { tickClock(); refreshTiles(); setInterval(() => { tickClock(); refreshTiles(); }, 60000); }, ms);
}
function clockTap(which) { call('openSpecial', { what: which === 'date' ? 'calendar' : 'alarms' }).catch(e => toast(e.message)); }

// ---------- pages ----------
function pageW() { return pager.clientWidth || window.innerWidth; }
function setPage(i, anim) {
  const n = L.pages.length;
  i = clamp(i, 0, n - 1);
  const changed = i !== cur;
  cur = i;
  if (S.effect === 'fade' && anim && changed) {
    strip.classList.remove('anim'); strip.classList.add('fade'); strip.style.opacity = '0';
    setTimeout(() => { strip.style.transform = `translateX(${-cur * pageW()}px)`; strip.style.opacity = '1'; }, 140);
  } else {
    strip.classList.toggle('anim', !!anim && S.effect !== 'off');
    strip.style.transform = `translateX(${-cur * pageW()}px)`;
  }
  [...$('dots').children].forEach((d, k) => d.classList.toggle('on', k === cur));
}
function flipPage(dir) {
  const n = L.pages.length;
  if (dir > 0 && cur === n - 1) {
    if (D) { if (!L.pages[n - 1].length) return; L.pages.push([]); holdPage = n; renderHome(); }
    else if (S.loop) { setPage(0, true); return; }
    else return;
  }
  setPage(cur + dir, true);
}

// ---------- actions for gestures ----------
const ACTIONS = {
  none: ['Nothing', () => {}],
  apps: ['All apps', () => openDrawer()],
  search: ['Search apps', () => openDrawer(true)],
  notifications: ['Notifications', () => call('expand', { which: 'notifications' }).catch(e => toast(e.message))],
  quick: ['Quick settings', () => call('expand', { which: 'quick' }).catch(e => toast(e.message))],
  today: ['Today panel', () => openToday()],
  lock: ['Lock screen', () => lockNow()],
  edit: ['Edit home', () => homeMenu()],
  settings: ['Tiles settings', () => openSettings()],
  wallpaper: ['Wallpaper', () => openSettings('wallpaper')],
  first: ['Go to first page', () => { closeAll(); setPage(0, true); }],
};
function run(key) { (ACTIONS[key] || ACTIONS.none)[1](); }
function openToday(add) {
  if (!NATIVE) { toast('The Today panel opens on the phone'); return; }
  call('openToday', { add: !!add });
}
async function lockNow() {
  if (!NATIVE) return;
  try {
    const r = await call('lockScreen');
    if (r.locked) return;
  } catch (e) {}
  confirmBox('Turn on double-tap to lock', 'Android needs Tiles switched on under Accessibility to lock the screen. Tiles reads nothing on your screen. If the switch is grayed out, open App info for Tiles, tap the three dots, and allow restricted settings first.', 'Open Accessibility', () => call('openAccessibility'));
}
function homeMenu() {
  actionSheet('Home screen', [
    { label: 'Wallpaper', fn: () => openSettings('wallpaper') },
    { label: 'Widgets on the Today panel', fn: () => openToday() },
    { label: 'Add a page', fn: () => { L.pages.push([]); holdPage = L.pages.length - 1; renderHome(); setPage(L.pages.length - 1, true); save(); toast('New page added. Drag tiles to it.'); } },
    L.pages.length > 1 && !L.pages[cur].length ? { label: 'Remove this empty page', fn: () => { L.pages.splice(cur, 1); holdPage = -1; reflow(); renderHome(); save(); } } : null,
    { label: S.lock ? 'Unlock layout' : 'Lock layout', fn: () => { S.lock = !S.lock; save(); toast(S.lock ? 'Layout locked. Tiles won\u2019t move by accident.' : 'Layout unlocked'); } },
    { label: 'Tiles settings', fn: () => openSettings() },
  ]);
}

// ---------- opening apps ----------
function launch(key, srcEl) {
  const a = app(key);
  if (!a) { toast('That app is gone'); return; }
  X.counts[key] = (X.counts[key] || 0) + 1;
  save();
  if (!NATIVE) { toast('Opens ' + a.label); return; }
  const r = srcEl ? srcEl.getBoundingClientRect() : null;
  const args = r ? { key, x: r.left, y: r.top, w: r.width, h: r.height } : { key };
  call('launch', args).catch(e => toast(e.message));
}
function tapItem(it, e) {
  if (it.t === 'app') launch(it.key, e);
  else if (it.t === 'folder') openFolder(it);
  else if (it.t === 'settings') openSettings();
  else if (it.t === 'apps') openDrawer();
}

// ---------- touch on home: taps, holds, swipes, drags ----------
const home = $('home');
let G = null, lastEmptyTap = 0, D = null;
const pointers = new Map();

home.addEventListener('pointerdown', e => {
  if (layers.length) return;
  pointers.set(e.pointerId, { x: e.clientX, y: e.clientY, x0: e.clientX, y0: e.clientY });
  try { home.setPointerCapture(e.pointerId); } catch (err) {}
  if (pointers.size === 2 && G) { G.two = true; clearTimeout(G.lp); return; }
  if (pointers.size > 1) return;
  const tile = e.target.closest('.tile');
  const inClock = e.target.closest('#time') ? 'time' : e.target.closest('#date') ? 'date' : e.target.closest('#clock') ? 'clock' : null;
  G = { x0: e.clientX, y0: e.clientY, t0: Date.now(), x: e.clientX, y: e.clientY, tile, mode: null, two: false, vx: 0, lx: e.clientX, lt: Date.now(), inClock };
  if (tile) tile.classList.add('press');
  if (!inClock) G.lp = setTimeout(() => hold(e), 430);
});

function hold(e) {
  if (!G || G.mode) return;
  G.mode = 'hold';
  if (G.tile) G.tile.classList.remove('press');
  const id = G.tile && G.tile.dataset.id;
  if (id === 'apps') { haptic('long'); homeMenu(); return; }
  if (G.tile && id) {
    const it = findItem(id);
    if (!it) return;
    if (S.lock) { haptic('long'); openEdit(it); return; }
    startDrag(G.tile, it, G.x, G.y);
    G.mode = 'drag';
  } else { haptic('long'); run(S.g_hold); }
}

home.addEventListener('pointermove', e => {
  const p = pointers.get(e.pointerId);
  if (p) { p.x = e.clientX; p.y = e.clientY; }
  if (!G) return;
  if (G.two) {
    const ps = [...pointers.values()];
    if (ps.length >= 2 && ps.every(q => q.y - q.y0 > 70) && !G.twoDone) { G.twoDone = true; run(S.g_two); }
    return;
  }
  const now = Date.now();
  G.vx = (e.clientX - G.lx) / Math.max(1, now - G.lt); G.lx = e.clientX; G.lt = now;
  G.x = e.clientX; G.y = e.clientY;
  if (G.mode === 'drag') { moveDrag(e.clientX, e.clientY); return; }
  if (G.mode === 'hold') return;
  const dx = G.x - G.x0, dy = G.y - G.y0;
  if (!G.mode && Math.hypot(dx, dy) > 10) {
    clearTimeout(G.lp);
    if (G.tile) G.tile.classList.remove('press');
    G.mode = Math.abs(dx) > Math.abs(dy) ? 'page' : 'vert';
    if (G.mode === 'page') strip.classList.remove('anim', 'fade');
  }
  if (G.mode === 'page') {
    const n = L.pages.length, W = pageW();
    let off = dx;
    if ((cur === 0 && dx > 0) || (cur === n - 1 && dx < 0)) off = dx * .28;
    if (S.effect === 'fade') strip.style.opacity = String(1 - Math.min(.6, Math.abs(dx) / W));
    else strip.style.transform = `translateX(${-cur * W + off}px)`;
  }
});

function endPointer(e, cancelled) {
  pointers.delete(e.pointerId);
  if (!G) return;
  if (pointers.size > 0 && G.two) return;
  clearTimeout(G.lp);
  const g = G; G = null;
  if (g.tile) g.tile.classList.remove('press');
  if (g.two) return;
  if (g.mode === 'drag') { endDrag(); return; }
  if (cancelled || g.mode === 'hold') return;
  const dx = g.x - g.x0, dy = g.y - g.y0, n = L.pages.length, W = pageW();
  if (g.mode === 'page') {
    strip.style.opacity = '1';
    const fling = Math.abs(g.vx) > .45;
    if (dx > 0 && cur === 0 && (dx > 70 || fling)) { setPage(0, true); run(S.g_right); return; }
    if (dx < 0 && cur === n - 1 && (dx < -70 || fling)) { if (S.loop && n > 1) setPage(0, true); else { setPage(cur, true); run(S.g_left); } return; }
    if (dx < -W * .22 || (fling && g.vx < 0)) setPage(cur + 1, true);
    else if (dx > W * .22 || (fling && g.vx > 0)) setPage(cur - 1, true);
    else setPage(cur, true);
    return;
  }
  if (g.mode === 'vert') {
    if (dy < -60) { if (!(S.g_up === 'apps' && S.drawerOpen === 'button')) run(S.g_up); }
    else if (dy > 60) run(S.g_down);
    return;
  }
  // a tap
  if (g.inClock) { if (g.inClock !== 'clock') clockTap(g.inClock); return; }
  if (g.tile) {
    const id = g.tile.dataset.id;
    if (id === 'apps') { openDrawer(); return; }
    const it = findItem(id);
    if (it) tapItem(it, g.tile);
    return;
  }
  const now = Date.now();
  if (now - lastEmptyTap < 320) { lastEmptyTap = 0; run(S.g_double); }
  else lastEmptyTap = now;
}
home.addEventListener('pointerup', e => endPointer(e, false));
home.addEventListener('pointercancel', e => endPointer(e, true));
home.addEventListener('contextmenu', e => e.preventDefault());

// ---------- dragging tiles ----------
function startDrag(tileEl0, it, x, y) {
  haptic('long');
  const r = tileEl0.getBoundingClientRect();
  const ghost = tileEl0.cloneNode(true);
  ghost.classList.remove('press');
  ghost.classList.add('ghost');
  Object.assign(ghost.style, { width: r.width + 'px', height: r.height + 'px', gridColumn: '', gridRow: '' });
  document.body.append(ghost);
  D = { it, ghost, offX: x - r.left, offY: y - r.top, x0: x, y0: y, moved: false, mergeId: null, mergeT: 0, edgeT: 0, lastSwap: 0 };
  moveGhost(x, y);
  markLifted();
}
function markLifted() {
  document.querySelectorAll('.tile.lifted').forEach(t => t.classList.remove('lifted'));
  if (!D) return;
  const t = document.querySelector(`#home .tile[data-id="${D.it.id}"]`);
  if (t) t.classList.add('lifted');
}
function moveGhost(x, y) { D.ghost.style.transform = `translate(${x - D.offX}px, ${y - D.offY}px) scale(1.04)`; }
function clearMerge() { document.querySelectorAll('.tile.merge').forEach(t => t.classList.remove('merge')); if (D) D.mergeId = null; }

function moveDrag(x, y) {
  if (!D) return;
  moveGhost(x, y);
  if (Math.hypot(x - D.x0, y - D.y0) > 10) D.moved = true;
  if (!D.moved) return;
  const W = window.innerWidth;
  if (x < 18 || x > W - 18) {
    if (!D.edgeT) D.edgeT = setTimeout(() => { if (!D) return; D.edgeT = 0; moveToPage(x < 18 ? -1 : 1); }, 600);
  } else if (D.edgeT) { clearTimeout(D.edgeT); D.edgeT = 0; }
  const under = document.elementFromPoint(x, y);
  if (!under) return;
  const t = under.closest('#home .tile');
  const tid = t && t.dataset.id;
  if (t && tid && tid !== D.it.id && tid !== 'apps') {
    const target = findItem(tid);
    if (!target) return;
    const r = t.getBoundingClientRect(), cx = (x - r.left) / r.width, cy = (y - r.top) / r.height;
    const center = cx > .22 && cx < .78 && cy > .22 && cy < .78;
    if (center && D.it.t === 'app' && (target.t === 'app' || target.t === 'folder')) {
      if (D.mergeId !== tid) { clearMerge(); D.mergeId = tid; D.mergeT = Date.now(); }
      else if (Date.now() - D.mergeT > 380 && !t.classList.contains('merge')) { t.classList.add('merge'); haptic(); }
      return;
    }
    clearMerge();
    if (Date.now() - D.lastSwap > 220) { D.lastSwap = Date.now(); moveBefore(D.it, target); }
    return;
  }
  clearMerge();
  const inDock = under.closest('#dock');
  const from = locate(D.it.id);
  if (inDock && from && from.where !== 'dock' && D.it.t !== 'settings' && visible(L.dock).length < dockCap()) {
    from.arr.splice(from.idx, 1);
    D.it.pw = D.it.w; D.it.ph = D.it.h; D.it.w = 1; D.it.h = 1;
    L.dock.push(D.it);
    flipRender();
  } else if (!inDock && under.closest('#pager') && from && from.where === 'dock') {
    from.arr.splice(from.idx, 1);
    if (D.it.pw) { D.it.w = D.it.pw; D.it.h = D.it.ph; delete D.it.pw; delete D.it.ph; }
    L.pages[cur].push(D.it);
    flipRender();
  } else if (under.closest('.page') && !t && from && from.where === 'page' && from.p !== cur) {
    from.arr.splice(from.idx, 1);
    L.pages[cur].push(D.it);
    flipRender();
  }
}
function moveBefore(it, target) {
  const a = locate(it.id), b = locate(target.id);
  if (!a || !b) return;
  if (b.where === 'dock' && a.where !== 'dock') {
    if (visible(L.dock).length >= dockCap()) return;
    it.pw = it.w; it.ph = it.h; it.w = 1; it.h = 1;
  }
  if (a.where === 'dock' && b.where !== 'dock' && it.pw) { it.w = it.pw; it.h = it.ph; delete it.pw; delete it.ph; }
  const forward = a.arr === b.arr && a.idx < b.idx;
  a.arr.splice(a.idx, 1);
  const nb = b.arr.indexOf(target);
  b.arr.splice(forward ? nb + 1 : nb, 0, it);
  flipRender();
}
function moveToPage(dir) {
  if (!D) return;
  const from = locate(D.it.id);
  const n = L.pages.length;
  const to = cur + dir;
  if (to < 0) return;
  if (to >= n) { L.pages.push([]); holdPage = n; }
  if (from) from.arr.splice(from.idx, 1);
  if (D.it.pw) { D.it.w = D.it.pw; D.it.h = D.it.ph; delete D.it.pw; delete D.it.ph; }
  L.pages[to].push(D.it);
  renderHome();
  setPage(to, true);
  markLifted();
  haptic();
}
// Re-renders and slides tiles from where they were to where they are now
function flipRender() {
  const before = {};
  document.querySelectorAll('#home .tile[data-id]').forEach(t => { before[t.dataset.id] = t.getBoundingClientRect(); });
  reflowSoft();
  renderHome();
  markLifted();
  document.querySelectorAll('#home .tile[data-id]').forEach(t => {
    const b = before[t.dataset.id];
    if (!b) return;
    const a = t.getBoundingClientRect();
    const dx = b.left - a.left, dy = b.top - a.top;
    if (!dx && !dy) return;
    t.style.transform = `translate(${dx}px, ${dy}px)`;
    requestAnimationFrame(() => { t.classList.add('flip'); t.style.transform = ''; setTimeout(() => t.classList.remove('flip'), 220); });
  });
}
function reflowSoft() { const keep = holdPage; reflow(); holdPage = keep; }
function endDrag() {
  if (!D) return;
  clearTimeout(D.edgeT);
  const d = D; D = null;
  d.ghost.remove();
  const mergeEl = document.querySelector('#home .tile.merge');
  if (mergeEl) {
    const target = findItem(mergeEl.dataset.id);
    if (target) merge(d.it, target);
  } else if (!d.moved) {
    renderHome();
    openEdit(d.it);
    return;
  }
  holdPage = -1;
  reflow();
  renderHome();
  save();
}
function merge(it, target) {
  const a = locate(it.id);
  if (!a) return;
  if (target.t === 'folder') {
    if (!target.apps.includes(it.key)) target.apps.push(it.key);
    a.arr.splice(a.idx, 1);
    toast('Added to ' + (target.name || 'the folder'));
  } else {
    const b = locate(target.id);
    const f = newItem('folder', { name: 'Folder', apps: [target.key, it.key], w: target.w, h: target.h, c: target.c, shows: 'count' });
    b.arr.splice(b.idx, 1, f);
    const a2 = locate(it.id);
    if (a2) a2.arr.splice(a2.idx, 1);
    reflow(); renderHome(); save();
    setTimeout(() => openFolder(f, true), 120);
  }
}
