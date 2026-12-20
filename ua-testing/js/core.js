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
  // testing days are Monday to Thursday
  function isTestingDay(s) { var w = weekday(s); return w >= 1 && w <= 4; }
  function isWeekend(s) { return !isTestingDay(s); }
  function monthKey(s) { return s.slice(0, 7); }
  function monthEnd(s) { var d = parse(s); return ymd(new Date(d.getFullYear(), d.getMonth() + 1, 0, 12)); }
  function testingDays(s) {
    var d = parse(s), y = d.getFullYear(), m = d.getMonth(), n = 0;
    for (var day = 1; day <= 31; day++) {
      var x = new Date(y, m, day, 12);
      if (x.getMonth() !== m) break;
      if (x.getDay() >= 1 && x.getDay() <= 4) n++;
    }
    return n || 1;
  }
  // testing days from this day (counted if it is one) to the end of its month
  function testingDaysLeft(s) {
    var n = 0, end = monthEnd(s), d = s;
    while (d <= end) { if (isTestingDay(d)) n++; d = addDays(d, 1); }
    return n;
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
  // Each person's UAs still needed this month are spread over the testing days left (Monday to Thursday).
  // Someone at 4 a month with 2 done and 8 testing days left has a 2 in 8 chance today. Earlier days count
  // when they were tested or are still unmarked; a no-show still needs a test. The pick itself is random.
  function doneBefore(data, pid, date) {
    var mk = monthKey(date), n = 0;
    Object.keys(data.days).forEach(function (k) {
      if (monthKey(k) !== mk || k >= date) return;
      data.days[k].picks.forEach(function (p) { if (p.pid === pid && p.status !== 'noshow') n++; });
    });
    return n;
  }
  function chance(data, p, date) {
    var need = Math.max(0, p.per - doneBefore(data, p.id, date));
    if (!need) return 0;
    var left = testingDaysLeft(date);
    if (!isTestingDay(date)) left += 1; // a draw on another day counts as one more day
    return Math.min(1, need / Math.max(1, left));
  }
  var MAX_PER_DAY = 5;
  function expected(data, date) {
    var e = data.people.reduce(function (n, p) { return n + chance(data, p, date); }, 0);
    return Math.min(MAX_PER_DAY, e);
  }
  // No more than 5 a day. Anyone who must test today to reach their monthly number goes first.
  // When the month is full (the UAs still needed fill every spot left), exactly 5 are picked, favoring
  // those who need more; otherwise each person comes up on their own chance and the extras are trimmed.
  function draw(data, date) {
    var left = testingDaysLeft(date) + (isTestingDay(date) ? 0 : 1);
    var rows = data.people.map(function (p) {
      var need = Math.max(0, p.per - doneBefore(data, p.id, date));
      return { p: p, need: need, c: chance(data, p, date) };
    }).filter(function (r) { return r.need > 0; });
    var totalNeed = rows.reduce(function (n, r) { return n + r.need; }, 0);
    var chosen;
    if (totalNeed >= Math.max(1, left) * MAX_PER_DAY) {
      rows.forEach(function (r) { r.key = Math.pow(random(), 1 / r.need); });
      chosen = rows;
    } else {
      chosen = rows.filter(function (r) { return random() < r.c; });
      chosen.forEach(function (r) { r.key = Math.pow(random(), 1 / r.c); });
    }
    chosen.sort(function (a, b) { return (b.c >= 1) - (a.c >= 1) || b.key - a.key; });
    var picks = chosen.slice(0, MAX_PER_DAY).map(function (r) { return r.p; }).sort(byIni)
      .map(function (p) { return { pid: p.id, ini: p.ini, status: 'called' }; });
    data.days[date] = { drawnAt: new Date().toISOString(), picks: picks };
    return data.days[date];
  }
  // how many tests the month's clients need in all, against the room the testing days give
  function capacity(data, date) {
    var need = data.people.reduce(function (n, p) { return n + p.per; }, 0);
    return { need: need, room: testingDays(date) * MAX_PER_DAY, perDay: MAX_PER_DAY };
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
    ymd: ymd, today: today, parse: parse, isDate: isDate, addDays: addDays, weekday: weekday, isWeekend: isWeekend, isTestingDay: isTestingDay, testingDaysLeft: testingDaysLeft, doneBefore: doneBefore,
    monthKey: monthKey, testingDays: testingDays, title: title, monthName: monthName, longDate: longDate, clock: clock,
    random: random, uid: uid, blank: blank, cleanIni: cleanIni, cleanPer: cleanPer, person: person, normalize: normalize,
    personById: personById, byIni: byIni, chance: chance, expected: expected, draw: draw, tally: tally, capacity: capacity, MAX_PER_DAY: MAX_PER_DAY,
    backup: backup, readBackup: readBackup
  };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.UACore = api;
})(typeof window !== 'undefined' ? window : globalThis);
