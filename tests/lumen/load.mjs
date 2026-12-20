// Pulls Lumen's pure helpers out of lumen/index.html (the app is one inline script with
// no exports) and runs them in a sandbox, so tests exercise the shipped code, not a copy.
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import vm from 'node:vm';

// Lumen's code is either inline in lumen/index.html or split into lumen/js/*.js; helpers
// are found by name, so search both.
const root = new URL('../../lumen/', import.meta.url), jsDir = new URL('js/', root);
const html = [readFileSync(new URL('index.html', root), 'utf8'),
  ...(existsSync(jsDir) ? readdirSync(jsDir).filter(f => f.endsWith('.js')).sort().map(f => readFileSync(new URL(f, jsDir), 'utf8')) : [])].join('\n');

// Source of a top-level `const NAME = ...;` that sits on one line.
function constLine(name){
  const m = html.match(new RegExp('^const ' + name + ' = .*;$', 'm'));
  if(!m) throw new Error(`const ${name} not found in lumen/index.html or lumen/js/`);
  return m[0];
}

// Source of `function NAME(...){ ... }`, matched by counting braces. Braces in Lumen's
// regexes and strings are balanced in the functions used here, so a plain count holds.
function fn(name){
  const start = html.search(new RegExp('^(async )?function ' + name + '\\(', 'm'));
  if(start < 0) throw new Error(`function ${name} not found in lumen/index.html or lumen/js/`);
  let depth = 0;
  for(let i = html.indexOf('{', start); i < html.length; i++){
    if(html[i] === '{') depth++;
    else if(html[i] === '}' && --depth === 0) return html.slice(start, i + 1);
  }
  throw new Error(`function ${name} has unbalanced braces`);
}

// Source of a top-level `const NAME = ...` that runs over several lines, up to the first line ending in `};`.
function constBlock(name){
  const m = html.match(new RegExp('^const ' + name + ' = [\\s\\S]*?\\};$', 'm'));
  if(!m) throw new Error(`const ${name} not found in lumen/index.html or lumen/js/`);
  return m[0];
}

const src = [constLine('VIDEO'), constLine('CUT'), constLine('SOFT'), fn('parseName'), constLine('epOf'), constLine('qualOf'),
  fn('epList'), fn('titles'), fn('finishEp'),
  'const normMem = new Map();', constBlock('norm'), constBlock('NUMW'), constLine('numOf'), fn('parseVoice'), fn('voiceScore'),
  'globalThis.lumen = { VIDEO, parseName, epOf, qualOf, epList, titles, finishEp, parseVoice, voiceScore, setLib: l => { lib = l; }, setProg: (p, d) => { prog = p; done = d; }, getProg: () => ({ prog, done }) };'].join('\n');

const ctx = { lib:{ items:{} } };
vm.createContext(ctx);
vm.runInContext('var lib = globalThis.lib, prog = {}, done = {};\n' + src, ctx, { filename:'lumen (extracted helpers)' });

// Values from the sandbox carry its own Object/Array prototypes; round-trip them so
// assert.deepStrictEqual compares plain data.
const plain = f => (...a) => { const r = f(...a); return r == null ? r : JSON.parse(JSON.stringify(r)); };
const L = ctx.lumen;
export const VIDEO = L.VIDEO;
export const parseName = plain(L.parseName);
export const epOf = plain(L.epOf);
export const qualOf = L.qualOf;
export const epList = eps => plain(L.epList)(JSON.parse(JSON.stringify(eps)));
// titles() reads the global library; tests hand it one.
export const titles = items => { L.setLib(JSON.parse(JSON.stringify({ synced:0, items }))); return plain(L.titles)(); };
// finishEp() works on the global watch progress; tests hand it one and get back what it left.
export const finishEp = (prog, done, ...args) => { L.setProg(JSON.parse(JSON.stringify(prog)), JSON.parse(JSON.stringify(done))); L.finishEp(...JSON.parse(JSON.stringify(args))); return JSON.parse(JSON.stringify(L.getProg())); };
// Voice search: what was said, worked out, and how well a title matches it.
export const parseVoice = plain(L.parseVoice);
export const voiceScore = L.voiceScore;
