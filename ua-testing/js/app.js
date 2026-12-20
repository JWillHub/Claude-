/* UA Desk screens. Everything is kept in this device's own storage; nothing is sent anywhere. */
(function () {
  'use strict';
  var C = window.UACore;
  var KEY = 'uadesk.v1';
  var BUILD = '__BUILD__';
  var NATIVE = window.UANative || null;
  var $ = function (id) { return document.getElementById(id); };

  // ---------------- storage ----------------
  function load() {
    var raw = null;
    try { raw = localStorage.getItem(KEY); } catch (e) {}
    if (!raw) return C.blank();
    try { return C.normalize(JSON.parse(raw)); }
    catch (e) {
      try { localStorage.setItem(KEY + '.unreadable.' + Date.now(), raw); } catch (_) {}
      return C.blank();
    }
  }
  var data = load();
  var saveFailed = false;
  function save() {
    data.savedAt = new Date().toISOString();
    try { localStorage.setItem(KEY, JSON.stringify(data)); saveFailed = false; }
    catch (e) {
      saveFailed = true;
      toast("Couldn't save: this device's storage is full. Save a backup file now.", 6000);
    }
  }
  if (!NATIVE && navigator.storage && navigator.storage.persist) {
    try { navigator.storage.persist().catch(function () {}); } catch (e) {}
  }

  // ---------------- screen state ----------------
  var T = C.today();
  var ui = {
    tab: 'today',
    day: T,
    clients: { state: 'all', status: 'active', q: '' },
    hist: { period: 'month', from: C.monthStart(T), to: C.monthEnd(T), state: 'all', outcome: 'all', q: '', limit: 200 },
    draw: { date: T, scope: 'all', last: null, reason: '' },
    drawsShown: 15
  };

  // ---------------- small helpers ----------------
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (ch) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch];
    });
  }
  function S() { return data.settings; }
  function badge(st) { return '<span class="st ' + (st === 'MO' ? 'MO' : 'KS') + '">' + (st === 'MO' ? 'MO' : 'KS') + '</span>'; }
  function prac(c) { return c && c.practice ? '<span class="prac">PRACTICE</span>' : ''; }
  function label(c) { return c && S().showLabels && c.label ? c.label : ''; }
  function freqText(f) { return (Number(f) === 1 ? '1 test' : C.clampFreq(f) + ' tests') + ' a month'; }
  function tag(tone, text) { return '<span class="tag ' + tone + '">' + esc(text) + '</span>'; }
  function outcomeTag(l) {
    var o = C.OUTCOMES[l.outcome] || C.OUTCOMES.pending;
    return tag(o.tone, o.short);
  }
  function resultTag(l) {
    if (l.outcome !== 'collected') return '';
    var r = C.RESULTS[l.result || 'waiting'];
    return tag(r.tone, r.label);
  }
  function when(iso) {
    if (!iso) return '';
    var d = new Date(iso);
    return C.shortDate(C.ymd(d)) + ', ' + C.clock(C.nowTime(d));
  }
  function plural(n, one, many) { return n + ' ' + (n === 1 ? one : (many || one + 's')); }
  function byCode(a, b) { return a.code.localeCompare(b.code, undefined, { numeric: true }); }
  function dayKicker(d) {
    var t = C.today();
    if (d === t) return 'Today';
    if (d === C.addDays(t, 1)) return 'Tomorrow';
    if (d === C.addDays(t, -1)) return 'Yesterday';
    return d < t ? 'Past day' : 'Coming up';
  }
  function hasPractice() { return data.clients.some(function (c) { return c.practice; }); }

  var toastTimer = null;
  function toast(msg, ms) {
    var t = $('toast');
    t.textContent = msg;
    t.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { t.hidden = true; }, ms || 2400);
  }

  function saveFile(name, mime, text) {
    if (NATIVE && NATIVE.saveFile) {
      return new Promise(function (res) {
        window.UANativeSaved = function (ok) { window.UANativeSaved = null; if (ok) toast('Saved'); res(!!ok); };
        try { NATIVE.saveFile(name, mime, text); } catch (e) { window.UANativeSaved = null; res(false); }
      });
    }
    try {
      var blob = new Blob([text], { type: mime });
      var url = URL.createObjectURL(blob);
      var a = document.createElement('a');
      a.href = url; a.download = name; a.rel = 'noopener';
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(function () { URL.revokeObjectURL(url); }, 4000);
      toast('Saved to your downloads');
      return Promise.resolve(true);
    } catch (e) {
      toast("Couldn't save the file on this device.");
      return Promise.resolve(false);
    }
  }
  function fileStamp() { return C.today() + '-' + C.nowTime().replace(':', ''); }
  function copyText(text) {
    function fallback() {
      var ta = document.createElement('textarea');
      ta.value = text; ta.setAttribute('readonly', '');
      ta.style.position = 'fixed'; ta.style.opacity = '0';
      document.body.appendChild(ta); ta.select();
      var ok = false;
      try { ok = document.execCommand('copy'); } catch (e) {}
      ta.remove();
      toast(ok ? 'Copied' : "Couldn't copy on this device");
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { toast('Copied'); }, fallback);
    } else fallback();
  }

  // ---------------- theme ----------------
  var media = window.matchMedia ? window.matchMedia('(prefers-color-scheme: light)') : null;
  function applyTheme() {
    var t = S().theme;
    var look = t === 'light' || t === 'dark' ? t : (media && media.matches ? 'light' : 'dark');
    document.documentElement.setAttribute('data-theme', look);
    var meta = document.querySelector('meta[name=theme-color]');
    if (meta) meta.setAttribute('content', look === 'light' ? '#F4F6F8' : '#0B0D10');
    if (NATIVE && NATIVE.setBars) { try { NATIVE.setBars(look === 'light'); } catch (e) {} }
  }
  if (media && media.addEventListener) media.addEventListener('change', applyTheme);

  // ---------------- render ----------------
  function render() {
    var el = $('screen');
    var keep = el.dataset.tab === ui.tab ? el.scrollTop : 0;
    el.dataset.tab = ui.tab;
    el.innerHTML = ({ today: vToday, draw: vDraw, clients: vClients, history: vHistory, settings: vSettings })[ui.tab]();
    el.scrollTop = keep;
    Array.prototype.forEach.call(document.querySelectorAll('#tabs button'), function (b) {
      b.classList.toggle('on', b.dataset.tab === ui.tab);
    });
  }
  function go(tab) {
    if (ui.tab !== tab) { ui.tab = tab; $('screen').dataset.tab = ''; }
    render();
  }

  // ======== TODAY ========
  function vToday() {
    var d = ui.day, t = C.today();
    var logs = C.logsFor(data, d).sort(function (a, b) {
      var pa = a.outcome === 'pending' ? 0 : 1, pb = b.outcome === 'pending' ? 0 : 1;
      return pa - pb || byCode(a, b);
    });
    var sum = { called: logs.length, collected: 0, missed: 0, waiting: 0 };
    logs.forEach(function (l) {
      if (l.outcome === 'collected') sum.collected++;
      else if (l.outcome === 'noshow' || l.outcome === 'refused') sum.missed++;
      else if (l.outcome === 'pending') sum.waiting++;
    });
    var workday = C.isWorkday(d, S().workdays);
    var open = false;
    if (d === t) { var n = C.nowTime(); open = n >= S().windowStart && n < S().windowEnd; }
    var draws = C.activeDraws(data, d);
    var h = '';
    h += '<div class="hd"><div class="grow"><div class="kicker' + (d === t ? ' on' : '') + '">' + esc(dayKicker(d)) + '</div>' +
      '<h1 class="tap" data-act="pickDay">' + esc(C.longDate(d)) + '</h1>' +
      '<input type="date" class="datejump" id="dayjump" data-ch="dayJump" value="' + d + '" aria-label="Pick a day"></div>' +
      '<button class="iconbtn" data-act="dayStep" data-v="-1" aria-label="Previous day"><svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg></button>' +
      '<button class="iconbtn" data-act="dayStep" data-v="1" aria-label="Next day"><svg viewBox="0 0 24 24"><path d="M9 5l7 7-7 7"/></svg></button></div>';
    h += '<div class="window"><span class="dot' + (open ? ' open' : '') + '"></span><span>' +
      (workday ? 'Collection window <b>' + esc(C.clock(S().windowStart)) + ' to ' + esc(C.clock(S().windowEnd)) + '</b>' + (open ? ' · open now' : '') : 'Not a testing day') +
      '</span>' + (d !== t ? '<button class="btn sm ghost" data-act="dayToday" style="margin-left:auto">Back to today</button>' : '') + '</div>';
    if (hasPractice()) h += '<div class="note" style="margin:0 0 12px">Practice data is loaded. Clear it in Settings before you use real client information.</div>';
    h += '<div class="stats">' +
      '<div class="stat"><b>' + sum.called + '</b><span>Called in</span></div>' +
      '<div class="stat good"><b>' + sum.collected + '</b><span>Collected</span></div>' +
      '<div class="stat bad"><b>' + sum.missed + '</b><span>Missed</span></div>' +
      '<div class="stat wait"><b>' + sum.waiting + '</b><span>Not marked</span></div></div>';

    if (!data.clients.length) {
      h += '<div class="card"><div class="list-empty">No clients yet.<br>Add your clients first, then run the random draw to see who is called in.' +
        '<div class="btns"><button class="btn primary" data-act="tab" data-v="clients">Add clients</button></div></div></div>';
      return h + footNote();
    }
    if (!draws.length && workday) {
      h += '<div class="card pad"><div style="font-weight:800">No draw has been run for this day.</div>' +
        '<div class="sub">Run it to pick who is called in to test.</div>' +
        '<div class="btns"><button class="btn primary" data-act="drawFor" data-v="' + d + '">Run the draw for ' + esc(dayKicker(d) === 'Today' ? 'today' : C.shortDate(d)) + '</button></div></div>';
    }
    h += '<h2>Called in' + (draws.length ? ' · ' + draws.map(function (x) { return 'drawn ' + C.clock(C.nowTime(new Date(x.at))); }).join(', ') : '') + '</h2>';
    if (!logs.length) {
      h += '<div class="card"><div class="list-empty">' + (draws.length ? 'The draw picked nobody for this day.' : 'Nobody is on the list for this day yet.') + '</div></div>';
    } else {
      h += '<div class="card">' + logs.map(todayRow).join('') + '</div>';
    }
    h += '<div class="btns"><button class="btn ghost" data-act="addToDay">+ Add someone to this day</button>' +
      (logs.length ? '<button class="btn ghost" data-act="copyDay">Copy the list</button>' : '') + '</div>';
    var w = C.waitingOnLab(data).length;
    if (w) {
      h += '<div class="card" style="margin-top:14px"><button class="row" data-act="labWaiting"><div class="main"><div class="t">' +
        plural(w, 'result') + ' waiting on the lab</div><div class="s">Tap to see them and mark results as they come back</div></div><span class="chev">›</span></button></div>';
    }
    return h + footNote();
  }
  function todayRow(l) {
    var c = C.clientById(data, l.cid);
    var code = c ? c.code : l.code;
    var sub = [];
    if (label(c)) sub.push(esc(label(c)));
    if (l.source === 'added') sub.push('Added by hand');
    if (l.outcome !== 'pending') {
      if (l.time) sub.push(esc(C.clock(l.time)));
      if (l.outcome === 'collected') sub.push('Lab: ' + esc(C.RESULTS[l.result || 'waiting'].label));
    }
    var right = l.outcome === 'pending'
      ? '<div class="quick"><button class="qb good" data-act="quick" data-id="' + l.id + '" data-v="collected">Collected</button>' +
        '<button class="qb bad" data-act="quick" data-id="' + l.id + '" data-v="noshow">No-show</button>' +
        '<button class="qb more" data-act="openLog" data-id="' + l.id + '" aria-label="More">⋯</button></div>'
      : outcomeTag(l);
    return '<div class="row">' + badge(l.state) +
      '<button class="main" data-act="openLog" data-id="' + l.id + '" style="text-align:left"><div class="t">' + esc(code) + prac(c) + '</div>' +
      '<div class="s">' + (sub.join(' · ') || 'Not marked yet') + '</div></button>' + right + '</div>';
  }
  function footNote() {
    return '<div class="foot-note">Everything stays on this device. Nothing is sent anywhere.</div>';
  }

  // ======== LOG ENTRY SHEET ========
  function logById(id) { for (var i = 0; i < data.logs.length; i++) if (data.logs[i].id === id) return data.logs[i]; return null; }
  function openLog(id) {
    var l = logById(id);
    if (!l) return;
    sheet(function () { return vLog(id); });
  }
  function vLog(id) {
    var l = logById(id);
    if (!l) return '';
    var c = C.clientById(data, l.cid);
    var h = '<div class="shd"><div class="grow"><div class="kicker">' + esc(C.longDate(l.date)) + '</div><h3>' + esc(c ? c.code : l.code) + ' ' + badge(l.state) + '</h3>' +
      (label(c) ? '<div class="sub">' + esc(label(c)) + '</div>' : '') + '</div><button class="btn sm" data-act="closeSheet">Done</button></div>';
    h += '<div class="field"><span class="lbl">What happened</span><div class="opts">' + C.OUTCOME_ORDER.map(function (k) {
      var o = C.OUTCOMES[k];
      return '<button class="opt ' + o.tone + (l.outcome === k ? ' on' : '') + '" data-act="setOutcome" data-id="' + l.id + '" data-v="' + k + '">' + esc(k === 'pending' ? 'Not marked' : o.label) + '</button>';
    }).join('') + '</div></div>';
    if (l.outcome !== 'pending') {
      h += '<div class="field two"><div><label for="lt">Time</label><input type="time" id="lt" data-in="logField" data-f="time" data-id="' + l.id + '" value="' + esc(l.time) + '"></div>' +
        (l.outcome === 'collected' ? '<div><label for="ls">Specimen ID</label><input id="ls" data-in="logField" data-f="specimen" data-id="' + l.id + '" value="' + esc(l.specimen) + '" autocomplete="off" placeholder="From the label"></div>' : '<div></div>') + '</div>';
    }
    if (l.outcome === 'collected') {
      h += '<div class="field"><span class="lbl">Lab result</span><div class="opts">' + C.RESULT_ORDER.map(function (k) {
        var r = C.RESULTS[k];
        var on = (l.result || 'waiting') === k;
        return '<button class="opt ' + r.tone + (on ? ' on' : '') + '" data-act="setResult" data-id="' + l.id + '" data-v="' + k + '">' + esc(r.label) + '</button>';
      }).join('') + '</div></div>';
    }
    h += '<div class="field"><label for="ln">Notes</label><textarea id="ln" data-in="logField" data-f="notes" data-id="' + l.id + '" placeholder="Optional">' + esc(l.notes) + '</textarea></div>';
    var how = 'Added by hand';
    if (l.source === 'draw') {
      var dr = data.draws.filter(function (x) { return x.id === l.drawId; })[0];
      how = 'Random draw' + (dr ? ', run ' + when(dr.at) : '');
    }
    h += '<div class="hint">' + esc(how) + (l.updated ? ' · Last changed ' + esc(when(l.updated)) : '') + '</div>';
    h += '<div class="btns"><button class="btn danger" data-act="removeLog" data-id="' + l.id + '">Take off this day</button></div>';
    return h;
  }

  // ======== ADD TO DAY ========
  function vAddToDay() {
    var on = {};
    C.logsFor(data, ui.day).forEach(function (l) { on[l.cid] = true; });
    var h = '<div class="shd"><div class="grow"><div class="kicker">' + esc(C.longDate(ui.day)) + '</div><h3>Add someone</h3></div><button class="btn sm" data-act="closeSheet">Close</button></div>' +
      '<div class="sub" style="margin-bottom:12px">For a walk-in, a make-up test or an officer\'s request.</div>' +
      '<input class="search" type="search" placeholder="Search by ID' + (S().showLabels ? ' or initials' : '') + '" data-in="addSearch" id="addq" autocomplete="off">' +
      '<div class="card" id="addlist">' + addList('', on) + '</div>' +
      '<div class="btns"><button class="btn ghost" data-act="newClient" data-v="forDay">+ New client</button></div>';
    return h;
  }
  function addList(q, on) {
    if (!on) { on = {}; C.logsFor(data, ui.day).forEach(function (l) { on[l.cid] = true; }); }
    q = (q || '').trim().toLowerCase();
    var list = data.clients.filter(function (c) {
      if (c.status === 'closed' || on[c.id]) return false;
      return !q || c.code.toLowerCase().indexOf(q) >= 0 || (S().showLabels && c.label.toLowerCase().indexOf(q) >= 0);
    }).sort(byCode).slice(0, 80);
    if (!list.length) return '<div class="list-empty">Nobody matches.</div>';
    return list.map(function (c) {
      return '<button class="row" data-act="addThis" data-id="' + c.id + '">' + badge(c.state) + '<div class="main"><div class="t">' + esc(c.code) + prac(c) + '</div><div class="s">' +
        [label(c), c.status === 'hold' ? 'On hold' : '', freqText(c.freq)].filter(Boolean).map(esc).join(' · ') + '</div></div><span class="chev">+</span></button>';
    }).join('');
  }

  // ======== DRAW ========
  function vDraw() {
    var st = ui.draw, s = S();
    var pool = C.eligible(data, st.date, st.scope);
    var groups = C.groupsOf(pool);
    var overlap = C.overlapping(data, st.date, st.scope);
    var h = '<div class="hd"><div class="grow"><div class="kicker">Random draw</div><h1>Who\'s called in</h1></div></div>';
    if (st.last) h += drawResult(st.last);
    h += '<div class="card pad">';
    h += '<div class="field" style="margin-top:0"><label for="dd">Day</label><input type="date" id="dd" data-ch="drawDate" value="' + st.date + '"></div>';
    h += '<div class="chips" style="margin:8px 0 0"><button class="chip' + (st.date === C.today() ? ' on' : '') + '" data-act="drawDay" data-v="today">Today</button>' +
      '<button class="chip' + (st.date === C.nextWorkday(C.today(), s.workdays) ? ' on' : '') + '" data-act="drawDay" data-v="next">Next testing day</button></div>';
    if (!C.isWorkday(st.date, s.workdays)) h += '<div class="note">' + esc(C.DAY_NAMES[C.weekday(st.date)]) + ' isn\'t set as a testing day. You can still run a draw for it.</div>';
    h += '<div class="field"><span class="lbl">Clients</span><div class="seg">' +
      [['all', 'Both'], ['KS', 'Kansas'], ['MO', 'Missouri']].map(function (o) {
        return '<button class="' + (st.scope === o[0] ? 'on' : '') + '" data-act="drawScope" data-v="' + o[0] + '">' + o[1] + '</button>';
      }).join('') + '</div></div>';
    h += '<div class="field"><span class="lbl">How to pick</span><div class="seg">' +
      [['weighted', 'By frequency'], ['count', 'Set number'], ['group', 'By group']].map(function (o) {
        return '<button class="' + (s.method === o[0] ? 'on' : '') + '" data-act="drawMethod" data-v="' + o[0] + '">' + o[1] + '</button>';
      }).join('') + '</div>';
    if (s.method === 'weighted') {
      var exp = C.expectedCount(data, st.date, st.scope);
      h += '<div class="hint">Each person\'s chance follows their tests a month. Someone at 4 a month, with ' + C.workdaysInMonth(st.date, s.workdays) +
        ' testing days this month, has about a ' + Math.round(Math.min(1, 4 / C.workdaysInMonth(st.date, s.workdays)) * 100) + '% chance each day. The number called changes from day to day.</div>';
      h += '<div class="kv" style="margin-top:10px"><span>Likely to be called</span><b>about ' + (Math.round(exp * 10) / 10) + '</b></div>';
    } else if (s.method === 'count') {
      h += '<div class="hint">Picks exactly this many people. Everyone in the pool has the same chance.</div>' +
        '<div class="field"><label for="dc">How many to call in</label><input type="number" id="dc" inputmode="numeric" min="1" max="' + Math.max(1, pool.length) + '" data-ch="drawCount" value="' + esc(s.fixedCount) + '"></div>';
    } else {
      h += '<div class="hint">Picks groups at random (such as colors or phases). Everyone active in a picked group is called in. Set each client\'s group on their page.</div>';
      if (groups.length) {
        h += '<div class="field"><label for="dg">How many groups to pick</label><input type="number" id="dg" inputmode="numeric" min="1" max="' + groups.length + '" data-ch="drawGroups" value="' + esc(s.groupCount) + '"></div>';
        h += '<div class="hint">Groups in the pool: ' + groups.map(function (g) {
          var n = pool.filter(function (c) { return c.group.toLowerCase() === g.toLowerCase(); }).length;
          return esc(g) + ' (' + n + ')';
        }).join(', ') + '</div>';
      } else h += '<div class="note">No one in the pool has a group yet.</div>';
    }
    h += '</div>';
    h += '<div class="kv" style="margin-top:6px"><span>In the pool</span><b>' + plural(pool.length, 'active client') + '</b></div>';
    var onDay = C.logsFor(data, st.date).length;
    if (onDay) h += '<div class="hint">' + plural(onDay, 'person', 'people') + ' already on this day\'s list ' + (onDay === 1 ? 'is' : 'are') + ' left out of the pool.</div>';
    if (overlap.length) {
      var picked = overlap.reduce(function (n, d) { return n + d.picked.length; }, 0);
      h += '<div class="note">A draw for this day already ran ' + overlap.map(function (d) { return when(d.at); }).join(' and ') + ' (' + plural(picked, 'person', 'people') + ' called). ' +
        'Running it again keeps the first draw in the record, marked as replaced. People it called who aren\'t marked yet come off the list.</div>' +
        '<div class="field"><label for="dr">Why is it being redone?</label><input id="dr" data-in="drawReason" value="' + esc(st.reason) + '" placeholder="For example: wrong day picked" autocomplete="off"></div>';
    }
    var can = pool.length > 0 && (s.method !== 'group' || groups.length > 0) && (!overlap.length || st.reason.trim().length >= 3);
    h += '<div class="btns"><button class="btn primary wide" data-act="runDraw" id="runbtn"' + (can ? '' : ' disabled') + '>' + (overlap.length ? 'Redo the draw' : 'Run the draw') + '</button></div>';
    h += '<div class="hint">Every draw is saved as soon as it runs and can\'t be quietly run again. Picks use this device\'s secure random number source.</div>';
    h += '</div>';
    // record
    var all = data.draws.slice().sort(function (a, b) { return a.at < b.at ? 1 : -1; });
    h += '<h2>Draw record</h2>';
    if (!all.length) h += '<div class="card"><div class="list-empty">Draws you run show here, with who was in the pool and who was picked.</div></div>';
    else {
      h += '<div class="card">' + all.slice(0, ui.drawsShown).map(function (d) {
        return '<button class="row" data-act="openDraw" data-id="' + d.id + '"><div class="main"><div class="t">' + esc(C.shortDate(d.date)) + ' · ' + plural(d.picked.length, 'called', 'called') + '</div>' +
          '<div class="s">' + esc(C.scopeLabel(d.scope)) + ' · ' + esc(C.methodLabel(d)) + ' · run ' + esc(when(d.at)) + '</div></div>' +
          (d.replaced ? tag('muted', 'Replaced') : '') + '<span class="chev">›</span></button>';
      }).join('') + '</div>';
      if (all.length > ui.drawsShown) h += '<div class="btns"><button class="btn ghost" data-act="moreDraws">Show older draws</button></div>';
    }
    return h;
  }
  function drawResult(d) {
    var h = '<div class="card pad drawres" style="margin-bottom:14px;border-color:var(--accent)"><div class="kicker on">Draw for ' + esc(C.longDate(d.date)) + '</div>' +
      '<div style="display:flex;align-items:baseline;gap:10px;margin-top:6px"><span class="big">' + d.picked.length + '</span><span class="sub">called in, out of ' + d.pool.length + '</span></div>';
    if (d.groups && d.groups.length) h += '<div class="sub">Groups picked: <b>' + d.groups.map(esc).join(', ') + '</b></div>';
    if (d.picked.length) {
      h += '<div class="card" style="margin-top:12px">' + d.picked.map(function (cid) {
        var c = C.clientById(data, cid);
        return '<div class="callrow">' + badge(c ? c.state : 'KS') + '<b>' + esc(c ? c.code : '?') + '</b>' + (label(c) ? '<span class="sub" style="margin:0">' + esc(label(c)) + '</span>' : '') + '</div>';
      }).join('') + '</div>';
    }
    h += '<div class="btns"><button class="btn primary" data-act="drawOpenDay" data-v="' + d.date + '">Open the day\'s list</button>' +
      (d.picked.length ? '<button class="btn" data-act="copyDraw">Copy</button>' : '') + '</div></div>';
    return h;
  }
  function vDrawDetail(id) {
    var d = data.draws.filter(function (x) { return x.id === id; })[0];
    if (!d) return '';
    var h = '<div class="shd"><div class="grow"><div class="kicker">Draw record</div><h3>' + esc(C.longDate(d.date)) + '</h3></div><button class="btn sm" data-act="closeSheet">Close</button></div>';
    h += '<div class="card pad" style="margin-top:10px">' +
      kv('Run', when(d.at)) + kv('Clients', C.scopeLabel(d.scope)) + kv('How picked', C.methodLabel(d)) +
      (d.method === 'weighted' ? kv('Testing days that month', d.testingDays) : '') +
      kv('In the pool', d.pool.length) + kv('Called in', d.picked.length) +
      (d.replaced ? kv('Replaced', d.replaceReason || 'Yes') : '') + (d.replaces ? kv('Redo of an earlier draw', 'Yes') : '') + '</div>';
    if (d.replaced) {
      var by = data.draws.filter(function (x) { return x.id === d.replacedBy; })[0];
      if (by) h += '<div class="btns"><button class="btn ghost" data-act="openDraw" data-id="' + by.id + '">See the draw that replaced it</button></div>';
    }
    h += '<h2>Everyone in the pool</h2><div class="card">' + (d.pool.length ? d.pool.map(function (p) {
      var on = d.picked.indexOf(p.cid) >= 0;
      var extra = d.method === 'weighted' ? 'chance ' + Math.round(p.chance * 1000) / 10 + '% · number drawn ' + p.roll : (p.group ? 'group ' + p.group : '');
      return '<div class="callrow">' + badge(p.state) + '<div style="flex:1;min-width:0"><b>' + esc(p.code) + '</b><div class="sub" style="margin:0">' + esc(freqText(p.freq)) + (extra ? ' · ' + esc(extra) : '') + '</div></div>' +
        (on ? tag('wait', 'Called') : '') + '</div>';
    }).join('') : '<div class="list-empty">The pool was empty.</div>') + '</div>';
    if (d.method === 'weighted') h += '<div class="hint">A person is called when the number drawn for them is lower than their chance.</div>';
    h += '<div class="btns"><button class="btn" data-act="drawCsv" data-id="' + d.id + '">Save as a spreadsheet file</button></div>';
    return h;
  }
  function kv(k, v) { return '<div class="kv"><span>' + esc(k) + '</span><b>' + esc(v) + '</b></div>'; }

  // ======== CLIENTS ========
  function vClients() {
    var f = ui.clients;
    var counts = { KS: 0, MO: 0 };
    data.clients.forEach(function (c) { if (c.status === 'active') counts[c.state]++; });
    var h = '<div class="hd"><div class="grow"><div class="kicker">Clients</div><h1>' + (counts.KS + counts.MO) + ' active</h1>' +
      '<div class="sub">' + counts.KS + ' Kansas · ' + counts.MO + ' Missouri</div></div>' +
      '<button class="iconbtn" data-act="newClient" aria-label="Add a client"><svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg></button></div>';
    if (!data.clients.length) {
      h += '<div class="card"><div class="list-empty">No clients yet.<br>Use an ID number for each person rather than a name. Initials are optional.' +
        '<div class="btns"><button class="btn primary" data-act="newClient">Add a client</button></div>' +
        '<div class="btns"><button class="btn" data-act="pasteList">Paste a list</button><button class="btn" data-act="loadPractice">Try practice data</button></div></div></div>';
      return h + footNote();
    }
    h += '<input class="search" type="search" placeholder="Search by ID' + (S().showLabels ? ', initials' : '') + ' or group" data-in="clientSearch" value="' + esc(f.q) + '" autocomplete="off">';
    h += '<div class="chips">' + [['all', 'Both states'], ['KS', 'Kansas'], ['MO', 'Missouri']].map(function (o) {
      return '<button class="chip' + (f.state === o[0] ? ' on' : '') + '" data-act="cState" data-v="' + o[0] + '">' + o[1] + '</button>';
    }).join('') + '</div>';
    h += '<div class="chips">' + [['active', 'Active'], ['hold', 'On hold'], ['closed', 'Closed'], ['any', 'Everyone']].map(function (o) {
      return '<button class="chip' + (f.status === o[0] ? ' on' : '') + '" data-act="cStatus" data-v="' + o[0] + '">' + o[1] + '</button>';
    }).join('') + '</div>';
    h += '<div class="card" id="clist">' + clientList() + '</div>';
    h += '<div class="btns"><button class="btn ghost" data-act="pasteList">Paste a list of clients</button></div>';
    return h + footNote();
  }
  function clientList() {
    var f = ui.clients, q = f.q.trim().toLowerCase();
    var list = data.clients.filter(function (c) {
      if (f.state !== 'all' && c.state !== f.state) return false;
      if (f.status !== 'any' && c.status !== f.status) return false;
      if (q && c.code.toLowerCase().indexOf(q) < 0 && c.group.toLowerCase().indexOf(q) < 0 && !(S().showLabels && c.label.toLowerCase().indexOf(q) >= 0)) return false;
      return true;
    }).sort(byCode);
    if (!list.length) return '<div class="list-empty">Nobody matches.</div>';
    return list.map(function (c) {
      var last = C.lastTested(data, c.id);
      var sub = [label(c), freqText(c.freq), c.group ? 'Group ' + c.group : '', last ? 'Last test ' + C.shortDate(last) : 'No tests yet'].filter(Boolean);
      return '<button class="row" data-act="openClient" data-id="' + c.id + '">' + badge(c.state) + '<div class="main"><div class="t">' + esc(c.code) + prac(c) + '</div><div class="s">' + sub.map(esc).join(' · ') + '</div></div>' +
        (c.status !== 'active' ? tag('muted', C.STATUSES[c.status]) : '') + '<span class="chev">›</span></button>';
    }).join('');
  }

  // client form works on a copy, saved with the Save button
  var draft = null;
  function openClientForm(id, forDay) {
    var c = id ? C.clientById(data, id) : null;
    draft = c ? JSON.parse(JSON.stringify(c)) : { id: null, code: '', label: '', state: 'KS', freq: S().defaultFreq, group: '', officer: '', status: 'active', started: '', notes: '' };
    draft.forDay = !!forDay;
    sheet(vClientForm);
  }
  function vClientForm() {
    var c = draft, isNew = !c.id;
    var h = '<div class="shd"><div class="grow"><h3>' + (isNew ? 'New client' : esc(c.code)) + '</h3></div><button class="btn sm" data-act="closeSheet">Cancel</button></div>';
    h += '<div class="field"><label for="cc">Client ID</label><input id="cc" data-in="draft" data-f="code" value="' + esc(c.code) + '" autocomplete="off" autocapitalize="characters" placeholder="Case number or site number"></div>' +
      '<div class="hint">Use a number, not a name.</div>';
    h += '<div class="field"><label for="cl">Initials or name (optional)</label><input id="cl" data-in="draft" data-f="label" value="' + esc(c.label) + '" autocomplete="off" placeholder="For example: J.D."></div>' +
      '<div class="hint">Leave blank to keep names off this device.</div>';
    h += '<div class="field"><span class="lbl">State</span><div class="seg">' + [['KS', 'Kansas'], ['MO', 'Missouri']].map(function (o) {
      return '<button class="' + (c.state === o[0] ? 'on' : '') + '" data-act="draftSet" data-f="state" data-v="' + o[0] + '">' + o[1] + '</button>';
    }).join('') + '</div></div>';
    h += '<div class="field two"><div><label for="cf">Tests a month</label><input id="cf" type="number" inputmode="decimal" min="0" max="31" step="0.5" data-in="draft" data-f="freq" value="' + esc(c.freq) + '"></div>' +
      '<div><label for="cg">Group or color</label><input id="cg" data-in="draft" data-f="group" value="' + esc(c.group) + '" autocomplete="off" placeholder="Optional"></div></div>' +
      '<div class="hint">4 tests a month is about once a week. The group is only used by the group draw.</div>';
    h += '<div class="field"><span class="lbl">Status</span><div class="seg">' + Object.keys(C.STATUSES).map(function (k) {
      return '<button class="' + (c.status === k ? 'on' : '') + '" data-act="draftSet" data-f="status" data-v="' + k + '">' + C.STATUSES[k] + '</button>';
    }).join('') + '</div><div class="hint">Only active clients are in the draw.</div></div>';
    h += '<div class="field two"><div><label for="co">Officer (optional)</label><input id="co" data-in="draft" data-f="officer" value="' + esc(c.officer) + '" autocomplete="off"></div>' +
      '<div><label for="cs">Start date (optional)</label><input id="cs" type="date" data-in="draft" data-f="started" value="' + esc(c.started) + '"></div></div>';
    h += '<div class="field"><label for="cn">Notes (optional)</label><textarea id="cn" data-in="draft" data-f="notes">' + esc(c.notes) + '</textarea></div>';
    h += '<div class="note bad" id="cerr" hidden></div>';
    h += '<div class="btns"><button class="btn primary" data-act="saveClient">' + (isNew ? (c.forDay ? 'Add and put on this day' : 'Add client') : 'Save') + '</button></div>';
    if (!isNew) {
      var hist = C.clientHistory(data, c.id);
      var counts = {};
      hist.forEach(function (l) { counts[l.outcome] = (counts[l.outcome] || 0) + 1; });
      h += '<h2>Testing history</h2><div class="card pad">' + kv('Called in', hist.length) + kv('Collected', counts.collected || 0) +
        kv('No-shows', counts.noshow || 0) + kv('Refused', counts.refused || 0) + kv('Last test', C.lastTested(data, c.id) ? C.longDate(C.lastTested(data, c.id)) : 'None yet') + '</div>';
      if (hist.length) {
        h += '<div class="card" style="margin-top:10px">' + hist.slice(0, 25).map(function (l) {
          return '<button class="row" data-act="openLogFromClient" data-id="' + l.id + '"><div class="main"><div class="t">' + esc(C.shortDate(l.date)) + '</div><div class="s">' +
            [l.source === 'draw' ? 'Random draw' : 'Added by hand', l.time ? C.clock(l.time) : '', l.outcome === 'collected' ? 'Lab: ' + C.RESULTS[l.result || 'waiting'].label : ''].filter(Boolean).map(esc).join(' · ') +
            '</div></div>' + outcomeTag(l) + '</button>';
        }).join('') + '</div>';
      }
      h += '<div class="btns"><button class="btn danger" data-act="deleteClient">Delete client</button></div>';
      if (c.updated) h += '<div class="hint">Last changed ' + esc(when(c.updated)) + '</div>';
    }
    return h;
  }

  function vPaste() {
    return '<div class="shd"><div class="grow"><h3>Paste a list</h3></div><button class="btn sm" data-act="closeSheet">Cancel</button></div>' +
      '<div class="sub">One client per line. Only the ID is needed. You can add initials, KS or MO, tests a month and a group, split by commas.</div>' +
      '<div class="field"><textarea id="pastebox" data-in="pasteText" placeholder="10234, J.D., MO, 4&#10;10235, KS, 2, Blue&#10;10236" style="min-height:170px"></textarea></div>' +
      '<div class="field"><span class="lbl">State when a line doesn\'t say</span><div class="seg" id="pastestate">' +
      [['KS', 'Kansas'], ['MO', 'Missouri']].map(function (o) {
        return '<button class="' + (pasteState === o[0] ? 'on' : '') + '" data-act="pasteState" data-v="' + o[0] + '">' + o[1] + '</button>';
      }).join('') + '</div></div>' +
      '<div class="hint" id="pasteinfo">Nothing pasted yet.</div>' +
      '<div class="btns"><button class="btn primary" data-act="pasteAdd">Add these clients</button></div>';
  }
  var pasteState = 'KS';

  // ======== HISTORY ========
  function histFilter() {
    var f = ui.hist, q = f.q.trim().toLowerCase();
    return data.logs.filter(function (l) {
      if (l.void) return false;
      if (f.outcome !== 'waiting' && ((f.from && l.date < f.from) || (f.to && l.date > f.to))) return false;
      if (f.state !== 'all' && l.state !== f.state) return false;
      if (f.outcome === 'waiting') { if (!(l.outcome === 'collected' && (!l.result || l.result === 'waiting'))) return false; }
      else if (f.outcome === 'positive') { if (!(l.outcome === 'collected' && l.result === 'positive')) return false; }
      else if (f.outcome !== 'all' && l.outcome !== f.outcome) return false;
      if (q) {
        var c = C.clientById(data, l.cid);
        var code = (c ? c.code : l.code).toLowerCase();
        if (code.indexOf(q) < 0 && (l.specimen || '').toLowerCase().indexOf(q) < 0 && !(S().showLabels && c && c.label.toLowerCase().indexOf(q) >= 0)) return false;
      }
      return true;
    }).sort(function (a, b) { return a.date < b.date ? 1 : a.date > b.date ? -1 : byCode(a, b); });
  }
  function setPeriod(p) {
    var t = C.today(), f = ui.hist;
    f.period = p;
    if (p === 'month') { f.from = C.monthStart(t); f.to = C.monthEnd(t); }
    else if (p === 'last') { var lm = C.addDays(C.monthStart(t), -1); f.from = C.monthStart(lm); f.to = C.monthEnd(lm); }
    else if (p === '30') { f.from = C.addDays(t, -29); f.to = t; }
    else if (p === 'all') { f.from = ''; f.to = ''; }
  }
  function vHistory() {
    var f = ui.hist;
    var h = '<div class="hd"><div class="grow"><div class="kicker">Log history</div><h1>' + esc(periodTitle()) + '</h1></div></div>';
    h += '<div class="chips">' + [['month', 'This month'], ['last', 'Last month'], ['30', 'Last 30 days'], ['all', 'All time'], ['custom', 'Pick dates']].map(function (o) {
      return '<button class="chip' + (f.period === o[0] ? ' on' : '') + '" data-act="hPeriod" data-v="' + o[0] + '">' + o[1] + '</button>';
    }).join('') + '</div>';
    if (f.period === 'custom') {
      h += '<div class="two" style="margin-bottom:10px"><div><label class="lbl" for="hf">From</label><input type="date" id="hf" data-ch="hFrom" value="' + esc(f.from) + '"></div>' +
        '<div><label class="lbl" for="ht">To</label><input type="date" id="ht" data-ch="hTo" value="' + esc(f.to) + '"></div></div>';
    }
    h += '<div class="chips">' + [['all', 'Both states'], ['KS', 'Kansas'], ['MO', 'Missouri']].map(function (o) {
      return '<button class="chip' + (f.state === o[0] ? ' on' : '') + '" data-act="hState" data-v="' + o[0] + '">' + o[1] + '</button>';
    }).join('') + '</div>';
    h += '<div class="two" style="margin-bottom:10px"><select data-ch="hOutcome" aria-label="Show">' +
      [['all', 'Everything'], ['collected', 'Collected'], ['noshow', 'No-shows'], ['refused', 'Refused'], ['unable', 'Unable to provide'], ['excused', 'Excused'], ['pending', 'Not marked'], ['waiting', 'Waiting on lab (any date)'], ['positive', 'Positive results']].map(function (o) {
        return '<option value="' + o[0] + '"' + (f.outcome === o[0] ? ' selected' : '') + '>' + o[1] + '</option>';
      }).join('') + '</select><input type="search" placeholder="Client or specimen ID" data-in="histSearch" value="' + esc(f.q) + '" autocomplete="off"></div>';
    h += summaryCard();
    h += '<div id="hlist">' + histList() + '</div>';
    h += '<div class="btns"><button class="btn" data-act="histCsv">Save as a spreadsheet file</button></div>';
    h += '<div class="hint">The file lists client IDs' + (S().showLabels ? ' and initials' : '') + '. Keep it somewhere only approved staff can open.</div>';
    return h + footNote();
  }
  function periodTitle() {
    var f = ui.hist;
    if (f.outcome === 'waiting') return 'Waiting on the lab';
    if (f.period === 'month' || f.period === 'last') return C.monthLabel(f.from);
    if (f.period === 'all') return 'All time';
    if (f.from && f.to) return C.shortDate(f.from) + ' to ' + C.shortDate(f.to);
    return 'History';
  }
  function summaryCard() {
    var f = ui.hist;
    if (f.outcome === 'waiting') return '';
    var s = C.summarize(data, f.from, f.to, 'all');
    function cell(st, k) { return st[k] || 0; }
    var rows = [['Called in', 'total'], ['Collected', 'collected'], ['No-show', 'noshow'], ['Refused', 'refused'], ['Unable to provide', 'unable'], ['Excused', 'excused'], ['Not marked', 'pending']];
    var h = '<div class="card pad" style="margin-bottom:6px"><div class="kv" style="border:0;padding-top:0"><span>' + plural(s.dayCount, 'testing day') + '</span><b class="mono"><span class="st KS">KS</span> <span class="st MO">MO</span> <span style="display:inline-block;width:40px;color:var(--muted)">All</span></b></div>';
    rows.forEach(function (r) {
      var ks = r[1] === 'total' ? s.byState.KS.total : cell(s.byState.KS, r[1]);
      var mo = r[1] === 'total' ? s.byState.MO.total : cell(s.byState.MO, r[1]);
      if (r[1] === 'pending' && !(ks + mo)) return;
      h += '<div class="kv"><span>' + r[0] + '</span><b class="mono"><span style="display:inline-block;width:34px;text-align:center">' + ks + '</span> <span style="display:inline-block;width:34px;text-align:center">' + mo + '</span> <span style="display:inline-block;width:40px;text-align:center">' + (ks + mo) + '</span></b></div>';
    });
    var res = s.byResult;
    h += '<div class="kv"><span>Lab results</span><b style="font-weight:600;font-size:14px">' + C.RESULT_ORDER.filter(function (k) { return res[k]; }).map(function (k) { return res[k] + ' ' + C.RESULTS[k].label.toLowerCase(); }).join(', ') + (s.byOutcome.collected ? '' : 'none yet') + '</b></div>';
    return h + '</div>';
  }
  function histList() {
    var rows = histFilter();
    if (!rows.length) return '<div class="card" style="margin-top:10px"><div class="list-empty">Nothing logged for this view.</div></div>';
    var h = '', cur = null, shown = rows.slice(0, ui.hist.limit);
    shown.forEach(function (l) {
      if (l.date !== cur) {
        if (cur) h += '</div>';
        cur = l.date;
        h += '<h2>' + esc(C.longDate(l.date)) + '</h2><div class="card">';
      }
      var c = C.clientById(data, l.cid);
      var sub = [label(c), l.time ? C.clock(l.time) : '', l.specimen ? 'Specimen ' + l.specimen : '', l.source === 'added' ? 'Added by hand' : ''].filter(Boolean);
      h += '<button class="row" data-act="openLog" data-id="' + l.id + '">' + badge(l.state) + '<div class="main"><div class="t">' + esc(c ? c.code : l.code) + prac(c) + '</div><div class="s">' + (sub.map(esc).join(' · ') || '&nbsp;') + '</div></div>' +
        (l.outcome === 'collected' ? resultTag(l) : outcomeTag(l)) + '</button>';
    });
    if (cur) h += '</div>';
    if (rows.length > shown.length) h += '<div class="btns"><button class="btn ghost" data-act="histMore">Show more (' + (rows.length - shown.length) + ' left)</button></div>';
    return h;
  }

  // ======== SETTINGS ========
  function vSettings() {
    var s = S();
    var h = '<div class="hd"><div class="grow"><div class="kicker">Settings</div><h1>' + esc(s.siteName || 'Testing site') + '</h1></div></div>';
    h += '<h2>Site</h2><div class="card pad">' +
      '<div class="field" style="margin-top:0"><label for="sn">Site name</label><input id="sn" data-in="setText" data-f="siteName" value="' + esc(s.siteName) + '" autocomplete="off"></div>' +
      '<div class="hint">Shown here and in saved file names. A plain name like "Testing site" is fine.</div>' +
      '<div class="field"><span class="lbl">Testing days</span><div class="days">' + ['S', 'M', 'T', 'W', 'T', 'F', 'S'].map(function (d, i) {
        return '<button class="' + (s.workdays.indexOf(i) >= 0 ? 'on' : '') + '" data-act="toggleDay" data-v="' + i + '" aria-label="' + C.DAY_NAMES[i] + '">' + d + '</button>';
      }).join('') + '</div></div>' +
      '<div class="field two"><div><label for="ws">Window opens</label><input type="time" id="ws" data-ch="setTime" data-f="windowStart" value="' + esc(s.windowStart) + '"></div>' +
      '<div><label for="we">Window closes</label><input type="time" id="we" data-ch="setTime" data-f="windowEnd" value="' + esc(s.windowEnd) + '"></div></div>' +
      '<div class="field"><label for="df">Tests a month for new clients</label><input type="number" id="df" inputmode="decimal" min="0" max="31" step="0.5" data-ch="setFreq" value="' + esc(s.defaultFreq) + '"></div>' +
      '</div>';
    h += '<h2>Privacy</h2><div class="card">' +
      '<button class="toggle" data-act="toggleLabels"><div class="main"><div class="t" style="font-weight:700">Show initials or names</div><div class="sub" style="margin:0">Turn off to show client IDs only</div></div><span class="sw' + (s.showLabels ? ' on' : '') + '"></span></button>' +
      '<button class="toggle" data-act="pinMenu"><div class="main"><div style="font-weight:700">PIN lock</div><div class="sub" style="margin:0">' + (s.pin ? 'On · locks after ' + lockText(s.lockMinutes) : 'Off · ask for a PIN when the app opens') + '</div></div><span class="sw' + (s.pin ? ' on' : '') + '"></span></button>' +
      '</div>';
    h += '<h2>Look</h2><div class="seg">' + [['auto', 'Match phone'], ['dark', 'Dark'], ['light', 'Light']].map(function (o) {
      return '<button class="' + (s.theme === o[0] ? 'on' : '') + '" data-act="setTheme" data-v="' + o[0] + '">' + o[1] + '</button>';
    }).join('') + '</div>';
    var stale = data.clients.length && (!data.backedUpAt || (Date.now() - new Date(data.backedUpAt).getTime()) > 7 * 86400000);
    h += '<h2>Backup and handoff</h2><div class="card pad">' +
      kv('Last backup', data.backedUpAt ? when(data.backedUpAt) : 'Never') +
      (stale ? '<div class="note">If this device is lost or reset, everything on it is gone. A backup file lets you, or whoever takes over, put it all back.</div>' : '') +
      '<div class="btns"><button class="btn primary" data-act="backup">Save a backup file</button></div>' +
      '<div class="btns"><button class="btn" data-act="restore">Restore from a backup</button></div>' +
      '<div class="hint">To hand this off, save a backup with a password, give the file to the next coordinator, and tell them the password in person. They install this app and choose Restore.</div></div>';
    h += '<div class="card" style="margin-top:10px"><button class="row" data-act="handoff"><div class="main"><div class="t">Handoff notes</div><div class="s">' +
      esc(s.handoff ? s.handoff.split('\n')[0] : 'How this site runs, for whoever takes over') + '</div></div><span class="chev">›</span></button></div>';
    h += '<h2>Practice</h2><div class="card pad"><div class="sub" style="margin-top:0">Fake clients, clearly marked, to try the draw and the daily log.</div><div class="btns">' +
      (hasPractice() ? '<button class="btn" data-act="clearPractice">Clear practice data</button>' : '<button class="btn" data-act="loadPractice">Load practice data</button>') + '</div></div>';
    h += '<h2>This device</h2><div class="card pad">' +
      kv('Clients', data.clients.length) + kv('Log entries', data.logs.filter(function (l) { return !l.void; }).length) + kv('Draws', data.draws.length) +
      kv('Space used', storageText()) +
      '<div class="btns"><button class="btn danger" data-act="eraseAll">Erase everything</button></div></div>';
    h += '<div class="foot-note">UA Desk' + (BUILD.indexOf('__') === 0 ? '' : ' · build ' + esc(BUILD)) + '<br>No account, no server, no tracking. Everything stays on this device unless you save a file.</div>';
    return h;
  }
  function lockText(m) { return m === 0 ? 'right away' : plural(m, 'minute') + ' away'; }
  function storageText() {
    var n = 0;
    try { n = (localStorage.getItem(KEY) || '').length * 2; } catch (e) {}
    return n < 1048576 ? Math.max(1, Math.round(n / 1024)) + ' KB of about 5,000 KB' : (Math.round(n / 104857.6) / 10) + ' MB of about 5 MB';
  }

  function vHandoff() {
    return '<div class="shd"><div class="grow"><h3>Handoff notes</h3></div><button class="btn sm" data-act="closeSheet">Done</button></div>' +
      '<div class="sub">These travel with the backup file. Keep client details out of them.</div>' +
      '<div class="field"><textarea id="hn" data-in="handoffText" style="min-height:300px" placeholder="Collection window and where clients check in&#10;Where supplies are kept and how to reorder&#10;How samples are packed and when the lab pickup is&#10;Who to call with questions&#10;How the call-in line is updated">' + esc(S().handoff) + '</textarea></div>' +
      '<div class="btns"><button class="btn" data-act="handoffFile">Save as a text file</button></div>';
  }

  // ---------------- confirm sheet ----------------
  function confirmBox(o) {
    sheet(function () {
      return '<div class="shd"><div class="grow"><h3>' + esc(o.title) + '</h3></div></div><div class="sub" style="font-size:15px;line-height:1.45">' + o.body + '</div>' +
        (o.word ? '<div class="field"><label for="cw">Type ' + esc(o.word) + ' to go ahead</label><input id="cw" autocomplete="off" autocapitalize="characters"></div>' : '') +
        '<div class="btns"><button class="btn" data-act="closeSheet">Cancel</button><button class="btn ' + (o.danger ? 'danger' : 'primary') + '" data-act="confirmOk">' + esc(o.ok) + '</button></div>';
    });
    pendingConfirm = o;
  }
  var pendingConfirm = null;

  // ---------------- sheet ----------------
  var sheetView = null;
  function sheet(view) {
    sheetView = view;
    var sh = $('sheet'), sc = $('scrim');
    sh.innerHTML = '<div class="grab"></div>' + view();
    sh.hidden = false; sc.hidden = false;
    sh.scrollTop = 0;
    requestAnimationFrame(function () { sh.classList.add('show'); sc.classList.add('show'); });
  }
  function refreshSheet() {
    if (!sheetView) return;
    var sh = $('sheet'), top = sh.scrollTop;
    sh.innerHTML = '<div class="grab"></div>' + sheetView();
    sh.scrollTop = top;
  }
  function closeSheet() {
    if (!sheetView) return;
    sheetView = null; pendingConfirm = null; draft = null;
    var sh = $('sheet'), sc = $('scrim');
    sh.classList.remove('show'); sc.classList.remove('show');
    setTimeout(function () { if (!sheetView) { sh.hidden = true; sc.hidden = true; sh.innerHTML = ''; } }, 220);
    render();
  }
  window.uaBack = function () {
    if (!$('lock').hidden) return true;
    if (sheetView) { closeSheet(); return true; }
    if (ui.tab !== 'today') { go('today'); return true; }
    return false;
  };

  // ---------------- PIN lock ----------------
  var hasSubtle = !!(window.crypto && crypto.subtle);
  function hex(buf) { return Array.prototype.map.call(new Uint8Array(buf), function (b) { return ('0' + b.toString(16)).slice(-2); }).join(''); }
  function hashPin(pin, salt) {
    return crypto.subtle.digest('SHA-256', new TextEncoder().encode(salt + ':' + pin)).then(hex);
  }
  var lockEntry = '', lockFails = 0, lockUntil = 0, hiddenAt = 0;
  function showLock() {
    if (!S().pin || !hasSubtle) return;
    lockEntry = '';
    $('lock').hidden = false;
    drawLock('');
  }
  function drawLock(msg) {
    var dots = '';
    for (var i = 0; i < Math.max(4, lockEntry.length); i++) dots += '<i class="' + (i < lockEntry.length ? 'on' : '') + '"></i>';
    var keys = ['1', '2', '3', '4', '5', '6', '7', '8', '9', 'ok', '0', 'del'];
    $('lock').innerHTML = '<h3>Enter your PIN</h3><div class="dots" id="ldots">' + dots + '</div><div class="msg">' + esc(msg || '') + '</div>' +
      '<div class="pad3">' + keys.map(function (k) {
        if (k === 'del') return '<button data-act="lockKey" data-v="del" aria-label="Delete">⌫</button>';
        if (k === 'ok') return '<button data-act="lockKey" data-v="ok" aria-label="Unlock" style="font-size:18px">OK</button>';
        return '<button data-act="lockKey" data-v="' + k + '">' + k + '</button>';
      }).join('') + '</div><button class="forgot" data-act="lockForgot">Forgot the PIN?</button>';
  }
  function tryUnlock() {
    if (Date.now() < lockUntil) { drawLock('Too many tries. Wait ' + Math.ceil((lockUntil - Date.now()) / 1000) + ' seconds.'); return; }
    var p = S().pin;
    hashPin(lockEntry, p.salt).then(function (hsh) {
      if (hsh === p.hash) {
        lockFails = 0; lockEntry = '';
        $('lock').hidden = true; $('lock').innerHTML = '';
        render();
      } else {
        lockFails++;
        lockEntry = '';
        if (lockFails >= 5) { lockUntil = Date.now() + 30000; lockFails = 0; drawLock('Too many tries. Wait 30 seconds.'); }
        else drawLock('That PIN isn\'t right.');
        var d = $('ldots'); if (d) { d.classList.add('shake'); }
      }
    });
  }
  function vPinMenu() {
    var s = S();
    if (!hasSubtle) return '<div class="shd"><div class="grow"><h3>PIN lock</h3></div><button class="btn sm" data-act="closeSheet">Close</button></div><div class="sub">A PIN lock needs the app version or the secure web link.</div>';
    var h = '<div class="shd"><div class="grow"><h3>PIN lock</h3></div><button class="btn sm" data-act="closeSheet">Close</button></div>' +
      '<div class="sub">The PIN keeps someone who picks up this device from opening the app. If it\'s forgotten, the only way back in is to erase the app\'s data, so keep a backup.</div>' +
      '<div class="field two"><div><label for="p1">' + (s.pin ? 'New PIN' : 'PIN (4 to 8 numbers)') + '</label><input id="p1" type="password" inputmode="numeric" maxlength="8" autocomplete="new-password"></div>' +
      '<div><label for="p2">Type it again</label><input id="p2" type="password" inputmode="numeric" maxlength="8" autocomplete="new-password"></div></div>' +
      '<div class="note bad" id="perr" hidden></div>' +
      '<div class="btns"><button class="btn primary" data-act="pinSave">' + (s.pin ? 'Change PIN' : 'Turn on PIN lock') + '</button></div>';
    if (s.pin) {
      h += '<div class="field"><label for="pl">Lock again after the app is put away for</label><select id="pl" data-ch="lockMinutes">' + [0, 1, 2, 5, 15].map(function (m) {
        return '<option value="' + m + '"' + (s.lockMinutes === m ? ' selected' : '') + '>' + (m === 0 ? 'Right away' : plural(m, 'minute')) + '</option>';
      }).join('') + '</select></div>' +
        '<div class="btns"><button class="btn danger" data-act="pinOff">Turn off PIN lock</button></div>';
    }
    return h;
  }

  // ---------------- backup files (optional password) ----------------
  function b64(buf) { var s = ''; new Uint8Array(buf).forEach(function (b) { s += String.fromCharCode(b); }); return btoa(s); }
  function unb64(s) { var bin = atob(s), a = new Uint8Array(bin.length); for (var i = 0; i < bin.length; i++) a[i] = bin.charCodeAt(i); return a; }
  function keyFrom(pass, salt, iter) {
    return crypto.subtle.importKey('raw', new TextEncoder().encode(pass), 'PBKDF2', false, ['deriveKey']).then(function (k) {
      return crypto.subtle.deriveKey({ name: 'PBKDF2', salt: salt, iterations: iter, hash: 'SHA-256' }, k, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
    });
  }
  function backupData() {
    var copy = JSON.parse(JSON.stringify(data));
    copy.settings.pin = null; // each device keeps its own PIN
    return copy;
  }
  function makeBackup(pass) {
    var plain = C.backup(backupData());
    if (!pass) return Promise.resolve(plain);
    var salt = crypto.getRandomValues(new Uint8Array(16)), iv = crypto.getRandomValues(new Uint8Array(12)), iter = 310000;
    return keyFrom(pass, salt, iter).then(function (key) {
      return crypto.subtle.encrypt({ name: 'AES-GCM', iv: iv }, key, new TextEncoder().encode(plain));
    }).then(function (ct) {
      return JSON.stringify({ app: 'ua-desk', format: 1, locked: { cipher: 'AES-GCM', kdf: 'PBKDF2-SHA256', iter: iter, salt: b64(salt), iv: b64(iv) }, payload: b64(ct), exported: new Date().toISOString() });
    });
  }
  function openBackup(text, pass) {
    var o;
    try { o = JSON.parse(text); } catch (e) { return Promise.reject(new Error("That file isn't a UA Desk backup.")); }
    if (!o || !o.locked) return Promise.resolve().then(function () { return C.readBackup(text); });
    if (!pass) return Promise.reject(new Error('NEEDPASS'));
    var L = o.locked;
    return keyFrom(pass, unb64(L.salt), L.iter).then(function (key) {
      return crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(L.iv) }, key, unb64(o.payload));
    }).then(function (pt) {
      return C.readBackup(new TextDecoder().decode(pt));
    }, function () { throw new Error("That password doesn't open this backup."); });
  }
  function vBackup() {
    return '<div class="shd"><div class="grow"><h3>Save a backup file</h3></div><button class="btn sm" data-act="closeSheet">Cancel</button></div>' +
      '<div class="sub">The file holds all your clients, logs, draws and settings.</div>' +
      (hasSubtle ? '<div class="field"><label for="bp1">Password for the file (recommended)</label><input id="bp1" type="password" autocomplete="new-password"></div>' +
        '<div class="field"><label for="bp2">Type it again</label><input id="bp2" type="password" autocomplete="new-password"></div>' +
        '<div class="hint">With a password, the file can\'t be read without it. At least 6 characters. If the password is lost, the file can\'t be opened.</div>' : '') +
      '<div class="note bad" id="berr" hidden></div>' +
      '<div class="btns"><button class="btn primary" data-act="backupGo">Save the file</button></div>' +
      (hasSubtle ? '<div class="btns"><button class="btn ghost" data-act="backupPlain">Save without a password</button></div>' : '');
  }
  var restoreText = null, restoreParsed = null;
  function vRestorePass(err) {
    return '<div class="shd"><div class="grow"><h3>This backup has a password</h3></div><button class="btn sm" data-act="closeSheet">Cancel</button></div>' +
      '<div class="field"><label for="rp">Password</label><input id="rp" type="password" autocomplete="off"></div>' +
      (err ? '<div class="note bad">' + esc(err) + '</div>' : '') +
      '<div class="btns"><button class="btn primary" data-act="restoreUnlock">Open the backup</button></div>';
  }
  function askRestore(parsed) {
    restoreParsed = parsed;
    var d = parsed.data;
    var live = data.logs.filter(function (l) { return !l.void; }).length;
    confirmBox({
      title: 'Replace what\'s on this device?',
      body: 'This backup' + (parsed.exported ? ' from ' + esc(when(parsed.exported)) : '') + ' has ' + esc(plural(d.clients.length, 'client')) + ', ' + esc(plural(d.logs.filter(function (l) { return !l.void; }).length, 'log entry', 'log entries')) + ' and ' + esc(plural(d.draws.length, 'draw')) + '.' +
        (data.clients.length || live ? '<br><br>Everything now on this device (' + esc(plural(data.clients.length, 'client')) + ', ' + esc(plural(live, 'log entry', 'log entries')) + ') will be replaced. Save a backup of it first if you might need it.' : ''),
      ok: 'Replace with the backup',
      danger: !!(data.clients.length || live),
      run: function () {
        var pin = data.settings.pin, lm = data.settings.lockMinutes;
        data = restoreParsed.data;
        data.settings.pin = pin; data.settings.lockMinutes = lm;
        data.backedUpAt = new Date().toISOString();
        save();
        restoreParsed = null;
        applyTheme();
        ui.day = C.today(); ui.draw.last = null;
        toast('Backup restored');
      }
    });
  }

  // ---------------- actions ----------------
  var A = {
    tab: function (el) { go(el.dataset.v); },
    pickDay: function () {
      var i = $('dayjump');
      if (!i) return;
      try { if (i.showPicker) { i.showPicker(); return; } } catch (e) {}
      i.focus(); i.click();
    },
    dayStep: function (el) { ui.day = C.addDays(ui.day, +el.dataset.v); render(); },
    dayToday: function () { ui.day = C.today(); render(); },
    drawFor: function (el) { ui.draw.date = el.dataset.v; ui.draw.last = null; ui.draw.reason = ''; go('draw'); },
    quick: function (el) {
      var l = logById(el.dataset.id);
      if (!l) return;
      setOutcome(l, el.dataset.v);
      save(); render();
      toast(C.OUTCOMES[l.outcome].label + ': ' + l.code);
    },
    openLog: function (el) { openLog(el.dataset.id); },
    openLogFromClient: function (el) { openLog(el.dataset.id); },
    setOutcome: function (el) {
      var l = logById(el.dataset.id); if (!l) return;
      setOutcome(l, el.dataset.v); save(); refreshSheet();
    },
    setResult: function (el) {
      var l = logById(el.dataset.id); if (!l) return;
      l.result = el.dataset.v; l.updated = new Date().toISOString(); save(); refreshSheet();
    },
    removeLog: function (el) {
      var l = logById(el.dataset.id); if (!l) return;
      confirmBox({
        title: 'Take ' + l.code + ' off ' + C.shortDate(l.date) + '?',
        body: l.source === 'draw' ? 'The draw record still shows they were picked. Use this only for a mistake.' : 'Use this if they were added by mistake.',
        ok: 'Take off', danger: true,
        run: function () { l.void = true; l.voidReason = 'Taken off by hand'; l.updated = new Date().toISOString(); save(); toast('Taken off the list'); }
      });
    },
    addToDay: function () { sheet(vAddToDay); },
    addThis: function (el) {
      var c = C.clientById(data, el.dataset.id); if (!c) return;
      C.addLog(data, ui.day, c, 'added', null); save();
      toast(c.code + ' added to ' + C.shortDate(ui.day));
      closeSheet();
    },
    copyDay: function () {
      var logs = C.logsFor(data, ui.day).sort(byCode);
      copyText(C.longDate(ui.day) + '\n' + logs.map(function (l) { return l.code + ' (' + l.state + ')'; }).join('\n'));
    },
    labWaiting: function () {
      ui.hist.outcome = 'waiting'; ui.hist.limit = 200; go('history');
    },
    // draw
    drawDay: function (el) { ui.draw.date = el.dataset.v === 'today' ? C.today() : C.nextWorkday(C.today(), S().workdays); ui.draw.last = null; ui.draw.reason = ''; render(); },
    drawScope: function (el) { ui.draw.scope = el.dataset.v; ui.draw.last = null; render(); },
    drawMethod: function (el) { S().method = el.dataset.v; save(); render(); },
    runDraw: function () {
      var st = ui.draw, s = S();
      var overlap = C.overlapping(data, st.date, st.scope);
      if (overlap.length && st.reason.trim().length < 3) { toast('Say why the draw is being redone.'); return; }
      var d = C.drawAndSave(data, { date: st.date, scope: st.scope, method: s.method, count: s.fixedCount, groupCount: s.groupCount },
        overlap.map(function (x) { return x.id; }), st.reason.trim());
      save();
      st.last = d; st.reason = '';
      $('screen').scrollTop = 0;
      render();
      $('screen').scrollTop = 0;
    },
    drawOpenDay: function (el) { ui.day = el.dataset.v; ui.draw.last = null; go('today'); },
    copyDraw: function () {
      var d = ui.draw.last; if (!d) return;
      copyText(C.longDate(d.date) + '\n' + d.picked.map(function (cid) { var c = C.clientById(data, cid); return c ? c.code + ' (' + c.state + ')' : ''; }).join('\n'));
    },
    openDraw: function (el) { var id = el.dataset.id; sheet(function () { return vDrawDetail(id); }); },
    moreDraws: function () { ui.drawsShown += 30; render(); },
    drawCsv: function (el) {
      var d = data.draws.filter(function (x) { return x.id === el.dataset.id; })[0]; if (!d) return;
      saveFile(fileName('draw-' + d.date) + '.csv', 'text/csv', C.drawCsv(data, d));
    },
    // clients
    newClient: function (el) { openClientForm(null, el.dataset.v === 'forDay'); },
    openClient: function (el) { openClientForm(el.dataset.id, false); },
    cState: function (el) { ui.clients.state = el.dataset.v; render(); },
    cStatus: function (el) { ui.clients.status = el.dataset.v; render(); },
    draftSet: function (el) { if (!draft) return; draft[el.dataset.f] = el.dataset.v; refreshSheet(); },
    saveClient: function () {
      if (!draft) return;
      var err = '';
      var code = String(draft.code || '').trim();
      if (!code) err = 'Add a client ID.';
      else if (C.codeTaken(data, code, draft.id)) err = 'Another client already has the ID ' + code + '.';
      if (err) { var e = $('cerr'); e.textContent = err; e.hidden = false; if (e.scrollIntoView) e.scrollIntoView({ block: 'center' }); return; }
      var now = new Date().toISOString();
      var forDay = draft.forDay;
      if (draft.id) {
        var c = C.clientById(data, draft.id);
        var n = C.normClient(Object.assign({}, c, draft, { code: code, updated: now }));
        Object.keys(n).forEach(function (k) { c[k] = n[k]; });
        // keep the day lists in step with the client's current ID and state
        data.logs.forEach(function (l) { if (l.cid === c.id && l.outcome === 'pending') { l.code = c.code; l.state = c.state; } });
        toast('Saved');
      } else {
        var nc = C.normClient(Object.assign({}, draft, { id: C.uid('c'), code: code, created: now, updated: now }));
        data.clients.push(nc);
        if (forDay) C.addLog(data, ui.day, nc, 'added', null);
        toast(forDay ? nc.code + ' added to ' + C.shortDate(ui.day) : 'Client added');
      }
      save();
      closeSheet();
    },
    deleteClient: function () {
      if (!draft || !draft.id) return;
      var id = draft.id, code = draft.code;
      var n = data.logs.filter(function (l) { return l.cid === id && !l.void; }).length;
      if (n) {
        confirmBox({ title: 'Close ' + code + ' instead?', body: 'They have ' + esc(plural(n, 'log entry', 'log entries')) + '. Marking them Closed takes them out of the draw and keeps their history. Delete only if they were added by mistake; their history is deleted too.', ok: 'Delete with history', danger: true, word: 'DELETE',
          run: function () { removeClient(id); toast('Client deleted'); } });
      } else {
        confirmBox({ title: 'Delete ' + code + '?', body: 'This can\'t be undone.', ok: 'Delete', danger: true, run: function () { removeClient(id); toast('Client deleted'); } });
      }
    },
    pasteList: function () { sheet(vPaste); },
    pasteState: function (el) { pasteState = el.dataset.v; var t = $('pastebox') ? $('pastebox').value : ''; refreshSheet(); if ($('pastebox')) $('pastebox').value = t; IN.pasteText(); },
    pasteAdd: function () {
      var box = $('pastebox'); if (!box) return;
      var r = C.parseClientLines(box.value, { state: pasteState, freq: S().defaultFreq });
      var added = 0, dup = [];
      var now = new Date().toISOString();
      r.rows.forEach(function (row) {
        if (C.codeTaken(data, row.code)) { dup.push(row.code); return; }
        data.clients.push(C.normClient({ id: C.uid('c'), code: row.code, label: row.label, state: row.state, freq: row.freq, group: row.group, status: 'active', created: now, updated: now }));
        added++;
      });
      if (!added && !dup.length) { toast('Paste at least one client ID.'); return; }
      save();
      closeSheet();
      toast(plural(added, 'client') + ' added' + (dup.length ? '. Skipped ' + dup.length + ' already on the list.' : ''), 3500);
    },
    loadPractice: function () {
      if (hasPractice()) return;
      data.clients = data.clients.concat(C.practiceClients());
      save(); render();
      toast('22 practice clients added');
    },
    clearPractice: function () {
      confirmBox({ title: 'Clear practice data?', body: 'Removes the practice clients, their log entries and practice draws. Your real clients stay.', ok: 'Clear it', danger: false,
        run: function () { C.clearPractice(data); ui.draw.last = null; save(); toast('Practice data cleared'); } });
    },
    // history
    hPeriod: function (el) {
      var p = el.dataset.v;
      if (ui.hist.outcome === 'waiting') ui.hist.outcome = 'all';
      if (p === 'custom') { ui.hist.period = 'custom'; if (!ui.hist.from) { ui.hist.from = C.addDays(C.today(), -29); ui.hist.to = C.today(); } }
      else setPeriod(p);
      ui.hist.limit = 200; render();
    },
    hState: function (el) { ui.hist.state = el.dataset.v; ui.hist.limit = 200; render(); },
    histMore: function () { ui.hist.limit += 300; render(); },
    histCsv: function () {
      var f = ui.hist, rows = histFilter();
      if (!rows.length) { toast('Nothing to save for this view.'); return; }
      var ids = {}; rows.forEach(function (l) { ids[l.id] = true; });
      var view = { logs: data.logs.filter(function (l) { return ids[l.id]; }), clients: data.clients };
      var name = f.outcome === 'waiting' ? 'waiting-on-lab' : (f.from || 'start') + '-to-' + (f.to || C.today());
      saveFile(fileName('log-' + name) + '.csv', 'text/csv', C.logCsv(view, '', '', 'all', S().showLabels));
    },
    // settings
    toggleDay: function (el) {
      var i = +el.dataset.v, w = S().workdays, at = w.indexOf(i);
      if (at >= 0) { if (w.length === 1) { toast('Keep at least one testing day.'); return; } w.splice(at, 1); }
      else { w.push(i); w.sort(); }
      save(); render();
    },
    toggleLabels: function () { S().showLabels = !S().showLabels; save(); render(); },
    setTheme: function (el) { S().theme = el.dataset.v; save(); applyTheme(); render(); },
    pinMenu: function () { sheet(vPinMenu); },
    pinSave: function () {
      var a = $('p1').value, b = $('p2').value, e = $('perr');
      function bad(m) { e.textContent = m; e.hidden = false; }
      if (!/^\d{4,8}$/.test(a)) return bad('Use 4 to 8 numbers.');
      if (a !== b) return bad('The two PINs don\'t match.');
      var salt = hex(crypto.getRandomValues(new Uint8Array(16)));
      hashPin(a, salt).then(function (h) {
        var first = !S().pin;
        S().pin = { salt: salt, hash: h };
        if (first) S().lockMinutes = 2;
        save(); closeSheet(); toast(first ? 'PIN lock is on' : 'PIN changed');
      });
    },
    pinOff: function () { S().pin = null; save(); closeSheet(); toast('PIN lock is off'); },
    lockKey: function (el) {
      var v = el.dataset.v;
      if (v === 'del') lockEntry = lockEntry.slice(0, -1);
      else if (v === 'ok') { if (lockEntry.length >= 4) { tryUnlock(); return; } }
      else if (lockEntry.length < 8) lockEntry += v;
      drawLock('');
      var p = S().pin;
      if (p && lockEntry.length >= 4) {
        // unlock as soon as the right PIN is typed
        var tried = lockEntry;
        hashPin(tried, p.salt).then(function (h) { if (h === p.hash && lockEntry === tried && Date.now() >= lockUntil) tryUnlock(); });
      }
    },
    lockForgot: function () {
      $('lock').innerHTML = '<h3>Forgot the PIN?</h3><div class="sub" style="max-width:340px;text-align:center;line-height:1.5">The only way back in is to erase everything this app keeps on this device. If you have a backup file, you can restore it afterward.</div>' +
        '<input id="fw" placeholder="Type ERASE" autocomplete="off" autocapitalize="characters" style="max-width:260px;text-align:center">' +
        '<div style="display:flex;gap:10px"><button class="btn" data-act="lockBack">Go back</button><button class="btn danger" data-act="lockErase">Erase and start over</button></div>';
    },
    lockBack: function () { drawLock(''); },
    lockErase: function () {
      if (($('fw').value || '').trim().toUpperCase() !== 'ERASE') { toast('Type ERASE to go ahead.'); return; }
      eraseEverything();
      $('lock').hidden = true; $('lock').innerHTML = '';
      toast('Erased. You can restore a backup in Settings.', 4000);
    },
    backup: function () { sheet(vBackup); },
    backupGo: function () {
      var e = $('berr');
      var a = $('bp1') ? $('bp1').value : '', b = $('bp2') ? $('bp2').value : '';
      if (hasSubtle) {
        if (a.length < 6) { e.textContent = 'Use at least 6 characters, or choose Save without a password.'; e.hidden = false; return; }
        if (a !== b) { e.textContent = 'The two passwords don\'t match.'; e.hidden = false; return; }
      }
      doBackup(hasSubtle ? a : '');
    },
    backupPlain: function () {
      confirmBox({ title: 'Save without a password?', body: 'Anyone who gets the file can read the client IDs and logs in it. Keep it somewhere only approved staff can open.', ok: 'Save without a password', danger: true,
        run: function () { doBackup(''); } });
    },
    restore: function () { var f = $('filepick'); f.value = ''; f.click(); },
    restoreUnlock: function () {
      var p = $('rp') ? $('rp').value : '';
      openBackup(restoreText, p).then(function (parsed) { restoreText = null; askRestore(parsed); }, function (err) {
        sheet(function () { return vRestorePass(err.message === 'NEEDPASS' ? 'Type the password.' : err.message); });
      });
    },
    handoff: function () { sheet(vHandoff); },
    handoffFile: function () {
      saveFile(fileName('handoff-notes') + '.txt', 'text/plain', (S().siteName || 'Testing site') + ' handoff notes\n\n' + (S().handoff || ''));
    },
    eraseAll: function () {
      confirmBox({ title: 'Erase everything?', body: 'Deletes every client, log entry, draw and setting this app keeps on this device. Save a backup file first if you might need any of it.', ok: 'Erase everything', danger: true, word: 'ERASE',
        run: function () { eraseEverything(); toast('Everything on this device was erased'); } });
    },
    // sheets
    closeSheet: function () { closeSheet(); },
    confirmOk: function () {
      var o = pendingConfirm; if (!o) return;
      if (o.word) {
        var v = ($('cw') ? $('cw').value : '').trim().toUpperCase();
        if (v !== o.word) { toast('Type ' + o.word + ' to go ahead.'); return; }
      }
      pendingConfirm = null;
      closeSheet();
      o.run();
      render();
    }
  };
  function setOutcome(l, v) {
    var was = l.outcome;
    l.outcome = v;
    if (v !== 'pending' && !l.time && l.date === C.today()) l.time = C.nowTime();
    if (v === 'pending') l.time = '';
    if (v === 'collected' && !l.result) l.result = 'waiting';
    if (v !== 'collected' && was === 'collected' && l.result === 'waiting') l.result = '';
    l.updated = new Date().toISOString();
  }
  function removeClient(id) {
    data.clients = data.clients.filter(function (c) { return c.id !== id; });
    data.logs = data.logs.filter(function (l) { return l.cid !== id; });
    save();
  }
  function eraseEverything() {
    data = C.blank();
    try {
      Object.keys(localStorage).forEach(function (k) { if (k.indexOf(KEY) === 0) localStorage.removeItem(k); });
    } catch (e) {}
    save();
    ui.day = C.today(); ui.draw = { date: C.today(), scope: 'all', last: null, reason: '' };
    applyTheme(); render();
  }
  function fileName(what) {
    var site = (S().siteName || 'testing-site').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'testing-site';
    return site + '-' + what;
  }
  function doBackup(pass) {
    makeBackup(pass).then(function (text) {
      return saveFile(fileName('backup-' + fileStamp()) + (pass ? '-locked' : '') + '.json', 'application/json', text);
    }).then(function (ok) {
      if (ok) { data.backedUpAt = new Date().toISOString(); save(); }
      closeSheet();
    }, function () { toast("Couldn't make the backup file."); });
  }

  // ---------------- typing ----------------
  var IN = {
    logField: function (el) {
      var l = logById(el.dataset.id); if (!l) return;
      l[el.dataset.f] = el.value; l.updated = new Date().toISOString(); save();
    },
    addSearch: function (el) { $('addlist').innerHTML = addList(el.value); },
    drawReason: function (el) {
      ui.draw.reason = el.value;
      var b = $('runbtn');
      if (b) {
        var pool = C.eligible(data, ui.draw.date, ui.draw.scope);
        var okGroups = S().method !== 'group' || C.groupsOf(pool).length > 0;
        b.disabled = !(pool.length && okGroups && el.value.trim().length >= 3);
      }
    },
    clientSearch: function (el) { ui.clients.q = el.value; $('clist').innerHTML = clientList(); },
    histSearch: function (el) { ui.hist.q = el.value; ui.hist.limit = 200; $('hlist').innerHTML = histList(); },
    draft: function (el) { if (draft) draft[el.dataset.f] = el.value; },
    pasteText: function () {
      var box = $('pastebox'), info = $('pasteinfo'); if (!box || !info) return;
      var r = C.parseClientLines(box.value, { state: pasteState, freq: S().defaultFreq });
      var dup = r.rows.filter(function (x) { return C.codeTaken(data, x.code); }).length;
      var ks = r.rows.filter(function (x) { return x.state === 'KS'; }).length;
      info.textContent = r.rows.length ? plural(r.rows.length, 'client') + ' found (' + ks + ' Kansas, ' + (r.rows.length - ks) + ' Missouri)' + (dup ? ', ' + dup + ' already on the list' : '') + '.' : 'Nothing pasted yet.';
    },
    setText: function (el) { S()[el.dataset.f] = el.value; save(); },
    handoffText: function (el) { S().handoff = el.value; save(); }
  };
  var CH = {
    dayJump: function (el) { if (C.isDate(el.value)) { ui.day = el.value; render(); } },
    drawDate: function (el) { if (C.isDate(el.value)) { ui.draw.date = el.value; ui.draw.last = null; ui.draw.reason = ''; render(); } },
    drawCount: function (el) { var n = Math.max(1, Math.floor(+el.value || 1)); S().fixedCount = n; save(); },
    drawGroups: function (el) { var n = Math.max(1, Math.floor(+el.value || 1)); S().groupCount = n; save(); },
    hOutcome: function (el) { ui.hist.outcome = el.value; ui.hist.limit = 200; render(); },
    hFrom: function (el) { if (C.isDate(el.value)) { ui.hist.from = el.value; render(); } },
    hTo: function (el) { if (C.isDate(el.value)) { ui.hist.to = el.value; render(); } },
    setTime: function (el) {
      if (!/^\d{2}:\d{2}/.test(el.value)) return;
      S()[el.dataset.f] = el.value.slice(0, 5);
      if (S().windowEnd <= S().windowStart) toast('The window closes before it opens. Check the times.');
      save();
    },
    setFreq: function (el) { S().defaultFreq = C.clampFreq(el.value); save(); },
    lockMinutes: function (el) { S().lockMinutes = +el.value; save(); }
  };

  document.addEventListener('click', function (e) {
    var t = e.target.closest('[data-tab]');
    if (t && t.closest('#tabs')) { go(t.dataset.tab); return; }
    var el = e.target.closest('[data-act]');
    if (!el || el.disabled) return;
    var fn = A[el.dataset.act];
    if (fn) { e.preventDefault(); fn(el, e); }
  });
  document.addEventListener('input', function (e) {
    var el = e.target.closest('[data-in]');
    if (el && IN[el.dataset.in]) IN[el.dataset.in](el, e);
  });
  document.addEventListener('change', function (e) {
    var el = e.target.closest('[data-ch]');
    if (el && CH[el.dataset.ch]) CH[el.dataset.ch](el, e);
  });
  $('scrim').addEventListener('click', closeSheet);
  document.addEventListener('keydown', function (e) {
    if (!$('lock').hidden) {
      if (/^\d$/.test(e.key)) A.lockKey({ dataset: { v: e.key } });
      else if (e.key === 'Backspace') A.lockKey({ dataset: { v: 'del' } });
      else if (e.key === 'Enter') A.lockKey({ dataset: { v: 'ok' } });
      return;
    }
    if (e.key === 'Escape' && sheetView) closeSheet();
  });
  $('filepick').addEventListener('change', function () {
    var f = this.files && this.files[0];
    if (!f) return;
    if (f.size > 20 * 1048576) { toast('That file is too big to be a backup.'); return; }
    var r = new FileReader();
    r.onload = function () {
      var text = String(r.result || '');
      openBackup(text, '').then(function (parsed) { askRestore(parsed); }, function (err) {
        if (err.message === 'NEEDPASS') { restoreText = text; sheet(function () { return vRestorePass(''); }); }
        else toast(err.message, 4000);
      });
    };
    r.onerror = function () { toast("Couldn't read that file."); };
    r.readAsText(f);
  });

  // lock again after the app is put away; move "today" forward after midnight
  document.addEventListener('visibilitychange', function () {
    if (document.hidden) { hiddenAt = Date.now(); return; }
    var t = C.today();
    if (t !== T) {
      if (ui.day === T) ui.day = t;
      if (ui.draw.date === T) ui.draw.date = t;
      T = t;
      render();
    }
    var p = S().pin;
    if (p && hiddenAt && $('lock').hidden && Date.now() - hiddenAt >= (S().lockMinutes || 0) * 60000) showLock();
    hiddenAt = 0;
  });
  // keep the collection window dot honest while the app sits open
  setInterval(function () { if (ui.tab === 'today' && !sheetView && $('lock').hidden) render(); }, 60000);

  window.addEventListener('storage', function (e) {
    if (e.key === KEY) { data = load(); render(); }
  });

  applyTheme();
  render();
  if (S().pin) showLock();
  if (!NATIVE && 'serviceWorker' in navigator && /^https:$/.test(location.protocol)) {
    window.addEventListener('load', function () { navigator.serviceWorker.register('sw.js').catch(function () {}); });
  }
})();
