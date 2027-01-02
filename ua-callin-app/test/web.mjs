// Opens the UA Call-in web app in Chrome at a phone's size, adds clients and checks the picks. Exits 1 if a check fails.
// Run from the repo root after `npm i playwright`, with a server on :8765 serving the repo.
import { chromium } from 'playwright';
import fs from 'node:fs';
fs.mkdirSync('ua-callin-app/shots', { recursive: true });
const browser = await chromium.launch({ channel: 'chrome' });
const ctx = await browser.newContext({ viewport: { width: 412, height: 915 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
const page = await ctx.newPage();
const errors = [];
page.on('pageerror', e => errors.push(String(e)));
page.on('console', m => { if (m.type() === 'error' && !/fonts\.g/.test(m.text())) errors.push(m.text()); });
let fails = 0;
const ok = (cond, what) => { console.log((cond ? 'PASS ' : 'FAIL ') + what); if (!cond) fails++; };
const shot = n => page.screenshot({ path: `ua-callin-app/shots/${n}.png` });

await page.clock.install({ time: new Date('2027-02-01T08:00:00') }); // a Monday, before the 8:30 a.m. lock
await page.goto('http://localhost:8765/ua-callin/');
await page.evaluate(() => localStorage.clear()); await page.reload();
await shot('01-empty');
const people = [['Test','A','KS'],['Sample','B','MO',6],['Demo','C','KS'],['Trial','D','MO',4],['Check','E','KS'],['Mock','F','KS'],['Proof','G','MO',8],['Draft','H','KS']];
await page.click('#openC');
for (const [f, l, g, t] of people) {
  await page.click('#addC');
  await page.fill('#fFirst', f); await page.fill('#fLast', l);
  await page.click(`[data-g="${g}"]`);
  if (g === 'MO') for (let i = 4; i < t; i++) await page.click('[data-t="+"]');
  await page.click('#seS');
}
await shot('02-clients');
const st = await page.evaluate(() => JSON.parse(localStorage.getItem('ua-callin-v1')));
ok(st.clients.length === 8, '8 clients saved');
ok(st.clients.filter(c => c.g === 'MO').map(c => c.t).join() === '6,4,8', 'Missouri counts saved: ' + st.clients.filter(c => c.g === 'MO').map(c => c.t).join());
await page.click('#closeC');
await page.waitForTimeout(200);
const n = await page.locator('#list li[data-id]').count();
ok(n >= 1 && n <= 8, 'today has the clients still due: ' + n);
await shot('03-today');
for (let i = 0; i < 20; i++) {
  await page.click('#repick');
  const s = await page.evaluate(() => JSON.parse(localStorage.getItem('ua-callin-v1')));
  const all = Object.values(s.days).flat();
  if (new Set(all).size !== all.length) { ok(false, 'nobody twice in a week'); break; }
  if (i === 19) ok(true, 'nobody twice in a week over 20 repicks');
}
await page.locator('#list li[data-id]').first().click();
ok(await page.locator('#sn').isVisible(), 'tapping a name opens the swap sheet');
await shot('04-swap');
ok(await page.evaluate(() => window.uaBack()) === true, 'back closes the sheet');

// tabs
await page.click('[data-tab="vCal"]');
ok(await page.locator('#vCal').isVisible() && !(await page.locator('#vHome').isVisible()), 'Calendar tab opens');
ok(await page.locator('#calL li').count() >= 1, 'calendar shows the picked day\'s names: ' + await page.locator('#calL li').count());
await shot('05-calendar');
await page.click('[data-tab="vHist"]');
await page.fill('#histQ', 'Sample');
ok(await page.locator('.hc').count() === 1, 'client history search finds one client');
await shot('06-history');
await page.click('[data-tab="vSet"]');
await page.fill('#sAm', '7:30 and 8:30 a.m.');
ok((await page.locator('#sPv').innerText()).includes('7:30 and 8:30 a.m.'), 'script uses the morning window from Settings');
await shot('07-settings');
ok(await page.evaluate(() => window.uaBack()) === true && await page.locator('#vHome').isVisible(), 'back goes to Home');

// today locks at 8:30 a.m.
await page.clock.setFixedTime(new Date('2027-02-01T08:31:00'));
await page.click('[data-day="1"]'); await page.click('[data-day="0"]');
ok(await page.locator('#repick').isDisabled(), 'Shuffle is blocked on today after 8:30 a.m.');
ok(await page.locator('[data-day="0"] svg').count() === 1 && await page.locator('[data-day="1"] svg').count() === 0, 'lock icon on today only');
await page.click('[data-day="1"]');
ok(!(await page.locator('#repick').isDisabled()), 'Shuffle still works for Tuesday');
await shot('08-locked');

// one-line header (Blue glass is the one-line look)
await page.click('[data-tab="vSet"]'); await page.click('button[data-look="glass"]'); await page.click('[data-tab="vHome"]');
{const h = await page.evaluate(() => { const e = document.getElementById('date'); return [e.getBoundingClientRect().height, parseFloat(getComputedStyle(e).fontSize), e.scrollWidth <= e.clientWidth]; });
 ok(h[0] < h[1] * 1.6 && h[2], 'date header fits on one line: ' + h.join(' '));}
// step ahead through the month
for (let i = 0; i < 3; i++) await page.click('[data-wk="1"]');
await shot('09-week4');
{const s = await page.evaluate(() => JSON.parse(localStorage.getItem('ua-callin-v1')));
 const feb = Object.keys(s.days).filter(k => k.startsWith('2027-02')).sort();
 ok(feb.length >= 16, 'four weeks of February planned: ' + feb.length + ' days');
 let twice = 0; for (let w = 0; w < 4; w++) { const ids = feb.slice(w * 4, w * 4 + 4).flatMap(k => s.days[k]); if (new Set(ids).size !== ids.length) twice++; }
 ok(twice === 0, 'nobody twice in any planned week');
 const over = s.clients.filter(c => feb.filter(k => s.days[k].includes(c.id)).length > (c.g === 'KS' ? 2 : c.t)).length;
 ok(over === 0, 'nobody planned past their monthly count');}
ok(await page.locator('#repick').isEnabled(), 'Shuffle works on an upcoming week');
await page.click('[data-wk="-1"]'); await page.click('[data-wk="-1"]'); await page.click('[data-wk="-1"]'); await page.click('[data-wk="-1"]');
ok(await page.locator('#repick').isDisabled(), 'an earlier week is locked');
await page.click('[data-wk="1"]'); await page.evaluate(() => { document.getElementById('histQ').value = ''; });
// looks: each one switches at once, keeps the client data, and loads its own font
{const before = await page.evaluate(() => localStorage.getItem('ua-callin-v1'));
 const font = { editorial: '600 20px Fraunces', glass: '600 20px Outfit', friendly: '800 20px Nunito' };
 for (const l of ['editorial', 'glass', 'friendly']) {
   await page.click('[data-tab="vSet"]'); await page.click(`button[data-look="${l}"]`);
   ok(await page.evaluate(() => document.documentElement.dataset.look) === l && await page.locator(`button[data-look="${l}"].on`).count() === 1, l + ' look switches at once');
   await page.waitForTimeout(300); await shot(`10-${l}-settings`);
   await page.click('[data-tab="vHome"]'); await page.evaluate(() => document.fonts.ready); await page.waitForTimeout(300);
   ok(await page.evaluate(f => document.fonts.check(f), font[l]), l + ' font is bundled and loaded');
   {const w = await page.evaluate(() => { const e = document.getElementById('date'); return e.scrollWidth <= e.clientWidth; });
    ok(w, l + ' date fits the header');}
   await shot(`10-${l}-home`);
   await page.click('[data-tab="vCal"]'); await page.waitForTimeout(200); await shot(`10-${l}-calendar`);
   await page.click('[data-tab="vHist"]'); await page.waitForTimeout(200); await shot(`10-${l}-history`);
 }
 await page.reload(); ok(await page.evaluate(() => document.documentElement.dataset.look) === 'friendly', 'the chosen look stays after reopening');
 ok(await page.evaluate(() => localStorage.getItem('ua-callin-v1')) === before, 'switching looks leaves the client data alone');
 await page.click('[data-tab="vHome"]'); await page.click('#openC'); await page.waitForTimeout(200); await shot('10-friendly-clients');
 await page.click('#addC'); await page.waitForTimeout(200); await shot('10-friendly-edit'); await page.click('#seX'); await page.click('#closeC');
 await page.click('[data-tab="vSet"]'); await page.click('button[data-look="editorial"]'); await page.click('[data-tab="vHome"]');
}
// dark mode: the switch in the Settings header gives a dark version of each look
{const before = await page.evaluate(() => localStorage.getItem('ua-callin-v1'));
 await page.click('[data-tab="vSet"]'); await page.click('#darkT');
 ok(await page.evaluate(() => document.documentElement.dataset.dark) === 'on' && await page.getAttribute('#darkT', 'aria-checked') === 'true', 'dark mode switches on');
 for (const l of ['editorial', 'glass', 'friendly']) {
   await page.click('[data-tab="vSet"]'); await page.click(`button[data-look="${l}"]`);
   ok(await page.evaluate(() => document.documentElement.dataset.dark) === 'on', l + ' stays dark after picking it');
   await page.waitForTimeout(300); await shot(`11-dark-${l}-settings`);
   await page.click('[data-tab="vHome"]'); await page.waitForTimeout(300); await shot(`11-dark-${l}-home`);
   if (l === 'glass') ok(await page.evaluate(() => getComputedStyle(document.body, '::before').animationName) === 'ufl1', 'Blue glass bubble floats');
   await page.click('[data-tab="vCal"]'); await page.waitForTimeout(200); await shot(`11-dark-${l}-calendar`);
   await page.click('[data-tab="vHist"]'); await page.waitForTimeout(200); await shot(`11-dark-${l}-history`);
 }
 await page.reload(); ok(await page.evaluate(() => document.documentElement.dataset.dark) === 'on', 'dark mode stays after reopening');
 await page.click('[data-tab="vHome"]'); await page.click('#openC'); await page.click('#addC'); await page.waitForTimeout(200); await shot('11-dark-friendly-edit'); await page.click('#seX'); await page.click('#closeC');
 ok(await page.evaluate(() => localStorage.getItem('ua-callin-v1')) === before, 'dark mode leaves the client data alone');
 await page.click('[data-tab="vSet"]'); await page.click('#darkT');
 ok(await page.evaluate(() => document.documentElement.dataset.dark) === 'off', 'dark mode switches off');
}
await page.click('[data-tab="vHome"]'); await page.click('[data-day="1"]'); await page.click('#repick'); await page.waitForTimeout(300);
ok(await page.evaluate(() => !document.getElementById('toast')), 'the app has no pop-ups');
await page.click('#openC'); await page.click('#addC'); await page.click('#seS');
ok(await page.evaluate(() => document.getElementById('fFirst').classList.contains('bad')), 'saving a blank client marks the name box in red');
await page.click('#seX'); await page.click('#closeC');
ok(errors.length === 0, 'no page errors ' + errors.join(' | '));
await browser.close();
process.exit(fails ? 1 : 0);
