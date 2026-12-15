'use strict';
// Lumen: navigation layers, sheets and the tab bar. Loaded in order by index.html; all files share one global scope.
/* ================= navigation (Android back closes the top layer) ================= */
const layers = [];
function pushLayer(name, close){ layers.push({ name, close }); history.pushState({ l:layers.length }, ''); }
function popLayer(){ const l = layers.pop(); if(l) l.close(); }
addEventListener('popstate', e => { const n = (e.state && e.state.l) || 0; if(n >= layers.length && layers.length) popLayer(); while(layers.length > n) popLayer(); });
const back = () => { if(layers.length) history.back(); };

function openSheet(id){
  const el = $('#' + id); if(el.classList.contains('open')) return;
  // switching tabs closes everything that was open on top (another tab, a settings page, a title, a card), newest first
  while(layers.length){ const l = layers.pop(); try{ l.close(); }catch(e){} }
  el.classList.add('open'); dockState();
  if(id === 'lib'){ drawLib(); if(store.get(K_RD, '') && Date.now() - lib.synced > 2 * 60e3) syncNow(true); } if(id === 'set') drawSettings(); if(id === 'watch') drawWatch();
  pushLayer(id, () => { el.classList.remove('open'); dockState(); });
}
const isOpen = s => s === 'home' ? !['lib', 'set', 'watch'].some(x => $('#' + x).classList.contains('open')) : $('#' + s).classList.contains('open');
function coverState(){ document.body.classList.toggle('covered', ['lib', 'set', 'watch', 'title'].some(x => $('#' + x).classList.contains('open'))); }
function placeInd(){
  const on = $('.dk.on'), ind = $('#dkind'); if(!on){ ind.style.opacity = 0; return; }
  ind.style.opacity = 1; ind.style.width = on.offsetWidth + 'px'; ind.style.transform = `translateX(${on.offsetLeft - 6}px)`;
}
// drag the bubble along the bar to switch tabs; it follows the finger, then springs onto the nearest tab
(() => {
  const dock = $('.dock'), ind = $('#dkind'); let x0 = null, off0 = 0, dragging = false, swallow = false;
  dock.addEventListener('pointerdown', e => { const on = $('.dk.on'); if(!on) return; x0 = e.clientX; off0 = on.offsetLeft - 6; dragging = false; });
  dock.addEventListener('pointermove', e => {
    if(x0 == null) return;
    const dx = e.clientX - x0;
    if(!dragging && Math.abs(dx) < 8) return;
    if(!dragging){ dragging = true; dock.classList.add('dragging'); try{ dock.setPointerCapture(e.pointerId); }catch(err){} }
    const tabs = $$('.dk'), max = tabs[tabs.length - 1].offsetLeft - 6;
    let x = off0 + dx; if(x < 0) x = x / 3; if(x > max) x = max + (x - max) / 3;   // soft edges
    ind.style.transform = `translateX(${x}px) scale(1.08, .94)`;
  });
  const end = e => {
    if(x0 == null) return; const was = dragging; x0 = null;
    if(!was) return;
    dragging = false; dock.classList.remove('dragging');
    const m = /translateX\(([-\d.]+)px/.exec(ind.style.transform), x = m ? +m[1] + 6 : 0, tabs = $$('.dk');
    let best = tabs[0]; tabs.forEach(t => { if(Math.abs(t.offsetLeft - x) < Math.abs(best.offsetLeft - x)) best = t; });
    if(best.classList.contains('on')) placeInd(); else { buzz(8); best.click(); }
    swallow = true; setTimeout(() => swallow = false, 60);   // ignore the tap the finger lifts on
  };
  dock.addEventListener('pointerup', end); dock.addEventListener('pointercancel', end);
  dock.addEventListener('click', e => { if(swallow){ e.stopPropagation(); e.preventDefault(); } }, true);
})();
addEventListener('resize', placeInd);
function dockState(){ coverState(); requestAnimationFrame(placeInd); $$('.dk').forEach(b => b.classList.toggle('on', isOpen(b.dataset.sheet))); }
$$('.dk').forEach(b => b.setAttribute('aria-label', b.textContent.trim()));
$$('.dk').forEach(b => b.onclick = () => {
  const s = b.dataset.sheet;
  // tapping the tab you're already on does nothing (no keyboard, no jump home); from a page opened on top of it, it steps back to the tab
  if(s === 'home'){ if(layers.length) history.go(-layers.length); return; }
  if(isOpen(s)){ const i = layers.findIndex(l => l.name === s), above = layers.length - 1 - i; if(i >= 0 && above > 0) history.go(-above); }
  else openSheet(s);
});
dockState();

