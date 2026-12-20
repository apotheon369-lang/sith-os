package com.sith.os;

/**
 * The final touch: effects that work only on the exported file, after the master,
 * so the song itself never changes. Balance keeps low, mid and high in proportion.
 */
final class SynthFinish {
    /** Store keys. Amounts are 0 (off) to 3 (strong). */
    static final String BALANCE = "synthiaFinBalance", GLUE = "synthiaFinGlue", WARM = "synthiaFinWarm", WIDE = "synthiaFinWide", AIR = "synthiaFinAir";
    /** Where the bands meet, in Hz. */
    static final float LOW = 250, HIGH = 4000;
    /** Energy of low and high against mid in a balanced mix, as a power ratio (low +1 dB, high -8 dB). */
    private static final float WANT_LOW = 1.26f, WANT_HIGH = 0.158f;

    int balance, glue, warm, wide, air;
    boolean any() { return balance + glue + warm + wide + air > 0; }

    /** Filled by the first pass: band energies. */
    double eLow, eMid, eHigh; long seen;
    float gLow = 1, gMid = 1, gHigh = 1, gAir = 1;

    private final float aL, aH; private final float[] z = new float[8]; private float env;
    private final float atk, rel;

    SynthFinish(int sr) { aL = coef(LOW, sr); aH = coef(HIGH, sr); atk = (float) Math.exp(-1.0 / (0.010 * sr)); rel = (float) Math.exp(-1.0 / (0.180 * sr)); }
    private static float coef(float hz, int sr) { return (float) (1 - Math.exp(-2 * Math.PI * hz / sr)); }

    /** A copy with the same settings and measurements but fresh filters, for the next pass. */
    SynthFinish again(int sr) { SynthFinish f = new SynthFinish(sr); f.balance = balance; f.glue = glue; f.warm = warm; f.wide = wide; f.air = air; f.eLow = eLow; f.eMid = eMid; f.eHigh = eHigh; f.seen = seen; f.gLow = gLow; f.gMid = gMid; f.gHigh = gHigh; f.gAir = gAir; return f; }

    /** Splits one sample of channel ch (0 or 1) into low, mid, high. Two one-pole stages each side; the three add back to the input exactly. */
    private void split(float x, int ch, float[] b) {
        int o = ch * 4; z[o] += aL * (x - z[o]); z[o + 1] += aL * (z[o] - z[o + 1]); float low = z[o + 1];
        z[o + 2] += aH * (x - z[o + 2]); z[o + 3] += aH * (z[o + 2] - z[o + 3]); float high = x - z[o + 3];
        b[0] = low; b[1] = x - low - high; b[2] = high;
    }

    private final float[] band = new float[3];
    /** First pass: measures the bands of interleaved stereo. */
    void measure(float[] o, int n) {
        for (int i = 0; i < n * 2; i++) { split(o[i], i & 1, band); eLow += band[0] * band[0]; eMid += band[1] * band[1]; eHigh += band[2] * band[2]; }
        seen += n;
    }
    /** After the first pass: works out the band gains. Never more than 6 dB either way. */
    void settle() {
        if (balance > 0 && eMid > 1e-9) {
            float s = balance / 3f; // how far to go toward balanced
            gLow = toward(eLow / eMid, WANT_LOW, s); gHigh = toward(eHigh / eMid, WANT_HIGH, s);
            float loud = (float) Math.sqrt((eLow + eMid + eHigh) / (eLow * gLow * gLow + eMid + eHigh * gHigh * gHigh)); // keep the overall level
            gLow *= loud; gMid = loud; gHigh *= loud;
        }
        gAir = 1 + air * 0.12f;
    }
    private static float toward(double have, double want, float s) {
        if (have < 1e-9) return 1; double g = Math.sqrt(want / have); g = Math.max(0.5, Math.min(2, g)); return (float) Math.pow(g, s);
    }

    /** Second and third pass: processes interleaved stereo in place. */
    void run(float[] o, int n) {
        float drive = 1 + warm * 0.6f, dn = (float) (1 / Math.tanh(drive)), thr = 0.35f, ratio = 1 + glue * 0.8f, w = 1 + wide * 0.15f;
        for (int i = 0; i < n * 2; i += 2) {
            float l = o[i], r = o[i + 1];
            if (balance > 0 || air > 0) { split(l, 0, band); l = band[0] * gLow + band[1] * gMid + band[2] * gHigh * gAir; split(r, 1, band); r = band[0] * gLow + band[1] * gMid + band[2] * gHigh * gAir; }
            if (warm > 0) { float m = warm / 6f; l = l * (1 - m) + m * (float) Math.tanh(l * drive) * dn; r = r * (1 - m) + m * (float) Math.tanh(r * drive) * dn; }
            if (glue > 0) {
                float lvl = Math.max(Math.abs(l), Math.abs(r)); env = lvl > env ? atk * env + (1 - atk) * lvl : rel * env + (1 - rel) * lvl;
                float g = env > thr ? (float) Math.pow(env / thr, 1 / ratio - 1) : 1; g *= 1 + glue * 0.08f; l *= g; r *= g;
            }
            if (wide > 0) { float m = (l + r) * .5f, s = (l - r) * .5f * w; l = m + s; r = m - s; }
            o[i] = l; o[i + 1] = r;
        }
    }
}
