package io.github.jwillhub.messages;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/** The moving background: small glowing specks that drift slowly upward, in the accent color and white. */
final class Specks extends View {
    static boolean on(Context c) { return Prefs.get(c).getBoolean("specks", true); }

    private final int accent;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(7);
    private float[] x, y, r, speed, phase, sway;
    private boolean[] tinted;
    private long last;
    private boolean running;
    private final float dp;
    private final Runnable tick = this::invalidate;

    Specks(Context c, Theme t) {
        super(c);
        accent = t.accent;
        dp = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(t.bg);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        int n = Math.max(18, Math.round(w * h / (dp * dp) / 9500f));
        x = new float[n]; y = new float[n]; r = new float[n]; speed = new float[n]; phase = new float[n]; sway = new float[n]; tinted = new boolean[n];
        float[] sizes = {1f, 1f, 1.5f, 1.5f, 2f, 2.5f};
        for (int i = 0; i < n; i++) {
            x[i] = rnd.nextFloat() * w; y[i] = rnd.nextFloat() * h;
            r[i] = sizes[rnd.nextInt(sizes.length)] * dp;
            speed[i] = (14 + rnd.nextFloat() * 22) * dp;
            phase[i] = rnd.nextFloat() * 6.283f;
            sway[i] = 0.4f + rnd.nextFloat() * 0.8f;
            tinted[i] = i % 3 == 0;
        }
        last = SystemClock.uptimeMillis();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); running = true; last = SystemClock.uptimeMillis(); invalidate(); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); running = false; removeCallbacks(tick); }
    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        running = v == VISIBLE && isAttachedToWindow();
        removeCallbacks(tick);
        if (running) { last = SystemClock.uptimeMillis(); invalidate(); }
    }

    @Override protected void onDraw(Canvas c) {
        if (x == null) return;
        int w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        boolean moving = running && ValueAnimator.areAnimatorsEnabled();
        float dt = moving ? Math.min(0.05f, (now - last) / 1000f) : 0f;
        last = now;
        float sec = now / 1000f, edge = h * 0.14f;
        for (int i = 0; i < x.length; i++) {
            y[i] -= speed[i] * dt;
            if (y[i] < -r[i] * 4) { y[i] = h + r[i] * 4; x[i] = rnd.nextFloat() * w; }
            float a = Math.max(0f, Math.min(1f, Math.min(y[i] / edge, (h - y[i]) / edge)));
            if (a <= 0) continue;
            float px = x[i] + (float) Math.sin(sec * sway[i] + phase[i]) * 6 * dp;
            int col = tinted[i] ? accent : 0xFFFFFFFF;
            paint.setColor(Ui.withAlpha(col, Math.round(a * (tinted[i] ? 46 : 30))));
            c.drawCircle(px, y[i], r[i] * 3.2f, paint);
            paint.setColor(Ui.withAlpha(col, Math.round(a * (tinted[i] ? 215 : 150))));
            c.drawCircle(px, y[i], r[i], paint);
        }
        if (moving) postOnAnimationDelayed(tick, 16);
    }
}
