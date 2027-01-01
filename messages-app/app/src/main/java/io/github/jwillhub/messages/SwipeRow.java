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

/**
 * Wraps a row so it can be slid sideways. Sliding left deletes (slides off). Sliding right replies when a
 * reply action is set (springs back), otherwise it deletes too.
 */
final class SwipeRow extends FrameLayout {
    interface OnSwiped { void swiped(); }
    private final View content;
    private final FrameLayout under;
    private final View leftSide, rightSide;
    private ImageView replyBadge;
    private boolean pastTrigger;
    private final int slop;
    private float downX, downY;
    private boolean dragging;
    boolean enabled = true;
    /** a solid color the row takes while it is dragged, so the strip under it doesn't show through */
    int solid;
    private android.graphics.drawable.Drawable restBg;
    OnSwiped onSwiped, onReply;
    private final Theme t;

    SwipeRow(Context c, Theme t, View content, int inset) { this(c, t, content, inset, false); }

    SwipeRow(Context c, Theme t, View content, int inset, boolean canReply) {
        super(c);
        this.t = t; this.content = content;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        under = new FrameLayout(c);
        under.setBackground(Ui.box(t.accent, canReply ? Ui.dp(c, 20) : 0, 0, 0));
        int fg = t.textOn(t.accent);
        leftSide = canReply ? side(c, fg, "reply", "Reply", true) : side(c, fg, "trash", "Delete", true);
        rightSide = side(c, fg, "trash", "Delete", false);
        under.addView(leftSide, Ui.frame(-2, -1, Gravity.START | Gravity.CENTER_VERTICAL));
        under.addView(rightSide, Ui.frame(-2, -1, Gravity.END | Gravity.CENTER_VERTICAL));
        under.setAlpha(0f);
        LayoutParams ul = new LayoutParams(-1, -1);
        ul.topMargin = inset; ul.bottomMargin = inset;
        addView(under, ul);
        if (canReply) {
            // a small round reply mark that grows in beside the balloon, in place of a big colored panel
            replyBadge = new ImageView(c);
            int pad = Ui.dp(c, 7);
            replyBadge.setPadding(pad, pad, pad, pad);
            replyBadge.setImageDrawable(new Icon("reply", t.textOn(t.accent), Ui.dp(c, 2f)));
            replyBadge.setBackground(Ui.box(t.accent, Ui.dp(c, 20), t.ink, Ui.dp(c, 2.5f)));
            replyBadge.setAlpha(0f); replyBadge.setScaleX(.5f); replyBadge.setScaleY(.5f);
            replyBadge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams bl = new LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40), Gravity.START | Gravity.CENTER_VERTICAL);
            bl.leftMargin = Ui.dp(c, 10);
            addView(replyBadge, bl);
        }
        addView(content, new LayoutParams(-1, -2));
    }

    private float trigger() { return Ui.dp(getContext(), 44); }

    /** right drags for a reply: the balloon follows the finger, then resists past a short way */
    private float replyPull(float dx) {
        float max = Ui.dp(getContext(), 80);
        return dx < max ? dx : max + (dx - max) * 0.25f;
    }

    private android.view.VelocityTracker vt;
    private void track(MotionEvent e) {
        if (vt == null) vt = android.view.VelocityTracker.obtain();
        MotionEvent copy = MotionEvent.obtain(e);
        copy.offsetLocation(e.getRawX() - e.getX(), 0); // steady numbers while the row itself moves
        vt.addMovement(copy); copy.recycle();
    }

    private View side(Context c, int fg, String icon, String word, boolean left) {
        LinearLayout s = new LinearLayout(c);
        s.setGravity(Gravity.CENTER_VERTICAL);
        s.setPadding(Ui.dp(c, 20), 0, Ui.dp(c, 20), 0);
        ImageView ic = new ImageView(c);
        ic.setImageDrawable(new Icon(icon, fg, Ui.dp(c, 2.6f)));
        TextView w = Ui.title(c, word, 19, fg);
        w.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), 0);
        if (left) { s.addView(ic, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24))); s.addView(w); }
        else { s.addView(w); s.addView(ic, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24))); }
        return s;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); dragging = false; if (vt != null) vt.clear(); track(e); break;
            case MotionEvent.ACTION_MOVE:
                track(e);
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) > slop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    content.setPressed(false);
                    MotionEvent cn = MotionEvent.obtain(e); cn.setAction(MotionEvent.ACTION_CANCEL); content.dispatchTouchEvent(cn); cn.recycle();
                    return true;
                }
        }
        return false;
    }

    private boolean replying(float dx) { return dx > 0 && onReply != null; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: downX = e.getX(); downY = e.getY(); if (vt != null) vt.clear(); track(e); return true;
            case MotionEvent.ACTION_MOVE: {
                track(e);
                float dx = e.getX() - downX;
                if (!dragging && Math.abs(dx) > slop * 1.5f) {
                    dragging = true; getParent().requestDisallowInterceptTouchEvent(true);
                    if (solid != 0 && restBg == null) { restBg = content.getBackground(); content.setBackgroundColor(solid); }
                }
                if (dragging) {
                    if (replying(dx)) {
                        float pull = replyPull(dx);
                        content.setTranslationX(pull);
                        under.setAlpha(0f);
                        float k = Math.min(1f, pull / trigger());
                        replyBadge.setAlpha(k);
                        boolean past = pull >= trigger();
                        float sc = past ? 1.1f : .5f + .5f * k;
                        replyBadge.setScaleX(sc); replyBadge.setScaleY(sc);
                        if (past && !pastTrigger) performHapticFeedback(android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE);
                        pastTrigger = past;
                    } else {
                        if (replyBadge != null) replyBadge.setAlpha(0f);
                        content.setTranslationX(dx);
                        leftSide.setVisibility(dx > 0 ? VISIBLE : INVISIBLE);
                        rightSide.setVisibility(dx < 0 ? VISIBLE : INVISIBLE);
                        under.setAlpha(Math.min(1f, Math.abs(dx) / (getWidth() * 0.2f)));
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                float dx = content.getTranslationX();
                boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                boolean wasDragging = dragging;
                dragging = false;
                if (replyBadge != null && (dx > 0 || !wasDragging)) {
                    replyBadge.animate().alpha(0f).scaleX(.5f).scaleY(.5f).setDuration(160).start();
                }
                float vx = 0;
                if (vt != null) { track(e); vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); }
                boolean flick = vx > Ui.dp(getContext(), 500) && dx > Ui.dp(getContext(), 20);
                if (wasDragging && up && replying(dx) && (dx >= trigger() || flick)) {
                    pastTrigger = false;
                    content.animate().translationX(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                    onReply.swiped();
                } else if (replying(dx)) {
                    pastTrigger = false;
                    content.animate().translationX(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                } else if (wasDragging && up && !replying(dx) && Math.abs(dx) > getWidth() * 0.33f) {
                    content.animate().translationX(Math.signum(dx) * getWidth()).setDuration(160).withEndAction(() -> { if (onSwiped != null) onSwiped.swiped(); }).start();
                } else {
                    content.animate().translationX(0).setDuration(180).withEndAction(() -> { under.setAlpha(0f); if (restBg != null) { content.setBackground(restBg); restBg = null; } }).start();
                }
                return true;
            }
        }
        return true;
    }
}
