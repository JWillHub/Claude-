'use strict';
// Car mode: a voice-first driving screen. The phone parts (listening, talking, maps, music, calls, texts,
// the car's Bluetooth and Claude) are in the app's native "Car" plugin. In a plain browser only the screen works.

const C = window.Capacitor;
const NATIVE = !!(C && C.isNativePlatform && C.isNativePlatform());
const Car = NATIVE ? C.Plugins.Car : null;
const $ = id => document.getElementById(id);

// ---------- settings (kept on the phone) ----------
const KEY = 'carmode.settings.v1';
const S = Object.assign({ home: '', work: '', school: '', readAloud: true, musicApp: '', comeBack: true, setupSeen: false,
  accent: '#7BE07B', card: '#18191B', bg: '#0A0A0B', clockColor: 'white', clockSize: 1, sideways: 'flip' },
  JSON.parse(localStorage.getItem(KEY) || '{}'));
const save = () => localStorage.setItem(KEY, JSON.stringify(S));

// ---------- small helpers ----------
let toastT;
function toast(msg, ms = 3200) {
  const t = $('toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(toastT); toastT = setTimeout(() => { t.hidden = true; }, ms);
}
const cap = s => s ? s.charAt(0).toUpperCase() + s.slice(1) : s;
const firstName = s => (s || '').split(/\s+/)[0];
const sleep = ms => new Promise(r => setTimeout(r, ms));

// ---------- the talk button's look ----------
const talk = $('talk'), say = $('say');
function setTalk(state, text) {
  talk.classList.remove('listening', 'thinking', 'speaking');
  if (state && state !== 'idle') talk.classList.add(state);
  if (text !== undefined) say.textContent = text;
}

// ---------- talking and listening ----------
// each conversation gets a number; tapping the button again ends the one in progress
let turn = 0, busy = false;

async function speak(text) {
  setTalk('speaking', text);
  if (Car) { try { await Car.speak({ text }); } catch (e) {} return; }
  if ('speechSynthesis' in window) {
    await new Promise(res => { const u = new SpeechSynthesisUtterance(text); u.onend = u.onerror = res; speechSynthesis.cancel(); speechSynthesis.speak(u); });
  } else await sleep(1200);
}

async function listen() {
  setTalk('listening', 'Listening…');
  if (Car) {
    let r;
    try { r = await Car.listen(); }
    catch (e) {
      const why = (e && (e.message || e.code)) || '';
      if (/mic/.test(why)) {
        const p = await Car.request({ what: 'mic' }).catch(() => ({}));
        if (p.granted) return listen();
        await speak('I need the microphone. Allow it in settings.');
        openSheet();
      } else if (/nospeech/.test(why)) {
        await speak("This phone's speech recognition isn't available. Check that the Google app is installed and on.");
      }
      return '';
    }
    if (r.error) {
      if (r.error === 'network') await speak("I can't hear you right now. Speech needs a signal.");
      else if (r.error === 'mic') { await speak('I need the microphone. Allow it in settings.'); openSheet(); }
      return '';
    }
    return (r.text || '').trim();
  }
  // browser preview
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) { await sleep(600); return ''; }
  return new Promise(res => {
    const rec = new SR(); rec.lang = 'en-US'; rec.interimResults = true;
    let out = '';
    rec.onresult = ev => { out = Array.from(ev.results).map(x => x[0].transcript).join(' '); say.textContent = out; };
    rec.onend = () => res(out.trim()); rec.onerror = () => res('');
    rec.start();
  });
}

async function ask(question) {
  const my = turn;
  await speak(question);
  if (my !== turn) return null;
  const a = await listen();
  if (my !== turn) return null;
  return a;
}

const YES = /^(yes|yeah|yep|yup|sure|ok|okay|do it|go ahead|correct|right|please|call|call (him|her|them)|send|send it|reply|yes please|affirmative|uh huh)\b/;
const NO = /^(no|nope|nah|don't|do not|cancel|stop|never ?mind|forget it|skip|not now|wrong)\b/;

if (Car) {
  Car.addListener('partial', d => { if (talk.classList.contains('listening') && d.text) say.textContent = d.text; });
}

// ---------- understanding what was said ----------
function norm(raw) {
  let t = (raw || '').toLowerCase().replace(/[.,!?;:"]/g, ' ').replace(/’/g, "'").replace(/\s+/g, ' ').trim();
  t = t.replace(/^(hey|ok|okay) (car|claude)\b ?/, '');
  for (let i = 0; i < 3; i++) {
    t = t.replace(/^(please|can you|could you|would you|will you|i want to|i'd like to|i wanna|let's|lets|go ahead and|hey)\b ?/, '');
  }
  return t.replace(/ please$/, '').trim();
}

const PLACE_WORDS = {
  home: /^(home|my house|the house|house|back home)$/,
  work: /^(work|the office|office|my office|my job|job)$/,
  school: /^(school|the school|school pickup|pickup|pick up|the kids|pick up the kids|go get the kids|daycare)$/,
};
function placeOf(dest) {
  for (const k in PLACE_WORDS) if (PLACE_WORDS[k].test(dest)) return k;
  return null;
}
const PLACE_NAME = { home: 'home', work: 'work', school: 'school' };

async function handle(raw) {
  const my = turn;
  const t = norm(raw);
  let m;
  if (!t) return;

  if (/^(cancel|never ?mind|stop|nothing|forget it|no)$/.test(t)) { await speak('Okay.'); return; }
  if (/^(help|what can (you|i) (do|say))/.test(t)) {
    await speak('You can say: navigate home, play music, next song, call and a name, read my texts, reply, or open Claude.');
    return;
  }
  if (/\bclaude\b|live mode/.test(t)) { await openClaude(true); return; }
  if (/what time|time is it/.test(t)) {
    await speak('It\'s ' + new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }) + '.');
    return;
  }

  // texts
  if (/\b(read|check|any|hear|play|what are)\b.*\b(texts?|messages?)\b|^read (it|them|that|those)$|^(new )?(texts|messages)$/.test(t)) { await readTexts(); return; }
  if ((m = t.match(/^(reply|respond|answer|text back|write back)\b ?(.*)$/))) { await replyFlow(m[2]); return; }
  if ((m = t.match(/^(text|message|send (?:a )?(?:text|message) to|tell) (.+)$/))) { await textFlow(m[2]); return; }

  // calls
  if ((m = t.match(/^(call|phone|dial|ring) (.+)$/))) { await callFlow(m[2]); return; }

  // music (before maps, so "go back" means the last song)
  if (/^(pause|stop)( the)?( music| song| it| playing)?$/.test(t)) { await music('pause', 'Paused.'); return; }
  if (/^(next|skip)( song| track| it| this| this song)?$/.test(t)) { await music('next', 'Next song.'); return; }
  if (/^(previous|last|go back|back)( song| track)?$/.test(t)) { await music('previous', 'Last song.'); return; }
  if (/^(resume|play|unpause|start)( the| some| my)?( music| songs?| something| it)?$/.test(t) || /^(turn on|put on) (the |some )?music$/.test(t)) {
    await music('play', 'Playing.'); return;
  }
  if ((m = t.match(/^(?:play|put on) (.+?)(?: on (spotify|youtube music|youtube|pandora|amazon music|apple music))?$/))) {
    await playSearch(m[1], m[2]); return;
  }

  // maps
  if ((m = t.match(/^(?:navigate|navigation|directions|drive|take me|get me|go|head|bring me|route|start navigation|give me directions)\b(?: me)?(?: (?:to|towards|for))?(?: the)? ?(.*)$/))) {
    await navFlow(m[1]); return;
  }
  if ((m = t.match(/^(?:how do i get|how far is it|how long to get) to (.+)$/))) { await navFlow(m[1]); return; }
  if (placeOf(t)) { await navFlow(t); return; }

  if (my !== turn) return;
  await speak("Sorry, I didn't get that. Try navigate home, play music, or read my texts.");
}

// ---------- maps ----------
async function navFlow(destRaw) {
  const dest = (destRaw || '').replace(/^(to|the) /, '').trim();
  if (!dest) {
    const a = await ask('Where to?');
    if (!a) { await speak('Okay.'); return; }
    return navFlow(norm(a));
  }
  const place = placeOf(dest);
  if (place) return goPlace(place, true);
  await speak('Starting directions to ' + dest + '.');
  await navigate(dest);
}

async function goPlace(place, spoken) {
  const addr = S[place];
  if (!addr) {
    if (spoken) await speak('Your ' + PLACE_NAME[place] + ' address isn\'t set yet. Add it in settings.');
    else toast('Add your ' + PLACE_NAME[place] + ' address first');
    openSheet('addr' + cap(place));
    return;
  }
  if (spoken) await speak(place === 'school' ? 'Starting directions to school.' : 'Starting directions to ' + place + '.');
  await navigate(addr);
}

async function navigate(q) {
  if (!Car) { toast('Opens Google Maps in the phone app'); return; }
  try { await Car.navigate({ query: q }); }
  catch (e) { await speak("I couldn't open Google Maps."); }
}

// ---------- music ----------
async function music(action, words) {
  if (Car) Car.media({ action }).catch(() => {});
  if (words && action === 'play') await sleep(150);
  setTalk('idle', words || 'Tap to talk');
}

async function playSearch(what, appWord) {
  const apps = { spotify: 'com.spotify.music', 'youtube music': 'com.google.android.apps.youtube.music', youtube: 'com.google.android.youtube',
    pandora: 'com.pandora.android', 'amazon music': 'com.amazon.mp3', 'apple music': 'com.apple.android.music' };
  const app = appWord ? apps[appWord] : S.musicApp;
  await speak('Playing ' + what + '.');
  if (!Car) return;
  try {
    await Car.playSearch({ query: what, app: app || '' });
    if (S.comeBack) Car.bringBack({ delay: 3500 }).catch(() => {});
  } catch (e) { await speak("I couldn't find a music app to play that."); }
}

// ---------- calls ----------
let contactsCache = null, contactsAt = 0;
async function getContacts() {
  if (!Car) return [];
  if (contactsCache && Date.now() - contactsAt < 5 * 60 * 1000) return contactsCache;
  try { const r = await Car.contacts(); contactsCache = r.contacts || []; contactsAt = Date.now(); return contactsCache; }
  catch (e) {
    const p = await Car.request({ what: 'contacts' }).catch(() => ({}));
    if (!p.granted) return null;
    const r = await Car.contacts().catch(() => ({ contacts: [] }));
    contactsCache = r.contacts || []; contactsAt = Date.now(); return contactsCache;
  }
}

function lev(a, b) {
  const d = Array.from({ length: a.length + 1 }, (_, i) => [i]);
  for (let j = 1; j <= b.length; j++) d[0][j] = j;
  for (let i = 1; i <= a.length; i++) for (let j = 1; j <= b.length; j++)
    d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
  return d[a.length][b.length];
}
function nameScore(said, name) {
  const s = said.toLowerCase().trim(), n = (name || '').toLowerCase().replace(/[^a-z0-9' ]/g, ' ').replace(/\s+/g, ' ').trim();
  if (!s || !n) return 0;
  if (s === n) return 100;
  const words = n.split(' ');
  if (words[0] === s) return 92;
  if (words.includes(s)) return 85;
  if (n.startsWith(s)) return 80;
  if (s.split(' ').every(w => words.some(x => x === w))) return 78;
  const best = Math.min(lev(s, n), ...words.map(w => lev(s, w)));
  const len = Math.max(s.length, 3);
  const r = 1 - best / len;
  return r > 0.6 ? Math.round(r * 70) : 0;
}

// people from contacts that match what was said, best first, each with their numbers
function findPeople(said, list) {
  const byName = new Map();
  for (const c of list) {
    if (!c.name || !c.number) continue;
    if (!byName.has(c.name)) byName.set(c.name, { name: c.name, nums: [], starred: false });
    const p = byName.get(c.name);
    if (!p.nums.some(x => x.number.replace(/\D/g, '') === c.number.replace(/\D/g, ''))) p.nums.push(c);
    if (c.starred) p.starred = true;
  }
  return [...byName.values()].map(p => ({ ...p, score: nameScore(said, p.name) + (p.starred ? 3 : 0) }))
    .filter(p => p.score >= 45).sort((a, b) => b.score - a.score);
}

function pickNumber(p, want) {
  if (want) { const w = p.nums.find(n => n.type === want); if (w) return w; }
  return p.nums.find(n => n.primary) || p.nums.find(n => n.type === 'mobile') || p.nums[0];
}

async function callFlow(rest) {
  let said = rest.trim(), want = null;
  const tm = said.match(/^(.+?) (?:on )?(?:(?:his|her|their) )?(mobile|cell|cell phone|home|work|office)(?: phone| number)?$/);
  if (tm) { said = tm[1]; want = { mobile: 'mobile', cell: 'mobile', 'cell phone': 'mobile', home: 'home', work: 'work', office: 'work' }[tm[2]]; }

  const digits = said.replace(/\D/g, '');
  if (digits.length >= 3 && /^[\d\s\-()+]+$/.test(said)) {
    const a = await ask('Call ' + digits.split('').join(' ') + '?');
    if (a !== null && YES.test(norm(a))) return placeCall(digits, 'that number');
    await speak('Okay, not calling.'); return;
  }

  const list = await getContacts();
  if (list === null) { await speak('I need to see your contacts to call by name. Allow it in settings.'); openSheet(); return; }
  let people = findPeople(said, list);
  if (!people.length) { await speak("I couldn't find " + said + ' in your contacts.'); return; }

  let p = people[0];
  if (people[1] && people[1].score >= p.score - 4) {
    const a = await ask('Did you mean ' + p.name + ', or ' + people[1].name + '?');
    if (a === null) return;
    const an = norm(a);
    if (NO.test(an)) { await speak('Okay.'); return; }
    const two = findPeople(an.replace(/^(the )?(first|second)( one)?$/, ''), [people[0], people[1]].flatMap(x => x.nums.map(n => ({ ...n, name: x.name }))));
    if (/second|last|other|2nd/.test(an)) p = people[1];
    else if (two.length) p = people.find(x => x.name === two[0].name) || p;
  }
  const num = pickNumber(p, want);
  const label = p.nums.length > 1 ? ', ' + num.type : '';
  const a = await ask('Call ' + p.name + label + '?');
  if (a === null) return;
  if (!YES.test(norm(a))) { await speak('Okay, not calling.'); return; }
  await placeCall(num.number, p.name);
}

async function placeCall(number, who) {
  await speak('Calling ' + who + '.');
  try {
    let r = await Car.call({ number });
    if (!r.dialed) {
      const p = await Car.request({ what: 'phone' }).catch(() => ({}));
      if (p.granted) await Car.call({ number });
      else toast('Tap Call in the dialer. Allow "Phone calls" in settings to skip this.', 6000);
    }
  } catch (e) { await speak("I couldn't start the call."); }
}

// ---------- texts ----------
let texts = [];
async function refreshTexts() {
  if (!Car) return;
  try { const r = await Car.texts(); texts = r.texts || []; } catch (e) { texts = []; }
  drawTexts();
}
function drawTexts() {
  const card = $('textsCard'), line = $('textsLine');
  const n = texts.length;
  card.classList.toggle('has', n > 0);
  if (!n) line.textContent = 'No new texts.';
  else if (n === 1) line.textContent = '1 new text from ' + texts[0].sender + '. Tap or say "read it".';
  else line.textContent = n + ' new texts. Say "read them" to hear.';
}

async function readTexts() {
  const my = turn;
  if (!Car) { await speak('Texts work in the phone app.'); return; }
  const r = await Car.texts().catch(() => ({ texts: [], access: false }));
  if (!r.access && !(r.texts || []).length) {
    await speak('To read texts, turn on notification access for Car mode in settings.');
    openSheet(); return;
  }
  const list = (r.texts || []).slice();
  if (!list.length) { await speak('No new texts.'); return; }
  if (list.length > 1) await speak('You have ' + list.length + ' new texts.');
  for (const m of list) {
    if (my !== turn) return;
    const done = await readOne(m);
    if (done === 'stop') break;
  }
  if (my === turn) { await refreshTexts(); setTalk('idle', 'Tap to talk'); }
}

// reads one text, then offers to reply. Returns 'stop' if asked to stop.
async function readOne(m) {
  await speak(m.sender + (m.appName && !/messag/i.test(m.appName) ? ' on ' + m.appName : '') + ' says: ' + m.text);
  if (!m.canReply) { await Car.markRead({ id: m.id }).catch(() => {}); return; }
  const a = await ask('Reply?');
  if (a === null) return 'stop';
  const an = norm(a);
  if (/^(stop|done|that's all|that's it|quit|exit|cancel)/.test(an)) { await Car.markRead({ id: m.id }).catch(() => {}); await speak('Okay.'); return 'stop'; }
  const direct = an.match(/^(?:reply|yes|yeah|say|tell (?:him|her|them))\b(?: (?:with|saying|that))? (.{3,})$/);
  if (YES.test(an) || direct) {
    const body = direct ? direct[1] : '';
    await replyTo(m, body && !YES.test(body) ? body : '');
  } else {
    await Car.markRead({ id: m.id }).catch(() => {});
  }
}

async function replyTo(m, body) {
  if (!body) {
    body = await ask('What do you want to say to ' + firstName(m.sender) + '?');
    if (body === null) return;
    if (!body || NO.test(norm(body))) { await speak("Okay, I won't send anything."); return; }
  }
  body = cap(body.trim());
  const a = await ask('Send: ' + body + '?');
  if (a === null) return;
  const an = norm(a);
  if (!YES.test(an) || NO.test(an)) {
    await speak("Okay, I didn't send it.");
    return;
  }
  try { await Car.reply({ id: m.id, text: body }); await speak('Sent.'); }
  catch (e) { await speak("I couldn't send it. The messaging app didn't accept the reply."); }
  refreshTexts();
}

function splitBody(rest) {
  const mm = rest.match(/^(.+?) (?:saying|that says|and say|and tell (?:him|her|them)|that) (.+)$/);
  return mm ? { who: mm[1].trim(), body: mm[2].trim() } : { who: rest.trim(), body: '' };
}

async function replyFlow(rest) {
  await refreshTexts();
  const replyable = texts.filter(x => x.canReply);
  let r = rest.trim(), target = null, body = '';
  if (/^to /.test(r)) {
    const sb = splitBody(r.slice(3));
    body = sb.body;
    const scored = replyable.map(x => ({ x, s: nameScore(sb.who, x.sender) })).filter(o => o.s >= 45).sort((a, b) => b.s - a.s || b.x.time - a.x.time);
    target = scored.length ? scored[0].x : null;
    if (!target) { await speak('There\'s no new text from ' + sb.who + ' to reply to.'); return; }
  } else {
    body = r.replace(/^(with|saying|that) /, '');
    target = replyable.length ? replyable[replyable.length - 1] : null;
    if (!target) { await speak('There\'s no new text to reply to.'); return; }
  }
  await replyTo(target, body);
}

async function textFlow(rest) {
  const sb = splitBody(rest);
  await refreshTexts();
  // someone with a text waiting: answer it through the messaging app's own reply
  const waiting = texts.filter(x => x.canReply).map(x => ({ x, s: nameScore(sb.who, x.sender) })).filter(o => o.s >= 60).sort((a, b) => b.s - a.s);
  if (waiting.length) { await replyTo(waiting[0].x, sb.body); return; }

  const list = await getContacts();
  if (list === null) { await speak('I need to see your contacts for that. Allow it in settings.'); openSheet(); return; }
  const people = findPeople(sb.who, list);
  if (!people.length) { await speak("I couldn't find " + sb.who + ' in your contacts.'); return; }
  const p = people[0];
  let body = sb.body;
  if (!body) {
    body = await ask('What do you want to say to ' + firstName(p.name) + '?');
    if (!body || NO.test(norm(body))) { await speak("Okay, I won't send anything."); return; }
  }
  body = cap(body.trim());
  await speak('Messages will open with your text to ' + firstName(p.name) + ' ready. Tap send when it\'s safe.');
  try { await Car.compose({ number: pickNumber(p, 'mobile').number, text: body }); }
  catch (e) { await speak("I couldn't open Messages."); }
}

// new text while Car mode is open
let pendingNew = [];
if (Car) {
  Car.addListener('text', async m => {
    await refreshTexts();
    if (!S.readAloud || document.hidden) return;
    if (busy) { pendingNew.push(m); return; }
    runConversation(async () => {
      const now = texts.find(x => x.id === m.id) || m;
      await speak('New text.');
      await readOne(now);
      await refreshTexts();
    });
  });
  Car.addListener('textsChanged', refreshTexts);
}

// ---------- the conversation ----------
async function runConversation(fn) {
  const my = ++turn;
  busy = true;
  try { await fn(); }
  catch (e) { console.error(e); }
  finally {
    if (my === turn) {
      busy = false;
      setTalk('idle', 'Tap to talk');
      if (pendingNew.length && S.readAloud) { pendingNew = []; setTimeout(() => { if (!busy) runConversation(readTexts); }, 400); }
    }
  }
}

talk.addEventListener('click', () => {
  if (busy) {
    // tap while listening or talking: stop
    turn++; busy = false;
    if (Car) { Car.stopListening().catch(() => {}); Car.stopSpeaking().catch(() => {}); }
    else if ('speechSynthesis' in window) speechSynthesis.cancel();
    setTalk('idle', 'Tap to talk');
    return;
  }
  runConversation(async () => {
    const heard = await listen();
    if (!heard) { setTalk('idle', "Didn't catch that. Tap to try again."); await sleep(1800); return; }
    setTalk('thinking', '"' + heard + '"');
    await handle(heard);
  });
});

// ---------- buttons ----------
document.querySelectorAll('.place[data-place]').forEach(b => b.addEventListener('click', () => goPlace(b.dataset.place, false)));
function drawPlaces() {
  document.querySelectorAll('.place[data-place]').forEach(b => b.classList.toggle('unset', !S[b.dataset.place]));
}

async function openClaude(spoken) {
  if (!Car) { toast('Opens Claude in the phone app'); return; }
  if (spoken) await speak('Opening Claude.');
  try {
    const r = await Car.openClaude();
    if (r.route === 'chat' || r.route === 'app') toast('In Claude, tap the sound-wave button to talk', 6000);
    else if (r.route === 'missing') toast("Claude isn't installed, so the Play Store opened", 6000);
  } catch (e) { toast("Couldn't open Claude"); }
}
$('claudeBtn').addEventListener('click', () => openClaude(false));

$('textsCard').addEventListener('click', () => { if (!busy) runConversation(readTexts); });

// music card
let media = { has: false };
function drawMedia() {
  $('mTitle').textContent = media.has && media.title ? media.title : 'Nothing playing';
  $('mArtist').textContent = media.has ? (media.artist || '') : 'Say "play music"';
  $('mPlayIco').innerHTML = media.playing ? '<path d="M7 5v14M17 5v14"/>' : '<path d="M7 4l13 8-13 8z"/>';
}
if (Car) {
  Car.addListener('media', d => { media = d || { has: false }; drawMedia(); });
  Car.nowPlaying().then(d => { media = d; drawMedia(); }).catch(() => {});
}
$('mPlay').addEventListener('click', () => { if (Car) Car.media({ action: 'toggle' }); });
$('mNext').addEventListener('click', () => { if (Car) Car.media({ action: 'next' }); });
$('mPrev').addEventListener('click', () => { if (Car) Car.media({ action: 'previous' }); });

// ---------- clock: as wide as the cards under it (times the size picked by long-press) ----------
let lastClock = '';
function tick() {
  const d = new Date();
  let h = d.getHours() % 12; if (!h) h = 12;
  const t = h + '<b>:</b>' + String(d.getMinutes()).padStart(2, '0');
  if (t !== lastClock) { lastClock = t; $('clock').innerHTML = t; fitClock(); }
  $('date').textContent = d.toLocaleDateString([], { weekday: 'long', month: 'short', day: 'numeric' });
}
function fitClock() {
  const box = $('clockbox'), el = $('clock');
  const room = box.clientWidth;
  if (!room) return;
  el.style.fontSize = '100px';
  const w = el.scrollWidth || 1;
  let fs = 100 * room * S.clockSize / w;
  // sideways, keep it from pushing the cards off the screen
  if (innerWidth > innerHeight) fs = Math.min(fs, innerHeight * 0.36);
  fs = Math.max(fs, 36);
  el.style.fontSize = fs.toFixed(1) + 'px';
  $('date').style.fontSize = Math.max(13, Math.min(20, fs * 0.15)).toFixed(1) + 'px';
}
tick(); setInterval(tick, 2000);
addEventListener('resize', () => requestAnimationFrame(fitClock));
if (document.fonts && document.fonts.ready) document.fonts.ready.then(fitClock);

// resize like Dawn: long-press the clock, then drag the corner
const CMIN = 0.4, CMAX = 1;
let cEdit = false;
(function () {
  const box = $('clockbox'), h = $('cHdl');
  const edit = on => {
    cEdit = on; document.body.classList.toggle('cedit', on); $('cbar').hidden = !on;
    if (on) { try { navigator.vibrate && navigator.vibrate(12); } catch (_) {} }
    else save();
  };
  let t = null, x0 = 0, y0 = 0;
  box.addEventListener('pointerdown', e => {
    if (cEdit || e.target === h) return;
    x0 = e.clientX; y0 = e.clientY; clearTimeout(t); box.classList.add('pressing');
    t = setTimeout(() => { t = null; box.classList.remove('pressing'); edit(true); }, 480);
  });
  const stop = () => { clearTimeout(t); t = null; box.classList.remove('pressing'); };
  box.addEventListener('pointermove', e => { if (t && Math.hypot(e.clientX - x0, e.clientY - y0) > 10) stop(); });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach(n => box.addEventListener(n, stop));
  box.addEventListener('contextmenu', e => e.preventDefault());
  // the corner: right or down grows it, left or up shrinks it; the size eases toward the finger every frame
  let s0 = 1, hx = 0, hy = 0, drag = false, cur = 1, goal = 1, raf = 0;
  const step = () => {
    const dlt = goal - cur;
    if (Math.abs(dlt) < .002) { cur = goal; raf = 0; } else { cur += dlt * .25; raf = requestAnimationFrame(step); }
    S.clockSize = Math.round(cur * 1000) / 1000; fitClock();
  };
  h.addEventListener('pointerdown', e => {
    if (!cEdit) return; e.preventDefault(); e.stopPropagation();
    drag = true; h.setPointerCapture(e.pointerId); hx = e.clientX; hy = e.clientY; s0 = cur = goal = S.clockSize; box.classList.add('sizing');
  });
  h.addEventListener('pointermove', e => {
    if (!drag) return;
    const span = Math.max(180, box.clientWidth);
    goal = Math.max(CMIN, Math.min(CMAX, s0 + ((e.clientX - hx) + (e.clientY - hy)) / span));
    if (!raf) raf = requestAnimationFrame(step);
  });
  const up = () => { if (!drag) return; drag = false; box.classList.remove('sizing'); save(); };
  h.addEventListener('pointerup', up); h.addEventListener('pointercancel', up);
  $('cDone').addEventListener('click', () => edit(false));
  // a tap anywhere outside the clock also finishes
  document.addEventListener('pointerdown', e => {
    if (cEdit && !e.target.closest('#clockbox, #cbar')) { e.preventDefault(); e.stopPropagation(); edit(false); }
  }, true);
})();

// ---------- colors ----------
const ACCENTS = [['#7BE07B', 'Green'], ['#4CC3FF', 'Blue'], ['#FF8A3D', 'Orange'], ['#F5D547', 'Yellow'], ['#FF7EB6', 'Pink'],
  ['#A98BFF', 'Purple'], ['#FF5C5C', 'Red'], ['#5EE0D0', 'Teal'], ['#F4F4F2', 'White']];
const CARDS = [['#18191B', 'Graphite'], ['#1B2430', 'Slate'], ['#141E33', 'Navy'], ['#142019', 'Forest'], ['#22172A', 'Plum'],
  ['#2A1418', 'Wine'], ['#261D15', 'Brown'], ['#2A2A2D', 'Light gray']];
const BGS = [['#0A0A0B', 'Black'], ['#000000', 'Pure black'], ['#141416', 'Charcoal'], ['#070B14', 'Midnight'], ['#0B120D', 'Deep green']];
const hex2rgb = h => { const n = parseInt(h.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; };
const mix = (a, b, t) => { const x = hex2rgb(a), y = hex2rgb(b); return 'rgb(' + x.map((v, i) => Math.round(v + (y[i] - v) * t)).join(',') + ')'; };
function applyColors() {
  const r = document.documentElement.style, ac = hex2rgb(S.accent);
  r.setProperty('--ac', S.accent);
  r.setProperty('--ac-dim', mix(S.card, S.accent, 0.08));
  r.setProperty('--ac-glow', 'rgba(' + ac.join(',') + ',.16)');
  r.setProperty('--ac-ring', 'rgba(' + ac.join(',') + ',.06)');
  r.setProperty('--ac-line', 'rgba(' + ac.join(',') + ',.38)');
  r.setProperty('--tile', S.card);
  r.setProperty('--tile2', mix(S.card, '#FFFFFF', 0.07));
  r.setProperty('--bg', S.bg);
  r.setProperty('--clock', S.clockColor === 'accent' ? S.accent : 'var(--text)');
  const m = document.querySelector('meta[name=theme-color]'); if (m) m.content = S.bg;
}
function swatches(id, list, key) {
  const box = $(id); box.innerHTML = '';
  for (const [v, name] of list) {
    const b = document.createElement('button');
    b.className = 'sw' + (S[key].toLowerCase() === v.toLowerCase() ? ' on' : '');
    b.style.background = v; b.setAttribute('aria-label', name); b.title = name;
    b.addEventListener('click', () => { S[key] = v; save(); applyColors(); drawSwatches(); });
    box.appendChild(b);
  }
}
function drawSwatches() {
  swatches('swAccent', ACCENTS, 'accent');
  swatches('swCard', CARDS, 'card');
  swatches('swBg', BGS, 'bg');
  const cb = $('swClock'); cb.innerHTML = '';
  for (const [v, name] of [['white', 'White'], ['accent', 'Accent']]) {
    const b = document.createElement('button');
    b.className = 'pill' + (S.clockColor === v ? ' go' : '');
    b.textContent = name;
    b.addEventListener('click', () => { S.clockColor = v; save(); applyColors(); drawSwatches(); });
    cb.appendChild(b);
  }
}
$('colorReset').addEventListener('click', () => {
  Object.assign(S, { accent: '#7BE07B', card: '#18191B', bg: '#0A0A0B', clockColor: 'white' }); save(); applyColors(); drawSwatches();
});
applyColors();
document.body.classList.toggle('classic', S.sideways === 'classic');

// ---------- settings ----------
const PERMS = [
  { k: 'mic', name: 'Microphone', why: 'To hear your voice commands' },
  { k: 'contacts', name: 'Contacts', why: 'To call and text people by name' },
  { k: 'phone', name: 'Phone calls', why: 'To start a call after you say yes. Without it the dialer opens and you tap Call.' },
  { k: 'notifAccess', name: 'Notification access', why: 'To read new texts out loud, reply, and show what\'s playing. If Android says "Restricted setting": open App info, tap ⋮ at the top, then "Allow restricted settings", and try again.', page: 'notifAccess' },
  { k: 'bluetooth', name: 'Nearby devices', why: 'To notice when your car connects' },
  { k: 'overlay', name: 'Appear on top', why: 'So Car mode can open by itself when the car connects', page: 'overlay' },
  { k: 'notify', name: 'Notifications', why: 'For the "Your car connected" notice' },
];
let status = {};

async function refreshStatus() {
  if (!Car) return;
  try { status = await Car.status(); } catch (e) { return; }
  drawPerms();
  $('setupBanner').hidden = !!(status.mic && status.notifAccess) || !$('sheet').hidden;
  const notes = {
    chat: 'The Claude live button opens a new chat in the Claude app. Claude doesn\'t let other apps start its voice chat, so tap the sound-wave button next to the message box.',
    app: 'The Claude live button opens the Claude app. Claude doesn\'t let other apps start its voice chat directly, so tap the sound-wave button there.',
    missing: 'The Claude app isn\'t installed. The Claude live button opens it in the Play Store.',
  };
  $('claudeNote').textContent = notes[status.claude] || notes.app;
}

function drawPerms() {
  const box = $('perms'); box.innerHTML = '';
  for (const p of PERMS) {
    const row = document.createElement('div'); row.className = 'row';
    const ok = !!status[p.k];
    row.innerHTML = '<div><b></b><small></small></div>';
    row.querySelector('b').textContent = p.name;
    row.querySelector('small').textContent = p.why;
    if (ok) { const s = document.createElement('span'); s.className = 'ok'; s.textContent = '✓ On'; row.appendChild(s); }
    else {
      const b = document.createElement('button'); b.className = 'pill go'; b.textContent = 'Allow';
      b.addEventListener('click', async () => {
        if (p.page) { await Car.openSetting({ what: p.page }); return; }
        const r = await Car.request({ what: p.k }).catch(() => ({}));
        if (!r.granted) { toast('Turn it on in App info, then Permissions'); Car.openSetting({ what: 'app' }); }
        refreshStatus();
      });
      row.appendChild(b);
    }
    box.appendChild(row);
  }
}

let carCfg = { autoOpen: true, carAddress: '', carName: '', carMatch: 'kia' };
async function loadCar() {
  if (!Car) return;
  try { carCfg = await Car.getCarConfig(); } catch (e) {}
  drawCar();
}
function drawCar() {
  $('togAuto').classList.toggle('on', !!carCfg.autoOpen);
  $('carNow').textContent = carCfg.carAddress ? carCfg.carName || carCfg.carAddress : 'Any device with "Kia" in its name';
}

function openSheet(focusId) {
  $('sheet').hidden = false;
  $('setupBanner').hidden = true;
  $('addrHome').value = S.home; $('addrWork').value = S.work; $('addrSchool').value = S.school;
  $('togRead').classList.toggle('on', S.readAloud);
  $('togBack').classList.toggle('on', S.comeBack);
  $('musicApp').value = S.musicApp;
  $('sideways').value = S.sideways;
  drawSwatches();
  refreshStatus(); loadCar();
  if (Car) Car.getOrientation().then(r => { $('orient').value = r.mode || 'auto'; }).catch(() => {});
  $('sheet').scrollTop = 0;
  if (focusId) setTimeout(() => { const el = $(focusId); el.focus({ preventScroll: true }); el.scrollIntoView({ block: 'center', behavior: 'smooth' }); }, 200);
  if (!S.setupSeen) { S.setupSeen = true; save(); }
}
function closeSheet() {
  S.home = $('addrHome').value.trim(); S.work = $('addrWork').value.trim(); S.school = $('addrSchool').value.trim();
  save(); drawPlaces();
  $('sheet').hidden = true;
  $('devList').hidden = true;
  requestAnimationFrame(fitClock);
  refreshStatus();
}
window.carBack = () => { if (!$('sheet').hidden) { closeSheet(); return true; } return false; };

$('setBtn').addEventListener('click', () => openSheet());
$('setupBanner').addEventListener('click', () => openSheet());
$('sheetDone').addEventListener('click', closeSheet);
['addrHome', 'addrWork', 'addrSchool'].forEach(id => $(id).addEventListener('change', () => {
  S.home = $('addrHome').value.trim(); S.work = $('addrWork').value.trim(); S.school = $('addrSchool').value.trim(); save(); drawPlaces();
}));
$('togRead').addEventListener('click', () => { S.readAloud = !S.readAloud; save(); $('togRead').classList.toggle('on', S.readAloud); });
$('togBack').addEventListener('click', () => { S.comeBack = !S.comeBack; save(); $('togBack').classList.toggle('on', S.comeBack); });
$('orient').addEventListener('change', () => { if (Car) Car.setOrientation({ mode: $('orient').value }); });
$('sideways').addEventListener('change', () => {
  S.sideways = $('sideways').value; save();
  document.body.classList.toggle('classic', S.sideways === 'classic');
  requestAnimationFrame(fitClock);
});
$('musicApp').addEventListener('change', () => { S.musicApp = $('musicApp').value; save(); });
$('togAuto').addEventListener('click', async () => {
  carCfg.autoOpen = !carCfg.autoOpen; drawCar();
  if (Car) await Car.setCarConfig({ autoOpen: carCfg.autoOpen });
});
$('pickCar').addEventListener('click', async () => {
  if (!Car) return;
  let r;
  try { r = await Car.pairedDevices(); }
  catch (e) {
    const p = await Car.request({ what: 'bluetooth' }).catch(() => ({}));
    if (!p.granted) { toast('Allow "Nearby devices" first'); return; }
    r = await Car.pairedDevices().catch(() => ({ devices: [] }));
  }
  const box = $('devList'); box.innerHTML = ''; box.hidden = false;
  const opts = [{ name: 'Any device with "Kia" in its name', address: '' }].concat(r.devices || []);
  for (const d of opts) {
    const b = document.createElement('button'); b.className = 'dev' + ((d.address || '') === (carCfg.carAddress || '') ? ' sel' : '');
    b.textContent = d.name;
    b.addEventListener('click', async () => {
      carCfg.carAddress = d.address; carCfg.carName = d.address ? d.name : '';
      await Car.setCarConfig({ carAddress: carCfg.carAddress, carName: carCfg.carName });
      box.hidden = true; drawCar();
    });
    box.appendChild(b);
  }
  if (!(r.devices || []).length) toast('No paired devices found. Pair the car in Bluetooth settings first.');
});
$('testCar').addEventListener('click', async () => {
  if (!Car) return;
  await Car.testCarOpen();
  toast('Go to your home screen now. Car mode should open again in about 4 seconds.', 5000);
});

// ---------- start ----------
drawPlaces(); drawTexts(); drawMedia();
document.addEventListener('visibilitychange', () => { if (!document.hidden) { refreshStatus(); refreshTexts(); } });
if (Car) {
  Car.addListener('carOpen', () => { if (!busy) runConversation(() => speak('Car mode is on.')); });
  refreshStatus().then(() => {
    if (status.openedByCar && !busy) runConversation(() => speak('Car mode is on.'));
    if (!S.setupSeen) openSheet();
  });
  refreshTexts();
}
