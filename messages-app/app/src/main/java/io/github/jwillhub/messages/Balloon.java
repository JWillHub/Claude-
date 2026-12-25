package io.github.jwillhub.messages;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A comic speech balloon: a rounded body with a pointed tail at the bottom, filled and inked. */
final class Balloon extends Drawable {
    static final int NONE = 0, LEFT = 1, RIGHT = 2;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float stroke, radius, tailW, tailH, tailInset;
    private final int tail, padH, padV;
    private final Path path = new Path();

    Balloon(int fillColor, int inkColor, float stroke, float radius, int tail, float tailW, float tailH, float tailInset, int padH, int padV) {
        fill.setColor(fillColor); fill.setStyle(Paint.Style.FILL);
        ink.setColor(inkColor); ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(stroke); ink.setStrokeJoin(Paint.Join.ROUND);
        this.stroke = stroke; this.radius = radius; this.tail = tail; this.tailW = tailW; this.tailH = tailH; this.tailInset = tailInset;
        this.padH = padH; this.padV = padV;
    }

    @Override public boolean getPadding(Rect p) {
        p.set(padH, padV, padH, padV + (tail == NONE ? 0 : Math.round(tailH)));
        return true;
    }

    @Override protected void onBoundsChange(Rect b) {
        path.reset();
        float h = stroke / 2f;
        RectF body = new RectF(b.left + h, b.top + h, b.right - h, b.bottom - h - (tail == NONE ? 0 : tailH));
        float r = Math.min(radius, body.height() / 2f);
        Path round = new Path();
        round.addRoundRect(body, r, r, Path.Direction.CW);
        if (tail == NONE) { path.set(round); return; }
        float inset = Math.min(tailInset, Math.max(r * 0.6f, body.width() / 2f - tailW));
        float x0 = tail == LEFT ? body.left + inset : body.right - inset - tailW;
        Path tri = new Path();
        tri.moveTo(x0, body.bottom - r);
        tri.lineTo(x0 + tailW, body.bottom - r);
        float tip = tail == LEFT ? x0 + tailW * 0.35f : x0 + tailW * 0.65f;
        tri.lineTo(tip, b.bottom - h);
        tri.close();
        path.op(round, tri, Path.Op.UNION);
    }

    @Override public void draw(Canvas c) { c.drawPath(path, fill); c.drawPath(path, ink); }
    @Override public void setAlpha(int a) { fill.setAlpha(a); ink.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); ink.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
