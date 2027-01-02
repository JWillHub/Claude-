package io.github.jwillhub.dawn;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONObject;

// Rings an alarm: plays its sound on the alarm volume (fading in for a gentle wake), vibrates, keeps the phone awake
// and shows the alarm screen over the lock screen. Snooze and Dismiss (from the screen or the notification) end it.
public class RingService extends Service {
    static final String ACTION_RING = "ring", ACTION_SNOOZE = "snooze", ACTION_DISMISS = "dismiss", ACTION_PREVIEW = "preview", ACTION_STOP_PREVIEW = "stopPreview", ACTION_RENOTE = "renote";
    static final String STOPPED = "io.github.jwillhub.dawn.STOPPED";
    static final int NOTE_RING = 41, NOTE_SNOOZE = 42, NOTE_MISSED = 43;
    static final long FADE_MS = 60_000, TIMEOUT_MS = 10 * 60_000;

    // what's ringing now (read by the alarm screen)
    static volatile List<String> ringingIds = null;
    static volatile long ringStart = 0;
    static volatile boolean ringFade = false;
    private long ringMs = TIMEOUT_MS;

    /** Snoozes this alarm still has: -1 means no limit. */
    static int snoozesLeft(android.content.Context c, JSONObject al) {
        if (al == null) return -1;
        int max = AlarmStore.settings(c).optInt("maxSnooze", 0);   // app-wide setting
        return max <= 0 ? -1 : Math.max(0, max - al.optInt("snoozes", 0));
    }

    private MediaPlayer player;
    private Vibrator vib;
    private PowerManager.WakeLock wake;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Runnable fadeStep, timeout;
    private boolean previewOnly = false;
    private MediaSession volSession;
    private BroadcastReceiver volWatch;

    /** "Volume buttons snooze" (Settings > Alarms), on unless turned off. */
    static boolean volSnooze(Context c) { return AlarmStore.settings(c).optBoolean("volSnooze", true); }

    /** A short record of what the last alarm saw of the volume buttons, shown under the switch in Settings. */
    static void vlog(Context c, String what) {
        try {
            JSONObject s = AlarmStore.settings(c);
            String prev = what.startsWith("Rang") ? "" : s.optString("volLog", "");
            String line = android.text.format.DateFormat.format("h:mm", new java.util.Date()) + " " + what;
            String all = prev.isEmpty() ? line : prev + " · " + line;
            if (all.length() > 260) all = all.substring(all.length() - 260);
            s.put("volLog", all);
            AlarmStore.saveSettings(c, s);
        } catch (Exception ignored) {}
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_RING.equals(a)) {
            List<String> ids = new ArrayList<>(Arrays.asList(intent.getStringExtra("ids").split(",")));
            ring(ids, intent.getLongExtra("when", System.currentTimeMillis()));
        } else if (ACTION_SNOOZE.equals(a)) {
            snooze();
        } else if (ACTION_DISMISS.equals(a)) {
            dismiss(false);
        } else if (ACTION_PREVIEW.equals(a)) {
            preview(intent.getStringExtra("sound"));
        } else if (ACTION_STOP_PREVIEW.equals(a)) {
            if (previewOnly) { stopSound(); stopSelf(); }
        } else if (ACTION_RENOTE.equals(a)) {
            // the ringing notice was swiped away: put it back so Snooze and Dismiss are always within reach
            JSONObject al = ringingIds == null ? null : first(this, ringingIds);
            if (al != null) try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTE_RING, ringNote(al)); } catch (Exception ignored) {}
            else if (ringingIds == null && !previewOnly) stopSelf();
        } else if (ringingIds == null) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    static JSONObject first(Context c, List<String> ids) {
        if (ids != null) for (String id : ids) { JSONObject o = AlarmStore.find(c, id); if (o != null) return o; }
        return null;
    }

    // ---------------- ringing ----------------
    private void ring(List<String> ids, long when) {
        Scheduler.channels(this);
        if (ringingIds != null) {   // a second alarm while one rings: the new one takes over
            stopSound();
            releaseVolume();
            if (timeout != null) h.removeCallbacks(timeout);
            if (wake != null && wake.isHeld()) try { wake.release(); } catch (Exception ignored) {}
        }
        previewOnly = false;
        AlarmStore.markFired(this, ids, when);
        ringingIds = ids;
        ringStart = System.currentTimeMillis();
        JSONObject al = first(this, ids);
        if (al == null) { ringingIds = null; Scheduler.schedule(this); stopSelf(); return; }
        JSONObject prefs = AlarmStore.settings(this);   // sunrise wake and vibrate are app-wide settings now
        ringFade = prefs.optBoolean("sunrise", true);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NOTE_SNOOZE);

        Notification n = ringNote(al);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_RING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTE_RING, n);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dawn:ring");
        int ringFor = prefs.optInt("ringFor", 10);   // 0: the "Stop ringing after" switch is off, so it rings until it is stopped
        wake.acquire(ringFor > 0 ? ringFor * 60_000L + 30_000 : 3 * 3_600_000L);

        NoiseService.stopForAlarm(this);   // calming sounds give way to the alarm
        ensureAudible();
        playSound(al.optString("sound", "bowl"), ringFade);
        if (prefs.optBoolean("vibrate", true)) vibrate();
        timeout = () -> dismiss(true);
        if (ringFor > 0) { ringMs = ringFor * 60_000L; h.postDelayed(timeout, ringMs); }
        if (volSnooze(this)) { vlog(this, "Rang"); catchVolume(); }
        Scheduler.schedule(this);   // line up the next one now, in case the phone restarts while this rings
        // when the phone is in use, the alarm shows as a banner; this opens the full screen too if Android allows it
        try { startActivity(new Intent(this, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION)); } catch (Exception ignored) {}
    }

    private Notification ringNote(JSONObject al) {
        String label = al.optString("label", "").trim();
        String title = AlarmStore.fmtHM(this, al.optInt("h"), al.optInt("m"), true);
        Intent screen = new Intent(this, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent full = PendingIntent.getActivity(this, 10, screen, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent snz = PendingIntent.getService(this, 11, new Intent(this, RingService.class).setAction(ACTION_SNOOZE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent dis = PendingIntent.getService(this, 12, new Intent(this, RingService.class).setAction(ACTION_DISMISS), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, Scheduler.CH_RING) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.dawn_note)
            .setContentTitle(label.isEmpty() ? "Alarm" : label)
            .setContentText(title)
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setColor(0xFFFFFFFF)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setDeleteIntent(PendingIntent.getService(this, 16, new Intent(this, RingService.class).setAction(ACTION_RENOTE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (snoozesLeft(this, al) != 0) b.addAction(new Notification.Action.Builder(null, "Snooze " + al.optInt("snooze", 9) + " min", snz).build());
        // with "solve to dismiss" on, Dismiss opens the alarm screen so the problem still has to be solved
        if (al.optBoolean("challenge", false)) b.addAction(new Notification.Action.Builder(null, "Dismiss", full).build());
        else b.addAction(new Notification.Action.Builder(null, "Dismiss", dis).build());
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    // An alarm on a muted alarm volume wakes nobody: bring it up to a low-middle level for this ring
    private void ensureAudible() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < Math.max(1, max / 5)) am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, max * 2 / 5), 0);
        } catch (Exception ignored) {}
    }

    /** The high-pitched sounds were swapped for deeper ones; alarms saved with an old one play its replacement. */
    static String migrate(String k) {
        if (k == null) return "bowl";
        switch (k) {
            case "glass": return "bowl"; case "chimes": return "gong"; case "musicbox": return "organ"; case "birds": return "cello";
            case "retro": return "drums"; case "digital": return "lowbeep"; case "beacon": return "horn"; default: return k;
        }
    }

    static Uri soundUri(Context c, String sound) {
        if ("phone".equals(sound)) {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u != null) return u;
            sound = "bowl";
        }
        sound = migrate(sound);
        // every Dawn sound is res/raw/dawn_<name>; an unknown name falls back to the singing bowl
        int res = c.getResources().getIdentifier("dawn_" + (sound == null ? "" : sound.replaceAll("[^a-z0-9_]", "")), "raw", c.getPackageName());
        if (res == 0) res = R.raw.dawn_bowl;
        return Uri.parse("android.resource://" + c.getPackageName() + "/" + res);
    }

    private void playSound(String sound, boolean fade) {
        stopSound();
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            try { player.setDataSource(this, soundUri(this, sound)); }
            catch (Exception bad) { player.reset(); player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); player.setDataSource(this, soundUri(this, "bowl")); }
            player.setLooping(true);
            player.prepare();
            final float startVol = fade ? 0.04f : 1f;
            player.setVolume(startVol, startVol);
            player.start();
            if (fade) {
                final long t0 = System.currentTimeMillis();
                fadeStep = new Runnable() {
                    @Override public void run() {
                        if (player == null) return;
                        float p = Math.min(1f, (System.currentTimeMillis() - t0) / (float) FADE_MS);
                        float v = startVol + (1f - startVol) * p * p;   // slow at first, then fuller
                        try { player.setVolume(v, v); } catch (Exception ignored) {}
                        if (p < 1f) h.postDelayed(this, 250);
                    }
                };
                h.post(fadeStep);
            }
        } catch (Exception e) {
            // last resort: the phone's own alarm tone through the system
            try {
                android.media.Ringtone r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
                if (r != null) { r.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); r.play(); fallback = r; }
            } catch (Exception ignored) {}
        }
    }
    private android.media.Ringtone fallback;

    private void vibrate() {
        try {
            vib = Build.VERSION.SDK_INT >= 31 ? ((VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator()
                : (Vibrator) getSystemService(VIBRATOR_SERVICE);
            long[] pattern = { 0, 700, 600, 700, 600, 1200, 1400 };
            AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
            vib.vibrate(VibrationEffect.createWaveform(pattern, 1), aa);
        } catch (Exception ignored) {}
    }

    private void stopSound() {
        if (fadeStep != null) h.removeCallbacks(fadeStep);
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} try { player.release(); } catch (Exception ignored) {} player = null; }
        if (fallback != null) { try { fallback.stop(); } catch (Exception ignored) {} fallback = null; }
        if (vib != null) { try { vib.cancel(); } catch (Exception ignored) {} vib = null; }
    }

    private void finishRing() {
        releaseVolume();
        stopSound();
        if (timeout != null) h.removeCallbacks(timeout);
        ringingIds = null;
        if (wake != null && wake.isHeld()) try { wake.release(); } catch (Exception ignored) {}
        sendBroadcast(new Intent(STOPPED).setPackage(getPackageName()));
        Scheduler.schedule(this);
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); else stopForeground(true);
        stopSelf();
    }

    // ---------------- volume buttons snooze ----------------
    // The alarm screen catches the buttons itself when it is in front. When it isn't (the alarm shows as a banner
    // while the phone is in use), a stand-in "player" claims the volume buttons for as long as the alarm rings,
    // so a press snoozes instead of changing a volume. If some other app or a phone call holds the buttons and a
    // volume changes anyway, that change is put back and the alarm snoozes all the same.
    private void catchVolume() {
        releaseVolume();
        try {
            volSession = new MediaSession(this, "dawn-ring");
            volSession.setPlaybackToRemote(new VolumeProvider(VolumeProvider.VOLUME_CONTROL_RELATIVE, 10, 5) {
                @Override public void onAdjustVolume(int direction) { if (direction != 0) h.post(() -> { vlog(RingService.this, "banner got button"); volumePressed(); }); }
                @Override public void onSetVolumeTo(int volume) { h.post(() -> { vlog(RingService.this, "banner got button"); volumePressed(); }); }
            });
            volSession.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .setActions(PlaybackState.ACTION_PLAY_PAUSE).build());
            volSession.setActive(true);
        } catch (Exception e) { volSession = null; }
        // Fallback: if a volume moves anyway (another app or Android kept the button), put it back and snooze.
        // Watched two ways: Android's "volume changed" notice, and a check of the volumes four times a second.
        final AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        startWatch = () -> {   // after Dawn's own "make sure it's audible" change has settled
            if (ringingIds == null) return;
            for (int i = 0; i < WATCH.length; i++) try { base[i] = am.getStreamVolume(WATCH[i]); } catch (Exception e) { base[i] = -1; }
            watching = true;
            h.post(poll);
        };
        h.postDelayed(startWatch, 1200);
        try {
            volWatch = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { if (watching) h.post(poll); }
            };
            IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(volWatch, f, Context.RECEIVER_EXPORTED);
            else registerReceiver(volWatch, f);
        } catch (Exception e) { volWatch = null; }
        watching = false;
        // The side button: Android keeps that press to itself, but it turns the screen off, which Dawn can see.
        // While the alarm rings the screen is held on, so the screen going dark means the button was pressed.
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            screenOn = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "dawn:ringscreen");
            selfWake = System.currentTimeMillis();
            int rf = AlarmStore.settings(this).optInt("ringFor", 10);
            screenOn.acquire(rf > 0 ? rf * 60_000L + 30_000 : 3 * 3_600_000L);
        } catch (Exception e) { screenOn = null; }
        // If the screen was dark when the alarm started (Android often won't light it for an app's alarm), the side
        // button lights it instead, so the screen coming on counts as the press too.
        try {
            PowerManager pm2 = (PowerManager) getSystemService(POWER_SERVICE);
            vlog(this, pm2.isInteractive() ? "screen was on" : "screen was off");
        } catch (Exception ignored) {}
        try {
            sideWatch = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    if (ringingIds == null) return;
                    long now = System.currentTimeMillis();
                    boolean off = Intent.ACTION_SCREEN_OFF.equals(i.getAction());
                    if (now - ringStart < 3000) return;                        // the alarm itself turning things on and off
                    if (!off && (now - selfWake < 3000 || now - RingActivity.openedAt < 3000)) return;   // Dawn lit the screen, not a press
                    vlog(RingService.this, off ? "side button (screen off)" : "side button (screen on)");
                    volumePressed();
                    // no snoozes left: wake the screen again so the alarm stays in view
                    if (off && ringingIds != null && screenOn != null) try { selfWake = System.currentTimeMillis(); if (screenOn.isHeld()) screenOn.release(); screenOn.acquire(10 * 60_000L); } catch (Exception ignored) {}
                }
            };
            IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            sf.addAction(Intent.ACTION_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(sideWatch, sf, Context.RECEIVER_EXPORTED);
            else registerReceiver(sideWatch, sf);
        } catch (Exception e) { sideWatch = null; }
    }

    private PowerManager.WakeLock screenOn;
    private BroadcastReceiver sideWatch;
    private volatile long selfWake = 0;

    private static final int[] WATCH = { AudioManager.STREAM_RING, AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_SYSTEM, AudioManager.STREAM_ALARM };
    private final int[] base = new int[WATCH.length];
    private boolean watching = false;
    private Runnable startWatch;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            if (!watching || ringingIds == null) return;
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            for (int i = 0; i < WATCH.length; i++) {
                int now;
                try { now = am.getStreamVolume(WATCH[i]); } catch (Exception e) { continue; }
                if (base[i] >= 0 && now != base[i]) {
                    vlog(RingService.this, "volume moved");
                    for (int j = 0; j < WATCH.length; j++) if (base[j] >= 0) try { am.setStreamVolume(WATCH[j], base[j], 0); } catch (Exception ignored) {}
                    volumePressed();   // snoozes, which ends the watching; with no snoozes left it keeps watching
                    break;
                }
            }
            if (watching && ringingIds != null) h.postDelayed(this, 250);
        }
    };

    private void volumePressed() {
        if (ringingIds == null || previewOnly) return;
        if (snoozesLeft(this, first(this, ringingIds)) == 0) { vlog(this, "no snoozes left"); return; }   // keeps ringing
        snooze();
        vlog(this, "snoozed");
    }

    private void releaseVolume() {
        watching = false;
        h.removeCallbacks(poll);
        if (startWatch != null) { h.removeCallbacks(startWatch); startWatch = null; }
        if (volSession != null) { try { volSession.setActive(false); volSession.release(); } catch (Exception ignored) {} volSession = null; }
        if (volWatch != null) { try { unregisterReceiver(volWatch); } catch (Exception ignored) {} volWatch = null; }
        if (sideWatch != null) { try { unregisterReceiver(sideWatch); } catch (Exception ignored) {} sideWatch = null; }
        if (screenOn != null) { try { if (screenOn.isHeld()) screenOn.release(); } catch (Exception ignored) {} screenOn = null; }
    }

    private void snooze() {
        List<String> ids = ringingIds;
        if (ids == null) { stopSelf(); return; }
        JSONObject al = first(this, ids);
        if (snoozesLeft(this, al) == 0) return;   // out of snoozes: it keeps ringing until it's dismissed
        int mins = al == null ? 9 : Math.max(1, al.optInt("snooze", 9));
        long until = System.currentTimeMillis() / 60_000 * 60_000 + mins * 60_000L;   // on the minute, like a clock
        if (until - System.currentTimeMillis() < (mins - 1) * 60_000L) until += 60_000;
        AlarmStore.snooze(this, ids, until);
        finishRing();
        // a quiet notification with the snooze time and a way to turn it off before it rings again
        Intent off = new Intent(this, AlarmReceiver.class).setAction(AlarmReceiver.ACTION_CANCEL_SNOOZE).putExtra("ids", String.join(",", ids));
        PendingIntent offPi = PendingIntent.getBroadcast(this, 13, off, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 14, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String label = al == null ? "" : al.optString("label", "").trim();
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, Scheduler.CH_INFO) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.dawn_note).setContentTitle("Snoozed until " + AlarmStore.fmtTime(this, until))
            .setContentText(label.isEmpty() ? "Alarm" : label).setOngoing(true).setColor(0xFFFFFFFF)
            .setContentIntent(open).addAction(new Notification.Action.Builder(null, "Turn off", offPi).build());
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTE_SNOOZE, b.build()); } catch (Exception ignored) {}
    }

    private void dismiss(boolean timedOut) {
        List<String> ids = ringingIds;
        if (ids == null) { stopSelf(); return; }
        JSONObject al = first(this, ids);
        AlarmStore.dismiss(this, ids);
        finishRing();
        if (timedOut) {   // nobody stopped it in 10 minutes: leave a note so it isn't a mystery
            String label = al == null ? "" : al.optString("label", "").trim();
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, Scheduler.CH_INFO) : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.dawn_note).setContentTitle("Missed alarm")
                .setContentText((al == null ? "" : AlarmStore.fmtHM(this, al.optInt("h"), al.optInt("m"), true)) + (label.isEmpty() ? "" : " · " + label)
                    + " rang for " + (ringMs / 60_000) + (ringMs == 60_000 ? " minute" : " minutes") + " and stopped")
                .setColor(0xFFFFFFFF).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 15, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTE_MISSED, b.build()); } catch (Exception ignored) {}
        }
    }

    // ---------------- sound preview from the editor ----------------
    private void preview(String sound) {
        if (ringingIds != null) return;
        Scheduler.channels(this);
        previewOnly = true;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, Scheduler.CH_INFO) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.dawn_note).setContentTitle("Playing a sound preview");
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_RING, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTE_RING, b.build());
        playSound(sound, false);
        h.postDelayed(() -> { if (previewOnly && ringingIds == null) { stopSound(); if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); } }, 6000);
    }

    // Swiping Dawn away from the recent apps while an alarm rings turns the alarm off (an alarm with
    // "solve to dismiss" keeps ringing, since its sum still has to be answered). Only Dawn's own app counts:
    // the alarm screen closing itself after Snooze or Dismiss isn't someone closing the app.
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        String root = rootIntent == null || rootIntent.getComponent() == null ? "" : rootIntent.getComponent().getClassName();
        if (root.endsWith(".MainActivity")) {
            if (previewOnly && ringingIds == null) { stopSound(); if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
            else if (ringingIds != null) {
                JSONObject al = first(this, ringingIds);
                if (al == null || !al.optBoolean("challenge", false)) { vlog(this, "app closed"); dismiss(false); }
            }
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        releaseVolume();
        stopSound();
        h.removeCallbacksAndMessages(null);
        if (wake != null && wake.isHeld()) try { wake.release(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
