package io.github.jwillhub.lumen;

import android.content.Intent;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

// RCPlayer.play({ url, title, startMs, key, show, tmdbId, season, episode, queue, rdToken, autoplay }) opens the
// full-screen player. For episodes it can carry on through the following episodes itself (queue), skip intros and
// count down to the next episode. When it closes it answers with
// { positionMs, durationMs, ended, finished, lastKey, played:[{ key, positionMs, durationMs, finished }], error }.
@CapacitorPlugin(name = "RCPlayer")
public class RCPlayerPlugin extends Plugin {

    @PluginMethod
    public void play(PluginCall call) {
        String url = call.getString("url");
        if (url == null || url.isEmpty()) { call.reject("No video address"); return; }
        Intent intent = new Intent(getContext(), PlayerActivity.class);
        intent.putExtra("url", url);
        intent.putExtra("title", call.getString("title", ""));
        Double start = call.getDouble("startMs", 0.0);
        intent.putExtra("startMs", start == null ? 0L : start.longValue());
        intent.putExtra("key", call.getString("key", ""));
        intent.putExtra("show", call.getString("show", ""));
        Integer tmdb = call.getInt("tmdbId", 0), s = call.getInt("season", 0), e = call.getInt("episode", 0);
        intent.putExtra("tmdbId", tmdb == null ? 0 : tmdb);
        intent.putExtra("season", s == null ? 0 : s);
        intent.putExtra("episode", e == null ? 0 : e);
        intent.putExtra("queue", call.getString("queue", "[]"));
        for (String k : new String[]{ "tvArt", "tvLogo", "tvOv", "tvMeta", "tvIdle" }) intent.putExtra(k, call.getString(k, ""));
        // every episode of the show (All episodes in the player) and which one is playing
        String eps = call.getString("episodes", "");
        if (eps != null && !eps.isEmpty()) {
            intent.putExtra("episodes", eps);
            Integer ei = call.getInt("epIndex", -1);
            intent.putExtra("epIndex", ei == null ? -1 : ei);
        }
        intent.putExtra("rdToken", call.getString("rdToken", ""));
        intent.putExtra("rdId", call.getString("rdId", ""));
        Boolean skip = call.getBoolean("autoSkip", false);
        intent.putExtra("autoSkip", skip != null && skip);
        intent.putExtra("audioLang", call.getString("audioLang", ""));
        intent.putExtra("textLang", call.getString("textLang", ""));
        intent.putExtra("subSize", call.getString("subSize", "m"));
        intent.putExtra("subStyle", call.getString("subStyle", "shadow"));
        Boolean auto = call.getBoolean("autoplay", true);
        intent.putExtra("autoplay", auto == null || auto);
        intent.putExtra("light", call.getString("light", ""));   // Lumen's light colour for the player's controls
        intent.putExtra("castArt", call.getString("castArt", ""));
        intent.putExtra("castSub", call.getString("castSub", ""));
        Boolean noAnim = call.getBoolean("noAnim", false);
        boolean still = noAnim != null && noAnim;
        intent.putExtra("noAnim", still);
        startActivityForResult(call, intent, "playerClosed");
        try { if (still) getActivity().overridePendingTransition(0, 0); else getActivity().overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); } catch (Exception ignored) {}
    }

    // The last spot the player wrote down (see PlayerActivity.saveSpot), for when a result never came back
    @PluginMethod
    public void saved(PluginCall call) {
        String j = getContext().getSharedPreferences("player", android.content.Context.MODE_PRIVATE).getString("spot", null);
        JSObject out = new JSObject();
        try { if (j != null) out = new JSObject(j); } catch (Exception ignored) {}
        call.resolve(out);
    }

    @PluginMethod
    public void clearSaved(PluginCall call) {
        getContext().getSharedPreferences("player", android.content.Context.MODE_PRIVATE).edit().remove("spot").apply();
        call.resolve();
    }

    // Lumen itself also crossfades when the screen turns (going into and out of the player), instead of swinging round
    @Override
    public void load() {
        try {
            getActivity().runOnUiThread(() -> {
                try {
                    android.view.WindowManager.LayoutParams wl = getActivity().getWindow().getAttributes();
                    wl.rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE;
                    getActivity().getWindow().setAttributes(wl);
                } catch (Exception ignored) {}
                // tell the page when a TV joins or leaves, so it only checks the TV while one is connected
                try {
                    com.google.android.gms.cast.framework.CastContext.getSharedInstance(getContext()).getSessionManager()
                        .addSessionManagerListener(castWatch, com.google.android.gms.cast.framework.CastSession.class);
                } catch (Throwable ignored) {}
            });
        } catch (Exception ignored) {}
    }

    private void castState(boolean on) {
        JSObject o = new JSObject();
        o.put("on", on);
        notifyListeners("castState", o);
    }

    private final com.google.android.gms.cast.framework.SessionManagerListener<com.google.android.gms.cast.framework.CastSession> castWatch =
        new com.google.android.gms.cast.framework.SessionManagerListener<com.google.android.gms.cast.framework.CastSession>() {
            @Override public void onSessionStarted(com.google.android.gms.cast.framework.CastSession s, String id) { castState(true); }
            @Override public void onSessionResumed(com.google.android.gms.cast.framework.CastSession s, boolean wasSuspended) { castState(true); }
            @Override public void onSessionEnded(com.google.android.gms.cast.framework.CastSession s, int error) { castState(false); }
            @Override public void onSessionSuspended(com.google.android.gms.cast.framework.CastSession s, int reason) { castState(false); }
            @Override public void onSessionStarting(com.google.android.gms.cast.framework.CastSession s) {}
            @Override public void onSessionStartFailed(com.google.android.gms.cast.framework.CastSession s, int error) {}
            @Override public void onSessionEnding(com.google.android.gms.cast.framework.CastSession s) {}
            @Override public void onSessionResuming(com.google.android.gms.cast.framework.CastSession s, String id) {}
            @Override public void onSessionResumeFailed(com.google.android.gms.cast.framework.CastSession s, int error) {}
        };

    // What's on the TV right now, for the "On the TV" island: { on, tv, media, playing, posMs, durMs, title, art, key }
    @PluginMethod
    public void castNow(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            JSObject out = new JSObject();
            out.put("on", false);
            try {
                com.google.android.gms.cast.framework.CastSession s = com.google.android.gms.cast.framework.CastContext.getSharedInstance(getContext()).getSessionManager().getCurrentCastSession();
                if (s != null && s.isConnected()) {
                    out.put("on", true);
                    try { out.put("tv", s.getCastDevice().getFriendlyName()); } catch (Exception ignored) {}
                    com.google.android.gms.cast.framework.media.RemoteMediaClient c = s.getRemoteMediaClient();
                    if (c != null && c.getMediaStatus() != null) {
                        int st = c.getPlayerState();
                        out.put("media", st != com.google.android.gms.cast.MediaStatus.PLAYER_STATE_IDLE && st != com.google.android.gms.cast.MediaStatus.PLAYER_STATE_UNKNOWN);
                        out.put("playing", !c.isPaused());
                        out.put("posMs", c.getApproximateStreamPosition());
                        out.put("durMs", c.getStreamDuration());
                        try { out.put("title", c.getMediaInfo().getMetadata().getString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE)); } catch (Exception ignored) {}
                        try { out.put("art", c.getMediaInfo().getMetadata().getImages().get(0).getUrl().toString()); } catch (Exception ignored) {}
                    }
                    out.put("key", getContext().getSharedPreferences("player", android.content.Context.MODE_PRIVATE).getString("castKey", ""));
                }
            } catch (Throwable ignored) {}
            call.resolve(out);
        });
    }

    // the island's pause / play button
    @PluginMethod
    public void castToggle(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            try {
                com.google.android.gms.cast.framework.CastSession s = com.google.android.gms.cast.framework.CastContext.getSharedInstance(getContext()).getSessionManager().getCurrentCastSession();
                if (s != null && s.getRemoteMediaClient() != null) s.getRemoteMediaClient().togglePlayback();
            } catch (Throwable ignored) {}
            call.resolve();
        });
    }

    @ActivityCallback
    private void playerClosed(PluginCall call, ActivityResult result) {
        if (call == null) return;
        Intent data = result.getData();
        JSObject out = new JSObject();
        out.put("positionMs", data != null ? data.getLongExtra("positionMs", 0L) : 0L);
        out.put("durationMs", data != null ? data.getLongExtra("durationMs", 0L) : 0L);
        out.put("ended", data != null && data.getBooleanExtra("ended", false));
        out.put("finished", data != null && data.getBooleanExtra("finished", false));
        String lastKey = data != null ? data.getStringExtra("lastKey") : null;
        if (lastKey != null) out.put("lastKey", lastKey);
        String played = data != null ? data.getStringExtra("played") : null;
        try { out.put("played", new JSArray(played != null ? played : "[]")); } catch (Exception ex) { out.put("played", new JSArray()); }
        String error = data != null ? data.getStringExtra("error") : null;
        if (error != null) out.put("error", error);
        call.resolve(out);
    }
}
