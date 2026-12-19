package io.github.jwillhub.lumen;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.os.SystemClock;
import org.json.JSONArray;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.media.AudioManager;
import android.view.HapticFeedbackConstants;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.ui.PlayerView;

// Full-screen player. Uses the phone's own video decoders (4K HEVC included) and an FFmpeg
// decoder for audio the phone can't play (DTS, TrueHD), so MKV files play like they do in VLC.
// Also: remembers your audio/subtitle language and shrinks to picture-in-picture when you leave.
public class PlayerActivity extends PlayerCasting {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // turning sideways: a quick crossfade over black instead of Android swinging the whole screen round
        try {
            WindowManager.LayoutParams wl = getWindow().getAttributes();
            wl.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE;
            getWindow().setAttributes(wl);
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK));
        } catch (Exception ignored) {}
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.hide(WindowInsetsCompat.Type.systemBars());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        prefs = getSharedPreferences("player", MODE_PRIVATE);

        Intent in = getIntent();
        String url = in.getStringExtra("url");
        String title = in.getStringExtra("title");
        long startMs = in.getLongExtra("startMs", 0L);
        curKey = str(in.getStringExtra("key"));
        show = str(in.getStringExtra("show"));
        rdToken = str(in.getStringExtra("rdToken"));
        curUrl = str(url);
        if (!str(in.getStringExtra("rdId")).isEmpty() && !curUrl.isEmpty()) rdIds.put(curUrl, in.getStringExtra("rdId"));
        tmdbId = in.getIntExtra("tmdbId", 0);
        curS = in.getIntExtra("season", 0);
        curE = in.getIntExtra("episode", 0);
        autoplay = in.getBooleanExtra("autoplay", true);
        try { queue = new JSONArray(str(in.getStringExtra("queue")).isEmpty() ? "[]" : in.getStringExtra("queue")); } catch (Exception e) { queue = new JSONArray(); }
        autoSkip = in.getBooleanExtra("autoSkip", false);
        castArt = str(in.getStringExtra("castArt")); castSub = str(in.getStringExtra("castSub"));
        tvArt = str(in.getStringExtra("tvArt")); tvLogo = str(in.getStringExtra("tvLogo")); tvOv = str(in.getStringExtra("tvOv")); tvMeta = str(in.getStringExtra("tvMeta")); tvIdle = str(in.getStringExtra("tvIdle"));
        tvSubs = prefs.getBoolean("tvSubs", true);
        noAnim = in.hasExtra("noAnim") ? in.getBooleanExtra("noAnim", false) : prefs.getBoolean("noAnim", false);
        prefs.edit().putBoolean("noAnim", noAnim).apply();
        try { String[] c = str(in.getStringExtra("light")).split(","); if (c.length == 3) lc = 0xFF000000 | (Integer.parseInt(c[0].trim()) << 16) | (Integer.parseInt(c[1].trim()) << 8) | Integer.parseInt(c[2].trim()); } catch (Exception e) { lc = Color.WHITE; }

        fullTitle = str(title);
        String epsJ = str(in.getStringExtra("episodes"));
        if (!epsJ.isEmpty()) {
            try {
                JSONArray a = new JSONArray(epsJ);
                int ix = in.getIntExtra("epIndex", -1);
                if (ix >= 0 && ix < a.length()) { queue = a; qIndex = ix; allEps = true; }
            } catch (Exception ignored) {}
        }
        subSize = str(in.getStringExtra("subSize")); subStyle = str(in.getStringExtra("subStyle"));

        view = new PlayerView(this);
        view.setBackgroundColor(Color.BLACK);
        view.setUseController(false);   // Lumen draws its own controls (below)
        view.setKeepScreenOn(true);
        styleSubtitles(subSize, subStyle);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildControls();
        ui.postDelayed(this::prefetchStills, 4000);   // so switching seasons shows pictures straight away

        // see-through pill with white text and a thin white level bar
        hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.HORIZONTAL);
        hud.setGravity(Gravity.CENTER_VERTICAL);
        hud.setPadding(dp(16), dp(9), dp(16), dp(9));
        hud.setBackground(glass(false));
        hudLabel = new TextView(this);
        hudLabel.setTextColor(Color.WHITE);
        hudLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        hudLabel.setLetterSpacing(0.02f);
        hudBar = new FrameLayout(this);
        View track = new View(this);
        GradientDrawable trackBg = new GradientDrawable(); trackBg.setColor(0x40FFFFFF); trackBg.setCornerRadius(dp(2));
        track.setBackground(trackBg);
        hudFill = new View(this);
        GradientDrawable fillBg = new GradientDrawable(); fillBg.setColor(lc); fillBg.setCornerRadius(dp(2));
        hudFill.setBackground(fillBg);
        hudBar.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        hudBar.addView(hudFill, new FrameLayout.LayoutParams(0, dp(3)));
        hudPct = new TextView(this);
        hudPct.setTextColor(0xCCFFFFFF);
        hudPct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hudPct.setMinWidth(dp(34));
        hudPct.setGravity(Gravity.END);
        hud.addView(hudLabel);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(110), dp(3));
        barLp.leftMargin = dp(12); barLp.rightMargin = dp(10);
        hud.addView(hudBar, barLp);
        hud.addView(hudPct);
        hud.setAlpha(0f);
        hud.setVisibility(View.GONE);
        root.addView(hud, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);

        // bottom-right: "Skip intro" (a see-through pill); it rises above the dock while the dock is showing
        skipBtn = pillButton();
        skipBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            Player sp = casting && castPlayer != null ? castPlayer : exo;
            if (sp == null) return;
            if (SystemClock.uptimeMillis() < undoUntil) { sp.seekTo(undoTo); undoUntil = 0; }   // undo an automatic skip
            else sp.seekTo(skipTarget);
            fade(skipBtn, false);
        });
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        slp.rightMargin = dp(28); slp.bottomMargin = dp(28);
        root.addView(skipBtn, slp);
        // while casting: if the TV has no picture or no sound, tap to send the file another way
        castBtn = pillButton();
        castBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); castManual(); });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        clp.topMargin = dp(80);
        root.addView(castBtn, clp);
        lockUi.bringToFront();
        setUpGestures();
        setContentView(root);

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true);
        // Start after ~1 s of video; keep up to 3 minutes ready, capped at 160 MB of memory while playing.
        // (The buffer lives in the app's own memory; 300 MB went past what Android allows and crashed on big 4K files.)
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(50_000, 180_000, 1_000, 2_500)
            .setTargetBufferBytes(160 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build();
        // Follow Real-Debrid's redirects and allow slower servers a little longer before giving up
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000);
        // Files without a seek index (some AVI/TS) can still be skipped through quickly; MKV and MP4 use their own index
        DefaultExtractorsFactory extractors = new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true);
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http), extractors);
        exo = new ExoPlayer.Builder(this, renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(sources)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build();

        // Start with the audio and subtitle languages you picked last time
        // Settings → Player languages; "Last used" falls back to what you picked in the player before
        String setA = str(in.getStringExtra("audioLang")), setT = str(in.getStringExtra("textLang"));
        String audio = !setA.isEmpty() ? setA : prefs.getString("audioLang", null);
        String text = !setT.isEmpty() ? setT : prefs.getString("textLang", null);
        TrackSelectionParameters.Builder tp = exo.getTrackSelectionParameters().buildUpon();
        if (audio != null && !audio.isEmpty()) tp.setPreferredAudioLanguage(audio);
        if ("off".equals(text)) { tp.setPreferredTextLanguage(null); tp.setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT); }
        else if (text != null && !text.isEmpty()) tp.setPreferredTextLanguage(text);
        exo.setTrackSelectionParameters(tp.build());

        item = new MediaItem.Builder()
            .setUri(url)
            .setMimeType(mimeFor(url))
            .setMediaMetadata(meta(title))
            .build();
        exo.setMediaItem(item);
        if (startMs > 0) exo.seekTo(startMs);
        // while casting, the phone itself must never make a sound: it only plays (silently) to follow subtitles
        exo.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean playing) {
                if (casting && playing && !shadow) exo.pause();
            }
        });
        exo.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state != Player.STATE_ENDED || current != exo) return;
                curFinished = true;
                if (hasNext() && autoplay && !nextCancelled) goNext(); else close(true);
            }
            @Override
            public void onPlayerError(@NonNull PlaybackException e) { if (casting) { if (shadow) ui.postDelayed(() -> { if (shadow && exo != null) { exo.prepare(); } }, 1500); return; } handleError(e); }
            @Override
            public void onCues(@NonNull androidx.media3.common.text.CueGroup cg) { if (shadow) sendSub(cg); }
            @Override
            public void onTrackSelectionParametersChanged(@NonNull TrackSelectionParameters p) {
                userPickedTracks = true;   // you changed audio or subtitles in the player's menu
            }
            @Override
            public void onTracksChanged(@NonNull Tracks tracks) {
                if (userPickedTracks) rememberTracks(tracks);
                if ("set".equals(panel)) renderSet();
            }
            @Override
            public void onIsPlayingChanged(boolean playing) { updatePip(); updateBar(); }
            @Override
            public void onPlayWhenReadyChanged(boolean play, int reason) { if (uiShown) showUi(true); }
        });
        current = exo;
        // the player's own Next button plays the next episode in the queue (otherwise it stays greyed out)
        view.setPlayer(fwdPlayer = new androidx.media3.common.ForwardingPlayer(exo) {
            @Override public boolean isCommandAvailable(int c) { return (c == Player.COMMAND_SEEK_TO_NEXT && hasNext()) || super.isCommandAvailable(c); }
            @Override public Player.Commands getAvailableCommands() { Player.Commands cm = super.getAvailableCommands(); return hasNext() ? cm.buildUpon().add(Player.COMMAND_SEEK_TO_NEXT).build() : cm; }
            @Override public void seekToNext() { if (hasNext()) goNext(); else super.seekToNext(); }
        });
        exo.prepare();
        exo.setPlayWhenReady(true);
        setUpCast();

        updatePip();
        applyPic();
        ui.post(progress);
        ui.postDelayed(() -> { if (!uiShown && !locked) showUi(true); }, 400);
        fetchSegments();
        ui.postDelayed(tick, 500);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (locked) { flashLock(); return; }
                if (panel != null) { closePanel(); return; }
                if (creditsOn) { if (counting) cancelNext(); else endCredits(); return; }
                close(false);
            }
        });
    }

    void close(boolean ended) {
        if (done) return;
        done = true;
        Intent out = new Intent();
        if (current != null) {
            long pos = casting ? castGood : current.getCurrentPosition();
            long dur = casting ? exo.getDuration() : current.getDuration();
            out.putExtra("positionMs", pos);
            out.putExtra("durationMs", dur == C.TIME_UNSET ? 0L : dur);
        }
        out.putExtra("ended", ended);
        out.putExtra("finished", curFinished || ended);
        out.putExtra("lastKey", curKey);
        out.putExtra("played", played.toString());
        saveSpot();
        if (error != null) out.putExtra("error", error);
        setResult(RESULT_OK, out);
        finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveSpot();
        // keep playing in picture-in-picture or on the TV; otherwise pause
        if (exo != null && current == exo && !isFinishing() && !isPip()) exo.pause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // the floating window was closed: save your place and return
        if (wasPip && !isFinishing() && current == exo) close(false);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        bg.shutdownNow();
        img.shutdownNow();
        if (exo != null) { exo.release(); exo = null; }
        // the TV keeps playing if you leave the player; only the phone's link to it is let go
        if (castPlayer != null) {
            try {
                try { view.setPlayer(null); } catch (Exception ignored) {}
                castPlayer.setSessionAvailabilityListener(null);
                castPlayer.removeListener(castErr);
                if (tvConnected()) parked.add(castPlayer); else castPlayer.release();
            } catch (Exception ignored) {}
            castPlayer = null;
        }
        super.onDestroy();
    }
}
