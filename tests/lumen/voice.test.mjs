// Tests for Lumen's voice search: reading what was said, and matching it to titles. Run: node --test "tests/lumen/*.test.mjs"
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { parseVoice, voiceScore } from './load.mjs';

const P = (text, want) => test(`parseVoice: ${text}`, () => {
  const got = parseVoice(text);
  for(const [k, v] of Object.entries(want)) assert.deepStrictEqual(got[k], v, `${k} for "${text}"`);
});

P('play Severance season 2 episode 3', { q:'severance', s:2, e:3, next:false, where:null });
P('Play severance season two episode three', { q:'severance', s:2, e:3 });
P('season two episode three of severance', { q:'severance', s:2, e:3 });
P('watch The Bear s3e5', { q:'the bear', s:3, e:5 });
P('the next episode', { q:'', next:true });
P('play the next episode', { q:'', next:true });
P('next episode of the bear', { q:'the bear', next:true });
P('continue watching', { q:'', next:true });
P('resume dune', { q:'dune', next:true });
P('keep watching severance on the upstairs tv', { q:'severance', next:true, where:'tv', tv:'upstairs' });
P('play Dune Part Two on my phone', { q:'dune part two', where:'phone' });
P('put on Oppenheimer on the TV', { q:'oppenheimer', where:'tv', tv:'' });
P('hey lumen play the matrix please', { q:'the matrix' });
P('can you play Up', { q:'up' });
P("play The Next Karate Kid", { q:'the next karate kid', next:false });
P('episode 4', { q:'', e:4, s:0 });
P('Play Blade Runner 2049', { q:'blade runner 2049' });

test('voiceScore: exact, close and wrong', () => {
  assert.equal(voiceScore('the bear', 'The Bear'), 1);
  assert.equal(voiceScore('dune part two', 'Dune: Part Two'), 1);
  assert.equal(voiceScore('dune part 2', 'Dune: Part Two'), 1);
  assert.ok(voiceScore('severence', 'Severance') >= 0.9, 'one letter off still matches');
  assert.ok(voiceScore('spider man across the spider verse', 'Spider-Man: Across the Spider-Verse') >= 0.95);
  assert.ok(voiceScore('mission impossible', 'Mission: Impossible - Dead Reckoning Part One') >= 0.5, 'the start of a longer title');
  assert.ok(voiceScore('the bear', 'Bear') >= 0.9);
  assert.ok(voiceScore('oppenheimer', 'The Matrix') < 0.5);
  assert.ok(voiceScore('up', 'Upgrade') < 0.5, 'a short word is not the start of another title');
  assert.ok(voiceScore('the bear', 'The Bear') > voiceScore('the bear', 'Paddington Bear Adventures'));
});
