package io.github.jwillhub.dawn;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

// Plays a calming sound (rain, brown noise...) made live by NoiseEngine, on the media volume, until it's stopped,
// its sleep timer runs out (it fades out over the last half minute) or an alarm rings.
public class NoiseService extends Service {
    static final String ACTION_PLAY = "calmPlay", ACTION_STOP = "calmStop", ACTION_VOLUME = "calmVolume";
    static final int NOTE_CALM = 44;
    static final int RATE = 48000;

    // what's playing (read by the app's screens)
    static volatile String kind = null;
    static volatile float volume = 0.6f;
    static volatile long endsAt = 0;          // 0 = no timer
    static volatile boolean untilAlarm = false;
    static volatile String kind2 = null;     // a second sound mixed in, or null
    static volatile float volume2 = 0.5f;
    static volatile boolean stopping = false;   // Stop was pressed: screens show it stopped at once, while the last few ms play out
    private static NoiseService self;

    private volatile Thread worker;
    private volatile boolean running;
    private volatile float gain = 0f;         // what's applied now (moves smoothly toward the target)
    private volatile long fadeOutFrom = 0, fadeOutMs = 0;
    private PowerManager.WakeLock wake;

    @Override public IBinder onBind(Intent i) { return null; }

    static boolean playing() { return kind != null && !stopping; }

    /** An alarm is about to ring: fade the calming sound out quickly. */
    static void stopForAlarm(Context c) {
        NoiseService s = self;
        if (s != null && kind != null) s.fadeOut(1500);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_PLAY.equals(a)) {
            String k = intent.getStringExtra("kind");
            volume = clamp(intent.getFloatExtra("volume", volume));
            int minutes = intent.getIntExtra("minutes", 0);
            untilAlarm = intent.getBooleanExtra("untilAlarm", false);
            if (intent.hasExtra("kind2")) { String k2 = intent.getStringExtra("kind2"); kind2 = k2 == null || k2.isEmpty() ? null : NoiseEngine.migrate(k2); }
            volume2 = clamp(intent.getFloatExtra("volume2", volume2));
            long now = System.currentTimeMillis();
            endsAt = minutes > 0 ? now + minutes * 60_000L : 0;
            if (untilAlarm) {
                AlarmStore.Next n = AlarmStore.next(this, now);
                endsAt = n.time > now ? n.time : (minutes > 0 ? endsAt : 0);
            }
            start(k);
        } else if (ACTION_VOLUME.equals(a)) {
            volume = clamp(intent.getFloatExtra("volume", volume));
            if (kind == null) stopSelf();
        } else if (ACTION_STOP.equals(a)) {
            // stops right away: a few hundredths of a second down to silence, just enough to avoid a click
            if (kind != null) fadeOut(Math.min(60, intent.getLongExtra("fadeMs", 60))); else stopAll();
        } else if (kind == null) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    private void start(String k) {
        self = this;
        kind = NoiseEngine.migrate(k);
        stopping = false;
        fadeOutFrom = 0;
        Scheduler.channels(this);
        startForegroundNote();
        if (wake == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dawn:calm");
            wake.setReferenceCounted(false);
        }
        long hold = endsAt > 0 ? Math.max(60_000, endsAt - System.currentTimeMillis() + 120_000) : 12 * 3600_000L;
        wake.acquire(hold);
        // swap the sound in place if one is already playing
        CalmTile.refresh(this);
        if (worker != null && worker.isAlive() && running) { engineSwap = kind; return; }
        running = true;
        final int myGen = ++gen;
        worker = new Thread(() -> loop(myGen), "dawn-calm");
        worker.setPriority(Thread.MAX_PRIORITY);
        worker.start();
    }
    private volatile String engineSwap = null;
    private volatile int gen = 0;

    private void loop(int myGen) {
        int frames = 1024;
        int minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT);
        AudioTrack track;
        try {
            track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(Math.max(minBuf, frames * 8 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        } catch (Exception e) { if (gen == myGen) stopAll(); return; }
        NoiseEngine eng = new NoiseEngine(kind, RATE), next = null, eng2 = null;
        String eng2Kind = null;
        float g2 = 0f;
        float[] L = new float[frames], R = new float[frames], Ln = new float[frames], Rn = new float[frames], L2 = new float[frames], R2 = new float[frames], out = new float[frames * 2];
        float swap = 0;   // crossfade position when changing sounds
        gain = 0f;
        track.play();
        while (running && gen == myGen) {
            String sw = engineSwap;
            if (sw != null) { engineSwap = null; next = new NoiseEngine(sw, RATE); swap = 0; }
            eng.render(L, R, frames);
            if (next != null) next.render(Ln, Rn, frames);
            long now = System.currentTimeMillis();
            // the target level: the chosen volume, eased out over the last 30 s of a timer, or a quick fade on Stop
            float target = volume * volume;   // feels even across the slider
            if (endsAt > 0) {
                long left = endsAt - now;
                if (left <= 0) { running = false; break; }
                if (left < 30_000) target *= left / 30_000f;
            }
            if (fadeOutFrom > 0) {
                float p = (now - fadeOutFrom) / (float) Math.max(1, fadeOutMs);
                if (p >= 1) { running = false; break; }
                target *= 1 - p;
            }
            float g0 = gain, g1 = fadeOutFrom > 0 ? target : g0 + (target - g0) * 0.35f;   // comes up in about a fifth of a second
            // the mixed-in sound: fades out before it changes, then fades the new one in
            String want2 = kind2;
            if (want2 != null && eng2 == null) { eng2 = new NoiseEngine(want2, RATE); eng2Kind = want2; g2 = 0; }
            float t2 = (want2 != null && want2.equals(eng2Kind)) ? volume2 * volume2 : 0f;
            float h0 = g2, h1 = h0 + (t2 - h0) * 0.35f;
            if (eng2 != null) {
                eng2.render(L2, R2, frames);
                if (t2 == 0f && h1 < 0.0005f) { eng2 = null; eng2Kind = null; h1 = 0; }
            }
            for (int i = 0; i < frames; i++) {
                float g = g0 + (g1 - g0) * i / frames;
                float a = L[i], b = R[i];
                if (next != null) {
                    float x = Math.min(1f, swap + i / (RATE * 0.25f));
                    a = a * (1 - x) + Ln[i] * x; b = b * (1 - x) + Rn[i] * x;
                }
                if (eng2 != null || h0 > 0) {
                    float m = (h0 + (h1 - h0) * i / frames);
                    a += L2[i] * m; b += R2[i] * m;
                }
                a *= g; b *= g;
                // two sounds together can get loud: round off the peaks softly
                if (a > 0.8f || a < -0.8f) a = (float) Math.tanh(a);
                if (b > 0.8f || b < -0.8f) b = (float) Math.tanh(b);
                out[2 * i] = a; out[2 * i + 1] = b;
            }
            if (next != null) { swap += frames / (RATE * 0.25f); if (swap >= 1) { eng = next; next = null; } }
            gain = g1; g2 = h1;
            track.write(out, 0, out.length, AudioTrack.WRITE_BLOCKING);
        }
        try { track.pause(); track.flush(); track.release(); } catch (Exception ignored) {}
        if (gen == myGen) stopAll();   // not when a newer sound has already taken over
    }

    private void fadeOut(long ms) {
        fadeOutMs = ms;
        fadeOutFrom = System.currentTimeMillis();
        if (!running) stopAll();
    }

    private void stopAll() {
        running = false;
        kind = null; endsAt = 0; untilAlarm = false; stopping = false;
        if (self == this) self = null;
        CalmTile.refresh(this);
        if (wake != null && wake.isHeld()) try { wake.release(); } catch (Exception ignored) {}
        try { stopForeground(true); } catch (Exception ignored) {}
        stopSelf();
    }

    @Override public void onDestroy() {
        running = false;
        if (self == this) { self = null; kind = null; endsAt = 0; }
        if (wake != null && wake.isHeld()) try { wake.release(); } catch (Exception ignored) {}
        super.onDestroy();
    }

    static String title(String k) {
        switch (NoiseEngine.migrate(k == null ? "" : k)) {
            case "storm": return "Thunderstorm"; case "brown": return "Brown noise"; case "deep": return "Deep brown noise";
            case "heavy": return "Heavy rain"; case "thunder": return "Distant thunder"; case "ocean": return "Ocean waves";
            case "falls": return "Waterfall"; case "cabin": return "Plane cabin"; case "fan": return "Fan";
            default: return "Rain";
        }
    }

    /** Change the mixed-in sound while playing, and the notification with it. */
    static void mix(Context c, String k2, float v2) {
        kind2 = k2 == null || k2.isEmpty() ? null : NoiseEngine.migrate(k2);
        volume2 = clamp(v2);
        NoiseService s = self;
        if (s != null && kind != null) try { s.startForegroundNote(); } catch (Exception ignored) {}
    }

    private void startForegroundNote() {
        Intent openI = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 20, openI, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 21, new Intent(this, NoiseService.class).setAction(ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String sub = endsAt > 0 ? (untilAlarm ? "Stops when your alarm rings, " : "Stops at ") + AlarmStore.fmtTime(this, endsAt) : "Plays until you stop it";
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, Scheduler.CH_CALM) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.dawn_note).setContentTitle(title(kind) + (kind2 != null ? " + " + title(kind2).toLowerCase() : "")).setContentText(sub)
            .setOngoing(true).setColor(0xFFFFFFFF).setContentIntent(open).setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build());
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_CALM, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTE_CALM, n);
    }
}
