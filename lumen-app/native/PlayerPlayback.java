package io.github.jwillhub.lumen;

import android.app.PictureInPictureParams;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.SystemClock;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;

// Player, part 4: skip intro and the next-episode countdown, moving between episodes, Real-Debrid and
// TheIntroDB calls, remembered tracks, picture-in-picture, and playback errors. See PlayerBase.
abstract class PlayerPlayback extends PlayerGestures {

    void check() {
        if (loadingNext) return;
        final Player pl = casting && castPlayer != null ? castPlayer : exo;
        long pos = casting ? castGood : exo.getCurrentPosition(), dur = exo.getDuration();
        if (casting && castPlayer != null && castPlayer.getPlaybackState() == Player.STATE_READY) pos = castPlayer.getCurrentPosition();
        String label = null; long segStart = -1;
        for (long[] sg : segs) {
            if (pos >= sg[0] && pos < sg[1] - 1500) { label = sg[2] == 1 ? "Skip recap" : "Skip intro"; skipTarget = sg[1]; segStart = sg[0]; break; }
        }
        // Settings → Player → Skip intros automatically: jump once per intro, then offer "Undo skip" for 5 seconds
        if (label != null && autoSkip && !isPip() && !autoSkipped.contains(segStart)) {
            autoSkipped.add(segStart);
            undoTo = pos; undoUntil = SystemClock.uptimeMillis() + 5000;
            pl.seekTo(skipTarget);
            show(label.equals("Skip recap") ? "Skipped recap" : "Skipped intro", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            if (casting) castMsg("toast", "text", label.equals("Skip recap") ? "Skipped recap" : "Skipped intro");
            label = null;
        }
        String pill = "";
        if (SystemClock.uptimeMillis() < undoUntil && !isPip() && !locked) { skipBtn.setText("Undo skip"); fade(skipBtn, true); pill = "Undo skip"; }
        else if (label != null && !isPip() && !locked && !creditsOn && panel == null) { skipBtn.setText(label); fade(skipBtn, true); pill = label; } else fade(skipBtn, false);
        if (casting && !pill.equals(tvPill)) { tvPill = pill; castMsg("pill", "label", pill); }
        if (dur == C.TIME_UNSET || dur < 120_000) return;
        // Next episode comes up when the credits start, but never later than a few minutes from the end
        // (6% of the runtime, kept between 75 s and 4 min: about 3.5 min on an hour-long episode), since credits data can be late or missing
        long fallback = dur - Math.max(75_000L, Math.min(240_000L, (long) (dur * 0.06)));
        long trigger = creditsMs > dur / 2 && creditsMs < dur - 5000 ? Math.min(creditsMs, fallback) : fallback;
        if (hasNext() && pos > dur * 0.7) prefetchNext();
        if (!nextShown && pos >= trigger) {
            curFinished = true;   // counts as watched once the credits start
            if (hasNext()) showNext();
        }
    }

    boolean hasNext() { return queue != null && qIndex + 1 < queue.length() && !rdToken.isEmpty(); }

    void showNext() {
        nextShown = true;
        if (autoplay && !nextCancelled) { counting = true; countdown = 10; ui.postDelayed(countTick, 1000); }
        startCredits();
        if (!creditsOn) { counting = false; ui.removeCallbacks(countTick); return; }
        if (counting) startFill(); else upRing.set(1f, "\u25B6");
    }

    void cancelNext() {
        counting = false; nextCancelled = true; stopFill();
        ui.removeCallbacks(countTick);
        endCredits();
    }

    void prefetchNext() {
        if (prefetching || preFor == qIndex + 1) return;
        JSONObject n = queue.optJSONObject(qIndex + 1); if (n == null) return;
        if (!n.optString("url", "").isEmpty()) { preFor = qIndex + 1; preUrl = n.optString("url"); return; }
        prefetching = true;
        final int want = qIndex + 1; final String link = n.optString("link", "");
        bg.execute(() -> {
            String u = null;
            try { u = unrestrict(link); } catch (Exception ignored) {}
            final String got = u;
            ui.post(() -> { prefetching = false; if (got != null) { preFor = want; preUrl = got; } });
        });
    }

    void goNext() { if (hasNext()) goTo(qIndex + 1, true); }

    // play another episode: the next one at the credits (finished), or one picked in All episodes (keeps its spot)
    void goTo(final int want, boolean finishedCur) {
        if (loadingNext || exo == null || rdToken.isEmpty()) return;
        final JSONObject n = queue.optJSONObject(want);
        if (n == null || want == qIndex) { closePanel(); return; }
        counting = false; ui.removeCallbacks(countTick); stopFill();
        boolean fin = finishedCur || curFinished;
        try {
            JSONObject p = new JSONObject();
            long at = casting ? castGood : exo.getCurrentPosition();
            p.put("key", curKey); p.put("positionMs", at);
            long d = exo.getDuration(); p.put("durationMs", d == C.TIME_UNSET ? 0L : d);
            p.put("finished", fin);
            played.put(p);
            JSONObject me = qIndex >= 0 ? queue.optJSONObject(qIndex) : null;
            if (me != null) { if (fin) me.put("w", true); else me.put("startMs", at); }
        } catch (Exception ignored) {}
        loadingNext = true;
        closePanel(); endCredits();
        fade(skipBtn, false);
        exo.pause();
        show("Loading " + (n.optInt("s") > 0 ? "S" + n.optInt("s") + " E" + n.optInt("e") : "next episode") + "\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        String known = !n.optString("url", "").isEmpty() ? n.optString("url") : (preFor == want ? preUrl : null);
        if (known != null) { startEpisode(want, n, known); return; }
        bg.execute(() -> {
            String u = null;
            try { u = unrestrict(n.optString("link", "")); } catch (Exception ignored) {}
            final String got = u;
            ui.post(() -> {
                if (got == null) { loadingNext = false; error = "NEXT_EPISODE_UNAVAILABLE"; close(false); return; }
                startEpisode(want, n, got);
            });
        });
    }

    void startEpisode(int index, JSONObject n, String url) {
        if (shadow) endShadow(false);
        qIndex = index;
        curUrl = url;
        triedConvert = false;
        curKey = n.optString("key", "");
        curS = n.optInt("s", 0); curE = n.optInt("e", 0);
        curFinished = false; nextShown = false; nextCancelled = false; counting = false;
        segs.clear(); creditsMs = -1; preUrl = null; preFor = -2; autoSkipped.clear(); undoUntil = 0;
        String title = show + (n.optString("label", "").isEmpty() ? "" : " \u00b7 " + n.optString("label"));
        castSub = n.optString("name", "");
        fullTitle = title;
        setTitles();
        if (remoteOn) fillRemote();
        if (exo != null) exo.setPlaybackSpeed(rate);
        item = new MediaItem.Builder()
            .setUri(url)
            .setMimeType(mimeFor(url))
            .setMediaMetadata(meta(title))
            .build();
        exo.setMediaItem(item);
        long st = n.optLong("startMs", 0L);
        if (st > 0) exo.seekTo(st);
        exo.prepare();
        exo.setPlayWhenReady(!casting);
        loadingNext = false;
        fetchSegments();
        // casting: the phone loads the new episode quietly to learn its formats, then sends it to the TV
        if (casting) {
            castFrom = castGood = st; tvPill = ""; noAudioTries = 0;
            castLangInfo();
            if (!castVideo.isEmpty()) bg.execute(() -> {   // same show, same kind of file: the way that worked goes first
                final List<String[]> tries = castSources();
                ui.post(() -> { if (!casting || castPlayer == null) return; castTries.clear(); castTries.addAll(tries); castTry = 0; sendCast(); });
            });
            else waitForFormats(0);
        }
    }

    // Real-Debrid: turn a library link into a playable address (same call the app makes)
    String unrestrict(String link) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.real-debrid.com/rest/1.0/unrestrict/link").openConnection();
        c.setConnectTimeout(15_000); c.setReadTimeout(20_000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + rdToken);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = c.getOutputStream()) { o.write(("link=" + URLEncoder.encode(link, "UTF-8")).getBytes("UTF-8")); }
        if (c.getResponseCode() != 200) throw new Exception("rd " + c.getResponseCode());
        JSONObject j = new JSONObject(read(c));
        String u = j.optString("download", "");
        if (!u.isEmpty() && !j.optString("id", "").isEmpty()) rdIds.put(u, j.optString("id"));
        return u.isEmpty() ? null : u;
    }

    // TheIntroDB: community timestamps for intros, recaps and credits (episodes only)
    void statusReadout() {
        int left = queue == null ? 0 : Math.max(0, queue.length() - qIndex - 1);
        show("Intro data: " + segInfo + "\nCredits: " + (creditsMs > 0 ? (creditsMs / 60000) + "m" : "not known (next shows a few minutes from the end)")
            + "\nUp next: " + (left > 0 ? left + " episode" + (left == 1 ? "" : "s") : "none") + (rdToken.isEmpty() ? " (no Real-Debrid key)" : "")
            + "\nShow " + tmdbId + " · S" + curS + " E" + curE + " · auto-skip " + (autoSkip ? "on" : "off"), -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    }
    void fetchSegments() {
        segInfo = "no show id";
        if (tmdbId <= 0 || curS <= 0 || curE <= 0) return;
        // TheIntroDB matches by the video's length (it keeps a set of times per release), so wait until the length is known
        long durNow = exo == null ? C.TIME_UNSET : exo.getDuration();
        if ((durNow == C.TIME_UNSET || durNow <= 0) && segTries++ < 20) { segInfo = "waiting for the video length"; final String k0 = curKey; ui.postDelayed(() -> { if (k0.equals(curKey)) fetchSegments(); }, 500); return; }
        segTries = 0;
        segInfo = "looking up";
        final String key = curKey; final int t = tmdbId, s0 = curS, e0 = curE;
        final long dur = durNow == C.TIME_UNSET ? 0 : Math.max(0, durNow);
        bg.execute(() -> {
            List<long[]> found = new ArrayList<>(); long credits = -1; String note = "no data for this episode";
            outer:
            for (String v : new String[]{ "v3", "v4" }) {
                for (int withDur = dur > 0 ? 1 : 0; withDur >= 0; withDur--) {
                    try {
                        String u = "https://api.theintrodb.org/" + v + "/media?tmdb_id=" + t + "&season=" + s0 + "&episode=" + e0 + (withDur == 1 ? "&duration_ms=" + dur : "");
                        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                        c.setConnectTimeout(8000); c.setReadTimeout(8000);
                        c.setRequestProperty("Accept", "application/json");
                        c.setRequestProperty("User-Agent", "Lumen/1.0 (Android)");
                        int code = c.getResponseCode();
                        if (code != 200) { note = v + " answered " + code; continue; }
                        JSONObject got = pickVersion(new JSONObject(read(c)), dur);
                        List<long[]> f = new ArrayList<>(); long cr0 = -1;
                        String[] kinds = { "intro", "recap" };
                        for (int k = 0; k < kinds.length; k++) {
                            JSONArray arr = got.optJSONArray(kinds[k]); if (arr == null) continue;
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject o = arr.optJSONObject(i); if (o == null) continue;
                                long st = msOf(o, "start"), en = msOf(o, "end");
                                if (st < 0) st = 0;
                                if (en < 0 && k == 1 && dur > 0) continue;
                                if (en > st + 3000) f.add(new long[]{ st, en, k });
                            }
                        }
                        JSONArray cr = got.optJSONArray("credits");
                        if (cr != null && cr.length() > 0) { JSONObject o = cr.optJSONObject(0); if (o != null) cr0 = msOf(o, "start"); }
                        if (!f.isEmpty() || cr0 > 0) { found = f; credits = cr0; note = v + ": " + f.size() + " skip" + (f.size() == 1 ? "" : "s") + (cr0 > 0 ? " + credits" : ""); break outer; }
                        note = v + ": nothing for this episode (" + (got.has("kind") ? got.optString("kind") : "no segments") + ")";
                    } catch (Exception ex) { note = v + " failed (" + ex.getClass().getSimpleName() + ")"; }
                }
            }
            final List<long[]> fz = found; final long cf = credits; final String nz = note;
            ui.post(() -> { if (!key.equals(curKey)) return; segs.clear(); segs.addAll(fz); creditsMs = cf; segInfo = nz; if (casting) castInfo(); });
        });
    }


    // ---- Remember track choices ----
    void rememberTracks(Tracks tracks) {
        String audio = null, text = "";
        for (Tracks.Group g : tracks.getGroups()) {
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSelected(i)) continue;
                Format f = g.getTrackFormat(i);
                if (g.getType() == C.TRACK_TYPE_AUDIO && f.language != null) audio = f.language;
                if (g.getType() == C.TRACK_TYPE_TEXT) text = f.language != null ? f.language : "und";
            }
        }
        SharedPreferences.Editor e = prefs.edit();
        if (audio != null) e.putString("audioLang", audio);
        e.putString("textLang", text);   // "" means subtitles off
        e.apply();
        userPickedTracks = false;
    }

    // ---- Picture-in-picture ----
    boolean isPip() { return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode(); }

    void updatePip() {
        if (Build.VERSION.SDK_INT < 26) return;
        try { setPictureInPictureParams(pipParams()); } catch (Exception ignored) {}
    }

    PictureInPictureParams pipParams() {
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder().setAspectRatio(new Rational(16, 9));
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(current == exo && exo != null && exo.isPlaying());   // swipe home while playing: keep watching in a small window
            b.setSeamlessResizeEnabled(true);
        }
        return b.build();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT < 31 && current == exo && exo.isPlaying()) {
            try { enterPictureInPictureMode(pipParams()); } catch (Exception ignored) {}
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, @NonNull Configuration config) {
        super.onPictureInPictureModeChanged(inPip, config);
        if (inPip) wasPip = true;
        if (inPip) {
            closePanel(); endCredits();
            for (View v : new View[]{ bar, dock, shade, skipBtn, lockUi, hud }) { v.animate().cancel(); v.setVisibility(View.GONE); }
            uiShown = false;
        } else showUi(false);
    }

    void handleError(PlaybackException e) {
        if (exo == null || done) return;
        lastErrAt = SystemClock.uptimeMillis();
        long pos = exo.getCurrentPosition();
        if (pos > 0) resumeAt = pos;
        int code = e.errorCode;
        String detail = e.getErrorCodeName();
        Throwable c = e.getCause();
        if (c instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
            detail += " (HTTP " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) c).responseCode + ")";
        else if (c != null && c.getMessage() != null) detail += " (" + c.getClass().getSimpleName() + ": " + (c.getMessage().length() > 120 ? c.getMessage().substring(0, 120) : c.getMessage()) + ")";
        boolean network = code >= 2000 && code < 3000;
        // a file the phone's player can't read (some MKVs use compression it doesn't support): play Real-Debrid's converted stream instead
        if (!network && !triedConvert && !rdToken.isEmpty() && rdIds.get(curUrl) != null) {
            triedConvert = true;
            logError(detail + " at " + fmt(resumeAt) + ", switching to Real-Debrid's converted stream");
            show("Switching to Real-Debrid's converted stream\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            final long at = resumeAt;
            final String det = detail;
            final String title = fullTitle;
            bg.execute(() -> {
                final String[] src = rdConverted();
                ui.post(() -> {
                    if (exo == null || done) return;
                    if (src == null) { error = e.getErrorCodeName(); showErrorPanel(friendly(code) + "\n\n" + det); return; }
                    exo.setMediaItem(new MediaItem.Builder().setUri(src[0]).setMimeType(src[1])
                        .setMediaMetadata(meta(title)).build(), at);
                    exo.prepare(); exo.setPlayWhenReady(true);
                });
            });
            return;
        }
        int maxTries = network ? 6 : 1;   // connection trouble: keep trying; decoder/file trouble: one more go
        logError(detail + " at " + fmt(resumeAt) + (retries < maxTries ? ", retrying" : ", gave up"));
        if (retries < maxTries) {
            retries++;
            show(network ? "Connection lost \u00b7 reconnecting\u2026" : "Playback hiccup \u00b7 retrying\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            final long at = resumeAt;
            ui.postDelayed(() -> {
                if (exo == null || done) return;
                exo.seekTo(at); exo.prepare(); exo.setPlayWhenReady(true);
            }, Math.min(1000L * retries * retries, 15_000L));
            return;
        }
        error = e.getErrorCodeName();
        showErrorPanel(friendly(code) + "\n\n" + detail);
    }

    String fmt(long ms) { long t = ms / 1000; return String.format(java.util.Locale.US, "%d:%02d:%02d", t / 3600, (t / 60) % 60, t % 60); }

    // also goes into the "closed unexpectedly" report the app shows on its next start
    void logError(String text) {
        try {
            SharedPreferences d = getSharedPreferences("diag", MODE_PRIVATE);
            String when = new java.text.SimpleDateFormat("MMM d h:mm:ss a", java.util.Locale.US).format(new java.util.Date());
            String line = when + "  Player: " + text + (nameView != null ? " [" + nameView.getText() + "]" : "") + "\n";
            String prev = d.getString("pending", "");
            if (prev.length() > 4000) prev = prev.substring(prev.length() - 4000);
            d.edit().putString("pending", prev + line).apply();
        } catch (Throwable ignored) {}
    }

    void showErrorPanel(String text) {
        if (errPanel == null) {
            errPanel = new LinearLayout(this);
            errPanel.setOrientation(LinearLayout.VERTICAL);
            errPanel.setGravity(Gravity.CENTER_HORIZONTAL);
            errPanel.setPadding(dp(24), dp(20), dp(24), dp(20));
            GradientDrawable bgp = new GradientDrawable(); bgp.setColor(0xD9000000); bgp.setCornerRadius(dp(18)); bgp.setStroke(dp(1), 0x33FFFFFF);
            errPanel.setBackground(bgp);
            errText = new TextView(this);
            errText.setTextColor(Color.WHITE);
            errText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            errText.setGravity(Gravity.CENTER);
            errText.setTextIsSelectable(true);
            errPanel.addView(errText, new LinearLayout.LayoutParams(dp(420), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            TextView again = pillButton(); again.setText("Try again"); again.setVisibility(View.VISIBLE); again.setAlpha(1f);
            TextView quit = pillButton(); quit.setText("Close"); quit.setVisibility(View.VISIBLE); quit.setAlpha(1f);
            again.setOnClickListener(v -> {
                errPanel.setVisibility(View.GONE); error = null; retries = 0;
                if (exo != null) { exo.seekTo(resumeAt); exo.prepare(); exo.setPlayWhenReady(true); }
            });
            quit.setOnClickListener(v -> close(false));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bl.setMargins(dp(8), dp(18), dp(8), 0);
            row.addView(again, bl); row.addView(quit, new LinearLayout.LayoutParams(bl));
            errPanel.addView(row);
            ((FrameLayout) view.getParent()).addView(errPanel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        errText.setText(text);
        errPanel.setVisibility(View.VISIBLE);
        errPanel.bringToFront();
        showUi(false);
    }
}
