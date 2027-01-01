package io.github.jwillhub.mail;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Thin line icons drawn in code, so they stay crisp and match the Manrope weight. */
final class Icon extends View {
    enum Kind { BACK, SEARCH, MENU, REPLY, REPLY_ALL, FORWARD, TRASH, CLIP, CLOSE, UNREAD, REFRESH, PEN }

    private final Kind kind;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    int color = Ui.INK;

    Icon(Context c, Kind k) {
        super(c);
        kind = k;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription(k.name().toLowerCase().replace('_', ' '));
    }

    @Override protected void onDraw(Canvas cv) {
        float l = getPaddingLeft(), t = getPaddingTop();
        float w = getWidth() - l - getPaddingRight(), h = getHeight() - t - getPaddingBottom();
        float s = Math.min(w, h);
        float ox = l + (w - s) / 2, oy = t + (h - s) / 2;
        p.setColor(color);
        p.setStrokeWidth(Math.max(2f, s / 12f));
        path.reset();
        switch (kind) {
            case BACK:
                path.moveTo(ox + s * .62f, oy + s * .18f); path.lineTo(ox + s * .3f, oy + s * .5f); path.lineTo(ox + s * .62f, oy + s * .82f);
                break;
            case CLOSE:
                path.moveTo(ox + s * .22f, oy + s * .22f); path.lineTo(ox + s * .78f, oy + s * .78f);
                path.moveTo(ox + s * .78f, oy + s * .22f); path.lineTo(ox + s * .22f, oy + s * .78f);
                break;
            case SEARCH:
                path.addCircle(ox + s * .44f, oy + s * .44f, s * .27f, Path.Direction.CW);
                path.moveTo(ox + s * .64f, oy + s * .64f); path.lineTo(ox + s * .86f, oy + s * .86f);
                break;
            case MENU:
                for (int i = 0; i < 3; i++) { float y = oy + s * (.28f + i * .22f); path.moveTo(ox + s * .18f, y); path.lineTo(ox + s * .82f, y); }
                break;
            case REPLY:
                arrowBack(ox, oy, s, .34f);
                break;
            case REPLY_ALL:
                arrowBack(ox, oy, s, .42f);
                path.moveTo(ox + s * .3f, oy + s * .22f); path.lineTo(ox + s * .06f, oy + s * .44f); path.lineTo(ox + s * .3f, oy + s * .66f);
                break;
            case FORWARD:
                path.moveTo(ox + s * .58f, oy + s * .22f); path.lineTo(ox + s * .84f, oy + s * .46f); path.lineTo(ox + s * .58f, oy + s * .7f);
                path.moveTo(ox + s * .84f, oy + s * .46f); path.lineTo(ox + s * .4f, oy + s * .46f);
                path.quadTo(ox + s * .16f, oy + s * .46f, ox + s * .16f, oy + s * .8f);
                break;
            case TRASH:
                path.moveTo(ox + s * .18f, oy + s * .28f); path.lineTo(ox + s * .82f, oy + s * .28f);
                path.moveTo(ox + s * .4f, oy + s * .28f); path.lineTo(ox + s * .42f, oy + s * .16f); path.lineTo(ox + s * .58f, oy + s * .16f); path.lineTo(ox + s * .6f, oy + s * .28f);
                path.moveTo(ox + s * .26f, oy + s * .28f); path.lineTo(ox + s * .31f, oy + s * .84f); path.lineTo(ox + s * .69f, oy + s * .84f); path.lineTo(ox + s * .74f, oy + s * .28f);
                break;
            case CLIP:
                path.moveTo(ox + s * .7f, oy + s * .4f);
                path.lineTo(ox + s * .42f, oy + s * .7f);
                path.arcTo(new RectF(ox + s * .24f, oy + s * .58f, ox + s * .44f, oy + s * .78f), 45, 180);
                path.lineTo(ox + s * .62f, oy + s * .26f);
                path.arcTo(new RectF(ox + s * .58f, oy + s * .18f, ox + s * .78f, oy + s * .38f), 225, 180);
                path.lineTo(ox + s * .44f, oy + s * .6f);
                break;
            case UNREAD:
                cv.drawRoundRect(new RectF(ox + s * .14f, oy + s * .26f, ox + s * .86f, oy + s * .76f), s * .08f, s * .08f, p);
                path.moveTo(ox + s * .16f, oy + s * .3f); path.lineTo(ox + s * .5f, oy + s * .54f); path.lineTo(ox + s * .84f, oy + s * .3f);
                break;
            case REFRESH:
                path.addArc(new RectF(ox + s * .2f, oy + s * .2f, ox + s * .8f, oy + s * .8f), -60, 300);
                path.moveTo(ox + s * .72f, oy + s * .1f); path.lineTo(ox + s * .68f, oy + s * .28f); path.lineTo(ox + s * .5f, oy + s * .24f);
                break;
            case PEN:
                path.moveTo(ox + s * .2f, oy + s * .8f); path.lineTo(ox + s * .24f, oy + s * .62f); path.lineTo(ox + s * .66f, oy + s * .2f);
                path.lineTo(ox + s * .8f, oy + s * .34f); path.lineTo(ox + s * .38f, oy + s * .76f); path.close();
                break;
        }
        cv.drawPath(path, p);
    }

    private void arrowBack(float ox, float oy, float s, float x) {
        path.moveTo(ox + s * (x + .06f), oy + s * .22f); path.lineTo(ox + s * (x - .18f), oy + s * .44f); path.lineTo(ox + s * (x + .06f), oy + s * .66f);
        path.moveTo(ox + s * (x - .18f), oy + s * .44f); path.lineTo(ox + s * .6f, oy + s * .44f);
        path.quadTo(ox + s * .84f, oy + s * .44f, ox + s * .84f, oy + s * .8f);
    }
}
