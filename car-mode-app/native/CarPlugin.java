package io.github.jwillhub.carmode;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.media.session.MediaController;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.app.SearchManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.KeyEvent;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Everything Car mode does on the phone: listening, talking, maps, music, calls, texts, the car's Bluetooth and Claude.
@CapacitorPlugin(
        name = "Car",
        permissions = {
                @Permission(alias = "mic", strings = {Manifest.permission.RECORD_AUDIO}),
                @Permission(alias = "contacts", strings = {Manifest.permission.READ_CONTACTS}),
                @Permission(alias = "phone", strings = {Manifest.permission.CALL_PHONE}),
                @Permission(alias = "bluetooth", strings = {"android.permission.BLUETOOTH_CONNECT"}),
                @Permission(alias = "notify", strings = {"android.permission.POST_NOTIFICATIONS"})
        }
)
public class CarPlugin extends Plugin {
    public static final String PREFS = "carmode";
    public static final String CLAUDE = "com.anthropic.claude";
    static volatile CarPlugin instance;
    static volatile boolean openedByCar = false;

    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private PluginCall listenCall;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private final Map<String, PluginCall> speaking = new HashMap<>();
    private int utter = 0;
    private AudioFocusRequest focus;

    @Override
    public void load() {
        instance = this;
        tts = new TextToSpeech(getContext(), status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) {
                try { tts.setLanguage(Locale.US); } catch (Exception ignored) {}
                tts.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            }
        });
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) { finishUtter(id, true); }
            @Override public void onError(String id) { finishUtter(id, false); }
            @Override public void onStop(String id, boolean interrupted) { finishUtter(id, false); }
        });
    }

    @Override
    protected void handleOnDestroy() {
        try { if (recognizer != null) recognizer.destroy(); } catch (Exception ignored) {}
        try { if (tts != null) tts.shutdown(); } catch (Exception ignored) {}
        if (instance == this) instance = null;
    }

    // ---------- events to the screen ----------
    void emitText(TextListener.Msg m) { notifyListeners("text", msgJson(m), true); }
    void emitTextsChanged() { notifyListeners("textsChanged", new JSObject()); }
    void emitMedia(JSObject o) { notifyListeners("media", o, true); }
    void emitCarOpen() { openedByCar = false; notifyListeners("carOpen", new JSObject()); }

    private JSObject msgJson(TextListener.Msg m) {
        JSObject o = new JSObject();
        o.put("id", m.id);
        o.put("app", m.app);
        o.put("appName", m.appName);
        o.put("sender", m.sender);
        o.put("text", m.text);
        o.put("time", m.time);
        o.put("canReply", m.reply != null && m.replyInput != null);
        return o;
    }

    // ---------- setup and permissions ----------
    @PluginMethod
    public void status(PluginCall call) {
        Context c = getContext();
        JSObject o = new JSObject();
        o.put("mic", getPermissionState("mic") == PermissionState.GRANTED);
        o.put("contacts", getPermissionState("contacts") == PermissionState.GRANTED);
        o.put("phone", getPermissionState("phone") == PermissionState.GRANTED);
        o.put("bluetooth", Build.VERSION.SDK_INT < 31 || getPermissionState("bluetooth") == PermissionState.GRANTED);
        o.put("notify", Build.VERSION.SDK_INT < 33 || getPermissionState("notify") == PermissionState.GRANTED);
        Set<String> listeners = NotificationManagerCompat.getEnabledListenerPackages(c);
        o.put("notifAccess", listeners.contains(c.getPackageName()));
        o.put("overlay", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c));
        o.put("speech", SpeechRecognizer.isRecognitionAvailable(c));
        o.put("claude", claudeRoute());
        o.put("openedByCar", openedByCar);
        if (openedByCar) openedByCar = false;
        call.resolve(o);
    }

    @PluginMethod
    public void request(PluginCall call) {
        String what = call.getString("what", "");
        if ("bluetooth".equals(what) && Build.VERSION.SDK_INT < 31) { call.resolve(granted(true)); return; }
        if ("notify".equals(what) && Build.VERSION.SDK_INT < 33) { call.resolve(granted(true)); return; }
        if (!"mic".equals(what) && !"contacts".equals(what) && !"phone".equals(what)
                && !"bluetooth".equals(what) && !"notify".equals(what)) { call.reject("unknown"); return; }
        if (getPermissionState(what) == PermissionState.GRANTED) { call.resolve(granted(true)); return; }
        requestPermissionForAlias(what, call, "permDone");
    }

    @PermissionCallback
    private void permDone(PluginCall call) {
        String what = call.getString("what", "");
        boolean ok = getPermissionState(what) == PermissionState.GRANTED;
        JSObject o = granted(ok);
        // Android stops asking after two "Don't allow": then the app's own settings page is the way
        if (!ok) o.put("blocked", true);
        call.resolve(o);
    }

    private JSObject granted(boolean ok) { JSObject o = new JSObject(); o.put("granted", ok); return o; }

    @PluginMethod
    public void openSetting(PluginCall call) {
        String what = call.getString("what", "app");
        Context c = getContext();
        Intent i;
        switch (what) {
            case "notifAccess":
                if (Build.VERSION.SDK_INT >= 30) {
                    i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
                    i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            new ComponentName(c, TextListener.class).flattenToString());
                } else i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
                break;
            case "overlay":
                i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName()));
                break;
            case "assistant":
                i = new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
                break;
            case "bluetooth":
                i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                break;
            default:
                i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); }
        catch (Exception e) {
            // fall back to the app's own settings page
            try {
                Intent a = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
                a.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(a);
            } catch (Exception ignored) {}
        }
        call.resolve();
    }

    // ---------- settings the car connection needs (read by CarConnectReceiver) ----------
    @PluginMethod
    public void setCarConfig(PluginCall call) {
        SharedPreferences.Editor e = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (call.hasOption("autoOpen")) e.putBoolean("autoOpen", Boolean.TRUE.equals(call.getBoolean("autoOpen")));
        if (call.hasOption("carAddress")) e.putString("carAddress", call.getString("carAddress", ""));
        if (call.hasOption("carName")) e.putString("carName", call.getString("carName", ""));
        if (call.hasOption("carMatch")) e.putString("carMatch", call.getString("carMatch", "kia"));
        e.apply();
        call.resolve();
    }

    @PluginMethod
    public void getCarConfig(PluginCall call) {
        SharedPreferences sp = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSObject o = new JSObject();
        o.put("autoOpen", sp.getBoolean("autoOpen", true));
        o.put("carAddress", sp.getString("carAddress", ""));
        o.put("carName", sp.getString("carName", ""));
        o.put("carMatch", sp.getString("carMatch", "kia"));
        o.put("lastCarConnect", sp.getLong("lastCarConnect", 0));
        o.put("lastCarName", sp.getString("lastCarName", ""));
        call.resolve(o);
    }

    @PluginMethod
    public void pairedDevices(PluginCall call) {
        JSArray arr = new JSArray();
        try {
            BluetoothManager bm = (BluetoothManager) getContext().getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm != null ? bm.getAdapter() : null;
            if (ad != null) {
                for (BluetoothDevice d : ad.getBondedDevices()) {
                    JSObject o = new JSObject();
                    String n = d.getName();
                    o.put("name", n == null ? d.getAddress() : n);
                    o.put("address", d.getAddress());
                    arr.put(o);
                }
            }
        } catch (SecurityException e) {
            call.reject("needs Nearby devices"); return;
        } catch (Exception ignored) {}
        JSObject r = new JSObject();
        r.put("devices", arr);
        call.resolve(r);
    }

    @PluginMethod
    public void setOrientation(PluginCall call) {
        String mode = call.getString("mode", "auto");
        getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("orientation", mode).apply();
        getActivity().runOnUiThread(() -> MainActivity.applyOrientation(getActivity()));
        call.resolve();
    }

    @PluginMethod
    public void getOrientation(PluginCall call) {
        JSObject o = new JSObject();
        o.put("mode", getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("orientation", "auto"));
        call.resolve(o);
    }

    @PluginMethod
    public void bringBack(PluginCall call) {
        long delay = call.getLong("delay", 3000L);
        CarLauncher.bringBack(getContext(), delay);
        call.resolve();
    }

    // a test of the car connection, from settings
    @PluginMethod
    public void testCarOpen(PluginCall call) {
        main.postDelayed(() -> CarLauncher.open(getContext(), null), 4000);
        call.resolve();
    }

    // ---------- listening ----------
    @PluginMethod
    public void listen(PluginCall call) {
        if (getPermissionState("mic") != PermissionState.GRANTED) { call.reject("mic"); return; }
        main.post(() -> startListening(call));
    }

    private void startListening(PluginCall call) {
        Context c = getContext();
        if (!SpeechRecognizer.isRecognitionAvailable(c)) { call.reject("nospeech"); return; }
        if (listenCall != null) { JSObject o = new JSObject(); o.put("error", "replaced"); listenCall.resolve(o); listenCall = null; }
        try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
        try { if (recognizer != null) recognizer.destroy(); } catch (Exception ignored) {}
        recognizer = SpeechRecognizer.createSpeechRecognizer(c);
        listenCall = call;
        grabFocus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { notifyListeners("listening", new JSObject()); }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {
                JSObject o = new JSObject(); o.put("level", rmsdB); notifyListeners("level", o);
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onError(int error) {
                JSObject o = new JSObject();
                String e;
                switch (error) {
                    case SpeechRecognizer.ERROR_NO_MATCH: case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: e = "nothing"; break;
                    case SpeechRecognizer.ERROR_NETWORK: case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: e = "network"; break;
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: e = "mic"; break;
                    case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: e = "busy"; break;
                    case SpeechRecognizer.ERROR_CLIENT: e = "cancelled"; break;
                    default: e = "other" + error;
                }
                o.put("error", e);
                endListening(o);
            }
            @Override public void onResults(Bundle results) {
                ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                JSObject o = new JSObject();
                JSArray alts = new JSArray();
                if (list != null) for (String s : list) alts.put(s);
                o.put("text", list != null && !list.isEmpty() ? list.get(0) : "");
                o.put("alternatives", alts);
                endListening(o);
            }
            @Override public void onPartialResults(Bundle partial) {
                ArrayList<String> list = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) {
                    JSObject o = new JSObject(); o.put("text", list.get(0)); notifyListeners("partial", o);
                }
            }
            @Override public void onEvent(int eventType, Bundle params) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName());
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
        try {
            ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_MUSIC, 60);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
            main.postDelayed(tg::release, 400);
        } catch (Exception ignored) {}
        main.postDelayed(() -> {
            try { if (recognizer != null && listenCall == call) recognizer.startListening(i); }
            catch (Exception e) { JSObject o = new JSObject(); o.put("error", "start"); endListening(o); }
        }, 180);
    }

    private void endListening(JSObject result) {
        dropFocus();
        PluginCall c = listenCall;
        listenCall = null;
        if (c != null) c.resolve(result);
    }

    @PluginMethod
    public void stopListening(PluginCall call) {
        main.post(() -> {
            try { if (recognizer != null) recognizer.cancel(); } catch (Exception ignored) {}
            JSObject o = new JSObject(); o.put("error", "cancelled");
            endListening(o);
        });
        call.resolve();
    }

    // ---------- talking ----------
    @PluginMethod
    public void speak(PluginCall call) {
        String text = call.getString("text", "");
        if (!ttsReady || text == null || text.isEmpty()) { call.resolve(); return; }
        String id = "u" + (++utter);
        synchronized (speaking) { speaking.put(id, call); }
        grabFocus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        Bundle b = new Bundle();
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, b, id);
    }

    @PluginMethod
    public void stopSpeaking(PluginCall call) {
        try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
        call.resolve();
    }

    private void finishUtter(String id, boolean done) {
        PluginCall c;
        synchronized (speaking) { c = speaking.remove(id); }
        if (speaking.isEmpty() && listenCall == null) dropFocus();
        if (c != null) { JSObject o = new JSObject(); o.put("done", done); c.resolve(o); }
    }

    private void grabFocus(int kind) {
        try {
            AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                if (focus != null) am.abandonAudioFocusRequest(focus);
                focus = new AudioFocusRequest.Builder(kind)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .build();
                am.requestAudioFocus(focus);
            }
        } catch (Exception ignored) {}
    }

    private void dropFocus() {
        try {
            AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && focus != null) { am.abandonAudioFocusRequest(focus); focus = null; }
        } catch (Exception ignored) {}
    }

    // ---------- maps ----------
    @PluginMethod
    public void navigate(PluginCall call) {
        String q = call.getString("query", "");
        if (q == null || q.trim().isEmpty()) { call.reject("no place"); return; }
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(q.trim())));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); }
        catch (ActivityNotFoundException e) {
            Intent g = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q.trim())));
            g.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { getContext().startActivity(g); } catch (Exception e2) { call.reject("no maps app"); return; }
        }
        call.resolve();
    }

    // ---------- music ----------
    @PluginMethod
    public void media(PluginCall call) {
        String a = call.getString("action", "toggle");
        MediaController c = TextListener.controller;
        if (c != null) {
            try {
                MediaController.TransportControls t = c.getTransportControls();
                boolean playing = c.getPlaybackState() != null && c.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING;
                switch (a) {
                    case "play": t.play(); break;
                    case "pause": t.pause(); break;
                    case "next": t.skipToNext(); break;
                    case "previous": t.skipToPrevious(); break;
                    default: if (playing) t.pause(); else t.play();
                }
                call.resolve(); return;
            } catch (Exception ignored) {}
        }
        int key;
        switch (a) {
            case "play": key = KeyEvent.KEYCODE_MEDIA_PLAY; break;
            case "pause": key = KeyEvent.KEYCODE_MEDIA_PAUSE; break;
            case "next": key = KeyEvent.KEYCODE_MEDIA_NEXT; break;
            case "previous": key = KeyEvent.KEYCODE_MEDIA_PREVIOUS; break;
            default: key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        }
        try {
            AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            long now = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0));
        } catch (Exception ignored) {}
        call.resolve();
    }

    @PluginMethod
    public void nowPlaying(PluginCall call) { call.resolve(TextListener.mediaInfo()); }

    @PluginMethod
    public void playSearch(PluginCall call) {
        String q = call.getString("query", "");
        String app = call.getString("app", "");
        Intent i = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
        i.putExtra(SearchManager.QUERY, q);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (app != null && !app.isEmpty()) i.setPackage(app);
        try { getContext().startActivity(i); call.resolve(); }
        catch (ActivityNotFoundException e) {
            if (app != null && !app.isEmpty()) {
                i.setPackage(null);
                try { getContext().startActivity(i); call.resolve(); return; } catch (Exception ignored) {}
            }
            call.reject("no music app");
        } catch (Exception e) { call.reject("no music app"); }
    }

    // ---------- calls ----------
    @PluginMethod
    public void contacts(PluginCall call) {
        if (getPermissionState("contacts") != PermissionState.GRANTED) { call.reject("contacts"); return; }
        JSArray arr = new JSArray();
        String[] cols = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.STARRED};
        try (Cursor cur = getContext().getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, cols, null, null, null)) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    JSObject o = new JSObject();
                    o.put("name", cur.getString(0));
                    o.put("number", cur.getString(1));
                    int type = cur.getInt(2);
                    String label;
                    switch (type) {
                        case ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE: label = "mobile"; break;
                        case ContactsContract.CommonDataKinds.Phone.TYPE_HOME: label = "home"; break;
                        case ContactsContract.CommonDataKinds.Phone.TYPE_WORK: label = "work"; break;
                        default: label = "other";
                    }
                    o.put("type", label);
                    o.put("primary", cur.getInt(3) == 1);
                    o.put("starred", cur.getInt(4) == 1);
                    arr.put(o);
                }
            }
        } catch (Exception e) { call.reject("contacts"); return; }
        JSObject r = new JSObject();
        r.put("contacts", arr);
        call.resolve(r);
    }

    @PluginMethod
    public void call(PluginCall call) {
        String number = call.getString("number", "");
        if (number == null || number.isEmpty()) { call.reject("no number"); return; }
        boolean direct = getPermissionState("phone") == PermissionState.GRANTED;
        Intent i = new Intent(direct ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); }
        catch (Exception e) { call.reject("no phone app"); return; }
        JSObject o = new JSObject();
        o.put("dialed", direct);
        call.resolve(o);
    }

    // ---------- texts ----------
    @PluginMethod
    public void texts(PluginCall call) {
        JSArray arr = new JSArray();
        synchronized (TextListener.unread) {
            for (TextListener.Msg m : TextListener.unread) arr.put(msgJson(m));
        }
        JSObject o = new JSObject();
        o.put("texts", arr);
        o.put("access", TextListener.connected);
        call.resolve(o);
    }

    @PluginMethod
    public void markRead(PluginCall call) {
        String id = call.getString("id", "");
        synchronized (TextListener.unread) {
            for (int i = TextListener.unread.size() - 1; i >= 0; i--) {
                if (TextListener.unread.get(i).id.equals(id)) TextListener.unread.remove(i);
            }
        }
        call.resolve();
    }

    @PluginMethod
    public void reply(PluginCall call) {
        String id = call.getString("id", "");
        String body = call.getString("text", "");
        TextListener.Msg found = null;
        synchronized (TextListener.unread) {
            for (TextListener.Msg m : TextListener.unread) if (m.id.equals(id)) found = m;
        }
        if (found == null) { call.reject("gone"); return; }
        boolean ok = TextListener.sendReply(getContext(), found, body);
        if (!ok) { call.reject("failed"); return; }
        synchronized (TextListener.unread) { TextListener.unread.remove(found); }
        call.resolve();
    }

    // a new text to someone with no text waiting: Messages opens with it typed, ready for Send
    @PluginMethod
    public void compose(PluginCall call) {
        String number = call.getString("number", "");
        String body = call.getString("text", "");
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)));
        i.putExtra("sms_body", body);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { getContext().startActivity(i); call.resolve(); }
        catch (Exception e) { call.reject("no messages app"); }
    }

    // ---------- Claude ----------
    // Claude has no public link straight into its voice chat. In order, this tries:
    //  assistant: Claude's own assistant screen (Android's "assist" action, aimed at the Claude app only)
    //  voice:     Claude's voice-command screen, if it has one
    //  app:       the Claude app's home screen (tap the sound-wave button for voice mode)
    //  missing:   Claude isn't installed: opens it in the Play Store
    private String claudeRoute() {
        PackageManager pm = getContext().getPackageManager();
        try {
            Intent a = new Intent(Intent.ACTION_ASSIST).setPackage(CLAUDE);
            if (pm.resolveActivity(a, 0) != null) return "assistant";
            Intent v = new Intent(Intent.ACTION_VOICE_COMMAND).setPackage(CLAUDE);
            if (pm.resolveActivity(v, 0) != null) return "voice";
            if (pm.getLaunchIntentForPackage(CLAUDE) != null) return "app";
        } catch (Exception ignored) {}
        return "missing";
    }

    @PluginMethod
    public void openClaude(PluginCall call) {
        Context c = getContext();
        String route = claudeRoute();
        Intent i;
        switch (route) {
            case "assistant": i = new Intent(Intent.ACTION_ASSIST).setPackage(CLAUDE); break;
            case "voice": i = new Intent(Intent.ACTION_VOICE_COMMAND).setPackage(CLAUDE); break;
            case "app": i = c.getPackageManager().getLaunchIntentForPackage(CLAUDE); break;
            default: i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + CLAUDE));
        }
        if (i == null) { call.reject("no claude"); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); }
        catch (Exception e) {
            Intent l = c.getPackageManager().getLaunchIntentForPackage(CLAUDE);
            if (l == null) { call.reject("no claude"); return; }
            l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(l); route = "app"; } catch (Exception e2) { call.reject("no claude"); return; }
        }
        JSObject o = new JSObject();
        o.put("route", route);
        call.resolve(o);
    }
}
