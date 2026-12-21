package io.github.jwillhub.lumen;

import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.view.ContextThemeWrapper;
import androidx.mediarouter.app.MediaRouteButton;
import com.google.android.gms.cast.framework.CastButtonFactory;
import com.google.android.gms.cast.framework.CastContext;
import java.util.ArrayList;
import java.util.List;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.Player;

// Player, part 1: Lumen's own on-screen controls (title, dock, seek bar), the upright remote while
// casting, and showing / hiding the controls. See PlayerBase for how the parts fit together.
abstract class PlayerControls extends PlayerBase {

    void buildControls() {
        // casting: the phone shows the artwork and which TV is playing
        castView = new LinearLayout(this);
        castView.setOrientation(LinearLayout.VERTICAL); castView.setGravity(Gravity.CENTER);
        castView.setBackgroundColor(0xFF050505);
        FrameLayout castWrap = new FrameLayout(this);
        castArtView = new ImageView(this); castArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        castArtView.setClipToOutline(true); castArtView.setBackground(round(0xFF111114, 16, 0x2EFFFFFF));
        castWrap.addView(castArtView, new FrameLayout.LayoutParams(dp(250), dp(140)));
        castView.addView(castWrap, new LinearLayout.LayoutParams(dp(250), dp(140)));
        castTv = text(14, Color.WHITE, "sans-serif"); setCastTv("Your TV");
        LinearLayout.LayoutParams tvl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tvl.topMargin = dp(14);
        castView.addView(castTv, tvl);
        castView.setVisibility(View.GONE);
        castView.setPadding(0, dp(76), 0, dp(104));   // centred in the space between the title and the dock
        root.addView(castView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildRemote();

        // soft shade top and bottom while the controls show, so white text reads on bright scenes
        shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ 0x80000000, 0x00000000, 0x00000000, 0x26000000, 0xB3000000 }));
        shade.setAlpha(0f); shade.setVisibility(View.GONE);
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dim = new View(this); dim.setBackgroundColor(0x61000000); dim.setVisibility(View.GONE);
        dim.setOnClickListener(v -> { if (panel != null) closePanel(); });   // tap outside a panel to close it
        root.addView(dim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // the time you'll land on, large, while dragging the bar
        bigTime = new LinearLayout(this); bigTime.setOrientation(LinearLayout.VERTICAL); bigTime.setGravity(Gravity.CENTER_HORIZONTAL);
        bigT = text(44, Color.WHITE, "sans-serif-thin"); bigT.setLetterSpacing(0.04f); bigT.setFontFeatureSettings("tnum");
        bigD = text(12, 0x99F2F2F2, "sans-serif-light"); bigD.setFontFeatureSettings("tnum");
        bigTime.addView(bigT);
        LinearLayout.LayoutParams bdl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); bdl.topMargin = dp(6);
        bigTime.addView(bigD, bdl);
        bigTime.setVisibility(View.GONE); bigTime.setTranslationY(-dp(30));
        root.addView(bigTime, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // top: show name, the episode under it, and the cast button
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(30), dp(18), dp(28), dp(10));
        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        nameView = text(16, Color.WHITE, "sans-serif"); nameView.setLetterSpacing(0.02f);
        nameView.setSingleLine(true); nameView.setEllipsize(TextUtils.TruncateAt.END); nameView.setShadowLayer(6f, 0f, 1f, 0x99000000);
        nameView.setOnLongClickListener(v -> { statusReadout(); return true; });   // what the player knows about skips and the next episode
        epView = text(12, 0x99F2F2F2, "sans-serif-light"); epView.setLetterSpacing(0.03f);
        epView.setSingleLine(true); epView.setEllipsize(TextUtils.TruncateAt.END); epView.setShadowLayer(6f, 0f, 1f, 0x99000000);
        titles.addView(nameView);
        LinearLayout.LayoutParams evl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); evl.topMargin = dp(4);
        titles.addView(epView, evl);
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        try {
            castCtx = CastContext.getSharedInstance(this);
            castCircle = new FrameLayout(this);
            castCircle.setBackground(glass(true)); castCircle.setElevation(dp(4));
            MediaRouteButton cb = new MediaRouteButton(new ContextThemeWrapper(this, androidx.mediarouter.R.style.Theme_MediaRouter));
            CastButtonFactory.setUpMediaRouteButton(getApplicationContext(), cb);
            cb.setContentDescription("Cast to TV");
            castCircle.addView(cb, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
            bar.addView(castCircle, new LinearLayout.LayoutParams(dp(42), dp(42)));
        } catch (Throwable t) { castCtx = null; }
        bar.setAlpha(0f); bar.setVisibility(View.GONE);
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        setTitles();

        // the dock
        dock = new LinearLayout(this);
        // the play bar on its own across the screen, with the time and the three buttons under it (no glass box)
        dock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout dockRow = new LinearLayout(this); dockRow.setOrientation(LinearLayout.HORIZONTAL); dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dock.setClickable(true);   // taps on the dock's empty parts don't reach the video
        // play / pause sits in the middle of the screen: a see-through glass circle, so the picture shows through
        playIcon = new LumenUi.Icon(LumenUi.PAUSE, true, Color.WHITE, dp(30));
        playBtn = new ImageView(this); playBtn.setImageDrawable(playIcon); playBtn.setScaleType(ImageView.ScaleType.CENTER);
        playBtn.setBackground(glass(true)); playBtn.setContentDescription("Play or pause"); playBtn.setElevation(dp(6));
        playBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); togglePlay(); });
        playBtn.setAlpha(0f); playBtn.setVisibility(View.GONE);
        root.addView(playBtn, new FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER));
        tCur = text(12, 0xC7F2F2F2, "sans-serif-light"); tCur.setFontFeatureSettings("tnum"); tCur.setMinWidth(dp(44));
        tCur.setShadowLayer(6f, 0f, 1f, 0x99000000);
        LinearLayout.LayoutParams tcl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); tcl.leftMargin = dp(6);
        dockRow.addView(tCur, tcl);
        seek = new LumenUi.Seek(this, lc);
        seek.listener = new LumenUi.SeekListener() {
            @Override public void onStart(long at) {
                dragging = true; Player pl = current != null ? current : exo;
                dragFrom = pl != null ? pl.getCurrentPosition() : 0; dragPos = at;
                ui.removeCallbacks(autoHide);
                bigTime.setVisibility(View.VISIBLE); dim.setVisibility(View.VISIBLE);
                fade(playBtn, false);
                updateDrag();
            }
            @Override public void onMove(long at) { dragPos = at; updateDrag(); }
            @Override public void onEnd(long at) {
                dragging = false; Player pl = current != null ? current : exo;
                if (pl != null) pl.seekTo(at);
                bigTime.setVisibility(View.GONE); dim.setVisibility(panel != null ? View.VISIBLE : View.GONE);
                showUi(true);
            }
        };
        rSeek.listener = seek.listener;
        dock.addView(seek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
        dock.addView(dockRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        tRem = text(12, 0xC7F2F2F2, "sans-serif-light"); tRem.setFontFeatureSettings("tnum"); tRem.setMinWidth(dp(50)); tRem.setGravity(Gravity.END);
        // (tRem is kept for the remote's times; the bar shows "18:32 / 48:10" on the left)
        epsBtn = iconButton(LumenUi.EPISODES, false, 40, 21); epsBtn.setContentDescription("All episodes");
        epsBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); openPanel("eps"); });
        gearBtn = iconButton(LumenUi.GEAR, false, 40, 21); gearBtn.setContentDescription("Settings");
        gearBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); openPanel("set"); });
        retBtn = iconButton(LumenUi.EXIT, false, 40, 21); retBtn.setContentDescription("Back to the title page");
        retBtn.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); close(false); });
        for (ImageView b : new ImageView[]{ epsBtn, gearBtn, retBtn }) {
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) b.getLayoutParams(); l.leftMargin = dp(10);
            dockRow.addView(b, l);
        }
        epsBtn.setVisibility(allEps ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        dl.leftMargin = dp(28); dl.rightMargin = dp(24); dl.bottomMargin = dp(8);
        dock.setAlpha(0f); dock.setVisibility(View.GONE);
        root.addView(dock, dl);

        // Settings: Audio, Subtitles, Playback, Lock screen; each opens on its own
        setPanel = new LinearLayout(this); setPanel.setOrientation(LinearLayout.VERTICAL);
        setPanel.setBackground(panelBg()); setPanel.setPadding(dp(10), dp(10), dp(10), dp(10)); setPanel.setElevation(dp(10));
        setPanel.setClickable(true); setPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams spl = new FrameLayout.LayoutParams(dp(340), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        spl.rightMargin = dp(24); spl.bottomMargin = dp(100);
        root.addView(setPanel, spl);

        // All episodes: a row of cards for one season, with buttons to switch season
        epsPanel = new LinearLayout(this); epsPanel.setOrientation(LinearLayout.VERTICAL); epsPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams epl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        epl.bottomMargin = dp(102);
        root.addView(epsPanel, epl);

        // the credits: the video steps back, Up next counts down in a ring
        catcher = new View(this); catcher.setClickable(true); catcher.setVisibility(View.GONE);
        catcher.setOnClickListener(v -> { if (counting) cancelNext(); else endCredits(); });
        root.addView(catcher, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        credCap = text(13, 0xB3F2F2F2, "sans-serif-light"); credCap.setText("Tap the video to keep watching");
        credCap.setVisibility(View.GONE);
        root.addView(credCap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        upCard = new LinearLayout(this); upCard.setOrientation(LinearLayout.HORIZONTAL); upCard.setGravity(Gravity.CENTER_VERTICAL);
        upCard.setBackground(glassR(22)); upCard.setPadding(dp(12), dp(12), dp(14), dp(12)); upCard.setElevation(dp(8)); upCard.setClickable(true);
        upCard.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); goNext(); });
        upThumb = new ImageView(this); upThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        upThumb.setBackground(round(0xFF1A1E26, 12, 0)); upThumb.setClipToOutline(true);
        upCard.addView(upThumb, new LinearLayout.LayoutParams(dp(120), dp(68)));
        LinearLayout upTx = new LinearLayout(this); upTx.setOrientation(LinearLayout.VERTICAL);
        upSmall = text(10, 0x80F2F2F2, "sans-serif-medium"); upSmall.setLetterSpacing(0.16f);
        upName = text(13.5f, Color.WHITE, "sans-serif"); upName.setSingleLine(true); upName.setEllipsize(TextUtils.TruncateAt.END);
        upTx.addView(upSmall);
        LinearLayout.LayoutParams unl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); unl.topMargin = dp(6);
        upTx.addView(upName, unl);
        LinearLayout.LayoutParams utl = new LinearLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT); utl.leftMargin = dp(12); utl.rightMargin = dp(10);
        upCard.addView(upTx, utl);
        upRing = new LumenUi.Ring(this, lc);
        upCard.addView(upRing, new LinearLayout.LayoutParams(dp(44), dp(44)));
        upCard.setVisibility(View.GONE);
        FrameLayout.LayoutParams ucl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        ucl.rightMargin = dp(26); ucl.bottomMargin = dp(26);
        root.addView(upCard, ucl);

        // locked: only a small lock shows; hold it to unlock
        lockUi = new LinearLayout(this); lockUi.setOrientation(LinearLayout.HORIZONTAL); lockUi.setGravity(Gravity.CENTER_VERTICAL);
        TextView lt = text(12, 0xBFF2F2F2, "sans-serif-light"); lt.setText("Locked · hold to unlock"); lt.setShadowLayer(6f, 0f, 1f, 0x99000000);
        lockUi.addView(lt);
        FrameLayout lockBtn = new FrameLayout(this);
        lockBtn.setBackground(glass(true));
        ImageView li = new ImageView(this); li.setImageDrawable(new LumenUi.Icon(LumenUi.LOCK, false, Color.WHITE, dp(19))); li.setScaleType(ImageView.ScaleType.CENTER);
        lockBtn.addView(li, new FrameLayout.LayoutParams(dp(46), dp(46)));
        lockRing = new LumenUi.Ring(this, Color.WHITE); lockRing.track = false;
        lockBtn.addView(lockRing, new FrameLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout.LayoutParams lbl = new LinearLayout.LayoutParams(dp(46), dp(46)); lbl.leftMargin = dp(12);
        lockUi.addView(lockBtn, lbl);
        lockBtn.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { startUnlockHold(); return true; }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { stopUnlockHold(); return true; }
            return true;
        });
        lockUi.setVisibility(View.GONE);
        FrameLayout.LayoutParams lul = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lul.rightMargin = dp(28); lul.topMargin = dp(18);
        root.addView(lockUi, lul);
    }

    View skipButton(boolean fwd) {
        FrameLayout f = new FrameLayout(this);
        ImageView i = new ImageView(this); i.setImageDrawable(new LumenUi.Icon(fwd ? FWD10 : REPLAY10, false, Color.WHITE, dp(40))); i.setScaleType(ImageView.ScaleType.CENTER);
        f.addView(i, new FrameLayout.LayoutParams(dp(60), dp(60)));
        TextView t = text(11, Color.WHITE, "sans-serif-medium"); t.setText("10"); t.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(dp(60), dp(60)); tl.topMargin = dp(3);
        f.addView(t, tl);
        f.setClickable(true); f.setBackground(pressBg()); f.setContentDescription(fwd ? "Forward 10 seconds" : "Back 10 seconds");
        f.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); remoteSkip(fwd ? 1 : -1); });
        return f;
    }
    void remoteSkip(int dir) {
        Player pl = current != null ? current : exo; if (pl == null) return;
        if (casting && pl == exo) { if (castPlayer == null || castPlayer.getMediaItemCount() == 0) return; pl = castPlayer; }   // still sending to the TV
        long dur = playDur(pl), to = pl.getCurrentPosition() + dir * 10_000L;
        if (dur > 0) to = Math.min(to, dur - 1000);
        pl.seekTo(Math.max(0, to)); updateBar();
    }
    View remoteTab(String icon, String label, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER);
        t.setClickable(true); t.setBackground(pressBg()); t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); click.onClick(v); });
        ImageView i = new ImageView(this); i.setImageDrawable(new LumenUi.Icon(icon, false, Color.WHITE, dp(22))); i.setScaleType(ImageView.ScaleType.CENTER);
        t.addView(i, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView l = text(11.5f, 0xB3F2F2F2, "sans-serif"); l.setText(label);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); ll.topMargin = dp(6);
        t.addView(l, ll);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));   // three equal spaces
        return t;
    }
    void buildRemote() {
        remote = new FrameLayout(this); remote.setBackgroundColor(Color.BLACK); remote.setClickable(true); remote.setVisibility(View.GONE);
        // behind everything: the poster blurred and faded, darker toward the bottom so the controls stay clear
        rBg = new ImageView(this); rBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rBg.setScaleX(1.2f); rBg.setScaleY(1.2f);   // so the blur's soft edges sit off screen
        int[] fade;
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            android.graphics.ColorMatrix sat = new android.graphics.ColorMatrix(); sat.setSaturation(1.15f);
            rBg.setRenderEffect(android.graphics.RenderEffect.createChainEffect(
                    android.graphics.RenderEffect.createColorFilterEffect(new android.graphics.ColorMatrixColorFilter(sat)),
                    android.graphics.RenderEffect.createBlurEffect(dp(38), dp(38), android.graphics.Shader.TileMode.CLAMP)));
            fade = new int[]{ 0x80000000, 0x99000000, 0xD1000000 };
        } else {
            fade = new int[]{ 0xC7000000, 0xD9000000, 0xF0000000 };   // no blur before Android 12: only a faint wash of colour
        }
        remote.addView(rBg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View rTint = new View(this);
        rTint.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, fade));
        remote.addView(rTint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(22), dp(24), 0);
        // top: "Casting" and the cast button
        LinearLayout top = new LinearLayout(this); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView cl = text(13, 0xA6F2F2F2, "sans-serif"); cl.setText("Casting");
        top.addView(cl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        try {
            FrameLayout cc = new FrameLayout(this); cc.setBackground(glass(true));
            MediaRouteButton cb = new MediaRouteButton(new ContextThemeWrapper(this, androidx.mediarouter.R.style.Theme_MediaRouter));
            CastButtonFactory.setUpMediaRouteButton(getApplicationContext(), cb);
            cc.addView(cb, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
            top.addView(cc, new LinearLayout.LayoutParams(dp(42), dp(42)));
        } catch (Throwable ignored) {}
        col.addView(top);
        // the art
        rArt = new ImageView(this); rArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rArt.setBackground(round(0xFF0A0A0C, 22, 0x24FFFFFF)); rArt.setClipToOutline(true);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)); al.topMargin = dp(18);
        col.addView(rArt, al);
        rTv = text(13.5f, Color.WHITE, "sans-serif"); rTv.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams rtl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rtl.topMargin = dp(14);
        // (not shown: you already know which TV it's on)
        // title and episode
        rTitle = text(30, Color.WHITE, "sans-serif-light"); rTitle.setShadowLayer(dp(10), 0, dp(1), 0x99000000); rTitle.setMaxLines(2); rTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ttl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); ttl.topMargin = dp(26); ttl.leftMargin = ttl.rightMargin = dp(4);
        col.addView(rTitle, ttl);
        rEp = text(14, 0xBFF2F2F2, "sans-serif"); rEp.setShadowLayer(dp(8), 0, dp(1), 0x99000000); rEp.setMaxLines(2); rEp.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); el.topMargin = dp(8); el.leftMargin = el.rightMargin = dp(4);
        col.addView(rEp, el);
        // the bar and times
        rSeek = new LumenUi.Seek(this, lc);   // its listener is the dock bar's, set once that exists
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)); sl.topMargin = dp(24);
        col.addView(rSeek, sl);
        LinearLayout times = new LinearLayout(this); times.setOrientation(LinearLayout.HORIZONTAL); times.setPadding(dp(4), 0, dp(4), 0);
        rCur = text(12, 0xB3F2F2F2, "sans-serif-light"); rCur.setFontFeatureSettings("tnum");
        rRem = text(12, 0xB3F2F2F2, "sans-serif-light"); rRem.setFontFeatureSettings("tnum"); rRem.setGravity(Gravity.END);
        times.addView(rCur, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(rRem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(times);
        // play/pause with the 10-second skips
        LinearLayout ctl = new LinearLayout(this); ctl.setOrientation(LinearLayout.HORIZONTAL); ctl.setGravity(Gravity.CENTER);
        ctl.addView(skipButton(false));
        rPlayIcon = new LumenUi.Icon(LumenUi.PAUSE, true, Color.WHITE, dp(30));
        ImageView pb = new ImageView(this); pb.setImageDrawable(rPlayIcon); pb.setScaleType(ImageView.ScaleType.CENTER);
        pb.setBackground(glass(true)); pb.setClickable(true); pb.setContentDescription("Play or pause");
        pb.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); togglePlay(); });
        LinearLayout.LayoutParams pbl = new LinearLayout.LayoutParams(dp(88), dp(88)); pbl.leftMargin = pbl.rightMargin = dp(36);
        ctl.addView(pb, pbl);
        ctl.addView(skipButton(true));
        LinearLayout.LayoutParams cll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); cll.topMargin = dp(34);
        col.addView(ctl, cll);
        remote.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // the bottom bar: Episodes, Settings, Return in three equal spaces
        LinearLayout rd = new LinearLayout(this); rd.setOrientation(LinearLayout.HORIZONTAL);
        rd.setBackground(glassR(26)); rd.setClickable(true);
        View eps = remoteTab(LumenUi.EPISODES, "Episodes", v -> openPanel("eps"));
        rEpsBtn = null;
        rd.addView(eps);
        rd.addView(remoteTab(LumenUi.GEAR, "Settings", v -> openPanel("set")));
        rd.addView(remoteTab(LumenUi.EXIT, "Return", v -> close(false)));
        eps.setVisibility(allEps ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams rdl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72), Gravity.BOTTOM);
        rdl.leftMargin = rdl.rightMargin = dp(22); rdl.bottomMargin = dp(30);
        remote.addView(rd, rdl);
        root.addView(remote, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
    void fillRemote() {
        if (remote == null) return;
        rTitle.setText(curS > 0 && !show.isEmpty() ? show : fullTitle);
        rEp.setText(curS > 0 ? "S" + curS + " \u00b7 E" + curE + (castSub.isEmpty() ? "" : " \u2014 " + castSub) : castSub);
        rEp.setVisibility(rEp.getText().length() > 0 ? View.VISIBLE : View.GONE);
        rArt.setImageDrawable(null); rBg.setImageDrawable(null);
        String art = tvArt.isEmpty() ? castArt : tvArt;
        loadImage(art, rArt);
        loadImage(art, rBg);
        rTv.setText(castTv.getText());
    }
    // upright remote while casting, back to landscape after; the panels become sheets from the bottom
    void setRemote(boolean on) {
        if (remote == null || remoteOn == on) return;
        remoteOn = on;
        closePanel();
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        if (on) fillRemote();
        fade(remote, on);
        FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) setPanel.getLayoutParams();
        sp.width = on ? ViewGroup.LayoutParams.MATCH_PARENT : dp(340);
        sp.gravity = on ? Gravity.BOTTOM : Gravity.BOTTOM | Gravity.END;
        sp.leftMargin = on ? dp(12) : 0; sp.rightMargin = on ? dp(12) : dp(24); sp.bottomMargin = on ? dp(12) : dp(100);
        setPanel.setLayoutParams(sp);
        FrameLayout.LayoutParams ep = (FrameLayout.LayoutParams) epsPanel.getLayoutParams();
        ep.bottomMargin = on ? dp(12) : dp(102); ep.leftMargin = ep.rightMargin = on ? dp(12) : 0;
        epsPanel.setLayoutParams(ep);
        epsPanel.setBackground(on ? panelBg() : null);
        showUi(true);
    }

    void setCastTv(String name) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("Playing on ");
        b.setSpan(new android.text.style.ForegroundColorSpan(0x99F2F2F2), 0, b.length(), 0);
        b.append(name == null || name.isEmpty() ? "your TV" : name);
        castTv.setText(b);
        if (rTv != null) rTv.setText(b);
    }

    void setTitles() {
        if (curS > 0 && !show.isEmpty()) {
            nameView.setText(show);
            epView.setText("S" + curS + " · E" + curE + (castSub.isEmpty() ? "" : "  —  " + castSub));
        } else {
            nameView.setText(fullTitle);
            epView.setText(castSub);
        }
        epView.setVisibility(epView.getText().length() > 0 ? View.VISIBLE : View.GONE);
    }
    void showUi(boolean on) {
        if (remoteOn) {
            fade(bar, false); fade(dock, false); fade(shade, false); fade(castView, false); fade(playBtn, false);
            ui.removeCallbacks(autoHide); uiShown = false;
            skipBtn.animate().translationY(-dp(116)).setDuration(ms(250)).start();
            updateBar();
            return;
        }
        if (locked || isPip() || creditsOn) on = false;
        uiShown = on;
        boolean castOn = casting && !locked && !isPip();
        fade(bar, (on && panel == null) || (castOn && panel == null));
        fade(dock, on || panel != null || castOn);
        fade(shade, on || castOn);
        fade(playBtn, (on || castOn) && panel == null && !dragging && !locked);
        ui.removeCallbacks(autoHide);
        Player pl = current != null ? current : exo;
        if (on && panel == null && !dragging && !casting && pl != null && pl.getPlayWhenReady()) ui.postDelayed(autoHide, 3500);
        boolean dockUp = on || panel != null || castOn;
        skipBtn.animate().translationY(dockUp ? -dp(80) : 0).setDuration(ms(250)).start();
        if (dockUp) updateBar();
    }

    void togglePlay() {
        Player pl = current != null ? current : exo; if (pl == null) return;
        if (pl.getPlaybackState() == Player.STATE_ENDED) pl.seekTo(0);
        pl.setPlayWhenReady(!pl.getPlayWhenReady());
        updateBar();
        showUi(true);
    }
    void updateBar() {
        Player pl = current != null ? current : exo; if (pl == null) return;
        long dur = playDur(pl);
        long pos = dragging ? dragPos : pl.getCurrentPosition();
        if (casting && !dragging && pos <= 0 && castGood > 0) pos = castGood;
        List<long[]> marks = new ArrayList<>();
        if (pl == exo) for (long[] s : segs) marks.add(new long[]{ s[0], s[1] });
        seek.set(pos, pl.getBufferedPosition(), dur, marks);
        tCur.setText(dur > 0 ? clock(pos) + "  /  " + clock(dur) : clock(pos));
        tRem.setText(dur > 0 ? "−" + clock(dur - pos) : "");
        boolean playing = pl.getPlayWhenReady() && pl.getPlaybackState() != Player.STATE_ENDED;
        playIcon.set(playing ? LumenUi.PAUSE : LumenUi.PLAY, true);
        if (remoteOn) {
            rSeek.set(pos, pl.getBufferedPosition(), dur, marks);
            rCur.setText(clock(pos)); rRem.setText(dur > 0 ? "\u2212" + clock(dur - pos) : "");
            rPlayIcon.set(playing ? LumenUi.PAUSE : LumenUi.PLAY, true);
        }
    }
    void updateDrag() {
        bigT.setText(clock(dragPos));
        long d = dragPos - dragFrom;
        bigD.setText((d >= 0 ? "+" : "−") + clock(Math.abs(d)));
        updateBar();
    }
}
