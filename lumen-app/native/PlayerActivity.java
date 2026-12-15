package io.github.jwillhub.lumen;

import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.ImageButton;
import android.view.ContextThemeWrapper;
import androidx.media3.cast.CastPlayer;
import androidx.media3.cast.SessionAvailabilityListener;
import androidx.mediarouter.app.MediaRouteButton;
import com.google.android.gms.cast.framework.CastButtonFactory;
import com.google.android.gms.cast.framework.CastContext;
import java.util.concurrent.ConcurrentHashMap;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.widget.ImageView;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.media.AudioManager;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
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
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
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
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

// Full-screen player. Uses the phone's own video decoders (4K HEVC included) and an FFmpeg
// decoder for audio the phone can't play (DTS, TrueHD), so MKV files play like they do in VLC.
// Also: remembers your audio/subtitle language and shrinks to picture-in-picture when you leave.
public class PlayerActivity extends AppCompatActivity {
    private ExoPlayer exo;
    private Player current;
    // ---- casting to a Chromecast TV ----
    private CastContext castCtx;
    private CastPlayer castPlayer;
    private Player fwdPlayer;
    private boolean casting = false, castForceConvert = false;
    private long lastCastPos = 0;
    private String curUrl = "";
    private boolean triedConvert = false;
    private final ConcurrentHashMap<String, String> rdIds = new ConcurrentHashMap<>();   // playable address -> Real-Debrid file id
    private PlayerView view;
    private LinearLayout bar;
    private MediaItem item;
    private boolean done = false, wasPip = false, userPickedTracks = false;
    private String error = null;
    private SharedPreferences prefs;
    private int lc = Color.WHITE;   // Lumen's light colour
    private LinearLayout hud;        // small see-through pill: "+10s", or Volume/Brightness with a thin level bar
    private TextView hudLabel, hudPct;
    private FrameLayout hudBar;
    private View hudFill;
    private AudioManager audio;
    private int swipeMode = 0;       // 0 none, 1 volume, 2 brightness, -1 ignore (horizontal / edge)
    private float swipeStartLevel = 0f;
    private TextView nameView;

    // ---- episodes in a row, skip intro ----
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private String rdToken = "", show = "", curKey = "";
    private int tmdbId = 0, curS = 0, curE = 0, qIndex = -1;
    private boolean autoplay = true, curFinished = false, nextShown = false, nextCancelled = false, loadingNext = false;
    private JSONArray queue = new JSONArray();
    private final JSONArray played = new JSONArray();
    private String preUrl = null; private int preFor = -2; private boolean prefetching = false;
    private long creditsMs = -1, skipTarget = 0;
    private String segInfo = "";
    private String castArt = "", castSub = "", tvArt = "", tvLogo = "", tvOv = "", tvMeta = "", tvIdle = "";
    private boolean tvSubs = true, shadow = false;
    private String lastSub = null;
    // what the Chromecast shows while loading and paused: title, episode name (or year) and wide artwork
    private MediaMetadata meta(String title) {
        MediaMetadata.Builder b = new MediaMetadata.Builder().setTitle(title).setDisplayTitle(title);
        if (!castSub.isEmpty()) { b.setSubtitle(castSub); b.setArtist(castSub); }
        if (!castArt.isEmpty()) b.setArtworkUri(android.net.Uri.parse(castArt));
        b.setMediaType(curS > 0 ? MediaMetadata.MEDIA_TYPE_TV_SHOW : MediaMetadata.MEDIA_TYPE_MOVIE);
        return b.build();
    }
    private final List<long[]> segs = new ArrayList<>();      // {start, end, kind 0 intro / 1 recap}
    private TextView skipBtn, castBtn;
    private int countdown = 0;
    private boolean counting = false;
    private android.animation.ValueAnimator fillAnim;   // the countdown fill glides across instead of stepping each second
    private long lastSkipAt = 0; private int runDir = 0, runTotal = 0;
    private float downX, downY; private boolean runTap = false;
    private boolean autoSkip = false;
    private final java.util.Set<Long> autoSkipped = new java.util.HashSet<>();
    private long undoTo = 0, undoUntil = 0;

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

    // =====================================================================================================
    // Lumen's own controls: a title at the top, one glass dock at the bottom
    // (play/pause, times, progress bar, All episodes, Settings, Return), and the panels the dock opens.
    // =====================================================================================================
    private FrameLayout root;
    private String fullTitle = "";
    private boolean allEps = false;
    private String subSize = "", subStyle = "";
    private TextView epView, tCur, tRem, bigT, bigD;
    private View shade, dim, catcher;
    private LinearLayout dock, bigTime, setPanel, epsPanel, upCard, lockUi, castView;
    private FrameLayout castCircle;
    private LumenUi.Seek seek;
    private LumenUi.Icon playIcon;
    private ImageView playBtn, epsBtn, gearBtn, retBtn;
    private LumenUi.Ring upRing, lockRing;
    private TextView upSmall, upName, credCap, castTv;
    private ImageView upThumb, castArtView;
    private boolean uiShown = false, locked = false, creditsOn = false, dragging = false;
    private String panel = null, setView = "menu";
    private long dragFrom = 0, dragPos = 0;
    private float rate = 1f;
    private int picMode = 0, epSeason = 0;
    private final ExecutorService img = Executors.newFixedThreadPool(3);
    private final java.util.Map<String, android.graphics.Bitmap> imgCache = new java.util.HashMap<>();

    private interface Pick { void at(int k); }
    private Typeface face(String f) { return Typeface.create(f, Typeface.NORMAL); }
    private TextView text(float sp, int color, String font) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setTypeface(face(font));
        t.setIncludeFontPadding(false);
        return t;
    }
    private ImageView iconButton(String path, boolean fill, int sizeDp, int iconDp) {
        ImageView b = new ImageView(this);
        b.setImageDrawable(new LumenUi.Icon(path, fill, Color.WHITE, dp(iconDp)));
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        b.setClickable(true);
        return b;
    }
    private GradientDrawable round(int color, int radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }
    // the dock and the cast circle: Lumen's liquid glass with a lit rim
    private Drawable glassR(int radiusDp) {
        GradientDrawable body = new GradientDrawable(); body.setCornerRadius(dp(radiusDp)); body.setColor(0xB3000000);
        GradientDrawable tint = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{ withAlpha(lc, 0x14), withAlpha(lc, 0x05), withAlpha(lc, 0x00) }); tint.setCornerRadius(dp(radiusDp));
        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ 0x14FFFFFF, 0x00FFFFFF, 0x00FFFFFF }); top.setCornerRadius(dp(radiusDp));
        GradientDrawable rim = new GradientDrawable(); rim.setCornerRadius(dp(radiusDp)); rim.setColor(0); rim.setStroke(Math.max(1, dp(1.5f)), withAlpha(lc, 0x5C));
        return new LayerDrawable(new Drawable[]{ body, tint, top, rim });
    }
    // the panels: darker glass so lists read clearly over any picture
    private Drawable panelBg() {
        GradientDrawable g = new GradientDrawable(); g.setColor(0xEB000000);
        g.setCornerRadius(dp(22)); g.setStroke(Math.max(1, dp(1.5f)), withAlpha(lc, 0x52));
        return g;
    }

    private void buildControls() {
        // casting: the phone shows the artwork and which TV is playing
        castView = new LinearLayout(this);
        castView.setOrientation(LinearLayout.VERTICAL); castView.setGravity(Gravity.CENTER);
        castView.setBackgroundColor(0xFF050505);
        FrameLayout castWrap = new FrameLayout(this);
        castArtView = new ImageView(this); castArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        castArtView.setClipToOutline(true); castArtView.setBackground(round(0xFF111114, 16, 0x2EFFFFFF));
        castWrap.addView(castArtView, new FrameLayout.LayoutParams(dp(250), dp(140)));
        castView.addView(castWrap, new LinearLayout.LayoutParams(dp(250), dp(140)));
        castTv = text(14, Color.WHITE, "sans-serif"); setCastTv("Your TV");
        LinearLayout.LayoutParams tvl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tvl.topMargin = dp(14);
        castView.addView(castTv, tvl);
        castView.setVisibility(View.GONE);
        castView.setPadding(0, dp(76), 0, dp(104));   // centred in the space between the title and the dock
        root.addView(castView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildRemote();

        // soft shade top and bottom while the controls show, so white text reads on bright scenes
        shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ 0x80000000, 0x00000000, 0x00000000, 0x26000000, 0xB3000000 }));
        shade.setAlpha(0f); shade.setVisibility(View.GONE);
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dim = new View(this); dim.setBackgroundColor(0x61000000); dim.setVisibility(View.GONE);
        dim.setOnClickListener(v -> { if (panel != null) closePanel(); });   // tap outside a panel to close it
        root.addView(dim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // the time you'll land on, large, while dragging the bar
        bigTime = new LinearLayout(this); bigTime.setOrientation(LinearLayout.VERTICAL); bigTime.setGravity(Gravity.CENTER_HORIZONTAL);
        bigT = text(44, Color.WHITE, "sans-serif-thin"); bigT.setLetterSpacing(0.04f); bigT.setFontFeatureSettings("tnum");
        bigD = text(12, 0x99F2F2F2, "sans-serif-light"); bigD.setFontFeatureSettings("tnum");
        bigTime.addView(bigT);
        LinearLayout.LayoutParams bdl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); bdl.topMargin = dp(6);
        bigTime.addView(bigD, bdl);
        bigTime.setVisibility(View.GONE); bigTime.setTranslationY(-dp(30));
        root.addView(bigTime, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // top: show name, the episode under it, and the cast button
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(30), dp(18), dp(28), dp(10));
        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        nameView = text(16, Color.WHITE, "sans-serif"); nameView.setLetterSpacing(0.02f);
        nameView.setSingleLine(true); nameView.setEllipsize(TextUtils.TruncateAt.END); nameView.setShadowLayer(6f, 0f, 1f, 0x99000000);
        nameView.setOnLongClickListener(v -> { statusReadout(); return true; });   // what the player knows about skips and the next episode
        epView = text(12, 0x99F2F2F2, "sans-serif-light"); epView.setLetterSpacing(0.03f);
        epView.setSingleLine(true); epView.setEllipsize(TextUtils.TruncateAt.END); epView.setShadowLayer(6f, 0f, 1f, 0x99000000);
        titles.addView(nameView);
        LinearLayout.LayoutParams evl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); evl.topMargin = dp(4);
        titles.addView(epView, evl);
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        try {
            castCtx = CastContext.getSharedInstance(this);
            castCircle = new FrameLayout(this);
            castCircle.setBackground(glass(true)); castCircle.setElevation(dp(4));
            MediaRouteButton cb = new MediaRouteButton(new ContextThemeWrapper(this, androidx.mediarouter.R.style.Theme_MediaRouter));
            CastButtonFactory.setUpMediaRouteButton(getApplicationContext(), cb);
            cb.setContentDescription("Cast to TV");
            castCircle.addView(cb, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
            bar.addView(castCircle, new LinearLayout.LayoutParams(dp(42), dp(42)));
        } catch (Throwable t) { castCtx = null; }
        bar.setAlpha(0f); bar.setVisibility(View.GONE);
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        setTitles();

        // the dock
        dock = new LinearLayout(this);
        // the play bar on its own across the screen, with the time and the three buttons under it (no glass box)
        dock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout dockRow = new LinearLayout(this); dockRow.setOrientation(LinearLayout.HORIZONTAL); dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dock.setClickable(true);   // taps on the dock's empty parts don't reach the video
        // play / pause sits in the middle of the screen: a see-through glass circle, so the picture shows through
        playIcon = new LumenUi.Icon(LumenUi.PAUSE, true, Color.WHITE, dp(30));
        playBtn = new ImageView(this); playBtn.setImageDrawable(playIcon); playBtn.setScaleType(ImageView.ScaleType.CENTER);
        playBtn.setBackground(glass(true)); playBtn.setContentDescription("Play or pause"); playBtn.setElevation(dp(6));
        playBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); togglePlay(); });
        playBtn.setAlpha(0f); playBtn.setVisibility(View.GONE);
        root.addView(playBtn, new FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER));
        tCur = text(12, 0xC7F2F2F2, "sans-serif-light"); tCur.setFontFeatureSettings("tnum"); tCur.setMinWidth(dp(44));
        tCur.setShadowLayer(6f, 0f, 1f, 0x99000000);
        LinearLayout.LayoutParams tcl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); tcl.leftMargin = dp(6);
        dockRow.addView(tCur, tcl);
        seek = new LumenUi.Seek(this, lc);
        seek.listener = new LumenUi.SeekListener() {
            @Override public void onStart(long at) {
                dragging = true; Player pl = current != null ? current : exo;
                dragFrom = pl != null ? pl.getCurrentPosition() : 0; dragPos = at;
                ui.removeCallbacks(autoHide);
                bigTime.setVisibility(View.VISIBLE); dim.setVisibility(View.VISIBLE);
                fade(playBtn, false);
                updateDrag();
            }
            @Override public void onMove(long at) { dragPos = at; updateDrag(); }
            @Override public void onEnd(long at) {
                dragging = false; Player pl = current != null ? current : exo;
                if (pl != null) pl.seekTo(at);
                bigTime.setVisibility(View.GONE); dim.setVisibility(panel != null ? View.VISIBLE : View.GONE);
                showUi(true);
            }
        };
        rSeek.listener = seek.listener;
        dock.addView(seek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
        dock.addView(dockRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        tRem = text(12, 0xC7F2F2F2, "sans-serif-light"); tRem.setFontFeatureSettings("tnum"); tRem.setMinWidth(dp(50)); tRem.setGravity(Gravity.END);
        // (tRem is kept for the remote's times; the bar shows "18:32 / 48:10" on the left)
        epsBtn = iconButton(LumenUi.EPISODES, false, 40, 21); epsBtn.setContentDescription("All episodes");
        epsBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); openPanel("eps"); });
        gearBtn = iconButton(LumenUi.GEAR, false, 40, 21); gearBtn.setContentDescription("Settings");
        gearBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); openPanel("set"); });
        retBtn = iconButton(LumenUi.EXIT, false, 40, 21); retBtn.setContentDescription("Back to the title page");
        retBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); close(false); });
        for (ImageView b : new ImageView[]{ epsBtn, gearBtn, retBtn }) {
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) b.getLayoutParams(); l.leftMargin = dp(10);
            dockRow.addView(b, l);
        }
        epsBtn.setVisibility(allEps ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        dl.leftMargin = dp(28); dl.rightMargin = dp(24); dl.bottomMargin = dp(8);
        dock.setAlpha(0f); dock.setVisibility(View.GONE);
        root.addView(dock, dl);

        // Settings: Audio, Subtitles, Playback, Lock screen; each opens on its own
        setPanel = new LinearLayout(this); setPanel.setOrientation(LinearLayout.VERTICAL);
        setPanel.setBackground(panelBg()); setPanel.setPadding(dp(10), dp(10), dp(10), dp(10)); setPanel.setElevation(dp(10));
        setPanel.setClickable(true); setPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams spl = new FrameLayout.LayoutParams(dp(340), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        spl.rightMargin = dp(24); spl.bottomMargin = dp(100);
        root.addView(setPanel, spl);

        // All episodes: a row of cards for one season, with buttons to switch season
        epsPanel = new LinearLayout(this); epsPanel.setOrientation(LinearLayout.VERTICAL); epsPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams epl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        epl.bottomMargin = dp(102);
        root.addView(epsPanel, epl);

        // the credits: the video steps back, Up next counts down in a ring
        catcher = new View(this); catcher.setClickable(true); catcher.setVisibility(View.GONE);
        catcher.setOnClickListener(v -> { if (counting) cancelNext(); else endCredits(); });
        root.addView(catcher, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        credCap = text(13, 0xB3F2F2F2, "sans-serif-light"); credCap.setText("Tap the video to keep watching");
        credCap.setVisibility(View.GONE);
        root.addView(credCap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        upCard = new LinearLayout(this); upCard.setOrientation(LinearLayout.HORIZONTAL); upCard.setGravity(Gravity.CENTER_VERTICAL);
        upCard.setBackground(glassR(22)); upCard.setPadding(dp(12), dp(12), dp(14), dp(12)); upCard.setElevation(dp(8)); upCard.setClickable(true);
        upCard.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); goNext(); });
        upThumb = new ImageView(this); upThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        upThumb.setBackground(round(0xFF1A1E26, 12, 0)); upThumb.setClipToOutline(true);
        upCard.addView(upThumb, new LinearLayout.LayoutParams(dp(120), dp(68)));
        LinearLayout upTx = new LinearLayout(this); upTx.setOrientation(LinearLayout.VERTICAL);
        upSmall = text(10, 0x80F2F2F2, "sans-serif-medium"); upSmall.setLetterSpacing(0.16f);
        upName = text(13.5f, Color.WHITE, "sans-serif"); upName.setSingleLine(true); upName.setEllipsize(TextUtils.TruncateAt.END);
        upTx.addView(upSmall);
        LinearLayout.LayoutParams unl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); unl.topMargin = dp(6);
        upTx.addView(upName, unl);
        LinearLayout.LayoutParams utl = new LinearLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT); utl.leftMargin = dp(12); utl.rightMargin = dp(10);
        upCard.addView(upTx, utl);
        upRing = new LumenUi.Ring(this, lc);
        upCard.addView(upRing, new LinearLayout.LayoutParams(dp(44), dp(44)));
        upCard.setVisibility(View.GONE);
        FrameLayout.LayoutParams ucl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        ucl.rightMargin = dp(26); ucl.bottomMargin = dp(26);
        root.addView(upCard, ucl);

        // locked: only a small lock shows; hold it to unlock
        lockUi = new LinearLayout(this); lockUi.setOrientation(LinearLayout.HORIZONTAL); lockUi.setGravity(Gravity.CENTER_VERTICAL);
        TextView lt = text(12, 0xBFF2F2F2, "sans-serif-light"); lt.setText("Locked · hold to unlock"); lt.setShadowLayer(6f, 0f, 1f, 0x99000000);
        lockUi.addView(lt);
        FrameLayout lockBtn = new FrameLayout(this);
        lockBtn.setBackground(glass(true));
        ImageView li = new ImageView(this); li.setImageDrawable(new LumenUi.Icon(LumenUi.LOCK, false, Color.WHITE, dp(19))); li.setScaleType(ImageView.ScaleType.CENTER);
        lockBtn.addView(li, new FrameLayout.LayoutParams(dp(46), dp(46)));
        lockRing = new LumenUi.Ring(this, Color.WHITE); lockRing.track = false;
        lockBtn.addView(lockRing, new FrameLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout.LayoutParams lbl = new LinearLayout.LayoutParams(dp(46), dp(46)); lbl.leftMargin = dp(12);
        lockUi.addView(lockBtn, lbl);
        lockBtn.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { startUnlockHold(); return true; }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { stopUnlockHold(); return true; }
            return true;
        });
        lockUi.setVisibility(View.GONE);
        FrameLayout.LayoutParams lul = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lul.rightMargin = dp(28); lul.topMargin = dp(18);
        root.addView(lockUi, lul);
    }

    // "Playing on Living Room" on one line, the TV's name brighter
    // =====================================================================================================
    // While casting the phone turns upright and becomes a remote: art, title, bar, play/pause with 10-second skips,
    // and Episodes, Settings, Return along the bottom.
    // =====================================================================================================
    private FrameLayout remote;
    private boolean remoteOn = false;
    private ImageView rArt;
    private TextView rTv, rTitle, rEp, rCur, rRem;
    private LumenUi.Seek rSeek;
    private LumenUi.Icon rPlayIcon;
    private ImageView rEpsBtn;
    private static final String REPLAY10 = "M3.5 12a8.5 8.5 0 1 0 2.6-6.1L3.5 8.5M3.5 3.5v5h5";
    private static final String FWD10 = "M20.5 12a8.5 8.5 0 1 1-2.6-6.1l2.6 2.6M20.5 3.5v5h-5";

    private View skipButton(boolean fwd) {
        FrameLayout f = new FrameLayout(this);
        ImageView i = new ImageView(this); i.setImageDrawable(new LumenUi.Icon(fwd ? FWD10 : REPLAY10, false, Color.WHITE, dp(40))); i.setScaleType(ImageView.ScaleType.CENTER);
        f.addView(i, new FrameLayout.LayoutParams(dp(60), dp(60)));
        TextView t = text(11, Color.WHITE, "sans-serif-medium"); t.setText("10"); t.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(dp(60), dp(60)); tl.topMargin = dp(3);
        f.addView(t, tl);
        f.setClickable(true); f.setBackground(pressBg()); f.setContentDescription(fwd ? "Forward 10 seconds" : "Back 10 seconds");
        f.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); remoteSkip(fwd ? 1 : -1); });
        return f;
    }
    private void remoteSkip(int dir) {
        Player pl = current != null ? current : exo; if (pl == null) return;
        if (casting && pl == exo) { if (castPlayer == null || castPlayer.getMediaItemCount() == 0) return; pl = castPlayer; }   // still sending to the TV
        long dur = playDur(pl), to = pl.getCurrentPosition() + dir * 10_000L;
        if (dur > 0) to = Math.min(to, dur - 1000);
        pl.seekTo(Math.max(0, to)); updateBar();
    }
    private View remoteTab(String icon, String label, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER);
        t.setClickable(true); t.setBackground(pressBg()); t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); click.onClick(v); });
        ImageView i = new ImageView(this); i.setImageDrawable(new LumenUi.Icon(icon, false, Color.WHITE, dp(22))); i.setScaleType(ImageView.ScaleType.CENTER);
        t.addView(i, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView l = text(11.5f, 0xB3F2F2F2, "sans-serif"); l.setText(label);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); ll.topMargin = dp(6);
        t.addView(l, ll);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));   // three equal spaces
        return t;
    }
    private void buildRemote() {
        remote = new FrameLayout(this); remote.setBackgroundColor(Color.BLACK); remote.setClickable(true); remote.setVisibility(View.GONE);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(22), dp(24), 0);
        // top: "Casting" and the cast button
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView cl = text(13, 0xA6F2F2F2, "sans-serif"); cl.setText("Casting");
        top.addView(cl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        try {
            FrameLayout cc = new FrameLayout(this); cc.setBackground(glass(true));
            MediaRouteButton cb = new MediaRouteButton(new ContextThemeWrapper(this, androidx.mediarouter.R.style.Theme_MediaRouter));
            CastButtonFactory.setUpMediaRouteButton(getApplicationContext(), cb);
            cc.addView(cb, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
            top.addView(cc, new LinearLayout.LayoutParams(dp(42), dp(42)));
        } catch (Throwable ignored) {}
        col.addView(top);
        // the art
        rArt = new ImageView(this); rArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rArt.setBackground(round(0xFF0A0A0C, 22, 0x24FFFFFF)); rArt.setClipToOutline(true);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)); al.topMargin = dp(18);
        col.addView(rArt, al);
        rTv = text(13.5f, Color.WHITE, "sans-serif"); rTv.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams rtl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rtl.topMargin = dp(14);
        // (not shown: you already know which TV it's on)
        // title and episode
        rTitle = text(30, Color.WHITE, "sans-serif-light"); rTitle.setMaxLines(2); rTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ttl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); ttl.topMargin = dp(26); ttl.leftMargin = ttl.rightMargin = dp(4);
        col.addView(rTitle, ttl);
        rEp = text(14, 0xBFF2F2F2, "sans-serif"); rEp.setMaxLines(2); rEp.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); el.topMargin = dp(8); el.leftMargin = el.rightMargin = dp(4);
        col.addView(rEp, el);
        // the bar and times
        rSeek = new LumenUi.Seek(this, lc);   // its listener is the dock bar's, set once that exists
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)); sl.topMargin = dp(24);
        col.addView(rSeek, sl);
        LinearLayout times = new LinearLayout(this); times.setOrientation(LinearLayout.HORIZONTAL); times.setPadding(dp(4), 0, dp(4), 0);
        rCur = text(12, 0xB3F2F2F2, "sans-serif-light"); rCur.setFontFeatureSettings("tnum");
        rRem = text(12, 0xB3F2F2F2, "sans-serif-light"); rRem.setFontFeatureSettings("tnum"); rRem.setGravity(Gravity.END);
        times.addView(rCur, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(rRem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(times);
        // play/pause with the 10-second skips
        LinearLayout ctl = new LinearLayout(this); ctl.setOrientation(LinearLayout.HORIZONTAL); ctl.setGravity(Gravity.CENTER);
        ctl.addView(skipButton(false));
        rPlayIcon = new LumenUi.Icon(LumenUi.PAUSE, true, Color.WHITE, dp(30));
        ImageView pb = new ImageView(this); pb.setImageDrawable(rPlayIcon); pb.setScaleType(ImageView.ScaleType.CENTER);
        pb.setBackground(glass(true)); pb.setClickable(true); pb.setContentDescription("Play or pause");
        pb.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); togglePlay(); });
        LinearLayout.LayoutParams pbl = new LinearLayout.LayoutParams(dp(88), dp(88)); pbl.leftMargin = pbl.rightMargin = dp(36);
        ctl.addView(pb, pbl);
        ctl.addView(skipButton(true));
        LinearLayout.LayoutParams cll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); cll.topMargin = dp(34);
        col.addView(ctl, cll);
        remote.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // the bottom bar: Episodes, Settings, Return in three equal spaces
        LinearLayout rd = new LinearLayout(this); rd.setOrientation(LinearLayout.HORIZONTAL);
        rd.setBackground(glassR(26)); rd.setClickable(true);
        View eps = remoteTab(LumenUi.EPISODES, "Episodes", v -> openPanel("eps"));
        rEpsBtn = null;
        rd.addView(eps);
        rd.addView(remoteTab(LumenUi.GEAR, "Settings", v -> openPanel("set")));
        rd.addView(remoteTab(LumenUi.EXIT, "Return", v -> close(false)));
        eps.setVisibility(allEps ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams rdl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72), Gravity.BOTTOM);
        rdl.leftMargin = rdl.rightMargin = dp(22); rdl.bottomMargin = dp(30);
        remote.addView(rd, rdl);
        root.addView(remote, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
    private void fillRemote() {
        if (remote == null) return;
        rTitle.setText(curS > 0 && !show.isEmpty() ? show : fullTitle);
        rEp.setText(curS > 0 ? "S" + curS + " \u00b7 E" + curE + (castSub.isEmpty() ? "" : " \u2014 " + castSub) : castSub);
        rEp.setVisibility(rEp.getText().length() > 0 ? View.VISIBLE : View.GONE);
        rArt.setImageDrawable(null);
        loadImage(tvArt.isEmpty() ? castArt : tvArt, rArt);
        rTv.setText(castTv.getText());
    }
    // upright remote while casting, back to landscape after; the panels become sheets from the bottom
    private void setRemote(boolean on) {
        if (remote == null || remoteOn == on) return;
        remoteOn = on;
        closePanel();
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        if (on) fillRemote();
        fade(remote, on);
        FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) setPanel.getLayoutParams();
        sp.width = on ? ViewGroup.LayoutParams.MATCH_PARENT : dp(340);
        sp.gravity = on ? Gravity.BOTTOM : Gravity.BOTTOM | Gravity.END;
        sp.leftMargin = on ? dp(12) : 0; sp.rightMargin = on ? dp(12) : dp(24); sp.bottomMargin = on ? dp(12) : dp(100);
        setPanel.setLayoutParams(sp);
        FrameLayout.LayoutParams ep = (FrameLayout.LayoutParams) epsPanel.getLayoutParams();
        ep.bottomMargin = on ? dp(12) : dp(102); ep.leftMargin = ep.rightMargin = on ? dp(12) : 0;
        epsPanel.setLayoutParams(ep);
        epsPanel.setBackground(on ? panelBg() : null);
        showUi(true);
    }

    private void setCastTv(String name) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("Playing on ");
        b.setSpan(new android.text.style.ForegroundColorSpan(0x99F2F2F2), 0, b.length(), 0);
        b.append(name == null || name.isEmpty() ? "your TV" : name);
        castTv.setText(b);
        if (rTv != null) rTv.setText(b);
    }

    private void setTitles() {
        if (curS > 0 && !show.isEmpty()) {
            nameView.setText(show);
            epView.setText("S" + curS + " · E" + curE + (castSub.isEmpty() ? "" : "  —  " + castSub));
        } else {
            nameView.setText(fullTitle);
            epView.setText(castSub);
        }
        epView.setVisibility(epView.getText().length() > 0 ? View.VISIBLE : View.GONE);
    }

    private static String clock(long ms) {
        long t = Math.max(0, ms) / 1000, h = t / 3600, m = (t / 60) % 60, s = t % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    // ---- showing and hiding the controls ----
    private final Runnable autoHide = () -> { if (panel == null && !dragging && !casting) showUi(false); };
    private void showUi(boolean on) {
        if (remoteOn) {
            fade(bar, false); fade(dock, false); fade(shade, false); fade(castView, false); fade(playBtn, false);
            ui.removeCallbacks(autoHide); uiShown = false;
            skipBtn.animate().translationY(-dp(116)).setDuration(250).start();
            updateBar();
            return;
        }
        if (locked || isPip() || creditsOn) on = false;
        uiShown = on;
        boolean castOn = casting && !locked && !isPip();
        fade(bar, (on && panel == null) || (castOn && panel == null));
        fade(dock, on || panel != null || castOn);
        fade(shade, on || castOn);
        fade(playBtn, (on || castOn) && panel == null && !dragging && !locked);
        ui.removeCallbacks(autoHide);
        Player pl = current != null ? current : exo;
        if (on && panel == null && !dragging && !casting && pl != null && pl.getPlayWhenReady()) ui.postDelayed(autoHide, 3500);
        boolean dockUp = on || panel != null || castOn;
        skipBtn.animate().translationY(dockUp ? -dp(80) : 0).setDuration(250).start();
        if (dockUp) updateBar();
    }

    private void togglePlay() {
        Player pl = current != null ? current : exo; if (pl == null) return;
        if (pl.getPlaybackState() == Player.STATE_ENDED) pl.seekTo(0);
        pl.setPlayWhenReady(!pl.getPlayWhenReady());
        updateBar();
        showUi(true);
    }

    private final Runnable progress = new Runnable() {
        @Override public void run() {
            if (dock != null && (dock.getVisibility() == View.VISIBLE || remoteOn)) updateBar();
            ui.postDelayed(this, 250);
        }
    };
    private void updateBar() {
        Player pl = current != null ? current : exo; if (pl == null) return;
        long dur = playDur(pl);
        long pos = dragging ? dragPos : pl.getCurrentPosition();
        if (casting && !dragging && pos <= 0 && castGood > 0) pos = castGood;
        List<long[]> marks = new ArrayList<>();
        if (pl == exo) for (long[] s : segs) marks.add(new long[]{ s[0], s[1] });
        seek.set(pos, pl.getBufferedPosition(), dur, marks);
        tCur.setText(dur > 0 ? clock(pos) + "  /  " + clock(dur) : clock(pos));
        tRem.setText(dur > 0 ? "−" + clock(dur - pos) : "");
        boolean playing = pl.getPlayWhenReady() && pl.getPlaybackState() != Player.STATE_ENDED;
        playIcon.set(playing ? LumenUi.PAUSE : LumenUi.PLAY, true);
        if (remoteOn) {
            rSeek.set(pos, pl.getBufferedPosition(), dur, marks);
            rCur.setText(clock(pos)); rRem.setText(dur > 0 ? "\u2212" + clock(dur - pos) : "");
            rPlayIcon.set(playing ? LumenUi.PAUSE : LumenUi.PLAY, true);
        }
    }
    private void updateDrag() {
        bigT.setText(clock(dragPos));
        long d = dragPos - dragFrom;
        bigD.setText((d >= 0 ? "+" : "−") + clock(Math.abs(d)));
        updateBar();
    }

    // ---- the panels the dock opens ----
    private void openPanel(String p) {
        if (p != null && p.equals(panel)) p = null;
        panel = p;
        setPanel.setVisibility(View.GONE); epsPanel.setVisibility(View.GONE);
        if ("set".equals(p)) { setView = "menu"; renderSet(); fade(setPanel, true); }
        if ("eps".equals(p)) {
            epSeason = curS; renderEps(); fade(epsPanel, true);
            if (!remoteOn) { epsPanel.setTranslationY(dp(22)); epsPanel.animate().translationY(0f).setDuration(280).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start(); }
        }
        epsBtn.setBackground("eps".equals(p) ? activeBg() : null);
        gearBtn.setBackground("set".equals(p) ? activeBg() : null);
        dim.setVisibility(p != null ? View.VISIBLE : View.GONE);
        if (p != null) fade(skipBtn, false);
        if (casting) { browseX = -1f; if ("eps".equals(p)) castBrowse(); else castMsg("browseEnd", null, null); }
        showUi(true);
    }
    private void closePanel() { if (panel != null) openPanel(null); }
    private Drawable activeBg() {
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        g.setColor(0x24FFFFFF); g.setStroke(Math.max(1, dp(1)), 0x40FFFFFF);
        return g;
    }

    // one row in Settings: icon, name, what it's set to, and an arrow
    private View setRow(String icon, String label, String value, boolean chevron, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), 0, dp(10), 0);
        r.setBackground(pressBg()); r.setClickable(true); r.setOnClickListener(click);
        ImageView i = new ImageView(this); i.setImageDrawable(new LumenUi.Icon(icon, false, 0xE6FFFFFF, dp(19))); i.setScaleType(ImageView.ScaleType.CENTER);
        r.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView t = text(14, Color.WHITE, "sans-serif"); t.setText(label);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.leftMargin = dp(12);
        r.addView(t, tl);
        TextView v = text(12, 0x80F2F2F2, "sans-serif-light"); v.setText(value); v.setGravity(Gravity.END);
        v.setSingleLine(true); v.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); vl.leftMargin = dp(12); vl.rightMargin = dp(6);
        r.addView(v, vl);
        if (chevron) {
            ImageView c = new ImageView(this); c.setImageDrawable(new LumenUi.Icon(LumenUi.CHEVRON, false, 0x80FFFFFF, dp(14))); c.setScaleType(ImageView.ScaleType.CENTER);
            r.addView(c, new LinearLayout.LayoutParams(dp(16), dp(16)));
        }
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return r;
    }
    private Drawable pressBg() {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{ android.R.attr.state_pressed }, round(0x14FFFFFF, 14, 0));
        s.addState(new int[]{}, round(0x00000000, 14, 0));
        return s;
    }
    private View setHeader(String title) {
        LinearLayout h = new LinearLayout(this); h.setOrientation(LinearLayout.HORIZONTAL); h.setGravity(Gravity.CENTER_VERTICAL);
        ImageView b = iconButton(LumenUi.BACK, false, 36, 17); b.setBackground(pressBg()); b.setContentDescription("Back");
        b.setOnClickListener(v -> { setView = "menu"; renderSet(); });
        h.addView(b);
        TextView t = text(14.5f, Color.WHITE, "sans-serif"); t.setText(title);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.leftMargin = dp(6);
        h.addView(t, tl);
        h.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        return h;
    }
    private TextView caption(String s) {
        TextView t = text(10.5f, 0x6BF2F2F2, "sans-serif-medium"); t.setText(s.toUpperCase(java.util.Locale.US)); t.setLetterSpacing(0.14f);
        t.setPadding(dp(12), dp(12), 0, dp(7));
        return t;
    }
    // a choice in a list: a small dot that lights up, the name, and a detail on the right
    private View option(String name, String info, boolean on, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), 0, dp(12), 0); r.setClickable(true); r.setOnClickListener(click);
        r.setBackground(on ? round(0x14FFFFFF, 12, 0) : pressBg());
        View dot = new View(this);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        if (on) g.setColor(lc); else { g.setColor(0); g.setStroke(Math.max(1, dp(1)), 0x59FFFFFF); }
        dot.setBackground(g);
        r.addView(dot, new LinearLayout.LayoutParams(dp(7), dp(7)));
        TextView t = text(13.5f, on ? Color.WHITE : 0xB8F2F2F2, on ? "sans-serif" : "sans-serif-light"); t.setText(name);
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); tl.leftMargin = dp(12);
        r.addView(t, tl);
        if (info != null && !info.isEmpty()) { TextView i = text(11, 0x66F2F2F2, "sans-serif-light"); i.setText(info); r.addView(i); }
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        return r;
    }
    // a row of side-by-side choices (subtitle size, speed, picture)
    private View segments(String[] labels, int on, Pick pick) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL);
        r.setBackground(round(0x0FFFFFFF, 999, 0x1AFFFFFF)); r.setPadding(dp(3), dp(3), dp(3), dp(3));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = text(12, i == on ? Color.WHITE : 0x99F2F2F2, i == on ? "sans-serif-medium" : "sans-serif-light");
            t.setText(labels[i]); t.setGravity(Gravity.CENTER); t.setClickable(true);
            if (i == on) t.setBackground(round(0x24FFFFFF, 999, 0)); else t.setBackground(null);
            t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); pick.at(k); });
            r.addView(t, new LinearLayout.LayoutParams(0, dp(32), 1f));
        }
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.leftMargin = dp(8); l.rightMargin = dp(8);
        r.setLayoutParams(l);
        return r;
    }
    private View toggle(String label, boolean on, Runnable flip) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), 0, dp(12), 0); r.setClickable(true); r.setBackground(pressBg());
        r.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); flip.run(); renderSet(); });
        TextView t = text(13.5f, 0xD9F2F2F2, "sans-serif-light"); t.setText(label);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout sw = new FrameLayout(this);
        sw.setBackground(round(on ? 0xD9FFFFFF : 0x1FFFFFFF, 999, on ? 0 : 0x33FFFFFF));
        View knob = new View(this);
        GradientDrawable k = new GradientDrawable(); k.setShape(GradientDrawable.OVAL); k.setColor(on ? 0xFF000000 : 0x99FFFFFF);
        knob.setBackground(k);
        FrameLayout.LayoutParams kl = new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START));
        kl.leftMargin = kl.rightMargin = dp(3);
        sw.addView(knob, kl);
        r.addView(sw, new LinearLayout.LayoutParams(dp(36), dp(20)));
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        return r;
    }

    private void renderSet() {
        if (setPanel == null) return;
        setPanel.removeAllViews();
        int maxList = Math.max(dp(120), root.getHeight() - dp(100) - dp(130));
        if ("audio".equals(setView)) {
            setPanel.addView(setHeader("Audio"));
            LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
            List<Tk> au = tracksOf(C.TRACK_TYPE_AUDIO);
            if (au.isEmpty()) list.addView(option("Not available yet", "", false, v -> {}));
            for (Tk t : au) list.addView(option(t.name, t.info, t.sel, v -> pickTrack(t)));
            LumenUi.MaxScroll sc = new LumenUi.MaxScroll(this, maxList); sc.addView(list);
            setPanel.addView(sc);
        } else if ("subs".equals(setView)) {
            setPanel.addView(setHeader("Subtitles"));
            LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
            List<Tk> tx = tracksOf(C.TRACK_TYPE_TEXT);
            boolean any = false; for (Tk t : tx) any |= t.sel;
            list.addView(option("Off", "", !any, v -> subsOff()));
            for (Tk t : tx) list.addView(option(t.name, t.info, t.sel, v -> pickTrack(t)));
            LumenUi.MaxScroll sc = new LumenUi.MaxScroll(this, Math.max(dp(80), maxList - dp(70))); sc.addView(list);
            setPanel.addView(sc);
            setPanel.addView(caption("Size"));
            String[] keys = { "s", "m", "l", "xl" };
            int on = java.util.Arrays.asList(keys).indexOf(subSize.isEmpty() ? "m" : subSize); if (on < 0) on = 1;
            setPanel.addView(segments(new String[]{ "S", "M", "L", "XL" }, on, k -> { subSize = keys[k]; styleSubtitles(subSize, subStyle); renderSet(); castMsg("subsize", "size", subSize); tvToast("Subtitle size: " + new String[]{ "S", "M", "L", "XL" }[k]); }));
            addGap(4);
            setPanel.addView(toggle("Show on the TV when casting", tvSubs, () -> { tvSubs = !tvSubs; prefs.edit().putBoolean("tvSubs", tvSubs).apply(); tvToast(tvSubs ? "Subtitles on the TV: on" : "Subtitles on the TV: off"); }));
        } else if ("play".equals(setView)) {
            setPanel.addView(setHeader("Playback"));
            setPanel.addView(caption("Speed"));
            final float[] rates = { 0.75f, 1f, 1.25f, 1.5f, 2f };
            int ri = 1; for (int i = 0; i < rates.length; i++) if (Math.abs(rates[i] - rate) < 0.01f) ri = i;
            setPanel.addView(segments(new String[]{ "0.75×", "1×", "1.25×", "1.5×", "2×" }, ri, k -> { rate = rates[k]; if (exo != null) exo.setPlaybackSpeed(rate); if (casting && castPlayer != null) try { castPlayer.setPlaybackSpeed(rate); } catch (Exception ignored) {} renderSet(); tvToast("Speed: " + new String[]{ "0.75×", "1×", "1.25×", "1.5×", "2×" }[k]); }));
            setPanel.addView(caption("Picture"));
            setPanel.addView(segments(new String[]{ "Fit", "Fill", "Zoom" }, picMode, k -> { picMode = k; applyPic(); renderSet(); }));
            addGap(6);
            setPanel.addView(toggle("Auto-play next episode", autoplay, () -> { autoplay = !autoplay; tvToast("Auto-play next episode: " + (autoplay ? "on" : "off")); }));
            setPanel.addView(toggle("Skip intros automatically", autoSkip, () -> { autoSkip = !autoSkip; tvToast("Skip intros automatically: " + (autoSkip ? "on" : "off")); }));
        } else {
            Tk a = null, t = null;
            for (Tk k : tracksOf(C.TRACK_TYPE_AUDIO)) if (k.sel) a = k;
            for (Tk k : tracksOf(C.TRACK_TYPE_TEXT)) if (k.sel) t = k;
            setPanel.addView(setRow(LumenUi.AUDIO, "Audio", a == null ? "" : a.name + (a.info.isEmpty() ? "" : " · " + a.info), true, v -> { setView = "audio"; renderSet(); }));
            setPanel.addView(setRow(LumenUi.SUBS, "Subtitles", t == null ? "Off" : t.name + (t.info.isEmpty() ? "" : " " + t.info), true, v -> { setView = "subs"; renderSet(); }));
            String sp = (rate == (int) rate ? String.valueOf((int) rate) : String.valueOf(rate)) + "× · " + new String[]{ "Fit", "Fill", "Zoom" }[picMode];
            setPanel.addView(setRow(LumenUi.CLOCK, "Playback", sp, true, v -> { setView = "play"; renderSet(); }));
            if (casting && !castTries.isEmpty())
                setPanel.addView(setRow(LumenUi.CAST, "Picture or sound wrong?", castTries.size() > 1 ? "Try another way (" + (castTry % castTries.size() + 1) + "/" + castTries.size() + ")" : "Send again", false, v -> { closePanel(); castManual(); }));
            if (!remoteOn) setPanel.addView(setRow(LumenUi.LOCK, "Lock screen", "", false, v -> lockNow()));
        }
    }
    private void addGap(int dpH) { View g = new View(this); setPanel.addView(g, new LinearLayout.LayoutParams(1, dp(dpH))); }

    private void applyPic() {
        view.setResizeMode(picMode == 0 ? androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT : androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        View cf = view.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if (cf != null) { float s = picMode == 2 ? 1.15f : 1f; cf.setScaleX(s); cf.setScaleY(s); }
    }

    // ---- audio and subtitle tracks ----
    private static final class Tk { Tracks.Group g; int i; String name = "", info = ""; boolean sel; int type; }
    private List<Tk> tracksOf(int type) {
        List<Tk> out = new ArrayList<>();
        if (exo == null) return out;
        int n = 0;
        for (Tracks.Group g : exo.getCurrentTracks().getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                Tk t = new Tk(); t.g = g; t.i = i; t.type = type; t.sel = g.isTrackSelected(i); n++;
                String lang = langName(f.language);
                t.name = !lang.isEmpty() ? lang : f.label != null && !f.label.isEmpty() ? f.label : (type == C.TRACK_TYPE_AUDIO ? "Audio " : "Subtitles ") + n;
                if (type == C.TRACK_TYPE_AUDIO) {
                    String codec = codecName(f.sampleMimeType), ch = f.channelCount == 8 ? "7.1" : f.channelCount == 6 ? "5.1" : f.channelCount == 2 ? "2.0" : f.channelCount == 1 ? "Mono" : f.channelCount > 0 ? f.channelCount + "ch" : "";
                    t.info = (codec + " " + ch).trim();
                    if (f.label != null && f.label.toLowerCase(java.util.Locale.US).contains("comment")) t.name = "Commentary";
                } else {
                    if ((f.selectionFlags & C.SELECTION_FLAG_FORCED) != 0) t.info = "Forced";
                    else if ((f.roleFlags & (C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND | C.ROLE_FLAG_TRANSCRIBES_DIALOG)) != 0) t.info = "SDH";
                    else if (f.label != null && !f.label.isEmpty() && !f.label.equalsIgnoreCase(t.name)) t.info = f.label.length() > 16 ? f.label.substring(0, 16) : f.label;
                }
                out.add(t);
            }
        }
        return out;
    }
    private static String langName(String code) {
        if (code == null || code.isEmpty() || code.equals("und")) return "";
        try { String n = java.util.Locale.forLanguageTag(code).getDisplayLanguage(); return n == null || n.isEmpty() || n.equals(code) ? code : n; }
        catch (Exception e) { return code; }
    }
    private static String codecName(String m) {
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
    private void pickTrack(Tk t) {
        if (exo == null) return;
        TrackSelectionParameters.Builder b = exo.getTrackSelectionParameters().buildUpon()
            .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(t.g.getMediaTrackGroup(), t.i));
        if (t.type == C.TRACK_TYPE_TEXT) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false);
        exo.setTrackSelectionParameters(b.build());
        if (t.type == C.TRACK_TYPE_AUDIO && casting) {
            Format f = t.g.getTrackFormat(t.i);
            castLang = f.language == null ? "" : f.language;
            try { castSend(new JSONObject().put("type", "audio").put("lang", castLang).put("lang3", lang3(castLang)).put("name", t.name)); } catch (Exception ignored) {}
            if (castWay.equals("file") || castWay.equals("live")) {
                show("Switching the TV to " + t.name + "\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                ui.postDelayed(() -> { castLangInfo(); castNotFirst = true; long p = castPlayer != null ? castPlayer.getCurrentPosition() : 0; if (p > 0) castGood = p;
                    bg.execute(() -> { final List<String[]> tries = castSources(); ui.post(() -> { if (!casting || castPlayer == null) return; castTries.clear(); castTries.addAll(tries); castTry = 0; sendCast(); }); }); }, 300);
            } else show("Audio on the TV: " + t.name, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        }
        else if (t.type == C.TRACK_TYPE_AUDIO) show(t.name + (t.info.isEmpty() ? "" : " \u00b7 " + t.info), -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        else { lastSub = null; tvToast("Subtitles: " + t.name + (t.info.isEmpty() ? "" : " " + t.info)); }
        ui.postDelayed(this::renderSet, 150);
    }
    private void subsOff() {
        if (exo == null) return;
        exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
        tvToast("Subtitles off");
        ui.postDelayed(this::renderSet, 150);
    }

    // ---- All episodes ----
    private void renderEps() {
        epsPanel.setClickable(remoteOn);
        if (remoteOn) { renderEpsList(); return; }
        epsPanel.removeAllViews();
        epsPanel.setPadding(0, 0, 0, 0);
        if (queue == null || queue.length() == 0) return;
        List<Integer> seasons = new ArrayList<>();
        for (int i = 0; i < queue.length(); i++) { int s = queue.optJSONObject(i) == null ? 0 : queue.optJSONObject(i).optInt("s", 0); if (!seasons.contains(s)) seasons.add(s); }
        if (!seasons.contains(epSeason) && !seasons.isEmpty()) epSeason = seasons.get(0);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(30), 0, dp(24), dp(12));
        TextView st = text(14.5f, Color.WHITE, "sans-serif"); st.setText("Season " + epSeason); st.setShadowLayer(6f, 0f, 1f, 0x99000000);
        head.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (seasons.size() > 1) {
            android.widget.HorizontalScrollView chipsScroll = new android.widget.HorizontalScrollView(this);
            chipsScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this); chips.setOrientation(LinearLayout.HORIZONTAL);
            for (int s : seasons) {
                TextView c = text(11.5f, s == epSeason ? Color.WHITE : 0x99F2F2F2, s == epSeason ? "sans-serif-medium" : "sans-serif-light");
                c.setText("Season " + s); c.setGravity(Gravity.CENTER); c.setPadding(dp(13), 0, dp(13), 0);
                c.setBackground(round(s == epSeason ? 0x24FFFFFF : 0x40000000, 999, s == epSeason ? 0x40FFFFFF : 0x26FFFFFF));
                c.setOnClickListener(v -> { if (s != epSeason) switchSeason(s, seasons.indexOf(s) > seasons.indexOf(epSeason)); });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)); cl.leftMargin = dp(6);
                chips.addView(c, cl);
            }
            chipsScroll.addView(chips);
            head.addView(chipsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        epsPanel.addView(head);
        final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false); hs.setPadding(dp(30), 0, dp(30), 0);
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        int nextIdx = hasNext() ? qIndex + 1 : -1, curCard = -1, n = 0;
        long dur = exo != null && exo.getDuration() != C.TIME_UNSET ? exo.getDuration() : 0, pos = exo != null ? exo.getCurrentPosition() : 0;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject e = queue.optJSONObject(i); if (e == null || e.optInt("s", 0) != epSeason) continue;
            final int idx = i; boolean cur = i == qIndex;
            if (cur) curCard = n; n++;
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setClickable(true); card.setTag(idx);
            card.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); if (idx == qIndex) closePanel(); else goTo(idx, false); });
            FrameLayout th = new FrameLayout(this);
            th.setBackground(round(0xFF1A1E26, 14, cur ? 0xBFFFFFFF : 0x1FFFFFFF)); th.setClipToOutline(true);
            ImageView im = new ImageView(this); im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.addView(im, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            loadImage(e.optString("still", ""), im);
            if (cur && dur > 0) {
                View track = new View(this); track.setBackground(round(0x40FFFFFF, 2, 0));
                FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM); tl.setMargins(dp(8), 0, dp(8), dp(7));
                th.addView(track, tl);
                View fill = new View(this); fill.setBackground(round(lc, 2, 0));
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams((int) ((dp(200) - dp(16)) * Math.min(1f, pos / (float) dur)), dp(2), Gravity.BOTTOM | Gravity.START); fl.setMargins(dp(8), 0, 0, dp(7));
                th.addView(fill, fl);
            } else {
                String badge = e.optBoolean("w", false) ? "✓" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
                if (!badge.isEmpty()) {
                    TextView b = text(10, 0xD9FFFFFF, "sans-serif-medium"); b.setText(badge); b.setPadding(dp(7), dp(2), dp(7), dp(3));
                    b.setBackground(round(0x73000000, 999, 0));
                    FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END); bl.setMargins(0, dp(7), dp(8), 0);
                    th.addView(b, bl);
                }
            }
            card.addView(th, new LinearLayout.LayoutParams(dp(200), dp(112)));
            String nm = e.optString("name", ""); if (nm.isEmpty()) nm = "Episode " + e.optInt("e");
            TextView t1 = text(12.5f, Color.WHITE, "sans-serif"); t1.setText(e.optInt("e") + " · " + nm);
            t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END); t1.setShadowLayer(6f, 0f, 1f, 0x99000000);
            LinearLayout.LayoutParams t1l = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT); t1l.topMargin = dp(8);
            card.addView(t1, t1l);
            String sub = cur ? (dur > 0 ? "Playing · " + Math.max(1, (dur - pos) / 60000) + "m left" : "Playing") : i == nextIdx ? "Up next" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
            TextView t2 = text(11, 0x80F2F2F2, "sans-serif-light"); t2.setText(sub); t2.setShadowLayer(6f, 0f, 1f, 0x99000000);
            LinearLayout.LayoutParams t2l = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT); t2l.topMargin = dp(3);
            card.addView(t2, t2l);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT); cl.rightMargin = dp(14);
            row.addView(card, cl);
        }
        hs.addView(row);
        epsPanel.addView(hs);
        if (casting) hs.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            browseX = x / (float) dp(214);
            if (!browsePending) { browsePending = true; ui.postDelayed(browseSend, 80); }
        });
        final int cc = curCard;
        if (cc > 0) hs.post(() -> hs.scrollTo(Math.max(0, cc * dp(214) - (hs.getWidth() - dp(200)) / 2), 0));
    }

    // the remote's Episodes sheet: a vertical list for the thumb; the TV's row follows the scrolling
    private void renderEpsList() {
        epsPanel.removeAllViews();
        epsPanel.setPadding(dp(18), dp(16), dp(18), dp(10));
        if (queue == null || queue.length() == 0) return;
        List<Integer> seasons = new ArrayList<>();
        for (int i = 0; i < queue.length(); i++) { JSONObject e = queue.optJSONObject(i); int s = e == null ? 0 : e.optInt("s", 0); if (!seasons.contains(s)) seasons.add(s); }
        if (!seasons.contains(epSeason) && !seasons.isEmpty()) epSeason = seasons.get(0);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = text(17, Color.WHITE, "sans-serif"); st.setText("Season " + epSeason);
        head.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (seasons.size() > 1) {
            android.widget.HorizontalScrollView chipsScroll = new android.widget.HorizontalScrollView(this); chipsScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this); chips.setOrientation(LinearLayout.HORIZONTAL);
            for (int s : seasons) {
                TextView c = text(12, s == epSeason ? Color.WHITE : 0x99F2F2F2, s == epSeason ? "sans-serif-medium" : "sans-serif-light");
                c.setText("Season " + s); c.setGravity(Gravity.CENTER); c.setPadding(dp(13), 0, dp(13), 0);
                c.setBackground(round(0x00000000, 999, s == epSeason ? 0x99FFFFFF : 0x33FFFFFF));
                c.setOnClickListener(v -> { epSeason = s; browseX = 0f; renderEps(); if (casting) castBrowse(); });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)); cl.leftMargin = dp(6);
                chips.addView(c, cl);
            }
            chipsScroll.addView(chips);
            head.addView(chipsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); hl.bottomMargin = dp(8);
        epsPanel.addView(head, hl);
        final LumenUi.MaxScroll sc = new LumenUi.MaxScroll(this, (int) (root.getHeight() * 0.62f));
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        int nextIdx = hasNext() ? qIndex + 1 : -1, curRow = -1, n = 0;
        long dur = exo != null && exo.getDuration() != C.TIME_UNSET ? exo.getDuration() : 0;
        Player pl = current != null ? current : exo; long pos = pl != null ? pl.getCurrentPosition() : 0;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject e = queue.optJSONObject(i); if (e == null || e.optInt("s", 0) != epSeason) continue;
            final int idx = i; boolean cur = i == qIndex;
            if (cur) curRow = n; n++;
            LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
            r.setClickable(true); r.setBackground(pressBg()); r.setPadding(0, dp(10), 0, dp(10));
            r.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); if (idx == qIndex) closePanel(); else goTo(idx, false); });
            FrameLayout th = new FrameLayout(this); th.setBackground(round(0xFF0A0A0C, 12, cur ? 0xCCFFFFFF : 0x1FFFFFFF)); th.setClipToOutline(true);
            ImageView im = new ImageView(this); im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.addView(im, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            loadImage(e.optString("still", ""), im);
            if (cur && dur > 0) {
                View fill = new View(this); fill.setBackground(round(lc, 2, 0));
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams((int) ((dp(120) - dp(16)) * Math.min(1f, pos / (float) dur)), dp(2), Gravity.BOTTOM | Gravity.START); fl.setMargins(dp(8), 0, 0, dp(6));
                th.addView(fill, fl);
            } else {
                String badge = e.optBoolean("w", false) ? "\u2713" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
                if (!badge.isEmpty()) {
                    TextView b = text(10, 0xD9FFFFFF, "sans-serif-medium"); b.setText(badge); b.setPadding(dp(7), dp(1), dp(7), dp(2)); b.setBackground(round(0x8C000000, 999, 0));
                    FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END); bl.setMargins(0, dp(5), dp(6), 0);
                    th.addView(b, bl);
                }
            }
            r.addView(th, new LinearLayout.LayoutParams(dp(120), dp(68)));
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
            String nm = e.optString("name", ""); if (nm.isEmpty()) nm = "Episode " + e.optInt("e");
            TextView t1 = text(14, Color.WHITE, "sans-serif"); t1.setText(e.optInt("e") + " \u00b7 " + nm); t1.setMaxLines(2); t1.setEllipsize(TextUtils.TruncateAt.END);
            String sub = cur ? (dur > 0 ? "Playing \u00b7 " + Math.max(1, (dur - pos) / 60000) + "m left" : "Playing") : i == nextIdx ? "Up next" : e.optBoolean("w", false) ? "Watched" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
            TextView t2 = text(12, 0x8CF2F2F2, "sans-serif-light"); t2.setText(sub);
            tx.addView(t1);
            LinearLayout.LayoutParams t2l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); t2l.topMargin = dp(4);
            tx.addView(t2, t2l);
            LinearLayout.LayoutParams txl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); txl.leftMargin = dp(14);
            r.addView(tx, txl);
            list.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));
        }
        sc.addView(list);
        epsPanel.addView(sc);
        final int cr = curRow;
        if (cr > 0) sc.post(() -> sc.scrollTo(0, Math.max(0, (cr - 1) * dp(88))));
        if (casting) sc.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            browseX = y / (float) dp(88);
            if (!browsePending) { browsePending = true; ui.postDelayed(browseSend, 80); }
        });
    }

    // small TMDB pictures for the episode cards and the Up next card, kept while the player is open
    // a season change slides the old row out and the new one in, instead of swapping in one jump
    private boolean seasonMoving;
    private void switchSeason(int s, boolean forward) {
        if (seasonMoving) return;
        View old = epsPanel.getChildCount() > 1 ? epsPanel.getChildAt(1) : null;
        final float d = dp(36) * (forward ? 1 : -1);
        Runnable in = () -> {
            epSeason = s; browseX = 0f; renderEps(); if (casting) castBrowse();
            View row = epsPanel.getChildCount() > 1 ? epsPanel.getChildAt(1) : null;
            if (row != null) {
                row.setAlpha(0f); row.setTranslationX(d);
                row.animate().alpha(1f).translationX(0f).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
            }
            seasonMoving = false;
        };
        if (old == null) { in.run(); return; }
        seasonMoving = true;
        old.animate().alpha(0f).translationX(-d * 0.6f).setDuration(140).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(in).start();
    }
    private void prefetchStills() {
        if (queue == null) return;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject e = queue.optJSONObject(i); if (e == null) continue;
            final String u = e.optString("still", "");
            if (u.isEmpty() || imgCache.containsKey(u)) continue;
            img.execute(() -> {
                android.graphics.Bitmap bm = null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(8000); c.setReadTimeout(8000);
                    try (java.io.InputStream st = c.getInputStream()) { bm = android.graphics.BitmapFactory.decodeStream(st); }
                } catch (Exception ignored) {}
                final android.graphics.Bitmap got = bm;
                if (got != null) ui.post(() -> { if (!imgCache.containsKey(u)) imgCache.put(u, got); });
            });
        }
    }

    private void loadImage(String url, ImageView into) {
        if (url == null || url.isEmpty()) return;
        android.graphics.Bitmap have = imgCache.get(url);
        if (have != null) { into.setImageBitmap(have); return; }
        into.setTag(url);
        img.execute(() -> {
            android.graphics.Bitmap bm = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                try (java.io.InputStream s = c.getInputStream()) { bm = android.graphics.BitmapFactory.decodeStream(s); }
            } catch (Exception ignored) {}
            final android.graphics.Bitmap got = bm;
            ui.post(() -> {
                if (got == null) return;
                imgCache.put(url, got);
                if (url.equals(into.getTag())) { into.setAlpha(0f); into.setImageBitmap(got); into.animate().alpha(1f).setDuration(200).start(); }
            });
        });
    }

    // ---- the credits: the video steps back and Up next counts down ----
    private void startCredits() {
        if (creditsOn || isPip() || locked) return;
        JSONObject n = queue.optJSONObject(qIndex + 1); if (n == null) return;
        creditsOn = true;
        closePanel(); showUi(false); fade(skipBtn, false);
        float s = 0.56f, m = dp(26);
        if (!casting) {
            view.setPivotX(0); view.setPivotY(0);
            view.animate().scaleX(s).scaleY(s).translationX(m).translationY(m).setDuration(450).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        }
        FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) credCap.getLayoutParams();
        cl.leftMargin = (int) m; cl.topMargin = (int) (m + root.getHeight() * s + dp(14));
        credCap.setLayoutParams(cl);
        int ns = n.optInt("s"), ne = n.optInt("e");
        upSmall.setText(("Up next · " + (ns != curS ? "S" + ns + " " : "") + "E" + ne).toUpperCase(java.util.Locale.US));
        String nm = n.optString("name", ""); upName.setText(nm.isEmpty() ? "Episode " + ne : nm);
        upThumb.setImageDrawable(null); loadImage(n.optString("still", ""), upThumb);
        catcher.setVisibility(View.VISIBLE);
        if (casting) {
            try {
                JSONObject nx = new JSONObject().put("s", ns).put("e", ne).put("name", nm).put("still", n.optString("still", "")).put("rt", n.optInt("rt", 0));
                JSONObject cm = new JSONObject().put("type", "credits").put("next", nx).put("count", counting ? countdown : 0);
                castSend(cm);
            } catch (Exception ignored) {}
        }
        credCap.setText(counting ? "Tap the video to keep watching" : "Tap the video to keep watching · tap the card to play");
        fade(credCap, true); fade(upCard, true);
    }
    private void endCredits() {
        if (!creditsOn) return;
        creditsOn = false;
        if (casting) castMsg("creditsEnd", null, null);
        view.animate().scaleX(1f).scaleY(1f).translationX(0).translationY(0).setDuration(350).start();
        catcher.setVisibility(View.GONE);
        fade(credCap, false); fade(upCard, false);
    }

    // ---- lock ----
    private void lockNow() {
        closePanel();
        locked = true;
        showUi(false); fade(skipBtn, false);
        flashLock();
    }
    private android.animation.ValueAnimator lockAnim;
    private final Runnable hideLock = () -> { if (lockAnim == null) fade(lockUi, false); };
    private void flashLock() {
        fade(lockUi, true);
        ui.removeCallbacks(hideLock); ui.postDelayed(hideLock, 2200);
    }
    private void startUnlockHold() {
        stopUnlockHold();
        ui.removeCallbacks(hideLock);
        lockAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        lockAnim.setDuration(800);
        lockAnim.addUpdateListener(a -> lockRing.set((float) a.getAnimatedValue(), ""));
        lockAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (cancelled) return;
                lockAnim = null; lockRing.set(0f, "");
                lockUi.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                locked = false; fade(lockUi, false); showUi(true);
            }
        });
        lockAnim.start();
    }
    private void stopUnlockHold() {
        if (lockAnim != null) { lockAnim.cancel(); lockAnim = null; }
        lockRing.set(0f, "");
        if (locked) { ui.removeCallbacks(hideLock); ui.postDelayed(hideLock, 2200); }
    }

    // ---- Touch gestures ----
    // Double-tap right/left: skip 10 s forward/back. Swipe up/down on the right: volume; on the left: brightness
    // (this screen only). Edges are left alone so Android's own back and notification swipes still work.
    private void setUpGestures() {
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) { swipeMode = 0; return true; }

            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                if (locked) { flashLock(); return true; }
                if (creditsOn) { if (counting) cancelNext(); else endCredits(); return true; }
                if (panel != null) { closePanel(); return true; }
                showUi(!uiShown);
                return true;
            }

            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                if (exo == null || locked || creditsOn) return true;
                if (panel != null) { closePanel(); return true; }
                runDir = 0;   // a fresh double-tap always starts a new run
                skipTap(e.getX() > view.getWidth() / 2f);
                return true;
            }

            // press and hold anywhere on the video: what the player knows about skips and the next episode
            @Override public void onLongPress(@NonNull MotionEvent e) { if (swipeMode == 0 && !locked) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); statusReadout(); } }

            @Override public boolean onScroll(MotionEvent start, @NonNull MotionEvent now, float dx, float dy) {
                if (start == null || locked || creditsOn) return false;
                float w = view.getWidth(), h = view.getHeight();
                if (swipeMode == 0) {
                    float mx = Math.abs(now.getX() - start.getX()), my = Math.abs(now.getY() - start.getY());
                    if (mx < dp(12) && my < dp(12)) return true;   // not moved enough to tell yet
                    boolean edge = start.getY() < h * 0.12f || start.getY() > h * 0.88f || start.getX() < w * 0.06f || start.getX() > w * 0.94f;
                    if (edge || my < mx * 1.5f) { swipeMode = -1; return false; }
                    swipeMode = start.getX() > w / 2f ? 1 : 2;
                    swipeStartLevel = swipeMode == 1 ? volumeLevel() : brightnessLevel();
                }
                if (swipeMode < 0) return false;
                float level = Math.max(0f, Math.min(1f, swipeStartLevel + (start.getY() - now.getY()) / (h * 0.7f)));
                if (swipeMode == 1) {
                    int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * max), 0);
                    show("Volume", level, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                } else {
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = Math.max(0.02f, level);
                    getWindow().setAttributes(lp);
                    show("Brightness", level, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                }
                return true;
            }
        });
        view.setOnTouchListener((v, e) -> {
            if (isPip()) return false;
            int a = e.getActionMasked();
            // right after a double-tap skip, each quick extra tap adds another 10 s
            if (a == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); runTap = runDir != 0 && SystemClock.uptimeMillis() - lastSkipAt < 700; }
            if (runTap) {
                if (a == MotionEvent.ACTION_UP && Math.abs(e.getX() - downX) < dp(24) && Math.abs(e.getY() - downY) < dp(24)) skipTap(e.getX() > view.getWidth() / 2f);
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) runTap = false;
                return true;
            }
            gd.onTouchEvent(e);
            return true;   // the player's own tap-to-show-controls is handled above
        });
    }

    private long skipTo = 0;
    // the video's length; while casting the TV may not have reported it yet, but the phone knows it (same file)
    private long playDur(Player pl) {
        long d = pl == null ? C.TIME_UNSET : pl.getDuration();
        if ((d == C.TIME_UNSET || d <= 0) && casting && exo != null) d = exo.getDuration();
        return d == C.TIME_UNSET ? 0 : Math.max(0, d);
    }

    private void skipTap(boolean fwd) {
        if (exo == null) return;
        int dir = fwd ? 1 : -1;
        long now = SystemClock.uptimeMillis();
        if (dir != runDir || now - lastSkipAt > 700) { runDir = dir; runTotal = 0; }
        runTotal += 10; lastSkipAt = now;
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        Player pl = current != null ? current : exo;
        // taps in a run add up from where the last one landed (the TV reports its new spot a moment late)
        long base = runTotal > 10 ? skipTo : pl.getCurrentPosition();
        long dur = playDur(pl), to = base + dir * 10_000L;
        if (dur > 0) to = Math.min(to, dur - 1000);
        skipTo = Math.max(0, to);
        pl.seekTo(skipTo);
        show(fwd ? "+" + runTotal + "s  \u00bb" : "\u00ab  \u2212" + runTotal + "s", -1, fwd ? Gravity.CENTER_VERTICAL | Gravity.END : Gravity.CENTER_VERTICAL | Gravity.START);
    }

    private float volumeLevel() {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max > 0 ? audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max : 0.5f;
    }

    private float brightnessLevel() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try { return android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f; }
        catch (Exception e) { return 0.5f; }
    }

    private final Runnable hideHud = () -> hud.animate().alpha(0f).setDuration(220).withEndAction(() -> hud.setVisibility(View.GONE)).start();

    // level < 0: just the text (skips); otherwise text + thin bar + percent
    // while casting, the phone's volume buttons turn the TV up and down (with a level on screen), not the phone
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (casting && castCtx != null && (k == android.view.KeyEvent.KEYCODE_VOLUME_UP || k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                try {
                    com.google.android.gms.cast.framework.CastSession cs = castCtx.getSessionManager().getCurrentCastSession();
                    double v = cs.getVolume() + (k == android.view.KeyEvent.KEYCODE_VOLUME_UP ? 0.05 : -0.05);
                    v = Math.max(0, Math.min(1, Math.round(v * 20) / 20.0));
                    show("TV volume", (float) v, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                    if (cs.isMute() && k == android.view.KeyEvent.KEYCODE_VOLUME_UP) cs.setMute(false);
                    cs.setVolume(v);
                } catch (Exception ex) {
                    // some TVs (VIZIO's built-in Chromecast among them) only take volume from their own remote
                    show("Use your TV remote for volume", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void show(String text, float level, int gravity) {
        hudLabel.setText(text);
        boolean bar = level >= 0;
        hudBar.setVisibility(bar ? View.VISIBLE : View.GONE);
        hudPct.setVisibility(bar ? View.VISIBLE : View.GONE);
        if (bar) {
            FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) hudFill.getLayoutParams();
            f.width = Math.round(dp(110) * level);
            hudFill.setLayoutParams(f);
            hudPct.setText(Math.round(level * 100) + "%");
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) hud.getLayoutParams();
        lp.gravity = gravity;
        lp.topMargin = (gravity & Gravity.TOP) == Gravity.TOP ? dp(26) : 0;
        lp.leftMargin = lp.rightMargin = (gravity & Gravity.TOP) == Gravity.TOP ? 0 : dp(70);
        hud.setLayoutParams(lp);
        hud.removeCallbacks(hideHud);
        hud.animate().cancel();
        if (hud.getVisibility() != View.VISIBLE) { hud.setVisibility(View.VISIBLE); hud.setAlpha(0f); }
        hud.animate().alpha(1f).setDuration(120).start();
        hud.postDelayed(hideHud, text.indexOf('\n') >= 0 ? 6000 : 800);   // the status readout stays up long enough to read
    }

    private static String str(String s) { return s == null ? "" : s; }

    // Settings → Player → subtitle size and style
    private void styleSubtitles(String size, String style) {
        SubtitleView sv = view.getSubtitleView();
        if (sv == null) return;
        float f = "s".equals(size) ? 0.85f : "l".equals(size) ? 1.3f : "xl".equals(size) ? 1.6f : 1.05f;
        sv.setApplyEmbeddedStyles(false);
        sv.setApplyEmbeddedFontSizes(false);
        sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * f);
        int fg = "yellow".equals(style) ? 0xFFFFE14D : Color.WHITE;
        int bg = "box".equals(style) ? 0xB3000000 : Color.TRANSPARENT;
        int edge = "outline".equals(style) ? CaptionStyleCompat.EDGE_TYPE_OUTLINE : "box".equals(style) ? CaptionStyleCompat.EDGE_TYPE_NONE : CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW;
        sv.setStyle(new CaptionStyleCompat(fg, bg, Color.TRANSPARENT, edge, Color.BLACK, null));
    }

    // Write where you are to the phone every few seconds, so the app still gets your resume point
    // if the player never closes normally (app swiped away, phone restarts, Android closes it in the background).
    private long lastSaveAt = 0;
    private void saveSpot() {
        lastSaveAt = SystemClock.uptimeMillis();
        if (exo == null || curKey.isEmpty() || loadingNext) return;
        try {
            Player pl = current != null ? current : exo;
            long pos = casting ? castGood : pl.getCurrentPosition(), dur = casting ? exo.getDuration() : pl.getDuration();
            if (dur == C.TIME_UNSET || dur <= 0) return;
            JSONObject o = new JSONObject();
            o.put("lastKey", curKey); o.put("positionMs", pos); o.put("durationMs", dur);
            o.put("finished", curFinished); o.put("played", played.toString()); o.put("at", System.currentTimeMillis());
            prefs.edit().putString("spot", o.toString()).commit();
        } catch (Exception ignored) {}
    }

    // ---- Lumen look for the built-in controls: lighter shade, glass circles with a lit outline, a thin bar in the light colour ----
    private static int withAlpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }
    // filled, raised buttons: a solid dark base with the light colour shading it from the top, no outline
    // liquid glass, like RC's round back button, tinted with the light colour:
    // a see-through dark body, an accent tint and a white sheen running corner to corner,
    // a soft highlight across the top and a thin bright rim
    private GradientDrawable glassShape(boolean circle) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(circle ? GradientDrawable.OVAL : GradientDrawable.RECTANGLE);
        if (!circle) g.setCornerRadius(dp(22));
        return g;
    }
    private android.graphics.drawable.Drawable glass(boolean circle) {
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

    @Override public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private TextView pillButton() {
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

    private void fade(View v, boolean in) {
        if (in == (v.getVisibility() == View.VISIBLE)) return;
        v.animate().cancel();
        if (in) { v.setVisibility(View.VISIBLE); v.animate().alpha(1f).setDuration(180).start(); }
        else v.animate().alpha(0f).setDuration(180).withEndAction(() -> v.setVisibility(View.GONE)).start();
    }

    // the Up next ring fills over the 10-second countdown
    private void startFill() {
        stopFill();
        fillAnim = android.animation.ValueAnimator.ofInt(0, 10000);
        fillAnim.setDuration(10_000);
        fillAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        fillAnim.addUpdateListener(a -> upRing.set((int) a.getAnimatedValue() / 10000f, String.valueOf(Math.max(1, countdown))));
        fillAnim.start();
    }
    private void stopFill() { if (fillAnim != null) { fillAnim.cancel(); fillAnim = null; } }

    // ---- Every half second: show "Skip intro" during an intro, start the next-episode countdown near the end ----
    private final Runnable tick = new Runnable() {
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

    private void check() {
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

    private boolean hasNext() { return queue != null && qIndex + 1 < queue.length() && !rdToken.isEmpty(); }

    private void showNext() {
        nextShown = true;
        if (autoplay && !nextCancelled) { counting = true; countdown = 10; ui.postDelayed(countTick, 1000); }
        startCredits();
        if (!creditsOn) { counting = false; ui.removeCallbacks(countTick); return; }
        if (counting) startFill(); else upRing.set(1f, "\u25B6");
    }

    private final Runnable countTick = new Runnable() {
        @Override public void run() {
            if (!counting) return;
            countdown--;
            if (countdown <= 0) { goNext(); return; }
            ui.postDelayed(this, 1000);
        }
    };

    private void cancelNext() {
        counting = false; nextCancelled = true; stopFill();
        ui.removeCallbacks(countTick);
        endCredits();
    }

    private void prefetchNext() {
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

    private void goNext() { if (hasNext()) goTo(qIndex + 1, true); }

    // play another episode: the next one at the credits (finished), or one picked in All episodes (keeps its spot)
    private void goTo(final int want, boolean finishedCur) {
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

    private void startEpisode(int index, JSONObject n, String url) {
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
    private String unrestrict(String link) throws Exception {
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

    private static String read(HttpURLConnection c) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            String line; while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    // TheIntroDB: community timestamps for intros, recaps and credits (episodes only)
    private void statusReadout() {
        int left = queue == null ? 0 : Math.max(0, queue.length() - qIndex - 1);
        show("Intro data: " + segInfo + "\nCredits: " + (creditsMs > 0 ? (creditsMs / 60000) + "m" : "not known (next shows a few minutes from the end)")
            + "\nUp next: " + (left > 0 ? left + " episode" + (left == 1 ? "" : "s") : "none") + (rdToken.isEmpty() ? " (no Real-Debrid key)" : "")
            + "\nShow " + tmdbId + " · S" + curS + " E" + curE + " · auto-skip " + (autoSkip ? "on" : "off"), -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    }
    private int segTries = 0;
    private void fetchSegments() {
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
    // TheIntroDB can answer with several release versions instead of one set of times: take the one closest to this video's length
    private static JSONObject pickVersion(JSONObject j, long dur) {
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
    private static long msOf(JSONObject o, String k) {
        if (o.has(k + "_ms") && !o.isNull(k + "_ms")) return o.optLong(k + "_ms", -1);
        if (o.has(k) && !o.isNull(k)) return Math.round(o.optDouble(k, -1) * 1000);
        return -1;
    }


    // ---- Remember track choices ----
    private void rememberTracks(Tracks tracks) {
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
    private boolean isPip() { return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode(); }

    private void updatePip() {
        if (Build.VERSION.SDK_INT < 26) return;
        try { setPictureInPictureParams(pipParams()); } catch (Exception ignored) {}
    }

    private PictureInPictureParams pipParams() {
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

    private static String mimeFor(String url) {
        String u = url == null ? "" : url.toLowerCase().split("\\?")[0];
        if (u.endsWith(".mkv")) return MimeTypes.VIDEO_MATROSKA;
        if (u.endsWith(".webm")) return MimeTypes.VIDEO_WEBM;
        if (u.endsWith(".m3u8")) return MimeTypes.APPLICATION_M3U8;
        if (u.endsWith(".avi")) return MimeTypes.VIDEO_AVI;
        if (u.endsWith(".ts")) return MimeTypes.VIDEO_MP2T;
        return MimeTypes.VIDEO_MP4;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // ---- Playback errors: reconnect on its own, and if that doesn't work, say what went wrong instead of closing ----
    private int retries = 0;
    private long lastErrAt = 0, resumeAt = 0;
    private LinearLayout errPanel;
    private TextView errText;

    private void handleError(PlaybackException e) {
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

    private static String friendly(int code) {
        if (code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) return "Real-Debrid refused the file. The link may have expired. Close and press Play again.";
        if (code >= 2000 && code < 3000) return "Lost the connection to Real-Debrid and couldn't get it back.";
        if (code >= 3000 && code < 4000) return "This file looks damaged or uses a format the player can't read. Try another version, or VLC.";
        if (code >= 4000 && code < 5000) return "The phone couldn't decode this video or audio. Try another version, or VLC.";
        return "Playback stopped.";
    }

    private String fmt(long ms) { long t = ms / 1000; return String.format(java.util.Locale.US, "%d:%02d:%02d", t / 3600, (t / 60) % 60, t % 60); }

    // also goes into the "closed unexpectedly" report the app shows on its next start
    private void logError(String text) {
        try {
            SharedPreferences d = getSharedPreferences("diag", MODE_PRIVATE);
            String when = new java.text.SimpleDateFormat("MMM d h:mm:ss a", java.util.Locale.US).format(new java.util.Date());
            String line = when + "  Player: " + text + (nameView != null ? " [" + nameView.getText() + "]" : "") + "\n";
            String prev = d.getString("pending", "");
            if (prev.length() > 4000) prev = prev.substring(prev.length() - 4000);
            d.edit().putString("pending", prev + line).apply();
        } catch (Throwable ignored) {}
    }

    private void showErrorPanel(String text) {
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

    // Hand the position back to the page, then leave
    // ---- Subtitles on the TV: a TV can't read the subtitles inside the file, so while casting (with subtitles on and
    // Settings > Subtitles > Show on the TV on) the phone plays the same file quietly, sound off and picture off,
    // kept in step with the TV, and sends each line to the TV as it comes up ----
    private boolean textOn() { for (Tk t : tracksOf(C.TRACK_TYPE_TEXT)) if (t.sel) return true; return false; }
    private void shadowSync() {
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
    private void endShadow(boolean pause) {
        shadow = false;
        if (exo == null) return;
        exo.setVolume(casting ? 0f : 1f);
        exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build());
        if (pause) exo.pause();
        if (casting) castMsg("sub", "text", "");
        lastSub = null;
    }
    private void sendSub(androidx.media3.common.text.CueGroup cg) {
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
    private void tvToast(String t) { if (casting) castMsg("toast", "text", t); }

    // ---- Lumen's TV screen (lumen/receiver/): the phone tells it what's playing over a private channel ----
    static final String CAST_NS = "urn:x-cast:io.github.jwillhub.lumen";
    private String tvPill = "", castWay = "";
    private int noAudioTries = 0;
    private void castSend(JSONObject m) {
        try {
            com.google.android.gms.cast.framework.CastSession cs = castCtx == null ? null : castCtx.getSessionManager().getCurrentCastSession();
            if (cs != null && cs.isConnected()) cs.sendMessage(CAST_NS, m.toString());
        } catch (Exception ignored) {}
    }
    private void castMsg(String type, String k, String v) {
        try { JSONObject m = new JSONObject().put("type", type); if (k != null) m.put(k, v); castSend(m); } catch (Exception ignored) {}
    }
    private int browseFocus = -1, castEpFrom = 0;
    private boolean browsePending = false;
    private float browseX = -1f;
    private final Runnable browseSend = () -> { browsePending = false; castBrowse(); };
    private void castBrowse() {
        try {
            JSONObject m = new JSONObject().put("type", "browse").put("season", epSeason > 0 ? epSeason : curS);
            if (browseX >= 0) m.put("x", Math.round(browseX * 100) / 100.0);
            castSend(m);
        } catch (Exception ignored) {}
    }
    // show, episode, description, quality, intro/recap times and the season's episodes
    private void castInfo() {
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
    private String castQuality() {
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

    // ---- Casting: the TV plays the file from Real-Debrid; the phone becomes the remote ----
    // Letting go of a CastPlayer ends the Cast session, which stops the TV. So when you leave the player while the TV
    // is playing, the old one is parked here instead, and only let go once the session is over.
    private static final List<CastPlayer> parked = new ArrayList<>();
    private final Player.Listener castErr = new Player.Listener() {
        @Override public void onPlayerError(@NonNull PlaybackException e) { castFailed(); }
    };
    private boolean tvConnected() {
        try { com.google.android.gms.cast.framework.CastSession s = castCtx.getSessionManager().getCurrentCastSession(); return s != null && s.isConnected(); }
        catch (Exception e) { return false; }
    }

    private void setUpCast() {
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

    // HLS goes to the TV in two flavours: "application/x-mpegURL" = told the pieces are MPEG-TS (needed for sound on some),
    // "application/vnd.apple.mpegurl" = let the TV work it out. Either way it's a normal (not live) stream.
    static final String HLS_TS = "application/x-mpegURL", HLS_AUTO = "application/vnd.apple.mpegurl";
    private static class HlsCastConverter implements androidx.media3.cast.MediaItemConverter {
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
    private final List<String[]> castTries = new ArrayList<>();
    private int castTry = 0;
    private long castFrom = 0, castGood = 0, castSince = 0, castWall = 0, castLastPos = -1;
    private int castRunaway = 0;

    private void startCast() {
        if (castPlayer == null || casting || exo == null) return;
        casting = true;
        castFrom = current != null && current != exo ? castGood : exo.getCurrentPosition();
        castGood = castFrom;
        exo.pause();
        exo.setVolume(0f);
        closePanel(); endCredits();
        try { setCastTv(castCtx.getSessionManager().getCurrentCastSession().getCastDevice().getFriendlyName()); } catch (Exception ignored) { setCastTv("Your TV"); }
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
    private boolean attachCast() {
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

    // the file's video and audio formats decide which way goes first; the phone usually knows them already
    // (it's been playing the file), otherwise wait up to ~3 s for them
    private String castVideo = "", castAudio = "";
    // the TV plays a file's first sound track unless it gets the converted version, where the language can be picked;
    // so when you've chosen another language than the first, the converted version goes first
    private String castLang = "";
    private boolean castNotFirst = false;
    private void castLangInfo() {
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
    private static String lang3(String code) {
        try { return code == null || code.isEmpty() ? "" : java.util.Locale.forLanguageTag(code).getISO3Language(); } catch (Exception e) { return ""; }
    }

    private void waitForFormats(int n) {
        if (!casting) return;
        castVideo = ""; castAudio = "";
        try {
            for (androidx.media3.common.Tracks.Group g : exo.getCurrentTracks().getGroups()) {
                for (int i = 0; i < g.length; i++) {
                    if (!g.isTrackSelected(i)) continue;
                    String m = g.getTrackFormat(i).sampleMimeType; if (m == null) continue;
                    if (g.getType() == C.TRACK_TYPE_VIDEO && castVideo.isEmpty()) castVideo = m;
                    if (g.getType() == C.TRACK_TYPE_AUDIO && castAudio.isEmpty()) castAudio = m;
                }
            }
        } catch (Exception ignored) {}
        castLangInfo();
        if (castVideo.isEmpty() && n < 6) { ui.postDelayed(() -> waitForFormats(n + 1), 500); return; }
        bg.execute(() -> {
            final List<String[]> tries = castSources();
            ui.post(() -> { if (!casting || castPlayer == null) return; castTries.clear(); castTries.addAll(tries); castTry = 0; sendCast(); });
        });
    }

    private void sendCast() {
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

    // tapped "Try another way": the next way, going round to the first after the last.
    // If that way then plays for a minute, it's remembered and tried first next time.
    private long castManualAt = 0;
    private void castManual() {
        if (!casting || castPlayer == null || castTries.isEmpty()) return;
        long p = castPlayer.getCurrentPosition();
        if (p > 0 && castRunaway == 0) castGood = Math.max(castGood, p);
        castTry = (castTry + 1) % castTries.size();
        show("Trying another way\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sendCast();
        castManualAt = SystemClock.uptimeMillis();
    }

    // the TV isn't playing it (an error, stuck loading, or the clock racing ahead = it's skipping pieces it can't play): next way
    private void castNext(String why) {
        if (!casting) return;
        castTry++;
        if (castTry < castTries.size()) show("Trying another way\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sendCast();
    }

    // every half second while casting: is the TV really playing?
    private void castWatch() {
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
    private List<String[]> castSources() {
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
        // what Chromecasts play reliably: H.264 video with AAC (or MP3) sound
        boolean known = !castVideo.isEmpty();
        boolean vOk = MimeTypes.VIDEO_H264.equals(castVideo);
        boolean aOk = castAudio.isEmpty() || MimeTypes.AUDIO_AAC.equals(castAudio) || MimeTypes.AUDIO_MPEG.equals(castAudio);
        String[] order;
        if (!known) order = null;
        else if (vOk && aOk) order = mp4 ? new String[]{ "file", "hls-ts", "hls", "live" } : new String[]{ "hls-ts", "hls", "live", "file" };
        else order = new String[]{ "live", "hls-ts", "hls", "file" };   // HEVC picture or Dolby/DTS sound: Real-Debrid's full conversion first
        if (castNotFirst) order = new String[]{ "hls-ts", "hls", "live", "file" };   // another language than the first: the version where it can be picked
        if (order != null) {
            List<String[]> sorted = new ArrayList<>();
            for (String k : order) for (String[] t : out) if (t[3].equals(k) && !sorted.contains(t)) sorted.add(t);
            for (String[] t : out) if (!sorted.contains(t)) sorted.add(t);
            out = sorted;
        } else {
            String pref = prefs.getString("castWay", "");
            for (int i = 0; i < out.size(); i++) if (out.get(i)[3].equals(pref)) { out.add(0, out.remove(i)); break; }
        }
        return out;
    }

    // Real-Debrid's converted versions of the current file: { HLS link or null, live-MP4 link or null }, or null
    private String[] rdConverted() {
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

    private static String pick(Object o) {
        if (o instanceof String) return (String) o;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            if (j.optString("full", "").startsWith("http")) return j.optString("full");
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) { String v = j.optString(k.next(), ""); if (v.startsWith("http")) return v; }
        }
        return null;
    }

    private void castFailed() { castNext("error"); }

    // casting ended (stopped from the phone or the TV): carry on here from the same spot
    private void stopCast() {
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

    private void close(boolean ended) {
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
