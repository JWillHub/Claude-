package io.github.jwillhub.dawn;

/**
 * Calming sounds, made live rather than played from a file, so they never loop or repeat a pattern
 * (a repeating loop is easy to pick out when you're using noise to mask ringing in the ears).
 * Pure Java: render() fills a stereo block. NoiseService plays it on the media volume.
 */
public final class NoiseEngine {
    public static final String[] KINDS = { "rain", "storm", "brown", "deep", "heavy", "thunder", "ocean", "falls", "cabin", "fan" };
    /** Older picks that were swapped for deeper sounds play as their nearest low one. */
    static String migrate(String k) {
        if (k == null) return "rain";
        switch (k) { case "pink": case "white": return "brown"; case "wind": return "falls"; case "fire": return "cabin"; case "stream": return "falls"; default: return k; }
    }

    final String kind;
    final float fs;
    private long seed;

    /** Level trims so every sound plays at about the same loudness (-20 dBFS RMS, measured). */
    static float trimFor(String k) {
        switch (k) {
            case "rain": return 1.06f; case "storm": return 1.0f; case "brown": return 0.90f; case "pink": return 0.47f;
            case "white": return 0.73f; case "ocean": return 1.24f; case "fan": return 0.41f; case "wind": return 1.40f;
            case "fire": return 1.0f; case "stream": return 1.80f;
            case "deep": return TRIM_DEEP; case "heavy": return TRIM_HEAVY; case "thunder": return TRIM_THUNDER; case "falls": return TRIM_FALLS; case "cabin": return TRIM_CABIN;
            default: return 1f;
        }
    }
    final float trim;

    public NoiseEngine(String kind, int rate) {
        this.kind = migrate(kind);
        this.trim = trimFor(this.kind);
        this.fs = rate;
        this.seed = System.nanoTime() | 1L;
        l = new Ch(); r = new Ch();
        for (int i = 0; i < drops.length; i++) drops[i] = new Drop();
        for (int i = 0; i < bubbles.length; i++) bubbles[i] = new Bubble();
        windL = new Svf(); windR = new Svf();
        surfL = new Svf(); surfR = new Svf();
        thunderF = new Svf();
        nextThunder = (long) (fs * (4 + 10 * rnd01()));
        waveLen = (long) (fs * 9);
    }

    // ---------- small tools ----------
    float rnd() {   // white noise, -1..1
        seed ^= seed << 13; seed ^= seed >>> 7; seed ^= seed << 17;
        return (seed >>> 40) / (float) (1L << 23) - 1f;
    }
    float rnd01() { return (rnd() + 1f) * 0.5f; }
    static float onePole(float fc, float fs) { return (float) (1 - Math.exp(-2 * Math.PI * fc / fs)); }

    /** State-variable filter (topology-preserving), stable while its frequency moves. */
    static final class Svf {
        float ic1, ic2, a1, a2, a3, k, low, band, high;
        void set(float fc, float q, float fs) {
            float g = (float) Math.tan(Math.PI * Math.min(fc, fs * 0.45f) / fs);
            k = 1f / q; a1 = 1f / (1f + g * (g + k)); a2 = g * a1; a3 = g * a2;
        }
        float run(float x) {
            float v3 = x - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3;
            ic1 = 2 * v1 - ic1; ic2 = 2 * v2 - ic2;
            low = v2; band = v1; high = x - k * v1 - v2;
            return v2;
        }
    }

    /** Per-channel noise colours. */
    final class Ch {
        float b0, b1, b2, brown, lp1, lp2, hp1, hpPrev;
        float pink(float w) {
            b0 = 0.99765f * b0 + w * 0.0990460f;
            b1 = 0.96300f * b1 + w * 0.2965164f;
            b2 = 0.57000f * b2 + w * 1.0526913f;
            return (b0 + b1 + b2 + w * 0.1848f) * 0.2f;
        }
        float brown(float w) { brown = (brown + 0.02f * w) / 1.02f; return brown * 3.5f; }
    }
    final Ch l, r;

    /** Slowly wandering value between 0 and 1 (gusts, swells). */
    final class Drift {
        float v, target, rate;
        Drift(float start, float seconds) { v = target = start; rate = 1f / (seconds * fs); }
        float step() {
            if (rnd01() < rate) target = rnd01();      // a new aim every `seconds` on average
            v += (target - v) * rate * 2;              // glide there over about half that
            return v;
        }
    }

    // ---------- rain drops and fire crackles ----------
    final class Drop {
        float amp, decay, pan, env; boolean on; final Svf f = new Svf();
        void start(float a, float fc, float q, float tauMs) {
            amp = a; env = 1; on = true; pan = rnd01();
            decay = (float) Math.exp(-1.0 / (tauMs * 0.001 * fs));
            f.ic1 = f.ic2 = 0; f.set(fc, q, fs);
        }
    }
    final Drop[] drops = new Drop[40];
    void spawn(float a, float fc, float q, float tauMs) {
        for (Drop d : drops) if (!d.on) { d.start(a, fc, q, tauMs); return; }
    }

    // ---------- stream bubbles ----------
    final class Bubble {
        boolean on; float ph, f, df, env, decay, amp, pan;
    }
    final Bubble[] bubbles = new Bubble[16];

    // ---------- sound state ----------
    final Svf windL, windR, surfL, surfR, thunderF;
    Drift gustL, gustR, toneL, toneR, swell, bedMod;
    long t;
    // thunder
    long nextThunder; float thEnv, thAttack, thDecay, thCut, thCutDecay, thAmp; boolean thRising; float thFlutter, thFlutterT;
    // ocean
    long waveT, waveLen; float wavePeak = 1f;
    float fanPhase;

    private void lazy() {
        if (gustL != null) return;
        gustL = new Drift(0.5f, 3f); gustR = new Drift(0.5f, 3.4f);
        toneL = new Drift(0.4f, 5f); toneR = new Drift(0.45f, 5.5f);
        swell = new Drift(0.5f, 8f); bedMod = new Drift(0.6f, 4f);
    }

    /** Fills n stereo frames. Output is around -18 dBFS RMS and kept under 0 dBFS. */
    public void render(float[] outL, float[] outR, int n) {
        lazy();
        for (int i = 0; i < n; i++, t++) {
            float a, b;
            switch (kind) {
                case "white": { a = white(l); b = white(r); break; }
                case "pink": { a = l.pink(rnd()) * 0.62f; b = r.pink(rnd()) * 0.62f; break; }
                case "brown": { a = l.brown(rnd()) * 0.55f; b = r.brown(rnd()) * 0.55f; break; }
                case "fan": { float[] s = fan(); a = s[0]; b = s[1]; break; }
                case "ocean": { float[] s = ocean(); a = s[0]; b = s[1]; break; }
                case "wind": { float[] s = wind(); a = s[0]; b = s[1]; break; }
                case "fire": { float[] s = fire(); a = s[0]; b = s[1]; break; }
                case "stream": { float[] s = stream(); a = s[0]; b = s[1]; break; }
                case "storm": { float[] s = rain(true); a = s[0]; b = s[1]; break; }
                case "deep": { float[] s = deep(); a = s[0]; b = s[1]; break; }
                case "heavy": { float[] s = heavy(); a = s[0]; b = s[1]; break; }
                case "thunder": { float[] s = farThunder(); a = s[0]; b = s[1]; break; }
                case "falls": { float[] s = falls(); a = s[0]; b = s[1]; break; }
                case "cabin": { float[] s = cabin(); a = s[0]; b = s[1]; break; }
                default: { float[] s = rain(false); a = s[0]; b = s[1]; }
            }
            outL[i] = soft(a * trim); outR[i] = soft(b * trim);
        }
    }
    static float soft(float x) { return x > 0.7f || x < -0.7f ? (float) Math.tanh(x) : x; }
    private final float[] pair = new float[2];

    private float white(Ch c) {   // white, softened a touch at the very top so it isn't harsh
        float w = rnd();
        c.lp1 += (w - c.lp1) * 0.6f;
        return c.lp1 * 0.36f;
    }

    private float[] fan() {
        // a steady low rush with a faint turn of the blades
        fanPhase += 6.5f / fs; if (fanPhase > 1) fanPhase -= 1;
        float m = 1f + 0.035f * (float) Math.sin(2 * Math.PI * fanPhase);
        float k = onePole(700, fs);
        l.lp1 += (l.pink(rnd()) - l.lp1) * k; r.lp1 += (r.pink(rnd()) - r.lp1) * k;
        pair[0] = (l.brown(rnd()) * 0.32f + l.lp1 * 0.9f) * m;
        pair[1] = (r.brown(rnd()) * 0.32f + r.lp1 * 0.9f) * m;
        return pair;
    }

    private float[] rain(boolean storm) {
        float rate = storm ? 170f : 95f;                // drops a second
        if (rnd01() < rate / fs) {
            float big = rnd01();
            spawn((0.08f + 0.5f * big * big) * (storm ? 1.1f : 1f), 1800 + 5200 * rnd01(), 1.4f + 2 * rnd01(), 2 + 10 * rnd01());
        }
        float bed = 0.75f + 0.5f * bedMod.step();
        // steady patter: pink noise without its low end
        float pl = l.pink(rnd()), pr = r.pink(rnd());
        float hk = onePole(500, fs);
        l.hp1 += (pl - l.hp1) * hk; r.hp1 += (pr - r.hp1) * hk;
        float a = (pl - l.hp1) * 0.30f * bed, b = (pr - r.hp1) * 0.30f * bed;
        // a low wash under it
        a += l.brown(rnd()) * (storm ? 0.09f : 0.05f); b += r.brown(rnd()) * (storm ? 0.09f : 0.05f);
        for (Drop d : drops) {
            if (!d.on) continue;
            d.f.run(rnd()); float s = d.f.band * d.amp * d.env;
            a += s * (1 - d.pan) * 1.6f; b += s * d.pan * 1.6f;
            d.env *= d.decay; if (d.env < 0.001f) d.on = false;
        }
        if (storm) { float th = thunder(); a += th; b += th * 0.92f; }
        pair[0] = a * (storm ? 0.8f : 0.95f); pair[1] = b * (storm ? 0.8f : 0.95f);
        return pair;
    }

    private float thunder() {
        if (t >= nextThunder && thEnv < 0.01f && !thRising) {
            boolean near = rnd01() < 0.35f;
            thAmp = near ? 0.9f + 0.4f * rnd01() : 0.35f + 0.35f * rnd01();
            thCut = near ? 1400 + 800 * rnd01() : 380 + 250 * rnd01();
            thCutDecay = (float) Math.exp(-1.0 / (fs * (near ? 0.6 : 1.2)));
            thAttack = 1f / (fs * (near ? 0.04f : 0.35f + 0.5f * rnd01()));
            thDecay = (float) Math.exp(-1.0 / (fs * (2.5 + 3.5 * rnd01())));
            thRising = true;
            nextThunder = t + (long) (fs * (14 + 34 * rnd01()));
        }
        if (thRising) { thEnv += thAttack; if (thEnv >= 1) { thEnv = 1; thRising = false; } }
        else thEnv *= thDecay;
        if (thEnv < 0.0005f) return 0;
        thCut = Math.max(70, thCut * thCutDecay + 70 * (1 - thCutDecay));
        // rolling, uneven rumble
        thFlutterT += 1;
        if (thFlutterT > fs / 7) { thFlutterT = 0; thFlutter = 0.45f + 0.55f * rnd01(); }
        thunderF.set(thCut, 0.8f, fs);
        float s = thunderF.run(rnd());
        return s * thEnv * thAmp * (0.55f + 0.45f * thFlutter) * 5.0f;
    }

    private float[] ocean() {
        // one wave: rises over a few seconds, breaks, washes out; the next arrives a little different
        if (++waveT >= waveLen) { waveT = 0; waveLen = (long) (fs * (7 + 6 * rnd01())); wavePeak = 0.6f + 0.4f * rnd01(); }
        float p = waveT / (float) waveLen, e;
        if (p < 0.38f) { float x = p / 0.38f; e = x * x * (3 - 2 * x); }
        else { float x = (p - 0.38f) / 0.62f; e = (float) Math.exp(-3.2 * x) * (1 - x * 0.2f); }
        e = 0.12f + 0.88f * e * wavePeak;
        float fc = 250 + 2600 * e * e;
        surfL.set(fc, 0.7f, fs); surfR.set(fc * 0.93f, 0.7f, fs);
        float nl = l.pink(rnd()) + l.brown(rnd()) * 0.5f, nr = r.pink(rnd()) + r.brown(rnd()) * 0.5f;
        pair[0] = surfL.run(nl) * e * 0.62f;
        pair[1] = surfR.run(nr) * e * 0.62f;
        return pair;
    }

    private float[] wind() {
        float gl = gustL.step(), gr = gustR.step();
        windL.set(220 + 800 * toneL.step(), 1.6f + 2 * gl, fs);
        windR.set(220 + 800 * toneR.step(), 1.6f + 2 * gr, fs);
        windL.run(rnd()); windR.run(rnd());
        float ampL = 0.25f + 0.95f * gl * gl, ampR = 0.25f + 0.95f * gr * gr;
        pair[0] = windL.band * ampL * 0.55f + l.brown(rnd()) * 0.06f;
        pair[1] = windR.band * ampR * 0.55f + r.brown(rnd()) * 0.06f;
        return pair;
    }

    private float[] fire() {
        // a soft roar, a little hiss, and crackles (sometimes in quick bunches)
        if (rnd01() < 5.5f / fs) {
            int bunch = rnd01() < 0.3f ? 2 + (int) (rnd01() * 4) : 1;
            for (int k = 0; k < bunch; k++) spawn(0.15f + 0.65f * rnd01() * rnd01(), 1800 + 4500 * rnd01(), 0.9f, 0.6f + 2.5f * rnd01());
        }
        float k = onePole(320, fs);
        l.lp1 += (l.brown(rnd()) - l.lp1) * k; r.lp1 += (r.brown(rnd()) - r.lp1) * k;
        float flick = 0.7f + 0.6f * bedMod.step();
        float a = l.lp1 * 0.55f * flick, b = r.lp1 * 0.55f * flick;
        float hl = l.pink(rnd()), hr = r.pink(rnd());
        float hk = onePole(3000, fs);
        l.hp1 += (hl - l.hp1) * hk; r.hp1 += (hr - r.hp1) * hk;
        a += (hl - l.hp1) * 0.05f; b += (hr - r.hp1) * 0.05f;
        for (Drop d : drops) {
            if (!d.on) continue;
            d.f.run(rnd()); float s = d.f.high * d.amp * d.env;
            a += s * (1 - d.pan) * 1.4f; b += s * d.pan * 1.4f;
            d.env *= d.decay; if (d.env < 0.001f) d.on = false;
        }
        pair[0] = a; pair[1] = b;
        return pair;
    }

    private float[] stream() {
        // water over stones: a bright wash plus lots of tiny rising bubbles
        if (rnd01() < 45f / fs) for (Bubble bb : bubbles) if (!bb.on) {
            bb.on = true; bb.ph = 0; bb.f = 350 + 1100 * rnd01() * rnd01();
            bb.df = bb.f * (1.5f + 2f * rnd01()) / fs; bb.env = 1; bb.amp = 0.04f + 0.1f * rnd01();
            bb.decay = (float) Math.exp(-1.0 / (fs * (0.012 + 0.03 * rnd01()))); bb.pan = rnd01();
            break;
        }
        float mod = 0.7f + 0.6f * swell.step();
        surfL.set(1800, 0.5f, fs); surfR.set(1700, 0.5f, fs);
        surfL.run(l.pink(rnd())); surfR.run(r.pink(rnd()));
        float a = surfL.band * 0.55f * mod, b = surfR.band * 0.55f * mod;
        for (Bubble bb : bubbles) {
            if (!bb.on) continue;
            bb.ph += bb.f / fs; bb.f += bb.df;
            float s = (float) Math.sin(2 * Math.PI * bb.ph) * bb.amp * bb.env;
            a += s * (1 - bb.pan); b += s * bb.pan;
            bb.env *= bb.decay; if (bb.env < 0.002f) bb.on = false;
        }
        pair[0] = a; pair[1] = b;
        return pair;
    }

    // ---------- deeper sounds (nothing much above a few hundred Hz, so they mask without any hiss) ----------
    static final float TRIM_DEEP = 0.82f, TRIM_HEAVY = 0.40f, TRIM_THUNDER = 0.65f, TRIM_FALLS = 0.37f, TRIM_CABIN = 0.385f;
    float dl1, dl2, dr1, dr2; double humA, humB;

    private float[] deep() {
        // brown noise with its upper end rolled off twice: a dark, round rumble
        float k = onePole(140, fs);
        dl1 += (l.brown(rnd()) - dl1) * k; dr1 += (r.brown(rnd()) - dr1) * k;
        dl2 += (dl1 - dl2) * k; dr2 += (dr1 - dr2) * k;
        pair[0] = dl2; pair[1] = dr2;
        return pair;
    }

    private float[] heavy() {
        // a downpour heard from indoors: a thick low wash and dull, heavy drops, none of the bright patter
        if (rnd01() < 140f / fs) spawn(0.25f + 0.6f * rnd01(), 180 + 650 * rnd01(), 1.2f + rnd01(), 8 + 20 * rnd01());
        float bed = 0.8f + 0.4f * bedMod.step();
        float k = onePole(650, fs);
        l.lp1 += (l.pink(rnd()) - l.lp1) * k; r.lp1 += (r.pink(rnd()) - r.lp1) * k;
        float a = (l.lp1 * 0.9f + l.brown(rnd()) * 0.35f) * bed, b = (r.lp1 * 0.9f + r.brown(rnd()) * 0.35f) * bed;
        for (Drop d : drops) {
            if (!d.on) continue;
            d.f.run(rnd()); float s = d.f.band * d.amp * d.env;
            a += s * (1 - d.pan) * 1.2f; b += s * d.pan * 1.2f;
            d.env *= d.decay; if (d.env < 0.001f) d.on = false;
        }
        pair[0] = a; pair[1] = b;
        return pair;
    }

    private float[] farThunder() {
        // far-off thunder rolling every so often over a soft, low rain
        if (t >= nextThunder && thEnv < 0.01f && !thRising) {
            thAmp = 0.5f + 0.5f * rnd01();
            thCut = 200 + 220 * rnd01();
            thCutDecay = (float) Math.exp(-1.0 / (fs * 1.6));
            thAttack = 1f / (fs * (0.6f + 0.9f * rnd01()));
            thDecay = (float) Math.exp(-1.0 / (fs * (4 + 4 * rnd01())));
            thRising = true;
            nextThunder = t + (long) (fs * (9 + 16 * rnd01()));
        }
        if (thRising) { thEnv += thAttack; if (thEnv >= 1) { thEnv = 1; thRising = false; } }
        else thEnv *= thDecay;
        thCut = Math.max(60, thCut * thCutDecay + 60 * (1 - thCutDecay));
        thFlutterT += 1;
        if (thFlutterT > fs / 5) { thFlutterT = 0; thFlutter = 0.5f + 0.5f * rnd01(); }
        float th = 0;
        if (thEnv > 0.0005f) { thunderF.set(thCut, 0.8f, fs); th = thunderF.run(rnd()) * thEnv * thAmp * (0.6f + 0.4f * thFlutter) * 4.2f; }
        float k = onePole(420, fs);
        l.lp1 += (l.pink(rnd()) - l.lp1) * k; r.lp1 += (r.pink(rnd()) - r.lp1) * k;
        pair[0] = l.lp1 * 0.55f + l.brown(rnd()) * 0.22f + th;
        pair[1] = r.lp1 * 0.55f + r.brown(rnd()) * 0.22f + th * 0.92f;
        return pair;
    }

    private float[] falls() {
        // a waterfall in the distance: a deep, steady roar that swells a little
        float m = 0.82f + 0.36f * swell.step();
        surfL.set(380, 0.6f, fs); surfR.set(350, 0.6f, fs);
        surfL.run(l.pink(rnd()) + l.brown(rnd()) * 0.6f); surfR.run(r.pink(rnd()) + r.brown(rnd()) * 0.6f);
        pair[0] = surfL.low * m; pair[1] = surfR.low * m;
        return pair;
    }

    private float[] cabin() {
        // inside a plane at night: a steady low engine drone
        humA += 96.0 / fs; if (humA > 1) humA -= 1; humB += 192.6 / fs; if (humB > 1) humB -= 1;
        float k = onePole(300, fs);
        l.lp1 += (l.pink(rnd()) - l.lp1) * k; r.lp1 += (r.pink(rnd()) - r.lp1) * k;
        l.lp2 += (l.lp1 - l.lp2) * k; r.lp2 += (r.lp1 - r.lp2) * k;
        float hum = (float) (Math.sin(2 * Math.PI * humA) + 0.5 * Math.sin(2 * Math.PI * humB)) * 0.018f * (0.85f + 0.3f * bedMod.step());
        pair[0] = l.lp2 * 1.1f + l.brown(rnd()) * 0.25f + hum;
        pair[1] = r.lp2 * 1.1f + r.brown(rnd()) * 0.25f + hum;
        return pair;
    }
}
