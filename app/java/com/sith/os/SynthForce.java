package com.sith.os;

/** The twelve newer one-knob effects of a track, after its older ones. Each does one thing, does nothing at zero and isn't run then. Pure Java, nothing allocated while it runs. */
final class SynthForce {
    private static final int SR = SynthCore.SR, N = SynthCore.N, FIRST = SynthSong.MUSTAFAR, COUNT = 12, BUF = 8192, B = BUF - 1;
    private static final float TINY = 1e-20f;
    private static final int FOLD = 0, EDGE = 1, STAR = 2, DUST = 3, POD = 4, ORDER = 5, BACTA = 6, HOLO = 7, PUNCH = 8, CHOKE = 9, SPEECH = 10, DROID = 11;
    private final float[] want = new float[COUNT], k = new float[COUNT];
    /** Takes the knobs of the track and those for every track. True while anything here is on or still fading out. */
    boolean want(float[] a, float[] all) { boolean on = false; for (int i = 0; i < COUNT; i++) { want[i] = Math.min(1, a[FIRST + i] + all[FIRST + i]); if (want[i] > .005f || k[i] > .005f) on = true; else k[i] = 0; } return on; }

    private float ref, edL, edR, sub1, sub2, sub3, sub4, subEnv, flip = 1, dustEnv, dLow, dHigh, podPh, podL, podR, bacPh, fast, slow, top, body, chokeNow = 1, shPos, drL, drR; private boolean was; private int seed = 98765, at, droidAt;
    private final float[] pL = new float[6], pR = new float[6], bz = new float[4], vz = new float[12], slL = new float[BUF], slR = new float[BUF], shL = new float[4096], shR = new float[4096], coL = new float[2048], coR = new float[2048]; private double clock;
    /** Formants of u, o, a, e, i: three Hz each. */
    private static final float[][] VOWEL = {{320, 800, 2250}, {500, 900, 2500}, {780, 1200, 2600}, {480, 1900, 2600}, {290, 2250, 3000}};
    private static float soft(float x) { if (x > 3) return 1; if (x < -3) return -1; float q = x * x; return x * (27 + q) / (27 + 9 * q); }

    /** beat: samples since the last beat, or -1 while nothing plays; step: samples in a sixteenth; hz: the song's home note, low. */
    void run(float[] l, float[] r, double beat, float step, float hz) {
        for (int i = 0; i < COUNT; i++) k[i] += (want[i] - k[i]) * .04f;
        if (k[CHOKE] > .004f) {
            // lets the hit through and closes on what follows it
            float p = 0; for (int i = 0; i < N; i++) p = Math.max(p, Math.max(Math.abs(l[i]), Math.abs(r[i]))); body = Math.max(p, body * .988f); top = Math.max(p, top * .99965f); float to = top < 1e-5f ? 1 : (float) Math.pow(Math.min(1, body / top), k[CHOKE] * 4.5f), g = chokeNow, d = (to - g) / N; for (int i = 0; i < N; i++) { g += d; l[i] *= g; r[i] *= g; } chokeNow = to;
        }
        if (k[PUNCH] > .004f) for (int i = 0; i < N; i++) { float p = Math.abs(l[i] + r[i]) * .5f; fast += (p - fast) * (p > fast ? .02f : .0016f); slow += (p - slow) * .0009f; float g = 1 + k[PUNCH] * 2.6f * Math.max(0, (fast - slow * 1.3f) / (fast + 1e-4f)); l[i] *= g; r[i] *= g; }
        if (k[FOLD] > .004f) {
            float p = 1e-4f; for (int i = 0; i < N; i++) p = Math.max(p, Math.max(Math.abs(l[i]), Math.abs(r[i]))); float from = Math.max(ref, 1e-4f); ref = Math.max(p, ref * .9985f); float d = (ref - from) / N, pre = .5f + 3.6f * k[FOLD], m = Math.min(1, k[FOLD] * 4);
            for (int i = 0; i < N; i++) { from += d; l[i] += (fold(l[i] / from * pre) * from * .62f - l[i]) * m; r[i] += (fold(r[i] / from * pre) * from * .62f - r[i]) * m; }
        }
        if (k[STAR] > .004f) for (int i = 0; i < N; i++) {
            // counts every second wave of the lows and plays that, an octave down
            float m = (l[i] + r[i]) * .5f; sub1 += (m - sub1) * .019f + TINY; sub2 += (sub1 - sub2) * .019f; boolean now = sub2 > 0; if (now && !was) flip = -flip; was = now; float p = Math.abs(sub2); subEnv += (p - subEnv) * (p > subEnv ? .01f : .0006f);
            sub3 += (flip * subEnv - sub3) * .011f; sub4 += (sub3 - sub4) * .011f; float y = sub4 * 3.6f * k[STAR]; l[i] += y; r[i] += y;
        }
        if (k[EDGE] > .004f) for (int i = 0; i < N; i++) { edL += (l[i] - edL) * .36f + TINY; edR += (r[i] - edR) * .36f + TINY; l[i] += soft((l[i] - edL) * 6) * .3f * k[EDGE]; r[i] += soft((r[i] - edR) * 6) * .3f * k[EDGE]; }
        if (k[DUST] > .004f) for (int i = 0; i < N; i++) {
            float p = (Math.abs(l[i]) + Math.abs(r[i])) * .5f; dustEnv += (p - dustEnv) * (p > dustEnv ? .02f : .0007f); seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5; float n = seed * 4.6566e-10f; if ((seed & 1023) == 0) n *= 4; dLow += (n - dLow) * .5f; dHigh += (dLow - dHigh) * .12f; float y = (dLow - dHigh) * dustEnv * 2.2f * k[DUST]; l[i] += y; r[i] += (seed & 4096) == 0 ? y : -y;
        }
        if (k[SPEECH] > .004f) speech(l, r);
        if (k[DROID] > .004f) {
            // a short echo tuned to the song's home note: everything sings it
            float d = Math.min(2000, SR / Math.max(30, hz)), fb = .6f + .34f * k[DROID], m = Math.min(1, k[DROID] * 3) * .8f, g = (1 - fb) * 3.4f + .18f;
            for (int i = 0; i < N; i++) { float p = droidAt - d + 4096; int q = (int) p; float f = p - q, x = coL[q & 2047] * (1 - f) + coL[q + 1 & 2047] * f, y = coR[q & 2047] * (1 - f) + coR[q + 1 & 2047] * f; drL += (x - drL) * .6f; drR += (y - drR) * .6f; coL[droidAt] = l[i] + drL * fb + TINY; coR[droidAt] = r[i] + drR * fb + TINY; droidAt = droidAt + 1 & 2047; l[i] += (coL[droidAt - 1 & 2047] * g - l[i]) * m; r[i] += (coR[droidAt - 1 & 2047] * g - r[i]) * m; }
        }
        if (k[POD] > .004f) {
            podPh += (.15f + 5 * k[POD] * k[POD]) * N / SR; if (podPh >= 1) podPh -= 1; float a = stage(300 * (float) Math.pow(2, 1.9f * (1 + SynthCore.sin(podPh)))), b = stage(300 * (float) Math.pow(2, 1.9f * (1 + SynthCore.sin((podPh + .18f) % 1)))), w = Math.min(.5f, k[POD] * 1.5f), fb = .62f * Math.min(1, k[POD] * 2);
            for (int i = 0; i < N; i++) { float x = l[i] + podL * fb + TINY, y = r[i] + podR * fb + TINY; for (int q = 0; q < 6; q++) { float u = a * x + pL[q]; pL[q] = x - a * u; x = u; u = b * y + pR[q]; pR[q] = y - b * u; y = u; } podL = x; podR = y; l[i] = l[i] * (1 - w) + x * w; r[i] = r[i] * (1 - w) + y * w; }
        }
        if (k[BACTA] > .004f) {
            bacPh += .55f * N / SR; if (bacPh >= 1) bacPh -= 1; float base = 9000 * (float) Math.pow(.045, k[BACTA]), m = Math.min(1, k[BACTA] * 6);
            low(l, 0, base * (float) Math.pow(2, .7f * k[BACTA] * SynthCore.sin(bacPh)), m); low(r, 2, base * (float) Math.pow(2, .7f * k[BACTA] * SynthCore.sin((bacPh + .3f) % 1)), m);
        }
        if (k[ORDER] > .004f) stutter(l, r, beat, step); else clock = 0;
        if (k[HOLO] > .004f) for (int i = 0; i < N; i++) {
            shL[at] = l[i]; shR[at] = r[i]; shPos += 1; if (shPos >= 2048) shPos -= 2048; float a = shPos, b = a >= 1024 ? a - 1024 : a + 1024, ga = 1 - Math.abs(a / 1024 - 1), gb = 1 - ga; int p = (int) (at - 2050 + a) & 4095, q = (int) (at - 2050 + b) & 4095; float g = k[HOLO] * .85f;
            l[i] += (shL[p] * ga + shL[q] * gb) * g; p = p - 331 & 4095; q = q - 331 & 4095; r[i] += (shR[p] * ga + shR[q] * gb) * g; at = at + 1 & 4095;
        }
    }
    /** Bounces a wave off the ceiling and the floor, rounded. */
    private static float fold(float x) { float p = x * .25f + .25f; p -= (float) Math.floor(p); float t = 1 - 4 * Math.abs(p - .5f); return t * (1.5f - .5f * t * t); }
    private static float stage(float f) { float t = (float) Math.tan(Math.PI * Math.min(12000, f) / SR); return (t - 1) / (t + 1); }
    private void low(float[] x, int o, float f, float m) { float g = (float) Math.tan(Math.PI * Math.min(16000, f) / SR), q = .62f, a1 = 1 / (1 + g * (g + q)), a2 = g * a1, a3 = g * a2; for (int i = 0; i < N; i++) { float v3 = x[i] + TINY - bz[o + 1], v1 = a1 * bz[o] + a2 * v3, v2 = bz[o + 1] + a2 * bz[o] + a3 * v3; bz[o] = 2 * v1 - bz[o]; bz[o + 1] = 2 * v2 - bz[o + 1]; x[i] += (v2 - x[i]) * m; } }
    private void speech(float[] l, float[] r) {
        float p = k[SPEECH] * 3.999f, m = Math.min(1, k[SPEECH] * 8) * .92f; int v = (int) p; float f = p - v; float[] a = VOWEL[v], b = VOWEL[Math.min(4, v + 1)]; for (int i = 0; i < N; i++) { slL0[i] = slR0[i] = 0; }
        for (int q = 0; q < 3; q++) { float g = (float) Math.tan(Math.PI * (a[q] + (b[q] - a[q]) * f) / SR), d = .13f, a1 = 1 / (1 + g * (g + d)), a2 = g * a1, lv = q == 0 ? .5f : q == 1 ? .36f : .2f; int o = q * 4;
            for (int i = 0; i < N; i++) { float v3 = l[i] + TINY - vz[o + 1], v1 = a1 * vz[o] + a2 * v3, v2 = vz[o + 1] + g * v1; vz[o] = 2 * v1 - vz[o]; vz[o + 1] = 2 * v2 - vz[o + 1]; slL0[i] += v1 * lv; v3 = r[i] + TINY - vz[o + 3]; v1 = a1 * vz[o + 2] + a2 * v3; v2 = vz[o + 3] + g * v1; vz[o + 2] = 2 * v1 - vz[o + 2]; vz[o + 3] = 2 * v2 - vz[o + 3]; slR0[i] += v1 * lv; } }
        for (int i = 0; i < N; i++) { l[i] += (slL0[i] * 2.2f - l[i]) * m; r[i] += (slR0[i] * 2.2f - r[i]) * m; }
    }
    private final float[] slL0 = new float[N], slR0 = new float[N];
    /** The end of every beat is caught and fired again and again: its last quarter, its second half, or all of it. */
    private void stutter(float[] l, float[] r, double beat, float step) {
        if (beat >= 0) clock = beat; float reach = step * (k[ORDER] < .34f ? 1 : k[ORDER] < .67f ? 2 : 4), m = Math.min(1, k[ORDER] * 10); int len = (int) Math.min(BUF - 1, step / 2); double all = step * 4.0;
        for (int i = 0; i < N; i++) {
            clock += 1; if (clock >= all) clock -= all; int q = (int) (clock - (all - reach)); if (q < 0) continue; if (q < len) { slL[q] = l[i]; slR[q] = r[i]; continue; }
            int a = q % len; float w = Math.min(1, Math.min(a, len - a) / 48f) * (1 - .12f * (q / len)); l[i] += (slL[a] * w - l[i]) * m; r[i] += (slR[a] * w - r[i]) * m;
        }
    }
}
