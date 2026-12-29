package io.github.jwillhub.lumen;

import android.os.SystemClock;
import androidx.media3.cast.CastPlayer;
import androidx.media3.cast.SessionAvailabilityListener;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import android.os.Build;
import android.view.Gravity;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;

// Player, part 5: casting to a Chromecast TV: subtitles on the TV, the private channel to Lumen's TV
// screen (lumen/receiver/), choosing how to send the file, and handing back to the phone. See PlayerBase.
abstract class PlayerCasting extends PlayerPlayback {
    // what the Chromecast shows while loading and paused: title, episode name (or year) and wide artwork
    MediaMetadata meta(String title) {
        MediaMetadata.Builder b = new MediaMetadata.Builder().setTitle(title).setDisplayTitle(title);
        if (!castSub.isEmpty()) { b.setSubtitle(castSub); b.setArtist(castSub); }
        if (!castArt.isEmpty()) b.setArtworkUri(android.net.Uri.parse(castArt));
        b.setMediaType(curS > 0 ? MediaMetadata.MEDIA_TYPE_TV_SHOW : MediaMetadata.MEDIA_TYPE_MOVIE);
        return b.build();
    }

    // Hand the position back to the page, then leave
    // ---- Subtitles on the TV: a TV can't read the subtitles inside the file, so while casting (with subtitles on and
    // Settings > Subtitles > Show on the TV on) the phone plays the same file quietly, sound off and picture off,
    // kept in step with the TV, and sends each line to the TV as it comes up ----
    boolean textOn() { for (Tk t : tracksOf(C.TRACK_TYPE_TEXT)) if (t.sel) return true; return false; }
    void shadowSync() {
        if (exo == null) return;
        boolean ready = casting && castPlayer != null && castPlayer.getPlaybackState() == Player.STATE_READY;
        boolean want = ready && tvSubs && textOn() && !loadingNext;
        if (want && !shadow) {
            shadow = true; lastSub = null;
            exo.setVolume(0f);
            exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
            exo.seekTo(castPlayer.getCurrentPosition());
        } else if (!want && shadow) { endShadow(true); return; }
        if (!shadow) return;
        if (exo.getPlaybackState() == Player.STATE_IDLE) { exo.prepare(); exo.seekTo(castPlayer.getCurrentPosition()); }
        boolean tvPlaying = castPlayer.getPlayWhenReady();
        if (exo.getPlayWhenReady() != tvPlaying) exo.setPlayWhenReady(tvPlaying);
        long d = exo.getCurrentPosition() - castPlayer.getCurrentPosition();
        if (Math.abs(d) > 1200) exo.seekTo(castPlayer.getCurrentPosition() + 250);
        if (Math.abs(exo.getPlaybackParameters().speed - rate) > 0.01f) exo.setPlaybackSpeed(rate);
    }
    void endShadow(boolean pause) {
        shadow = false;
        if (exo == null) return;
        exo.setVolume(casting ? 0f : 1f);
        exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build());
        if (pause) exo.pause();
        if (casting) castMsg("sub", "text", "");
        lastSub = null;
    }
    void sendSub(androidx.media3.common.text.CueGroup cg) {
        StringBuilder b = new StringBuilder();
        JSONArray imgs = new JSONArray(); StringBuilder sig = new StringBuilder();
        for (androidx.media3.common.text.Cue c : cg.cues) {
            if (c.text != null && c.text.length() > 0) { if (b.length() > 0) b.append('\n'); b.append(c.text.toString()); }
            else if (c.bitmap != null) {
                // picture subtitles (PGS, VobSub): send the picture and where it sits on the frame
                try {
                    android.graphics.Bitmap bm = c.bitmap;
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
                    if (o.size() > 40_000) { o.reset(); android.graphics.Bitmap.createScaledBitmap(bm, Math.max(1, bm.getWidth() / 2), Math.max(1, bm.getHeight() / 2), true).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
                    String d = "data:image/png;base64," + android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
                    float x = c.position == androidx.media3.common.text.Cue.DIMEN_UNSET ? 0.1f : c.position;
                    float y = c.line == androidx.media3.common.text.Cue.DIMEN_UNSET ? 0.8f : c.line;
                    float w = c.size == androidx.media3.common.text.Cue.DIMEN_UNSET ? 0.8f : c.size;
                    float h = c.bitmapHeight == androidx.media3.common.text.Cue.DIMEN_UNSET ? -1f : c.bitmapHeight;
                    imgs.put(new JSONObject().put("d", d).put("x", x).put("y", y).put("w", w).put("h", h));
                    sig.append(d.length()).append(':').append(x).append(y);
                } catch (Exception ignored) {}
            }
        }
        String t = b.toString().trim();
        String key = t + "|" + sig;
        if (key.equals(lastSub)) return;
        lastSub = key;
        castMsg("sub", "text", t);
        try { castSend(new JSONObject().put("type", "subimg").put("items", imgs)); } catch (Exception ignored) {}
    }
    void tvToast(String t) { if (casting) castMsg("toast", "text", t); }
    void castSend(JSONObject m) {
        try {
            com.google.android.gms.cast.framework.CastSession cs = castCtx == null ? null : castCtx.getSessionManager().getCurrentCastSession();
            if (cs != null && cs.isConnected()) cs.sendMessage(CAST_NS, m.toString());
        } catch (Exception ignored) {}
    }
    void castMsg(String type, String k, String v) {
        try { JSONObject m = new JSONObject().put("type", type); if (k != null) m.put(k, v); castSend(m); } catch (Exception ignored) {}
    }
    void castBrowse() {
        try {
            JSONObject m = new JSONObject().put("type", "browse").put("season", epSeason > 0 ? epSeason : curS);
            if (browseX >= 0) m.put("x", Math.round(browseX * 100) / 100.0);
            castSend(m);
        } catch (Exception ignored) {}
    }
    // show, episode, description, quality, intro/recap times and the season's episodes
    void castInfo() {
        if (!casting) return;
        try {
            JSONObject d = new JSONObject();
            d.put("show", curS > 0 && !show.isEmpty() ? show : fullTitle);
            d.put("name", castSub); d.put("s", curS); d.put("e", curE);
            JSONObject me = allEps && qIndex >= 0 ? queue.optJSONObject(qIndex) : null;
            if (me != null) d.put("ov", me.optString("ov", "")); else if (!tvOv.isEmpty()) d.put("ov", tvOv);
            d.put("art", tvArt.isEmpty() ? castArt : tvArt); d.put("logo", tvLogo); d.put("subSize", subSize.isEmpty() ? "m" : subSize);
            if (!castLang.isEmpty()) { d.put("audioLang", castLang); d.put("audioLang3", lang3(castLang)); }
            if (!tvMeta.isEmpty()) try { d.put("meta", new JSONObject(tvMeta)); } catch (Exception ignored) {}
            if (!tvIdle.isEmpty()) try { d.put("idle", new JSONArray(tvIdle)); } catch (Exception ignored) {}
            d.put("q", castQuality());
            JSONArray sg = new JSONArray();
            for (long[] x : segs) sg.put(new JSONArray().put(x[0]).put(x[1]).put(x[2]));
            d.put("segs", sg);
            if (allEps && queue != null) {
                int from = Math.max(0, qIndex - 60), to = Math.min(queue.length(), qIndex + 60);
                JSONArray eps = new JSONArray();
                for (int i = from; i < to; i++) {
                    JSONObject e = queue.optJSONObject(i); if (e == null) continue;
                    eps.put(new JSONObject().put("s", e.optInt("s")).put("e", e.optInt("e")).put("name", e.optString("name", ""))
                        .put("still", e.optString("still", "")).put("rt", e.optInt("rt", 0)).put("w", e.optBoolean("w", false)));
                }
                d.put("eps", eps); d.put("cur", qIndex - from); castEpFrom = from;
            }
            castSend(new JSONObject().put("type", "info").put("data", d));
        } catch (Exception ignored) {}
    }
    // "4K · HEVC · Dolby Digital+ 5.1", or that Real-Debrid converted it
    String castQuality() {
        if (!castWay.equals("file")) return "Converted by Real-Debrid";
        String res = "", vc = "", au = "";
        try {
            for (Tracks.Group g : exo.getCurrentTracks().getGroups()) {
                for (int i = 0; i < g.length; i++) {
                    if (!g.isTrackSelected(i)) continue;
                    Format f = g.getTrackFormat(i);
                    if (g.getType() == C.TRACK_TYPE_VIDEO) {
                        res = f.height >= 1700 || f.width >= 3200 ? "4K" : f.height >= 1000 || f.width >= 1800 ? "1080p" : f.height >= 700 ? "720p" : f.height > 0 ? f.height + "p" : "";
                        vc = MimeTypes.VIDEO_H265.equals(f.sampleMimeType) ? "HEVC" : MimeTypes.VIDEO_H264.equals(f.sampleMimeType) ? "H.264" : MimeTypes.VIDEO_AV1.equals(f.sampleMimeType) ? "AV1" : "";
                        if (MimeTypes.VIDEO_DOLBY_VISION.equals(f.sampleMimeType)) vc = "Dolby Vision";
                        else if (f.colorInfo != null && f.colorInfo.colorTransfer == C.COLOR_TRANSFER_ST2084) vc = (vc.isEmpty() ? "" : vc + " \u00b7 ") + "HDR";
                    }
                    if (g.getType() == C.TRACK_TYPE_AUDIO && au.isEmpty()) {
                        String ch = f.channelCount == 8 ? "7.1" : f.channelCount == 6 ? "5.1" : f.channelCount == 2 ? "2.0" : "";
                        au = (codecName(f.sampleMimeType) + " " + ch).trim();
                    }
                }
            }
        } catch (Exception ignored) {}
        StringBuilder b = new StringBuilder();
        for (String x : new String[]{ res, vc, au }) if (!x.isEmpty()) b.append(b.length() > 0 ? " \u00b7 " : "").append(x);
        return b.toString();
    }
    boolean tvConnected() {
        try { com.google.android.gms.cast.framework.CastSession s = castCtx.getSessionManager().getCurrentCastSession(); return s != null && s.isConnected(); }
        catch (Exception e) { return false; }
    }

    void setUpCast() {
        if (castCtx == null) return;
        if (!parked.isEmpty() && !tvConnected()) {
            for (CastPlayer p : parked) { try { p.release(); } catch (Exception ignored) {} }
            parked.clear();
        }
        try {
            castPlayer = new CastPlayer(castCtx, new HlsCastConverter());
            castPlayer.setSessionAvailabilityListener(new SessionAvailabilityListener() {
                @Override public void onCastSessionAvailable() { startCast(); }
                @Override public void onCastSessionUnavailable() { stopCast(); }
            });
            castPlayer.addListener(castErr);
            if (castPlayer.isCastSessionAvailable()) startCast();
        } catch (Throwable t) { castPlayer = null; }
    }

    void startCast() {
        if (castPlayer == null || casting || exo == null) return;
        casting = true;
        castFrom = current != null && current != exo ? castGood : exo.getCurrentPosition();
        castGood = castFrom;
        exo.pause();
        exo.setVolume(0f);
        closePanel(); endCredits();
        try { String tvName = castCtx.getSessionManager().getCurrentCastSession().getCastDevice().getFriendlyName(); setCastTv(tvName); prefs.edit().putString("lastTv", tvName).apply(); } catch (Exception ignored) { setCastTv("Your TV"); }
        loadImage(castArt, castArtView);
        fade(castView, true); showUi(true);
        tvPill = ""; noAudioTries = 0;
        setRemote(true);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED && !prefs.getBoolean("askedNotif", false)) {
            prefs.edit().putBoolean("askedNotif", true).apply();
            requestPermissions(new String[]{ "android.permission.POST_NOTIFICATIONS" }, 41);
        }
        try {
            castCtx.getSessionManager().getCurrentCastSession().setMessageReceivedCallbacks(CAST_NS, (dev, ns, msg) -> {
                if (msg == null) return;
                if (msg.contains("hello")) ui.post(this::castInfo);
                // the TV hears no sound from this version: try the next way, once round the list
                else if (msg.contains("noaudio")) ui.post(() -> {
                    if (castTries.size() < 2 || noAudioTries >= castTries.size() - 1) { show("No sound from your TV for this file", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL); return; }
                    noAudioTries++; castManual();
                });
            });
        } catch (Exception ignored) {}
        if (attachCast()) return;
        waitForFormats(0);
    }

    // opened from the island while the TV is already playing this file: take over as its remote, don't send it again
    boolean attachCast() {
        long at;
        try {
            com.google.android.gms.cast.framework.media.RemoteMediaClient c = castCtx.getSessionManager().getCurrentCastSession().getRemoteMediaClient();
            if (c == null || c.getMediaStatus() == null || curKey.isEmpty() || !curKey.equals(prefs.getString("castKey", ""))) return false;
            int st = c.getPlayerState();
            if (st == com.google.android.gms.cast.MediaStatus.PLAYER_STATE_IDLE || st == com.google.android.gms.cast.MediaStatus.PLAYER_STATE_UNKNOWN) return false;
            at = c.getApproximateStreamPosition();
        } catch (Exception e) { return false; }
        castFrom = castGood = lastCastPos = Math.max(0, at);
        castWay = prefs.getString("castNowWay", "");
        current = castPlayer;
        view.setPlayer(castPlayer);
        castSince = SystemClock.uptimeMillis(); castWall = 0; castLastPos = -1; castRunaway = 0;
        exo.seekTo(castGood);
        castInfo();
        // still work out the other ways, so "Try another way" works
        bg.execute(() -> {
            final List<String[]> tries = castSources();
            ui.post(() -> {
                if (!casting || castPlayer == null) return;
                castTries.clear(); castTries.addAll(tries); castTry = 0;
                for (int i = 0; i < castTries.size(); i++) if (castTries.get(i)[3].equals(castWay)) { castTry = i; break; }
                castBtn.setText(castTries.size() > 1 ? "Picture or sound wrong? Try another way (" + (castTry + 1) + "/" + castTries.size() + ")" : "Picture or sound wrong? Send again");
            });
        });
        return true;
    }
    void castLangInfo() {
        try {
            int groups = 0, selGroup = -1; java.util.Set<String> langs = new java.util.HashSet<>(); String sel = "";
            for (Tracks.Group g : exo.getCurrentTracks().getGroups()) {
                if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
                for (int i = 0; i < g.length; i++) {
                    Format f = g.getTrackFormat(i);
                    if (f.language != null) langs.add(f.language.toLowerCase(java.util.Locale.US));
                    if (g.isTrackSelected(i)) { selGroup = groups; if (f.language != null) sel = f.language; }
                }
                groups++;
            }
            if (groups == 0) return;
            castLang = sel;
            castNotFirst = groups > 1 && langs.size() > 1 && selGroup > 0;
        } catch (Exception ignored) {}
    }

    // The sound a TV plays from the file as it is: the track the file marks as the main one, or else its first track.
    // That's not always the one playing on the phone (the phone may have picked a stereo AAC track while the file's
    // main track is Dolby or DTS, which most Chromecasts can't play: the picture shows with no sound).
    void waitForFormats(int n) {
        if (!casting) return;
        castVideo = ""; castAudio = ""; castCh = 0;
        String firstAudio = "", mainAudio = ""; int firstCh = 0, mainCh = 0;
        try {
            for (androidx.media3.common.Tracks.Group g : exo.getCurrentTracks().getGroups()) {
                for (int i = 0; i < g.length; i++) {
                    Format f = g.getTrackFormat(i);
                    String m = f.sampleMimeType; if (m == null) continue;
                    if (g.getType() == C.TRACK_TYPE_VIDEO && castVideo.isEmpty() && g.isTrackSelected(i)) castVideo = m;
                    if (g.getType() == C.TRACK_TYPE_AUDIO) {
                        if (firstAudio.isEmpty()) { firstAudio = m; firstCh = f.channelCount; }
                        if (mainAudio.isEmpty() && (f.selectionFlags & C.SELECTION_FLAG_DEFAULT) != 0) { mainAudio = m; mainCh = f.channelCount; }
                    }
                }
            }
        } catch (Exception ignored) {}
        castAudio = mainAudio.isEmpty() ? firstAudio : mainAudio;
        castCh = mainAudio.isEmpty() ? firstCh : mainCh;
        castLangInfo();
        // wait up to ~6 s for the phone to learn both the picture and the sound formats
        if ((castVideo.isEmpty() || castAudio.isEmpty()) && n < 12) { ui.postDelayed(() -> waitForFormats(n + 1), 500); return; }
        bg.execute(() -> {
            final List<String[]> tries = castSources();
            ui.post(() -> { if (!casting || castPlayer == null) return; castTries.clear(); castTries.addAll(tries); castTry = 0; sendCast(); });
        });
    }

    void sendCast() {
        if (!casting || castPlayer == null) return;
        if (castTry >= castTries.size()) { show("Your TV couldn't play this file", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL); return; }
        String[] src = castTries.get(castTry);
        MediaItem mi = new MediaItem.Builder().setUri(src[0]).setMimeType(src[1]).setMediaMetadata(meta(fullTitle)).build();
        castInfo();
        castPlayer.setMediaItem(mi, castGood);
        castPlayer.prepare();
        castPlayer.setPlayWhenReady(true);
        castWay = src[3];
        // what the TV is playing, so the "On the TV" island in Lumen can bring this remote back without starting it over
        prefs.edit().putString("castKey", curKey).putString("castNowWay", castWay).apply();
        ui.postDelayed(this::castInfo, 1500);
        current = castPlayer;
        view.setPlayer(castPlayer);
        lastCastPos = castGood;
        castSince = SystemClock.uptimeMillis(); castWall = 0; castLastPos = -1; castRunaway = 0;
        castBtn.setText(castTries.size() > 1 ? "Picture or sound wrong? Try another way (" + (castTry + 1) + "/" + castTries.size() + ")" : "Picture or sound wrong? Send again");
        castManualAt = 0;
    }
    void castManual() {
        if (!casting || castPlayer == null || castTries.isEmpty()) return;
        long p = castPlayer.getCurrentPosition();
        if (p > 0 && castRunaway == 0) castGood = Math.max(castGood, p);
        castTry = (castTry + 1) % castTries.size();
        show("Trying another way\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sendCast();
        castManualAt = SystemClock.uptimeMillis();
    }

    // the TV isn't playing it (an error, stuck loading, or the clock racing ahead = it's skipping pieces it can't play): next way
    void castNext(String why) {
        if (!casting) return;
        castTry++;
        if (castTry < castTries.size()) show("Trying another way\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sendCast();
    }

    // every half second while casting: is the TV really playing?
    void castWatch() {
        if (!casting || castPlayer == null || castTry >= castTries.size()) return;
        long now = SystemClock.uptimeMillis(), pos = castPlayer.getCurrentPosition();
        int st = castPlayer.getPlaybackState();
        boolean playing = st == Player.STATE_READY && castPlayer.getPlayWhenReady();
        if (castLastPos >= 0 && castWall > 0 && playing) {
            long dPos = pos - castLastPos, dWall = now - castWall;
            if (dWall > 0 && dPos > dWall * 3 + 1500) castRunaway++;        // more than 3x real time
            else if (dPos >= 0 && dPos <= dWall * 2 + 500) { castRunaway = 0; castGood = pos; lastCastPos = pos; }
            if (castRunaway >= 3) { castNext("runaway"); return; }
        }
        castLastPos = pos; castWall = now;
        if (castManualAt > 0 && playing && now - castManualAt > 60_000 && castRunaway == 0) { prefs.edit().putString("castWay", castTries.get(castTry)[3]).apply(); castManualAt = 0; }
        // still loading after 30 s: give up on this way
        if (!playing && st != Player.STATE_ENDED && now - castSince > 30_000 && castGood <= castFrom + 1000 && castPlayer.getPlayWhenReady()) castNext("stuck");
    }

    // What the TV gets: MP4 files as they are first; Real-Debrid's converted versions (HLS two ways, then its live MP4); the original last
    List<String[]> castSources() {
        List<String[]> out = new ArrayList<>();
        String path = curUrl.split("\\?")[0].toLowerCase();
        boolean mp4 = path.endsWith(".mp4") || path.endsWith(".m4v");
        if (mp4) out.add(new String[]{ curUrl, MimeTypes.VIDEO_MP4, "Playing on your TV", "file" });
        String[] conv = rdConverted();
        if (conv != null) {
            if (conv[0] != null) { out.add(new String[]{ conv[0], HLS_TS, "Playing on your TV (converted by Real-Debrid)", "hls-ts" }); out.add(new String[]{ conv[0], HLS_AUTO, "Playing on your TV (converted by Real-Debrid)", "hls" }); }
            if (conv[1] != null) out.add(new String[]{ conv[1], MimeTypes.VIDEO_MP4, "Playing on your TV (converted by Real-Debrid)", "live" });
        }
        if (!mp4) out.add(new String[]{ curUrl, mimeFor(curUrl), "Playing on your TV", "file" });
        // what Chromecasts play reliably: H.264 video with stereo AAC (or MP3) sound. Sound that isn't known yet counts as
        // not playable, so the TV never gets a file whose sound it may not be able to play.
        // Surround AAC (5.1 or 7.1) counts as not playable too: Google doesn't support it on Cast, and a TV can take it,
        // "play" it, and give no sound at all, so the TV's own sound check never notices.
        boolean known = !castVideo.isEmpty();
        boolean vOk = MimeTypes.VIDEO_H264.equals(castVideo);
        boolean stereo = castCh <= 2;   // 0 / NO_VALUE = not given; most files that leave it out are stereo
        boolean aOk = (MimeTypes.AUDIO_AAC.equals(castAudio) || MimeTypes.AUDIO_MPEG.equals(castAudio)) && stereo;
        String[] order;
        if (!known) order = null;
        else if (vOk && aOk) order = mp4 ? new String[]{ "file", "hls-ts", "hls", "live" } : new String[]{ "hls-ts", "hls", "live", "file" };
        else order = new String[]{ "live", "hls-ts", "hls", "file" };   // HEVC picture or Dolby/DTS/unknown sound: Real-Debrid's full conversion first
        if (castNotFirst) order = new String[]{ "hls-ts", "hls", "live", "file" };   // another language than the first: the version where it can be picked
        if (order != null) {
            List<String[]> sorted = new ArrayList<>();
            for (String k : order) for (String[] t : out) if (t[3].equals(k) && !sorted.contains(t)) sorted.add(t);
            for (String[] t : out) if (!sorted.contains(t)) sorted.add(t);
            out = sorted;
        } else {
            // formats not known: the way that worked last time goes first, but never the file as it is,
            // since this file's sound may be one the TV can't play
            String pref = prefs.getString("castWay", "");
            if (!pref.equals("file")) for (int i = 0; i < out.size(); i++) if (out.get(i)[3].equals(pref)) { out.add(0, out.remove(i)); break; }
            for (int i = 0; i < out.size() - 1; i++) if (out.get(i)[3].equals("file")) { out.add(out.remove(i)); break; }
        }
        return out;
    }

    // Real-Debrid's converted versions of the current file: { HLS link or null, live-MP4 link or null }, or null
    String[] rdConverted() {
        String id = rdIds.get(curUrl);
        if (id != null && !rdToken.isEmpty()) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.real-debrid.com/rest/1.0/streaming/transcode/" + URLEncoder.encode(id, "UTF-8")).openConnection();
                c.setConnectTimeout(15_000); c.setReadTimeout(20_000);
                c.setRequestProperty("Authorization", "Bearer " + rdToken);
                if (c.getResponseCode() == 200) {
                    JSONObject j = new JSONObject(read(c));
                    String hls = pick(j.opt("apple")), mp4 = pick(j.opt("liveMP4"));
                    if (hls != null || mp4 != null) return new String[]{ hls, mp4 };
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    void castFailed() { castNext("error"); }

    // casting ended (stopped from the phone or the TV): carry on here from the same spot
    void stopCast() {
        if (!casting) return;
        casting = false;
        long pos = castGood > 0 ? castGood : lastCastPos;
        fade(castBtn, false);
        fade(castView, false);
        if (shadow) endShadow(false);
        setRemote(false);
        current = exo;
        view.setPlayer(fwdPlayer);
        showUi(true);
        if (exo != null) { exo.setVolume(1f); exo.seekTo(pos); exo.play(); }
    }
}
