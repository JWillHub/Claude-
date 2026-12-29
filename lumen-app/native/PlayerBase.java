package io.github.jwillhub.lumen;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.media3.cast.CastPlayer;
import com.google.android.gms.cast.framework.CastContext;
import java.util.concurrent.ConcurrentHashMap;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.widget.ImageView;
import android.media.AudioManager;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

// The native player is split across a chain of classes that together make one Activity:
// PlayerBase (state, shared helpers) <- PlayerControls <- PlayerPanels <- PlayerGestures
// <- PlayerPlayback <- PlayerCasting <- PlayerActivity. Each file holds one area of the player;
// all of its state lives here so every part sees the same fields. Methods that one part calls in a
// later part are declared abstract at the bottom of this file.
abstract class PlayerBase extends AppCompatActivity {

    ExoPlayer exo;
    Player current;
    // ---- casting to a Chromecast TV ----
    CastContext castCtx;
    CastPlayer castPlayer;
    Player fwdPlayer;
    boolean casting = false, castForceConvert = false;
    long lastCastPos = 0;
    String curUrl = "";
    boolean triedConvert = false;
    final ConcurrentHashMap<String, String> rdIds = new ConcurrentHashMap<>();   // playable address -> Real-Debrid file id
    PlayerView view;
    LinearLayout bar;
    MediaItem item;
    boolean done = false, wasPip = false, userPickedTracks = false;
    String error = null;
    SharedPreferences prefs;
    int lc = Color.WHITE;   // Lumen's light colour
    LinearLayout hud;        // small see-through pill: "+10s", or Volume/Brightness with a thin level bar
    TextView hudLabel, hudPct;
    FrameLayout hudBar;
    View hudFill;
    AudioManager audio;
    int swipeMode = 0;       // 0 none, 1 volume, 2 brightness, -1 ignore (horizontal / edge)
    float swipeStartLevel = 0f;
    TextView nameView;

    // ---- episodes in a row, skip intro ----
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    String rdToken = "", show = "", curKey = "";
    int tmdbId = 0, curS = 0, curE = 0, qIndex = -1;
    boolean autoplay = true, curFinished = false, nextShown = false, nextCancelled = false, loadingNext = false;
    JSONArray queue = new JSONArray();
    final JSONArray played = new JSONArray();
    String preUrl = null; int preFor = -2; boolean prefetching = false;
    long creditsMs = -1, skipTarget = 0;
    String segInfo = "";
    String castArt = "", castSub = "", tvArt = "", tvLogo = "", tvOv = "", tvMeta = "", tvIdle = "";
    boolean tvSubs = true, shadow = false;
    String lastSub = null;
    final List<long[]> segs = new ArrayList<>();      // {start, end, kind 0 intro / 1 recap}
    TextView skipBtn, castBtn;
    int countdown = 0;
    boolean counting = false;
    android.animation.ValueAnimator fillAnim;   // the countdown fill glides across instead of stepping each second
    long lastSkipAt = 0; int runDir = 0, runTotal = 0;
    float downX, downY; boolean runTap = false;
    boolean autoSkip = false;
    final java.util.Set<Long> autoSkipped = new java.util.HashSet<>();
    long undoTo = 0, undoUntil = 0;

    // =====================================================================================================
    // Lumen's own controls: a title at the top, one glass dock at the bottom
    // (play/pause, times, progress bar, All episodes, Settings, Return), and the panels the dock opens.
    // =====================================================================================================
    FrameLayout root;
    String fullTitle = "";
    boolean allEps = false;
    String subSize = "", subStyle = "";
    TextView epView, tCur, tRem, bigT, bigD;
    View shade, dim, catcher;
    LinearLayout dock, bigTime, setPanel, epsPanel, upCard, lockUi, castView;
    FrameLayout castCircle;
    LumenUi.Seek seek;
    LumenUi.Icon playIcon;
    ImageView playBtn, epsBtn, gearBtn, retBtn;
    LumenUi.Ring upRing, lockRing;
    TextView upSmall, upName, credCap, castTv;
    ImageView upThumb, castArtView;
    boolean uiShown = false, locked = false, creditsOn = false, dragging = false;
    String panel = null, setView = "menu";
    long dragFrom = 0, dragPos = 0;
    float rate = 1f;
    int picMode = 0, epSeason = 0;
    final ExecutorService img = Executors.newFixedThreadPool(3);
    final java.util.Map<String, android.graphics.Bitmap> imgCache = new java.util.HashMap<>();

    interface Pick { void at(int k); }
    Typeface face(String f) { return Typeface.create(f, Typeface.NORMAL); }
    TextView text(float sp, int color, String font) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setTypeface(face(font));
        t.setIncludeFontPadding(false);
        return t;
    }
    ImageView iconButton(String path, boolean fill, int sizeDp, int iconDp) {
        ImageView b = new ImageView(this);
        b.setImageDrawable(new LumenUi.Icon(path, fill, Color.WHITE, dp(iconDp)));
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        b.setClickable(true);
        return b;
    }
    GradientDrawable round(int color, int radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }
    // the dock and the cast circle: Lumen's liquid glass with a lit rim
    Drawable glassR(int radiusDp) {
        GradientDrawable body = new GradientDrawable(); body.setCornerRadius(dp(radiusDp)); body.setColor(0xB3000000);
        GradientDrawable tint = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{ withAlpha(lc, 0x14), withAlpha(lc, 0x05), withAlpha(lc, 0x00) }); tint.setCornerRadius(dp(radiusDp));
        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ 0x14FFFFFF, 0x00FFFFFF, 0x00FFFFFF }); top.setCornerRadius(dp(radiusDp));
        GradientDrawable rim = new GradientDrawable(); rim.setCornerRadius(dp(radiusDp)); rim.setColor(0); rim.setStroke(Math.max(1, dp(1.5f)), withAlpha(lc, 0x5C));
        return new LayerDrawable(new Drawable[]{ body, tint, top, rim });
    }
    // the panels: darker glass so lists read clearly over any picture
    Drawable panelBg() {
        GradientDrawable g = new GradientDrawable(); g.setColor(0xEB000000);
        g.setCornerRadius(dp(22)); g.setStroke(Math.max(1, dp(1.5f)), withAlpha(lc, 0x52));
        return g;
    }

    // "Playing on Living Room" on one line, the TV's name brighter
    // =====================================================================================================
    // While casting the phone turns upright and becomes a remote: art, title, bar, play/pause with 10-second skips,
    // and Episodes, Settings, Return along the bottom.
    // =====================================================================================================
    FrameLayout remote;
    boolean remoteOn = false;
    ImageView rArt, rBg;   // rBg: the same art, blurred and darkened, filling the page behind everything
    TextView rTv, rTitle, rEp, rCur, rRem;
    LumenUi.Seek rSeek;
    LumenUi.Icon rPlayIcon;
    ImageView rEpsBtn;
    static final String REPLAY10 = "M3.5 12a8.5 8.5 0 1 0 2.6-6.1L3.5 8.5M3.5 3.5v5h5";
    static final String FWD10 = "M20.5 12a8.5 8.5 0 1 1-2.6-6.1l2.6 2.6M20.5 3.5v5h-5";

    static String clock(long ms) {
        long t = Math.max(0, ms) / 1000, h = t / 3600, m = (t / 60) % 60, s = t % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    // ---- showing and hiding the controls ----
    final Runnable autoHide = () -> { if (panel == null && !dragging && !casting) showUi(false); };

    final Runnable progress = new Runnable() {
        @Override public void run() {
            if (dock != null && (dock.getVisibility() == View.VISIBLE || remoteOn)) updateBar();
            ui.postDelayed(this, 250);
        }
    };
    Drawable activeBg() {
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        g.setColor(0x24FFFFFF); g.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        return g;
    }
    Drawable pressBg() {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{ android.R.attr.state_pressed }, round(0x14FFFFFF, 14, 0));
        s.addState(new int[]{}, round(0x00000000, 14, 0));
        return s;
    }

    // ---- audio and subtitle tracks ----
    static final class Tk { Tracks.Group g; int i; String name = "", info = ""; boolean sel; int type; }
    static String langName(String code) {
        if (code == null || code.isEmpty() || code.equals("und")) return "";
        try { String n = java.util.Locale.forLanguageTag(code).getDisplayLanguage(); return n == null || n.isEmpty() || n.equals(code) ? code : n; }
        catch (Exception e) { return code; }
    }
    static String codecName(String m) {
        if (m == null) return "";
        if (m.equals(MimeTypes.AUDIO_TRUEHD)) return "TrueHD";
        if (m.equals(MimeTypes.AUDIO_DTS)) return "DTS";
        if (m.equals(MimeTypes.AUDIO_DTS_HD)) return "DTS-HD";
        if (m.equals(MimeTypes.AUDIO_DTS_EXPRESS)) return "DTS Express";
        if (m.equals(MimeTypes.AUDIO_AC3)) return "Dolby Digital";
        if (m.equals(MimeTypes.AUDIO_E_AC3_JOC)) return "Atmos";
        if (m.equals(MimeTypes.AUDIO_E_AC3)) return "Dolby Digital+";
        if (m.equals(MimeTypes.AUDIO_AAC)) return "AAC";
        if (m.equals(MimeTypes.AUDIO_OPUS)) return "Opus";
        if (m.equals(MimeTypes.AUDIO_FLAC)) return "FLAC";
        if (m.equals(MimeTypes.AUDIO_MPEG)) return "MP3";
        return "";
    }

    // small TMDB pictures for the episode cards and the Up next card, kept while the player is open
    // a season change slides the old row out and the new one in, instead of swapping in one jump
    boolean seasonMoving;
    android.animation.ValueAnimator lockAnim;
    final Runnable hideLock = () -> { if (lockAnim == null) fade(lockUi, false); };

    long skipTo = 0;

    final Runnable hideHud = () -> hud.animate().alpha(0f).setDuration(ms(220)).withEndAction(() -> hud.setVisibility(View.GONE)).start();

    static String str(String s) { return s == null ? "" : s; }

    // Write where you are to the phone every few seconds, so the app still gets your resume point
    // if the player never closes normally (app swiped away, phone restarts, Android closes it in the background).
    long lastSaveAt = 0;

    // ---- Lumen look for the built-in controls: lighter shade, glass circles with a lit outline, a thin bar in the light colour ----
    static int withAlpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }
    // filled, raised buttons: a solid dark base with the light colour shading it from the top, no outline
    // liquid glass, like RC's round back button, tinted with the light colour:
    // a see-through dark body, an accent tint and a white sheen running corner to corner,
    // a soft highlight across the top and a thin bright rim
    GradientDrawable glassShape(boolean circle) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(circle ? GradientDrawable.OVAL : GradientDrawable.RECTANGLE);
        if (!circle) g.setCornerRadius(dp(22));
        return g;
    }
    android.graphics.drawable.Drawable glass(boolean circle) {
        GradientDrawable body = glassShape(circle);
        body.setColor(0x400B0B0F);
        GradientDrawable tint = glassShape(circle);
        tint.setOrientation(GradientDrawable.Orientation.TL_BR);
        tint.setColors(new int[]{ withAlpha(lc, 0x4A), withAlpha(lc, 0x1F), withAlpha(lc, 0x0A) });
        GradientDrawable sheen = glassShape(circle);
        sheen.setOrientation(GradientDrawable.Orientation.TL_BR);
        sheen.setColors(new int[]{ 0x2EFFFFFF, 0x0AFFFFFF, 0x00FFFFFF });
        GradientDrawable top = glassShape(circle);
        top.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        top.setColors(new int[]{ 0x40FFFFFF, 0x00FFFFFF, 0x00FFFFFF });
        GradientDrawable rim = glassShape(circle);
        rim.setColor(0x00000000);
        rim.setStroke(Math.max(1, dp(1)), 0x55FFFFFF);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[]{ body, tint, sheen, top, rim });
        int i = Math.max(1, dp(1));
        ld.setLayerInset(3, i, i, i, i);
        return ld;
    }

    TextView pillButton() {
        TextView b = new TextView(this);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        b.setLetterSpacing(0.04f);
        b.setPadding(dp(20), dp(11), dp(20), dp(11));
        b.setBackground(glass(false));
        b.setElevation(dp(6));
        b.setVisibility(View.GONE); b.setAlpha(0f);
        return b;
    }

    // Settings > Appearance > No animations: the player's fades and slides happen at once
    static boolean noAnim = false;
    static long ms(long d) { return noAnim ? 0 : d; }

    void fade(View v, boolean in) {
        if (in == (v.getVisibility() == View.VISIBLE)) return;
        v.animate().cancel();
        if (in) { v.setVisibility(View.VISIBLE); v.animate().alpha(1f).setDuration(ms(180)).start(); }
        else v.animate().alpha(0f).setDuration(ms(180)).withEndAction(() -> v.setVisibility(View.GONE)).start();
    }

    // ---- Every half second: show "Skip intro" during an intro, start the next-episode countdown near the end ----
    final Runnable tick = new Runnable() {
        @Override public void run() {
            if (exo == null) return;
            try { check(); } catch (Exception ignored) {}
            try { castWatch(); } catch (Exception ignored) {}
            try { if (casting || shadow) shadowSync(); } catch (Exception ignored) {}
            if (SystemClock.uptimeMillis() - lastSaveAt > 8000) saveSpot();
            if (retries > 0 && exo.isPlaying() && SystemClock.uptimeMillis() - lastErrAt > 60_000) retries = 0;
            ui.postDelayed(this, 500);
        }
    };

    final Runnable countTick = new Runnable() {
        @Override public void run() {
            if (!counting) return;
            countdown--;
            if (countdown <= 0) { goNext(); return; }
            ui.postDelayed(this, 1000);
        }
    };

    static String read(HttpURLConnection c) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            String line; while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }
    int segTries = 0;
    // TheIntroDB can answer with several release versions instead of one set of times: take the one closest to this video's length
    static JSONObject pickVersion(JSONObject j, long dur) {
        for (String k : new String[]{ "versions", "data", "media" }) {
            JSONArray vs = j.optJSONArray(k);
            if (vs == null || vs.length() == 0) continue;
            JSONObject best = null; long bestGap = Long.MAX_VALUE;
            for (int i = 0; i < vs.length(); i++) {
                JSONObject v = vs.optJSONObject(i); if (v == null) continue;
                long d = v.optLong("group_duration_ms", v.optLong("duration_ms", v.optLong("video_duration_ms", 0)));
                long gap = dur > 0 && d > 0 ? Math.abs(d - dur) : Long.MAX_VALUE - 1;
                if (best == null || gap < bestGap) { best = v; bestGap = gap; }
            }
            if (best != null) return best.has("intro") || best.has("credits") || best.has("recap") ? best : pickVersion(best, dur);
        }
        return j;
    }
    // a time from TheIntroDB in milliseconds: start_ms / end_ms, or start / end in seconds; -1 when missing
    static long msOf(JSONObject o, String k) {
        if (o.has(k + "_ms") && !o.isNull(k + "_ms")) return o.optLong(k + "_ms", -1);
        if (o.has(k) && !o.isNull(k)) return Math.round(o.optDouble(k, -1) * 1000);
        return -1;
    }

    static String mimeFor(String url) {
        String u = url == null ? "" : url.toLowerCase().split("\\?")[0];
        if (u.endsWith(".mkv")) return MimeTypes.VIDEO_MATROSKA;
        if (u.endsWith(".webm")) return MimeTypes.VIDEO_WEBM;
        if (u.endsWith(".m3u8")) return MimeTypes.APPLICATION_M3U8;
        if (u.endsWith(".avi")) return MimeTypes.VIDEO_AVI;
        if (u.endsWith(".ts")) return MimeTypes.VIDEO_MP2T;
        return MimeTypes.VIDEO_MP4;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // ---- Playback errors: reconnect on its own, and if that doesn't work, say what went wrong instead of closing ----
    int retries = 0;
    long lastErrAt = 0, resumeAt = 0;
    LinearLayout errPanel;
    TextView errText;

    static String friendly(int code) {
        if (code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) return "Real-Debrid refused the file. The link may have expired. Close and press Play again.";
        if (code >= 2000 && code < 3000) return "Lost the connection to Real-Debrid and couldn't get it back.";
        if (code >= 3000 && code < 4000) return "This file looks damaged or uses a format the player can't read. Try another version, or VLC.";
        if (code >= 4000 && code < 5000) return "The phone couldn't decode this video or audio. Try another version, or VLC.";
        return "Playback stopped.";
    }

    // ---- Lumen's TV screen (lumen/receiver/): the phone tells it what's playing over a private channel ----
    static final String CAST_NS = "urn:x-cast:io.github.jwillhub.lumen";
    String tvPill = "", castWay = "";
    int noAudioTries = 0;
    int browseFocus = -1, castEpFrom = 0;
    boolean browsePending = false;
    float browseX = -1f;
    final Runnable browseSend = () -> { browsePending = false; castBrowse(); };

    // ---- Casting: the TV plays the file from Real-Debrid; the phone becomes the remote ----
    // Letting go of a CastPlayer ends the Cast session, which stops the TV. So when you leave the player while the TV
    // is playing, the old one is parked here instead, and only let go once the session is over.
    static final List<CastPlayer> parked = new ArrayList<>();
    final Player.Listener castErr = new Player.Listener() {
        @Override public void onPlayerError(@NonNull PlaybackException e) { castFailed(); }
    };

    // HLS goes to the TV in two flavours: "application/x-mpegURL" = told the pieces are MPEG-TS (needed for sound on some),
    // "application/vnd.apple.mpegurl" = let the TV work it out. Either way it's a normal (not live) stream.
    static final String HLS_TS = "application/x-mpegURL", HLS_AUTO = "application/vnd.apple.mpegurl";
    static class HlsCastConverter implements androidx.media3.cast.MediaItemConverter {
        private final androidx.media3.cast.DefaultMediaItemConverter base = new androidx.media3.cast.DefaultMediaItemConverter();
        @Override public com.google.android.gms.cast.MediaQueueItem toMediaQueueItem(MediaItem item) {
            com.google.android.gms.cast.MediaQueueItem q = base.toMediaQueueItem(item);
            com.google.android.gms.cast.MediaInfo mi = q.getMedia();
            if (mi == null) return q;
            String type = item.localConfiguration != null && item.localConfiguration.mimeType != null ? item.localConfiguration.mimeType : mi.getContentType();
            com.google.android.gms.cast.MediaInfo.Builder b = new com.google.android.gms.cast.MediaInfo.Builder(mi.getContentId())
                .setContentType(type)
                .setStreamType(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_BUFFERED);
            if (HLS_TS.equals(type)) b.setHlsSegmentFormat(com.google.android.gms.cast.HlsSegmentFormat.TS).setHlsVideoSegmentFormat(com.google.android.gms.cast.HlsVideoSegmentFormat.MPEG2_TS);
            if (mi.getContentUrl() != null) b.setContentUrl(mi.getContentUrl());
            if (mi.getMetadata() != null) b.setMetadata(mi.getMetadata());
            if (mi.getCustomData() != null) b.setCustomData(mi.getCustomData());
            return new com.google.android.gms.cast.MediaQueueItem.Builder(b.build()).build();
        }
        @Override public MediaItem toMediaItem(com.google.android.gms.cast.MediaQueueItem q) { return base.toMediaItem(q); }
    }

    // ways to send the current file to the TV, best first; if one won't play, the next is tried
    final List<String[]> castTries = new ArrayList<>();
    int castTry = 0;
    long castFrom = 0, castGood = 0, castSince = 0, castWall = 0, castLastPos = -1;
    int castRunaway = 0;

    // the file's video and audio formats decide which way goes first; the phone usually knows them already
    // (it's been playing the file), otherwise wait up to ~3 s for them
    String castVideo = "", castAudio = "";
    int castCh = 0;   // channel count of the sound the TV will play (0 = not known)
    // the TV plays a file's first sound track unless it gets the converted version, where the language can be picked;
    // so when you've chosen another language than the first, the converted version goes first
    String castLang = "";
    boolean castNotFirst = false;
    static String lang3(String code) {
        try { return code == null || code.isEmpty() ? "" : java.util.Locale.forLanguageTag(code).getISO3Language(); } catch (Exception e) { return ""; }
    }

    // tapped "Try another way": the next way, going round to the first after the last.
    // If that way then plays for a minute, it's remembered and tried first next time.
    long castManualAt = 0;

    static String pick(Object o) {
        if (o instanceof String) return (String) o;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            if (j.optString("full", "").startsWith("http")) return j.optString("full");
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) { String v = j.optString(k.next(), ""); if (v.startsWith("http")) return v; }
        }
        return null;
    }

    // ---- implemented in the later parts ----
    abstract MediaMetadata meta(String title);
    abstract void showUi(boolean on);
    abstract void updateBar();
    abstract void openPanel(String p);
    abstract void closePanel();
    abstract void loadImage(String url, ImageView into);
    abstract void endCredits();
    abstract void startUnlockHold();
    abstract void stopUnlockHold();
    abstract long playDur(Player pl);
    abstract void show(String text, float level, int gravity);
    abstract void styleSubtitles(String size, String style);
    abstract void saveSpot();
    abstract void check();
    abstract boolean hasNext();
    abstract void cancelNext();
    abstract void goNext();
    abstract void goTo(final int want, boolean finishedCur);
    abstract void statusReadout();
    abstract boolean isPip();
    abstract void shadowSync();
    abstract void endShadow(boolean pause);
    abstract void tvToast(String t);
    abstract void castSend(JSONObject m);
    abstract void castMsg(String type, String k, String v);
    abstract void castBrowse();
    abstract void castInfo();
    abstract void castLangInfo();
    abstract void waitForFormats(int n);
    abstract void sendCast();
    abstract void castManual();
    abstract void castWatch();
    abstract List<String[]> castSources();
    abstract String[] rdConverted();
    abstract void castFailed();
    abstract void close(boolean ended);
}
