'use strict';
// Tiles start-up: load the saved layout and the phone's apps, draw home, and listen to the phone.

window.tilesBack = () => { if (!closeTop() && cur !== 0) setPage(0, true); };

function onHomePress(already) {
  if (layers.length) { closeAll(); return; }
  if (already) run(S.g_home);
}

async function weeklyBackup() {
  if (S.weekly && NATIVE && Date.now() - (S.lastBackup || 0) > 7 * 864e5) await saveBackupNow(true);
}

(async function init() {
  loadState();
  if (NATIVE) { try { const i = await call('getInsets'); window.setInsets(i.top, i.bottom, i.left, i.right, i.ime); } catch (e) {} }
  await loadApps();
  await refreshStatus();
  let firstRun = false;
  if (!L || !Array.isArray(L.pages)) {
    let defs = {};
    if (NATIVE) { try { defs = await call('defaults'); } catch (e) {} }
    buildDefault(defs);
    X.known = APPS.map(a => a.key);
    saveNow();
    firstRun = true;
  } else syncApps();
  if (S.palette === 'wall') loadWallColors();
  renderHome();
  startClock();
  requestAnimationFrame(() => { sizeRows(); setPage(cur, false); });

  if (T && T.addListener) {
    T.addListener('appsChanged', async () => { await loadApps(); syncApps(); refreshTiles(); if (drawer.classList.contains('open')) renderDrawer(); });
    T.addListener('home', e => onHomePress(!!(e && e.already)));
    T.addListener('resume', async () => { tickClock(); await refreshStatus(); refreshTiles(); weeklyBackup(); });
    T.addListener('badges', e => { BADGES = (e && e.counts) || {}; refreshTiles(); });
  }
  document.addEventListener('visibilitychange', () => { if (!document.hidden) { tickClock(); refreshTiles(); } });
  setTimeout(weeklyBackup, 8000);
  setTimeout(() => checkUpdate(true), 5000);
  if (firstRun && NATIVE && !ST.isDefault) setTimeout(() => confirmBox('Make Tiles your home app?', 'Then the Home button opens Tiles. Android asks you to pick it. You can switch back any time under Settings, Apps, Default apps.', 'Set', makeDefault), 700);
})();
