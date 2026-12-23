// Ledger: a slot's own color (such as purple) survives Outlook's round trip. Run: npm i jsdom && node tests/ledger/color-sync.test.js
const { JSDOM } = require('jsdom');
const fs = require('fs');
const dir = process.argv[2] || require('path').join(__dirname, '../../ledger');
let ok = 0, bad = 0; const t = (c, m) => { if (c) ok++; else { bad++; console.log('FAIL', m); } };
function boot(stored, cal) {
  const html = fs.readFileSync(dir + '/index.html', 'utf8').replace('<script src="js/app.js"></script>', '');
  const dom = new JSDOM(html, { runScripts: 'outside-only', pretendToBeVisual: true, url: 'https://x.test/' });
  const w = dom.window;
  if (stored) w.localStorage.setItem('ledger.v1', JSON.stringify(stored));
  let n = 100;
  const P = {
    check: async () => ({ granted: true }), request: async () => ({ granted: true }),
    calendars: async () => ({ calendars: [{ id: 1, name: 'Calendar', account: 'me@outlook.com', type: 'com.microsoft.office.outlook', writable: true, primary: true }] }),
    counts: async () => ({}),
    day: async ({ from, to }) => ({ from, to, events: cal.filter((e) => e.begin < to && e.end > from).map((e) => Object.assign({}, e)) }),
    insert: async (o) => { const id = ++n; cal.push({ id, begin: o.begin, end: o.end, title: o.title, color: '' }); return { id }; },
    update: async (o) => { const e = cal.find((x) => x.id === o.id); Object.assign(e, { begin: o.begin, end: o.end, title: o.title }); return {}; },
    remove: async (o) => { const i = cal.findIndex((x) => x.id === o.id); if (i >= 0) cal.splice(i, 1); return {}; },
    exists: async (o) => ({ found: cal.some((x) => x.id === o.id) }), exception: async () => ({ id: ++n }), cleanup: async () => ({ titles: [] })
  };
  w.Capacitor = { isNativePlatform: () => true, Plugins: { LedgerCal: P } };
  w.eval(fs.readFileSync(dir + '/js/app.js', 'utf8'));
  return { w, L: w.__ledger, d: w.document };
}
(async () => {
  const cal = [];
  let { w, L, d } = boot(null, cal);
  const k = L.key;
  Object.assign(L.S.sync, { on: true, cal: 1, calName: 'Calendar', v2: true });
  const click = (el) => el.dispatchEvent(new w.MouseEvent('click', { bubbles: true }));
  L.S.days[k] = { items: [{ id: 'a1', type: 'appt', s: 600, e: 660, title: 'JD', color: '' }] };
  L.render();
  // pick purple on the edit card and save
  click(d.querySelector('[data-item="a1"]'));
  click(d.querySelector('.tdot[data-dc="#A855F7"]'));
  click(d.getElementById('dSave'));
  const it = () => L.S.days[k].items.find((x) => x.title === 'JD');
  t(it().color === '#A855F7', 'purple saved');
  await new Promise((r) => setTimeout(r, 500)); d.getElementById('sheet').hidden = true;
  await L.sync(); if (L.S.sync.err) console.log('sync err', L.S.sync.err);
  t(cal.length === 1 && it().ev === 'e' + cal[0].id, 'sent to the calendar');
  // 1. Outlook reads it back with a color of its own: purple stays
  cal[0].color = '#3366CC';
  await L.sync();
  t(it().color === '#A855F7', 'purple kept when Outlook gives its own color');
  // a real color change made in Outlook later still comes through
  cal[0].color = '#FF0000';
  await L.sync();
  t(it().color === '#F87171', 'later Outlook color change still comes in, as the nearest picker color (' + it().color + ')');
  it().color = '#A855F7';
  // 2. Outlook saves the event under a new number: same slot, same type and color, no Outlook copy
  const old = cal[0]; cal.length = 0; cal.push(Object.assign({}, old, { id: 999, color: '' }));
  await L.sync();
  const items = L.S.days[k].items;
  t(items.length === 1, 'no duplicate and nothing deleted (' + items.length + ')');
  t(it() && it().type === 'appt' && it().color === '#A855F7', 'type and purple kept after renumbering');
  t(it() && it().ev === 'e999', 'linked to the new event');
  t(!L.S.settings.types.some((x) => x.id === 'outlook'), 'no Outlook type made');
  await L.sync();
  t(L.S.days[k].items.length === 1 && cal.length === 1, 'steady on the next sync');
  // 3. a real deletion in Outlook still removes the slot
  cal.length = 0; await L.sync();
  t(L.S.days[k].items.length === 0, 'deleted in Outlook still deletes');
  // 4. purple stays in the color row however many times it is used
  L.S.days[k] = { items: [1, 2, 3].map((i) => ({ id: 'p' + i, type: 'paper', s: 480 + i * 60, e: 510 + i * 60, title: '', color: '' })) };
  L.render();
  for (const i of [1, 2, 3]) {
    click(d.querySelector('[data-item="p' + i + '"]'));
    t(!!d.querySelector('.tdot[data-dc="#A855F7"]'), 'purple offered on card ' + i);
    click(d.querySelector('.tdot[data-dc="#A855F7"]')); click(d.getElementById('dSave'));
  }
  t(L.S.days[k].items.every((x) => x.color === '#A855F7'), 'all three purple');
  console.log(bad ? bad + ' failed, ' + ok + ' ok' : ok + ' ok');
  process.exit(bad ? 1 : 0);
})().catch((e) => { console.log('ERR', e); process.exit(1); });
