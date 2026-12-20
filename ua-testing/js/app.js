/* UA Desk: add people with their UAs a month, tap Draw, mark who tested. Swipe between days.
   Everything stays in this device's own storage; nothing is sent anywhere. */
(function () {
  'use strict';
  var C = window.UACore;
  var KEY = 'uadesk.v1';
  var BUILD = '__BUILD__';
  var NATIVE = window.UANative || null;
  var $ = function (id) { return document.getElementById(id); };

  // ---------- storage ----------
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
  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(data)); }
    catch (e) { toast("Couldn't save: this device's storage is full."); }
  }
  save(); // stores the simpler format if older data was carried over
  if (!NATIVE && navigator.storage && navigator.storage.persist) { try { navigator.storage.persist().catch(function () {}); } catch (e) {} }
  if (NATIVE && NATIVE.setBars) { try { NATIVE.setBars(false); } catch (e) {} }

  var cur = C.today();
  var lastToday = cur;
  var fresh = false; // rows fade in right after a draw
  var drawAnyway = false;
  var tab = 'day';

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (ch) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch];
    });
  }
  function plural(n, one, many) { return n + ' ' + (n === 1 ? one : (many || one + 's')); }
  function perText(p) { return (p.per === 1 ? '1 UA' : p.per + ' UAs') + ' a month'; }

  var toastTimer = null;
  function toast(msg, undo) {
    var t = $('toast');
    t.innerHTML = '<span>' + esc(msg) + '</span>' + (undo ? '<button id="undo">Undo</button>' : '');
    t.hidden = false;
    if (undo) $('undo').onclick = function () { t.hidden = true; undo(); };
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { t.hidden = true; }, undo ? 5000 : 2400);
  }

  // ---------- header and day ----------
  function kicker(d) {
    var t = C.today();
    if (d === t) return 'TODAY';
    if (d === C.addDays(t, 1)) return 'TOMORROW';
    if (d === C.addDays(t, -1)) return 'YESTERDAY';
    return C.longDate(d).split(', ')[1].toUpperCase();
  }
  function renderHeader() {
    var k = $('kicker');
    k.textContent = kicker(cur);
    k.classList.toggle('today', cur === C.today());
    $('date').textContent = C.title(cur);
    $('jump').value = cur;
  }
  function renderDay() {
    var day = data.days[cur];
    var h = '<div class="lane">';
    if (!data.people.length && !day) {
      h += '<div class="empty"><div class="big">Add your clients first</div>' +
        '<div>Their initials and how many UAs a month each one gets. Then tap Draw.</div>' +
        '<div class="btns" style="width:100%;max-width:300px"><button class="primary teal" data-act="tabClients">Add clients</button></div></div>';
    } else if (!day && !C.isTestingDay(cur) && !drawAnyway) {
      h += '<div class="offday"><div class="ring">No testing</div><div class="big">' + esc(C.title(cur).split(' ')[0]) + ' isn\'t a testing day</div>' +
        '<div>Testing days are Monday through Thursday.</div><button class="link" data-act="drawAnyway">Draw anyway</button></div>';
    } else if (!day) {
      var exp = C.expected(data, cur);
      var n = Math.round(exp * 10) / 10;
      h += '<div class="drawwrap"><button class="drawbtn" id="drawbtn" data-act="draw"><span id="drawlabel">Draw<small>' + esc(C.title(cur).split(' ')[0]) + '</small></span></button>' +
        '<div class="drawinfo">About <b>' + (n < 1 && n > 0 ? 'one or none' : n) + '</b> of ' + plural(data.people.length, 'client') + ' will likely be called, up to ' + C.MAX_PER_DAY + ', based on the UAs each still needs this month.' +
        (!C.isTestingDay(cur) ? '<br><span class="chipnote">Not a testing day</span>' : '') + '</div></div>';
    } else {
      var tally = C.tally(data, cur);
      var tested = day.picks.filter(function (p) { return p.status === 'tested'; }).length;
      if (!day.picks.length) {
        h += '<div class="empty"><div class="big">Nobody was drawn</div><div>No one is called in for ' + esc(C.title(cur)) + '.</div>' +
          '<button class="link" data-act="redraw">Draw again</button></div>';
      } else {
        h += '<div class="dhead"><span class="n">' + plural(day.picks.length, 'called', 'called') + '</span><span class="t">' +
          (tested ? tested + ' tested · ' : '') + (day.drawnAt ? 'drawn ' + esc(C.clock(day.drawnAt)) : '') + '</span></div><div class="picks">';
        day.picks.forEach(function (p, i) {
          var person = C.personById(data, p.pid);
          var t = tally.byPerson[p.pid] || { tested: 0 };
          var sub = person ? t.tested + ' of ' + person.per + ' tested in ' + C.monthName(cur) : 'No longer on the list';
          h += '<div class="pick ' + p.status + (fresh ? ' in' : '') + '"' + (fresh ? ' style="animation-delay:' + (i * 70) + 'ms"' : '') + '>' +
            '<div class="who"><div class="ini">' + esc(p.ini) + '</div><div class="sub">' + esc(sub) + '</div></div>' +
            '<button class="mark no' + (p.status === 'noshow' ? ' on' : '') + '" data-act="mark" data-i="' + i + '" data-v="noshow" aria-label="No-show"><svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18"/></svg></button>' +
            '<button class="mark ok' + (p.status === 'tested' ? ' on' : '') + '" data-act="mark" data-i="' + i + '" data-v="tested" aria-label="Tested"><svg viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg></button>' +
            '</div>';
        });
        h += '</div><button class="link" data-act="redraw">Draw again</button>';
      }
    }
    h += '</div>';
    $('day').innerHTML = h;
    fresh = false; drawAnyway = false;
  }
  function initialsShort(s) {
    var x = String(s || '').replace(/[^A-Za-z0-9]/g, '').toUpperCase();
    return x.slice(0, 3) || '?';
  }
  function render() { renderHeader(); renderDay(); if (tab === 'clients') renderClients(); }

  // ---------- day change and swipe (like Ledger) ----------
  var busy = false;
  function laneEl() { return $('day').querySelector('.lane'); }
  function go(delta) {
    if (busy) return; busy = true;
    var old = laneEl();
    if (old) { old.classList.add('slide'); old.style.transform = 'translateX(' + (-delta * 40) + '%)'; old.style.opacity = '0'; }
    setTimeout(function () {
      cur = C.addDays(cur, delta);
      render();
      $('day').scrollTop = 0;
      var el = laneEl();
      if (!el) { busy = false; return; }
      el.style.transform = 'translateX(' + (delta * 40) + '%)'; el.style.opacity = '0';
      void el.offsetWidth;
      el.classList.add('slide');
      el.style.transform = ''; el.style.opacity = '1';
      setTimeout(function () { el.classList.remove('slide'); busy = false; }, 230);
    }, 180);
  }
  function jumpTo(d) {
    if (d === cur || busy) return;
    cur = d; render(); $('day').scrollTop = 0;
  }
  (function swipe() {
    var vp = $('viewport');
    var x0 = 0, y0 = 0, t0 = 0, dx = 0, mode = '', el = null;
    vp.addEventListener('touchstart', function (e) {
      if (busy || e.touches.length > 1) return;
      x0 = e.touches[0].clientX; y0 = e.touches[0].clientY; t0 = Date.now(); dx = 0; mode = '';
    }, { passive: true });
    vp.addEventListener('touchmove', function (e) {
      if (busy) return;
      var ddx = e.touches[0].clientX - x0, ddy = e.touches[0].clientY - y0;
      if (!mode) { if (Math.abs(ddx) > 12 && Math.abs(ddx) > Math.abs(ddy) * 1.3) mode = 'h'; else if (Math.abs(ddy) > 12) mode = 'v'; }
      if (mode === 'h') {
        e.preventDefault(); dx = ddx; el = laneEl(); if (!el) return;
        el.style.transform = 'translateX(' + dx + 'px)'; el.style.opacity = String(1 - Math.min(0.6, Math.abs(dx) / 500));
      }
    }, { passive: false });
    vp.addEventListener('touchend', function () {
      if (mode !== 'h') return;
      var fast = Math.abs(dx) / Math.max(1, Date.now() - t0) > 0.5;
      if (Math.abs(dx) > 80 || (fast && Math.abs(dx) > 30)) go(dx < 0 ? 1 : -1);
      else if (el) { var l = el; l.classList.add('slide'); l.style.transform = ''; l.style.opacity = '1'; setTimeout(function () { l.classList.remove('slide'); }, 230); }
      mode = '';
    });
  })();

  // ---------- the draw ----------
  var rolling = false;
  function doDraw() {
    if (rolling || !data.people.length) return;
    rolling = true;
    var btn = $('drawbtn'), label = $('drawlabel');
    var names = data.people.map(function (p) { return initialsShort(p.ini); });
    btn.classList.add('rolling');
    var spin = setInterval(function () {
      label.innerHTML = '<span class="roll">' + esc(names[Math.floor(Math.random() * names.length)]) + '</span>';
    }, 70);
    var day = C.draw(data, cur); // the real pick uses the device's secure random source; the flicker is only for show
    save();
    setTimeout(function () {
      clearInterval(spin);
      rolling = false;
      fresh = true;
      render();
      if (navigator.vibrate) { try { navigator.vibrate(18); } catch (e) {} }
      if (!day.picks.length) toast('Nobody was drawn for ' + C.title(cur));
    }, 850);
  }

  // ---------- sheet ----------
  var sheetOpen = false;
  function sheet(html) {
    var sh = $('sheet'), sc = $('scrim');
    sh.innerHTML = '<div class="grab"></div>' + html;
    sh.hidden = false; sc.hidden = false; sheetOpen = true;
    requestAnimationFrame(function () { sh.classList.add('show'); sc.classList.add('show'); });
  }
  function closeSheet() {
    if (!sheetOpen) return;
    sheetOpen = false;
    var sh = $('sheet'), sc = $('scrim');
    sh.classList.remove('show'); sc.classList.remove('show');
    setTimeout(function () { if (!sheetOpen) { sh.hidden = true; sh.innerHTML = ''; sc.hidden = true; } }, 220);
  }
  var confirmRun = null;
  function confirmBox(kick, title, body, ok, danger, run) {
    confirmRun = run;
    sheet('<div class="sk">' + esc(kick) + '</div><div class="sh">' + esc(title) + '</div><div class="note" style="font-size:15px">' + body + '</div>' +
      '<div class="btns"><button class="ghost" data-act="closeSheet">Cancel</button><button class="primary' + (danger ? '' : ' teal') + '" data-act="confirmOk"' + (danger ? ' style="background:var(--bad);color:#2A0808"' : '') + '>' + esc(ok) + '</button></div>');
  }

  // ---------- clients tab ----------
  function setTab(t) {
    tab = t;
    $('dayview').hidden = t !== 'day';
    $('clients').hidden = t !== 'clients';
    $('tab-day').classList.toggle('on', t === 'day');
    $('tab-clients').classList.toggle('on', t === 'clients');
    if (t === 'clients') { renderClients(); $('clients').scrollTop = 0; } else render();
  }
  function renderClients(keepFocus) {
    var pg = $('clients');
    var t0 = C.today();
    var t = C.tally(data, t0);
    var list = data.people.slice().sort(C.byIni);
    var lastPer = renderClients.per || 4;
    var h = '<div class="chead"><div class="kicker today">' + esc(C.monthName(t0).toUpperCase()) + '</div><h1>Clients</h1>' +
      '<div class="tally"><div class="g"><b>' + t.tested + '</b><span>Tested</span></div><div class="r"><b>' + t.noshow + '</b><span>No-shows</span></div><div><b>' + list.length + '</b><span>Clients</span></div></div></div>' +
      '<div class="inner"><div class="sec">';
    h += '<div class="addcard"><div class="addrow"><input id="newini" placeholder="Initials" autocomplete="off" autocapitalize="characters" maxlength="12" enterkeyhint="next">' +
      '<input id="newper" class="num" type="number" inputmode="decimal" min="0" max="31" step="0.5" value="' + esc(lastPer) + '" enterkeyhint="done" aria-label="UAs a month">' +
      '<button class="addbtn" data-act="addPerson">Add</button></div>' +
      '<div class="addhint"><span>Initials</span><span style="text-align:center">UAs a month</span><span style="width:66px"></span></div></div>';
    var cap = C.capacity(data, t0);
    if (cap.need > cap.room) h += '<div class="note" style="margin:12px 4px 0;color:var(--bad)">These clients need ' + cap.need + ' UAs this month, but ' + cap.perDay + ' a day on Monday to Thursday only leaves room for ' + cap.room + '. Some will fall short.</div>';
    h += '<h3>THIS MONTH</h3>';
    if (!list.length) h += '<div class="card"><div class="listempty">No clients yet. Add each person\'s initials and how many UAs a month they get.</div></div>';
    else {
      h += '<div class="card">' + list.map(function (p) {
        var bp = t.byPerson[p.id] || { tested: 0, noshow: 0 };
        var done = bp.tested;
        var pct = p.per ? Math.min(100, Math.round(done / p.per * 100)) : 0;
        return '<button class="prow" data-act="editPerson" data-id="' + p.id + '"><div class="who"><div class="ini">' + esc(p.ini) + '</div>' +
          '<div class="bar"><i class="' + (done >= p.per && p.per ? 'full' : '') + '" style="width:' + pct + '%"></i></div></div>' +
          '<div class="rt"><b>' + done + ' of ' + esc(p.per) + '</b>' + (bp.noshow ? bp.noshow + ' no-show' + (bp.noshow === 1 ? '' : 's') : 'tested') + '</div></button>';
      }).join('') + '</div>';
    }
    h += '<h3>BACKUP</h3><div class="stack"><button class="ghost" data-act="backup">Save a backup file</button><button class="ghost" data-act="restore">Restore from a backup</button></div>' +
      '<div class="note" style="margin:10px 4px 0">' + (data.backedUpAt ? 'Last backup ' + esc(C.longDate(C.ymd(new Date(data.backedUpAt)))) + '. ' : '') +
      'Everything stays on this device. A backup file is how you move it to a new phone or hand it to the next person.</div>' +
      '<div class="btns" style="justify-content:center"><button class="dangerbtn" data-act="eraseAll">Erase everything</button></div>' +
      '<div class="ver">UA Desk' + (BUILD.indexOf('__') === 0 ? '' : ' · build ' + esc(BUILD)) + '</div>';
    h += '</div></div>';
    pg.innerHTML = h;
    if (keepFocus) { var i = $('newini'); if (i) i.focus(); }
  }
  function addPerson() {
    var ini = C.cleanIni($('newini').value);
    var per = C.cleanPer($('newper').value);
    if (!ini) { toast('Type their initials'); $('newini').focus(); return; }
    data.people.push(C.person(ini, per));
    renderClients.per = per;
    save();
    renderClients(true);
    toast(ini + ' added');
  }
  function editPerson(id) {
    var p = C.personById(data, id); if (!p) return;
    editing = id;
    sheet('<div class="sk">PERSON</div><div class="sh">' + esc(p.ini) + '</div>' +
      '<div class="two"><div><div class="lab" style="margin-top:0">Initials</div><input id="edini" value="' + esc(p.ini) + '" maxlength="12" autocomplete="off" autocapitalize="characters"></div>' +
      '<div><div class="lab" style="margin-top:0">UAs a month</div><input id="edper" type="number" inputmode="decimal" min="0" max="31" step="0.5" value="' + esc(p.per) + '"></div></div>' +
      '<div class="btns"><button class="dangerbtn" data-act="removePerson">Remove</button><button class="primary teal" data-act="savePerson">Save</button></div>');
  }
  var editing = null;

  // ---------- files ----------
  function saveFile(name, mime, text) {
    if (NATIVE && NATIVE.saveFile) {
      return new Promise(function (res) {
        window.UANativeSaved = function (ok) { window.UANativeSaved = null; if (ok) toast('Saved'); res(!!ok); };
        try { NATIVE.saveFile(name, mime, text); } catch (e) { window.UANativeSaved = null; res(false); }
      });
    }
    try {
      var url = URL.createObjectURL(new Blob([text], { type: mime }));
      var a = document.createElement('a');
      a.href = url; a.download = name;
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(function () { URL.revokeObjectURL(url); }, 4000);
      toast('Saved to your downloads');
      return Promise.resolve(true);
    } catch (e) { toast("Couldn't save the file"); return Promise.resolve(false); }
  }

  // ---------- actions ----------
  var A = {
    draw: doDraw,
    tabClients: function () { setTab('clients'); },
    drawAnyway: function () { drawAnyway = true; renderDay(); },
    closeSheet: closeSheet,
    mark: function (el) {
      var day = data.days[cur]; if (!day) return;
      var p = day.picks[+el.dataset.i]; if (!p) return;
      p.status = p.status === el.dataset.v ? 'called' : el.dataset.v;
      save(); renderDay();
    },
    redraw: function () {
      var day = data.days[cur]; if (!day) return;
      var marked = day.picks.filter(function (p) { return p.status !== 'called'; }).length;
      confirmBox(C.title(cur).toUpperCase(), 'Draw again?', 'This replaces ' + (day.picks.length ? 'the ' + plural(day.picks.length, 'person', 'people') + ' called' : 'today\'s draw') + '.' +
        (marked ? ' The ' + plural(marked, 'mark') + ' you made will be cleared.' : ''), 'Draw again', false, function () {
          delete data.days[cur]; save(); render(); setTimeout(doDraw, 60);
        });
    },
    confirmOk: function () { var r = confirmRun; confirmRun = null; closeSheet(); if (r) r(); },
    addPerson: addPerson,
    editPerson: function (el) { editPerson(el.dataset.id); },
    savePerson: function () {
      var p = C.personById(data, editing); if (!p) return;
      var ini = C.cleanIni($('edini').value);
      if (!ini) { toast('Type their initials'); return; }
      p.ini = ini; p.per = C.cleanPer($('edper').value);
      Object.keys(data.days).forEach(function (k) { data.days[k].picks.forEach(function (x) { if (x.pid === p.id) x.ini = ini; }); });
      save(); closeSheet(); renderClients();
    },
    removePerson: function () {
      var idx = -1;
      data.people.forEach(function (x, i) { if (x.id === editing) idx = i; });
      if (idx < 0) return;
      var gone = data.people.splice(idx, 1)[0];
      save(); closeSheet(); renderClients();
      toast(gone.ini + ' removed', function () { data.people.splice(idx, 0, gone); save(); renderClients(); });
    },
    backup: function () {
      saveFile('ua-desk-backup-' + C.today() + '.json', 'application/json', C.backup(data)).then(function (ok) {
        if (ok) { data.backedUpAt = new Date().toISOString(); save(); renderClients(); }
      });
    },
    restore: function () { var f = $('filepick'); f.value = ''; f.click(); },
    eraseAll: function () {
      confirmBox('THIS DEVICE', 'Erase everything?', 'Removes every person and every day this app keeps on this device. Save a backup first if you might need it.', 'Erase', true, function () {
        data = C.blank(); save(); renderClients(); render(); toast('Everything was erased');
      });
    }
  };

  document.addEventListener('click', function (e) {
    var el = e.target.closest('[data-act]');
    if (!el) return;
    var fn = A[el.dataset.act];
    if (fn) { e.preventDefault(); fn(el, e); }
  });
  $('prev').onclick = function () { go(-1); };
  $('next').onclick = function () { go(1); };
  $('tab-day').onclick = function () { setTab('day'); };
  $('tab-clients').onclick = function () { setTab('clients'); };
  $('date').onclick = function () {
    var j = $('jump');
    try { if (j.showPicker) { j.showPicker(); return; } } catch (e) {}
    j.focus(); j.click();
  };
  $('jump').onchange = function () { if (C.isDate(this.value)) jumpTo(this.value); };
  $('scrim').onclick = closeSheet;
  document.addEventListener('keydown', function (e) {
    if (e.target && e.target.tagName === 'INPUT') {
      if (e.key === 'Enter' && e.target.id === 'newini') { e.preventDefault(); $('newper').focus(); $('newper').select(); }
      else if (e.key === 'Enter' && e.target.id === 'newper') { e.preventDefault(); addPerson(); }
      else if (e.key === 'Enter' && (e.target.id === 'edini' || e.target.id === 'edper')) { e.preventDefault(); A.savePerson(); }
      return;
    }
    if (e.key === 'Escape' && sheetOpen) closeSheet();
    if (sheetOpen || tab !== 'day') return;
    if (e.key === 'ArrowLeft') go(-1);
    else if (e.key === 'ArrowRight') go(1);
  });
  $('filepick').addEventListener('change', function () {
    var f = this.files && this.files[0];
    if (!f) return;
    if (f.size > 10 * 1048576) { toast("That file is too big to be a backup"); return; }
    var r = new FileReader();
    r.onload = function () {
      var parsed;
      try { parsed = C.readBackup(String(r.result || '')); } catch (err) { toast(err.message); return; }
      var d = parsed.data;
      confirmBox('RESTORE', 'Replace what\'s here?', 'The backup has ' + plural(d.people.length, 'person', 'people') + ' and ' + plural(Object.keys(d.days).length, 'day') + ' of draws.' +
        (data.people.length ? ' What\'s on this device now will be replaced.' : ''), 'Restore', false, function () {
          data = d; data.backedUpAt = new Date().toISOString(); save(); renderClients(); render(); toast('Backup restored');
        });
    };
    r.onerror = function () { toast("Couldn't read that file"); };
    r.readAsText(f);
  });

  // Android back: close the panel first, then leave
  window.uaBack = function () {
    if (sheetOpen) { closeSheet(); return true; }
    if (tab !== 'day') { setTab('day'); return true; }
    if (cur !== C.today()) { jumpTo(C.today()); return true; }
    return false;
  };

  // after midnight, move "today" forward if you were on it
  document.addEventListener('visibilitychange', function () {
    if (document.hidden) return;
    var t = C.today();
    if (t !== lastToday) { if (cur === lastToday) cur = t; lastToday = t; render(); }
  });
  window.addEventListener('storage', function (e) { if (e.key === KEY) { data = load(); render(); } });

  render();
  if (!NATIVE && 'serviceWorker' in navigator && location.protocol === 'https:') {
    window.addEventListener('load', function () { navigator.serviceWorker.register('sw.js').catch(function () {}); });
  }
})();
