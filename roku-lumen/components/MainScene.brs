' Lumen for Roku: library rows -> title page (copies or episodes) -> player, with resume points.

sub init()
    m.rows = m.top.findNode("rows")
    m.detail = m.top.findNode("detail")
    m.dList = m.top.findNode("dList")
    m.dBack = m.top.findNode("dBack")
    m.hero = m.top.findNode("hero")
    m.heroImg = m.top.findNode("heroImg")
    m.heroTitle = m.top.findNode("heroTitle")
    m.heroMeta = m.top.findNode("heroMeta")
    m.pHead = m.top.findNode("pHead")
    m.pFade = m.top.findNode("pFade")
    m.pSub = m.top.findNode("pSub")
    m.dTitle = m.top.findNode("dTitle")
    m.dSub = m.top.findNode("dSub")
    m.video = m.top.findNode("video")
    m.status = m.top.findNode("status")
    m.setup = m.top.findNode("setup")
    m.panel = m.top.findNode("panel")
    m.pList = m.top.findNode("pList")
    m.pTitle = m.top.findNode("pTitle")
    m.poll = m.top.findNode("poll")
    m.api = m.top.findNode("api")
    m.api.observeField("result", "onApi")
    m.rows.observeField("rowItemSelected", "onPick")
    m.rows.observeField("rowItemFocused", "onFocusTile")
    m.rows.observeField("visible", "onRowsShown")
    m.dList.observeField("itemSelected", "onFile")
    m.pList.observeField("itemSelected", "onPanelPick")
    m.poll.observeField("fire", "onPoll")
    m.video.observeField("state", "onVideoState")
    m.video.observeField("position", "onVideoPos")

    m.reg = CreateObject("roRegistrySection", "lumen")
    ' the old phone hand-off kept a Real-Debrid key here; this version signs in on the TV instead
    if m.reg.Exists("rd")
        m.reg.Delete("rd")
        m.reg.Flush()
    end if
    m.tmdb = regRead("tmdb", "")
    m.prog = ParseJson(regRead("prog", "{}"))
    if m.prog = invalid then m.prog = {}
    m.items = []
    m.titles = {}
    m.cur = invalid
    m.files = []
    m.playing = invalid
    m.busy = false
    m.queue = []
    m.searching = ""
    m.lastSave = 0
    m.dirty = false
    m.dev = invalid
    m.panelKind = ""
    m.panelActs = []
    m.caps = deviceCaps()

    if not m.reg.Exists("auth")
        showSetup()
    else
        ' show the last library right away, then refresh it
        cached = ReadAsciiFile("cachefs:/lumen_lib.json")
        if cached <> ""
            items = ParseJson(cached)
            if items <> invalid
                m.items = items
                buildRows()
            end if
        end if
        startSync()
        m.top.setFocus(true)
    end if
end sub

function regRead(k as String, d as String) as String
    if m.reg.Exists(k) then return m.reg.Read(k)
    return d
end function

sub say(t as String)
    m.status.text = t
end sub

' ---------- signing in on the TV ----------
sub showSetup()
    m.rows.visible = false
    m.detail.visible = false
    m.panel.visible = false
    m.setup.visible = true
    m.top.findNode("url").text = "real-debrid.com/device"
    m.top.findNode("code").text = "Getting a code..."
    m.top.setFocus(true)
    m.queue = []
    ask({ kind: "devcode" })
end sub

sub gotCode(r as Object)
    m.dev = { device: r.device, until: CreateObject("roDateTime").AsSeconds() + r.expires }
    m.top.findNode("url").text = r.url
    m.top.findNode("code").text = r.user
    say("")
    iv = r.interval
    if iv < 3 then iv = 3
    m.poll.duration = iv * 1.0
    m.poll.control = "start"
end sub

sub onPoll()
    if m.dev = invalid or not m.setup.visible
        m.poll.control = "stop"
        return
    end if
    if CreateObject("roDateTime").AsSeconds() > m.dev.until
        m.poll.control = "stop"
        m.dev = invalid
        m.top.findNode("code").text = "Code expired"
        say("Press OK for a new code.")
        return
    end if
    if not m.busy then ask({ kind: "devpoll", device: m.dev.device })
end sub

sub signedIn()
    m.poll.control = "stop"
    m.dev = invalid
    m.setup.visible = false
    say("Signed in. Loading your library...")
    m.items = []
    startSync()
    if m.tmdb = "" then askKey("tmdb")
end sub

sub signOut()
    m.reg.Delete("auth")
    m.reg.Flush()
    DeleteFile("cachefs:/lumen_lib.json")
    m.items = []
    m.rows.content = CreateObject("roSGNode", "ContentNode")
    showSetup()
end sub

' TMDB key (posters and proper titles), typed once with the remote; blank skips it
sub askKey(which as String)
    m.asking = which
    d = CreateObject("roSGNode", "StandardKeyboardDialog")
    if d = invalid then d = CreateObject("roSGNode", "KeyboardDialog")
    if which = "tmdb"
        d.title = "TMDB API key, for posters (leave blank to skip)"
        d.text = m.tmdb
    else
        d.title = "Search your library"
    end if
    d.buttons = ["OK", "Cancel"]
    d.observeField("buttonSelected", "onKeyDialog")
    m.dlg = d
    m.top.dialog = d
end sub

sub onKeyDialog()
    d = m.dlg
    raw = d.text.Trim()
    pressed = d.buttonSelected
    d.close = true
    if m.rows.visible and not m.detail.visible and not m.video.visible then m.rows.setFocus(true)
    if pressed <> 0 then return
    if m.asking = "search"
        doSearch(raw)
    else if m.asking = "tmdb"
        k = CreateObject("roRegex", "\s+", "").ReplaceAll(raw, "")
        if k = m.tmdb then return
        m.tmdb = k
        if k = ""
            m.reg.Delete("tmdb")
        else
            m.reg.Write("tmdb", k)
        end if
        m.reg.Flush()
        ' match the whole library again with the new key
        DeleteFile("cachefs:/lumen_match2.json")
        if k <> "" then say("Looking up posters...")
        startSync()
    end if
end sub

' ---------- side panel (* menu, audio and subtitles) ----------
sub openPanel(kind as String, title as String, labels as Object, acts as Object, focusAt = 0 as Integer, subLine = "" as String, head = "" as String)
    m.panelKind = kind
    m.panelActs = acts
    m.pTitle.text = title
    m.pSub.text = subLine
    m.pHead.uri = head
    m.pHead.visible = (head <> "")
    m.pFade.visible = (head <> "")
    c = CreateObject("roSGNode", "ContentNode")
    for each l in labels
        c.createChild("ContentNode").title = l
    end for
    m.pList.content = c
    m.panel.visible = true
    m.pList.setFocus(true)
    if focusAt > 0 then m.pList.jumpToItem = focusAt
end sub

sub closePanel()
    m.panel.visible = false
    m.panelKind = ""
    if m.video.visible
        m.video.setFocus(true)
    else if m.detail.visible
        m.dList.setFocus(true)
    else if m.rows.visible
        m.rows.setFocus(true)
    else
        m.top.setFocus(true)
    end if
end sub

sub openMenu()
    keyLabel = "Add a TMDB key for posters"
    if m.tmdb <> "" then keyLabel = "Change the TMDB key"
    openPanel("menu", "Lumen", ["Search your library", "Refresh library", keyLabel, "Sign out of Real-Debrid"], ["search", "sync", "tmdb", "signout"])
end sub

sub openTracks()
    labels = []
    acts = []
    at = 0
    cur = m.video.audioTrack
    aud = m.video.availableAudioTracks
    if aud <> invalid
        for each t in aud
            n = trackName(t.Language, t.Name)
            if t.Track = cur
                n = n + "  (on)"
                at = labels.Count()
            end if
            labels.Push("Audio: " + n)
            acts.Push({ a: t.Track })
        end for
    end if
    capsOn = (m.video.globalCaptionMode = "On")
    off = "Subtitles: Off"
    if not capsOn then off = off + "  (on)"
    labels.Push(off)
    acts.Push({ s: "" })
    subs = m.video.availableSubtitleTracks
    if subs <> invalid
        for each t in subs
            n = trackName(t.Language, t.Description)
            if capsOn and t.TrackName = m.video.subtitleTrack then n = n + "  (on)"
            labels.Push("Subtitles: " + n)
            acts.Push({ s: t.TrackName })
        end for
    end if
    if labels.Count() = 1 then labels[0] = "Subtitles: none in this file"
    ep = ""
    if m.playing <> invalid and m.playing.ep <> invalid then ep = m.playing.ep
    head = ""
    if m.cur <> invalid then head = posterUrl(m.cur.backdrop, "w780")
    ttl = "Audio and subtitles"
    if m.cur <> invalid then ttl = m.cur.title
    openPanel("tracks", ttl, labels, acts, at, ep, head)
end sub

function trackName(lang as Dynamic, nm as Dynamic) as String
    out = ""
    if lang <> invalid and lang <> "" then out = UCase(lang)
    if nm <> invalid and nm <> "" and nm <> lang
        if out <> "" then out = out + " · "
        out = out + nm
    end if
    if out = "" then out = "Track"
    return out
end function

sub onPanelPick()
    i = m.pList.itemSelected
    if i < 0 or i >= m.panelActs.Count() then return
    a = m.panelActs[i]
    kind = m.panelKind
    closePanel()
    if kind = "menu"
        if a = "search"
            askKey("search")
        else if a = "sync"
            say("Refreshing...")
            startSync()
        else if a = "tmdb"
            askKey("tmdb")
        else if a = "signout"
            signOut()
        end if
    else if kind = "tracks"
        if a.a <> invalid
            m.video.audioTrack = a.a
        else if a.s = ""
            m.video.globalCaptionMode = "Off"
        else
            m.video.subtitleTrack = a.s
            m.video.globalCaptionMode = "On"
        end if
    end if
end sub

' ---------- talking to the network task (one job at a time) ----------
sub ask(req as Object)
    req.tmdb = m.tmdb
    if m.busy
        m.queue.Push(req)
        return
    end if
    m.busy = true
    m.api.request = req
    m.api.control = "RUN"
end sub

sub onApi()
    r = m.api.result
    m.busy = false
    if m.queue.Count() > 0
        nxt = m.queue.Shift()
        m.busy = true
        m.api.request = nxt
        m.api.control = "RUN"
    end if
    if r = invalid then return
    ' answers that come back after signing out belong to the old login
    if m.setup.visible and r.kind <> "devcode" and r.kind <> "devpoll" then return
    if not r.ok
        if r.signedOut <> invalid and r.signedOut and r.kind <> "devcode" and r.kind <> "devpoll"
            if m.video.visible then closeVideo()
            signOut()
            say("Real-Debrid signed this TV out. Sign in again with the new code.")
            return
        end if
        say(r.error)
        if r.kind = "stream" or r.kind = "transcode" then closeVideo()
        if r.kind = "devpoll"
            m.poll.control = "stop"
            m.dev = invalid
        end if
        return
    end if
    if r.kind = "devcode"
        gotCode(r)
    else if r.kind = "devpoll"
        if r.done <> invalid and r.done then signedIn()
    else if r.kind = "sync"
        m.items = r.items
        WriteAsciiFile("cachefs:/lumen_lib.json", FormatJson(m.items))
        say("")
        buildRows()
    else if r.kind = "files"
        showFiles(r.files)
    else if r.kind = "stream"
        playUrl(r.url, r)
    else if r.kind = "transcode"
        if m.playing = invalid then return
        m.playing.tried = true
        playStream(r.url, "hls")
    end if
end sub

sub startSync()
    if m.items.Count() = 0 then say("Loading your library...")
    ask({ kind: "sync" })
end sub

' ---------- library rows ----------
' one entry per title: several torrents of the same film or show become one poster
sub groupTitles()
    m.titles = {}
    for each it in m.items
        mt = it.m
        if mt = invalid
            mt = { id: "rd:" + it.tid, tv: false, title: it.name, year: "", poster: "", backdrop: "" }
        end if
        t = m.titles.Lookup(mt.id)
        if t = invalid
            bd = mt.backdrop
            if bd = invalid then bd = ""
            t = { id: mt.id, tv: mt.tv, title: mt.title, year: mt.year, poster: mt.poster, backdrop: bd, tors: [], added: "" }
            m.titles[mt.id] = t
        end if
        t.tors.Push(it.tid)
        a = it.added
        if a = invalid then a = ""
        if a > t.added then t.added = a
    end for
end sub

function lastWatched(t as Object) as Object
    best = invalid
    for each k in m.prog
        p = m.prog[k]
        for each tid in t.tors
            if p.tid = tid
                if best = invalid or p.at > best.at then best = p
            end if
        end for
    end for
    return best
end function

function posterUrl(p as Dynamic, size as String) as String
    if p = invalid or p = "" then return ""
    return "https://image.tmdb.org/t/p/" + size + p
end function

function tile(t as Object, prog as Dynamic) as Object
    c = CreateObject("roSGNode", "ContentNode")
    c.title = t.title
    c.HDPosterUrl = posterUrl(t.poster, "w342")
    c.id = t.id
    if prog <> invalid and prog.dur > 0
        c.addFields({ progress: prog.pos / prog.dur })
    end if
    return c
end function

' ---------- Spotlight: the title you're on, across the top ----------
function metaLine(t as Object, withEp as Boolean) as String
    parts = []
    if t.year <> invalid and t.year <> "" then parts.Push(t.year)
    if t.tv
        parts.Push("TV show")
    else
        parts.Push("Movie")
    end if
    if withEp
        p = lastWatched(t)
        if p <> invalid and p.ep <> invalid and p.ep <> "" then parts.Push(p.ep)
    end if
    out = ""
    for each x in parts
        if out <> "" then out = out + "  ·  "
        out = out + x
    end for
    return out
end function

sub setHero(t as Dynamic)
    if t = invalid
        m.heroImg.uri = ""
        m.heroTitle.text = ""
        m.heroMeta.text = ""
        return
    end if
    u = posterUrl(t.backdrop, "w780")
    if m.heroImg.uri <> u then m.heroImg.uri = u
    m.heroTitle.text = t.title
    m.heroMeta.text = metaLine(t, true)
end sub

sub onFocusTile()
    sel = m.rows.rowItemFocused
    if sel = invalid or m.rows.content = invalid then return
    row = m.rows.content.getChild(sel[0])
    if row = invalid then return
    item = row.getChild(sel[1])
    if item = invalid then return
    setHero(m.titles.Lookup(item.id))
end sub

sub onRowsShown()
    m.hero.visible = m.rows.visible
end sub

sub buildRows(only = invalid as Dynamic)
    groupTitles()
    list = []
    for each k in m.titles
        list.Push(m.titles[k])
    end for
    root = CreateObject("roSGNode", "ContentNode")

    if only <> invalid
        row = root.createChild("ContentNode")
        row.title = "Results for " + Chr(34) + only + Chr(34)
        q = LCase(only)
        for each t in list
            if Instr(1, LCase(t.title), q) > 0 then row.appendChild(tile(t, lastWatched(t)))
        end for
        if row.getChildCount() = 0
            say("Nothing in your library matches " + Chr(34) + only + Chr(34) + ".")
            return
        end if
    else
        ' Continue watching: most recent first
        cw = []
        for each t in list
            p = lastWatched(t)
            if p <> invalid then cw.Push({ t: t, p: p, at: p.at })
        end for
        cw.SortBy("at", "r")
        if cw.Count() > 0
            row = root.createChild("ContentNode")
            row.title = "Continue watching"
            for each x in cw
                row.appendChild(tile(x.t, x.p))
            end for
        end if
        list.SortBy("added", "r")
        mv = root.createChild("ContentNode")
        mv.title = "Movies"
        tv = root.createChild("ContentNode")
        tv.title = "TV shows"
        for each t in list
            if t.tv
                tv.appendChild(tile(t, invalid))
            else
                mv.appendChild(tile(t, invalid))
            end if
        end for
        if tv.getChildCount() = 0 then root.removeChild(tv)
        if mv.getChildCount() = 0 then root.removeChild(mv)
        if root.getChildCount() = 0
            say("Your Real-Debrid library is empty.")
            return
        end if
    end if

    m.searching = ""
    if only <> invalid then m.searching = only
    m.rows.content = root
    first = root.getChild(0).getChild(0)
    if first <> invalid then setHero(m.titles.Lookup(first.id))
    m.setup.visible = false
    if not m.detail.visible and not m.video.visible
        m.rows.visible = true
        if m.top.dialog = invalid and not m.panel.visible then m.rows.setFocus(true)
    end if
end sub

sub doSearch(q as String)
    q = q.Trim()
    if q = "" then return
    buildRows(q)
end sub

' ---------- what this TV can play ----------
' Asked once at start (instant). Files the TV can't handle go straight to Real-Debrid's converted stream.
function deviceCaps() as Object
    di = CreateObject("roDeviceInfo")
    mode = di.GetVideoMode()
    return {
        dts: canAudio(di, "dts"),
        truehd: canAudio(di, "truehd"),
        hevc: canVideo(di, { Codec: "hevc" }),
        hevc10: canVideo(di, { Codec: "hevc", Profile: "main10" }),
        av1: canVideo(di, { Codec: "av1" }),
        uhd: Instr(1, mode, "2160") > 0
    }
end function

function canAudio(di as Object, codec as String) as Boolean
    r = di.CanDecodeAudio({ Codec: codec })
    return r <> invalid and r.result = true
end function

function canVideo(di as Object, spec as Object) as Boolean
    r = di.CanDecodeVideo(spec)
    return r <> invalid and r.result = true
end function

' reads the file name: { ok, why } where why names what this TV can't play
function playable(path as String) as Object
    p = LCase(path)
    hevc = CreateObject("roRegex", "\b(hevc|x\.?265|h\.?265)\b", "").IsMatch(p)
    if CreateObject("roRegex", "\.(avi|wmv)$", "").IsMatch(p) then return { ok: false, why: "this file type" }
    if CreateObject("roRegex", "truehd", "").IsMatch(p) and not m.caps.truehd then return { ok: false, why: "TrueHD audio" }
    if CreateObject("roRegex", "\bdts(-?hd|-?x|-?ma|-?es)?\b", "").IsMatch(p) and not m.caps.dts then return { ok: false, why: "DTS audio" }
    if CreateObject("roRegex", "\bav1\b", "").IsMatch(p) and not m.caps.av1 then return { ok: false, why: "AV1 video" }
    if hevc and not m.caps.hevc then return { ok: false, why: "HEVC video" }
    if hevc and CreateObject("roRegex", "10.?bit|\bhdr|\bdv\b|dolby.?vision", "").IsMatch(p) and not m.caps.hevc10 then return { ok: false, why: "10-bit video" }
    if CreateObject("roRegex", "2160p|\b4k\b|\buhd\b", "").IsMatch(p) and not m.caps.uhd then return { ok: false, why: "4K" }
    return { ok: true, why: "" }
end function

' ---------- title page ----------
sub onPick()
    sel = m.rows.rowItemSelected
    row = m.rows.content.getChild(sel[0])
    item = row.getChild(sel[1])
    t = m.titles.Lookup(item.id)
    if t = invalid then return
    m.cur = t
    m.dTitle.text = t.title
    subt = t.year
    if t.tv
        if subt <> "" then subt = subt + "  ·  "
        subt = subt + "TV show"
    end if
    m.dSub.text = metaLine(t, false)
    m.dBack.uri = posterUrl(t.backdrop, "w1280")
    m.dList.content = CreateObject("roSGNode", "ContentNode")
    m.rows.visible = false
    m.detail.visible = true
    m.dList.setFocus(true)
    say("Loading files...")
    ask({ kind: "files", tids: t.tors })
end sub

function epOf(p as String) as Object
    mm = CreateObject("roRegex", "S(\d{1,2})\s?E(\d{1,3})", "i").Match(p)
    if mm.Count() < 3 then mm = CreateObject("roRegex", "\b(\d{1,2})x(\d{2})\b", "").Match(p)
    if mm.Count() < 3 then return invalid
    return { s: mm[1].ToInt(), e: mm[2].ToInt() }
end function

function qualOf(p as String) as String
    mm = CreateObject("roRegex", "2160p|1080p|720p|480p|\b4k\b", "i").Match(p)
    if mm.Count() = 0 then return ""
    q = LCase(mm[0])
    if q = "4k" then q = "2160p"
    return q
end function

function sizeOf(b as Dynamic) as String
    if b = invalid then return ""
    gb = b / 1073741824#
    if gb >= 1 then return Str(Int(gb * 10 + 0.5) / 10).Trim() + " GB"
    return Int(b / 1048576).ToStr() + " MB"
end function

function clock(s as Integer) as String
    h = Int(s / 3600)
    mi = Int((s Mod 3600) / 60)
    se = s Mod 60
    t = mi.ToStr()
    if h > 0
        t = h.ToStr() + ":" + Right("0" + mi.ToStr(), 2)
    end if
    return t + ":" + Right("0" + se.ToStr(), 2)
end function

sub showFiles(files as Object)
    say("")
    ' episodes in order; films keep their copies, best quality first
    for each f in files
        e = epOf(f.path)
        f.s = 0
        f.e = 0
        if e <> invalid
            f.s = e.s
            f.e = e.e
        end if
        f.k = f.s * 1000 + f.e
        f.q = qualOf(f.path)
        f.chk = playable(f.path)
        mb = 0
        if f.bytes <> invalid then mb = f.bytes / 1048576
        f.rank = mb
        if f.chk.ok then f.rank = mb + 100000000
    end for
    if m.cur.tv
        ' several copies of one episode: keep the best one (plays on this TV, then the biggest)
        files.SortBy("rank", "r")
        seen = {}
        keep = []
        for each f in files
            key = "x" + f.k.ToStr()
            if f.e = 0 then key = "f" + f.link
            if not seen.DoesExist(key)
                seen[key] = true
                keep.Push(f)
            end if
        end for
        files = keep
        files.SortBy("k")
    else
        files.SortBy("rank", "r")
    end if
    m.files = files
    c = CreateObject("roSGNode", "ContentNode")
    n = 0
    for each f in files
        n = n + 1
        it = c.createChild("ContentNode")
        label = ""
        if m.cur.tv and f.e > 0
            label = "Season " + f.s.ToStr() + "  ·  Episode " + f.e.ToStr()
        else if m.cur.tv
            label = CreateObject("roRegex", "\.[A-Za-z0-9]+$", "").Replace(CreateObject("roRegex", "^.*/", "").Replace(f.path, ""), "")
        else if n = 1
            label = "Play"
        else
            label = "Copy " + n.ToStr()
        end if
        p = m.prog.Lookup(f.link)
        if p <> invalid and p.pos > 30 then label = label + "   ·  Resume " + clock(p.pos)
        it.title = label
    end for
    if files.Count() = 0 then say("No video files in this download.")
    m.dList.content = c
    m.dList.setFocus(true)
    ' jump to the episode you were last on
    best = invalid
    bi = 0
    for i = 0 to files.Count() - 1
        p = m.prog.Lookup(files[i].link)
        if p <> invalid and (best = invalid or p.at > best.at)
            best = p
            bi = i
        end if
    end for
    if bi > 0 then m.dList.jumpToItem = bi
end sub

sub onFile()
    i = m.dList.itemSelected
    if i < 0 or i >= m.files.Count() then return
    f = m.files[i]
    m.playing = { link: f.link, tid: f.tid, title: m.cur.title, path: f.path, tried: false, id: "", streamable: 0, idx: i, chk: f.chk }
    m.playing.ep = ""
    if m.cur.tv and f.e > 0
        m.playing.title = m.cur.title + "  S" + f.s.ToStr() + " E" + f.e.ToStr()
        m.playing.ep = "Season " + f.s.ToStr() + ", Episode " + f.e.ToStr()
    end if
    say("Starting...")
    ask({ kind: "stream", link: f.link })
end sub

' ---------- player ----------
sub playUrl(url as String, r as Object)
    if m.playing = invalid then return
    m.playing.id = r.id
    m.playing.streamable = r.streamable
    if not m.playing.chk.ok and r.streamable = 1 and r.id <> ""
        m.playing.tried = true
        say("This TV can't play " + m.playing.chk.why + ", so Lumen is using Real-Debrid's converted stream...")
        ask({ kind: "transcode", id: r.id })
        return
    end if
    ext = LCase(CreateObject("roRegex", "^.*\.", "").Replace(m.playing.path, ""))
    fmt = "mp4"
    if ext = "mkv" then fmt = "mkv"
    if ext = "ts" then fmt = "ts"
    playStream(url, fmt)
end sub

sub playStream(url as String, fmt as String)
    c = CreateObject("roSGNode", "ContentNode")
    c.url = url
    c.title = m.playing.title
    c.streamFormat = fmt
    c.HttpCertificatesFile = "common:/certs/ca-bundle.crt"
    p = m.prog.Lookup(m.playing.link)
    if p <> invalid and p.pos > 30 and (p.dur = 0 or p.pos < p.dur - 60) then c.PlayStart = p.pos
    m.video.content = c
    m.video.visible = true
    m.video.setFocus(true)
    m.video.control = "play"
    say("")
end sub

sub onVideoState()
    st = m.video.state
    if st = "error"
        ' the TV can't play this file itself: try Real-Debrid's converted stream once
        if m.playing <> invalid and not m.playing.tried and m.playing.id <> ""
            m.playing.tried = true
            m.video.control = "stop"
            say("This file needs converting for the TV, starting Real-Debrid's stream...")
            ask({ kind: "transcode", id: m.playing.id })
            return
        end if
        detail = m.video.errorMsg
        es = m.video.getField("errorStr")
        if es <> invalid and es <> "" and es <> detail then detail = detail + " / " + es
        code = m.video.errorCode
        pth = ""
        if m.playing <> invalid then pth = m.playing.path
        name = CreateObject("roRegex", "^.*/", "").Replace(pth, "")
        closeVideo()
        say("Couldn't play: " + detail + " (code " + code.ToStr() + "). File: " + name)
    else if st = "finished"
        if m.playing <> invalid then m.prog.Delete(m.playing.link)
        saveProg()
        closeVideo()
    end if
end sub

sub onVideoPos()
    if m.playing = invalid then return
    sec = Int(m.video.position)
    dur = Int(m.video.duration)
    if sec < 5 then return
    m.dirty = true
    m.prog[m.playing.link] = { pos: sec, dur: dur, at: CreateObject("roDateTime").AsSeconds(), tid: m.playing.tid, ep: m.playing.ep }
    if Abs(sec - m.lastSave) >= 10
        m.lastSave = sec
        saveProg()
    end if
end sub

sub saveProg()
    ' keep the 40 most recent so it fits in the TV's small settings storage
    list = []
    for each k in m.prog
        list.Push({ k: k, at: m.prog[k].at })
    end for
    if list.Count() > 40
        list.SortBy("at", "r")
        for i = 40 to list.Count() - 1
            m.prog.Delete(list[i].k)
        end for
    end if
    m.reg.Write("prog", FormatJson(m.prog))
    m.reg.Flush()
end sub

sub closeVideo()
    if m.video.visible
        m.video.control = "stop"
        m.video.visible = false
    end if
    saveProg()
    m.playing = invalid
    if m.detail.visible and m.cur <> invalid
        showFiles(m.files)
    else
        m.rows.setFocus(true)
    end if
end sub

' ---------- remote ----------
function onKeyEvent(key as String, press as Boolean) as Boolean
    if not press then return false
    if m.panel.visible
        if key = "back" or key = "options" or key = "left"
            closePanel()
            return true
        end if
        return false
    end if
    if m.setup.visible
        if key = "OK" and m.dev = invalid and not m.busy
            showSetup()
            return true
        end if
        return false
    end if
    if key = "options"
        if m.video.visible
            openTracks()
            return true
        else if m.rows.visible or m.items.Count() = 0
            openMenu()
            return true
        end if
        return false
    end if
    if key = "back"
        if m.video.visible
            closeVideo()
            return true
        else if m.detail.visible
            m.detail.visible = false
            m.playing = invalid
            m.rows.visible = true
                    if m.dirty
                m.dirty = false
                if m.searching <> ""
                    buildRows(m.searching)
                else
                    buildRows()
                end if
            end if
            m.rows.setFocus(true)
            return true
        else if m.searching <> ""
            buildRows()
            return true
        end if
        return false
    end if
    return false
end function
