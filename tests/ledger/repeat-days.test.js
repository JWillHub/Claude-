// Ledger: Repeat picks weekdays with circles (like Dawn), and the Duplicate button is gone.
// Run: npm i jsdom && node tests/ledger/repeat-days.test.js
const { JSDOM } = require('jsdom');
const fs = require('fs');
const dir = process.argv[2] || require('path').join(__dirname, '../../ledger');
let ok = 0, bad = 0; const t = (c, m) => { if (c) ok++; else { bad++; console.log('FAIL', m); } };
function boot(stored, P) {
  const html = fs.readFileSync(dir + '/index.html', 'utf8').replace('<script src="js/app.js"></script>', '');
  const dom = new JSDOM(html, { runScripts: 'outside-only', pretendToBeVisual: true, url: 'https://x.test/' });
  const w = dom.window;
  if (stored) w.localStorage.setItem('ledger.v1', JSON.stringify(stored));
  if (P) w.Capacitor = { isNativePlatform: () => true, Plugins: { LedgerCal: P } };
  w.eval(fs.readFileSync(dir + '/js/app.js', 'utf8'));
  return { w, L: w.__ledger, d: w.document };
}
const pad = (n) => (n < 10 ? '0' : '') + n;
const key = (x) => x.getFullYear() + '-' + pad(x.getMonth() + 1) + '-' + pad(x.getDate());
(async () => {
  const { w, L, d } = boot(null);
  const click = (el) => el.dispatchEvent(new w.MouseEvent('click', { bubbles: true }));
  // go to the next Monday
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  let n = 0; while (new Date(L.key.replace(/-/g, '/')).getDay() !== 1 && n++ < 8) { L.go(1); await sleep(450); }
  const mon = L.key, base = new Date(mon.replace(/-/g, '/'));
  const kOf = (i) => key(new Date(base.getFullYear(), base.getMonth(), base.getDate() + i));
  L.S.days[mon] = { items: [{ id: 'a1', type: 'appt', s: 600, e: 660, title: 'GRP', color: '' }] }; L.render();
  const open = (id) => click(d.querySelector('[data-item="' + id + '"]'));
  open('a1');
  t(!d.getElementById('dDup'), 'no Duplicate button');
  t(!!d.getElementById('dSave'), 'Save is still there');
  const circles = [...d.querySelectorAll('.rday')];
  t(circles.map((x) => x.textContent).join('') === 'MTWTF', 'circles read M T W T F (' + circles.map((x) => x.textContent).join('') + ')');
  t(circles.every((x) => !x.classList.contains('on')), 'all off for a one-time slot');
  t(d.getElementById('dRepVal').textContent === 'Off', 'Repeat reads Off');
  const rd = (n) => d.querySelector('.rday[data-rd="' + n + '"]');
  click(rd(1)); click(rd(3)); click(rd(5));
  t(rd(1).classList.contains('on') && rd(3).classList.contains('on') && !rd(2).classList.contains('on'), 'picked circles light up');
  t(d.getElementById('dRepVal').textContent === 'Every Mon, Wed, Fri', 'Repeat reads Every Mon, Wed, Fri (' + d.getElementById('dRepVal').textContent + ')');
  click(rd(3)); click(rd(3));
  click(d.getElementById('dSave'));
  t(L.S.repeats.length === 1 && L.S.repeats[0].days.join() === '1,3,5', 'saved as one repeat on Mon, Wed, Fri');
  t(!L.S.days[mon].items.length, 'the one-time slot became the repeat');
  // check which days show it, by reading the app's own day lists
  const shows = (i) => { const k = kOf(i); const r = L.S.repeats[0]; const dow = new Date(k.replace(/-/g, '/')).getDay(); return r.days.includes(dow) && k >= r.from; };
  t(shows(0) && !shows(1) && shows(2) && !shows(3) && shows(4) && !shows(7 + 1) && shows(7), 'shows Mon, Wed, Fri only');
  L.render();
  const blk = d.querySelector('.blk'); t(!!blk && blk.textContent.includes('GRP'), 'shows on Monday');
  // edit the series to weekdays
  open(blk.dataset.item);
  t([1, 3, 5].every((n) => rd(n).classList.contains('on')), 'circles show the saved days');
  click(rd(2)); click(rd(4));
  t(d.getElementById('dRepVal').textContent === 'Every weekday', 'all five read Every weekday');
  click(d.getElementById('dSave'));
  t(L.S.repeats.length === 1 && L.S.repeats[0].days.join() === '1,2,3,4,5', 'now repeats every weekday');
  // turn it off: keeps this day only
  L.render(); open(d.querySelector('.blk').dataset.item);
  [1, 2, 3, 4, 5].forEach((n) => click(rd(n)));
  t(d.getElementById('dRepVal').textContent === 'Off', 'all off reads Off');
  click(d.getElementById('dSave'));
  t(L.S.repeats.length === 0 && L.S.days[mon].items.length === 1, 'turned off keeps a one-time slot today');
  // on a day that isn't picked, the slot stays that day once and the repeat runs on the picked days
  L.go(1); await sleep(450); // Tuesday
  const tue = L.key;
  L.S.days[tue] = { items: [{ id: 't1', type: 'appt', s: 900, e: 960, title: 'TUE', color: '' }] }; L.render();
  open('t1'); click(rd(1)); click(rd(3));
  t(/Stays on this Tuesday once/.test(d.getElementById('dNote').textContent), 'note says it stays today once');
  click(d.getElementById('dSave'));
  t(L.S.days[tue].items.some((x) => x.title === 'TUE'), 'Tuesday keeps its slot');
  t(L.S.repeats.some((r) => r.title === 'TUE' && r.days.join() === '1,3'), 'repeat on Mon and Wed made');
  // an older single-day repeat still works
  const { L: L2 } = boot({ settings: {}, days: {}, repeats: [{ id: 'old', dow: 2, from: '2026-01-01', skip: [], type: 'appt', s: 600, e: 660, title: '' }] });
  t(L2.S.repeats[0].dow === 2, 'old repeat kept');
  // Outlook gets one weekly event with all the picked days, starting on a picked day
  const cal = []; let id = 0;
  const P = { check: async () => ({ granted: true }), day: async ({ from, to }) => ({ from, to, events: [] }), insert: async (o) => { cal.push(o); return { id: ++id }; },
    update: async () => ({}), remove: async () => ({}), exists: async () => ({ found: true }), exception: async () => ({ id: ++id }), cleanup: async () => ({ titles: [] }) };
  const { L: L3 } = boot({ settings: {}, days: {}, repeats: [{ id: 'm', days: [3, 1, 5], from: mon, skip: [], type: 'appt', s: 600, e: 660, title: '' }],
    sync: { on: true, cal: 1, v2: true } }, P);
  await L3.sync();
  const ev = cal.find((x) => x.rrule);
  t(ev && ev.rrule === 'FREQ=WEEKLY;BYDAY=MO,WE,FR', 'rule has MO,WE,FR (' + (ev && ev.rrule) + ')');
  const { L: L4 } = boot({ settings: {}, days: {}, repeats: [{ id: 'm2', days: [3], from: mon, skip: [], type: 'appt', s: 600, e: 660, title: '' }], sync: { on: true, cal: 1, v2: true } }, P);
  await L4.sync();
  const ev2 = cal.filter((x) => x.rrule).pop();
  t(ev2 && new Date(ev2.begin).getDay() === 3, 'event starts on the first picked day');
  console.log(bad ? bad + ' failed, ' + ok + ' ok' : ok + ' ok');
  process.exit(bad ? 1 : 0);
})().catch((e) => { console.log('ERR', e); process.exit(1); });
