// Pulls Lumen's pure helpers out of lumen/index.html (the app is one inline script with
// no exports) and runs them in a sandbox, so tests exercise the shipped code, not a copy.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const html = readFileSync(new URL('../../lumen/index.html', import.meta.url), 'utf8');

// Source of a top-level `const NAME = ...;` that sits on one line.
function constLine(name){
  const m = html.match(new RegExp('^const ' + name + ' = .*;$', 'm'));
  if(!m) throw new Error(`lumen/index.html: const ${name} not found`);
  return m[0];
}

// Source of `function NAME(...){ ... }`, matched by counting braces. Braces in Lumen's
// regexes and strings are balanced in the functions used here, so a plain count holds.
function fn(name){
  const start = html.search(new RegExp('^(async )?function ' + name + '\\(', 'm'));
  if(start < 0) throw new Error(`lumen/index.html: function ${name} not found`);
  let depth = 0;
  for(let i = html.indexOf('{', start); i < html.length; i++){
    if(html[i] === '{') depth++;
    else if(html[i] === '}' && --depth === 0) return html.slice(start, i + 1);
  }
  throw new Error(`lumen/index.html: function ${name} has unbalanced braces`);
}

const src = [constLine('VIDEO'), constLine('CUT'), fn('parseName'), constLine('epOf'), constLine('qualOf'),
  fn('epList'), fn('titles'),
  'globalThis.lumen = { VIDEO, parseName, epOf, qualOf, epList, titles, setLib: l => { lib = l; } };'].join('\n');

const ctx = { lib:{ items:{} } };
vm.createContext(ctx);
vm.runInContext('var lib = globalThis.lib;\n' + src, ctx, { filename:'lumen/index.html (extracted)' });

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
