package com.sith.os;

/**
 * Masters an exported file to the sound of released records: tone, compression, saturation, then loudness with a true-peak limiter.
 * The tone it aims for is the mean of four professionally mastered songs (Nine Inch Nails, The Slip, CC BY-NC-SA), which falls about 5 dB an octave
 * from 100 Hz to 4 kHz, as hit records do (Pestana, Ma and Reiss, AES 135). It listens first, so every pass is told what to learn. Only numbers were taken from the songs.
 */
final class SynthMaster {
    static final String KEY = "synthiaMaster";
    static final String[] NAMES = {"Off", "Spotify", "Loud", "Radio"};
    /** Loudness in LUFS, the true-peak ceiling in dB, and how hard each step works. */
    private static final float[] LUFS = {0, -14, -11, -9}, CEIL = {0, -1, -2, -1}, RATIO = {1, 1.5f, 2, 2.5f}, SAT = {0, .12f, .2f, .3f};
    private static final float[] HZ = {40, 80, 160, 320, 640, 1280, 2560, 5120, 10240}, WANT = {-8.3f, -6.6f, -6.5f, -8.1f, -10.7f, -12.9f, -15.5f, -18.5f, -23.4f};
    private static final int BANDS = 9, SR = SynthCore.SR;
    /** Passes before the one that is written: two for tone and dynamics, then three for loudness and what the limiter did to the tone. */
    static final int PASSES = 5;
    /** How far into the future the output lies, in frames: run one block of this size more and drop the first. */
    static final int LATE = 960;

    final int mode; private final float[] eq = new float[BANDS]; private float thr = -20, pre = 1, gain = 1; private int pass;
    SynthMaster(int mode) { this.mode = Math.max(0, Math.min(3, mode)); clear(); }
    private static float db(double v) { return (float) Math.pow(10, v / 20); }

    // ---- filters: {b0, b1, b2, a1, a2}, with their state for both sides kept beside them
    private static double[] peak(double f, double q, double g) { double w = 2 * Math.PI * f / SR, a = Math.sin(w) / (2 * q), A = Math.pow(10, g / 40), c = -2 * Math.cos(w), n = 1 + a / A; return new double[]{(1 + a * A) / n, c / n, (1 - a * A) / n, c / n, (1 - a / A) / n, 0, 0, 0, 0}; }
    private static double[] pass(double f, double q) { double w = 2 * Math.PI * f / SR, a = Math.sin(w) / (2 * q), n = 1 + a; return new double[]{a / n, 0, -a / n, -2 * Math.cos(w) / n, (1 - a) / n, 0, 0, 0, 0}; }
    private static double[][] hearing() { return new double[][]{{1.53512485958697, -2.69169618940638, 1.19839281085285, -1.69065929318241, .73248077421585, 0, 0, 0, 0}, {1, -2, 1, -1.99004745483398, .99007225036621, 0, 0, 0, 0}}; }
    private static double go(double[] f, double x, int side) { int z = 5 + side * 2; double y = f[0] * x + f[z]; f[z] = f[1] * x - f[3] * y + f[z + 1]; f[z + 1] = f[2] * x - f[4] * y + 1e-20; return y; }

    // ---- what a pass learns
    private final double[][] ears = new double[BANDS * 2][]; private final double[] heard = new double[BANDS];
    /** Loudness as ITU-R BS.1770 has it: 400 ms blocks every 100 ms, with both gates. */
    static final class Meter {
        private final double[][] k = hearing(); private float[] part = new float[4096]; private int n, at; private double sum;
        void add(double l, double r) { l = go(k[1], go(k[0], l, 0), 0); r = go(k[1], go(k[0], r, 1), 1); sum += l * l + r * r; if (++at == SR / 10) { if (n == part.length) part = java.util.Arrays.copyOf(part, n * 2); part[n++] = (float) (sum / at); sum = 0; at = 0; } }
        float lufs() {
            double lim = Math.pow(10, (-70 + .691) / 10), mean = 0;
            for (int turn = 0; turn < 2; turn++) { double s = 0; int c = 0; for (int i = 3; i < n; i++) { double p = (part[i] + part[i - 1] + part[i - 2] + part[i - 3]) / 4; if (p > lim) { s += p; c++; } } if (c == 0) return -70; mean = s / c; lim = Math.max(lim, mean / 10); }
            return (float) (-.691 + 10 * Math.log10(mean));
        }
    }
    private Meter meter;

    // ---- the chain
    private final double[][] tone = new double[BANDS][]; private double[][] side; private double level; private float squeeze;
    private static final int LOOK = 240, HOLD = LOOK + 9; // 5 ms, and the reach of the peak finder
    private final float[] dl = new float[LATE], dr = new float[LATE], box = new float[LOOK], hl = new float[12], hr = new float[12], low = new float[HOLD + 1]; private final long[] when = new long[HOLD + 1];
    private int d, b, h, first, last; private long now; private double boxSum; private float ease;
    private static final float[][] PHASE = new float[4][12];
    static { for (int p = 0; p < 4; p++) { double s = 0; for (int i = 0; i < 12; i++) { double t = i - 5 - p / 4.0, w = .5 + .5 * Math.cos(Math.PI * t / 6.5); PHASE[p][i] = (float) ((Math.abs(t) < 1e-9 ? 1 : Math.sin(Math.PI * t) / (Math.PI * t)) * w); s += PHASE[p][i]; } for (int i = 0; i < 12; i++) PHASE[p][i] /= s; } }

    /** Fresh filters and empty delays; what was learned stays. */
    private void clear() {
        for (int i = 0; i < BANDS; i++) { tone[i] = peak(HZ[i], 1.2, eq[i]); ears[i * 2] = pass(HZ[i], 1.2); ears[i * 2 + 1] = pass(HZ[i], 1.2); heard[i] = 0; }
        side = hearing(); level = 0; squeeze = 0; meter = new Meter(); java.util.Arrays.fill(dl, 0); java.util.Arrays.fill(dr, 0); java.util.Arrays.fill(box, 1); java.util.Arrays.fill(hl, 0); java.util.Arrays.fill(hr, 0);
        d = b = h = first = last = 0; now = 0; boxSum = LOOK; ease = 1;
    }
    /** Ends a pass, learns from it and gets ready for the next. */
    void next() {
        float l = meter.lufs();
        if (l > -69) {
            if (pass < 4) {
                double all = 0; for (double e : heard) all += e;
                for (int i = 0; i < BANDS; i++) if (heard[i] > all * 1e-7) { float off = WANT[i] - (float) (10 * Math.log10(heard[i] / all)); eq[i] = Math.max(-5, Math.min(5, eq[i] + off * (pass == 0 ? .7f : pass == 1 ? .25f : .4f))); }
                if (pass == 0) { thr = l; pre = db(-16 - l); }
            }
            if (pass < 2) gain = db(Math.max(-24, Math.min(24, LUFS[mode] - l)));
            else gain = Math.min(db(24), gain * db(Math.max(-6, Math.min(4, LUFS[mode] - l))));
        }
        pass++; clear();
    }

    /** Interleaved stereo in place. In the first pass it only listens. */
    void run(float[] o, int n) {
        float ceil = db(CEIL[mode] - .1), ratio = 1 - 1 / RATIO[mode], sat = SAT[mode]; double in = 1 - Math.exp(-1 / (.03 * SR)), out = 1 - Math.exp(-1 / (.25 * SR)), rms = 1 - Math.exp(-1 / (.02 * SR)), free = 1 - Math.exp(-1 / (.15 * SR));
        for (int i = 0; i < n * 2; i += 2) {
            double x = o[i], y = o[i + 1];
            if (pass > 0) {
                for (double[] f : tone) { x = go(f, x, 0); y = go(f, y, 1); }
                double p = go(side[1], go(side[0], x, 0), 0), q = go(side[1], go(side[0], y, 1), 1); level += (p * p + q * q - level) * rms;
                float over = (float) (10 * Math.log10(level + 1e-12)) - .7f - thr, to = over > 0 ? over * ratio : 0; squeeze += (to - squeeze) * (to > squeeze ? in : out);
                float g = squeeze > .01f ? db(-squeeze) : 1; x *= g; y *= g;
                if (sat > 0) { double k = pre * 1.6; x += (Math.tanh(x * k) / k - x) * sat; y += (Math.tanh(y * k) / k - y) * sat; }
            }
            if (pass > 1) { limit((float) x * gain, (float) y * gain, ceil, (float) free); x = outL; y = outR; }
            o[i] = (float) x; o[i + 1] = (float) y; if (pass >= PASSES) continue;
            meter.add(x, y); if (pass < 4) for (int f = 0; f < BANDS; f++) { double u = go(ears[f * 2 + 1], go(ears[f * 2], x, 0), 0), v = go(ears[f * 2 + 1], go(ears[f * 2], y, 1), 1); heard[f] += u * u + v * v; }
        }
    }
    private float outL, outR;
    /** Its gain is the mean of the lowest gains needed, looked up ahead, so no peak between or on the samples gets past. */
    private void limit(float x, float y, float ceil, float free) {
        hl[h] = x; hr[h] = y; h = (h + 1) % 12; float pk = Math.max(Math.abs(x), Math.abs(y));
        for (float[] c : PHASE) { float u = 0, v = 0; for (int j = 0, z = h; j < 12; j++) { u += c[j] * hl[z]; v += c[j] * hr[z]; if (++z == 12) z = 0; } pk = Math.max(pk, Math.max(Math.abs(u), Math.abs(v))); }
        float need = pk > ceil ? ceil / pk : 1; int size = low.length;
        while (first != last && low[(last + size - 1) % size] >= need) last = (last + size - 1) % size;
        low[last] = need; when[last] = now; last = (last + 1) % size; while (when[first] <= now - HOLD) first = (first + 1) % size; now++;
        ease = Math.min(low[first], ease + (1 - ease) * free); boxSum += ease - box[b]; box[b] = ease; b = (b + 1) % LOOK;
        // the sound waits LOOK + 8 frames for its gain, and the rest of LATE after it
        float g = (float) Math.min(1, boxSum / LOOK); int t = (d + LATE - (LOOK + 8)) % LATE; float wl = dl[t] * g, wr = dr[t] * g; outL = dl[d]; outR = dr[d]; dl[t] = wl; dr[t] = wr; dl[d] = x; dr[d] = y; d = (d + 1) % LATE;
    }
    float learnedGain() { return (float) (20 * Math.log10(gain)); } float[] learnedTone() { return eq.clone(); }
}
