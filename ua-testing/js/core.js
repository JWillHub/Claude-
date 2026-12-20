/* UA Desk core: people, days, the random draw and the monthly tally.
   No screen code and nothing that talks to the network. */
(function (root) {
  'use strict';

  var APP = 'ua-desk';
  var FORMAT = 2;
  var DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  var MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

  // ---------- dates (local, written as YYYY-MM-DD) ----------
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function ymd(d) { return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function today() { return ymd(new Date()); }
  function parse(s) {
    var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(s || ''));
    return m ? new Date(+m[1], +m[2] - 1, +m[3], 12) : null;
  }
  function isDate(s) { var d = parse(s); return !!d && ymd(d) === s; }
  function addDays(s, n) { var d = parse(s); d.setDate(d.getDate() + n); return ymd(d); }
  function weekday(s) { return parse(s).getDay(); }
  function isWeekend(s) { var w = weekday(s); return w === 0 || w === 6; }
  function monthKey(s) { return s.slice(0, 7); }
  // testing days are Monday to Friday
  function testingDays(s) {
    var d = parse(s), y = d.getFullYear(), m = d.getMonth(), n = 0;
    for (var day = 1; day <= 31; day++) {
      var x = new Date(y, m, day, 12);
      if (x.getMonth() !== m) break;
      if (x.getDay() !== 0 && x.getDay() !== 6) n++;
    }
    return n || 1;
  }
  function title(s) { var d = parse(s); return DAY_NAMES[d.getDay()] + ' ' + d.getDate(); }
  function monthName(s) { var d = parse(s); return MONTHS[d.getMonth()]; }
  function longDate(s) { var d = parse(s); return DAY_NAMES[d.getDay()] + ', ' + MONTHS[d.getMonth()].slice(0, 3) + ' ' + d.getDate(); }
  function clock(iso) {
    var d = new Date(iso), h = d.getHours(), ap = h >= 12 ? 'PM' : 'AM';
    return (h % 12 || 12) + ':' + pad(d.getMinutes()) + ' ' + ap;
  }

  // ---------- randomness from the device's secure source ----------
  function rand32() {
    var c = root.crypto || (typeof require === 'function' ? require('crypto').webcrypto : null);
    var a = new Uint32Array(1); c.getRandomValues(a); return a[0];
  }
  function random() { return rand32() / 4294967296; }
  function uid() { return Date.now().toString(36) + rand32().toString(36) + rand32().toString(36).slice(0, 4); }

  // ---------- data ----------
  function blank() { return { v: FORMAT, people: [], days: {}, backedUpAt: null }; }
  function cleanIni(s) { return String(s || '').trim().slice(0, 12); }
  function cleanPer(n) {
    var x = Number(n);
    if (!isFinite(x) || x < 0) return 4;
    return Math.min(31, Math.round(x * 2) / 2);
  }
  function person(ini, per) { return { id: uid(), ini: cleanIni(ini), per: cleanPer(per) }; }
  function normalize(d) {
    if (!d || typeof d !== 'object') return blank();
    if (d.v === FORMAT || Array.isArray(d.people)) {
      var b = blank();
      b.people = (d.people || []).filter(function (p) { return p && p.id && cleanIni(p.ini); })
        .map(function (p) { return { id: String(p.id), ini: cleanIni(p.ini), per: cleanPer(p.per) }; });
      var days = d.days && typeof d.days === 'object' ? d.days : {};
      Object.keys(days).forEach(function (k) {
        var x = days[k];
        if (!isDate(k) || !x || !Array.isArray(x.picks)) return;
        b.days[k] = {
          drawnAt: x.drawnAt || null,
          picks: x.picks.filter(function (p) { return p && p.pid; }).map(function (p) {
            return { pid: String(p.pid), ini: cleanIni(p.ini), status: p.status === 'tested' || p.status === 'noshow' ? p.status : 'called' };
          })
        };
      });
      b.backedUpAt = d.backedUpAt || null;
      return b;
    }
    return fromVersion1(d);
  }
  // the first, bigger version kept clients and logs; carry real (not practice) people and their days over
  function fromVersion1(d) {
    var b = blank();
    var ids = {};
    (d.clients || []).forEach(function (c) {
      if (!c || c.practice || !c.id) return;
      var ini = cleanIni(c.label || c.code);
      if (!ini) return;
      ids[c.id] = ini;
      b.people.push({ id: String(c.id), ini: ini, per: cleanPer(c.freq) });
    });
    (d.logs || []).forEach(function (l) {
      if (!l || l.void || !ids[l.cid] || !isDate(l.date)) return;
      var day = b.days[l.date] || (b.days[l.date] = { drawnAt: l.created || null, picks: [] });
      if (day.picks.some(function (p) { return p.pid === l.cid; })) return;
      day.picks.push({ pid: l.cid, ini: ids[l.cid], status: l.outcome === 'collected' ? 'tested' : (l.outcome === 'noshow' || l.outcome === 'refused') ? 'noshow' : 'called' });
    });
    b.backedUpAt = d.backedUpAt || null;
    return b;
  }
  function personById(data, id) {
    for (var i = 0; i < data.people.length; i++) if (data.people[i].id === id) return data.people[i];
    return null;
  }
  function byIni(a, b) { return a.ini.localeCompare(b.ini, undefined, { numeric: true, sensitivity: 'base' }); }

  // ---------- the draw ----------
  // Each person is picked on their own, with a chance of (UAs a month) / (testing days that month).
  // Someone at 4 a month in a 22-day month has about an 18% chance each day.
  function chance(p, date) { return Math.min(1, p.per / testingDays(date)); }
  function expected(data, date) {
    return data.people.reduce(function (n, p) { return n + chance(p, date); }, 0);
  }
  function draw(data, date) {
    var picks = [];
    data.people.slice().sort(byIni).forEach(function (p) {
      if (random() < chance(p, date)) picks.push({ pid: p.id, ini: p.ini, status: 'called' });
    });
    data.days[date] = { drawnAt: new Date().toISOString(), picks: picks };
    return data.days[date];
  }

  // ---------- the tally for a month ----------
  function tally(data, date) {
    var mk = monthKey(date), out = { tested: 0, noshow: 0, called: 0, byPerson: {} };
    Object.keys(data.days).forEach(function (k) {
      if (monthKey(k) !== mk) return;
      data.days[k].picks.forEach(function (p) {
        out[p.status]++;
        var t = out.byPerson[p.pid] || (out.byPerson[p.pid] = { tested: 0, noshow: 0, called: 0 });
        t[p.status]++;
      });
    });
    return out;
  }

  // ---------- backup file ----------
  function backup(data) { return JSON.stringify({ app: APP, format: FORMAT, exported: new Date().toISOString(), data: data }); }
  function readBackup(text) {
    var o;
    try { o = JSON.parse(text); } catch (e) { throw new Error("That file isn't a UA Desk backup."); }
    if (!o || o.app !== APP) throw new Error("That file isn't a UA Desk backup.");
    if (o.locked) throw new Error("That backup has a password from the older version and can't be opened here.");
    if (!o.data) throw new Error("That file isn't a UA Desk backup.");
    if (Number(o.format) > FORMAT) throw new Error('That backup came from a newer version. Update this app first.');
    return { data: normalize(o.data), exported: o.exported || null };
  }

  var api = {
    ymd: ymd, today: today, parse: parse, isDate: isDate, addDays: addDays, weekday: weekday, isWeekend: isWeekend,
    monthKey: monthKey, testingDays: testingDays, title: title, monthName: monthName, longDate: longDate, clock: clock,
    random: random, uid: uid, blank: blank, cleanIni: cleanIni, cleanPer: cleanPer, person: person, normalize: normalize,
    personById: personById, byIni: byIni, chance: chance, expected: expected, draw: draw, tally: tally,
    backup: backup, readBackup: readBackup
  };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.UACore = api;
})(typeof window !== 'undefined' ? window : globalThis);
