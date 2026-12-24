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
import android.view.VelocityTracker;
import android.view.View;

import java.util.Collections;

/** The thin glowing line on the edge. A swipe in from it, or a tap, opens the panel. */
final class HandleView extends View {
    /** tap opens with the slide; a swipe drags the panel out with the finger */
    interface Open { void tap(); void dragStart(); void drag(float px); void dragEnd(float px, float velocity); }
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Open onOpen;
    boolean right = true; int thick, color, pad, inset;
    private float downX, downY; private long downAt; private boolean fired, dragging;
    private VelocityTracker vt;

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
    int touchWidth() { return thick + inset + Ui.dp(getContext(), 26); }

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
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(e);
        float dx = e.getRawX() - downX; if (right) dx = -dx;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY(); downAt = e.getEventTime(); fired = false; dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && !fired && dx > Ui.dp(getContext(), 6) && dx > Math.abs(e.getRawY() - downY) * 0.8f) {
                    dragging = true; fired = true; onOpen.dragStart();
                }
                if (dragging) onOpen.drag(Math.max(0, dx));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                vt.computeCurrentVelocity(1000);
                float v = vt.getXVelocity(); if (right) v = -v;
                vt.recycle(); vt = null;
                if (dragging) { dragging = false; // if Android takes the swipe over (say, as Back), finish opening once it was clearly pulled
                    boolean taken = e.getActionMasked() == MotionEvent.ACTION_CANCEL && dx > Ui.dp(getContext(), 24);
                    onOpen.dragEnd(Math.max(0, dx), taken ? 9999 : v); }
                else if (e.getActionMasked() == MotionEvent.ACTION_UP && !fired
                        && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < Ui.dp(getContext(), 12)
                        && e.getEventTime() - downAt < 400) { fired = true; performClick(); onOpen.tap(); }
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { return super.performClick(); }
}
