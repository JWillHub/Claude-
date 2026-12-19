package io.github.jwillhub.lumen;

import android.graphics.Color;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;

// Player, part 2: the panels the dock opens (Settings, audio and subtitle tracks, All episodes),
// episode pictures, the credits / Up next card, and the lock. See PlayerBase for how the parts fit together.
abstract class PlayerPanels extends PlayerControls {

    // ---- the panels the dock opens ----
    void openPanel(String p) {
        if (p != null && p.equals(panel)) p = null;
        panel = p;
        setPanel.setVisibility(View.GONE); epsPanel.setVisibility(View.GONE);
        if ("set".equals(p)) { setView = "menu"; renderSet(); fade(setPanel, true); }
        if ("eps".equals(p)) {
            epSeason = curS; renderEps(); fade(epsPanel, true);
            if (!remoteOn) { epsPanel.setTranslationY(dp(22)); epsPanel.animate().translationY(0f).setDuration(ms(280)).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start(); }
        }
        epsBtn.setBackground("eps".equals(p) ? activeBg() : null);
        gearBtn.setBackground("set".equals(p) ? activeBg() : null);
        dim.setVisibility(p != null ? View.VISIBLE : View.GONE);
        if (p != null) fade(skipBtn, false);
        if (casting) { browseX = -1f; if ("eps".equals(p)) castBrowse(); else castMsg("browseEnd", null, null); }
        showUi(true);
    }
    void closePanel() { if (panel != null) openPanel(null); }

    // one row in Settings: icon, name, what it's set to, and an arrow
    View setRow(String icon, String label, String value, boolean chevron, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), 0, dp(10), 0);
        r.setBackground(pressBg()); r.setClickable(true); r.setOnClickListener(click);
        ImageView i = new ImageView(this); i.setImageDrawable(new LumenUi.Icon(icon, false, 0xE6FFFFFF, dp(19))); i.setScaleType(ImageView.ScaleType.CENTER);
        r.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView t = text(14, Color.WHITE, "sans-serif"); t.setText(label);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.leftMargin = dp(12);
        r.addView(t, tl);
        TextView v = text(12, 0x80F2F2F2, "sans-serif-light"); v.setText(value); v.setGravity(Gravity.END);
        v.setSingleLine(true); v.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); vl.leftMargin = dp(12); vl.rightMargin = dp(6);
        r.addView(v, vl);
        if (chevron) {
            ImageView c = new ImageView(this); c.setImageDrawable(new LumenUi.Icon(LumenUi.CHEVRON, false, 0x80FFFFFF, dp(14))); c.setScaleType(ImageView.ScaleType.CENTER);
            r.addView(c, new LinearLayout.LayoutParams(dp(16), dp(16)));
        }
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return r;
    }
    View setHeader(String title) {
        LinearLayout h = new LinearLayout(this); h.setOrientation(LinearLayout.HORIZONTAL); h.setGravity(Gravity.CENTER_VERTICAL);
        ImageView b = iconButton(LumenUi.BACK, false, 36, 17); b.setBackground(pressBg()); b.setContentDescription("Back");
        b.setOnClickListener(v -> { setView = "menu"; renderSet(); });
        h.addView(b);
        TextView t = text(14.5f, Color.WHITE, "sans-serif"); t.setText(title);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.leftMargin = dp(6);
        h.addView(t, tl);
        h.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        return h;
    }
    TextView caption(String s) {
        TextView t = text(10.5f, 0x6BF2F2F2, "sans-serif-medium"); t.setText(s.toUpperCase(java.util.Locale.US)); t.setLetterSpacing(0.14f);
        t.setPadding(dp(12), dp(12), 0, dp(7));
        return t;
    }
    // a choice in a list: a small dot that lights up, the name, and a detail on the right
    View option(String name, String info, boolean on, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), 0, dp(12), 0); r.setClickable(true); r.setOnClickListener(click);
        r.setBackground(on ? round(0x14FFFFFF, 12, 0) : pressBg());
        View dot = new View(this);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        if (on) g.setColor(lc); else { g.setColor(0); g.setStroke(Math.max(1, dp(1)), 0x59FFFFFF); }
        dot.setBackground(g);
        r.addView(dot, new LinearLayout.LayoutParams(dp(7), dp(7)));
        TextView t = text(13.5f, on ? Color.WHITE : 0xB8F2F2F2, on ? "sans-serif" : "sans-serif-light"); t.setText(name);
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); tl.leftMargin = dp(12);
        r.addView(t, tl);
        if (info != null && !info.isEmpty()) { TextView i = text(11, 0x66F2F2F2, "sans-serif-light"); i.setText(info); r.addView(i); }
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        return r;
    }
    // a row of side-by-side choices (subtitle size, speed, picture)
    View segments(String[] labels, int on, Pick pick) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL);
        r.setBackground(round(0x0FFFFFFF, 999, 0x1AFFFFFF)); r.setPadding(dp(3), dp(3), dp(3), dp(3));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = text(12, i == on ? Color.WHITE : 0x99F2F2F2, i == on ? "sans-serif-medium" : "sans-serif-light");
            t.setText(labels[i]); t.setGravity(Gravity.CENTER); t.setClickable(true);
            if (i == on) t.setBackground(round(0x24FFFFFF, 999, 0)); else t.setBackground(null);
            t.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); pick.at(k); });
            r.addView(t, new LinearLayout.LayoutParams(0, dp(32), 1f));
        }
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.leftMargin = dp(8); l.rightMargin = dp(8);
        r.setLayoutParams(l);
        return r;
    }
    View toggle(String label, boolean on, Runnable flip) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), 0, dp(12), 0); r.setClickable(true); r.setBackground(pressBg());
        r.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); flip.run(); renderSet(); });
        TextView t = text(13.5f, 0xD9F2F2F2, "sans-serif-light"); t.setText(label);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout sw = new FrameLayout(this);
        sw.setBackground(round(on ? 0xD9FFFFFF : 0x1FFFFFFF, 999, on ? 0 : 0x33FFFFFF));
        View knob = new View(this);
        GradientDrawable k = new GradientDrawable(); k.setShape(GradientDrawable.OVAL); k.setColor(on ? 0xFF000000 : 0x99FFFFFF);
        knob.setBackground(k);
        FrameLayout.LayoutParams kl = new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START));
        kl.leftMargin = kl.rightMargin = dp(3);
        sw.addView(knob, kl);
        r.addView(sw, new LinearLayout.LayoutParams(dp(36), dp(20)));
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        return r;
    }

    void renderSet() {
        if (setPanel == null) return;
        setPanel.removeAllViews();
        int maxList = Math.max(dp(120), root.getHeight() - dp(100) - dp(130));
        if ("audio".equals(setView)) {
            setPanel.addView(setHeader("Audio"));
            LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
            List<Tk> au = tracksOf(C.TRACK_TYPE_AUDIO);
            if (au.isEmpty()) list.addView(option("Not available yet", "", false, v -> {}));
            for (Tk t : au) list.addView(option(t.name, t.info, t.sel, v -> pickTrack(t)));
            LumenUi.MaxScroll sc = new LumenUi.MaxScroll(this, maxList); sc.addView(list);
            setPanel.addView(sc);
        } else if ("subs".equals(setView)) {
            setPanel.addView(setHeader("Subtitles"));
            LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
            List<Tk> tx = tracksOf(C.TRACK_TYPE_TEXT);
            boolean any = false; for (Tk t : tx) any |= t.sel;
            list.addView(option("Off", "", !any, v -> subsOff()));
            for (Tk t : tx) list.addView(option(t.name, t.info, t.sel, v -> pickTrack(t)));
            LumenUi.MaxScroll sc = new LumenUi.MaxScroll(this, Math.max(dp(80), maxList - dp(70))); sc.addView(list);
            setPanel.addView(sc);
            setPanel.addView(caption("Size"));
            String[] keys = { "s", "m", "l", "xl" };
            int on = java.util.Arrays.asList(keys).indexOf(subSize.isEmpty() ? "m" : subSize); if (on < 0) on = 1;
            setPanel.addView(segments(new String[]{ "S", "M", "L", "XL" }, on, k -> { subSize = keys[k]; styleSubtitles(subSize, subStyle); renderSet(); castMsg("subsize", "size", subSize); tvToast("Subtitle size: " + new String[]{ "S", "M", "L", "XL" }[k]); }));
            addGap(4);
            setPanel.addView(toggle("Show on the TV when casting", tvSubs, () -> { tvSubs = !tvSubs; prefs.edit().putBoolean("tvSubs", tvSubs).apply(); tvToast(tvSubs ? "Subtitles on the TV: on" : "Subtitles on the TV: off"); }));
        } else if ("play".equals(setView)) {
            setPanel.addView(setHeader("Playback"));
            setPanel.addView(caption("Speed"));
            final float[] rates = { 0.75f, 1f, 1.25f, 1.5f, 2f };
            int ri = 1; for (int i = 0; i < rates.length; i++) if (Math.abs(rates[i] - rate) < 0.01f) ri = i;
            setPanel.addView(segments(new String[]{ "0.75×", "1×", "1.25×", "1.5×", "2×" }, ri, k -> { rate = rates[k]; if (exo != null) exo.setPlaybackSpeed(rate); if (casting && castPlayer != null) try { castPlayer.setPlaybackSpeed(rate); } catch (Exception ignored) {} renderSet(); tvToast("Speed: " + new String[]{ "0.75×", "1×", "1.25×", "1.5×", "2×" }[k]); }));
            setPanel.addView(caption("Picture"));
            setPanel.addView(segments(new String[]{ "Fit", "Fill", "Zoom" }, picMode, k -> { picMode = k; applyPic(); renderSet(); }));
            addGap(6);
            setPanel.addView(toggle("Auto-play next episode", autoplay, () -> { autoplay = !autoplay; tvToast("Auto-play next episode: " + (autoplay ? "on" : "off")); }));
            setPanel.addView(toggle("Skip intros automatically", autoSkip, () -> { autoSkip = !autoSkip; tvToast("Skip intros automatically: " + (autoSkip ? "on" : "off")); }));
        } else {
            Tk a = null, t = null;
            for (Tk k : tracksOf(C.TRACK_TYPE_AUDIO)) if (k.sel) a = k;
            for (Tk k : tracksOf(C.TRACK_TYPE_TEXT)) if (k.sel) t = k;
            setPanel.addView(setRow(LumenUi.AUDIO, "Audio", a == null ? "" : a.name + (a.info.isEmpty() ? "" : " · " + a.info), true, v -> { setView = "audio"; renderSet(); }));
            setPanel.addView(setRow(LumenUi.SUBS, "Subtitles", t == null ? "Off" : t.name + (t.info.isEmpty() ? "" : " " + t.info), true, v -> { setView = "subs"; renderSet(); }));
            String sp = (rate == (int) rate ? String.valueOf((int) rate) : String.valueOf(rate)) + "× · " + new String[]{ "Fit", "Fill", "Zoom" }[picMode];
            setPanel.addView(setRow(LumenUi.CLOCK, "Playback", sp, true, v -> { setView = "play"; renderSet(); }));
            if (casting && !castTries.isEmpty())
                setPanel.addView(setRow(LumenUi.CAST, "Picture or sound wrong?", castTries.size() > 1 ? "Try another way (" + (castTry % castTries.size() + 1) + "/" + castTries.size() + ")" : "Send again", false, v -> { closePanel(); castManual(); }));
            if (!remoteOn) setPanel.addView(setRow(LumenUi.LOCK, "Lock screen", "", false, v -> lockNow()));
        }
    }
    void addGap(int dpH) { View g = new View(this); setPanel.addView(g, new LinearLayout.LayoutParams(1, dp(dpH))); }

    void applyPic() {
        view.setResizeMode(picMode == 0 ? androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT : androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        View cf = view.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if (cf != null) { float s = picMode == 2 ? 1.15f : 1f; cf.setScaleX(s); cf.setScaleY(s); }
    }
    List<Tk> tracksOf(int type) {
        List<Tk> out = new ArrayList<>();
        if (exo == null) return out;
        int n = 0;
        for (Tracks.Group g : exo.getCurrentTracks().getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                Tk t = new Tk(); t.g = g; t.i = i; t.type = type; t.sel = g.isTrackSelected(i); n++;
                String lang = langName(f.language);
                t.name = !lang.isEmpty() ? lang : f.label != null && !f.label.isEmpty() ? f.label : (type == C.TRACK_TYPE_AUDIO ? "Audio " : "Subtitles ") + n;
                if (type == C.TRACK_TYPE_AUDIO) {
                    String codec = codecName(f.sampleMimeType), ch = f.channelCount == 8 ? "7.1" : f.channelCount == 6 ? "5.1" : f.channelCount == 2 ? "2.0" : f.channelCount == 1 ? "Mono" : f.channelCount > 0 ? f.channelCount + "ch" : "";
                    t.info = (codec + " " + ch).trim();
                    if (f.label != null && f.label.toLowerCase(java.util.Locale.US).contains("comment")) t.name = "Commentary";
                } else {
                    if ((f.selectionFlags & C.SELECTION_FLAG_FORCED) != 0) t.info = "Forced";
                    else if ((f.roleFlags & (C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND | C.ROLE_FLAG_TRANSCRIBES_DIALOG)) != 0) t.info = "SDH";
                    else if (f.label != null && !f.label.isEmpty() && !f.label.equalsIgnoreCase(t.name)) t.info = f.label.length() > 16 ? f.label.substring(0, 16) : f.label;
                }
                out.add(t);
            }
        }
        return out;
    }
    void pickTrack(Tk t) {
        if (exo == null) return;
        TrackSelectionParameters.Builder b = exo.getTrackSelectionParameters().buildUpon()
            .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(t.g.getMediaTrackGroup(), t.i));
        if (t.type == C.TRACK_TYPE_TEXT) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false);
        exo.setTrackSelectionParameters(b.build());
        if (t.type == C.TRACK_TYPE_AUDIO && casting) {
            Format f = t.g.getTrackFormat(t.i);
            castLang = f.language == null ? "" : f.language;
            try { castSend(new JSONObject().put("type", "audio").put("lang", castLang).put("lang3", lang3(castLang)).put("name", t.name)); } catch (Exception ignored) {}
            if (castWay.equals("file") || castWay.equals("live")) {
                show("Switching the TV to " + t.name + "\u2026", -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                ui.postDelayed(() -> { castLangInfo(); castNotFirst = true; long p = castPlayer != null ? castPlayer.getCurrentPosition() : 0; if (p > 0) castGood = p;
                    bg.execute(() -> { final List<String[]> tries = castSources(); ui.post(() -> { if (!casting || castPlayer == null) return; castTries.clear(); castTries.addAll(tries); castTry = 0; sendCast(); }); }); }, 300);
            } else show("Audio on the TV: " + t.name, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        }
        else if (t.type == C.TRACK_TYPE_AUDIO) show(t.name + (t.info.isEmpty() ? "" : " \u00b7 " + t.info), -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        else { lastSub = null; tvToast("Subtitles: " + t.name + (t.info.isEmpty() ? "" : " " + t.info)); }
        ui.postDelayed(this::renderSet, 150);
    }
    void subsOff() {
        if (exo == null) return;
        exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
        tvToast("Subtitles off");
        ui.postDelayed(this::renderSet, 150);
    }

    // ---- All episodes ----
    void renderEps() {
        epsPanel.setClickable(remoteOn);
        if (remoteOn) { renderEpsList(); return; }
        epsPanel.removeAllViews();
        epsPanel.setPadding(0, 0, 0, 0);
        if (queue == null || queue.length() == 0) return;
        List<Integer> seasons = new ArrayList<>();
        for (int i = 0; i < queue.length(); i++) { int s = queue.optJSONObject(i) == null ? 0 : queue.optJSONObject(i).optInt("s", 0); if (!seasons.contains(s)) seasons.add(s); }
        if (!seasons.contains(epSeason) && !seasons.isEmpty()) epSeason = seasons.get(0);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(30), 0, dp(24), dp(12));
        TextView st = text(14.5f, Color.WHITE, "sans-serif"); st.setText("Season " + epSeason); st.setShadowLayer(6f, 0f, 1f, 0x99000000);
        head.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (seasons.size() > 1) {
            android.widget.HorizontalScrollView chipsScroll = new android.widget.HorizontalScrollView(this);
            chipsScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this); chips.setOrientation(LinearLayout.HORIZONTAL);
            for (int s : seasons) {
                TextView c = text(11.5f, s == epSeason ? Color.WHITE : 0x99F2F2F2, s == epSeason ? "sans-serif-medium" : "sans-serif-light");
                c.setText("Season " + s); c.setGravity(Gravity.CENTER); c.setPadding(dp(13), 0, dp(13), 0);
                c.setBackground(round(s == epSeason ? 0x24FFFFFF : 0x40000000, 999, s == epSeason ? 0x40FFFFFF : 0x26FFFFFF));
                c.setOnClickListener(v -> { if (s != epSeason) switchSeason(s, seasons.indexOf(s) > seasons.indexOf(epSeason)); });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)); cl.leftMargin = dp(6);
                chips.addView(c, cl);
            }
            chipsScroll.addView(chips);
            head.addView(chipsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        epsPanel.addView(head);
        final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false); hs.setPadding(dp(30), 0, dp(30), 0);
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        int nextIdx = hasNext() ? qIndex + 1 : -1, curCard = -1, n = 0;
        long dur = exo != null && exo.getDuration() != C.TIME_UNSET ? exo.getDuration() : 0, pos = exo != null ? exo.getCurrentPosition() : 0;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject e = queue.optJSONObject(i); if (e == null || e.optInt("s", 0) != epSeason) continue;
            final int idx = i; boolean cur = i == qIndex;
            if (cur) curCard = n; n++;
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setClickable(true); card.setTag(idx);
            card.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); if (idx == qIndex) closePanel(); else goTo(idx, false); });
            FrameLayout th = new FrameLayout(this);
            th.setBackground(round(0xFF1A1E26, 14, cur ? 0xBFFFFFFF : 0x1FFFFFFF)); th.setClipToOutline(true);
            ImageView im = new ImageView(this); im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.addView(im, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            loadImage(e.optString("still", ""), im);
            if (cur && dur > 0) {
                View track = new View(this); track.setBackground(round(0x40FFFFFF, 2, 0));
                FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM); tl.setMargins(dp(8), 0, dp(8), dp(7));
                th.addView(track, tl);
                View fill = new View(this); fill.setBackground(round(lc, 2, 0));
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams((int) ((dp(200) - dp(16)) * Math.min(1f, pos / (float) dur)), dp(2), Gravity.BOTTOM | Gravity.START); fl.setMargins(dp(8), 0, 0, dp(7));
                th.addView(fill, fl);
            } else {
                String badge = e.optBoolean("w", false) ? "✓" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
                if (!badge.isEmpty()) {
                    TextView b = text(10, 0xD9FFFFFF, "sans-serif-medium"); b.setText(badge); b.setPadding(dp(7), dp(2), dp(7), dp(3));
                    b.setBackground(round(0x73000000, 999, 0));
                    FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END); bl.setMargins(0, dp(7), dp(8), 0);
                    th.addView(b, bl);
                }
            }
            card.addView(th, new LinearLayout.LayoutParams(dp(200), dp(112)));
            String nm = e.optString("name", ""); if (nm.isEmpty()) nm = "Episode " + e.optInt("e");
            TextView t1 = text(12.5f, Color.WHITE, "sans-serif"); t1.setText(e.optInt("e") + " · " + nm);
            t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END); t1.setShadowLayer(6f, 0f, 1f, 0x99000000);
            LinearLayout.LayoutParams t1l = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT); t1l.topMargin = dp(8);
            card.addView(t1, t1l);
            String sub = cur ? (dur > 0 ? "Playing · " + Math.max(1, (dur - pos) / 60000) + "m left" : "Playing") : i == nextIdx ? "Up next" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
            TextView t2 = text(11, 0x80F2F2F2, "sans-serif-light"); t2.setText(sub); t2.setShadowLayer(6f, 0f, 1f, 0x99000000);
            LinearLayout.LayoutParams t2l = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT); t2l.topMargin = dp(3);
            card.addView(t2, t2l);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT); cl.rightMargin = dp(14);
            row.addView(card, cl);
        }
        hs.addView(row);
        epsPanel.addView(hs);
        if (casting) hs.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            browseX = x / (float) dp(214);
            if (!browsePending) { browsePending = true; ui.postDelayed(browseSend, 80); }
        });
        final int cc = curCard;
        if (cc > 0) hs.post(() -> hs.scrollTo(Math.max(0, cc * dp(214) - (hs.getWidth() - dp(200)) / 2), 0));
    }

    // the remote's Episodes sheet: a vertical list for the thumb; the TV's row follows the scrolling
    void renderEpsList() {
        epsPanel.removeAllViews();
        epsPanel.setPadding(dp(18), dp(16), dp(18), dp(10));
        if (queue == null || queue.length() == 0) return;
        List<Integer> seasons = new ArrayList<>();
        for (int i = 0; i < queue.length(); i++) { JSONObject e = queue.optJSONObject(i); int s = e == null ? 0 : e.optInt("s", 0); if (!seasons.contains(s)) seasons.add(s); }
        if (!seasons.contains(epSeason) && !seasons.isEmpty()) epSeason = seasons.get(0);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = text(17, Color.WHITE, "sans-serif"); st.setText("Season " + epSeason);
        head.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (seasons.size() > 1) {
            android.widget.HorizontalScrollView chipsScroll = new android.widget.HorizontalScrollView(this); chipsScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(this); chips.setOrientation(LinearLayout.HORIZONTAL);
            for (int s : seasons) {
                TextView c = text(12, s == epSeason ? Color.WHITE : 0x99F2F2F2, s == epSeason ? "sans-serif-medium" : "sans-serif-light");
                c.setText("Season " + s); c.setGravity(Gravity.CENTER); c.setPadding(dp(13), 0, dp(13), 0);
                c.setBackground(round(0x00000000, 999, s == epSeason ? 0x99FFFFFF : 0x33FFFFFF));
                c.setOnClickListener(v -> { epSeason = s; browseX = 0f; renderEps(); if (casting) castBrowse(); });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)); cl.leftMargin = dp(6);
                chips.addView(c, cl);
            }
            chipsScroll.addView(chips);
            head.addView(chipsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); hl.bottomMargin = dp(8);
        epsPanel.addView(head, hl);
        final LumenUi.MaxScroll sc = new LumenUi.MaxScroll(this, (int) (root.getHeight() * 0.62f));
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        int nextIdx = hasNext() ? qIndex + 1 : -1, curRow = -1, n = 0;
        long dur = exo != null && exo.getDuration() != C.TIME_UNSET ? exo.getDuration() : 0;
        Player pl = current != null ? current : exo; long pos = pl != null ? pl.getCurrentPosition() : 0;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject e = queue.optJSONObject(i); if (e == null || e.optInt("s", 0) != epSeason) continue;
            final int idx = i; boolean cur = i == qIndex;
            if (cur) curRow = n; n++;
            LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
            r.setClickable(true); r.setBackground(pressBg()); r.setPadding(0, dp(10), 0, dp(10));
            r.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); if (idx == qIndex) closePanel(); else goTo(idx, false); });
            FrameLayout th = new FrameLayout(this); th.setBackground(round(0xFF0A0A0C, 12, cur ? 0xCCFFFFFF : 0x1FFFFFFF)); th.setClipToOutline(true);
            ImageView im = new ImageView(this); im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.addView(im, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            loadImage(e.optString("still", ""), im);
            if (cur && dur > 0) {
                View fill = new View(this); fill.setBackground(round(lc, 2, 0));
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams((int) ((dp(120) - dp(16)) * Math.min(1f, pos / (float) dur)), dp(2), Gravity.BOTTOM | Gravity.START); fl.setMargins(dp(8), 0, 0, dp(6));
                th.addView(fill, fl);
            } else {
                String badge = e.optBoolean("w", false) ? "\u2713" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
                if (!badge.isEmpty()) {
                    TextView b = text(10, 0xD9FFFFFF, "sans-serif-medium"); b.setText(badge); b.setPadding(dp(7), dp(1), dp(7), dp(2)); b.setBackground(round(0x8C000000, 999, 0));
                    FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END); bl.setMargins(0, dp(5), dp(6), 0);
                    th.addView(b, bl);
                }
            }
            r.addView(th, new LinearLayout.LayoutParams(dp(120), dp(68)));
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
            String nm = e.optString("name", ""); if (nm.isEmpty()) nm = "Episode " + e.optInt("e");
            TextView t1 = text(14, Color.WHITE, "sans-serif"); t1.setText(e.optInt("e") + " \u00b7 " + nm); t1.setMaxLines(2); t1.setEllipsize(TextUtils.TruncateAt.END);
            String sub = cur ? (dur > 0 ? "Playing \u00b7 " + Math.max(1, (dur - pos) / 60000) + "m left" : "Playing") : i == nextIdx ? "Up next" : e.optBoolean("w", false) ? "Watched" : e.optInt("rt", 0) > 0 ? e.optInt("rt") + "m" : "";
            TextView t2 = text(12, 0x8CF2F2F2, "sans-serif-light"); t2.setText(sub);
            tx.addView(t1);
            LinearLayout.LayoutParams t2l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); t2l.topMargin = dp(4);
            tx.addView(t2, t2l);
            LinearLayout.LayoutParams txl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); txl.leftMargin = dp(14);
            r.addView(tx, txl);
            list.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));
        }
        sc.addView(list);
        epsPanel.addView(sc);
        final int cr = curRow;
        if (cr > 0) sc.post(() -> sc.scrollTo(0, Math.max(0, (cr - 1) * dp(88))));
        if (casting) sc.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            browseX = y / (float) dp(88);
            if (!browsePending) { browsePending = true; ui.postDelayed(browseSend, 80); }
        });
    }
    void switchSeason(int s, boolean forward) {
        if (seasonMoving) return;
        View old = epsPanel.getChildCount() > 1 ? epsPanel.getChildAt(1) : null;
        final float d = dp(36) * (forward ? 1 : -1);
        Runnable in = () -> {
            epSeason = s; browseX = 0f; renderEps(); if (casting) castBrowse();
            View row = epsPanel.getChildCount() > 1 ? epsPanel.getChildAt(1) : null;
            if (row != null) {
                row.setAlpha(0f); row.setTranslationX(d);
                row.animate().alpha(1f).translationX(0f).setDuration(ms(260)).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
            }
            seasonMoving = false;
        };
        if (old == null) { in.run(); return; }
        seasonMoving = true;
        old.animate().alpha(0f).translationX(-d * 0.6f).setDuration(ms(140)).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(in).start();
    }
    void prefetchStills() {
        if (queue == null) return;
        for (int i = 0; i < queue.length(); i++) {
            JSONObject e = queue.optJSONObject(i); if (e == null) continue;
            final String u = e.optString("still", "");
            if (u.isEmpty() || imgCache.containsKey(u)) continue;
            img.execute(() -> {
                android.graphics.Bitmap bm = null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(8000); c.setReadTimeout(8000);
                    try (java.io.InputStream st = c.getInputStream()) { bm = android.graphics.BitmapFactory.decodeStream(st); }
                } catch (Exception ignored) {}
                final android.graphics.Bitmap got = bm;
                if (got != null) ui.post(() -> { if (!imgCache.containsKey(u)) imgCache.put(u, got); });
            });
        }
    }

    void loadImage(String url, ImageView into) {
        if (url == null || url.isEmpty()) return;
        android.graphics.Bitmap have = imgCache.get(url);
        if (have != null) { into.setImageBitmap(have); return; }
        into.setTag(url);
        img.execute(() -> {
            android.graphics.Bitmap bm = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                try (java.io.InputStream s = c.getInputStream()) { bm = android.graphics.BitmapFactory.decodeStream(s); }
            } catch (Exception ignored) {}
            final android.graphics.Bitmap got = bm;
            ui.post(() -> {
                if (got == null) return;
                imgCache.put(url, got);
                if (url.equals(into.getTag())) { into.setAlpha(0f); into.setImageBitmap(got); into.animate().alpha(1f).setDuration(ms(200)).start(); }
            });
        });
    }

    // ---- the credits: the video steps back and Up next counts down ----
    void startCredits() {
        if (creditsOn || isPip() || locked) return;
        JSONObject n = queue.optJSONObject(qIndex + 1); if (n == null) return;
        creditsOn = true;
        closePanel(); showUi(false); fade(skipBtn, false);
        float s = 0.56f, m = dp(26);
        if (!casting) {
            view.setPivotX(0); view.setPivotY(0);
            view.animate().scaleX(s).scaleY(s).translationX(m).translationY(m).setDuration(ms(450)).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        }
        FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) credCap.getLayoutParams();
        cl.leftMargin = (int) m; cl.topMargin = (int) (m + root.getHeight() * s + dp(14));
        credCap.setLayoutParams(cl);
        int ns = n.optInt("s"), ne = n.optInt("e");
        upSmall.setText(("Up next · " + (ns != curS ? "S" + ns + " " : "") + "E" + ne).toUpperCase(java.util.Locale.US));
        String nm = n.optString("name", ""); upName.setText(nm.isEmpty() ? "Episode " + ne : nm);
        upThumb.setImageDrawable(null); loadImage(n.optString("still", ""), upThumb);
        catcher.setVisibility(View.VISIBLE);
        if (casting) {
            try {
                JSONObject nx = new JSONObject().put("s", ns).put("e", ne).put("name", nm).put("still", n.optString("still", "")).put("rt", n.optInt("rt", 0));
                JSONObject cm = new JSONObject().put("type", "credits").put("next", nx).put("count", counting ? countdown : 0);
                castSend(cm);
            } catch (Exception ignored) {}
        }
        credCap.setText(counting ? "Tap the video to keep watching" : "Tap the video to keep watching · tap the card to play");
        fade(credCap, true); fade(upCard, true);
    }
    void endCredits() {
        if (!creditsOn) return;
        creditsOn = false;
        if (casting) castMsg("creditsEnd", null, null);
        view.animate().scaleX(1f).scaleY(1f).translationX(0).translationY(0).setDuration(ms(350)).start();
        catcher.setVisibility(View.GONE);
        fade(credCap, false); fade(upCard, false);
    }

    // ---- lock ----
    void lockNow() {
        closePanel();
        locked = true;
        showUi(false); fade(skipBtn, false);
        flashLock();
    }
    void flashLock() {
        fade(lockUi, true);
        ui.removeCallbacks(hideLock); ui.postDelayed(hideLock, 2200);
    }
    void startUnlockHold() {
        stopUnlockHold();
        ui.removeCallbacks(hideLock);
        lockAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        lockAnim.setDuration(800);
        lockAnim.addUpdateListener(a -> lockRing.set((float) a.getAnimatedValue(), ""));
        lockAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (cancelled) return;
                lockAnim = null; lockRing.set(0f, "");
                lockUi.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                locked = false; fade(lockUi, false); showUi(true);
            }
        });
        lockAnim.start();
    }
    void stopUnlockHold() {
        if (lockAnim != null) { lockAnim.cancel(); lockAnim = null; }
        lockRing.set(0f, "");
        if (locked) { ui.removeCallbacks(hideLock); ui.postDelayed(hideLock, 2200); }
    }
}
