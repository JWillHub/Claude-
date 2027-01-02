package io.github.jwillhub.dawn;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Random;
import org.json.JSONObject;

// The alarm screen. Shows over the lock screen and turns the screen on: the time, the alarm's name, a slow
// "sunrise" glow (with the screen brightening along with the fade-in), a big Snooze, and Hold to dismiss.
// With "Solve to dismiss" on, a quick sum has to be answered first.
public class RingActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView timeV, labelV, dateV;
    private LinearLayout bottom;
    private Glow glow;
    private Typeface thin, regular, medium;
    private JSONObject alarm;
    private boolean done = false, logged = false;
    private int answer;
    static volatile long openedAt = 0, actedAt = 0;   // when the alarm screen last came up (it lights the screen itself)

    private final BroadcastReceiver stopped = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (!done) finishAndRemoveTask(); }
    };

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    // the accent and background chosen in Appearance (rgb, no alpha)
    static int ACC = 0xFFFFFF, BG = 0x000000;
    static void readLook(Context c) {
        org.json.JSONObject s = AlarmStore.settings(c);
        switch (s.optString("look_accent", "white")) {
            case "ice": ACC = 0xC4E4FF; break; case "sky": ACC = 0x6CB2FF; break; case "mint": ACC = 0x70E8BA; break;
            case "amber": ACC = 0xFFBC60; break; case "rose": ACC = 0xFF8AAC; break; case "violet": ACC = 0xB096FF; break;
            case "red": ACC = 0xFF5C5C; break; default: ACC = 0xFFFFFF;
        }
        switch (s.optString("look_bg", "black")) {
            case "graphite": BG = 0x0F1012; break; case "midnight": BG = 0x04060F; break; case "forest": BG = 0x030A07; break;
            case "plum": BG = 0x0B050F; break; case "ember": BG = 0x0D0705; break; default: BG = 0x000000;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        openedAt = System.currentTimeMillis();
        readLook(this);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
            | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(0xFF000000 | BG);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);

        thin = Typeface.create("sans-serif-thin", Typeface.NORMAL);
        regular = Typeface.create("sans-serif-light", Typeface.NORMAL);
        medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000 | BG);
        glow = new Glow(this);
        root.addView(glow, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(28), dp(96), dp(28), dp(40));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        labelV = text(15, 0xB3FFFFFF, medium);
        labelV.setLetterSpacing(0.18f);
        labelV.setAllCaps(true);
        col.addView(labelV);
        timeV = text(92, 0xFFFFFFFF, thin);
        timeV.setShadowLayer(dp(18), 0, 0, 0x66000000 | ACC);
        timeV.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = dp(18);
        col.addView(timeV, tl);
        dateV = text(16, 0x8CFFFFFF, regular);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.topMargin = dp(10);
        col.addView(dateV, dl);

        View spacer = new View(this);
        col.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(bottom, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stopped, new IntentFilter(RingService.STOPPED), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stopped, new IntentFilter(RingService.STOPPED));
    }

    @Override
    protected void onNewIntent(Intent i) { super.onNewIntent(i); openedAt = System.currentTimeMillis(); }

    @Override
    protected void onResume() {
        super.onResume();
        List<String> ids = RingService.ringingIds;
        if (ids == null) { if (!done) finishAndRemoveTask(); return; }
        alarm = RingService.first(this, ids);
        if (alarm == null) { finishAndRemoveTask(); return; }
        if (!logged) { logged = true; RingService.vlog(this, "alarm screen opened"); }
        String label = alarm.optString("label", "").trim();
        labelV.setText(label.isEmpty() ? "Alarm" : label);
        dateV.setText(DateFormat.format("EEEE, MMMM d", new Date()));
        tick();
        if (bottom.getChildCount() == 0) showButtons();
        sunrise();
    }

    private void tick() {
        Calendar c = Calendar.getInstance();
        timeV.setText(AlarmStore.fmtHM(this, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false));
        h.postDelayed(this::tick, 1000);
    }

    // The glow rises and the screen brightens along with the sound's fade-in (a minute), then stays
    private void sunrise() {
        boolean fade = RingService.ringFade;
        long elapsed = System.currentTimeMillis() - RingService.ringStart;
        float p0 = fade ? Math.min(1f, elapsed / (float) RingService.FADE_MS) : 1f;
        ValueAnimator va = ValueAnimator.ofFloat(p0, 1f);
        va.setDuration(fade ? Math.max(1, (long) ((1f - p0) * RingService.FADE_MS)) : 1);
        va.addUpdateListener(an -> {
            float p = (float) an.getAnimatedValue();
            glow.level = p;
            glow.invalidate();
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = fade ? 0.08f + 0.92f * p : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            getWindow().setAttributes(lp);
        });
        va.start();
        glow.breathe();
    }

    private TextView text(float sp, int color, Typeface tf) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private GradientDrawable glass(int radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { 0x2EFFFFFF, 0x0DFFFFFF, 0x1AFFFFFF });
        g.setCornerRadius(radius);
        g.setStroke(dp(1), 0x40FFFFFF);
        return g;
    }

    private void showButtons() {
        bottom.removeAllViews();
        int snz = alarm == null ? 9 : alarm.optInt("snooze", 9);
        int left = RingService.snoozesLeft(this, alarm);
        TextView snooze = text(20, 0xFFFFFFFF, medium);
        snooze.setText(left == 0 ? "No snoozes left" : "Snooze");
        if (left == 0) snooze.setAlpha(0.45f);
        snooze.setBackground(glass(dp(40)));
        snooze.setPadding(0, dp(26), 0, dp(26));
        snooze.setOnClickListener(v -> { if (left != 0) act(RingService.ACTION_SNOOZE); });
        bottom.addView(snooze, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = text(13, 0x80FFFFFF, regular);
        sub.setText(left == 0 ? "Hold below to turn it off" : left > 0 ? snz + " minutes · " + left + (left == 1 ? " snooze left" : " snoozes left") : snz + " minutes");
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.topMargin = dp(8);
        bottom.addView(sub, sl);

        HoldButton hold = new HoldButton(this);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, dp(64));
        hl.topMargin = dp(26);
        bottom.addView(hold, hl);
    }

    private void act(String action) {
        done = true;
        actedAt = System.currentTimeMillis();
        startService(new Intent(this, RingService.class).setAction(action));
        if (RingService.ACTION_DISMISS.equals(action)) morning(); else finishAndRemoveTask();
    }

    private void held() {
        if (alarm != null && alarm.optBoolean("challenge", false)) challenge(); else act(RingService.ACTION_DISMISS);
    }

    // ---------------- solve to dismiss ----------------
    private TextView ansV, qV;
    private final StringBuilder typed = new StringBuilder();

    private void challenge() {
        bottom.removeAllViews();
        Random r = new Random();
        int a = 12 + r.nextInt(78), b = 12 + r.nextInt(78);
        answer = a + b;
        typed.setLength(0);
        qV = text(34, 0xFFFFFFFF, regular);
        qV.setText(a + " + " + b);
        bottom.addView(qV);
        ansV = text(30, 0xFFFFFFFF, medium);
        ansV.setText("?");
        ansV.setBackground(glass(dp(18)));
        ansV.setPadding(0, dp(10), 0, dp(10));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(170), -2);
        al.topMargin = dp(12);
        bottom.addView(ansV, al);

        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        String[] keys = { "1", "2", "3", "4", "5", "6", "7", "8", "9", "\u232B", "0", "Done" };
        for (String k : keys) {
            TextView key = text(k.equals("Done") ? 16 : 24, 0xFFFFFFFF, k.equals("Done") ? medium : regular);
            key.setText(k);
            key.setBackground(glass(dp(22)));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(84); lp.height = dp(56);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            key.setOnClickListener(v -> press(k));
            g.addView(key, lp);
        }
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.topMargin = dp(14);
        bottom.addView(g, gl);
        TextView back = text(14, 0x99FFFFFF, regular);
        back.setText("Snooze instead");
        back.setPadding(dp(16), dp(14), dp(16), dp(4));
        back.setOnClickListener(v -> act(RingService.ACTION_SNOOZE));
        if (RingService.snoozesLeft(this, alarm) != 0) bottom.addView(back);
    }

    private void press(String k) {
        if (k.equals("\u232B")) { if (typed.length() > 0) typed.setLength(typed.length() - 1); }
        else if (k.equals("Done")) {
            int v = -1;
            try { v = Integer.parseInt(typed.toString()); } catch (Exception ignored) {}
            if (v == answer) { act(RingService.ACTION_DISMISS); return; }
            ansV.animate().translationX(dp(14)).setDuration(60).withEndAction(() -> ansV.animate().translationX(-dp(14)).setDuration(90)
                .withEndAction(() -> ansV.animate().translationX(0).setDuration(60).start()).start()).start();
            h.postDelayed(this::challenge, 450);
            return;
        } else if (typed.length() < 4) typed.append(k);
        ansV.setText(typed.length() == 0 ? "?" : typed.toString());
    }

    // ---------------- after dismissing: a calm good-morning card, then gone ----------------
    private void morning() {
        bottom.removeAllViews();
        Calendar c = Calendar.getInstance();
        int hr = c.get(Calendar.HOUR_OF_DAY);
        labelV.setText(hr < 12 ? "Good morning" : hr < 17 ? "Good afternoon" : "Good evening");
        AlarmStore.Next n = AlarmStore.next(this, System.currentTimeMillis() + 1000);
        TextView next = text(14, 0x8CFFFFFF, regular);
        if (n.time == 0) next.setText("No other alarms set");
        else {
            String dw = AlarmStore.dayWord(n.time);
            if (dw.equals("Today") || dw.equals("Tomorrow")) dw = dw.toLowerCase(java.util.Locale.US);
            next.setText("Next alarm " + dw + " at " + AlarmStore.fmtTime(this, n.time));
        }
        bottom.addView(next);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        h.postDelayed(() -> {
            // leave the lock screen as it was: just close
            finishAndRemoveTask();
        }, 2600);
    }

    // Volume up or down snoozes (Settings > Alarms > Volume buttons snooze). The press never changes a volume here,
    // and with no snoozes left it does nothing: the alarm keeps ringing until it's held to dismiss.
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if ((k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) && RingService.volSnooze(this)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && !done && alarm != null) {
                if (RingService.snoozesLeft(this, alarm) != 0) { RingService.vlog(this, "alarm screen got button"); act(RingService.ACTION_SNOOZE); }
                else RingService.vlog(this, "alarm screen got button, no snoozes left");
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public void onBackPressed() { /* the alarm keeps ringing until Snooze or Dismiss */ }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(stopped); } catch (Exception ignored) {}
        super.onDestroy();
    }

    // ---------------- the glow behind everything ----------------
    static class Glow extends View {
        float level = 0f, breath = 0f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator anim;
        Glow(Context c) { super(c); }
        void breathe() {
            if (anim != null) return;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(4200);
            anim.setRepeatMode(ValueAnimator.REVERSE);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.addUpdateListener(a -> { breath = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), hgt = getHeight();
            if (w == 0) return;
            float L = 0.25f + 0.75f * level;
            // low, warm-white light rising from the bottom edge
            float r = hgt * (0.45f + 0.35f * level) * (0.96f + 0.04f * breath);
            float cy = hgt * (1.08f - 0.22f * level);
            int a1 = (int) (255 * (0.20f + 0.16f * breath) * L);
            p.setShader(new RadialGradient(w / 2f, cy, r, new int[] { Color.argb(a1, 255, 236, 214), Color.argb((int) (a1 * 0.35f), 255, 226, 200), Color.argb(0, 255, 220, 190) },
                new float[] { 0f, 0.45f, 1f }, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hgt, p);
            // a faint halo behind the time
            float r2 = w * 0.62f;
            int a2 = (int) (255 * 0.07f * L);
            p.setShader(new RadialGradient(w / 2f, hgt * 0.3f, r2, new int[] { Color.argb(Math.min(255, a2 * (ACC == 0xFFFFFF ? 1 : 2)), Color.red(ACC), Color.green(ACC), Color.blue(ACC)), Color.argb(0, Color.red(ACC), Color.green(ACC), Color.blue(ACC)) }, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hgt, p);
        }
        @Override protected void onDetachedFromWindow() { if (anim != null) anim.cancel(); super.onDetachedFromWindow(); }
    }

    // ---------------- hold to dismiss ----------------
    class HoldButton extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress = 0f;
        private ValueAnimator run;
        HoldButton(Context c) {
            super(c);
            bg.setColor(0x14FFFFFF);
            fill.setColor(0xE6000000 | ACC);
            line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(dp(1)); line.setColor(0x40FFFFFF);
            txt.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, getResources().getDisplayMetrics()));
            txt.setTypeface(medium); txt.setTextAlign(Paint.Align.CENTER);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), r = hh / 2f;
            RectF all = new RectF(dp(1), dp(1), w - dp(1), hh - dp(1));
            c.drawRoundRect(all, r, r, bg);
            if (progress > 0) {
                c.save();
                c.clipRect(0, 0, w * progress, hh);
                c.drawRoundRect(all, r, r, fill);
                c.restore();
            }
            c.drawRoundRect(all, r, r, line);
            String label = progress > 0 ? "Keep holding" : "Hold to dismiss";
            float y = hh / 2f - (txt.descent() + txt.ascent()) / 2f;
            txt.setColor(0xD9FFFFFF);
            c.drawText(label, w / 2f, y, txt);
            if (progress > 0) {   // dark text over the white part
                c.save(); c.clipRect(0, 0, w * progress, hh);
                txt.setColor(0xFF000000); c.drawText(label, w / 2f, y, txt);
                c.restore();
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (run != null) run.cancel();
                    run = ValueAnimator.ofFloat(progress, 1f);
                    run.setDuration((long) (900 * (1f - progress)));
                    run.addUpdateListener(a -> { progress = (float) a.getAnimatedValue(); invalidate(); if (progress >= 1f) { run.removeAllUpdateListeners(); held(); } });
                    run.start();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (progress < 1f && run != null) {
                        run.cancel();
                        run = ValueAnimator.ofFloat(progress, 0f);
                        run.setDuration(260);
                        run.setInterpolator(new DecelerateInterpolator());
                        run.addUpdateListener(a -> { progress = (float) a.getAnimatedValue(); invalidate(); });
                        run.start();
                    }
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
