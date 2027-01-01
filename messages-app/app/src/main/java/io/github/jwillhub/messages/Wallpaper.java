package io.github.jwillhub.messages;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.io.File;

/** What sits behind a chat: the see-through card, fine dots, or a dimmed photo. */
final class Wallpaper extends Drawable {
    private final int kind, panel, ink, dim;
    private final float dot;
    private Bitmap photo;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    static File file(Context c) { return new File(c.getFilesDir(), "wallpaper.jpg"); }

    Wallpaper(Context c, Theme t) {
        kind = Extras.wallKind(c); panel = t.panel; ink = t.ink; dim = Extras.wallDim(c);
        dot = Ui.dp(c, 1);
        if (kind == 2 && file(c).exists()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true; BitmapFactory.decodeFile(file(c).getPath(), o);
            int s = 1; while (o.outWidth / s > 1600 || o.outHeight / s > 2400) s *= 2;
            o = new BitmapFactory.Options(); o.inSampleSize = s;
            photo = BitmapFactory.decodeFile(file(c).getPath(), o);
        }
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.drawColor(kind == 2 && photo != null ? panel : Ui.withAlpha(panel, 0xC4));
        if (kind == 1) {
            // a fine grid of dots that grow toward the bottom-right corner
            float step = dot * 14;
            paint.setColor(Ui.withAlpha(ink, 0x1C));
            int row = 0;
            for (float y = b.top; y < b.bottom + step; y += step, row++) {
                float off = (row % 2) * step / 2;
                for (float x = b.left - step + off; x < b.right + step; x += step) {
                    float t = ((x - b.left) / Math.max(1, b.width()) + (y - b.top) / Math.max(1, b.height())) / 2f;
                    float r = dot * (0.5f + 1.1f * Math.max(0, Math.min(1, t)));
                    c.drawCircle(x, y, r, paint);
                }
            }
        } else if (kind == 2 && photo != null) {
            float sx = b.width() / (float) photo.getWidth(), sy = b.height() / (float) photo.getHeight(), s = Math.max(sx, sy);
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate(b.left + (b.width() - photo.getWidth() * s) / 2f, b.top + (b.height() - photo.getHeight() * s) / 2f);
            c.save(); c.clipRect(b);
            c.drawBitmap(photo, m, paint);
            c.restore();
            c.drawColor(Ui.withAlpha(panel, Math.round(255 * dim / 100f)));
        }
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
