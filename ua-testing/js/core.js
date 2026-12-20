/* UA Desk core: data, dates, random draws, summaries, CSV and backups.
   Pure functions with no screen code, so they can be tested on their own.
   Nothing in here talks to the network. */
(function (root) {
  'use strict';

  var FORMAT = 1;
  var APP = 'ua-desk';

  var OUTCOMES = {
    pending: { label: 'Called in', short: 'Called', tone: 'wait' },
    collected: { label: 'Collected', short: 'Collected', tone: 'good' },
    noshow: { label: 'No-show', short: 'No-show', tone: 'bad' },
    refused: { label: 'Refused', short: 'Refused', tone: 'bad' },
    unable: { label: 'Unable to provide', short: 'Unable', tone: 'warn' },
    excused: { label: 'Excused', short: 'Excused', tone: 'muted' }
  };
  var OUTCOME_ORDER = ['pending', 'collected', 'noshow', 'refused', 'unable', 'excused'];

  var RESULTS = {
    waiting: { label: 'Waiting on lab', tone: 'wait' },
    negative: { label: 'Negative', tone: 'good' },
    positive: { label: 'Positive', tone: 'bad' },
    dilute: { label: 'Dilute', tone: 'warn' },
    invalid: { label: 'Invalid', tone: 'warn' },
    cancelled: { label: 'Cancelled by lab', tone: 'muted' }
  };
  var RESULT_ORDER = ['waiting', 'negative', 'positive', 'dilute', 'invalid', 'cancelled'];

  var STATUSES = {
    active: 'Active',
    hold: 'On hold',
    closed: 'Closed'
  };

  var DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  var MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

  // ---------- dates (always local, written as YYYY-MM-DD) ----------
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function ymd(d) { return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function today(now) { return ymd(now || new Date()); }
  function parse(s) {
    var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(s || ''));
    if (!m) return null;
    return new Date(+m[1], +m[2] - 1, +m[3], 12, 0, 0);
  }
  function isDate(s) {
    var d = parse(s);
    return !!d && ymd(d) === s;
  }
  function addDays(s, n) {
    var d = parse(s);
    d.setDate(d.getDate() + n);
    return ymd(d);
  }
  function weekday(s) { return parse(s).getDay(); }
  function isWorkday(s, workdays) { return (workdays || [1, 2, 3, 4, 5]).indexOf(weekday(s)) >= 0; }
  function nextWorkday(s, workdays) {
    var d = s;
    for (var i = 0; i < 14; i++) {
      d = addDays(d, 1);
      if (isWorkday(d, workdays)) return d;
    }
    return addDays(s, 1);
  }
  function workdaysInMonth(s, workdays) {
    var d = parse(s);
    var y = d.getFullYear(), m = d.getMonth();
    var n = 0;
    for (var day = 1; day <= 31; day++) {
      var x = new Date(y, m, day, 12);
      if (x.getMonth() !== m) break;
      if ((workdays || [1, 2, 3, 4, 5]).indexOf(x.getDay()) >= 0) n++;
    }
    return n || 1;
  }
  function longDate(s) {
    var d = parse(s);
    if (!d) return '';
    return DAY_NAMES[d.getDay()] + ', ' + MONTHS[d.getMonth()].slice(0, 3) + ' ' + d.getDate();
  }
  function shortDate(s) {
    var d = parse(s);
    if (!d) return '';
    return DAY_NAMES[d.getDay()].slice(0, 3) + ' ' + MONTHS[d.getMonth()].slice(0, 3) + ' ' + d.getDate();
  }
  function monthLabel(s) {
    var d = parse(s);
    return MONTHS[d.getMonth()] + ' ' + d.getFullYear();
  }
  function monthStart(s) { return s.slice(0, 8) + '01'; }
  function monthEnd(s) {
    var d = parse(monthStart(s));
    d.setMonth(d.getMonth() + 1);
    d.setDate(0);
    return ymd(d);
  }
  function clock(hhmm) {
    var m = /^(\d{1,2}):(\d{2})/.exec(String(hhmm || ''));
    if (!m) return '';
    var h = +m[1], ap = h >= 12 ? 'PM' : 'AM';
    h = h % 12 || 12;
    return h + ':' + m[2] + ' ' + ap;
  }
  function nowTime(now) {
    var d = now || new Date();
    return pad(d.getHours()) + ':' + pad(d.getMinutes());
  }

  // ---------- ids and randomness ----------
  function rand32() {
    var c = root.crypto || (typeof require === 'function' ? require('crypto').webcrypto : null);
    var a = new Uint32Array(1);
    c.getRandomValues(a);
    return a[0];
  }
  // a number from 0 up to (not including) 1, from the device's secure random source
  function random() { return rand32() / 4294967296; }
  // a whole number from 0 to n-1 with no bias
  function randomInt(n) {
    if (n <= 1) return 0;
    var limit = Math.floor(4294967296 / n) * n;
    var x;
    do { x = rand32(); } while (x >= limit);
    return x % n;
  }
  function shuffle(list) {
    var a = list.slice();
    for (var i = a.length - 1; i > 0; i--) {
      var j = randomInt(i + 1);
      var t = a[i]; a[i] = a[j]; a[j] = t;
    }
    return a;
  }
  function uid(prefix) {
    var s = '';
    for (var i = 0; i < 3; i++) s += rand32().toString(36);
    return (prefix || '') + Date.now().toString(36) + s.slice(0, 10);
  }

  // ---------- the stored data ----------
  function defaultSettings() {
    return {
      siteName: 'Testing site',
      windowStart: '07:30',
      windowEnd: '08:30',
      workdays: [1, 2, 3, 4, 5],
      defaultFreq: 4,
      method: 'weighted',
      fixedCount: 5,
      groupCount: 1,
      showLabels: true,
      theme: 'auto',
      pin: null,
      lockMinutes: 2,
      handoff: ''
    };
  }
  function blank() {
    return { v: FORMAT, settings: defaultSettings(), clients: [], draws: [], logs: [], savedAt: null, backedUpAt: null };
  }
  function normalize(d) {
    var b = blank();
    if (!d || typeof d !== 'object') return b;
    var s = Object.assign(defaultSettings(), d.settings || {});
    if (!Array.isArray(s.workdays) || !s.workdays.length) s.workdays = [1, 2, 3, 4, 5];
    s.workdays = s.workdays.map(Number).filter(function (x) { return x >= 0 && x <= 6; });
    if (!s.workdays.length) s.workdays = [1, 2, 3, 4, 5];
    b.settings = s;
    b.clients = Array.isArray(d.clients) ? d.clients.filter(function (c) { return c && c.id && c.code; }).map(normClient) : [];
    b.draws = Array.isArray(d.draws) ? d.draws.filter(function (x) { return x && x.id && x.date; }) : [];
    b.logs = Array.isArray(d.logs) ? d.logs.filter(function (x) { return x && x.id && x.date && x.cid; }) : [];
    b.savedAt = d.savedAt || null;
    b.backedUpAt = d.backedUpAt || null;
    return b;
  }
  function normClient(c) {
    return {
      id: String(c.id),
      code: String(c.code || '').trim(),
      label: String(c.label || '').trim(),
      state: c.state === 'MO' ? 'MO' : 'KS',
      freq: clampFreq(c.freq),
      group: String(c.group || '').trim(),
      officer: String(c.officer || '').trim(),
      status: STATUSES[c.status] ? c.status : 'active',
      started: isDate(c.started) ? c.started : '',
      notes: String(c.notes || ''),
      practice: !!c.practice,
      created: c.created || new Date().toISOString(),
      updated: c.updated || c.created || new Date().toISOString()
    };
  }
  function clampFreq(f) {
    var n = Number(f);
    if (!isFinite(n) || n < 0) return 4;
    return Math.min(31, Math.round(n * 10) / 10);
  }

  function clientById(data, id) {
    for (var i = 0; i < data.clients.length; i++) if (data.clients[i].id === id) return data.clients[i];
    return null;
  }
  function codeTaken(data, code, exceptId) {
    var k = String(code || '').trim().toLowerCase();
    return data.clients.some(function (c) { return c.id !== exceptId && c.code.toLowerCase() === k; });
  }

  // ---------- testing log ----------
  function logsFor(data, date) {
    return data.logs.filter(function (l) { return l.date === date && !l.void; });
  }
  function addLog(data, date, client, source, drawId) {
    var l = {
      id: uid('l'),
      date: date,
      cid: client.id,
      code: client.code,
      state: client.state,
      source: source || 'added',
      drawId: drawId || null,
      outcome: 'pending',
      time: '',
      specimen: '',
      result: '',
      notes: '',
      created: new Date().toISOString(),
      updated: new Date().toISOString()
    };
    data.logs.push(l);
    return l;
  }
  function lastTested(data, cid, beforeDate) {
    var best = '';
    data.logs.forEach(function (l) {
      if (l.cid === cid && !l.void && l.outcome === 'collected' && (!beforeDate || l.date < beforeDate) && l.date > best) best = l.date;
    });
    return best;
  }
  function clientHistory(data, cid) {
    return data.logs.filter(function (l) { return l.cid === cid && !l.void; }).sort(function (a, b) {
      return a.date < b.date ? 1 : a.date > b.date ? -1 : 0;
    });
  }

  // ---------- random draw ----------
  // scope: 'all', 'KS' or 'MO'
  function eligible(data, date, scope) {
    var already = {};
    logsFor(data, date).forEach(function (l) { already[l.cid] = true; });
    return data.clients.filter(function (c) {
      if (c.status !== 'active') return false;
      if (scope && scope !== 'all' && c.state !== scope) return false;
      if (c.started && c.started > date) return false;
      if (already[c.id]) return false;
      return true;
    }).sort(function (a, b) { return a.code.localeCompare(b.code, undefined, { numeric: true }); });
  }
  function chance(client, date, workdays) {
    return Math.min(1, client.freq / workdaysInMonth(date, workdays));
  }
  function groupsOf(clients) {
    var seen = {}, out = [];
    clients.forEach(function (c) {
      var g = c.group;
      if (g && !seen[g.toLowerCase()]) { seen[g.toLowerCase()] = true; out.push(g); }
    });
    return out.sort(function (a, b) { return a.localeCompare(b, undefined, { numeric: true }); });
  }
  function expectedCount(data, date, scope) {
    var sum = 0;
    eligible(data, date, scope).forEach(function (c) { sum += chance(c, date, data.settings.workdays); });
    return sum;
  }
  // Works out who is called in. Every pick comes from the device's secure random source.
  //   weighted: each person is picked on their own, with a chance of (tests a month) / (testing days that month)
  //   count:    exactly N people, every person equally likely
  //   group:    N groups (colors or phases) are picked; everyone active in those groups is called
  function runDraw(data, opts) {
    var date = opts.date, scope = opts.scope || 'all', method = opts.method || 'weighted';
    var pool = eligible(data, date, scope);
    var wd = data.settings.workdays;
    var picked = [], groups = [], rolls = {};
    if (method === 'weighted') {
      pool.forEach(function (c) {
        var p = chance(c, date, wd);
        var r = random();
        rolls[c.id] = Math.round(r * 10000) / 10000;
        if (r < p) picked.push(c);
      });
    } else if (method === 'count') {
      var n = Math.max(0, Math.min(pool.length, Math.floor(Number(opts.count) || 0)));
      picked = shuffle(pool).slice(0, n);
    } else if (method === 'group') {
      var all = groupsOf(pool);
      var k = Math.max(0, Math.min(all.length, Math.floor(Number(opts.groupCount) || 0)));
      groups = shuffle(all).slice(0, k);
      var lower = groups.map(function (g) { return g.toLowerCase(); });
      picked = pool.filter(function (c) { return c.group && lower.indexOf(c.group.toLowerCase()) >= 0; });
    }
    picked.sort(function (a, b) { return a.code.localeCompare(b.code, undefined, { numeric: true }); });
    return {
      id: uid('d'),
      date: date,
      at: new Date().toISOString(),
      method: method,
      scope: scope,
      count: method === 'count' ? Number(opts.count) || 0 : null,
      groupCount: method === 'group' ? Number(opts.groupCount) || 0 : null,
      groups: groups,
      testingDays: workdaysInMonth(date, wd),
      pool: pool.map(function (c) {
        var row = { cid: c.id, code: c.code, state: c.state, freq: c.freq, group: c.group };
        if (method === 'weighted') { row.chance = Math.round(chance(c, date, wd) * 10000) / 10000; row.roll = rolls[c.id]; }
        return row;
      }),
      picked: picked.map(function (c) { return c.id; }),
      pickedCodes: picked.map(function (c) { return c.code; }),
      replaced: false,
      replacedBy: null,
      replaceReason: '',
      practice: pool.length > 0 && pool.every(function (c) { return c.practice; })
    };
  }
  // Runs a draw and saves it at once, so a draw can never be quietly run again until it looks right.
  // Every earlier draw stays in the record. When an earlier draw for the same day is redone, it is marked
  // replaced (with the reason), and its people who were only called (not yet tested) come off the day's list
  // before the new draw runs. People it already tested stay on the list and are left out of the new pool.
  function drawAndSave(data, opts, replaceIds, reason) {
    var now = new Date().toISOString();
    (replaceIds || []).forEach(function (rid) {
      data.logs.forEach(function (l) {
        if (l.drawId === rid && l.outcome === 'pending' && !l.void) {
          l.void = true;
          l.voidReason = 'Draw redone: ' + (reason || '');
          l.updated = now;
        }
      });
    });
    var draw = runDraw(data, opts);
    (replaceIds || []).forEach(function (rid) {
      data.draws.forEach(function (d) {
        if (d.id === rid) { d.replaced = true; d.replacedBy = draw.id; d.replaceReason = reason || ''; }
      });
    });
    if (replaceIds && replaceIds.length) draw.replaces = replaceIds.slice();
    data.draws.push(draw);
    draw.picked.forEach(function (cid) {
      var c = clientById(data, cid);
      if (c) addLog(data, draw.date, c, 'draw', draw.id);
    });
    return draw;
  }
  function activeDraws(data, date) {
    return data.draws.filter(function (d) { return d.date === date && !d.replaced; });
  }
  function overlapping(data, date, scope) {
    return activeDraws(data, date).filter(function (d) {
      return d.scope === 'all' || scope === 'all' || d.scope === scope;
    });
  }

  // ---------- summaries ----------
  function inRange(l, from, to) { return (!from || l.date >= from) && (!to || l.date <= to); }
  function summarize(data, from, to, scope) {
    var out = { total: 0, byOutcome: {}, byResult: {}, byState: { KS: blank0(), MO: blank0() }, days: {} };
    function blank0() { var o = { total: 0 }; OUTCOME_ORDER.forEach(function (k) { o[k] = 0; }); return o; }
    OUTCOME_ORDER.forEach(function (k) { out.byOutcome[k] = 0; });
    RESULT_ORDER.forEach(function (k) { out.byResult[k] = 0; });
    data.logs.forEach(function (l) {
      if (l.void || !inRange(l, from, to)) return;
      if (scope && scope !== 'all' && l.state !== scope) return;
      out.total++;
      out.byOutcome[l.outcome] = (out.byOutcome[l.outcome] || 0) + 1;
      var st = out.byState[l.state] || (out.byState[l.state] = blank0());
      st.total++;
      st[l.outcome] = (st[l.outcome] || 0) + 1;
      if (l.outcome === 'collected') {
        var r = l.result || 'waiting';
        out.byResult[r] = (out.byResult[r] || 0) + 1;
      }
      out.days[l.date] = true;
    });
    out.dayCount = Object.keys(out.days).length;
    return out;
  }
  function waitingOnLab(data) {
    return data.logs.filter(function (l) { return !l.void && l.outcome === 'collected' && (!l.result || l.result === 'waiting'); });
  }

  // ---------- files ----------
  function csvCell(v) {
    var s = v == null ? '' : String(v);
    // keep spreadsheet apps from treating a cell as a formula
    if (/^[=+\-@\t\r]/.test(s)) s = "'" + s;
    if (/[",\n\r]/.test(s)) s = '"' + s.replace(/"/g, '""') + '"';
    return s;
  }
  function csv(rows) {
    return rows.map(function (r) { return r.map(csvCell).join(','); }).join('\r\n') + '\r\n';
  }
  function logCsv(data, from, to, scope, withLabels) {
    var head = ['Date', 'Client ID'];
    if (withLabels) head.push('Initials or name');
    head = head.concat(['State', 'How called', 'Outcome', 'Time', 'Specimen ID', 'Lab result', 'Notes']);
    var rows = [head];
    data.logs.filter(function (l) {
      return !l.void && inRange(l, from, to) && (!scope || scope === 'all' || l.state === scope);
    }).sort(function (a, b) {
      return a.date < b.date ? -1 : a.date > b.date ? 1 : a.code.localeCompare(b.code, undefined, { numeric: true });
    }).forEach(function (l) {
      var c = clientById(data, l.cid);
      var r = [l.date, c ? c.code : l.code];
      if (withLabels) r.push(c ? c.label : '');
      r = r.concat([
        l.state,
        l.source === 'draw' ? 'Random draw' : 'Added by hand',
        (OUTCOMES[l.outcome] || {}).label || l.outcome,
        l.time ? clock(l.time) : '',
        l.specimen || '',
        l.outcome === 'collected' ? ((RESULTS[l.result || 'waiting'] || {}).label || '') : '',
        l.notes || ''
      ]);
      rows.push(r);
    });
    return csv(rows);
  }
  function drawCsv(data, draw) {
    var rows = [['Draw date', draw.date], ['Run at', draw.at], ['Method', methodLabel(draw)], ['Clients', scopeLabel(draw.scope)],
      ['In the pool', draw.pool.length], ['Called in', draw.picked.length]];
    if (draw.replaced) rows.push(['Replaced', 'Yes: ' + (draw.replaceReason || '')]);
    rows.push([]);
    var head = ['Client ID', 'State', 'Tests a month', 'Group'];
    if (draw.method === 'weighted') head = head.concat(['Chance', 'Random number']);
    head.push('Called in');
    rows.push(head);
    draw.pool.forEach(function (p) {
      var r = [p.code, p.state, p.freq, p.group || ''];
      if (draw.method === 'weighted') r = r.concat([p.chance, p.roll]);
      r.push(draw.picked.indexOf(p.cid) >= 0 ? 'Yes' : '');
      rows.push(r);
    });
    return csv(rows);
  }
  function methodLabel(d) {
    if (d.method === 'count') return 'Set number (' + d.count + ')';
    if (d.method === 'group') return 'By group (' + d.groupCount + ' group' + (d.groupCount === 1 ? '' : 's') + (d.groups && d.groups.length ? ': ' + d.groups.join(', ') : '') + ')';
    return 'By how often each person tests';
  }
  function scopeLabel(s) { return s === 'KS' ? 'Kansas only' : s === 'MO' ? 'Missouri only' : 'Kansas and Missouri'; }

  function backup(data) {
    return JSON.stringify({ app: APP, format: FORMAT, exported: new Date().toISOString(), data: data }, null, 1);
  }
  // reads a backup file; throws an Error with a plain message when it isn't one
  function readBackup(text) {
    var o;
    try { o = JSON.parse(text); } catch (e) { throw new Error("That file isn't a UA Desk backup."); }
    if (!o || o.app !== APP || !o.data) throw new Error("That file isn't a UA Desk backup.");
    if (Number(o.format) > FORMAT) throw new Error('That backup came from a newer version. Update this app first.');
    var d = normalize(o.data);
    return { data: d, exported: o.exported || null };
  }

  // "ID, initials, state, tests a month, group" per line; only the ID is needed
  function parseClientLines(text, defaults) {
    var out = [], errors = [];
    String(text || '').split(/\r?\n/).forEach(function (line, i) {
      var raw = line.trim();
      if (!raw) return;
      var parts = raw.split(/\t|,/).map(function (s) { return s.trim(); });
      if (i === 0 && /^(client\s*)?id$/i.test(parts[0])) return; // header row
      var code = parts[0];
      if (!code) { errors.push('Line ' + (i + 1) + ' has no client ID.'); return; }
      var st = (defaults && defaults.state) || 'KS', label = '', freq = (defaults && defaults.freq) || 4, group = '';
      parts.slice(1).forEach(function (p) {
        if (!p) return;
        if (/^(ks|kansas)$/i.test(p)) st = 'KS';
        else if (/^(mo|missouri)$/i.test(p)) st = 'MO';
        else if (/^\d+(\.\d+)?$/.test(p)) freq = Number(p);
        else if (!label) label = p;
        else if (!group) group = p;
      });
      out.push({ code: code, label: label, state: st, freq: freq, group: group });
    });
    return { rows: out, errors: errors };
  }

  // practice people, clearly marked, for trying the app before real use
  function practiceClients() {
    var list = [];
    var groups = ['Blue', 'Green', 'Red', 'Yellow'];
    for (var i = 1; i <= 12; i++) list.push({ code: 'PRACTICE-KS-' + pad(i), label: 'KS ' + i, state: 'KS', freq: [2, 4, 4, 6][i % 4], group: groups[i % 4] });
    for (var j = 1; j <= 10; j++) list.push({ code: 'PRACTICE-MO-' + pad(j), label: 'MO ' + j, state: 'MO', freq: [2, 4, 6, 8][j % 4], group: groups[(j + 1) % 4] });
    return list.map(function (c) {
      return normClient({ id: uid('c'), code: c.code, label: c.label, state: c.state, freq: c.freq, group: c.group, status: 'active', practice: true });
    });
  }
  function clearPractice(data) {
    var ids = {};
    data.clients.forEach(function (c) { if (c.practice) ids[c.id] = true; });
    data.clients = data.clients.filter(function (c) { return !c.practice; });
    data.logs = data.logs.filter(function (l) { return !ids[l.cid]; });
    data.draws = data.draws.filter(function (d) { return !d.practice; });
  }

  var api = {
    OUTCOMES: OUTCOMES, OUTCOME_ORDER: OUTCOME_ORDER, RESULTS: RESULTS, RESULT_ORDER: RESULT_ORDER, STATUSES: STATUSES,
    DAY_NAMES: DAY_NAMES,
    ymd: ymd, today: today, parse: parse, isDate: isDate, addDays: addDays, weekday: weekday, isWorkday: isWorkday,
    nextWorkday: nextWorkday, workdaysInMonth: workdaysInMonth, longDate: longDate, shortDate: shortDate,
    monthLabel: monthLabel, monthStart: monthStart, monthEnd: monthEnd, clock: clock, nowTime: nowTime,
    random: random, randomInt: randomInt, shuffle: shuffle, uid: uid,
    blank: blank, normalize: normalize, normClient: normClient, clampFreq: clampFreq,
    clientById: clientById, codeTaken: codeTaken,
    logsFor: logsFor, addLog: addLog, lastTested: lastTested, clientHistory: clientHistory,
    eligible: eligible, chance: chance, groupsOf: groupsOf, expectedCount: expectedCount,
    runDraw: runDraw, drawAndSave: drawAndSave, activeDraws: activeDraws, overlapping: overlapping,
    summarize: summarize, waitingOnLab: waitingOnLab,
    csv: csv, logCsv: logCsv, drawCsv: drawCsv, methodLabel: methodLabel, scopeLabel: scopeLabel,
    backup: backup, readBackup: readBackup, parseClientLines: parseClientLines,
    practiceClients: practiceClients, clearPractice: clearPractice
  };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.UACore = api;
})(typeof window !== 'undefined' ? window : globalThis);
