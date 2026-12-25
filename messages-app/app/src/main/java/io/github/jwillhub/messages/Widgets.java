package io.github.jwillhub.messages;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** A comic on/off switch and a color slider, drawn with the same ink outlines. */
final class Widgets {
    interface OnValue { void value(float v, boolean done); }

    static final class Toggle extends View {
        boolean on; final Theme t; Runnable changed;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Toggle(Context c, Theme t, boolean on) {
            super(c); this.t = t; this.on = on;
            setClickable(true);
            setOnClickListener(v -> { this.on = !this.on; invalidate(); if (changed != null) changed.run(); });
        }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(Ui.dp(getContext(), 58), Ui.dp(getContext(), 34)); }
        @Override protected void onDraw(Canvas c) {
            float sw = Ui.dp(getContext(), 3), w = getWidth(), h = getHeight();
            RectF r = new RectF(sw / 2, sw / 2, w - sw / 2, h - sw / 2);
            p.setStyle(Paint.Style.FILL); p.setColor(on ? t.accent : Ui.mix(t.theirs, t.ink, 0.18f));
            c.drawRoundRect(r, h / 2, h / 2, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(t.ink);
            c.drawRoundRect(r, h / 2, h / 2, p);
            float rad = h / 2 - sw * 1.6f, cx = on ? w - h / 2 : h / 2;
            p.setStyle(Paint.Style.FILL); p.setColor(t.theirs);
            c.drawCircle(cx, h / 2, rad, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw * 0.8f); p.setColor(t.ink);
            c.drawCircle(cx, h / 2, rad, p);
        }
    }

    static final class Slider extends View {
        float value; int[] colors; final int ink, knob; OnValue listener;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Slider(Context c, int ink, int knob) { super(c); this.ink = ink; this.knob = knob; }
        void setColors(int[] cols) { colors = cols; invalidate(); }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 40)); }
        @Override protected void onDraw(Canvas c) {
            float sw = Ui.dp(getContext(), 3), h = getHeight(), w = getWidth(), th = Ui.dp(getContext(), 24);
            float top = (h - th) / 2;
            RectF r = new RectF(h / 2 - th / 2 + sw, top, w - h / 2 + th / 2 - sw, top + th);
            if (colors != null && colors.length > 1) {
                p.setShader(new LinearGradient(r.left, 0, r.right, 0, colors, null, Shader.TileMode.CLAMP));
                p.setStyle(Paint.Style.FILL); c.drawRoundRect(r, th / 2, th / 2, p); p.setShader(null);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(ink);
            c.drawRoundRect(r, th / 2, th / 2, p);
            float x = h / 2 + value * (w - h);
            p.setStyle(Paint.Style.FILL); p.setColor(knob); c.drawCircle(x, h / 2, h / 2 - sw, p);
            p.setStyle(Paint.Style.STROKE); p.setColor(ink); c.drawCircle(x, h / 2, h / 2 - sw, p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float h = getHeight();
            value = Math.max(0, Math.min(1, (e.getX() - h / 2) / (getWidth() - h)));
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            boolean done = e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL;
            if (listener != null) listener.value(value, done);
            return true;
        }
    }
}
