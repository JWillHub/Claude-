package io.github.jwillhub.messages;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** A "POW" starburst used for unread counts. */
final class Burst extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float stroke;

    Burst(int fillColor, int inkColor, float stroke) {
        this.stroke = stroke;
        fill.setColor(fillColor);
        ink.setColor(inkColor); ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(stroke); ink.setStrokeJoin(Paint.Join.MITER);
    }

    @Override protected void onBoundsChange(Rect b) {
        path.reset();
        float cx = b.exactCenterX(), cy = b.exactCenterY();
        float ro = Math.min(b.width(), b.height()) / 2f - stroke, ri = ro * 0.78f;
        int n = 12;
        for (int i = 0; i < n * 2; i++) {
            double a = Math.PI * i / n - Math.PI / 2;
            float r = (i % 2 == 0) ? ro : ri;
            float x = cx + (float) Math.cos(a) * r * (b.width() > b.height() ? (float) b.width() / b.height() : 1f);
            float y = cy + (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
    }

    @Override public void draw(Canvas c) { c.drawPath(path, fill); c.drawPath(path, ink); }
    @Override public void setAlpha(int a) { fill.setAlpha(a); ink.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
