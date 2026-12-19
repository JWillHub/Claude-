package io.github.jwillhub.lumen;

import android.graphics.Color;
import android.os.SystemClock;
import org.json.JSONObject;
import android.media.AudioManager;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;

// Player, part 3: touch gestures (double-tap skips, volume and brightness swipes), the level pill,
// volume keys, subtitle style, saving your spot, and the glass look. See PlayerBase for how the parts fit together.
abstract class PlayerGestures extends PlayerPanels {

    // ---- Touch gestures ----
    // Double-tap right/left: skip 10 s forward/back. Swipe up/down on the right: volume; on the left: brightness
    // (this screen only). Edges are left alone so Android's own back and notification swipes still work.
    void setUpGestures() {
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
    // the video's length; while casting the TV may not have reported it yet, but the phone knows it (same file)
    long playDur(Player pl) {
        long d = pl == null ? C.TIME_UNSET : pl.getDuration();
        if ((d == C.TIME_UNSET || d <= 0) && casting && exo != null) d = exo.getDuration();
        return d == C.TIME_UNSET ? 0 : Math.max(0, d);
    }

    void skipTap(boolean fwd) {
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

    float volumeLevel() {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max > 0 ? audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max : 0.5f;
    }

    float brightnessLevel() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try { return android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f; }
        catch (Exception e) { return 0.5f; }
    }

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

    void show(String text, float level, int gravity) {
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
        hud.animate().alpha(1f).setDuration(ms(120)).start();
        hud.postDelayed(hideHud, text.indexOf('\n') >= 0 ? 6000 : 800);   // the status readout stays up long enough to read
    }

    // Settings → Player → subtitle size and style
    void styleSubtitles(String size, String style) {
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
    void saveSpot() {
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

    @Override public void finish() {
        super.finish();
        if (noAnim) overridePendingTransition(0, 0); else overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    // the Up next ring fills over the 10-second countdown
    void startFill() {
        stopFill();
        fillAnim = android.animation.ValueAnimator.ofInt(0, 10000);
        fillAnim.setDuration(10_000);
        fillAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        fillAnim.addUpdateListener(a -> upRing.set((int) a.getAnimatedValue() / 10000f, String.valueOf(Math.max(1, countdown))));
        fillAnim.start();
    }
    void stopFill() { if (fillAnim != null) { fillAnim.cancel(); fillAnim = null; } }
}
