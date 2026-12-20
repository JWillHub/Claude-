/* Grant Finder - searches public grant listings for peer support, mental health and recovery programs,
   and helps start an application draft. Everything you type stays on this device (localStorage). */
(function () {
  'use strict';

  var DATA_URL = 'https://raw.githubusercontent.com/JWillHub/Claude-/grants-data/grants.json';
  var API = 'https://api.grants.gov/v1/api/';
  var LS = { data: 'gf.data', drafts: 'gf.drafts', org: 'gf.org', saved: 'gf.saved', prefs: 'gf.prefs' };

  var $ = function (id) { return document.getElementById(id); };
  var esc = function (s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  };
  var load = function (k, d) { try { var v = JSON.parse(localStorage.getItem(k)); return v == null ? d : v; } catch (e) { return d; } };
  var save = function (k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) { toast('Could not save on this device'); } };

  var state = {
    data: null,
    group: 'all',
    prefs: Object.assign({ all: false, sort: 'fit', saved: false }, load(LS.prefs, {})),
    saved: load(LS.saved, {}),
    drafts: load(LS.drafts, []),
    org: load(LS.org, {}),
    live: null
  };

  var GROUPS = [
    { id: 'all', label: 'All' },
    { id: 'samhsa', label: 'SAMHSA', test: function (g) { return /^HHS-SAMHS/.test(g.agencyCode); } },
    { id: 'hrsa', label: 'HRSA', test: function (g) { return /^HHS-HRSA/.test(g.agencyCode); } },
    { id: 'justice', label: 'Justice', test: function (g) { return /^USDOJ/.test(g.agencyCode); } },
    { id: 'veterans', label: 'Veterans', test: function (g) { return /^VA/.test(g.agencyCode) || g.topics.indexOf('veteran') > -1; } },
    { id: 'rural', label: 'Rural', test: function (g) { return g.topics.indexOf('rural') > -1; } },
    { id: 'soon', label: 'Closing in 30 days', test: function (g) { var d = daysLeft(g.closeDate); return d != null && d >= 0 && d <= 30; } },
    { id: 'upcoming', label: 'Coming soon', test: function (g) { return g.status === 'forecasted'; } }
  ];

  /* ---------- helpers ---------- */
  function today() { var d = new Date(); d.setHours(0, 0, 0, 0); return d; }
  function parseDate(s) { if (!s) return null; var p = s.split('-'); return new Date(+p[0], +p[1] - 1, +p[2]); }
  function daysLeft(s) { var d = parseDate(s); if (!d) return null; return Math.round((d - today()) / 864e5); }
  function fmtDate(s) {
    var d = parseDate(s); if (!d) return '';
    return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
  }
  function fmtMoney(n) {
    if (!n) return '';
    if (n >= 1e6) return '$' + (n / 1e6).toFixed(n % 1e6 ? 1 : 0) + 'M';
    if (n >= 1e3) return '$' + Math.round(n / 1e3) + 'K';
    return '$' + n;
  }
  function shortElig(t) {
    return t.replace(/ \(see text field.*$/i, '').replace(/, other than institutions of higher education/i, '')
      .replace(/Unrestricted \(i\.e\., open to any type of entity above\).*$/i, 'Anyone (unrestricted)');
  }
  var tt;
  function toast(msg) { var t = $('toast'); t.textContent = msg; t.hidden = false; clearTimeout(tt); tt = setTimeout(function () { t.hidden = true; }, 2200); }
  function uid() { return Date.now().toString(36) + Math.random().toString(36).slice(2, 6); }

  /* ---------- data ---------- */
  function loadData() {
    var cached = load(LS.data, null);
    if (cached) { state.data = cached; renderList(); }
    fetch(DATA_URL + '?t=' + Math.floor(Date.now() / 36e5), { cache: 'no-store' })
      .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
      .then(function (d) { state.data = d; save(LS.data, d); renderList(); })
      .catch(function () {
        if (!cached) $('meta').textContent = 'Could not load the grant list. Check your connection and reopen the app.';
        else $('meta').textContent += ' (offline copy)';
      });
  }

  function filtered() {
    if (!state.data) return [];
    var q = $('q').value.trim().toLowerCase();
    var grp = GROUPS.filter(function (g) { return g.id === state.group; })[0];
    var p = state.prefs;
    var out = state.data.grants.filter(function (g) {
      if (p.saved && !state.saved[g.id]) return false;
      if (!p.all && !fitsLocal(g)) return false;
      if (grp && grp.test && !grp.test(g)) return false;
      if (q) {
        var hay = (g.title + ' ' + g.agency + ' ' + g.number + ' ' + g.summary + ' ' + g.topics.join(' ')).toLowerCase();
        var words = q.split(/\s+/);
        for (var i = 0; i < words.length; i++) if (hay.indexOf(words[i]) < 0) return false;
      }
      return true;
    });
    if (p.sort === 'deadline') {
      out.sort(function (a, b) {
        var da = daysLeft(a.closeDate), db = daysLeft(b.closeDate);
        if (da == null || da < 0) da = 1e6; if (db == null || db < 0) db = 1e6;
        return da - db;
      });
    }
    return out;
  }

  /* A local community nonprofit's view: the nightly build marks each grant fitsLocal.
     Live results only have a title, so they get a title check. */
  var NOT_LOCAL_TITLE = /technical assistance|\bTA center|training and technical|\bevaluation\b|national (center|network|coordinat)|coordinating center|invited to apply|limited competition|single source|\bHIV\b|maternal|pregnan|postpartum|dislocated worker|\btribal\b|\bIndian\b|for states\b|state pilot|\bguam\b|campus|universit|construction|legacy grant|fishing|immuniz|solid waste|graduate medical|independent living|health information center|competing continuation|data access|public health infrastructure|global|international|residency|health value|assessment program|obstetric|primary care association|state awards|appalachia|restoration|landscape|national rural|school lunch/i;
  function fitsLocal(g) {
    if (g.fitsLocal != null) return g.fitsLocal;
    return !g.research && !NOT_LOCAL_TITLE.test(g.title || '') && !UNRELATED_AGENCY.test(g.agencyCode || '');
  }
  function hiddenWhy(g) {
    if (g.hiddenWhy) return g.hiddenWhy;
    if (g.research) return 'Research grant';
    return fitsLocal(g) ? '' : 'National, technical assistance, or a different focus';
  }

  /* ---------- find view ---------- */
  function renderChips() {
    $('groups').innerHTML = GROUPS.map(function (g) {
      return '<button class="chip' + (state.group === g.id ? ' on' : '') + '" data-g="' + g.id + '">' + esc(g.label) + '</button>';
    }).join('');
    var p = state.prefs;
    $('toggles').innerHTML = [
      ['sort', p.sort === 'deadline' ? 'Sort: deadline' : 'Sort: best fit', true],
      ['all', 'Show all grants', p.all],
      ['saved', 'Saved only', p.saved]
    ].map(function (t) {
      return '<button class="chip tog' + (t[2] ? ' on' : '') + '" data-t="' + t[0] + '">' + esc(t[1]) + '</button>';
    }).join('');
  }

  function dueHtml(g) {
    var d = daysLeft(g.closeDate);
    if (d == null) return '<div class="due"><b>&mdash;</b>no date yet</div>';
    if (g.estimated) {
      if (d < 0) return '<div class="due"><b>TBD</b>est. date passed</div>';
      return '<div class="due"><b>' + d + 'd</b>est. due</div>';
    }
    var cls = d <= 14 ? ' urgent' : d <= 30 ? ' soon' : '';
    return '<div class="due' + cls + '"><b>' + (d === 0 ? 'Today' : d + 'd') + '</b>' + esc(fmtDate(g.closeDate)) + '</div>';
  }

  function cardHtml(g) {
    var tags = [];
    if (state.saved[g.id]) tags.push('<span class="tag ok">&#9733; Saved</span>');
    if (g.status === 'forecasted') tags.push('<span class="tag fc">Coming soon</span>');
    if (g.awardCeiling) tags.push('<span class="tag money">Up to ' + fmtMoney(g.awardCeiling) + '</span>');
    if (g.ruralOnly) tags.push('<span class="tag">Rural areas only</span>');
    if (!fitsLocal(g)) tags.push('<span class="tag">' + esc(hiddenWhy(g)) + '</span>');
    return '<button class="card" data-id="' + esc(g.id) + '"><div class="g-top"><div><div class="g-title">' + esc(g.title) +
      '</div><div class="g-agency">' + esc(g.agency) + '</div></div>' + dueHtml(g) + '</div>' +
      (tags.length ? '<div class="tags">' + tags.join('') + '</div>' : '') + '</button>';
  }

  function renderList() {
    renderChips();
    if (!state.data) return;
    var list = filtered();
    var upd = new Date(state.data.updated);
    var hiddenCount = state.prefs.all ? 0 : state.data.grants.filter(function (g) { return !fitsLocal(g); }).length;
    $('meta').textContent = list.length + (state.prefs.all ? ' grants' : ' grants a local nonprofit can apply for') +
      (hiddenCount ? ' · ' + hiddenCount + ' hidden' : '') + ' · updated ' +
      upd.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
    var q = $('q').value.trim();
    var html = list.slice(0, 150).map(cardHtml).join('');
    if (!list.length) html = '<div class="empty">No grants match these filters.' + (q ? '' : '<br>Try turning off a filter.') + '</div>';
    if (q) html += '<button class="btn ghost" id="liveBtn">Search all of Grants.gov for &ldquo;' + esc(q) + '&rdquo;</button>';
    $('list').innerHTML = html;
  }

  /* ---------- live search (straight from Grants.gov) ---------- */
  function apiPost(path, body) {
    // text/plain keeps the browser from sending a pre-check request that Grants.gov turns away.
    return fetch(API + path, { method: 'POST', headers: { 'Content-Type': 'text/plain;charset=UTF-8' }, body: JSON.stringify(body) })
      .then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
      .then(function (j) { if (j.errorcode && j.errorcode !== 0) throw new Error(j.msg || 'error'); return j.data; });
  }

  var RESEARCH_RE = /\b(R0\d|R1\d|R2\d|R3\d|R4\d|R6\d|U0\d|U1\d|U2\w|U5\d|UG3|P50|K\d\d|T32|F3\d|D43|DP\d|RM1|clinical trial|research|genomic|neuroscience|biomarker|laborator|epidemiolog|mechanis|toxicolog)/i;
  var UNRELATED_AGENCY = /^(NSF|NASA|DOS|DOE|DOI|EPA|DOC|DOD|NEH|NEA|MCC|USDA-NIFA|DOT)/;
  function decode(s) { var x = document.createElement('textarea'); x.innerHTML = s || ''; return x.value; }

  function liveSearch(q) {
    $('live').innerHTML = '<div class="meta">Searching Grants.gov…</div>';
    apiPost('search2', { keyword: q, oppStatuses: 'forecasted|posted', rows: 100 }).then(function (d) {
      var hits = (d && d.oppHits) || [];
      state.live = hits;
      var known = {};
      (state.data ? state.data.grants : []).forEach(function (g) { known[g.id] = g; });
      var ql = q.toLowerCase(), hidden = 0;
      var list = hits.map(function (h) {
        var g = known[h.id] || liveToGrant(h);
        var rank = (known[h.id] ? 4 : 0) + (g.title.toLowerCase().indexOf(ql) > -1 ? 3 : 0) + (/^HHS-SAMHS|^HHS-HRSA|^USDOJ|^VA/.test(g.agencyCode) ? 2 : 0);
        return { g: g, rank: rank };
      }).filter(function (x) {
        var g = x.g;
        if (!state.prefs.all && !fitsLocal(g)) { hidden++; return false; }
        return true;
      }).sort(function (a, b) { return b.rank - a.rank; });
      $('live').innerHTML = '<div class="livehead"><b>' + list.length + ' matches on Grants.gov' +
        (d.hitCount > 100 ? ' (from the first 100 of ' + d.hitCount + ')' : '') + '</b><button id="liveClose">Close</button></div>' +
        (hidden ? '<div class="meta">' + hidden + ' hidden that a local nonprofit likely can\'t apply for. Turn on "Show all grants" to see them.</div>' : '') +
        list.map(function (x) { return cardHtml(x.g); }).join('') +
        '<div class="meta">End of live results. Saved list below.</div>';
      $('main').scrollTop = 0;
    }).catch(function () {
      $('live').innerHTML = '<div class="empty">Grants.gov didn\'t answer the live search. The saved list below still works, ' +
        'and you can search <a href="https://www.grants.gov/search-grants" target="_blank" rel="noopener">on Grants.gov itself</a>.</div>';
    });
  }

  function isoFromMDY(s) { var m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(s || ''); return m ? m[3] + '-' + m[1] + '-' + m[2] : ''; }
  function liveToGrant(h) {
    return {
      id: String(h.id), number: h.number || '', title: decode(h.title), agency: decode(h.agency).replace(/\bAdminis$/, 'Administration'), agencyCode: h.agencyCode || '',
      research: /^HHS-NIH/.test(h.agencyCode || '') || RESEARCH_RE.test(h.title || ''),
      status: (h.oppStatus || '').toLowerCase(), closeDate: isoFromMDY(h.closeDate), openDate: isoFromMDY(h.openDate),
      estimated: (h.oppStatus || '').toLowerCase() === 'forecasted', eligibleTypes: [], eligibilityText: '', summary: '',
      topics: [], link: 'https://www.grants.gov/search-results-detail/' + h.id, live: true
    };
  }

  function grantById(id) {
    var all = (state.data ? state.data.grants : []);
    for (var i = 0; i < all.length; i++) if (all[i].id === id) return all[i];
    var lv = state.live || [];
    for (var j = 0; j < lv.length; j++) if (String(lv[j].id) === id) return liveToGrant(lv[j]);
    for (var k = 0; k < state.drafts.length; k++) if (state.drafts[k].grant && state.drafts[k].grant.id === id) return state.drafts[k].grant;
    return null;
  }

  /* ---------- grant detail ---------- */
  function openGrant(id) {
    var g = grantById(id); if (!g) return;
    renderGrant(g);
    $('sheet').hidden = false; $('sheet').scrollTop = 0;
    history.pushState({ s: 'grant' }, '');
    if (g.live && !g.hasDetail) fillLive(g);
  }

  function fillLive(g) {
    apiPost('fetchOpportunity', { opportunityId: +g.id }).then(function (d) {
      var s = d.synopsis || d.forecast || {};
      var strip = function (t) { var x = document.createElement('div'); x.innerHTML = String(t || '').replace(/<br\s*\/?>|<\/p>/gi, '\n'); return x.textContent.trim(); };
      g.summary = strip(s.synopsisDesc || s.forecastDesc).slice(0, 2500);
      g.eligibleTypes = (s.applicantTypes || []).map(function (a) { return a.description; });
      g.eligibilityText = strip(s.applicantEligibilityDesc).slice(0, 1500);
      g.awardCeiling = +String(s.awardCeiling || '').replace(/,/g, '') || null;
      g.awardFloor = +String(s.awardFloor || '').replace(/,/g, '') || null;
      g.totalFunding = +String(s.estimatedFunding || '').replace(/,/g, '') || null;
      g.contactEmail = s.agencyContactEmail || '';
      g.nonprofitOK = g.eligibleTypes.some(function (t) { return /^(Nonprofits|Unrestricted)/.test(t); });
      g.hasDetail = true;
      if (!$('sheet').hidden) renderGrant(g);
    }).catch(function () {});
  }

  function renderGrant(g) {
    var saved = !!state.saved[g.id];
    var d = daysLeft(g.closeDate);
    var due = g.closeDate ? fmtDate(g.closeDate) + (g.estimated ? ' (estimated)' : '') : 'Not posted yet';
    var left = d == null ? '' : g.estimated && d < 0 ? 'estimate passed' : d < 0 ? 'closed' : d === 0 ? 'today' : d + ' days left';
    var award = g.awardCeiling ? (g.awardFloor ? fmtMoney(g.awardFloor) + ' to ' : 'Up to ') + fmtMoney(g.awardCeiling) : 'See listing';
    var elig = (g.eligibleTypes || []).map(function (t) { return '<li>' + esc(shortElig(t)) + '</li>'; }).join('');
    $('sheetBody').innerHTML =
      '<div class="kicker">' + esc(g.status === 'forecasted' ? 'COMING SOON · FORECAST' : 'OPEN NOW') + '</div>' +
      '<div class="d-title">' + esc(g.title) + '</div>' +
      '<div class="d-sub">' + esc(g.agency) + (g.number ? ' · ' + esc(g.number) : '') + '</div>' +
      '<div class="facts">' +
        '<div class="fact"><span>DEADLINE</span><b>' + esc(due) + '</b>' + (left ? '<div class="small">' + esc(left) + '</div>' : '') + '</div>' +
        '<div class="fact"><span>AWARD SIZE</span><b>' + esc(award) + '</b></div>' +
        '<div class="fact"><span>TOTAL FUNDING</span><b>' + esc(g.totalFunding ? fmtMoney(g.totalFunding) : 'See listing') + '</b></div>' +
        '<div class="fact"><span>AWARDS</span><b>' + esc(g.awards ? '~' + g.awards : 'See listing') + '</b></div>' +
      '</div>' +
      (!fitsLocal(g) ? '<div class="rule"><b>Probably not for a local nonprofit:</b> ' + esc(hiddenWhy(g)) + '. Check who can apply below.</div>' : '') +
      (g.ruralOnly ? '<div class="rule"><b>Rural areas only.</b> The work has to serve HRSA-designated rural counties or census tracts. <a href="https://data.hrsa.gov/topics/rural-health/rural-health-eligibility" target="_blank" rel="noopener">Check an address or county with HRSA\'s rural lookup</a>.</div>' : '') +
      '<div class="rule"><b>Check the grant\'s own rules.</b> This is a short summary from Grants.gov. Read the full notice on the official page for eligibility, deadlines, required forms and match rules before you apply.</div>' +
      '<a class="btn primary" href="' + esc(g.link) + '" target="_blank" rel="noopener">Open the official listing</a>' +
      '<div class="btnrow"><button class="btn ghost" id="startDraft">Start a draft</button>' +
      '<button class="btn ghost" id="saveGrant">' + (saved ? '&#9733; Saved' : '&#9734; Save') + '</button></div>' +
      '<h2 class="sec">Who can apply</h2>' +
      (elig ? '<ul class="elig">' + elig + '</ul>' : '<div class="small">' + (g.live && !g.hasDetail ? 'Loading…' : 'Not listed. See the official page.') + '</div>') +
      (g.eligibilityText ? '<div class="body" style="margin-top:10px">' + esc(g.eligibilityText) + '</div>' : '') +
      '<h2 class="sec">What it funds</h2>' +
      '<div class="body">' + esc(g.summary || (g.live && !g.hasDetail ? 'Loading…' : 'No summary. See the official page.')) + '</div>' +
      (g.contactEmail ? '<h2 class="sec">Contact</h2><div class="body">' + esc(g.contactName ? g.contactName + '\n' : '') +
        '<a href="mailto:' + esc(g.contactEmail) + '">' + esc(g.contactEmail) + '</a></div>' : '') +
      ((g.topics || []).length ? '<h2 class="sec">Why it showed up</h2><div class="tags">' + g.topics.map(function (t) { return '<span class="tag">' + esc(t) + '</span>'; }).join('') + '</div>' : '');
    $('startDraft').onclick = function () { newDraft(g); };
    $('saveGrant').onclick = function () {
      if (state.saved[g.id]) delete state.saved[g.id]; else state.saved[g.id] = 1;
      save(LS.saved, state.saved); renderGrant(g); renderList();
    };
  }

  /* ---------- org profile ---------- */
  var ORG_FIELDS = [
    ['name', 'Organization or program name', 'The applicant name. Use a placeholder until it\'s approved.'],
    ['mission', 'Mission', 'One or two sentences on why the program exists.'],
    ['area', 'Service area', 'For example: Leavenworth County, Kansas.'],
    ['who', 'Who you serve', 'Adults in recovery, people leaving jail, veterans, families…'],
    ['services', 'Peer support services', 'Groups, one-on-one peer support, recovery coaching, warm handoffs…'],
    ['team', 'Team and lived experience', 'Certified peer specialists, years of experience, training.'],
    ['results', 'Results so far', 'People served, groups held, outcomes, stories (no names).']
  ];
  function orgFilled() { return ORG_FIELDS.filter(function (f) { return (state.org[f[0]] || '').trim(); }).length; }
  function renderOrgCard() {
    var n = orgFilled();
    $('orgCard').innerHTML = '<div class="g-title"><span>Program profile</span><button class="back" id="orgEdit">' + (n ? 'Edit' : 'Fill in') + '</button></div>' +
      '<div class="small">' + (n ? n + ' of ' + ORG_FIELDS.length + ' filled. New drafts start with these answers.' :
        'Fill this in once and every new draft starts with it, so you aren\'t retyping the same answers.') + '</div>';
    $('orgEdit').onclick = openOrg;
  }
  function openOrg() {
    $('orgBody').innerHTML = '<div class="d-title">Program profile</div><div class="small">Saved only on this device.</div>' +
      ORG_FIELDS.map(function (f) {
        return '<div class="field"><label for="org-' + f[0] + '">' + esc(f[1]) + '</label><p class="hint">' + esc(f[2]) + '</p>' +
          (f[0] === 'name' || f[0] === 'area' ? '<input id="org-' + f[0] + '" data-k="' + f[0] + '">' : '<textarea id="org-' + f[0] + '" data-k="' + f[0] + '"></textarea>') + '</div>';
      }).join('');
    ORG_FIELDS.forEach(function (f) {
      var el = $('org-' + f[0]); el.value = state.org[f[0]] || '';
      el.oninput = function () { state.org[f[0]] = el.value; save(LS.org, state.org); };
    });
    $('orgSheet').hidden = false; $('orgSheet').scrollTop = 0;
    history.pushState({ s: 'org' }, '');
  }

  /* ---------- drafts ---------- */
  var SECTIONS = [
    ['summary', 'Project summary', 'In a few sentences: who you are, what you\'ll do with this money, for whom, and what will change.'],
    ['need', 'Statement of need', 'The problem in your area, with local numbers (overdose deaths, wait times, people without support). Name your sources.'],
    ['program', 'Program description', 'What the peer support program does week to week, who delivers it, and how people are referred and connected.'],
    ['goals', 'Goals and objectives', 'Two to four goals, each with measurable objectives (how many, by when).'],
    ['peer', 'Peer approach and lived experience', 'How lived experience shapes the work, peer training and certification, supervision.'],
    ['partners', 'Partners', 'Who you work with: clinics, courts, housing, hospitals, recovery groups. Letters of support you can get.'],
    ['eval', 'Evaluation', 'What you\'ll measure, how you\'ll collect it, and who reports it.'],
    ['budget', 'Budget notes', 'Staff time, training, travel, supplies. Check the notice for what costs are allowed and whether a match is required.'],
    ['sustain', 'Sustainability', 'How the work continues after the grant ends (billing, other funders, partners).'],
    ['checklist', 'My checklist for this grant', 'Things to confirm in the official notice: eligibility, page limits, required forms, registrations, letters, deadline time zone.']
  ];

  function seedText(key, g) {
    var o = state.org, out = [];
    var name = (o.name || '').trim() || '[Program name]';
    if (key === 'summary') {
      out.push(name + (o.area ? ' serves ' + o.area.trim() : '') + '. ' + (o.mission ? o.mission.trim() : ''));
      out.push('With funding from ' + (g.agency || 'this program') + ' (' + (g.title || '') + '), we will …');
    } else if (key === 'need') {
      if (o.who) out.push('Who we serve: ' + o.who.trim());
      out.push('Local need: …');
    } else if (key === 'program' && o.services) out.push(o.services.trim());
    else if (key === 'peer' && o.team) out.push(o.team.trim());
    else if (key === 'eval' && o.results) out.push('Results so far: ' + o.results.trim());
    else if (key === 'checklist') {
      out.push('[ ] Read the full notice: ' + (g.link || ''));
      out.push('[ ] Confirm we are an eligible applicant type');
      out.push('[ ] Deadline: ' + (g.closeDate ? fmtDate(g.closeDate) + (g.estimated ? ' (estimated)' : '') : 'not posted yet') + ' (check the time and time zone)');
      out.push('[ ] SAM.gov registration and UEI number are active');
      out.push('[ ] Grants.gov account and roles are set up');
      out.push('[ ] Page limits and required attachments');
      out.push('[ ] Cost sharing or match required?');
      out.push('[ ] Letters of support');
      return out.join('\n');
    }
    return out.join('\n\n');
  }

  function newDraft(g) {
    var d = { id: uid(), created: Date.now(), updated: Date.now(), grant: g, title: g.title || 'Untitled', s: {} };
    SECTIONS.forEach(function (sec) { d.s[sec[0]] = seedText(sec[0], g); });
    state.drafts.unshift(d); save(LS.drafts, state.drafts);
    $('sheet').hidden = true;
    switchTab('drafts');
    openDraft(d.id, true);
    toast('Draft started');
  }

  function findDraft(id) { for (var i = 0; i < state.drafts.length; i++) if (state.drafts[i].id === id) return state.drafts[i]; return null; }

  function renderDrafts() {
    renderOrgCard();
    if (!state.drafts.length) {
      $('draftList').innerHTML = '<div class="empty">No drafts yet.<br>Open a grant on the Find tab and tap <b>Start a draft</b>.</div>';
      return;
    }
    $('draftList').innerHTML = state.drafts.map(function (d) {
      var g = d.grant || {};
      var words = SECTIONS.reduce(function (n, s) { return n + ((d.s[s[0]] || '').trim().split(/\s+/).filter(Boolean).length); }, 0);
      return '<button class="card" data-draft="' + d.id + '"><div class="g-top"><div><div class="g-title">' + esc(d.title) +
        '</div><div class="g-agency">' + esc(g.agency || '') + '</div></div>' + (g.closeDate ? dueHtml(g) : '') + '</div>' +
        '<div class="tags"><span class="tag">' + words + ' words</span><span class="tag">Edited ' +
        esc(new Date(d.updated).toLocaleDateString('en-US', { month: 'short', day: 'numeric' })) + '</span></div></button>';
    }).join('');
  }

  var saveT;
  function openDraft(id, replace) {
    var d = findDraft(id); if (!d) return;
    var g = d.grant || {};
    $('edBody').innerHTML =
      '<div class="kicker">APPLICATION DRAFT</div>' +
      '<input id="edTitle" style="font-size:20px;font-weight:800;margin-top:6px">' +
      '<div class="d-sub" style="margin-top:8px">' + esc(g.agency || '') + (g.number ? ' · ' + esc(g.number) : '') +
        (g.closeDate ? ' · due ' + esc(fmtDate(g.closeDate)) + (g.estimated ? ' (est.)' : '') : '') + '</div>' +
      '<div class="rule">This outline is a starting point, not the agency\'s form. Match the headings, page limits and questions in the official notice before you submit.</div>' +
      '<div class="btnrow"><a class="btn ghost" href="' + esc(g.link || '#') + '" target="_blank" rel="noopener">Official listing</a>' +
      '<button class="btn ghost" id="edCopy">Copy all text</button></div>' +
      '<div class="btnrow"><button class="btn ghost" id="edPdf">Save as PDF</button><button class="btn ghost" id="edShare">Share</button></div>' +
      SECTIONS.map(function (s) {
        return '<div class="field"><label for="ed-' + s[0] + '">' + esc(s[1]) + '</label><p class="hint">' + esc(s[2]) + '</p>' +
          '<textarea id="ed-' + s[0] + '" data-k="' + s[0] + '"></textarea></div>';
      }).join('') +
      '<button class="btn danger" id="edDelete">Delete this draft</button>';
    $('edTitle').value = d.title;
    var mark = function () {
      d.updated = Date.now(); clearTimeout(saveT);
      $('edSaved').textContent = 'Saving…';
      saveT = setTimeout(function () { save(LS.drafts, state.drafts); $('edSaved').textContent = 'Saved on this phone'; }, 400);
    };
    $('edTitle').oninput = function () { d.title = $('edTitle').value; mark(); };
    SECTIONS.forEach(function (s) {
      var el = $('ed-' + s[0]); el.value = d.s[s[0]] || '';
      var grow = function () { el.style.height = 'auto'; el.style.height = Math.max(120, el.scrollHeight + 4) + 'px'; };
      el.oninput = function () { d.s[s[0]] = el.value; grow(); mark(); };
      setTimeout(grow, 0);
    });
    $('edCopy').onclick = function () {
      var txt = draftText(d);
      (navigator.clipboard ? navigator.clipboard.writeText(txt) : Promise.reject()).then(function () { toast('Copied'); }, function () { toast('Copy did not work on this browser'); });
    };
    $('edShare').onclick = function () {
      if (navigator.share) navigator.share({ title: d.title, text: draftText(d) }).catch(function () {});
      else toast('Sharing is not available here. Use Copy instead.');
    };
    $('edPdf').onclick = function () { printDraft(d); };
    $('edDelete').onclick = function () {
      if (!confirm('Delete this draft? This can\'t be undone.')) return;
      state.drafts = state.drafts.filter(function (x) { return x.id !== d.id; });
      save(LS.drafts, state.drafts); closeSheets(); renderDrafts();
    };
    $('edSaved').textContent = 'Saved on this phone';
    $('editor').hidden = false; $('editor').scrollTop = 0;
    if (!replace || !history.state || history.state.s !== 'ed') history.pushState({ s: 'ed' }, '');
  }

  function draftText(d) {
    var g = d.grant || {};
    var head = d.title + '\n' + [g.agency, g.number, g.closeDate ? 'Due ' + fmtDate(g.closeDate) : ''].filter(Boolean).join(' | ') + '\n' + (g.link || '') + '\n';
    return head + SECTIONS.map(function (s) { return '\n' + s[1].toUpperCase() + '\n' + (d.s[s[0]] || '').trim(); }).join('\n');
  }

  function printDraft(d) {
    var g = d.grant || {};
    $('printArea').innerHTML = '<h1>' + esc(d.title) + '</h1><div class="pm">' +
      esc([g.agency, g.number, g.closeDate ? 'Due ' + fmtDate(g.closeDate) + (g.estimated ? ' (estimated)' : '') : ''].filter(Boolean).join(' · ')) +
      '<br>' + esc(g.link || '') + '</div>' +
      SECTIONS.map(function (s) { return '<h2>' + esc(s[1]) + '</h2><p>' + esc((d.s[s[0]] || '').trim() || ' ') + '</p>'; }).join('') +
      '<div class="pnote">Draft made with Grant Finder. Check the official notice for required format and rules.</div>';
    toast('In the print screen, pick "Save as PDF"');
    setTimeout(function () { window.print(); }, 300);
  }

  /* ---------- more places ---------- */
  var PLACES = [
    ['Federal', [
      ['SAMHSA grants', 'https://www.samhsa.gov/grants', 'The main federal funder for mental health and substance use programs, including peer recovery. Shows open and upcoming notices.'],
      ['Grants.gov search', 'https://www.grants.gov/search-grants', 'The full federal database this app reads from, if you want to search it directly.'],
      ['Rural Health Info Hub: Kansas funding', 'https://www.ruralhealthinfo.org/states/kansas/funding', 'A running list of federal, state and foundation funding that rural Kansas groups can apply for.']
    ]],
    ['Kansas', [
      ['KDADS funding opportunities', 'https://www.kdads.ks.gov/partners-providers/funding-opportunities', 'Kansas Department for Aging and Disability Services. State behavioral health RFPs and grants, often passed through from federal block grants.'],
      ['Kansas Health Foundation: current opportunities', 'https://kansashealth.org/current-opportunities', 'Statewide health foundation with open grant calls a few times a year.'],
      ['Sunflower Foundation: current RFPs', 'https://sunflowerfoundation.org/sunflower-rfps/', 'Kansas health foundation that funds behavioral health capacity and community health work.']
    ]],
    ['Missouri', [
      ['Missouri DHSS substance use funding', 'https://health.mo.gov/living/wellness/substance-use/funding-opportunities.php', 'State funding notices, including peer-based recovery support programs.'],
      ['Missouri Foundation for Health', 'https://mffh.org/the-foundation/funding-and-research', 'Large Missouri health foundation. Mostly serves Missouri, so check the area rules.'],
      ['Rural Health Info Hub: Missouri funding', 'https://www.ruralhealthinfo.org/states/missouri/funding', 'The same running list, for Missouri.']
    ]]
  ];
  function renderPlaces() {
    $('places').innerHTML = PLACES.map(function (grp) {
      return '<h2 class="sec">' + esc(grp[0]) + '</h2>' + grp[1].map(function (p) {
        return '<div class="card place"><div class="g-title"><a href="' + esc(p[1]) + '" target="_blank" rel="noopener">' + esc(p[0]) + '</a></div>' +
          '<p>' + esc(p[2]) + '</p><a class="go" href="' + esc(p[1]) + '" target="_blank" rel="noopener">Open &rsaquo;</a></div>';
      }).join('');
    }).join('');
  }

  /* ---------- about ---------- */
  function renderAbout() {
    var d = state.data;
    $('about').innerHTML = '<div class="card about">' +
      '<div class="g-title">What this app covers</div>' +
      '<p>The grant list comes from <b>Grants.gov</b>, the public federal grants database. Every night it searches for peer support, recovery, mental health, behavioral health, substance use, opioid, crisis, suicide prevention, reentry and related terms, plus every open SAMHSA notice. It keeps open and upcoming grants and ranks community program funders (SAMHSA, HRSA, Justice, Veterans) first.</p>' +
      '<p>By default it shows only grants a local community nonprofit can apply for. It hides ones limited to states, tribes, local governments, health departments, hospitals or colleges, invited-only and national technical assistance or evaluation awards, research grants, and unrelated topics. This is read from each grant\'s eligibility text, so it can be wrong both ways. "Show all grants" brings the hidden ones back.</p>' +
      '<p>Typing in the search box filters that list. The button under the results searches all of Grants.gov live for any word.</p>' +
      (d ? '<p class="small">Last update: ' + esc(new Date(d.updated).toLocaleString('en-US')) + ' · ' + d.grants.length + ' grants.</p>' : '') +
      '</div><div class="card about"><div class="g-title">What it can\'t do</div><ul>' +
      '<li>It doesn\'t search state or foundation grants. Those funders post on their own sites with no feed, so they\'re on the More places tab instead.</li>' +
      '<li>Eligibility and dates are short summaries. Agencies change notices, and forecast dates are estimates. The official notice is always the rule.</li>' +
      '<li>It doesn\'t submit anything. Applications go through Grants.gov or the funder\'s own system, which need registrations like SAM.gov.</li>' +
      '<li>"Best fit" is a guess from keywords and agency, not a judgment of whether you\'d win.</li></ul></div>' +
      '<div class="card about"><div class="g-title">Your information</div><p>Drafts, saved grants and your program profile stay in this browser on this device. Nothing is sent anywhere. Clearing the browser\'s data erases them, so save a PDF of drafts you care about.</p></div>';
  }

  /* ---------- navigation ---------- */
  var TITLES = { find: ['PEER SUPPORT FUNDING', 'Find grants'], drafts: ['APPLICATIONS', 'Drafts'], places: ['STATE AND FOUNDATION', 'More places'], about: ['GRANT FINDER', 'About'] };
  function switchTab(t) {
    document.querySelectorAll('.tabs button').forEach(function (b) { b.classList.toggle('on', b.dataset.tab === t); });
    ['find', 'drafts', 'places', 'about'].forEach(function (v) { $('v-' + v).hidden = v !== t; });
    $('kicker').textContent = TITLES[t][0]; $('title').textContent = TITLES[t][1];
    if (t === 'drafts') renderDrafts();
    if (t === 'places') renderPlaces();
    if (t === 'about') renderAbout();
    $('main').scrollTop = 0;
  }
  function closeSheets() { ['sheet', 'editor', 'orgSheet'].forEach(function (s) { $(s).hidden = true; }); renderDrafts(); }
  function closeTop() {
    if (!$('orgSheet').hidden) { $('orgSheet').hidden = true; renderOrgCard(); return; }
    if (!$('editor').hidden) { $('editor').hidden = true; renderDrafts(); return; }
    if (!$('sheet').hidden) { $('sheet').hidden = true; renderList(); }
  }
  window.addEventListener('popstate', closeTop);
  var back = function () { history.back(); };
  $('sheetBack').onclick = back; $('edBack').onclick = back; $('orgBack').onclick = back;

  document.querySelector('.tabs').addEventListener('click', function (e) {
    var b = e.target.closest('button'); if (b) switchTab(b.dataset.tab);
  });
  $('groups').addEventListener('click', function (e) {
    var b = e.target.closest('[data-g]'); if (!b) return; state.group = b.dataset.g; renderList();
  });
  $('toggles').addEventListener('click', function (e) {
    var b = e.target.closest('[data-t]'); if (!b) return;
    var k = b.dataset.t, p = state.prefs;
    if (k === 'sort') p.sort = p.sort === 'fit' ? 'deadline' : 'fit'; else p[k] = !p[k];
    save(LS.prefs, p); renderList();
  });
  var qt;
  $('q').addEventListener('input', function () { clearTimeout(qt); qt = setTimeout(renderList, 150); if (!$('q').value) $('live').innerHTML = ''; });
  $('q').addEventListener('keydown', function (e) { if (e.key === 'Enter') { var q = $('q').value.trim(); if (q) liveSearch(q); $('q').blur(); } });
  $('main').addEventListener('click', function (e) {
    var c = e.target.closest('[data-id]'); if (c) { openGrant(c.dataset.id); return; }
    var dr = e.target.closest('[data-draft]'); if (dr) { openDraft(dr.dataset.draft); return; }
    if (e.target.id === 'liveBtn') { liveSearch($('q').value.trim()); return; }
    if (e.target.id === 'liveClose') { $('live').innerHTML = ''; state.live = null; }
  });

  renderChips();
  loadData();
})();
