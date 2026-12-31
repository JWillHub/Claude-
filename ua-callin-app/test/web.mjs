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
ok(errors.length === 0, 'no page errors ' + errors.join(' | '));
await browser.close();
process.exit(fails ? 1 : 0);
