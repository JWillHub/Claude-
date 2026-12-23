// Ledger: no gray color choices, purple is a strong purple, and saved lavender/gray colors are fixed once.
// Run: npm i jsdom && node tests/ledger/palette.test.js
const { JSDOM } = require('jsdom');
const fs = require('fs');
const dir = process.argv[2] || require('path').join(__dirname, '../../ledger');
let ok = 0, bad = 0; const t = (c, m) => { if (c) ok++; else { bad++; console.log('FAIL', m); } };
const GRAYS = ['#9CA3AF', '#52525B'], PURPLE = '#A855F7';
function boot(stored) {
  const html = fs.readFileSync(dir + '/index.html', 'utf8').replace('<script src="js/app.js"></script>', '');
  const dom = new JSDOM(html, { runScripts: 'outside-only', pretendToBeVisual: true, url: 'https://x.test/' });
  const w = dom.window;
  if (stored) w.localStorage.setItem('ledger.v1', JSON.stringify(stored));
  w.eval(fs.readFileSync(dir + '/js/app.js', 'utf8'));
  return { w, L: w.__ledger, d: w.document };
}
const click = (w, el) => el.dispatchEvent(new w.MouseEvent('click', { bubbles: true }));
// fresh install
{
  const { w, L, d } = boot(null);
  const k = L.key;
  t(!L.S.settings.types.some((x) => GRAYS.includes(x.color.toUpperCase())), 'no gray default types');
  t(L.S.settings.types.find((x) => x.id === 'meet').color === PURPLE, 'Meeting is the new purple');
  L.S.days[k] = { items: [{ id: 'a1', type: 'appt', s: 600, e: 660, title: '', color: '' }] }; L.render();
  click(w, d.querySelector('[data-item="a1"]'));
  const dots = [...d.querySelectorAll('.tdot')].map((x) => x.dataset.dc.toUpperCase());
  t(dots.length === 8, 'eight colors on the edit card (' + dots.length + ')');
  t(!dots.includes('#C08457'), 'no brown');
  t(!dots.some((c) => GRAYS.includes(c)), 'no gray on the edit card');
  t(dots.includes(PURPLE) && !dots.includes('#A78BFA'), 'purple is the strong purple');
  click(w, d.querySelector('.tdot[data-dc="' + PURPLE + '"]')); click(w, d.getElementById('dSave'));
  t(L.S.days[k].items[0].color === PURPLE, 'purple saved on the slot');
  t(d.querySelector('[data-item="a1"]').style.background === 'rgb(168, 85, 247)', 'slot shows purple');
  t(d.querySelector('[data-item="a1"]').style.color === 'rgb(10, 10, 10)', 'dark text on purple');
  // every offered color gets the same dark text, on slots and on the edit card's top
  L.S.days[k].items = dots.map((c, i) => ({ id: 'c' + i, type: 'appt', s: 480 + i * 30, e: 500 + i * 30, title: '', color: c })); L.render();
  t(dots.every((c, i) => d.querySelector('[data-item="c' + i + '"]').style.color === 'rgb(10, 10, 10)'), 'dark text on every color');
  click(w, d.querySelector('[data-item="c' + dots.indexOf(PURPLE) + '"]'));
  t(d.getElementById('dHero').style.color === 'rgb(10, 10, 10)', 'dark text on the edit card top for purple');
  click(w, d.getElementById('dCancel') || d.getElementById('dSave'));
}
// saved data from the old palette
{
  const old = { settings: { start: 480, end: 1140, label: 'title', clock24: false, zoom: 'normal', vibrate: true, presets: [60, 120, 180, 240],
    types: [{ id: 'appt', name: 'Appointment', color: '#2DD4BF' }, { id: 'paper', name: 'Paperwork', color: '#9CA3AF' }, { id: 'meet', name: 'Meeting', color: '#A78BFA' },
      { id: 'group', name: 'Group', color: '#60A5FA' }, { id: 'lunch', name: 'Lunch', color: '#52525B' }, { id: 'outlook', name: 'Outlook', color: '#4ADE80' }] },
    days: { '2026-12-22': { items: [{ id: 'x1', type: 'appt', s: 600, e: 660, title: '', color: '#A78BFA' }, { id: 'x2', type: 'appt', s: 700, e: 760, title: '', color: '#9CA3AF' }] } },
    repeats: [{ id: 'r1', dow: 1, from: '2026-12-21', skip: [], type: 'group', s: 540, e: 600, title: '', color: '#a78bfa' }] };
  const { L } = boot(old);
  const ty = (id) => L.S.settings.types.find((x) => x.id === id).color;
  t(ty('meet') === PURPLE, 'old lavender type is now purple');
  t(!GRAYS.includes(ty('paper')) && !GRAYS.includes(ty('lunch')), 'gray types got a color');
  t(ty('paper') !== ty('lunch'), 'they got different colors');
  const items = L.S.days['2026-12-22'].items;
  t(items[0].color === PURPLE, 'slot lavender is now purple');
  t(items[1].color === '', 'slot gray now follows its type');
  t(L.S.repeats[0].color === PURPLE, 'weekly slot lavender is now purple');
  const ty2 = JSON.stringify(L.S.settings.types); L.render();
  t(JSON.stringify(L.S.settings.types) === ty2, 'runs once');
}
// brown and outside colors from before Dec 23
{
  const old = { settings: { palV: 2, types: [{ id: 'appt', name: 'Appointment', color: '#2DD4BF' }, { id: 'lunch', name: 'Lunch', color: '#C08457' },
      { id: 'outlook', name: 'Outlook', color: '#C08457' }] },
    days: { '2026-12-23': { items: [{ id: 'u1', type: 'outlook', s: 450, e: 540, title: 'UA Testing', color: '#C08457' }, { id: 'u2', type: 'outlook', s: 600, e: 660, title: '', color: '#1E88E5' }] } },
    repeats: [] };
  const { L } = boot(old);
  const ty = (id) => L.S.settings.types.find((x) => x.id === id).color;
  t(ty('lunch') !== '#C08457' && ty('outlook') !== '#C08457', 'brown types got a picker color');
  t(ty('outlook') === '#4ADE80', 'Outlook type is green (' + ty('outlook') + ')');
  const it = L.S.days['2026-12-23'].items;
  t(it[0].color === '', 'brown slot follows its type');
  t(it[1].color === '#60A5FA', 'an outside blue becomes the picker blue (' + it[1].color + ')');
}
console.log(bad ? bad + ' failed, ' + ok + ' ok' : ok + ' ok');
process.exit(bad ? 1 : 0);
