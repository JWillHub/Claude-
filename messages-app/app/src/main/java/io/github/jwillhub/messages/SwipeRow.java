package io.github.jwillhub.messages;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Wraps a row so it can be slid sideways off the screen to delete it. A red-ink "DELETE" shows underneath. */
final class SwipeRow extends FrameLayout {
    interface OnSwiped { void swiped(); }
    private final View content;
    private final LinearLayout under;
    private final int slop;
    private float downX, downY;
    private boolean dragging;
    boolean enabled = true;
    OnSwiped onSwiped;

    SwipeRow(Context c, Theme t, View content, int inset) {
        super(c);
        this.content = content;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        under = new LinearLayout(c);
        under.setGravity(Gravity.CENTER_VERTICAL);
        under.setPadding(Ui.dp(c, 22), 0, Ui.dp(c, 22), 0);
        under.setBackground(Ui.box(t.accent, Ui.dp(c, 16), t.ink, Ui.dp(c, 3)));
        int fg = t.textOn(t.accent);
        under.addView(side(c, fg, true));
        under.addView(new View(c), Ui.weight());
        under.addView(side(c, fg, false));
        under.setAlpha(0f);
        LayoutParams ul = new LayoutParams(-1, -1);
        ul.topMargin = inset; ul.bottomMargin = inset;
        addView(under, ul);
        addView(content, new LayoutParams(-1, -2));
    }

    private View side(Context c, int fg, boolean left) {
        LinearLayout s = new LinearLayout(c);
        s.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(c);
        ic.setImageDrawable(new Icon("trash", fg, Ui.dp(c, 2.6f)));
        TextView w = Ui.title(c, "DELETE", 20, fg);
        w.setPadding(Ui.dp(c, 8), Ui.dp(c, 2), Ui.dp(c, 8), 0);
        if (left) { s.addView(ic, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24))); s.addView(w); }
        else { s.addView(w); s.addView(ic, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24))); }
        return s;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); dragging = false; break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) > slop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.8f) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    content.setPressed(false);
                    cancelChildren(e);
                    return true;
                }
        }
        return false;
    }

    private void cancelChildren(MotionEvent e) {
        MotionEvent c = MotionEvent.obtain(e);
        c.setAction(MotionEvent.ACTION_CANCEL);
        content.dispatchTouchEvent(c);
        c.recycle();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                if (!dragging && Math.abs(dx) > slop * 1.5f) { dragging = true; getParent().requestDisallowInterceptTouchEvent(true); }
                if (dragging) {
                    content.setTranslationX(dx);
                    under.setAlpha(Math.min(1f, Math.abs(dx) / (getWidth() * 0.25f)));
                }
                return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                float dx = content.getTranslationX();
                boolean go = dragging && e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(dx) > getWidth() * 0.33f;
                dragging = false;
                if (go) {
                    content.animate().translationX(Math.signum(dx) * getWidth()).setDuration(160).withEndAction(() -> { if (onSwiped != null) onSwiped.swiped(); }).start();
                } else {
                    content.animate().translationX(0).setDuration(180).withEndAction(() -> under.setAlpha(0f)).start();
                }
                return true;
            }
        }
        return true;
    }
}
