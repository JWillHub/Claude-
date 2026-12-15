// Tests for Continue Watching: finishing an episode moves the show on to the next one.
// Run: node --test "tests/lumen/*.test.mjs"
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { finishEp } from './load.mjs';

const ep = n => ({ key:'T1|Show.S01E0' + n + '.mkv', tid:'T1', link:'L' + n, label:'S1 E' + n });
const seq = [1, 2, 3, 4].map(ep);
const show = { id:'tv9', title:'Show', poster:'/p.jpg' };

test('finishing an episode marks it watched and puts the next one in Continue Watching', () => {
  const { prog, done } = finishEp({ [ep(2).key]:{ t:2500, d:2700, at:1, tid:'T1' } }, {}, ep(2).key, seq, 2700, show);
  assert.ok(done[ep(2).key]);
  assert.equal(prog[ep(2).key], undefined);
  const n = prog[ep(3).key];
  assert.ok(n, 'next episode is in progress');
  assert.equal(n.t, 0); assert.equal(n.d, 2700); assert.equal(n.label, 'S1 E3'); assert.equal(n.tid, 'T1');
  assert.equal(n.title, 'Show'); assert.equal(n.next, true); assert.ok(n.at > 1);
});

test('older half-watched episodes of the show are dropped, so they cannot take its place', () => {
  const { prog } = finishEp({ [ep(1).key]:{ t:600, d:2700, at:5, tid:'T1' } }, {}, ep(3).key, seq, 2700, show);
  assert.equal(prog[ep(1).key], undefined);
  assert.ok(prog[ep(4).key]);
});

test('a next episode already started keeps its spot and becomes the newest', () => {
  const { prog } = finishEp({ [ep(3).key]:{ t:900, d:2700, at:5, tid:'T1' } }, {}, ep(2).key, seq, 2700, show);
  assert.equal(prog[ep(3).key].t, 900);
  assert.ok(prog[ep(3).key].at > 5);
});

test('the last episode, or a film, just counts as watched', () => {
  let r = finishEp({}, {}, ep(4).key, seq, 2700, show);
  assert.deepEqual(r.prog, {}); assert.ok(r.done[ep(4).key]);
  r = finishEp({ 'M|film.mkv':{ t:7000, d:7200, at:1, tid:'M' } }, {}, 'M|film.mkv', null, 7200, show);
  assert.deepEqual(r.prog, {}); assert.ok(r.done['M|film.mkv']);
});
