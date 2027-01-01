package io.github.jwillhub.messages;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A chat bubble: a soft rounded shape whose last bubble in a row gets a small corner on the sender's side. */
final class Balloon extends Drawable {
    static final int NONE = 0, LEFT = 1, RIGHT = 2;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float stroke, radius, small;
    private final int tail, padH, padV;
    private final Path path = new Path();

    /** stroke 0 means no outline; an outline marks a picked bubble. tailW, tailH and tailInset are kept for callers and unused. */
    Balloon(int fillColor, int inkColor, float stroke, float radius, int tail, float tailW, float tailH, float tailInset, int padH, int padV) {
        fill.setColor(fillColor); fill.setStyle(Paint.Style.FILL);
        ink.setColor(inkColor); ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(stroke);
        this.stroke = stroke; this.radius = radius; this.tail = tail; this.small = radius * 0.24f;
        this.padH = padH; this.padV = padV;
    }

    @Override public boolean getPadding(Rect p) { p.set(padH, padV, padH, padV); return true; }

    @Override protected void onBoundsChange(Rect b) {
        path.reset();
        float h = stroke / 2f;
        RectF body = new RectF(b.left + h, b.top + h, b.right - h, b.bottom - h);
        float r = Math.min(radius, body.height() / 2f), s = Math.min(small, r);
        float bl = tail == LEFT ? s : r, br = tail == RIGHT ? s : r;
        path.addRoundRect(body, new float[]{r, r, r, r, br, br, bl, bl}, Path.Direction.CW);
    }

    @Override public void draw(Canvas c) { c.drawPath(path, fill); if (stroke > 0) c.drawPath(path, ink); }
    @Override public void setAlpha(int a) { fill.setAlpha(a); ink.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); ink.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
