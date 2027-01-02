package io.github.jwillhub.messages;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Simple line icons drawn on a 24 x 24 grid. */
final class Icon extends Drawable {
    private final String kind;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    Icon(String kind, int color, float stroke) {
        this.kind = kind;
        line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(color); line.setStrokeWidth(stroke);
        fill.setColor(color);
    }

    @Override public int getIntrinsicWidth() { return -1; }
    @Override public int getIntrinsicHeight() { return -1; }

    @Override public void draw(Canvas c) {
        float w = getBounds().width(), h = getBounds().height(), s = Math.min(w, h) / 24f;
        c.save();
        c.translate(getBounds().left + (w - 24 * s) / 2, getBounds().top + (h - 24 * s) / 2);
        c.scale(s, s);
        float sw = line.getStrokeWidth();
        line.setStrokeWidth(sw / s);
        Path p = new Path();
        switch (kind) {
            case "back": p.moveTo(20, 12); p.lineTo(5, 12); p.moveTo(11, 6); p.lineTo(5, 12); p.lineTo(11, 18); break;
            case "send": p.moveTo(4, 12); p.lineTo(19, 12); p.moveTo(13, 6); p.lineTo(19, 12); p.lineTo(13, 18); break;
            case "search": p.addCircle(10.5f, 10.5f, 6.5f, Path.Direction.CW); p.moveTo(15.5f, 15.5f); p.lineTo(20.5f, 20.5f); break;
            case "close": p.moveTo(6, 6); p.lineTo(18, 18); p.moveTo(18, 6); p.lineTo(6, 18); break;
            case "check": p.moveTo(5, 12.5f); p.lineTo(10, 17.5f); p.lineTo(19, 7); break;
            case "plus": p.moveTo(12, 5); p.lineTo(12, 19); p.moveTo(5, 12); p.lineTo(19, 12); break;
            case "pencil": p.moveTo(4, 20); p.lineTo(5, 15.5f); p.lineTo(15.5f, 5); p.lineTo(19, 8.5f); p.lineTo(8.5f, 19); p.close(); p.moveTo(13, 7.5f); p.lineTo(16.5f, 11); break;
            case "sliders":
                p.moveTo(4, 7); p.lineTo(20, 7); p.moveTo(4, 12); p.lineTo(20, 12); p.moveTo(4, 17); p.lineTo(20, 17);
                c.drawPath(p, line); p.reset();
                dot(c, 9, 7); dot(c, 15, 12); dot(c, 8, 17);
                break;
            case "photo":
                p.addRoundRect(new RectF(3, 5, 21, 19), 2.5f, 2.5f, Path.Direction.CW);
                p.addCircle(8.5f, 10, 1.7f, Path.Direction.CW);
                p.moveTo(20.5f, 16); p.lineTo(15.5f, 11.5f); p.lineTo(6.5f, 19); break;
            case "camera":
                p.moveTo(3, 8.5f); p.quadTo(3, 7, 4.5f, 7); p.lineTo(7.5f, 7); p.lineTo(9.2f, 4.5f); p.lineTo(14.8f, 4.5f); p.lineTo(16.5f, 7);
                p.lineTo(19.5f, 7); p.quadTo(21, 7, 21, 8.5f); p.lineTo(21, 18); p.quadTo(21, 19.5f, 19.5f, 19.5f); p.lineTo(4.5f, 19.5f);
                p.quadTo(3, 19.5f, 3, 18); p.close();
                p.addCircle(12, 13, 3.6f, Path.Direction.CW); break;
            case "phone":
                p.moveTo(6.5f, 3.5f); p.lineTo(9.2f, 3.5f); p.lineTo(11, 8); p.lineTo(8.8f, 9.6f);
                p.quadTo(10.6f, 13.4f, 14.4f, 15.2f); p.lineTo(16, 13); p.lineTo(20.5f, 14.8f); p.lineTo(20.5f, 17.8f);
                p.quadTo(20.5f, 20.2f, 18.2f, 20.2f); p.cubicTo(10.6f, 20.2f, 3.8f, 13.4f, 3.8f, 5.8f); p.quadTo(3.8f, 3.5f, 6.5f, 3.5f); p.close(); break;
            case "more": dot(c, 12, 5.5f); dot(c, 12, 12); dot(c, 12, 18.5f); break;
            case "trash": p.moveTo(4.5f, 7); p.lineTo(19.5f, 7); p.moveTo(9, 7); p.lineTo(9, 4); p.lineTo(15, 4); p.lineTo(15, 7);
                p.moveTo(6.5f, 7); p.lineTo(7.5f, 20); p.lineTo(16.5f, 20); p.lineTo(17.5f, 7); break;
            case "copy": p.addRoundRect(new RectF(8, 8, 20, 20), 2, 2, Path.Direction.CW); p.moveTo(4, 16); p.lineTo(4, 5.5f);
                p.quadTo(4, 4, 5.5f, 4); p.lineTo(16, 4); break;
            case "block": p.addCircle(12, 12, 8.5f, Path.Direction.CW); p.moveTo(6, 6); p.lineTo(18, 18); break;
            case "person": p.addCircle(12, 8, 4, Path.Direction.CW); p.moveTo(4, 21); p.cubicTo(4, 16.5f, 7.5f, 14, 12, 14); p.cubicTo(16.5f, 14, 20, 16.5f, 20, 21); break;
            case "group": p.addCircle(9, 8.5f, 3.4f, Path.Direction.CW); p.moveTo(2.5f, 20); p.cubicTo(2.5f, 16, 5.5f, 14, 9, 14); p.cubicTo(12.5f, 14, 15.5f, 16, 15.5f, 20);
                p.moveTo(15, 5.4f); p.cubicTo(18.5f, 5.4f, 18.5f, 11.6f, 15, 11.6f); p.moveTo(17.5f, 14.3f); p.cubicTo(20, 15, 21.5f, 17, 21.5f, 20); break;
            case "retry": p.addArc(new RectF(5, 5, 19, 19), -60, 300); p.moveTo(15.5f, 3.8f); p.lineTo(18.6f, 6); p.lineTo(16, 9); break;
            case "share": p.moveTo(12, 15); p.lineTo(12, 3.5f); p.moveTo(7.5f, 8); p.lineTo(12, 3.5f); p.lineTo(16.5f, 8);
                p.moveTo(5, 12); p.lineTo(5, 20); p.lineTo(19, 20); p.lineTo(19, 12); break;
            case "info": p.addCircle(12, 12, 8.5f, Path.Direction.CW); p.moveTo(12, 11); p.lineTo(12, 16.5f); c.drawPath(p, line); p.reset(); dot(c, 12, 7.8f); break;
            case "bell": p.moveTo(6, 16.5f); p.lineTo(6, 11); p.cubicTo(6, 7.5f, 8.5f, 5, 12, 5); p.cubicTo(15.5f, 5, 18, 7.5f, 18, 11); p.lineTo(18, 16.5f);
                p.lineTo(19.5f, 18); p.lineTo(4.5f, 18); p.close(); p.moveTo(10, 20.5f); p.lineTo(14, 20.5f); break;
            case "palette": p.moveTo(12, 3.5f); p.cubicTo(6.5f, 3.5f, 3.5f, 7.5f, 3.5f, 12); p.cubicTo(3.5f, 17, 7, 20.5f, 11.5f, 20.5f);
                p.cubicTo(13, 20.5f, 13.5f, 19.5f, 13, 18.3f); p.cubicTo(12.4f, 17, 13.3f, 15.6f, 14.8f, 15.6f); p.lineTo(17, 15.6f);
                p.cubicTo(19, 15.6f, 20.5f, 14, 20.5f, 11.8f); p.cubicTo(20.5f, 7, 16.6f, 3.5f, 12, 3.5f); p.close();
                c.drawPath(p, line); p.reset(); dot(c, 8, 11); dot(c, 11, 7.5f); dot(c, 15.5f, 8.5f); break;
            case "selectall": p.addRoundRect(new RectF(3.5f, 3.5f, 20.5f, 20.5f), 3, 3, Path.Direction.CW); p.moveTo(7.5f, 12); p.lineTo(10.8f, 15.3f); p.lineTo(16.5f, 8.8f); break;
            case "read": p.addRoundRect(new RectF(3, 5.5f, 21, 18.5f), 2.5f, 2.5f, Path.Direction.CW); p.moveTo(3.5f, 7); p.lineTo(12, 13); p.lineTo(20.5f, 7); break;
            case "reply": p.moveTo(9, 7); p.lineTo(4, 12); p.lineTo(9, 17); p.moveTo(4, 12); p.lineTo(13, 12); p.quadTo(20, 12, 20, 19); break;
            case "archive": p.addRoundRect(new RectF(3, 4, 21, 9), 1.5f, 1.5f, Path.Direction.CW); p.moveTo(5, 9); p.lineTo(5, 19); p.lineTo(19, 19); p.lineTo(19, 9);
                p.moveTo(10, 13); p.lineTo(14, 13); break;
            case "unarchive": p.addRoundRect(new RectF(3, 4, 21, 9), 1.5f, 1.5f, Path.Direction.CW); p.moveTo(5, 9); p.lineTo(5, 19); p.lineTo(19, 19); p.lineTo(19, 9);
                p.moveTo(12, 17); p.lineTo(12, 11.5f); p.moveTo(9.5f, 14); p.lineTo(12, 11.5f); p.lineTo(14.5f, 14); break;
            case "belloff": p.moveTo(6, 16.5f); p.lineTo(6, 11); p.cubicTo(6, 7.5f, 8.5f, 5, 12, 5); p.cubicTo(15.5f, 5, 18, 7.5f, 18, 11); p.lineTo(18, 16.5f);
                p.lineTo(19.5f, 18); p.lineTo(4.5f, 18); p.close(); p.moveTo(10, 20.5f); p.lineTo(14, 20.5f); p.moveTo(3.5f, 3.5f); p.lineTo(20.5f, 20.5f); break;
            case "smile": p.addCircle(12, 12, 8.5f, Path.Direction.CW); p.moveTo(8.5f, 14); p.quadTo(12, 17.5f, 15.5f, 14); c.drawPath(p, line); p.reset(); dot(c, 9, 10); dot(c, 15, 10); break;
            case "save": p.moveTo(12, 4); p.lineTo(12, 15); p.moveTo(7.5f, 10.5f); p.lineTo(12, 15); p.lineTo(16.5f, 10.5f); p.moveTo(4, 19.5f); p.lineTo(20, 19.5f); break;
            case "open": p.moveTo(12, 15); p.lineTo(12, 4); p.moveTo(7.5f, 8.5f); p.lineTo(12, 4); p.lineTo(16.5f, 8.5f); p.moveTo(4, 19.5f); p.lineTo(20, 19.5f); break;
            case "key": p.addCircle(8, 12, 4, Path.Direction.CW); p.moveTo(12, 12); p.lineTo(21, 12); p.moveTo(18, 12); p.lineTo(18, 15.5f); p.moveTo(15, 12); p.lineTo(15, 14.5f); break;
            case "next": p.moveTo(9, 5); p.lineTo(16, 12); p.lineTo(9, 19); break;
            case "pin": p.moveTo(9, 4); p.lineTo(15, 4); p.lineTo(14, 9.5f); p.lineTo(17, 13); p.lineTo(7, 13); p.lineTo(10, 9.5f); p.close(); p.moveTo(12, 13); p.lineTo(12, 20.5f); break;
            case "video": p.addRoundRect(new RectF(3, 6.5f, 15.5f, 17.5f), 2.5f, 2.5f, Path.Direction.CW); p.moveTo(15.5f, 10.5f); p.lineTo(21, 7.5f); p.lineTo(21, 16.5f); p.lineTo(15.5f, 13.5f); break;
            default: p.addCircle(12, 12, 8, Path.Direction.CW);
        }
        c.drawPath(p, line);
        line.setStrokeWidth(sw);
        c.restore();
    }

    private void dot(Canvas c, float x, float y) { c.drawCircle(x, y, 1.9f, fill); }

    @Override public void setAlpha(int a) { line.setAlpha(a); fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { line.setColorFilter(f); fill.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
