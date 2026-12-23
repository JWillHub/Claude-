package io.github.jwillhub.edgepanel;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.Collections;

/** The thin glowing line on the edge. A swipe in from it, or a tap, opens the panel. */
final class HandleView extends View {
    interface Open { void open(); }
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Open onOpen;
    boolean right = true; int thick, color, pad, inset;
    private float downX, downY; private long downAt; private boolean fired;

    HandleView(Context c, Open onOpen) {
        super(c);
        this.onOpen = onOpen;
        setLayerType(LAYER_TYPE_SOFTWARE, null); // the glow needs a blur filter
        setContentDescription("Open edge panel");
        pad = Ui.dp(c, 14); inset = Ui.dp(c, 3);
    }

    void style(boolean right, int thickDp, int color, int opacity) {
        this.right = right; this.thick = Ui.dp(getContext(), thickDp); this.color = color;
        glow.setColor(Ui.withAlpha(color, 0xC0));
        glow.setMaskFilter(new BlurMaskFilter(Ui.dp(getContext(), 9), BlurMaskFilter.Blur.NORMAL));
        setAlpha(opacity / 100f);
        requestLayout(); invalidate();
    }

    /** width of the window: the line plus room to put a thumb on it */
    int touchWidth() { return thick + inset + Ui.dp(getContext(), 22); }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float left = right ? w - inset - thick : inset;
        r.set(left, pad, left + thick, h - pad);
        cv.drawRoundRect(r, thick, thick, glow);
        bar.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xFFFFFFFF, color, Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, thick / 2f, thick / 2f, bar);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int ri, int b) {
        super.onLayout(changed, l, t, ri, b);
        // ask Android not to treat a swipe here as the Back gesture
        setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, ri - l, b - t)));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY(); downAt = e.getEventTime(); fired = false; return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - downX; if (right) dx = -dx;
                if (!fired && dx > Ui.dp(getContext(), 16) && dx > Math.abs(e.getRawY() - downY)) { fired = true; onOpen.open(); }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (!fired && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < Ui.dp(getContext(), 12)
                        && e.getEventTime() - downAt < 400) { fired = true; performClick(); onOpen.open(); }
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { return super.performClick(); }
}
