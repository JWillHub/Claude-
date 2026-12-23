// Downloads the streaming apps' icons from their Google Play pages into www/img/apps/, so Beam's buttons can show
// real logos for both TVs without needing the apps on the phone. Runs during the build; never fails the build.
import fs from 'node:fs';
const OUT = 'www/img/apps';
const APPS = {
  netflix: 'com.netflix.mediaclient', youtube: 'com.google.android.youtube', primevideo: 'com.amazon.avod.thirdpartyclient',
  disneyplus: 'com.disney.disneyplus', hulu: 'com.hulu.plus', max: 'com.wbd.stream', peacock: 'com.peacocktv.peacockandroid',
  paramountplus: 'com.cbs.app', plex: 'com.plexapp.android', tubi: 'com.tubitv', youtubetv: 'com.google.android.apps.youtube.unplugged',
  appletv: 'com.apple.atve.android.appletv', pluto: 'tv.pluto.android', espn: 'com.espn.score_center', spotify: 'com.spotify.music',
  crunchyroll: 'com.crunchyroll.crunchyroid', starz: 'com.bydeluxe.d3.android.program.starz', fubotv: 'com.fubo.mobile',
  sling: 'com.sling', twitch: 'tv.twitch.android.app', amc: 'com.amcplus.amcfullepisodes',
};
const UA = { 'User-Agent': 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36', 'Accept-Language': 'en-US,en;q=0.9' };
fs.mkdirSync(OUT, { recursive: true });
const got = [];
for (const [key, pkg] of Object.entries(APPS)) {
  try {
    const html = await (await fetch(`https://play.google.com/store/apps/details?id=${pkg}&hl=en_US&gl=US`, { headers: UA })).text();
    const m = /<meta\s+property="og:image"\s+content="([^"]+)"/i.exec(html) || /<img[^>]+src="(https:\/\/play-lh\.googleusercontent\.com\/[^"]+)"[^>]+itemprop="image"/i.exec(html);
    if (!m) { console.log('no icon on page:', key); continue; }
    const url = m[1].replace(/&amp;/g, '&').replace(/=[a-z]\d.*$/i, '') + '=s192';
    const r = await fetch(url, { headers: Object.assign({ Accept: 'image/png' }, UA) });
    const buf = Buffer.from(await r.arrayBuffer());
    if (!r.ok || buf.length < 500) { console.log('icon download failed:', key, r.status); continue; }
    fs.writeFileSync(`${OUT}/${key}.png`, buf);
    got.push(key); console.log('logo', key, buf.length, 'bytes');
  } catch (e) { console.log('failed:', key, e.message); }
}
fs.writeFileSync(`${OUT}/logos.json`, JSON.stringify({ apps: got }));
console.log(`${got.length} of ${Object.keys(APPS).length} logos`);
