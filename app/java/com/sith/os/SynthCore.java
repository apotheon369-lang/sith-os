package com.sith.os;

/**
 * Synthia's sound: sequencer, drums, up to 48 synth voices, effects and master, rendered in chunks of 16 frames at 48 kHz.
 * Pure Java with no Android calls, so it can be tested off the phone. render() never allocates, locks or logs.
 */
final class SynthCore {
    static final int SR = 48000, N = 16, VOICES = 48, MAX = SynthSong.MAX;
    private static final float TWO_PI = (float) (2 * Math.PI), TINY = 1e-20f;
    private static final float[] SIN = new float[4097], EXP2 = new float[1025];
    static {
        for (int i = 0; i <= 4096; i++) SIN[i] = (float) Math.sin(2 * Math.PI * i / 4096);
        for (int i = 0; i <= 1024; i++) EXP2[i] = (float) Math.pow(2, i / 1024.0);
    }
    /** Sine of a phase in turns, 0 to 1. */
    static float sin(float p) { float x = p * 4096; int i = (int) x; return SIN[i] + (SIN[i + 1] - SIN[i]) * (x - i); }
    private static float exp2(float x) {
        if (x < -30) return 0; if (x > 30) x = 30;
        int i = (int) Math.floor(x); float f = (x - i) * 1024; int k = Math.min(1023, (int) f);
        return (EXP2[k] + (EXP2[k + 1] - EXP2[k]) * (f - k)) * (i >= 0 ? 1 << i : 1f / (1 << -i));
    }
    private static float soft(float x) { if (x > 3) return 1; if (x < -3) return -1; float q = x * x; return x * (27 + q) / (27 + 9 * q); }
    private static float db(float d) { return exp2(d * .166096f); }
    /** Hz of the A above middle C. */
    volatile float tuning = 432;
    volatile boolean metro; volatile float metroGain = .5f; /** 0 click, 1 wood, 2 cowbell, 3 hat. */ volatile int metroKind;
    /** How many synth notes may sound together, up to VOICES. */
    volatile int poly = 24;
    /** Synth voices run at twice the rate and are filtered back down, which keeps folds, FM, ring and drive free of false tones. */
    volatile boolean ultra;
    /** Only for the ears, never in an export: volume, one channel, and overtones that let a small speaker suggest deep bass. */
    volatile float monitor = 1; volatile boolean mono, small;
    /** The one track that reaches the mix, for exporting stems, or -1 for all. The others still duck it. */
    volatile int only = -1;
    private float hz(float note) { return tuning * exp2((note - 69) / 12); }

    volatile SynthSong song = SynthSong.fresh();
    /** The sample of each drum track and the sound file of each audio track, or null. Replaced as a whole. */
    volatile float[][] bank = new float[MAX][], clips = new float[MAX][];
    /** Where a finger on the 3D synth bends a track to: octaves of brightness, shape 0 to 1, shiver 0 to 1. */
    final float[][] touch = new float[MAX][3]; private final float[][] bent = new float[MAX][3];
    /** Peak of each track, the reverb and the echo since the last decay, for the meters. */
    final float[] peak = new float[MAX + 2];
    volatile float masterPeak;
    volatile int step = -1, pattern = 0;
    /** How far the current step has run, 0 to 1. */
    volatile float phase;
    boolean playing;
    /** True while the arrangement plays instead of one pattern. */
    volatile boolean songMode;
    /** Step of the arrangement, -1 while it doesn't play. */
    volatile int songStep = -1;
    private int chainAt, stopAfter = -1;

    private final float[] bl = new float[N], br = new float[N], ml = new float[N], mr = new float[N], rs = new float[N], dsL = new float[N], dsR = new float[N];
    private final Voice[] voices = new Voice[VOICES];
    private int age;

    SynthCore() { for (int i = 0; i < VOICES; i++) voices[i] = new Voice(); }

    // ---------------------------------------------------------------- control, on the audio thread only

    /** Plays the arrangement from a bar. */
    void playSong(int bar) { play(); songMode = true; songStep = bar * 16 - 1; }
    void play() { held = false; countIn = 0; songMode = false; songStep = -1; allOff(); playing = true; pattern = first(); step = -1; toNext = 0; stopAfter = -1; for (int t = 0; t < WAIT; t++) pLeft[t] = 0; }
    void pause() { held = false; playing = false; songStep = -1; step = -1; for (int t = 0; t < WAIT; t++) pLeft[t] = 0; allOff(); }
    /** Plays this many steps, then stops by itself: for export. */
    void play(int steps, boolean song) { if (song) playSong(0); else play(); stopAfter = steps; }
    void allOff() { java.util.Arrays.fill(cEnd, true); for (Voice v : voices) if (v.on) v.release(); }
    private int first() { chainAt = 0; int[] c = song.chain; return c != null && c.length > 0 ? c[0] : song.current; }
    /** True while anything but reverb can still sound. */
    boolean busy() {
        if (playing || click > 0) return true;
        for (Voice v : voices) if (v.on) return true;
        for (int i = 0; i < MAX; i++) if (dPos[i] >= 0) return true;
        for (float[] b : cBuf) if (b != null) return true;
        return false;
    }

    void pad(int t, float vel, int off) { hit(t, 60, vel, off, -1); }
    /** stop: samples until the hit is cut off, -1 lets it ring out. Note 60 is the sound's own pitch. */
    private void hit(int t, int note, float vel, int off, int stop) {
        if (t < 0 || t >= MAX) return; float[] b = bank[t]; if (b == null) return; SynthSong s = song;
        dRes[t] += dLast[t]; dLast[t] = 0; dRate[t] = note == 60 ? 1 : exp2((note - 60) / 12f);
        dBuf[t] = b; dPos[t] = 0; dOff[t] = off; dGain[t] = vel * (.35f + .65f * vel); dFade[t] = 1; dChoke[t] = false; dStop[t] = stop; dPart[t] = 0; dEnv[t] = 1;
        if (s.src[t] == SynthSong.HAT) for (int i = 0; i < s.count; i++) { int o = s.order[i]; if (s.src[o] == SynthSong.OPEN) dChoke[o] = true; }
        if (s.src[t] == SynthSong.KICK && s.heard(t)) duckTo = 1;
    }
    /** hold in samples; -1 until noteOff. */
    void noteOn(int t, int midi, float vel, int hold) { noteOn(t, midi, vel, hold, false); }
    /** A chord note gets a voice of its own even on a sound that plays one note at a time. */
    void noteOn(int t, int midi, float vel, int hold, boolean chord) {
        if (t < 0 || t >= MAX) return; if (song.drum(t)) { hit(t, midi, vel, 0, -1); return; } if (!song.synth(t)) return;
        SynthPatch p = sound(t); Voice v = null;
        if (p.mono && !chord) for (Voice x : voices) if (x.on && x.tr == t) { if (v == null || x.age > v.age) v = x; }
        if (v != null && v.p == p) { v.again(midi, vel, hold); v.age = ++age; return; }
        v = null;
        int most = Math.max(1, Math.min(VOICES, poly));
        for (int i = 0; i < most; i++) if (!voices[i].on) { v = voices[i]; break; }
        if (v == null) for (int i = 0; i < most; i++) { Voice x = voices[i]; if (!x.gate && (v == null || x.env < v.env)) v = x; }
        if (v == null) for (int i = 0; i < most; i++) { Voice x = voices[i]; if (v == null || x.age < v.age) v = x; }
        v.start(p, t, midi, vel, hold); v.age = ++age;
    }
    void noteOff(int t, int midi) { for (Voice v : voices) if (v.on && v.gate && v.hold < 0 && v.tr == t && v.note == midi) v.release(); }
    private SynthPatch sound(int t) { SynthPatch c = song.own[t]; return c != null ? c : SynthPatch.preset(song.patch[t]); }

    // ---------------------------------------------------------------- sequencer

    private double toNext;
    /** The note each track is about to play. */
    private static final int WAIT = MAX;
    private final int[] pLeft = new int[WAIT], pHold = new int[WAIT], pChord = new int[WAIT], pNote = new int[WAIT], pPat = new int[WAIT], pStep = new int[WAIT], pMost = new int[WAIT];
    private final double[] pNext = new double[WAIT], pGap = new double[WAIT];
    private final float[] pVel = new float[WAIT];
    private final float[][] cBuf = new float[MAX][]; private final int[] cPos = new int[MAX], cOff = new int[MAX]; private final float[] cFade = new float[MAX], cPart = new float[MAX]; private final boolean[] cEnd = new boolean[MAX];
    private boolean clip(int t) {
        float[] b = cBuf[t]; if (b == null) return false; int pos = cPos[t], last = b.length - 1; float f = cFade[t], u = cPart[t], rate = strips[t].rate; boolean end = cEnd[t]; for (int i = 0; i < N; i++) bl[i] = br[i] = 0;
        for (int i = cOff[t]; i < N; i++) { if (pos >= last || end && f < .001f) { b = null; break; } float x = (b[pos] + (b[pos + 1] - b[pos]) * u) * f; u += rate; int k = (int) u; pos += k; u -= k; if (end) f *= .985f; bl[i] = br[i] = x; }
        cOff[t] = 0; cBuf[t] = b; cPos[t] = pos; cFade[t] = f; cPart[t] = u; return true;
    }

    private static double stepLen(SynthSong s) { return SR * 15.0 / Math.max(40, Math.min(240, s.bpm)); }

    // The metronome goes out after the limiter, so it never changes the mix.
    private int countIn, click, clickOff; private float clickPh, clickF;
    /** Plays the pattern after some bars of clicks. */
    void playCounted(int bars) { play(); countIn = 16 * Math.max(1, bars); }
    private void tock(boolean first, double at) { click = 2400; clickOff = (int) at; clickPh = 0; clickF = (metroKind == 1 ? first ? 1250f : 840f : metroKind == 2 ? first ? 845f : 587f : first ? 1760f : 1174.7f) / SR; tickOf = first; }
    private boolean tickOf; private int hiss = 7919; private float hissLow;
    private void clicks(float[] out, int o) {
        for (int i = clickOff; i < N && click > 0; i++) { float e = click / 2400f, x;
            switch (metroKind) {
                case 1: { float q = e * e * e; x = (sin(clickPh) + .4f * sin(clickPh * 2.7f % 1)) * q * q * e * .9f; break; }
                case 2: x = soft((clickPh < .5f ? 1 : -1) * .5f + (clickPh * 1.48f % 1 < .5f ? .5f : -.5f)) * e * e * .45f; break;
                case 3: { hiss ^= hiss << 13; hiss ^= hiss >>> 17; hiss ^= hiss << 5; float q = hiss * 4.6566e-10f, d = q - hissLow; hissLow = q; x = d * e * e * e * (tickOf ? e : e * e * e) * (tickOf ? .7f : .5f); break; }
                default: x = sin(clickPh) * e * e * e * .7f;
            }
            x *= metroGain; clickPh += clickF; if (clickPh >= 1) clickPh -= 1; click--; out[o + i * 2] = Math.max(-1, Math.min(1, out[o + i * 2] + x)); out[o + i * 2 + 1] = Math.max(-1, Math.min(1, out[o + i * 2 + 1] + x)); }
        clickOff = 0;
    }
    private void queue(SynthSong s, int t, int p, int st, float late, double len, int most) {
        int r = Math.max(1, Math.min(4, s.ratchet[p][t][st])); boolean drum = s.drum(t);
        pLeft[t] = r; pNext[t] = toNext + late * len; pGap[t] = (1 - late) * len / r; pVel[t] = s.vel[p][t][st] / 127f; pPat[t] = p; pStep[t] = st; pMost[t] = most;
        pNote[t] = s.note[p][t][st]; pChord[t] = drum ? 0 : s.chord[p][t][st];
        pHold[t] = (int) (drum ? s.cut[p][t][st] > 0 ? Math.max(N, (Math.min(most, s.cut[p][t][st]) - late) * len - 240) : -1 : hold(s.len[p][t][st], t, len));
    }
    private double hold(int steps, int t, double len) { return (song.ratchet[pPat[t]][t][pStep[t]] > 1 ? pGap[t] * .8 : Math.max(1, Math.min(pMost[t], steps)) * len - 240) * (.08f + .92f * strips[t].len); }
    /** One step of the arrangement. Notes end where their clip does. */
    private void arranged(SynthSong s, double len) {
        int bars = s.songLength(), ss = songStep + 1; if (bars == 0) { playing = false; step = songStep = -1; return; }
        if (ss >= bars * 16) ss = 0;
        int bar = ss / 16, at = ss % 16; float late = (at & 1) == 1 ? Math.max(0, Math.min(.6f, s.swing)) : 0;
        pattern = -1; step = -1;
        for (int i = 0; i < s.count; i++) {
            int t = s.order[i], c = s.arr[t][bar];
            if (s.clip(t)) {
                // a clip starts its sound, and starts it again on the first bar after the sound has ended
                if (at != 0) continue; boolean first = bar == 0 || s.arr[t][bar - 1] != c || songStep < 0; float[] b = clips[t];
                if (c == 0) cEnd[t] = true; else if (b != null && (first || cBuf[t] == null)) { cBuf[t] = b; cPos[t] = 0; cPart[t] = 0; cOff[t] = (int) toNext; cFade[t] = 1; cEnd[t] = false; }
                continue;
            }
            if (c == 0) continue; int st = s.barOf(t, bar) * 16 + at;
            if (pattern < 0) { pattern = c - 1; step = st; }
            if (s.vel[c - 1][t][st] <= 0 || !s.heard(t)) continue;
            int left = 16 - at; for (int b = bar + 1; b < bars && left < SynthSong.STEPS && s.arr[t][b] == c; b++) left += 16;
            queue(s, t, c - 1, st, late, len, left);
        }
        songStep = ss;
    }

    private void sequence(SynthSong s) {
        double len = stepLen(s);
        while (playing && toNext < N) {
            if (countIn > 0) { if (countIn % 4 == 0) tock(countIn % 16 == 0, toNext); countIn--; toNext += len; continue; }
            int beat = songMode ? songStep + 1 : step + 1; if (metro && beat % 4 == 0) tock(beat % 16 == 0 || beat >= s.bars * 16 && !songMode, toNext);
            if (stopAfter == 0) { held = songMode; playing = false; step = songStep = -1; return; }
            if (stopAfter > 0) stopAfter--;
            if (songMode) { arranged(s, len); toNext += len; continue; }
            int st = step + 1, n = Math.max(1, Math.min(4, s.bars)) * 16; int[] c = s.chain;
            if (st >= n) { st = 0; if (c != null && c.length > 0) { chainAt = (chainAt + 1) % c.length; } }
            if (st == 0) pattern = c != null && c.length > 0 ? c[chainAt % c.length] : s.current;
            else if (c == null || c.length == 0) pattern = s.current;
            float late = (st & 1) == 1 ? Math.max(0, Math.min(.6f, s.swing)) : 0;
            byte[][] vel = s.vel[pattern];
            for (int i = 0; i < s.count; i++) { int t = s.order[i]; if (vel[t][st] > 0 && !s.clip(t)) queue(s, t, pattern, st, late, len, SynthSong.STEPS); }
            step = st; toNext += len;
        }
        toNext -= N; phase = (float) Math.max(0, Math.min(1, 1 - toNext / len));
        for (int t = 0; t < WAIT; t++) {
            if (pLeft[t] <= 0) continue;
            while (pLeft[t] > 0 && pNext[t] < N) {
                int off = (int) pNext[t];
                if (s.drum(t)) { hit(t, pNote[t], pVel[t], off, pHold[t]); if (pHold[t] > 0) pHold[t] = Math.max(N, pHold[t] - (int) pGap[t]); }
                else {
                    int at = pStep[t] * SynthSong.EXTRA; byte[] more = s.more[pPat[t]][t], lens = s.moreLen[pPat[t]][t]; boolean many = pChord[t] > 0; for (int i = 0; i < SynthSong.EXTRA; i++) many |= more[at + i] > 0;
                    if (pChord[t] == 0) noteOn(t, pNote[t], pVel[t], pHold[t], many); else for (int x : Harmony.TONES[Math.min(pChord[t], Harmony.TONES.length) - 1]) noteOn(t, Math.min(120, pNote[t] + x), pVel[t] * .8f, pHold[t], true);
                    for (int i = 0; i < SynthSong.EXTRA; i++) if (more[at + i] > 0) noteOn(t, more[at + i], pVel[t] * .9f, (int) hold(lens[at + i], t, len), true);
                }
                pLeft[t]--; pNext[t] += pGap[t]; pVel[t] *= .9f;
            }
            pNext[t] -= N;
        }
    }

    // ---------------------------------------------------------------- drums

    private final float[][] dBuf = new float[MAX][];
    private final int[] dPos = new int[MAX], dOff = new int[MAX]; { java.util.Arrays.fill(dPos, -1); }
    private final float[] dGain = new float[MAX], dFade = new float[MAX], dLast = new float[MAX], dRes = new float[MAX], dRate = new float[MAX];
    private final boolean[] dChoke = new boolean[MAX];
    private final int[] dStop = new int[MAX]; private final float[] dPart = new float[MAX], dEnv = new float[MAX];
    private float duck, duckTo;

    private boolean drum(int t) {
        if (dPos[t] < 0 && Math.abs(dRes[t]) < 1e-5f) { dRes[t] = 0; return false; }
        float[] b = dBuf[t]; int pos = dPos[t], off = dOff[t]; float g = dGain[t], f = dFade[t], r = dRes[t], x = 0;
        if (dStop[t] > 0 && (dStop[t] -= N) <= 0) dChoke[t] = true;
        boolean choke = dChoke[t]; Strip q = strips[t];
        if (q.rate * dRate[t] != 1 || q.decay != 1 || dPart[t] != 0) {
            float u = dPart[t], e = dEnv[t], rate = q.rate * dRate[t], dec = q.decay; int last = b == null ? 0 : b.length - 1;
            for (int i = 0; i < N; i++) {
                x = 0;
                if (pos >= 0 && i >= off) {
                    if (pos < last) { x = (b[pos] + (b[pos + 1] - b[pos]) * u) * g * f * e; e *= dec; u += rate; int k = (int) u; pos += k; u -= k; if (choke) f *= .985f; } else pos = -1;
                }
                bl[i] = br[i] = x + r; r *= .97f;
            }
            if (e < 1e-4f) pos = -1; dPart[t] = u; dEnv[t] = e;
        } else for (int i = 0; i < N; i++) {
            x = 0;
            if (pos >= 0 && i >= off) {
                if (pos < b.length) { x = b[pos++] * g * f; if (choke) f *= .985f; } else pos = -1;
            }
            bl[i] = br[i] = x + r; r *= .97f;
        }
        if (f < 1e-3f) pos = -1;
        dOff[t] = 0; dPos[t] = pos; dFade[t] = f; dRes[t] = r; dLast[t] = pos < 0 ? 0 : x;
        return true;
    }

    // ---------------------------------------------------------------- synth voice

    private static float blep(float p, float d) {
        if (p < d) { p /= d; return p + p - p * p - 1; }
        if (p > 1 - d) { p = (p - 1) / d; return p * p + p + p + 1; }
        return 0;
    }
    /** Folds a wave back on itself, more with a higher bend. */
    private static float turned(float x, float bend, float mix) { float p = x * bend; p -= (float) Math.floor(p); if (p >= 1) p = 0; float m = Math.min(1, mix * 6); return x + (sin(p) * .85f - x) * m; }
    static float wave(int w, float p, float d, float pw) {
        switch (w) {
            case SynthPatch.SINE: return sin(p);
            case SynthPatch.TRI: return 1 - 4 * Math.abs(p - .5f);
            case SynthPatch.SAW: return 2 * p - 1 - blep(p, d);
            default:
                float q = p + 1 - pw; if (q >= 1) q -= 1;
                return (p < pw ? 1 : -1) + blep(p, d) - blep(q, d) - (2 * pw - 1);
        }
    }

    /** A half-band low-pass, 23 taps of which half are nothing: its middle, then the pairs one, three, five and so on away. */
    private static final float[] HALF = new float[6];
    static { double sum = 0; double[] h = new double[6]; for (int i = 0; i < 6; i++) { int d = 2 * i + 1; h[i] = Math.sin(Math.PI * d / 2) / (Math.PI * d) * (.42 + .5 * Math.cos(Math.PI * d / 12) + .08 * Math.cos(2 * Math.PI * d / 12)); sum += 2 * h[i]; } for (int i = 0; i < 6; i++) HALF[i] = (float) (h[i] * .5 / sum); }
    private static float halve(float[] b, int at) { int m = at - 11; float o = b[m & 31] * .5f; for (int i = 0; i < 6; i++) { int d = 2 * i + 1; o += HALF[i] * (b[m - d & 31] + b[m + d & 31]); } return o; }

    private final class Voice {
        SynthPatch p; boolean on, gate, stereo; int tr; int note, hold, age, n, t;
        float env, env2, vel, freqNote, target, punch, lfoPh, amp, resL, resR, lastL, lastR, norm;
        boolean rise, rise2; int seed = 22222;
        float ic1, ic2, jc1, jc2, subPh; final float[] hx = new float[32], hy = new float[32]; int hp;
        final SynthVst own = new SynthVst(); private int serial; final float[] ph1 = new float[5], ph2 = new float[5], det = new float[5], panL = new float[5], panR = new float[5];
        float aStep, dK, rK, aStep2, dK2, rK2, glideK, punchK;

        private float k(float sec) { return 1 - (float) Math.exp(-N * 4.0 / (Math.max(.003f, sec) * SR)); }
        void start(SynthPatch q, int s, int midi, float v, int h) {
            resL += lastL; resR += lastR; lastL = lastR = 0;
            p = q; tr = s; n = Math.max(1, Math.min(5, q.unison)); stereo = n > 1 && q.unisonSpread > 0 || q.engine > 0; if (q.engine > 0) { n = 1; own.start(q, ++serial, v); }
            ic1 = ic2 = jc1 = jc2 = 0; java.util.Arrays.fill(hx, 0); java.util.Arrays.fill(hy, 0); env = env2 = amp = 0; subPh = 0; lfoPh = 0;
            for (int i = 0; i < n; i++) {
                float a = n == 1 ? 0 : i / (n - 1f) - .5f;
                det[i] = exp2(a * q.unisonDetune / 1200); float w = a * 2 * q.unisonSpread * ((i & 1) == 0 ? 1 : -1);
                panL[i] = 1 - Math.max(0, w); panR[i] = 1 + Math.min(0, w);
                ph1[i] = n == 1 ? 0 : (i * .381966f) % 1; ph2[i] = n == 1 ? 0 : (i * .618034f + .25f) % 1;
            }
            norm = .8f / (float) (Math.sqrt(n) * Math.sqrt(1 + q.osc2Level * q.osc2Level + q.subLevel * q.subLevel));
            aStep = N / (Math.max(.001f, q.ampA) * SR); dK = k(q.ampD); rK = k(q.ampR);
            aStep2 = N / (Math.max(.001f, q.modA) * SR); dK2 = k(q.modD); rK2 = k(q.modR);
            glideK = q.glide <= .001f ? 1 : k(q.glide * 1.3f); punchK = 1 - k(q.pitchDecay * 2);
            freqNote = midi; on = true; fire(midi, v, h);
        }
        /** The same mono voice plays on: glides there, with a fresh attack from where its envelope is. */
        void again(int midi, float v, int h) { if (!gate) freqNote = midi; if (p.engine > 0) own.hit(p, v); fire(midi, v, h); }
        private void fire(int midi, float v, int h) { note = midi; target = midi; vel = v; hold = h; gate = rise = rise2 = true; punch = p.pitchEnv; t = 0; }
        void release() { gate = false; }

        void render() {
            SynthPatch q = p;
            if (hold >= 0 && gate) { hold -= N; if (hold < 0) { hold = 0; gate = false; } }
            if (!gate) env -= (env + .0002f) * rK; else if (rise) { env += aStep; if (env >= 1) { env = 1; rise = false; } } else env += (q.ampS - env) * dK;
            if (!gate) env2 -= env2 * rK2; else if (rise2) { env2 += aStep2; if (env2 >= 1) { env2 = 1; rise2 = false; } } else env2 += (q.modS - env2) * dK2;
            t += N; final int os = ultra ? 2 : 1; final float rate = SR * os, air = os == 2 ? q.noiseLevel * 1.4142f : q.noiseLevel;
            float lf = sin(lfoPh); if (q.lfoWave == SynthPatch.TRI) lf = 1 - 4 * Math.abs(lfoPh - .5f); else if (q.lfoWave == SynthPatch.SAW) lf = 2 * lfoPh - 1; else if (q.lfoWave == SynthPatch.SQUARE) lf = lfoPh < .5f ? 1 : -1;
            lfoPh += q.lfoRate * N / SR; if (lfoPh >= 1) lfoPh -= 1;
            lf *= q.lfoDelay <= 0 ? 1 : Math.min(1, t / (q.lfoDelay * SR));
            freqNote += (target - freqNote) * glideK; punch *= punchK;
            float[] by = bent[tr]; float f = hz(freqNote + punch + lf * (q.lfoPitch + by[2] * .7f) + strips[tr].semi) / rate, f2 = f * exp2((q.osc2Semi + q.osc2Detune / 100) / 12), fs = q.subOct <= -2 ? f / 4 : f / 2;
            float cut = q.cutoff * exp2(q.filterEnv * env2 + q.keyTrack * (freqNote - 60) / 12 + lf * (q.lfoCutoff + by[2]) + (vel - 1) * q.velToFilter * 2 + by[0]);
            cut = Math.max(25, Math.min(17000, cut));
            float g = (float) Math.tan(Math.PI * cut / rate), kq = 2 - 1.88f * Math.min(1, Math.max(0, q.resonance)), a1 = 1 / (1 + g * (g + kq)), a2 = g * a1, a3 = g * a2;
            float fm = (q.fmAmount * (1 - q.fmEnv + q.fmEnv * env2) + by[1] * 2.5f) / TWO_PI, fold = Math.min(1, q.fold + by[1] * .6f), bend = .25f + 1.2f * fold, rm = q.ring, dr = 1 + q.drive * 5, drOut = 1 / (1 + q.drive * 1.6f);
            float want = env * (.25f + .75f * vel) * vel * q.gain * (1 - q.lfoAmp * (.5f + .5f * lf)), da = (want - amp) / N, a = amp;
            float l = 0, r = 0; final boolean vst = q.engine > 0; if (vst) own.chunk(q, f, env2, lf, by[1], rate);
            for (int i = 0; i < N; i++) {
                float x = 0, y = 0;
                for (int half = 0; half < os; half++) {
                x = y = 0;
                if (vst) { own.next(); x = own.l; y = own.r; } else for (int u = 0; u < n; u++) {
                    float d1 = Math.min(.45f, f * det[u]), d2 = Math.min(.45f, f2 * det[u]);
                    float o2 = q.osc2Level > 0 || fm > 0 || rm > 0 ? wave(q.osc2Wave, ph2[u], d2, q.osc2Pw) : 0, pp = ph1[u];
                    if (fm > 0) { pp += fm * o2; pp -= (float) Math.floor(pp); if (pp >= 1) pp = 0; }
                    float o1 = wave(q.osc1Wave, pp, d1, q.osc1Pw); if (rm > 0) o1 += (o1 * o2 * 1.4f - o1) * rm; float o = o1 * q.osc1Level + o2 * q.osc2Level;
                    x += o * panL[u]; y += o * panR[u];
                    ph1[u] += d1; if (ph1[u] >= 1) ph1[u] -= 1; ph2[u] += d2; if (ph2[u] >= 1) ph2[u] -= 1;
                }
                if (q.subLevel > 0) { float o = (q.subWave == SynthPatch.SQUARE ? wave(SynthPatch.SQUARE, subPh, fs, .5f) : sin(subPh)) * q.subLevel; x += o; y += o; subPh += fs; if (subPh >= 1) subPh -= 1; }
                if (q.noiseLevel > 0) { seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5; float o = seed * 4.6566e-10f * air; x += o; y += o; }
                x = x * norm + TINY; if (fold > .01f) x = turned(x, bend, fold); if (dr > 1) x = soft(x * dr) * drOut;
                float v3 = x - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3; ic1 = 2 * v1 - ic1; ic2 = 2 * v2 - ic2;
                x = q.filterType == SynthPatch.LP ? v2 : q.filterType == SynthPatch.BP ? v1 * kq : x - kq * v1 - v2;
                if (stereo) {
                    y = y * norm + TINY; if (fold > .01f) y = turned(y, bend, fold); if (dr > 1) y = soft(y * dr) * drOut;
                    v3 = y - jc2; v1 = a1 * jc1 + a2 * v3; v2 = jc2 + a2 * jc1 + a3 * v3; jc1 = 2 * v1 - jc1; jc2 = 2 * v2 - jc2;
                    y = q.filterType == SynthPatch.LP ? v2 : q.filterType == SynthPatch.BP ? v1 * kq : y - kq * v1 - v2;
                } else y = x;
                if (os == 2) { hp = hp + 1 & 31; hx[hp] = x; hy[hp] = y; }
                }
                if (os == 2) { x = halve(hx, hp); y = stereo ? halve(hy, hp) : x; }
                a += da; l = x * a; r = y * a;
                bl[i] += l + resL; br[i] += r + resR; resL *= .97f; resR *= .97f;
            }
            amp = a; lastL = l; lastR = r;
            if (!gate && env < .0003f) { on = false; resL += l; resR += r; lastL = lastR = 0; }
        }
    }

    // ---------------------------------------------------------------- mixer, effects, master

    private final float[] gL = new float[MAX], gR = new float[MAX];
    private static final int[] FDN = {1423, 1777, 2137, 2473, 2819, 3259, 3643, 4001};
    private final float[][] fd = new float[8][4096]; private final float[] fLow = new float[8], fGain = new float[8], fo = new float[8];
    { for (int i = 0; i < 8; i++) fGain[i] = (float) Math.pow(10, -3.0 * FDN[i] / SR / 2.4); }
    private final float[][] ap = new float[2][1024]; private static final int[] AP = {241, 557};
    private int fp, dp;
    private final float[] eL = new float[65536], eR = new float[65536]; private float eTime = 18000, eLpL, eLpR;
    private final Eq low = new Eq(), mid = new Eq(), high = new Eq();
    private float dcL, dcR, comp = 0, drv;
    private static final int LOOK = 6;
    private final float[] lL = new float[N * LOOK], lR = new float[N * LOOK], req = new float[LOOK]; { for (int i = 0; i < LOOK; i++) req[i] = 1; }
    private int lp; private float lg = 1;

    /** Renders frames (a multiple of 16) of interleaved stereo. */
    void render(float[] out, int frames) { for (int o = 0; o < frames * 2; o += N * 2) chunk(out, o); }

    /** The knobs of a strip while a curve moves any of them, else null. At the end of an export they stay where the song left them, so a fade stays down. */
    private final float[][] moved = new float[SynthSong.STRIPS][], room = new float[SynthSong.STRIPS][SynthSong.KNOBS]; private boolean held;
    private void move(SynthSong s) {
        if (playing && songMode && songStep >= 0) { double at = songStep + phase; for (int i = 0; i <= s.count; i++) move(s, i == s.count ? SynthSong.ALL : s.order[i], at); }
        else if (!held) for (int i = 0; i < moved.length; i++) moved[i] = null;
    }
    private void move(SynthSong s, int strip, double at) { if (!s.moves(strip)) { moved[strip] = null; return; } s.knobsAt(strip, at, room[strip]); moved[strip] = room[strip]; }
    private float[] fx(SynthSong s, int strip) { float[] m = moved[strip]; return m != null ? m : s.fx[strip]; }
    /** Where a curve has a knob right now, as a turn from 0 to 1, or -1 when none moves it. */
    float moving(int strip, int k) { float[] m = moved[strip]; return m == null || song.lines[strip][k] == null ? -1 : Math.min(1, SynthSong.turn(k, m[k])); }

    private void chunk(float[] out, int o) {
        SynthSong s = song;
        if (playing) sequence(s); move(s);
        for (int i = 0; i < N; i++) ml[i] = mr[i] = rs[i] = dsL[i] = dsR[i] = 0;
        duck += (duckTo - duck) * .25f; if (duck > .9f) duckTo = 0; if (duckTo == 0) duck *= .9985f;
        int at = songMode ? songStep : step; float[] all = fx(s, SynthSong.ALL);
        for (int q = 0; q < s.count; q++) {
            int t = s.order[q]; strips[t].want(s, t); float[] f = fx(s, t), m = moved[t];
            float want = s.heard(t) ? m != null ? m[SynthSong.LEVEL] : s.gain[t] : 0;
            boolean sound;
            if (s.drum(t)) sound = drum(t); else if (s.clip(t)) sound = clip(t);
            else {
                float[] to = touch[t], by = bent[t]; for (int i = 0; i < 3; i++) by[i] += (to[i] - by[i]) * .03f;
                sound = false; for (Voice v : voices) if (v.tr == t && (v.on || Math.abs(v.resL) + Math.abs(v.resR) > 1e-6f)) sound = true;
                if (sound) {
                    for (int i = 0; i < N; i++) bl[i] = br[i] = 0;
                    for (Voice v : voices) if (v.tr == t) {
                        if (v.on) v.render(); else for (int i = 0; i < N; i++) { bl[i] += v.resL; br[i] += v.resR; v.resL *= .97f; v.resR *= .97f; }
                    }
                    want *= 1 - sound(t).sidechain * duck;
                }
            }
            want *= 1 - Math.min(1, f[SynthSong.PUMP] + all[SynthSong.PUMP]) * duck; if (playing && at >= 0 && phase > .5f) want *= 1 - Math.min(1, f[SynthSong.CHOP] + all[SynthSong.CHOP]);
            if (m != null) blend(s, t, sound, want, m[SynthSong.PLACE], m[SynthSong.ROOM], m[SynthSong.ECHO]); else blend(s, t, sound, want, s.pan[t], s.send[t], s.delay[t]);
        }
        echo(s); reverb(s); for (int i = 1; i < spaces.length; i++) peak[MAX] = Math.max(peak[MAX], spaces[i].run(ml, mr, .5f * s.reverbLevel)); chorus(s.chorus); phaser(s.phaser); master(s, out, o); if (click > 0) clicks(out, o);
        int w = tapAt; if (tapOf < 0) for (int i = 0; i < N; i++) tap[w + i] = (out[o + i * 2] + out[o + i * 2 + 1]) * .5f; else for (int i = 0; i < N; i++) { tap[w + i] = heard[i]; heard[i] = 0; } tapAt = w + N & TAP - 1;
        if (mono || small || monitor < .999f || monNow < .999f) ears(out, o);
    }
    private float monNow = 1, sl1, sl2, sh1, sh2, st1;
    private void ears(float[] out, int o) {
        for (int i = o; i < o + N * 2; i += 2) {
            float x = out[i], y = out[i + 1], m = (x + y) * .5f; if (mono) x = y = m;
            if (small) {
                // the deep part, bent so it has overtones, without its own low end and without fizz
                sl1 += (m - sl1) * .0155f + TINY; sl2 += (sl1 - sl2) * .0155f; float b = soft(sl2 * 5) * .5f; b += Math.abs(b) * .6f;
                sh1 += (b - sh1) * .018f + TINY; b -= sh1; sh2 += (b - sh2) * .018f; b -= sh2; st1 += (b - st1) * .11f; x = x * .85f + st1 * .9f; y = y * .85f + st1 * .9f;
            }
            monNow += (monitor - monNow) * .002f; out[i] = Math.max(-1, Math.min(1, x * monNow)); out[i + 1] = Math.max(-1, Math.min(1, y * monNow));
        }
    }
    int sounding() { int n = 0; for (Voice v : voices) if (v.on) n++; return n; }

    /** What is in bl and br goes through its strip of the bin, then into the mix and the two sends. */
    private void blend(SynthSong s, int t, boolean sound, float want, float pan, float send, float delay) {
        Strip p = strips[t]; float[] all = fx(s, SynthSong.ALL);
        if (!p.on) p.tail = 0; else if (sound) p.tail = p.forced ? 24000 : 2400; else if (p.tail > 0) { p.tail -= N; sound = true; for (int i = 0; i < N; i++) bl[i] = br[i] = 0; }
        if (only >= 0 && t != only) want = 0; want *= all[SynthSong.LEVEL]; pan = Math.max(-1, Math.min(1, pan + all[SynthSong.PLACE]));
        float wl = want * Math.min(1, 1 - pan), wr = want * Math.min(1, 1 + pan);
        if (!sound) { gL[t] = wl; gR[t] = wr; peak[t] *= .9965f; return; }
        if (p.on) p.run(); boolean ear = t == tapOf;
        float[] f = fx(s, t); p.dry += (f[SynthSong.DRY] * all[SynthSong.DRY] - p.dry) * .06f; if (p.dry > .9995f) p.dry = 1; int room = s.space[t]; boolean shaped = p.send(Math.max(f[SynthSong.REVLOW], all[SynthSong.REVLOW]), Math.min(f[SynthSong.REVHIGH], all[SynthSong.REVHIGH])); float[] to = shaped || room > 0 ? sent : rs; float dry = p.dry; if (to == sent) for (int i = 0; i < N; i++) sent[i] = 0;
        float a = gL[t], b = gR[t], da = (wl - a) * .2f / N, db = (wr - b) * .2f / N, rv = Math.min(1, send + all[SynthSong.ROOM]) * .5f, de = Math.min(1, delay + all[SynthSong.ECHO]), pk = 0;
        for (int i = 0; i < N; i++) {
            a += da; b += db; float x = bl[i] * a, y = br[i] * b;
            ml[i] += x * dry; mr[i] += y * dry; to[i] += (x + y) * rv; if (ear) heard[i] = (x + y) * .5f; dsL[i] += x * de; dsR[i] += y * de;
            pk = Math.max(pk, Math.max(Math.abs(x), Math.abs(y)));
        }
        if (to == sent) { if (shaped) p.shape(sent); float[] in = room > 0 ? spaces[room].in : rs; if (room > 0 && rv > 1e-4f) spaces[room].feed(); for (int i = 0; i < N; i++) in[i] += sent[i]; }
        gL[t] = a; gR[t] = b; peak[t] = Math.max(pk, peak[t] * .9965f);
    }
    /** The rooms besides the classic one; one that nobody plays in costs nothing. */
    private final SynthSpace[] spaces = new SynthSpace[SynthSpace.NAMES.length]; { for (int i = 1; i < spaces.length; i++) spaces[i] = new SynthSpace(i); } private final float[] sent = new float[N];
    private final Strip[] strips = new Strip[MAX]; { for (int i = 0; i < strips.length; i++) strips[i] = new Strip(); }
    /** One sound's own effects: crush, drive, low cut, high cut and chorus. Its settings and those for all sounds add up; left alone it isn't run at all. */
    private final class Strip {
        private final Band[] bands = new Band[SynthSong.SOME]; { for (int i = 0; i < bands.length; i++) bands[i] = new Band(); }
        private SynthSong.Eqs eqs; private float sq, squeeze, env, wide, wd; private boolean curve; private final float[] late = new float[1024]; private int wa;
        float semi, rate = 1, len = 1, decay = 1; boolean on; int tail;
        private float low, high = 1, bite, dirt, crush, swirl, l, h = 1, b, d, c, w, hl, hr, left;
        // what goes to its reverb: cut below and above, and how much of the sound itself stays
        float dry = 1; private float rl, rh = 1, rlf = -1, rhf = -1, rg1, rg2; private final float[] rz = new float[4];
        boolean send(float low, float high) { rl += (low - rl) * .04f; rh += (high - rh) * .04f; boolean on = rl > .004f || rh < .996f; if (!on) { rl = low < .005f ? 0 : rl; rh = high > .995f ? 1 : rh; } return on; }
        void shape(float[] x) {
            final float k = 1.414f;
            if (rl > .004f) { if (Math.abs(rl - rlf) > 1e-4f) { rlf = rl; rg1 = (float) Math.tan(Math.PI * 20 * Math.pow(50, rl) / SR); } float a1 = 1 / (1 + rg1 * (rg1 + k)), a2 = rg1 * a1, a3 = rg1 * a2; for (int i = 0; i < N; i++) { float q = x[i] + TINY, v3 = q - rz[1], v1 = a1 * rz[0] + a2 * v3, v2 = rz[1] + a2 * rz[0] + a3 * v3; rz[0] = 2 * v1 - rz[0]; rz[1] = 2 * v2 - rz[1]; x[i] = q - k * v1 - v2; } }
            if (rh < .996f) { if (Math.abs(rh - rhf) > 1e-4f) { rhf = rh; rg2 = (float) Math.tan(Math.PI * 200 * Math.pow(100, rh) / SR); } float a1 = 1 / (1 + rg2 * (rg2 + k)), a2 = rg2 * a1, a3 = rg2 * a2; for (int i = 0; i < N; i++) { float v3 = x[i] + TINY - rz[3], v1 = a1 * rz[2] + a2 * v3, v2 = rz[3] + a2 * rz[2] + a3 * v3; rz[2] = 2 * v1 - rz[2]; rz[3] = 2 * v2 - rz[3]; x[i] = v2; } }
        }
        final SynthForce force = new SynthForce(); final SynthDark dark = new SynthDark(); boolean forced, forceOn, darkOn; private double beat; private float home;
        private float g1, g2, k2, lf = -1, hf = -1, bf = -1, ph, d1, d2; private int at;
        private final float[] z = new float[8], cl = new float[2048], cr = new float[2048];
        void want(SynthSong s, int t) {
            float[] a = fx(s, t), q = fx(s, SynthSong.ALL);
            float st = Math.round((a[SynthSong.PITCH] - .5f) * 24) + Math.round((q[SynthSong.PITCH] - .5f) * 24); if (st != semi) { semi = st; rate = st == 0 ? 1 : exp2(st / 12); }
            float e = a[SynthSong.LENGTH] * q[SynthSong.LENGTH]; if (e != len) { len = e; decay = e > .995f ? 1 : (float) Math.exp(-1 / (SR * .025 * Math.pow(64, e))); }
            low = Math.max(a[SynthSong.LOWCUT], q[SynthSong.LOWCUT]); high = Math.min(a[SynthSong.HIGHCUT], q[SynthSong.HIGHCUT]); bite = Math.min(1, a[SynthSong.BITE] + q[SynthSong.BITE]);
            dirt = Math.min(1, a[SynthSong.DIRT] + q[SynthSong.DIRT]); crush = Math.min(1, a[SynthSong.CRUSH] + q[SynthSong.CRUSH]); swirl = Math.min(1, a[SynthSong.SWIRL] + q[SynthSong.SWIRL]);
            eqs = s.eqs[t]; curve = false; for (int i = 0; i < bands.length; i++) if (bands[i].type >= 0) curve = true; if (!curve) curve = eqs.works();
            squeeze = Math.min(1, a[SynthSong.SQUEEZE] + q[SynthSong.SQUEEZE]); wide = Math.min(1, a[SynthSong.WIDE] + q[SynthSong.WIDE]);
            pulse = Math.min(1, a[SynthSong.PULSE] + q[SynthSong.PULSE]); kessel = Math.min(1, a[SynthSong.KESSEL] + q[SynthSong.KESSEL]); hyper = Math.min(1, a[SynthSong.HYPER] + q[SynthSong.HYPER]); carbon = Math.min(1, a[SynthSong.CARBON] + q[SynthSong.CARBON]); saber = Math.min(1, a[SynthSong.SABER] + q[SynthSong.SABER]); step = (float) Math.max(1000, stepLen(s));
            boolean more = pulse > .005f || kessel > .005f || hyper > .005f || carbon > .005f || saber > .005f || pu > .005f || ke > .005f || hy > .005f || ca > .005f || sa > .005f;
            forceOn = force.want(a, q); darkOn = dark.want(a, q); forced = forceOn || darkOn; beat = playing && SynthCore.this.step >= 0 ? ((songMode ? songStep : SynthCore.this.step) % 4 + phase) * (double) step : playing && songMode && songStep >= 0 ? (songStep % 4 + phase) * (double) step : -1; home = hz(48 + s.root);
            boolean was = on; on = forced || more || curve || squeeze > .005f || wide > .005f || low > .005f || high < .995f || dirt > .005f || crush > .005f || swirl > .005f || was && (l > .005f || h < .995f || d > .005f || c > .005f || w > .005f || sq > .005f || wd > .005f);
            if (on && !was) java.util.Arrays.fill(z, 0);
        }
        void run() {
            l += (low - l) * .04f; h += (high - h) * .04f; b += (bite - b) * .04f; d += (dirt - d) * .04f; c += (crush - c) * .04f; w += (swirl - w) * .04f;
            if (c > .004f) {
                float every = 1 + 30 * c * c, q = exp2(11 * c - 15), m = Math.min(1, c * 10);
                for (int i = 0; i < N; i++) { left -= 1; if (left <= 0) { left += every; hl = Math.round(bl[i] / q) * q; hr = Math.round(br[i] / q) * q; } bl[i] += (hl - bl[i]) * m; br[i] += (hr - br[i]) * m; }
            }
            if (d > .004f) { float pre = 1 + 14 * d, post = 1 / (1 + 3 * d), m = Math.min(1, d * 8); for (int i = 0; i < N; i++) { bl[i] += (soft(bl[i] * pre) * post - bl[i]) * m; br[i] += (soft(br[i] * pre) * post - br[i]) * m; } }
            if (l > .004f) {
                if (Math.abs(l - lf) > 1e-4f) { lf = l; g1 = (float) Math.tan(Math.PI * 20 * Math.pow(50, l) / SR); }
                float k = 1.414f, a1 = 1 / (1 + g1 * (g1 + k)), a2 = g1 * a1, a3 = g1 * a2;
                for (int i = 0; i < N; i++) { float x = bl[i] + TINY, v3 = x - z[1], v1 = a1 * z[0] + a2 * v3, v2 = z[1] + a2 * z[0] + a3 * v3; z[0] = 2 * v1 - z[0]; z[1] = 2 * v2 - z[1]; bl[i] = x - k * v1 - v2; x = br[i] + TINY; v3 = x - z[3]; v1 = a1 * z[2] + a2 * v3; v2 = z[3] + a2 * z[2] + a3 * v3; z[2] = 2 * v1 - z[2]; z[3] = 2 * v2 - z[3]; br[i] = x - k * v1 - v2; }
            }
            if (h < .996f) {
                if (Math.abs(h - hf) > 1e-4f || Math.abs(b - bf) > 1e-4f) { hf = h; bf = b; g2 = (float) Math.tan(Math.PI * 200 * Math.pow(100, h) / SR); k2 = 1.414f - 1.25f * b; }
                float k = k2, a1 = 1 / (1 + g2 * (g2 + k)), a2 = g2 * a1, a3 = g2 * a2;
                for (int i = 0; i < N; i++) { float v3 = bl[i] + TINY - z[5], v1 = a1 * z[4] + a2 * v3, v2 = z[5] + a2 * z[4] + a3 * v3; z[4] = 2 * v1 - z[4]; z[5] = 2 * v2 - z[5]; bl[i] = v2; v3 = br[i] + TINY - z[7]; v1 = a1 * z[6] + a2 * v3; v2 = z[7] + a2 * z[6] + a3 * v3; z[6] = 2 * v1 - z[6]; z[7] = 2 * v2 - z[7]; br[i] = v2; }
            }
            if (curve) { int n = Math.min(eqs.n, bands.length); for (int i = 0; i < bands.length; i++) if (i < n) bands[i].run(eqs.type[i], eqs.f[i], eqs.g[i], eqs.q[i], bl, br); else bands[i].type = -1; }
            sq += (squeeze - sq) * .04f; if (sq > .004f) {
                // squeezes what is loud and lifts the rest; the knob sets how early and how hard
                float pk = 1e-5f; for (int i = 0; i < N; i++) pk = Math.max(pk, Math.max(Math.abs(bl[i]), Math.abs(br[i]))); float thr = .5f * exp2(-4 * sq), over = pk > thr ? (float) Math.log10(pk / thr) * 20 * (.35f + .45f * sq) : 0, was = db(sq * 9 - env);
                env += (over - env) * (over > env ? .12f : .0028f); float g = was, dg = (db(sq * 9 - env) - was) / N; for (int i = 0; i < N; i++) { g += dg; bl[i] *= g; br[i] *= g; }
            }
            if (w > .004f) {
                ph += .7f * N / SR; if (ph >= 1) ph -= 1; float dep = 60 + 160 * w, n1 = 560 + dep * sin(ph), n2 = 700 + dep * sin((ph + .25f) % 1); if (d1 == 0) { d1 = n1; d2 = n2; } float e1 = (n1 - d1) / N, e2 = (n2 - d2) / N, wet = w * .7f, dry = 1 - w * .3f;
                for (int i = 0; i < N; i++) { cl[at] = bl[i]; cr[at] = br[i]; d1 += e1; d2 += e2; bl[i] = bl[i] * dry + back(cl, d1) * wet; br[i] = br[i] * dry + back(cr, d2) * wet; at = at + 1 & 2047; }
            }
            more(); if (forceOn) force.run(bl, br, beat, step, home); if (darkOn) dark.run(bl, br, beat, step, home); wd += (wide - wd) * .04f; if (wd > .004f) for (int i = 0; i < N; i++) { float m = (bl[i] + br[i]) * .5f, d = late[wa - 521 & 1023] * wd * .7f; late[wa] = m; wa = wa + 1 & 1023; bl[i] += d; br[i] -= d; }
        }
        // the five newer ones: Force Pulse, Kessel Run, Hyperspace, Carbonite, Lightsaber
        private float pulse, kessel, hyper, carbon, saber, pu, ke, hy, ca, sa, step = 6000, pp, kp, hp2, wow, flut, sp, tl, tr, hfl, hfr; private int ha, ta; private final float[] fxl = new float[2048], fxr = new float[2048], tlb = new float[2048], trb = new float[2048];
        private void more() {
            pu += (pulse - pu) * .04f; ke += (kessel - ke) * .04f; hy += (hyper - hy) * .04f; ca += (carbon - ca) * .04f; sa += (saber - sa) * .04f;
            if (sa > .004f) { float f = 55 * exp2(5 * sa) / SR; for (int i = 0; i < N; i++) { sp += f; if (sp >= 1) sp -= 1; float m = 1 - sa + sa * sin(sp) * 1.4f; bl[i] *= m; br[i] *= m; } }
            if (ca > .004f) {
                // tape: the speed wavers slowly and quickly, the top end softens, and it saturates a little
                float lp = 1 - exp2(-(1 + 3.5f * (1 - ca))), drv = 1 + ca * 1.6f, mk = 1 / (1 + ca * .55f);
                for (int i = 0; i < N; i++) { wow += .55f / SR; if (wow >= 1) wow -= 1; flut += 6.8f / SR; if (flut >= 1) flut -= 1; tlb[ta] = bl[i]; trb[ta] = br[i]; float d = 120 + ca * (38 * sin(wow) + 7 * sin(flut)); float p = ta - d + 2048; int k = (int) p; float fr = p - k, x = tlb[k & 2047] * (1 - fr) + tlb[k + 1 & 2047] * fr, y = trb[k & 2047] * (1 - fr) + trb[k + 1 & 2047] * fr; ta = ta + 1 & 2047; tl += (x - tl) * lp; tr += (y - tr) * lp; bl[i] = soft(tl * drv) * mk; br[i] = soft(tr * drv) * mk; }
            }
            if (hy > .004f) {
                // a jet sweep: a short delay that glides, fed back on itself
                float fb = .72f * hy, wet = .72f * hy, dry = 1 - .3f * hy;
                for (int i = 0; i < N; i++) { hp2 += .18f / SR; if (hp2 >= 1) hp2 -= 1; float d = 24 + 216 * (.5f + .5f * sin(hp2)); float p = ha - d + 2048; int k = (int) p; float fr = p - k, x = fxl[k & 2047] * (1 - fr) + fxl[k + 1 & 2047] * fr, y = fxr[k & 2047] * (1 - fr) + fxr[k + 1 & 2047] * fr; fxl[ha] = bl[i] + x * fb + TINY; fxr[ha] = br[i] + y * fb + TINY; ha = ha + 1 & 2047; bl[i] = bl[i] * dry + x * wet; br[i] = br[i] * dry + y * wet; }
            }
            if (pu > .004f) { float f = 1 / (2 * step); for (int i = 0; i < N; i++) { pp += f; if (pp >= 1) pp -= 1; float g = 1 - pu * (.5f - .5f * sin((pp + .75f) % 1)); bl[i] *= g; br[i] *= g; } }
            if (ke > .004f) { float f = 1 / (16 * step); for (int i = 0; i < N; i++) { kp += f; if (kp >= 1) kp -= 1; float pn = sin(kp) * ke; bl[i] *= Math.min(1, 1 - pn); br[i] *= Math.min(1, 1 + pn); } }
        }
        private float back(float[] x, float by) { float p = at - by + 2048; int k = (int) p; float f = p - k; return x[k & 2047] * (1 - f) + x[k + 1 & 2047] * f; }
    }

    /** Ping-pong, three sixteenths apart, into the dry sum and a little into the reverb. */
    private void echo(SynthSong s) {
        float want = (float) Math.min(65000, stepLen(s) * 3), pk = 0;
        for (int i = 0; i < N; i++) {
            eTime += (want - eTime) * .0004f; float rd = dp - eTime + 65536; int k = (int) rd; float f = rd - k;
            float lv = s.echoLevel, x = eL[k & 65535] * (1 - f) + eL[k + 1 & 65535] * f, y = eR[k & 65535] * (1 - f) + eR[k + 1 & 65535] * f;
            eLpL += (x - eLpL) * .35f + TINY; eLpR += (y - eLpR) * .35f + TINY;
            eL[dp] = (dsL[i] + dsR[i]) * .6f + eLpR * .42f; eR[dp] = eLpL * .95f; dp = dp + 1 & 65535;
            x *= lv; y *= lv; ml[i] += x; mr[i] += y; rs[i] += (x + y) * .08f; pk = Math.max(pk, Math.abs(x) + Math.abs(y));
        }
        peak[MAX + 1] = Math.max(pk, peak[MAX + 1] * .9965f);
    }
    private void reverb(SynthSong s) {
        float lv = .5f * s.reverbLevel, pk = 0;
        for (int i = 0; i < N; i++) {
            float x = rs[i] + TINY;
            for (int a = 0; a < 2; a++) { float[] b = ap[a]; float d = b[fp - AP[a] & 1023], w = x + .6f * d; b[fp & 1023] = w; x = d - .6f * w; }
            float sum = 0;
            for (int j = 0; j < 8; j++) { float d = fd[j][fp - FDN[j] & 4095]; fLow[j] += (d - fLow[j]) * .42f; fo[j] = fLow[j] * fGain[j]; sum += fo[j]; }
            sum *= .25f;
            for (int j = 0; j < 8; j++) fd[j][fp & 4095] = fo[j] - sum + ((j & 1) == 0 ? x : -x) + TINY;
            fp = fp + 1 & 0xFFFFF;
            float a = (fo[0] - fo[2] + fo[4] - fo[6]) * lv, b = (fo[1] - fo[3] + fo[5] - fo[7]) * lv; ml[i] += a; mr[i] += b; pk = Math.max(pk, Math.abs(a) + Math.abs(b));
        }
        peak[MAX] = Math.max(pk, peak[MAX] * .9965f);
    }
    /** The last of what was heard, for the EQ's picture. */
    static final int TAP = 2048; final float[] tap = new float[TAP]; volatile int tapAt; /** The track to listen to, or -1 for the finished mix. */ volatile int tapOf = -1; private final float[] heard = new float[N];
    private final float[] cL = new float[4096], cR = new float[4096]; private int cp; private float cPh, cMix;
    /** Two voices a side, drifting against each other. */
    private void chorus(float amt) {
        cMix += (amt - cMix) * .01f; if (cMix < .002f && amt <= 0) { for (int i = 0; i < N; i++) { cL[cp] = ml[i]; cR[cp] = mr[i]; cp = cp + 1 & 4095; } return; }
        float wet = cMix * .62f, dry = 1 - cMix * .28f, dep = 60 + 150 * cMix; cPh += .55f * N / SR; if (cPh >= 1) cPh -= 1;
        float a = 620 + dep * sin(cPh), b = 620 + dep * sin((cPh + .25f) % 1), c = 1010 + dep * .8f * sin((cPh + .5f) % 1), d = 1010 + dep * .8f * sin((cPh + .75f) % 1);
        if (cA == 0) { cA = a; cB = b; cC = c; cD = d; }
        float da = (a - cA) / N, db = (b - cB) / N, dc = (c - cC) / N, dd = (d - cD) / N;
        for (int i = 0; i < N; i++) {
            float x = ml[i], y = mr[i]; cL[cp] = x; cR[cp] = y; cA += da; cB += db; cC += dc; cD += dd;
            ml[i] = x * dry + (read(cL, cA) + read(cR, cC) * .6f) * wet * .7f; mr[i] = y * dry + (read(cR, cB) + read(cL, cD) * .6f) * wet * .7f; cp = cp + 1 & 4095;
        }
    }
    private float cA, cB, cC, cD;
    private float read(float[] b, float back) { float p = cp - back + 4096; int k = (int) p; float f = p - k; return b[k & 4095] * (1 - f) + b[k + 1 & 4095] * f; }
    private final float[] pL = new float[6], pR = new float[6]; private float pPh, pMix, pfL, pfR, pgL, pgR;
    /** Six all-pass stages swept slowly, left and right a quarter turn apart. */
    private void phaser(float amt) {
        pMix += (amt - pMix) * .01f; if (pMix < .002f && amt <= 0) return;
        pPh += (.12f + .5f * pMix) * N / SR; if (pPh >= 1) pPh -= 1;
        float fl = 260 * exp2(1.9f * (1 + sin(pPh))), fr = 260 * exp2(1.9f * (1 + sin((pPh + .25f) % 1)));
        float tl = (float) Math.tan(Math.PI * fl / SR), tr = (float) Math.tan(Math.PI * fr / SR); tl = (tl - 1) / (tl + 1); tr = (tr - 1) / (tr + 1);
        float dl = (tl - pgL) / N, dr = (tr - pgR) / N, wet = pMix * .5f, dry = 1 - wet, fb = .15f + .5f * pMix;
        for (int i = 0; i < N; i++) {
            pgL += dl; pgR += dr; float x = ml[i] + pfL * fb + TINY, y = mr[i] + pfR * fb + TINY;
            for (int k = 0; k < 6; k++) { float u = pgL * x + pL[k]; pL[k] = x - pgL * u; x = u; u = pgR * y + pR[k]; pR[k] = y - pgR * u; y = u; }
            pfL = x; pfR = y; ml[i] = ml[i] * dry + x * wet; mr[i] = mr[i] * dry + y * wet;
        }
    }
    /** {b0, b1, b2, a1, a2} of one EQ band; types as in SynthSong. */
    static void band(int type, double f, double g, double q, double[] c) {
        double A = Math.pow(10, g / 40), w = 2 * Math.PI * Math.min(f, SR * .47) / SR, cs = Math.cos(w), al = Math.sin(w) / (2 * q), a0;
        if (type == 0) { a0 = 1 + al / A; c[0] = (1 + al * A) / a0; c[1] = c[3] = -2 * cs / a0; c[2] = (1 - al * A) / a0; c[4] = (1 - al / A) / a0; }
        else if (type < 3) {
            double k = type == 1 ? 1 : -1, r = 2 * Math.sqrt(A) * al; a0 = A + 1 + k * (A - 1) * cs + r;
            c[0] = A * (A + 1 - k * (A - 1) * cs + r) / a0; c[1] = k * 2 * A * (A - 1 - k * (A + 1) * cs) / a0; c[2] = A * (A + 1 - k * (A - 1) * cs - r) / a0; c[3] = -k * 2 * (A - 1 + k * (A + 1) * cs) / a0; c[4] = (A + 1 + k * (A - 1) * cs - r) / a0;
        } else { a0 = 1 + al; double h = type == 3 ? (1 + cs) / 2 : (1 - cs) / 2; c[0] = c[2] = h / a0; c[1] = (type == 3 ? -2 : 2) * h / a0; c[3] = -2 * cs / a0; c[4] = (1 - al) / a0; }
    }
    /** How a band changes a frequency, in dB. */
    static double gainAt(double[] c, double f) {
        double w = 2 * Math.PI * f / SR, c1 = Math.cos(w), s1 = Math.sin(w), c2 = Math.cos(2 * w), s2 = Math.sin(2 * w), nr = c[0] + c[1] * c1 + c[2] * c2, ni = c[1] * s1 + c[2] * s2, dr = 1 + c[3] * c1 + c[4] * c2, di = c[3] * s1 + c[4] * s2;
        return 10 * Math.log10(Math.max(1e-12, (nr * nr + ni * ni) / Math.max(1e-12, dr * dr + di * di)));
    }
    private final Band[] eq = new Band[SynthSong.BANDS]; { for (int i = 0; i < eq.length; i++) eq[i] = new Band(); }
    /** One band of the parametric EQ, gliding to where its point is dragged. */
    private final class Band {
        int type = -1; float f, g, q; float b0, b1, b2, a1, a2, x1, x2, y1, y2; final double[] c = new double[5];
        void run(int ty, float tf, float tg, float tq, float[] ml, float[] mr) {
            boolean idle = ty < 3 && Math.abs(tg) < .05f;
            if (ty != type) { if (idle) { type = -1; return; } type = ty; f = tf; g = ty < 3 ? 0 : tg; q = tq; x1 = x2 = y1 = y2 = 0; make(); }
            if (idle && Math.abs(g) < .05f) { type = -1; return; }
            if (Math.abs(tf - f) > f * .0005f || Math.abs(tg - g) > .01f || Math.abs(tq - q) > .003f) { f += (tf - f) * .12f; g += (tg - g) * .12f; q += (tq - q) * .12f; make(); }
            for (int i = 0; i < N; i++) {
                float x = ml[i], y = b0 * x + x1; x1 = b1 * x - a1 * y + x2 + TINY; x2 = b2 * x - a2 * y; ml[i] = y;
                x = mr[i]; y = b0 * x + y1; y1 = b1 * x - a1 * y + y2 + TINY; y2 = b2 * x - a2 * y; mr[i] = y;
            }
        }
        void make() { band(type, f, g, q, c); b0 = (float) c[0]; b1 = (float) c[1]; b2 = (float) c[2]; a1 = (float) c[3]; a2 = (float) c[4]; }
    }
    private float mk, outNow = 1;
    /** Part of the way to go in one chunk, for a time in seconds. */
    private static float pace(float sec) { return 1 - (float) Math.exp(-N / (sec * SR)); }
    private void master(SynthSong s, float[] out, int o) {
        SynthSong.Eqs e = s.eq; int bands = Math.min(e.n, SynthSong.BANDS); for (int i = 0; i < bands; i++) eq[i].run(e.type[i], e.f[i], e.g[i], e.q[i], ml, mr);
        low.set(0, 120, s.low); mid.set(1, 1000, s.mid); high.set(2, 7000, s.high);
        float sum = 0; drv += (Math.max(0, Math.min(1, s.drive)) - drv) * .02f;
        float pre = 1 + drv * 2.5f, post = 1 / (1 + drv * 1.1f), w = Math.max(0, Math.min(2, s.width)), mix = Math.min(1, drv * 8);
        for (int i = 0; i < N; i++) {
            float x = ml[i], y = mr[i];
            dcL += (x - dcL) * .0013f + TINY; dcR += (y - dcR) * .0013f + TINY; x -= dcL; y -= dcR;
            x = high.l(mid.l(low.l(x))); y = high.r(mid.r(low.r(y)));
            if (drv > .001f) { x += (soft(x * pre) * post * 1.25f - x) * mix; y += (soft(y * pre) * post * 1.25f - y) * mix; }
            float m = (x + y) * .5f, d = (x - y) * .5f * w; x = m + d; y = m - d; ml[i] = x; mr[i] = y; sum = Math.max(sum, Math.max(Math.abs(x), Math.abs(y)));
        }
        float glue = Math.max(0, Math.min(1, s.glue)), over = sum > .25f ? (float) Math.log10(sum / .25f) * 20 : 0, to = over * glue * .5f;
        comp += (to - comp) * (to > comp ? pace(.001f * exp2(6.6f * s.attack)) : pace(.03f * exp2(5.1f * s.release)));
        mk += (Math.max(-12, Math.min(12, s.makeup)) - mk) * .05f; outNow += (s.out - outNow) * .05f; float cg = db(glue * 3 - comp + mk) * outNow, ceil = db(Math.max(-12, Math.min(0, s.ceiling))), pk = 0;
        for (int i = 0; i < N; i++) { ml[i] *= cg; mr[i] *= cg; pk = Math.max(pk, Math.max(Math.abs(ml[i]), Math.abs(mr[i]))); }
        // Limiter: the chunk leaving now is LOOK - 1 chunks old; both ends of its gain ramp stay under what it needs.
        float[] q = req; int old = lp; for (int i = 0; i < N; i++) { float a = lL[old * N + i], b = lR[old * N + i]; lL[old * N + i] = ml[i]; lR[old * N + i] = mr[i]; ml[i] = a; mr[i] = b; }
        float now = q[old]; q[old] = pk > ceil ? ceil / pk : 1; lp = (lp + 1) % LOOK;
        float g = Math.min(now, lg + (1 - lg) * .004f);
        for (int j = 0; j < LOOK; j++) { float r = q[(lp + j) % LOOK]; g = Math.min(g, r + (1 - r) * j / LOOK); }
        float a = lg, da = (g - lg) / N, top = 0; lg = g;
        for (int i = 0; i < N; i++) {
            a += da; float x = Math.max(-ceil, Math.min(ceil, ml[i] * a)), y = Math.max(-ceil, Math.min(ceil, mr[i] * a));
            out[o + i * 2] = x; out[o + i * 2 + 1] = y; top = Math.max(top, Math.max(Math.abs(x), Math.abs(y)));
        }
        masterPeak = Math.max(top, masterPeak * .9965f);
    }
    /** One stereo band: 0 low shelf, 1 peak, 2 high shelf. */
    private static final class Eq {
        float gain = 0, b0 = 1, b1, b2, a1, a2, x1, x2, y1, y2;
        void set(int type, float f, float d) {
            if (Math.abs(d - gain) < .01f) return;
            gain += Math.max(-.25f, Math.min(.25f, d - gain));
            double A = Math.pow(10, gain / 40), w = 2 * Math.PI * f / SR, c = Math.cos(w), al = Math.sin(w) / 2 * (type == 1 ? 1 / .7 : Math.sqrt(2)), r = 2 * Math.sqrt(A) * al, a0;
            if (type == 1) { a0 = 1 + al / A; b0 = (float) ((1 + al * A) / a0); b1 = a1 = (float) (-2 * c / a0); b2 = (float) ((1 - al * A) / a0); a2 = (float) ((1 - al / A) / a0); return; }
            double k = type == 0 ? 1 : -1; a0 = A + 1 + k * (A - 1) * c + r;
            b0 = (float) (A * (A + 1 - k * (A - 1) * c + r) / a0); b1 = (float) (k * 2 * A * (A - 1 - k * (A + 1) * c) / a0); b2 = (float) (A * (A + 1 - k * (A - 1) * c - r) / a0);
            a1 = (float) (-k * 2 * (A - 1 + k * (A + 1) * c) / a0); a2 = (float) ((A + 1 + k * (A - 1) * c - r) / a0);
        }
        float l(float x) { float y = b0 * x + x1; x1 = b1 * x - a1 * y + x2 + TINY; x2 = b2 * x - a2 * y; return y; }
        float r(float x) { float y = b0 * x + y1; y1 = b1 * x - a1 * y + y2 + TINY; y2 = b2 * x - a2 * y; return y; }
    }
}
