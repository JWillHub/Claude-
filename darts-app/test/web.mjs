// Plays the darts web app in Chrome at a phone's size and saves screenshots to shots/. Exits 1 if a check fails.
// Run from the repo root after `npm i playwright`, with a server on :8765 serving the repo.
import { chromium } from 'playwright';
import fs from 'node:fs';
fs.mkdirSync('darts-app/shots', { recursive: true });
const browser = await chromium.launch({ channel: 'chrome' });
const ctx = await browser.newContext({ viewport: { width: 412, height: 915 }, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
const page = await ctx.newPage();
const errors = [];
page.on('pageerror', e => errors.push(String(e)));
page.on('console', m => { if (m.type() === 'error') errors.push(m.text()); });
let fails = 0;
const ok = (cond, what) => { console.log((cond ? 'PASS ' : 'FAIL ') + what); if (!cond) fails++; };
const shot = n => page.screenshot({ path: `darts-app/shots/${n}.png` });
const text = s => page.locator(s).innerText();
const ORDER = [20,1,18,4,13,6,10,15,2,17,3,19,7,16,8,11,14,9,12,5];
async function tap(l) {
  const b = await page.locator('#board').boundingBox();
  let x = 0, y = 0;
  if (l === '25') { y = -14 } else if (l !== 'Bull') {
    const m = l[0] === 'D' ? 2 : l[0] === 'T' ? 3 : 1, n = +(m > 1 ? l.slice(1) : l), a = ORDER.indexOf(n) * Math.PI / 10, r = m === 2 ? 78.5 : m === 3 ? 46 : 62;
    x = r * Math.sin(a); y = -r * Math.cos(a);
  }
  const px = b.x + (x + 106) / 212 * b.width, py = b.y + (y + 106) / 212 * b.height;
  await page.mouse.move(px, py); await page.mouse.down(); await page.mouse.move(px + 1, py); await page.mouse.up();
  await page.waitForTimeout(60);
}
const score = k => text(`#panel${k} .sc`);
async function stepTo(id, value) { for (let i = 0; i < 6 && (await page.getAttribute('#' + id, 'data-value')) !== String(value); i++) await page.click(`#${id} [data-dir="1"]`); }
async function setMode(m) { if ((await page.getAttribute('#setup', 'data-mode')) !== m) await page.click('#teamsBtn'); }

await page.goto('http://localhost:8765/darts/');
await page.evaluate(() => localStorage.clear()); await page.reload();
ok(await page.locator('#home').isVisible() && await page.locator('#homeDrills .drill').count() === 4, 'opens on the home page with 4 drills');
ok((await text('#tipToday')).length > 20, 'tip of the day shows');
await shot('00-home');
await page.click('#playBtn');
await page.fill('#n00', 'Josh'); await page.fill('#n10', 'Nicole');
await shot('01-setup');
await page.click('#startBtn');
ok(await score(0) === '300' && await score(1) === '300', 'both start on 300');
ok((await text('#hint .l')) === '3 darts · 300 left', 'darts come first, then points: ' + await text('#hint'));
await shot('02-start');
await tap('T20'); await tap('T20');
await shot('03-two-darts');
await tap('T20');
ok(await score(0) === '120', 'Josh 180 leaves 120');
ok((await text('#hint')).includes('Next: Nicole'), 'turn over hint: ' + await text('#hint'));
await page.click('#nextBtn');
await tap('20'); await tap('1'); await page.click('#missBtn');
ok(await score(1) === '279', 'Nicole 21 leaves 279');
await page.click('#nextBtn');
await tap('T20');
ok(await score(0) === '60', 'Josh on 60: ' + await score(0));
ok(await text('#hint .l') === '2 darts · 60 left' && (await page.locator('#mid b').allTextContents()).join(' · ') === 'T20', 'finish between the rings: ' + (await page.locator('#mid').textContent()));
ok(await page.locator('#board .aim').count() > 0 && await page.locator('#board #halo .halo').count() > 0, 'board lights and glows the aim');
await shot('04-finish-hint');
await page.evaluate(() => Dartboard.aim(['T20', 'T17', 'D20']));
ok(await page.locator('#board #halo .halo').count() === 3 && await page.locator('#board .aim').count() === 3, 'every finish segment lights up at once');
await shot('04b-all-finish-darts');
await page.evaluate(() => Dartboard.aim('T20'));
await tap('D20');
ok(await score(0) === '20', 'Josh on 20');
await page.click('#nextBtn');   // third dart counts as a miss
ok(await score(0) === '20', 'Next with 2 darts keeps 20');
await tap('T20'); await tap('T20'); await tap('T19');
ok(await score(1) === '102', 'Nicole on 102: ' + await score(1));
await page.click('#nextBtn');
await tap('T20');
ok((await text('#hint')).startsWith('Bust'), 'bust shown: ' + await text('#hint'));
ok(await score(0) === '20', 'bust keeps 20');
await shot('05-bust');
await page.click('#undoBtn');
await tap('20');
await page.waitForTimeout(900);
ok(await page.locator('#win').isVisible(), 'winner shows');
ok((await text('#winWho')).includes('Josh wins'), 'Josh wins');
await shot('06-win');
// undo from the winner card, then win again
await page.click('#winUndo');
ok(!(await page.locator('#win').isVisible()) && await score(0) === '20', 'undo from winner card');
await page.reload();
ok(await score(0) === '20' && await score(1) === '102', 'game survives closing the app');
await tap('20'); await page.waitForTimeout(900);
await page.click('#rematchBtn');
ok(await score(0) === '300' && await page.locator('#panel1.on').count() === 1, 'rematch: Nicole throws first');
// undo across turns
await tap('5'); await page.click('#nextBtn'); await page.click('#undoBtn');
ok(await score(1) === '295' && await page.locator('#panel1.on').count() === 1, 'undo goes back into the last turn');
// number pad
await page.click('#padBtn');
await page.click('#multSeg [data-m="2"]'); await page.click('#keys [data-k="16"]');
ok(await score(1) === '263', 'pad D16 = 32: ' + await score(1));
await shot('07-pad');
await page.click('#padBtn');   // keypad -> voice
ok(await page.locator('#voice').isVisible() && await page.locator('#micBtn').isVisible(), 'voice mode shows the mic');
const parsed = await page.evaluate(() => window.dartsParse('Treble twenty, 5 and double 8').map(d => d.l).join(' '));
ok(parsed === 'T20 5 D8', 'voice words become darts: ' + parsed);
await page.evaluate(() => window.dartsVoice('final', 'double ate|double eight'));   // what the phone hears
ok(await score(1) === '247', 'voice: double eight takes 16 off: ' + await score(1));
await shot('07b-voice');
await page.click('#padBtn');   // voice -> board
ok(await page.locator('#board').isVisible(), 'back to the board');
await shot('08-pad-pins-on-board');
// teams
await page.click('#homeBtn');   // one tap, no card
ok(await page.locator('#home').isVisible(), 'the home button goes home at once');
await page.click('#playBtn');
await setMode('teams');
await page.fill('#n00', 'Josh'); await page.fill('#n01', 'Nicole'); await page.fill('#n10', 'Sam'); await page.fill('#n11', 'Alex');
await shot('09-setup-teams');
await page.click('#startBtn');
ok((await page.locator('#panel0 .nm').textContent()).includes('Josh & Nicole'), 'team names');
await tap('T20'); await tap('Bull'); await tap('25'); await page.click('#nextBtn');
ok(await score(0) === '165', 'team 1 on 165: ' + await score(0));
ok((await text('#panel1 .sub')).includes('Sam throwing'), 'Sam up next');
await page.click('#nextBtn');
ok((await text('#panel0 .sub')).includes('Nicole throwing'), 'Nicole throws for team 1');
await tap('20');
await shot('10-teams');

// ---- more game types ----
async function newSetup(type, extra) {
  if (await page.locator('#game').isVisible()) { await page.click('#homeBtn'); }
  if (await page.locator('#home').isVisible()) await page.click('#playBtn');
  await setMode('1v1');
  await page.fill('#n00', 'Josh'); await page.fill('#n10', 'Nicole');
  await stepTo('stType', type);
  if (extra) await extra();
}
// double out
await newSetup('countdown', async () => { await stepTo('stFinish', 1); await stepTo('stStart', 300); });
await shot('12-setup-double-out');
await page.click('#startBtn');
await tap('T20'); await tap('T20'); await tap('T20'); await page.click('#nextBtn'); await page.click('#nextBtn');
await tap('T20');
ok(/^(D\d+|Bull)$/.test((await page.locator('#mid b').allTextContents()).pop()), 'double-out finish ends on a double: ' + (await page.locator('#mid').textContent()));
await tap('20'); await tap('20'); await page.click('#nextBtn'); await page.click('#nextBtn');
await tap('20');
ok((await text('#hint')).startsWith('Bust') && await score(0) === '20', 'double out: a single to 0 is a bust');
await page.click('#undoBtn'); await tap('D10'); await page.waitForTimeout(900);
ok((await text('#winWho')).includes('Josh wins'), 'double out: D10 wins');
await page.click('#newBtn');
// cricket
await page.fill('#n00', 'Josh'); await page.fill('#n10', 'Nicole');
await stepTo('stType', 'cricket');
await shot('13-setup-cricket');
await page.click('#startBtn');
ok((await text('#hint')).startsWith('3 darts · Close 20') && (await page.locator('#mid b').textContent()) === 'T20', 'cricket hint: ' + await text('#hint'));
await tap('T20'); await tap('T20'); await tap('T19');
ok(await score(0) === '60', 'cricket: extra 20s score 60: ' + await score(0));
await shot('14-cricket');
await page.click('#padBtn');   // board -> number pad, with the cricket marks row above it
await page.waitForTimeout(300);
{
  const bx = async sel => page.locator(sel).first().boundingBox();
  const mk = await bx('#marks'), sg = await bx('#multSeg'), ky = await bx('#keys'), bl = await bx('#pad .bulls'), wr = await bx('.boardwrap');
  ok(mk.y + mk.height <= sg.y + 1 && sg.y + sg.height <= ky.y + 1 && ky.y + ky.height <= bl.y + 1 && bl.y + bl.height <= wr.y + wr.height + 1,
     'cricket number pad: nothing overlaps ' + JSON.stringify([mk, sg, ky, bl, wr].map(b => Math.round(b.y) + '+' + Math.round(b.height))));
  ok((await text('#pad [data-k="50"]')) === 'BULLSEYE', 'pad says Bullseye');
}
await shot('14b-cricket-pad');
await page.click('#padBtn'); await page.click('#padBtn');   // pad -> voice -> board
await page.click('#nextBtn'); await page.click('#nextBtn');
await tap('T18'); await tap('T17'); await tap('T16'); await page.click('#nextBtn'); await page.click('#nextBtn');
await tap('T15'); await tap('Bull');
await shot('15-cricket-late');
await tap('25'); await page.waitForTimeout(900);
ok((await text('#winWho')).includes('Josh wins'), 'cricket: closing everything ahead wins');
await shot('16-cricket-win');
await page.click('#newBtn');
// practice drills
await page.click('#setupBack');
await page.click('#tabs [data-go="practice"]');
ok(await page.locator('#allDrills .drill').count() === 5, 'practice lists 5 drills');
ok(await page.locator('#allGames .drill').count() === 3, 'play lists 3 games above the drills');
await page.click('#allGames [data-game="cricket"]');
await page.waitForTimeout(400);
ok((await text('#dName')) === 'Cricket' && (await text('#dHow')).includes('15 to 20'), 'a game has its own page');
await shot('20a-game-page');
await page.click('#drillStart');
ok(await page.locator('#setup').isVisible() && (await page.getAttribute('#stType', 'data-value')) === 'cricket', 'start on a game page opens setup on that game');
await page.click('#setupBack');
ok(await page.locator('#practice').isVisible(), 'back from setup returns to play');
await shot('20-practice');
async function drill(k) {
  if (await page.locator('#game').isVisible()) { await page.click('#homeBtn'); }
  if (!(await page.locator('#practice').isVisible())) await page.click('#tabs [data-go="practice"]');
  await page.waitForTimeout(300);
  await page.click(`#allDrills [data-drill="${k}"]`);
  await page.click('#drillStart');
}
await page.click('#allDrills [data-drill="bobs27"]');
ok(await page.locator('#drill').isVisible() && (await text('#dName')) === "Bob's 27" && (await text('#dHow')).length > 40, 'a drill opens its own page first');
await page.waitForTimeout(700);
await shot('20b-drill-page');
await page.click('#drill [data-go="practice"]');
ok(await page.locator('#practice').isVisible(), 'back from the drill page');
await drill('clock');
await tap('1'); await tap('D2'); await tap('5');
ok(await score(0) === '3', 'around the clock drill: 1 and 2 hit, target now 3: ' + await score(0));
await shot('17-clock');
await drill('bobs27');
ok(await score(0) === '27' && await score(1) === 'D1', "Bob's 27 starts on 27 aiming at D1");
await tap('D1'); await page.click('#nextBtn');
ok(await score(0) === '29', "Bob's 27: one D1 adds 2: " + await score(0));
await page.click('#nextBtn');
ok(await score(0) === '25' && await score(1) === 'D3', "Bob's 27: no D2 takes 4 off: " + await score(0));
await shot('21-bobs27');
await drill('c121');
ok(await score(0) === '121', '121 checkout starts on 121');
await tap('T20'); await tap('T11'); await tap('D14');   // 60 + 33 + 28 works with any finish rule
ok(await score(0) === '122' && await score(1) === '122', '121 checked out, target goes up to 122: ' + await score(1));
await shot('22-checkout-121');
await drill('t20');
await tap('T20'); await tap('T20'); await tap('5');
ok(await score(0) === '2' && await score(1) === '27', 'treble 20: 2 hits, 27 darts left');
for (let i = 0; i < 10; i++) await page.click('#nextBtn');
await page.waitForTimeout(900);
ok(await page.locator('#win').isVisible() && (await text('#winWho')) === '2 of 30', 'treble 20 ends after 30 darts: ' + await text('#winWho'));
await shot('23-t20-end');
await page.click('#newBtn');
ok(await page.locator('#practice').isVisible() && (await text('#allDrills')).includes('Best 2'), 'best score saved: ' + await text('#allDrills [data-drill="t20"]'));
await page.click('#tabs [data-go="tips"]');
ok(await page.locator('#tipList p').count() >= 10, 'tips tab lists tips');
await shot('24-tips');
await page.click('#tabs [data-go="home"]');
await page.click('#playBtn');
// high score
await newSetup('high', async () => { await stepTo('stRounds', 5); });
await page.click('#startBtn');
for (let i = 0; i < 5; i++) { await tap('T20'); await page.click('#nextBtn'); await tap('20'); if (i === 2) await shot('18-high'); await page.click('#nextBtn'); }
await page.waitForTimeout(900);
ok((await text('#winWho')).includes('Josh wins') && (await text('#winHow')).includes('300 to 100'), 'high score: 300 to 100 after 5 rounds');
await shot('19-high-win');
await page.click('#winUndo');
ok(!(await page.locator('#win').isVisible()) && (await page.locator('#info').textContent()) === 'High score', 'high score: undo reopens the last turn');
// small phone
await page.setViewportSize({ width: 360, height: 740 });
await shot('11-small-phone');
ok(errors.length === 0, 'no page errors ' + errors.join(' | '));
await browser.close();
console.log(fails ? fails + ' check(s) failed' : 'all checks passed');
process.exit(fails ? 1 : 0);
