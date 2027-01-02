package io.github.jwillhub.browser;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Drawn pieces used by the looks. */
final class Views {

    /** Two soft glows that drift slowly behind the Glass screens. */
    static final class Blobs extends View {
        final Paint p1 = new Paint(Paint.ANTI_ALIAS_FLAG), p2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ValueAnimator a1 = ValueAnimator.ofFloat(0f, 1f), a2 = ValueAnimator.ofFloat(0f, 1f);
        float r;

        Blobs(Context c) {
            super(c);
            for (ValueAnimator a : new ValueAnimator[]{a1, a2}) {
                a.setRepeatCount(ValueAnimator.INFINITE);
                a.setRepeatMode(ValueAnimator.REVERSE);
                a.addUpdateListener(x -> invalidate());
            }
            a1.setDuration(17000);
            a2.setDuration(23000);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            r = Math.max(w, h) * 0.45f;
            p1.setShader(new RadialGradient(0, 0, r, 0x8026C4B2, 0x0026C4B2, Shader.TileMode.CLAMP));
            p2.setShader(new RadialGradient(0, 0, r, 0x734676FF, 0x004676FF, Shader.TileMode.CLAMP));
        }

        @Override public void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            for (ValueAnimator a : new ValueAnimator[]{a1, a2}) {
                if (visible && !a.isStarted()) a.start();
                else if (!visible) a.cancel();
            }
        }

        @Override protected void onDraw(Canvas c) {
            float m = Math.max(getWidth(), getHeight()) * 0.14f;
            float k1 = a1.isStarted() ? (float) a1.getAnimatedValue() : 0f, k2 = a2.isStarted() ? (float) a2.getAnimatedValue() : 0f;
            c.save(); c.translate(getWidth() * 0.1f + m * k1, getHeight() * 0.12f + m * 0.85f * k1); c.scale(1 + 0.12f * k1, 1 + 0.12f * k1); c.drawCircle(0, 0, r, p1); c.restore();
            c.save(); c.translate(getWidth() * 0.9f - m * k2, getHeight() * 0.88f - m * 0.85f * k2); c.drawCircle(0, 0, r, p2); c.restore();
        }
    }

    /** Glass's wipe button: hold it and the ring fills; when it closes, everything is wiped. */
    static final class Ring extends View {
        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final U.Icon flame;
        final Handler h = new Handler(Looper.getMainLooper());
        ValueAnimator anim;
        float p;
        boolean fired;
        Runnable onFire;
        final Runnable fire = this::fire;

        Ring(Context c, int iconColor) {
            super(c);
            track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(U.dp(2.5f)); track.setColor(0x2EFFFFFF);
            fill.setStyle(Paint.Style.STROKE); fill.setStrokeWidth(U.dp(2.5f)); fill.setColor(0xFF52E0CF); fill.setStrokeCap(Paint.Cap.ROUND);
            flame = new U.Icon(c, "flame", iconColor);
            setContentDescription("Wipe");
            setClickable(true);
        }

        @Override protected void onSizeChanged(int w, int h2, int ow, int oh) { flame.layout(0, 0, U.dp(22), U.dp(22)); }

        @Override protected void onDraw(Canvas c) {
            float s = U.dp(2.5f), cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - s;
            c.drawCircle(cx, cy, r, track);
            if (p > 0) c.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), -90, 360 * p, false, fill);
            c.save(); c.translate(cx - U.dp(11), cy - U.dp(11)); flame.draw(c); c.restore();
        }

        void to(float target, long ms) {
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(p, target);
            anim.setDuration(ms);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(x -> { p = (float) x.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    fired = false;
                    to(1f, 750);
                    h.postDelayed(fire, 750);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(fire);
                    if (!fired) to(0f, 220);
                    return true;
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            fire();
            return true;
        }

        void fire() {
            fired = true;
            p = 1f; invalidate();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (onFire != null) onFire.run();
            h.postDelayed(() -> to(0f, 300), 500);
        }
    }

    /** The big ring that closes around a check mark after a wipe. */
    static final class Done extends View {
        final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final U.Icon check;
        float p, q;

        Done(Context c, int ringColor, int checkColor) {
            super(c);
            track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(U.dp(2.5f)); track.setColor(0x24FFFFFF);
            fill.setStyle(Paint.Style.STROKE); fill.setStrokeWidth(U.dp(2.5f)); fill.setColor(ringColor); fill.setStrokeCap(Paint.Cap.ROUND);
            check = new U.Icon(c, "check", checkColor);
            check.p.setStrokeWidth(1.6f);
        }

        void play() {
            p = 0; q = 0;
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(1100);
            a.addUpdateListener(x -> { p = (float) x.getAnimatedValue(); q = Math.max(0f, (p - 0.8f) / 0.2f); invalidate(); });
            a.start();
        }

        @Override protected void onDraw(Canvas c) {
            float s = U.dp(2.5f), cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - s;
            c.drawCircle(cx, cy, r, track);
            c.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), -90, 360 * p, false, fill);
            if (q > 0) {
                int n = U.dp(52);
                check.layout(0, 0, n, n);
                c.save();
                c.translate(cx, cy); c.scale(0.6f + 0.4f * q, 0.6f + 0.4f * q); c.translate(-n / 2f, -n / 2f);
                check.p.setAlpha(Math.round(255 * q));
                check.draw(c);
                c.restore();
            }
        }
    }
}
