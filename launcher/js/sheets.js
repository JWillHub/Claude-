'use strict';
// Tiles sheets: all apps (search, filters), folders, editing a tile, and the menu for any app.

// ---------- all apps ----------
let dFilter = 'All', dQuery = '';
const drawer = $('drawer');
function openDrawer(focus) {
  if (drawer.classList.contains('open')) { if (focus) $('dq').focus(); return; }
  closeAll();
  dQuery = ''; $('dq').value = '';
  $('dq').hidden = !S.drawerSearch;
  renderChips();
  renderDrawer();
  drawer.classList.add('open');
  document.body.classList.add('sheet-open');
  $('dlist').scrollTop = 0;
  pushLayer('drawer', closeDrawer);
  if (S.drawerSearch && (focus || S.kbNow)) setTimeout(() => $('dq').focus(), 320);
}
function closeDrawer() {
  drawer.classList.remove('open');
  document.body.classList.remove('sheet-open');
  $('dq').blur();
  popLayer('drawer');
}
function renderChips() {
  const c = $('dchips');
  c.innerHTML = '';
  const names = ['All', ...X.groupNames, 'Most used', 'New'];
  if (!names.includes(dFilter)) dFilter = 'All';
  for (const n of names) c.append(el('button', { class: 'chip' + (n === dFilter ? ' on' : ''), text: n, onclick: () => { dFilter = n; renderChips(); renderDrawer(); } }));
  c.append(el('button', { class: 'chip', text: '+ Group', onclick: () => promptBox('New group', '', v => { if (!X.groupNames.includes(v)) X.groupNames.push(v); save(); dFilter = v; renderChips(); renderDrawer(); }) }));
}
function sortedApps(list) {
  const by = S.sort;
  const l = list.slice();
  if (by === 'used') l.sort((a, b) => (X.counts[b.key] || 0) - (X.counts[a.key] || 0) || a.label.localeCompare(b.label));
  else if (by === 'new') l.sort((a, b) => (b.installed || 0) - (a.installed || 0));
  else l.sort((a, b) => a.label.localeCompare(b.label, undefined, { sensitivity: 'base' }));
  if (S.groupColor) l.sort((a, b) => hashColor(a.key) - hashColor(b.key));
  return l;
}
function appTile(a) {
  const it = { id: '', t: 'app', key: a.key, w: 1, h: 1, c: colorForKey(a.key), shows: 'name' };
  const t = tileEl(it, null, { forceLabel: true });
  t.dataset.key = a.key;
  return t;
}
// A tile uses its home color if the app is on home, else its own steady color
function colorForKey(key) {
  for (const it of allItems()) if (it.t === 'app' && it.key === key) return it.c;
  return hashColor(key);
}
function renderDrawer() {
  const list = $('dlist');
  list.innerHTML = '';
  const q = dQuery.trim().toLowerCase();
  let apps;
  if (q) {
    apps = APPS.filter(a => {
      const hit = a.label.toLowerCase().includes(q) || a.pkg.toLowerCase().includes(q);
      if (!hit) return false;
      if (!isHidden(a.key)) return true;
      return !S.hideSearch && a.label.toLowerCase() === q;
    });
    apps.sort((a, b) => (b.label.toLowerCase().startsWith(q) - a.label.toLowerCase().startsWith(q)) || a.label.localeCompare(b.label));
  } else {
    apps = APPS.filter(a => !isHidden(a.key));
    if (dFilter === 'Most used') apps = apps.filter(a => X.counts[a.key]).sort((a, b) => X.counts[b.key] - X.counts[a.key]).slice(0, 24);
    else if (dFilter === 'New') apps = apps.slice().sort((a, b) => (b.installed || 0) - (a.installed || 0)).slice(0, 16);
    else if (dFilter !== 'All') apps = sortedApps(apps.filter(a => (X.groups[a.key] || []).includes(dFilter)));
    else apps = sortedApps(apps);
  }
  const g = el('div', { class: 'agrid' });
  if (!q && dFilter === 'All' && S.folderInDrawer) {
    for (const f of allItems().filter(x => x.t === 'folder')) {
      const t = tileEl(f, null);
      t.addEventListener('click', () => openFolder(f));
      g.append(t);
    }
  }
  let lastLetter = '';
  const letters = !q && dFilter === 'All' && S.sort === 'az' && !S.groupColor && apps.length > 24;
  for (const a of apps) {
    if (letters) {
      const L0 = (a.label[0] || '#').toUpperCase().replace(/[^A-Z]/, '#');
      if (L0 !== lastLetter) { lastLetter = L0; g.append(el('div', { class: 'letter', text: L0 })); }
    }
    g.append(appTile(a));
  }
  list.append(g);
  if (!apps.length) {
    list.append(el('p', { class: 'empty-note', text: q ? 'No apps match.' : dFilter === 'Most used' ? 'Apps you open from Tiles show up here.' : dFilter !== 'All' ? 'No apps in this group yet. Hold an app and pick Groups.' : 'No apps found.' }));
  }
  if (q) {
    const rows = el('div', { class: 'rows' });
    if (S.s_settings) for (const r of settingsMatches(q).slice(0, 5)) rows.append(el('button', { onclick: () => { closeDrawer(); r.go(); } },
      el('span', { class: 'av', style: { background: colorOf(4) }, text: r.title[0] }), el('span', { class: 'grow' }, el('div', { class: 't', text: r.title }), el('div', { class: 's', text: r.where })), el('span', { class: 'out', html: r.phone ? ICONS.out : '' })));
    if (S.s_web) rows.append(el('button', { onclick: () => webSearch(dQuery) },
      el('span', { class: 'av', style: { background: colorOf(2) }, text: 'W' }), el('span', { class: 'grow' }, el('div', { class: 't', text: 'Search the web for \u201c' + dQuery.trim() + '\u201d' }), el('div', { class: 's', text: ENGINES[S.engine][0] }))));
    if (rows.children.length) list.append(el('div', { class: 'grp', style: { marginTop: '16px' } }, el('span', { class: 'cap', text: 'More results' }), rows));
  }
}
const ENGINES = { google: ['Google', 'https://www.google.com/search?q='], duck: ['DuckDuckGo', 'https://duckduckgo.com/?q='], bing: ['Bing', 'https://www.bing.com/search?q='] };
function webSearch(q) {
  closeDrawer();
  call('openSpecial', { what: 'web', url: ENGINES[S.engine][1] + encodeURIComponent(q.trim()) }).catch(e => toast(e.message));
}
$('dq').addEventListener('input', e => { dQuery = e.target.value; $('dchips').hidden = !!dQuery.trim(); renderDrawer(); });
$('dq').addEventListener('keydown', e => {
  if (e.key !== 'Enter') return;
  const first = $('dlist').querySelector('.tile[data-key]');
  if (first) { launch(first.dataset.key, first); setTimeout(closeDrawer, 250); }
  else if (dQuery.trim() && S.s_web) webSearch(dQuery);
});
$('dclose').innerHTML = ICONS.down; $('dgear').innerHTML = ICONS.gear;
$('dclose').addEventListener('click', closeDrawer);
$('dgear').addEventListener('click', () => openSettings('drawer'));

// Taps, holds and pull-down-to-close inside the drawer
(function drawerTouch() {
  const list = $('dlist');
  let s = null;
  drawer.addEventListener('pointerdown', e => {
    const t = e.target.closest('.tile[data-key]');
    s = { x: e.clientX, y: e.clientY, t, top: list.scrollTop <= 0, moved: false, inList: !!e.target.closest('#dlist'), head: !!e.target.closest('.head') };
    if (t) { t.classList.add('press'); s.lp = setTimeout(() => { if (!s || s.moved) return; t.classList.remove('press'); haptic('long'); s.held = true; appMenu(t.dataset.key); }, 450); }
  });
  drawer.addEventListener('pointermove', e => {
    if (!s) return;
    if (Math.hypot(e.clientX - s.x, e.clientY - s.y) > 10) { s.moved = true; clearTimeout(s.lp); if (s.t) s.t.classList.remove('press'); }
  });
  const up = e => {
    if (!s) return;
    clearTimeout(s.lp);
    const dy = e.clientY - s.y;
    if (s.t) s.t.classList.remove('press');
    if ((s.top || s.head) && dy > 90 && Math.abs(e.clientX - s.x) < 80) { s = null; closeDrawer(); return; }
    if (s.t && !s.moved && !s.held) { const k = s.t.dataset.key, el0 = s.t; launch(k, el0); setTimeout(closeDrawer, 300); }
    s = null;
  };
  drawer.addEventListener('pointerup', up);
  drawer.addEventListener('pointercancel', () => { if (s) clearTimeout(s.lp); s = null; });
  drawer.addEventListener('contextmenu', e => e.preventDefault());
})();

// ---------- the menu for one app ----------
function appMenu(key) {
  const a = app(key);
  if (!a) return;
  const groups = X.groups[key] || [];
  actionSheet(a.label, [
    onHome(key) ? null : { label: 'Add to home', fn: () => { const it = addToHome(key); reflow(); renderHome(); save(); toast('Added to home', 'Edit', () => openEdit(it)); } },
    { label: 'Groups' + (groups.length ? ': ' + groups.join(', ') : ''), fn: () => groupPicker(key) },
    { label: isHidden(key) ? 'Show this app again' : 'Hide this app', fn: () => { toggleHidden(key); } },
    { label: 'App info', fn: () => call('appInfo', { key }).catch(e => toast(e.message)) },
    { label: 'Uninstall', danger: true, fn: () => call('uninstall', { pkg: a.pkg }).catch(e => toast(e.message)) },
  ]);
}
function toggleHidden(key) {
  if (isHidden(key)) X.hidden = X.hidden.filter(k => k !== key);
  else X.hidden.push(key);
  save(); reflow(); renderHome();
  if (drawer.classList.contains('open')) renderDrawer();
  toast(isHidden(key) ? appLabel(key) + ' is hidden. Find it in Settings, Hidden apps.' : appLabel(key) + ' is back');
}
function groupPicker(key) {
  openOverlay('groups', (o, close) => {
    const cur0 = new Set(X.groups[key] || []);
    const box = el('div', { class: 'optgrid', style: { '--n': 2 } });
    const draw = () => {
      box.innerHTML = '';
      for (const n of X.groupNames) box.append(el('button', { class: 'opt soft' + (cur0.has(n) ? ' on' : ''), text: n, onclick: () => { cur0.has(n) ? cur0.delete(n) : cur0.add(n); draw(); } }));
    };
    draw();
    o.append(el('div', { class: 'panel bottom' }, el('h2', { text: 'Groups for ' + appLabel(key) }), box,
      el('div', { class: 'btnrow' },
        el('button', { class: 'pill ghosty', text: 'New group', onclick: () => promptBox('New group', '', v => { if (!X.groupNames.includes(v)) X.groupNames.push(v); cur0.add(v); draw(); save(); }) }),
        el('button', { class: 'pill sand', text: 'Done', onclick: () => { X.groups[key] = [...cur0]; if (!X.groups[key].length) delete X.groups[key]; save(); close(); if (drawer.classList.contains('open')) { renderChips(); renderDrawer(); } } }))));
  });
}

// ---------- folders ----------
function openFolder(f, fresh) {
  openOverlay('folder', (o, close) => {
    const grid = el('div', { class: 'fgrid' });
    const title = el('h2', { text: f.name || 'Folder' });
    const draw = () => {
      grid.innerHTML = '';
      for (const k of f.apps) {
        if (!app(k)) continue;
        const t = tileEl({ id: '', t: 'app', key: k, w: 1, h: 1, c: hashColor(k), shows: 'name' }, null, { forceLabel: true });
        let lp = 0, held = false, sx = 0, sy = 0, moved = false;
        t.addEventListener('pointerdown', e => { held = false; moved = false; sx = e.clientX; sy = e.clientY; lp = setTimeout(() => { held = true; haptic('long'); folderAppMenu(f, k, () => { if (f.apps.length < 2) close(); else draw(); }); }, 450); });
        t.addEventListener('pointermove', e => { if (Math.hypot(e.clientX - sx, e.clientY - sy) > 10) { moved = true; clearTimeout(lp); } });
        t.addEventListener('pointerup', () => { clearTimeout(lp); if (!held && !moved) { launch(k, t); setTimeout(close, 300); } });
        t.addEventListener('contextmenu', e => e.preventDefault());
        grid.append(t);
      }
    };
    draw();
    const rename = () => promptBox('Folder name', f.name, v => { f.name = v; title.textContent = v; save(); renderHome(); });
    o.append(el('div', { class: 'panel center', style: { maxHeight: '72%' } },
      el('div', { class: 'phead' }, title, el('button', { class: 'pill ghosty', text: 'Rename', onclick: rename })),
      grid,
      el('div', { class: 'btnrow' },
        el('button', { class: 'pill ghosty', text: 'Add apps', onclick: () => pickApps('Apps in ' + (f.name || 'this folder'), f.apps, keys => { f.apps = keys; dissolveIfSmall(f); save(); renderHome(); close(); if (f.apps.length >= 2) openFolder(f); }) }),
        el('button', { class: 'pill ghosty', text: 'Edit tile', onclick: () => { close(); openEdit(f); } })),
      el('p', { class: 'hint', text: 'Drop any tile on another to make a folder.' })));
    if (fresh) setTimeout(rename, 250);
  });
}
function folderAppMenu(f, k, after) {
  actionSheet(appLabel(k), [
    { label: 'Move to home', fn: () => { f.apps = f.apps.filter(x => x !== k); const l = locate(f.id); if (l) l.arr.splice(l.idx + 1, 0, appItem(k)); dissolveIfSmall(f); reflow(); renderHome(); save(); after(); } },
    { label: 'Remove from folder', fn: () => { f.apps = f.apps.filter(x => x !== k); dissolveIfSmall(f); reflow(); renderHome(); save(); after(); } },
    { label: 'App info', fn: () => call('appInfo', { key: k }).catch(e => toast(e.message)) },
    { label: 'Uninstall', danger: true, fn: () => call('uninstall', { pkg: app(k).pkg }).catch(e => toast(e.message)) },
  ]);
}
function dissolveIfSmall(f) {
  if (f.apps.length >= 2) return;
  const l = locate(f.id);
  if (!l) return;
  if (f.apps.length === 1) l.arr.splice(l.idx, 1, appItem(f.apps[0], f.w, f.h, 'name', f.c));
  else l.arr.splice(l.idx, 1);
}
// Checkbox picker of apps (for folders)
function pickApps(title, chosen, done) {
  openOverlay('pick', (o, close) => {
    const set = new Set(chosen);
    const g = el('div', { class: 'agrid checks' });
    const q = el('input', { class: 'search', placeholder: 'Find an app', type: 'search' });
    const draw = () => {
      g.innerHTML = '';
      const s = q.value.trim().toLowerCase();
      for (const a of APPS.filter(a => !s || a.label.toLowerCase().includes(s))) {
        const t = appTile(a);
        t.classList.toggle('picked', set.has(a.key));
        t.addEventListener('click', () => { set.has(a.key) ? set.delete(a.key) : set.add(a.key); t.classList.toggle('picked', set.has(a.key)); });
        g.append(t);
      }
    };
    q.addEventListener('input', draw);
    draw();
    o.append(el('div', { class: 'panel bottom', style: { top: 'calc(var(--st) + 20px)' } },
      el('h2', { text: title }), q, el('div', { class: 'scroll', style: { flex: 1 } }, g),
      el('div', { class: 'btnrow' }, el('button', { class: 'pill ghosty', text: 'Cancel', onclick: close }),
        el('button', { class: 'pill sand', text: 'Done', onclick: () => { close(); done(chosen.filter(k => set.has(k)).concat([...set].filter(k => !chosen.includes(k)))); } }))));
  });
}

// ---------- editing a tile ----------
const SIZES = [[1, 1], [2, 1], [2, 2], [4, 1], [4, 2]];
function openEdit(it) {
  if (it.t === 'apps') return;
  openOverlay('edit', (o, close) => {
    const prevBox = el('div', { class: 'prev-tile' });
    const { cols } = gridDims();
    const inDock = (locate(it.id) || {}).where === 'dock';
    const cellW = Math.min(84, (window.innerWidth - 80) / 4);
    const drawPrev = () => {
      prevBox.innerHTML = '';
      const w = inDock ? 1 : it.w, h = inDock ? 1 : it.h;
      const t = tileEl(it, null);
      Object.assign(t.style, { width: (w * cellW + (w - 1) * 10) + 'px', height: (h * (cellW * 1.08) + (h - 1) * 10) + 'px' });
      prevBox.append(t);
    };
    const changed = () => { drawPrev(); reflow(); renderHome(); save(); };
    const sizeRow = el('div', { class: 'optgrid', style: { '--n': SIZES.length } });
    const drawSizes = () => {
      sizeRow.innerHTML = '';
      for (const [w, h] of SIZES) {
        const b = el('button', { class: 'opt' + (it.w === w && it.h === h ? ' on' : ''), text: w + ' x ' + h, onclick: () => { it.w = w; it.h = h; drawSizes(); changed(); } });
        if (w > cols || inDock) b.disabled = true;
        sizeRow.append(b);
      }
    };
    drawSizes();
    const sws = el('div', { class: 'swatches' });
    const drawSw = () => { sws.innerHTML = ''; pal().forEach((c, i) => sws.append(el('button', { class: 'sw' + (it.c === i ? ' on' : ''), 'aria-label': COLOR_NAMES[i], style: { background: c }, onclick: () => { it.c = i; drawSw(); changed(); } }))); };
    drawSw();
    const note = el('input', { class: 'field', placeholder: 'Big text, like TV or Bills due', value: it.note || '', maxlength: 18 });
    const note2 = el('input', { class: 'field', placeholder: 'Small line under it (optional)', value: it.note2 || '', maxlength: 24 });
    note.addEventListener('input', () => { it.note = note.value; changed(); });
    note2.addEventListener('input', () => { it.note2 = note2.value; changed(); });
    const noteBox = el('div', { class: 'grp' }, note, note2);
    const shows = el('div', { class: 'optgrid', style: { '--n': 3 } });
    const list = it.t === 'folder' ? [['count', 'How many'], ['note', 'Note']] : it.t === 'settings' ? [['name', 'Name only']] : SHOWS;
    const drawShows = () => {
      shows.innerHTML = '';
      for (const [k, lbl] of list) shows.append(el('button', { class: 'opt soft' + (it.shows === k ? ' on' : ''), text: lbl, onclick: () => { it.shows = k; drawShows(); changed(); } }));
      noteBox.hidden = it.shows !== 'note';
    };
    drawShows();
    const nameF = el('input', { class: 'field', placeholder: it.t === 'app' ? appLabel(it.key) : 'Name', value: it.name || '', maxlength: 30 });
    nameF.addEventListener('input', () => { it.name = nameF.value.trim() || undefined; changed(); });
    const actions = el('div', { class: 'btnrow' });
    if (it.t === 'app') {
      actions.append(
        el('button', { class: 'pill ghosty', text: 'App info', onclick: () => call('appInfo', { key: it.key }).catch(e => toast(e.message)) }),
        el('button', { class: 'pill ghosty', text: 'Hide', onclick: () => { close(); toggleHidden(it.key); } }),
        el('button', { class: 'pill danger', text: 'Uninstall', onclick: () => call('uninstall', { pkg: (app(it.key) || {}).pkg }).catch(e => toast(e.message)) }));
    }
    if (it.t === 'folder') actions.append(el('button', { class: 'pill ghosty', text: 'Open folder', onclick: () => { close(); openFolder(it); } }),
      el('button', { class: 'pill danger', text: 'Ungroup', onclick: () => { close(); ungroup(it); } }));
    actions.append(el('button', { class: 'pill ghosty', text: 'Remove from home', onclick: () => { close(); removeItem(it); } }));
    drawPrev();
    o.append(prevBox,
      el('p', { class: 'hint', style: { marginTop: '18px', textShadow: '0 1px 6px rgba(0,0,0,.4)' }, text: S.lock ? 'Layout is locked. Unlock it in Settings, Home screen, to drag tiles.' : 'Hold a tile and drag it to move it. Other tiles slide aside.' }),
      el('div', { class: 'panel bottom scroll' },
        el('div', { class: 'phead' }, el('h2', { class: 'serif', text: 'Edit tile' }), el('button', { class: 'pill', text: 'Done', onclick: close })),
        inDock ? null : el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Size' }), sizeRow),
        el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Color' }), sws),
        el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Shows' }), shows, noteBox),
        it.t === 'apps' ? null : el('div', { class: 'grp' }, el('span', { class: 'cap', text: 'Name on the tile' }), nameF),
        actions));
  });
}
function removeItem(it) {
  const l = locate(it.id);
  if (!l) return;
  l.arr.splice(l.idx, 1);
  if (it.t === 'settings') { S.settingsTile = false; }
  reflow(); renderHome(); save();
  toast('Removed from home. It\u2019s still in All apps.', 'Undo', () => { l.arr.splice(l.idx, 0, it); if (it.t === 'settings') S.settingsTile = true; reflow(); renderHome(); save(); });
}
function ungroup(f) {
  const l = locate(f.id);
  if (!l) return;
  l.arr.splice(l.idx, 1, ...f.apps.filter(k => app(k)).map(k => appItem(k)));
  reflow(); renderHome(); save();
}
