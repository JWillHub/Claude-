package io.github.jwillhub.lumen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;
import androidx.annotation.NonNull;
import androidx.core.graphics.PathParser;
import java.util.ArrayList;
import java.util.List;

// Lumen's own player pieces: line icons, the progress bar, the countdown ring and a scroll box with a height limit.
final class LumenUi {
    private LumenUi() {}

    // icons as 24x24 outline paths, the same ones the prototype uses
    static final String PLAY = "M7 4.5v15l12.5-7.5z";
    static final String PAUSE = "M7 5h3v14H7zM14 5h3v14h-3z";
    static final String EPISODES = "M5.5 4h13A2.5 2.5 0 0 1 21 6.5v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 13.5v-7A2.5 2.5 0 0 1 5.5 4zM7 20h10";
    static final String GEAR = "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2zM15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0z";
    static final String EXIT = "M4 9.5h5.5V4M20 9.5h-5.5V4M4 14.5h5.5V20M20 14.5h-5.5V20";
    static final String AUDIO = "M4 10v4M8 7v10M12 4v16M16 8v8M20 11v2";
    static final String SUBS = "M6 5h12a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3zM7 13h3M13 13h4M7 16h6";
    static final String CLOCK = "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0zM12 7v5l3 2";
    static final String LOCK = "M7.5 11h9a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 5 18.5v-5A2.5 2.5 0 0 1 7.5 11zM8 11V8a4 4 0 0 1 8 0v3";
    static final String CAST = "M3 18v-1a7 7 0 0 1 7 7M3 14a10 10 0 0 1 10 10M3 9V7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-4";
    static final String CHEVRON = "M9 5l7 7-7 7";
    static final String BACK = "M15 5l-7 7 7 7";

    static Path parse(String d) {
        try { return PathParser.createPathFromPathData(d); } catch (Throwable t) { return new Path(); }
    }

    // a 24-unit outline (or filled) icon scaled to whatever box it is given
    static final class Icon extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Path src;
        private final Path out = new Path();
        private final Matrix m = new Matrix();
        private final float sizePx;
        private boolean fill;
        Icon(String d, boolean fill, int color, float sizePx) {
            this.src = parse(d); this.fill = fill; this.sizePx = sizePx;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        }
        void set(String d, boolean fill) { this.src = parse(d); this.fill = fill; invalidateSelf(); }
        @Override public void draw(@NonNull Canvas c) {
            Rect b = getBounds();
            float k = Math.min(b.width(), b.height()) / 24f;
            m.setScale(k, k);
            m.postTranslate(b.left + (b.width() - 24 * k) / 2f, b.top + (b.height() - 24 * k) / 2f);
            src.transform(m, out);
            paint.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * k);
            c.drawPath(out, paint);
        }
        @Override public int getIntrinsicWidth() { return Math.round(sizePx); }
        @Override public int getIntrinsicHeight() { return Math.round(sizePx); }
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    interface SeekListener { void onStart(long at); void onMove(long at); void onEnd(long at); }

    // the thin progress bar: buffered and played parts, small marks where intros and recaps are, a lit knob
    static final class Seek extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private final int lc;
        long pos, buf, dur;
        final List<long[]> marks = new ArrayList<>();
        boolean dragging;
        SeekListener listener;
        Seek(Context c, int lc) {
            super(c);
            this.lc = lc;
            d = c.getResources().getDisplayMetrics().density;
            setLayerType(LAYER_TYPE_SOFTWARE, null);   // for the soft glow round the knob
        }
        void set(long pos, long buf, long dur, List<long[]> segs) {
            if (!dragging) this.pos = pos;
            this.buf = buf; this.dur = dur;
            marks.clear(); if (segs != null) marks.addAll(segs);
            invalidate();
        }
        private float x(long t) {
            float l = getPaddingLeft() + 9 * d, w = getWidth() - getPaddingRight() - 9 * d - l;
            return dur > 0 ? l + w * Math.max(0f, Math.min(1f, t / (float) dur)) : l;
        }
        private long at(float x) {
            float l = getPaddingLeft() + 9 * d, w = getWidth() - getPaddingRight() - 9 * d - l;
            return dur > 0 ? (long) (Math.max(0f, Math.min(1f, (x - l) / w)) * dur) : 0;
        }
        @Override protected void onDraw(@NonNull Canvas c) {
            float cy = getHeight() / 2f, h = (dragging ? 3.5f : 2) * d, l = x(0), r = x(dur);
            p.clearShadowLayer();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x2EFFFFFF); c.drawRoundRect(new RectF(l, cy - h / 2, r, cy + h / 2), h, h, p);
            p.setColor(0x47FFFFFF); c.drawRoundRect(new RectF(l, cy - h / 2, x(buf), cy + h / 2), h, h, p);
            p.setColor(0x80FFFFFF);
            for (long[] s : marks) { for (long t : new long[]{ s[0], s[1] }) c.drawRect(x(t) - 0.5f * d, cy - 4.5f * d, x(t) + 0.5f * d, cy + 4.5f * d, p); }
            p.setColor(lc); p.setShadowLayer(6 * d, 0, 0, (lc & 0x00FFFFFF) | 0x80000000);
            c.drawRoundRect(new RectF(l, cy - h / 2, x(pos), cy + h / 2), h, h, p);
            float kr = (dragging ? 9 : 6.5f) * d, kx = x(pos);
            p.clearShadowLayer(); p.setColor(0x1FFFFFFF); c.drawCircle(kx, cy, kr + 4 * d, p);
            p.setColor(Color.WHITE); p.setShadowLayer(8 * d, 0, 0, 0x8CFFFFFF); c.drawCircle(kx, cy, kr, p);
            p.clearShadowLayer();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (dur <= 0) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true; getParent().requestDisallowInterceptTouchEvent(true);
                    pos = at(e.getX()); if (listener != null) listener.onStart(pos); invalidate(); return true;
                case MotionEvent.ACTION_MOVE:
                    pos = at(e.getX()); if (listener != null) listener.onMove(pos); invalidate(); return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pos = at(e.getX()); dragging = false; if (listener != null) listener.onEnd(pos); invalidate(); return true;
            }
            return false;
        }
    }

    // a thin ring that fills clockwise (the Up next countdown, holding the lock); text in the middle
    static final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private final int lc;
        float progress;
        String text = "";
        boolean track = true;
        Ring(Context c, int lc) { super(c); this.lc = lc; d = c.getResources().getDisplayMetrics().density; }
        void set(float progress, String text) { this.progress = progress; this.text = text == null ? "" : text; invalidate(); }
        @Override protected void onDraw(@NonNull Canvas c) {
            float s = Math.min(getWidth(), getHeight()), sw = 2 * d, r = s / 2f - sw;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setStrokeCap(Paint.Cap.ROUND);
            if (track) { p.setColor(0x2EFFFFFF); c.drawOval(o, p); }
            if (progress > 0) { p.setColor(lc); c.drawArc(o, -90, 360 * Math.min(1f, progress), false, p); }
            if (!text.isEmpty()) {
                p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE); p.setTextSize(14 * d);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
                c.drawText(text, cx, cy - (p.descent() + p.ascent()) / 2f, p);
            }
        }
    }

    // a scroll box that grows with its content up to a height, then scrolls (long track lists)
    static final class MaxScroll extends ScrollView {
        int maxPx;
        MaxScroll(Context c, int maxPx) { super(c); this.maxPx = maxPx; setVerticalScrollBarEnabled(false); setOverScrollMode(OVER_SCROLL_NEVER); }
        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxPx, MeasureSpec.AT_MOST));
        }
    }
}
