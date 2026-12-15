// Tests for Lumen's library logic: reading titles out of torrent names, spotting episodes,
// and folding torrents into one library entry per title. Run: node --test "tests/lumen/*.test.mjs"
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { VIDEO, parseName, epOf, qualOf, epList, titles } from './load.mjs';

const film = (title, year) => ({ title, year, tv:false });
const show = (title, year = null) => ({ title, year, tv:true });

// Each case: torrent or file name -> what parseName should return.
const NAMES = [
  ['The.Matrix.1999.1080p.BluRay.x264-GROUP.mkv', film('The Matrix', '1999')],
  ['Pulp_Fiction_1994_720p.mp4', film('Pulp Fiction', '1994')],
  ['Up.2009.mkv', film('Up', '2009')],
  ['Seven.mkv', film('Seven', null)],
  ['Alien.Romulus.2024.4K.HDR.mkv', film('Alien Romulus', '2024')],
  ['Mission.Impossible.Dead.Reckoning.Part.One.2023.IMAX.mkv', film('Mission Impossible Dead Reckoning Part One', '2023')],
  ['Spider-Man: Across the Spider-Verse (2023) 1080p', film('Spider-Man: Across the Spider-Verse', '2023')],
  // release-group tags and site prefixes come off the front
  ['[YTS.MX] Dune Part Two (2024) [2160p] [4K] [WEB]', film('Dune Part Two', '2024')],
  ['www.Torrenting.com - Oppenheimer.2023.2160p.mp4', film('Oppenheimer', '2023')],
  // a number in the title is not the year; the last year before the junk is
  ['Blade.Runner.2049.2017.1080p.mkv', film('Blade Runner 2049', '2017')],
  ['2001.A.Space.Odyssey.1968.1080p.mkv', film('2001 A Space Odyssey', '1968')],
  ['1917.2019.1080p.mkv', film('1917', '2019')],
  // words that are also release tags are fine when they don't come first
  ['Web.of.Lies.2020.mkv', film('Web of Lies', '2020')],
  ['Proper.Planning.2020.mkv', film('Proper Planning', '2020')],
  // shows
  ['Breaking.Bad.S01E01.720p.HDTV.x264.mkv', show('Breaking Bad')],
  ['Better.Call.Saul.S06E13.1080p.WEB.H264.mkv', show('Better Call Saul')],
  ['Breaking Bad Season 1 Complete 1080p', show('Breaking Bad')],
  ['Sherlock S02 1080p', show('Sherlock')],
  ['The.Office.US.3x05.HDTV.avi', show('The Office US')],
  ['Show.Name.s1e2.mkv', show('Show Name')],
  ['Wednesday.S01E01.MULTi.1080p.mkv', show('Wednesday')],
  ['Doctor.Who.2005.S01E01.mkv', show('Doctor Who', '2005')],
  ['Planet Earth III (2023) Season 1 S01 1080p', show('Planet Earth III', '2023')],
];

for(const [name, want] of NAMES) test(`parseName: ${name}`, () => assert.deepEqual(parseName(name), want));

test('parseName never returns an empty title', () => {
  for(const n of ['1080p.mkv', '', null, undefined, '[GROUP]', 'x264']) assert.ok(parseName(n).title !== undefined);
  assert.equal(parseName('1080p.mkv').title, '1080p');
});

// Regressions: names Lumen used to read wrongly.
const FIXED = [
  // a release-tag word inside the title used to cut it short and lose the year
  ['Friends.The.Complete.Series.1080p', show('Friends')],
  ['The.Web.2010.1080p.mkv', film('The Web', '2010')],
  ['The.Complete.Works.2019.mkv', film('The Complete Works', '2019')],
  // a release-tag word as the title's first word used to stop the cut altogether
  ['Multi.Show.S01E01.mkv', show('Multi Show')],
  ['Extended.Family.S01E01.mkv', show('Extended Family')],
  // multi-episode files used to be read as films
  ['Show.S01E01E02.mkv', show('Show')],
  ['Show.S01E01-E02.mkv', show('Show')],
  // tag words still end a title when there's no year
  ['Movie.EXTENDED.1080p.mkv', film('Movie', null)],
  ['Movie.WEB.H264.mkv', film('Movie', null)],
  ['Movie.2019.PROPER.1080p.mkv', film('Movie', '2019')],
];
for(const [name, want] of FIXED) test(`parseName (fixed): ${name}`, () => assert.deepEqual(parseName(name), want));

test('epOf reads SxxEyy, sXeY, SxxEyy with a space and NxNN', () => {
  assert.deepEqual(epOf('Breaking.Bad.S01E01.mkv'), { s:1, e:1 });
  assert.deepEqual(epOf('Show.s1e2.mkv'), { s:1, e:2 });
  assert.deepEqual(epOf('Show.S01 E02.mkv'), { s:1, e:2 });
  assert.deepEqual(epOf('Show.S10E120.mkv'), { s:10, e:120 });
  assert.deepEqual(epOf('The.Office.US.3x05.avi'), { s:3, e:5 });
  assert.deepEqual(epOf('Show/Season 2/Show.S02E07.1080p.mkv'), { s:2, e:7 });
});

test('epOf ignores films, resolutions and season packs', () => {
  for(const n of ['The.Matrix.1999.1080p.mkv', 'Movie.1920x1080.mkv', 'Movie.720x480.mkv', 'Sherlock S02 1080p', 'Season 1', ''])
    assert.equal(epOf(n), null, n);
});

test('qualOf picks the resolution and calls 4K 2160p', () => {
  assert.equal(qualOf('Movie.2160p.mkv'), '2160p');
  assert.equal(qualOf('Movie.4K.HDR.mkv'), '2160p');
  assert.equal(qualOf('Movie.1080P.mkv'), '1080p');
  assert.equal(qualOf('Movie.720p.mkv'), '720p');
  assert.equal(qualOf('Movie.480p.mkv'), '480p');
  assert.equal(qualOf('Movie.mkv'), '');
});

test('VIDEO matches playable files only', () => {
  for(const n of ['a.mkv', 'a.MP4', 'a.m4v', 'a.avi', 'a.mov', 'a.webm', 'a.ts', 'a.wmv']) assert.ok(VIDEO.test(n), n);
  for(const n of ['a.srt', 'a.nfo', 'a.jpg', 'a.mkv.part', 'mkv']) assert.ok(!VIDEO.test(n), n);
});

test('epList keeps the largest copy of each episode, in season and episode order', () => {
  const list = epList([
    { path:'S.S01E02.720p.mkv', bytes:1 },
    { path:'S.S01E02.1080p.mkv', bytes:5 },
    { path:'S.S02E01.mkv', bytes:1 },
    { path:'S.S01E01.mkv', bytes:3 },
  ]);
  assert.deepEqual(list.map(x => [x.ep.s, x.ep.e, x.path]),
    [[1, 1, 'S.S01E01.mkv'], [1, 2, 'S.S01E02.1080p.mkv'], [2, 1, 'S.S02E01.mkv']]);
});

test('epList puts files with no episode number in season 0 (Extras), each its own entry', () => {
  const list = epList([{ path:'S.S01E01.mkv', bytes:9 }, { path:'Bonus.A.mkv', bytes:2 }, { path:'Bonus.B.mkv', bytes:1 }]);
  assert.deepEqual(list.filter(x => x.ep.s === 0).map(x => x.path), ['Bonus.A.mkv', 'Bonus.B.mkv']);
  assert.equal(new Set(list.map(x => x.ep.s + ':' + x.ep.e)).size, list.length);
  assert.equal(list[0].ep.s, 0);
});

const BB = { id:'tv1396', tid:1396, tv:true, title:'Breaking Bad', year:'2008', poster:'/bb.jpg' };
const MATRIX = { id:603, title:'The Matrix', year:'1999', poster:'/m.jpg' };

test('titles: torrents matched to the same TMDB title become one entry', () => {
  const out = titles({
    s1:{ name:'Breaking.Bad.S01.1080p', added:'2026-02-01T00:00:00Z', m:BB },
    s2:{ name:'Breaking.Bad.S02.1080p', added:'2026-02-05T00:00:00Z', m:BB },
    m1:{ name:'The.Matrix.1999.1080p.mkv', added:'2026-01-01T00:00:00Z', m:MATRIX },
    m2:{ name:'The.Matrix.1999.2160p.mkv', added:'2026-03-01T00:00:00Z', m:MATRIX },
  });
  assert.equal(out.length, 2);
  const bb = out.find(t => t.id === 'tv1396'), mx = out.find(t => t.id === 603);
  assert.deepEqual(bb.tors, ['s1', 's2']);
  assert.deepEqual(mx.tors, ['m1', 'm2']);
  // a title counts as added when its newest torrent was
  assert.equal(bb.added, '2026-02-05T00:00:00Z');
  assert.equal(mx.added, '2026-03-01T00:00:00Z');
  assert.equal(bb.tv, true);
  assert.equal(bb.poster, '/bb.jpg');
});

test('titles: an unmatched torrent still shows, named from its torrent name', () => {
  const out = titles({ x:{ name:'Some.Indie.Film.2021.1080p.mkv', added:'2026-01-01T00:00:00Z', m:null } });
  assert.deepEqual(out, [{ id:'rd:x', title:'Some Indie Film', year:'2021', tv:false, poster:null, raw:true, tors:['x'], added:'2026-01-01T00:00:00Z' }]);
});

test('titles: a torrent with no added date does not break the entry', () => {
  const out = titles({ a:{ name:'x', m:MATRIX }, b:{ name:'y', added:'2026-01-01T00:00:00Z', m:MATRIX } });
  assert.equal(out.length, 1);
  assert.equal(out[0].added, '2026-01-01T00:00:00Z');
});

test('titles: an empty library gives no titles', () => assert.deepEqual(titles({}), []));

test('titles: unmatched copies of one title group together, different titles do not', () => {
  const out = titles({
    a:{ name:'The.Matrix.1999.1080p.mkv', added:'2026-01-01', m:null },
    b:{ name:'The.Matrix.1999.2160p.mkv', added:'2026-03-01', m:null },
    c:{ name:'The.Matrix.Reloaded.2003.mkv', m:null },
    d:{ name:'Show.S01.1080p', m:null },
    e:{ name:'Show.S02.1080p', m:null },
  });
  assert.equal(out.length, 3);
  assert.deepEqual(out.find(t => t.title === 'The Matrix'), { id:'rd:a', title:'The Matrix', year:'1999', tv:false, poster:null, raw:true, tors:['a', 'b'], added:'2026-03-01' });
  assert.deepEqual(out.find(t => t.title === 'Show').tors, ['d', 'e']);
});

test('titles: an unmatched torrent never joins a matched title', () => {
  const out = titles({ a:{ name:'The.Matrix.1999.mkv', m:MATRIX }, b:{ name:'The.Matrix.1999.mkv', m:null } });
  assert.equal(out.length, 2);
});
