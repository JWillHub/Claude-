package io.github.jwillhub.lumen;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import androidx.mediarouter.media.MediaRouteSelector;
import androidx.mediarouter.media.MediaRouter;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.google.android.gms.cast.framework.CastContext;
import com.google.android.gms.cast.framework.CastSession;
import java.util.ArrayList;

// Voice search: the phone's own speech recognition (Google's, on most phones), and the Chromecast TVs on the home network.
//   RCVoice.listen()   -> { text, alts:[...] } once you stop talking; while listening it sends "partial" { text } and "level" { v: 0..1 }
//   RCVoice.stop() / cancel()
//   RCVoice.scan({ on }) starts or stops looking for TVs; the list comes back and also arrives as "tvs" { tvs, last, connected }
//   RCVoice.connect({ id }) joins that TV (resolves once it's connected), so the player casts as soon as it opens
//   RCVoice.phone()    ends any TV connection, so the player plays on the phone
@CapacitorPlugin(name = "RCVoice", permissions = { @Permission(strings = { Manifest.permission.RECORD_AUDIO }, alias = "mic") })
public class RCVoicePlugin extends Plugin {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private PluginCall listenCall;
    private long lastLevel = 0;
    private MediaRouter router;
    private MediaRouteSelector selector;
    private MediaRouter.Callback scanCb;

    private SharedPreferences prefs() { return getContext().getSharedPreferences("player", Context.MODE_PRIVATE); }

    @PluginMethod
    public void available(PluginCall call) {
        Context c = getContext();
        boolean ok = SpeechRecognizer.isRecognitionAvailable(c) || (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c));
        JSObject o = new JSObject(); o.put("speech", ok); call.resolve(o);
    }

    // ---------- speech ----------
    @PluginMethod
    public void listen(PluginCall call) {
        if (getPermissionState("mic") != PermissionState.GRANTED) { requestPermissionForAlias("mic", call, "micAsked"); return; }
        start(call);
    }

    @PermissionCallback
    private void micAsked(PluginCall call) {
        if (getPermissionState("mic") == PermissionState.GRANTED) start(call); else call.reject("NO_MIC");
    }

    private void start(PluginCall call) {
        ui.post(() -> {
            if (listenCall != null) { JSObject o = new JSObject(); o.put("cancelled", true); listenCall.resolve(o); listenCall = null; }
            drop();
            Context c = getContext();
            try {
                if (SpeechRecognizer.isRecognitionAvailable(c)) sr = SpeechRecognizer.createSpeechRecognizer(c);
                else if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(c);
            } catch (Throwable t) { sr = null; }
            if (sr == null) { call.reject("NO_SPEECH"); return; }
            listenCall = call;
            sr.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { JSObject o = new JSObject(); o.put("state", "ready"); notifyListeners("state", o); }
                @Override public void onBeginningOfSpeech() { JSObject o = new JSObject(); o.put("state", "speaking"); notifyListeners("state", o); }
                @Override public void onRmsChanged(float db) {
                    long now = SystemClock.uptimeMillis(); if (now - lastLevel < 70) return; lastLevel = now;
                    JSObject o = new JSObject(); o.put("v", Math.max(0f, Math.min(1f, (db + 2f) / 12f))); notifyListeners("level", o);
                }
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() { JSObject o = new JSObject(); o.put("state", "thinking"); notifyListeners("state", o); }
                @Override public void onError(int error) {
                    JSObject o = new JSObject();
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) { o.put("text", ""); o.put("alts", new JSArray()); o.put("error", "nomatch"); }
                    else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) o.put("error", "nomic");
                    else if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) o.put("error", "network");
                    else o.put("error", "speech" + error);
                    finish(o);
                }
                @Override public void onResults(Bundle b) {
                    ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    JSObject o = new JSObject(); JSArray alts = new JSArray();
                    if (r != null) for (String s : r) alts.put(s);
                    o.put("text", r != null && !r.isEmpty() ? r.get(0) : ""); o.put("alts", alts);
                    finish(o);
                }
                @Override public void onPartialResults(Bundle b) {
                    ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r == null || r.isEmpty() || r.get(0) == null || r.get(0).isEmpty()) return;
                    JSObject o = new JSObject(); o.put("text", r.get(0)); notifyListeners("partial", o);
                }
                @Override public void onEvent(int type, Bundle b) {}
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName());
            try { sr.startListening(i); } catch (Throwable t) { JSObject o = new JSObject(); o.put("error", "start"); finish(o); }
        });
    }

    private void finish(JSObject o) {
        PluginCall c = listenCall; listenCall = null;
        if (c != null) c.resolve(o);
        ui.post(this::drop);
    }

    private void drop() {
        if (sr == null) return;
        try { sr.cancel(); } catch (Throwable ignored) {}
        try { sr.destroy(); } catch (Throwable ignored) {}
        sr = null;
    }

    // stop listening and use what was heard so far
    @PluginMethod
    public void stop(PluginCall call) {
        ui.post(() -> { try { if (sr != null) sr.stopListening(); } catch (Throwable ignored) {} call.resolve(); });
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        ui.post(() -> { JSObject o = new JSObject(); o.put("cancelled", true); finish(o); call.resolve(); });
    }

    // ---------- TVs ----------
    private boolean ready() {
        if (router != null && selector != null) return true;
        try {
            router = MediaRouter.getInstance(getContext());
            selector = CastContext.getSharedInstance(getContext()).getMergedSelector();
            return selector != null;
        } catch (Throwable t) { router = null; selector = null; return false; }
    }

    private CastSession session() {
        try { return CastContext.getSharedInstance(getContext()).getSessionManager().getCurrentCastSession(); } catch (Throwable t) { return null; }
    }

    private String connectedName() {
        CastSession s = session();
        try { return s != null && s.isConnected() ? s.getCastDevice().getFriendlyName() : ""; } catch (Throwable t) { return ""; }
    }

    private JSObject tvList() {
        JSObject out = new JSObject(); JSArray arr = new JSArray();
        if (ready()) {
            for (MediaRouter.RouteInfo r : router.getRoutes()) {
                try {
                    if (r.isDefault() || !r.isEnabled() || !r.matchesSelector(selector)) continue;
                    JSObject o = new JSObject(); o.put("id", r.getId()); o.put("name", String.valueOf(r.getName())); o.put("on", r.isSelected());
                    arr.put(o);
                } catch (Throwable ignored) {}
            }
        }
        out.put("tvs", arr);
        out.put("last", prefs().getString("lastTv", ""));
        out.put("where", prefs().getString("voiceWhere", ""));
        out.put("connected", connectedName());
        return out;
    }

    @PluginMethod
    public void scan(PluginCall call) {
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", true));
        ui.post(() -> {
            if (!ready()) { call.resolve(tvList()); return; }
            if (scanCb != null) { try { router.removeCallback(scanCb); } catch (Throwable ignored) {} scanCb = null; }
            if (on) {
                scanCb = new MediaRouter.Callback() {
                    @Override public void onRouteAdded(MediaRouter r, MediaRouter.RouteInfo route) { notifyListeners("tvs", tvList()); }
                    @Override public void onRouteRemoved(MediaRouter r, MediaRouter.RouteInfo route) { notifyListeners("tvs", tvList()); }
                    @Override public void onRouteChanged(MediaRouter r, MediaRouter.RouteInfo route) { notifyListeners("tvs", tvList()); }
                };
                try { router.addCallback(selector, scanCb, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN); } catch (Throwable ignored) {}
            }
            call.resolve(tvList());
        });
    }

    @PluginMethod
    public void tvs(PluginCall call) { ui.post(() -> call.resolve(tvList())); }

    // join the TV, then wait until the Cast session is up (the player picks it up the moment it opens)
    @PluginMethod
    public void connect(PluginCall call) {
        String id = call.getString("id", "");
        ui.post(() -> {
            if (!ready()) { call.reject("NO_CAST"); return; }
            MediaRouter.RouteInfo route = null;
            for (MediaRouter.RouteInfo r : router.getRoutes()) if (r.getId().equals(id)) { route = r; break; }
            if (route == null) { call.reject("NO_TV"); return; }
            final String name = String.valueOf(route.getName());
            prefs().edit().putString("lastTv", name).putString("voiceWhere", "tv").apply();
            if (name.equals(connectedName())) { JSObject o = new JSObject(); o.put("tv", name); call.resolve(o); return; }
            try { router.selectRoute(route); } catch (Throwable t) { call.reject("TV_FAILED"); return; }
            final long until = SystemClock.uptimeMillis() + 20_000;
            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    CastSession s = session();
                    if (s != null && s.isConnected()) { JSObject o = new JSObject(); o.put("tv", connectedName()); call.resolve(o); return; }
                    if (SystemClock.uptimeMillis() > until) { call.reject("TV_TIMEOUT"); return; }
                    ui.postDelayed(this, 300);
                }
            }, 300);
        });
    }

    // play on the phone: let go of the TV first, or the player would send it there
    @PluginMethod
    public void phone(PluginCall call) {
        ui.post(() -> {
            prefs().edit().putString("voiceWhere", "phone").apply();
            try {
                CastSession s = session();
                if (s != null && s.isConnected()) CastContext.getSharedInstance(getContext()).getSessionManager().endCurrentSession(true);
            } catch (Throwable ignored) {}
            call.resolve();
        });
    }

    @Override
    protected void handleOnDestroy() {
        try { if (scanCb != null && router != null) router.removeCallback(scanCb); } catch (Throwable ignored) {}
        drop();
    }
}
