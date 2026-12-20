package com.sith.os;

/** Eight newer Star Wars one-knob effects for a track, saved as knobs 36 to 43. Each does nothing at zero. Pure Java, nothing allocated while it runs. */
final class SynthDark {
    static final int FIRST = 36, COUNT = 8;
    static final String[] NAMES = {
        "Tie Scream", "Tractor Beam", "Bowcaster", "Blaster",
        "Krayt Roar", "Cloak", "Force Ghost", "Probe Droid"
    };
    static final String[] TELLS = {
        "two engines screaming past each other",
        "drags the pitch down",
        "a hard, clipped snap on every hit",
        "a filter that fires on every hit",
        "lows, mids and highs roar on their own",
        "slips from side to side and fades",
        "an echo that plays backwards",
        "a filter that steps in time"
    };

    private static final int SR = SynthCore.SR, N = SynthCore.N;
    private static final int TIE = 0, TRACTOR = 1, BOW = 2, BLASTER = 3, DET = 4, CLOAK = 5, GHOST = 6, PROBE = 7;

    private static final int TB_BUF = 4096, TB_M = TB_BUF - 1, TB_WIN = 2048, TB_HALF = TB_WIN / 2;
    private static final int FG_BUF = 16384, FG_M = FG_BUF - 1, FG_MAX_LEN = 7680;
    private static final float[] PD_STEPS = {
        1.0f, 2.4f, 0.72f, 3.1f, 1.4f, 0.55f, 4.2f, 1.85f,
        0.9f, 3.6f, 1.25f, 2.75f, 0.62f, 4.8f, 1.6f, 2.15f
    };

    private final float[] want = new float[COUNT], k = new float[COUNT];

    // Tie Scream
    private float tiePhL, tiePhR;
    // Tractor Beam
    private final float[] tbL = new float[TB_BUF], tbR = new float[TB_BUF];
    private int tbAt;
    private float tbPos;
    // Bowcaster
    private float bcFast, bcSlow;
    // Blaster
    private float blFast, blSlow, blEnv, blCool;
    private final float[] blZ = new float[4];
    // Detonator
    private float detLowL, detLowR, detHiL, detHiR;
    // Cloak
    private float clPh;
    // Force Ghost
    private final float[] fgL = new float[FG_BUF], fgR = new float[FG_BUF];
    private int fgAt;
    private float fgPh, fgLpL, fgLpR;
    // Probe Droid
    private double pdClock;
    private int pdIdx;
    private float pdCur = 1.0f;
    private final float[] pdZ = new float[4];

    /** Takes the knobs of the track and those for every track. True while anything here is on or still fading out. */
    boolean want(float[] a, float[] all) {
        boolean on = false;
        for (int i = 0; i < COUNT; i++) {
            float v = a[FIRST + i] + all[FIRST + i];
            if (v < 0f || Float.isNaN(v)) v = 0f;
            else if (v > 1f) v = 1f;
            want[i] = v;
            if (want[i] > .005f || k[i] > .005f) on = true;
            else k[i] = 0f;
        }
        return on;
    }

    private static float soft(float x) {
        if (x > 3f) return 1f;
        if (x < -3f) return -1f;
        float q = x * x;
        return x * (27f + q) / (27f + 9f * q);
    }

    private static float hardClip(float x, float lim) {
        if (x > lim) return lim;
        if (x < -lim) return -lim;
        return x;
    }

    private static float wrap01(float p) {
        p -= (float) Math.floor(p);
        if (p < 0f) p += 1f;
        if (p >= 1f) p = 0f;
        return p;
    }

    private static float svfLow(float in, float[] z, int o, float g, float q) {
        float a1 = 1f / (1f + g * (g + q));
        float a2 = g * a1;
        float a3 = g * a2;
        float v3 = in - z[o + 1];
        float v1 = a1 * z[o] + a2 * v3;
        float v2 = z[o + 1] + a2 * z[o] + a3 * v3;
        z[o] = 2f * v1 - z[o];
        z[o + 1] = 2f * v2 - z[o + 1];
        if (Math.abs(z[o]) < 1e-18f) z[o] = 0f;
        if (Math.abs(z[o + 1]) < 1e-18f) z[o + 1] = 0f;
        return v2;
    }

    /** beat: samples since the last beat, or -1 while nothing plays; step: samples in a sixteenth; hz: the song's home note, low. */
    void run(float[] l, float[] r, double beat, float step, float hz) {
        for (int i = 0; i < COUNT; i++) {
            if (want[i] == 0f && k[i] == 0f) continue;
            k[i] += (want[i] - k[i]) * .04f;
            if (k[i] < 1e-4f && want[i] == 0f) k[i] = 0f;
        }
        if (k[TIE] > .004f) tieScream(l, r, k[TIE]);
        if (k[TRACTOR] > .004f) tractorBeam(l, r, k[TRACTOR]);
        if (k[BOW] > .004f) bowcaster(l, r, k[BOW]);
        if (k[BLASTER] > .004f) blaster(l, r, k[BLASTER]);
        if (k[DET] > .004f) detonator(l, r, k[DET]);
        if (k[CLOAK] > .004f) cloak(l, r, k[CLOAK]);
        if (k[GHOST] > .004f) forceGhost(l, r, k[GHOST], step);
        if (k[PROBE] > .004f) probeDroid(l, r, k[PROBE], beat, step, hz);
        else pdClock = 0;
    }

    /** 36: Twin-carrier ring modulator for metallic screams. */
    private void tieScream(float[] l, float[] r, float amt) {
        float freq = 110f * (float) Math.pow(13.5, amt);
        float dL = freq / SR;
        float dR = (freq * 1.015f) / SR;
        float wet = Math.min(1f, amt * 1.4f);
        float dry = 1f - wet * 0.7f;
        for (int i = 0; i < N; i++) {
            tiePhL = wrap01(tiePhL + dL);
            tiePhR = wrap01(tiePhR + dR);
            float cL = SynthCore.sin(tiePhL) * 0.78f + SynthCore.sin(wrap01(tiePhL * 2f)) * 0.22f;
            float cR = SynthCore.sin(tiePhR) * 0.78f + SynthCore.sin(wrap01(tiePhR * 2f)) * 0.22f;
            float mL = soft(l[i] * cL * (1.2f + amt * 0.8f));
            float mR = soft(r[i] * cR * (1.2f + amt * 0.8f));
            l[i] = l[i] * dry + mL * wet;
            r[i] = r[i] * dry + mR * wet;
        }
    }

    /** 37: Dual-tap pitch shifter dragging the pitch down up to an octave. */
    private void tractorBeam(float[] l, float[] r, float amt) {
        float drop = amt * 0.5f;
        float mix = Math.min(1f, amt * 1.6f);
        for (int i = 0; i < N; i++) {
            tbL[tbAt] = l[i];
            tbR[tbAt] = r[i];
            float offA = 2f + tbPos;
            float posB = tbPos >= TB_HALF ? tbPos - TB_HALF : tbPos + TB_HALF;
            float offB = 2f + posB;
            float gA = 1f - Math.abs(tbPos / TB_HALF - 1f);
            float gB = 1f - gA;

            float pA = tbAt - offA + TB_BUF;
            int qA = (int) pA;
            float fA = pA - qA;
            float aL = tbL[qA & TB_M] * (1f - fA) + tbL[(qA + 1) & TB_M] * fA;
            float aR = tbR[qA & TB_M] * (1f - fA) + tbR[(qA + 1) & TB_M] * fA;

            float pB = tbAt - offB + TB_BUF;
            int qB = (int) pB;
            float fB = pB - qB;
            float bL = tbL[qB & TB_M] * (1f - fB) + tbL[(qB + 1) & TB_M] * fB;
            float bR = tbR[qB & TB_M] * (1f - fB) + tbR[(qB + 1) & TB_M] * fB;

            float wL = aL * gA + bL * gB;
            float wR = aR * gA + bR * gB;
            l[i] += (wL - l[i]) * mix;
            r[i] += (wR - r[i]) * mix;

            tbAt = (tbAt + 1) & TB_M;
            tbPos += drop;
            if (tbPos >= TB_WIN) tbPos -= TB_WIN;
        }
    }

    /** 38: Hard clipped attack enhancer triggered by transients. */
    private void bowcaster(float[] l, float[] r, float amt) {
        float mix = Math.min(1f, amt * 2.0f);
        float lim = 1f / (1f + amt * 0.45f);
        float makeup = 1f / (1f + amt * 0.15f);
        for (int i = 0; i < N; i++) {
            float p = (Math.abs(l[i]) + Math.abs(r[i])) * 0.5f;
            bcFast += (p - bcFast) * (p > bcFast ? 0.08f : 0.003f);
            bcSlow += (p - bcSlow) * 0.0008f;
            float tr = (bcFast - bcSlow * 1.15f) / (bcFast + 1e-4f);
            if (tr < 0f) tr = 0f;
            float drive = 1f + amt * (1.2f + tr * 14f);
            float cL = hardClip(l[i] * drive, lim) * makeup;
            float cR = hardClip(r[i] * drive, lim) * makeup;
            l[i] += (cL - l[i]) * mix;
            r[i] += (cR - r[i]) * mix;
        }
    }

    /** 39: Resonant filter that fires downward like a laser shot on each hit. */
    private void blaster(float[] l, float[] r, float amt) {
        float mix = Math.min(1f, amt * 1.5f);
        float decay = 0.9955f + 0.003f * amt;
        float q = 0.56f - 0.24f * amt;
        float maxCut = Math.min(SR * 0.4f, 10000f);
        for (int i = 0; i < N; i++) {
            float p = (Math.abs(l[i]) + Math.abs(r[i])) * 0.5f;
            blFast += (p - blFast) * (p > blFast ? 0.12f : 0.002f);
            blSlow += (p - blSlow) * 0.0007f;
            if (blCool > 0f) blCool -= 1f;
            else if (blFast > blSlow * 1.6f + 0.004f) {
                blEnv = 1f;
                blCool = SR * 0.04f;
            }
            float cut = 180f + blEnv * blEnv * maxCut;
            if (cut > maxCut) cut = maxCut;
            float g = (float) Math.tan(Math.PI * cut / SR);
            float fL = svfLow(l[i], blZ, 0, g, q);
            float fR = svfLow(r[i], blZ, 2, g, q);
            l[i] += (fL - l[i]) * mix;
            r[i] += (fR - r[i]) * mix;
            blEnv *= decay;
            if (blEnv < 1e-5f) blEnv = 0f;
        }
    }

    /** 40: Three-band distortion splitting lows, mids, and highs. */
    private void detonator(float[] l, float[] r, float amt) {
        float cLow = (float) (1.0 - Math.exp(-2.0 * Math.PI * 240.0 / SR));
        float cHi = (float) (1.0 - Math.exp(-2.0 * Math.PI * 2600.0 / SR));
        float dLow = 1f + amt * 4.5f;
        float dMid = 1f + amt * 9.0f;
        float dHi = 1f + amt * 12.0f;
        float comp = 1f / (1f + 0.9f * amt);
        for (int i = 0; i < N; i++) {
            float xL = l[i], xR = r[i];
            detLowL += (xL - detLowL) * cLow;
            detLowR += (xR - detLowR) * cLow;
            detHiL += (xL - detHiL) * cHi;
            detHiR += (xR - detHiR) * cHi;
            if (Math.abs(detLowL) < 1e-18f) detLowL = 0f;
            if (Math.abs(detLowR) < 1e-18f) detLowR = 0f;
            if (Math.abs(detHiL) < 1e-18f) detHiL = 0f;
            if (Math.abs(detHiR) < 1e-18f) detHiR = 0f;

            float hiL = xL - detHiL, hiR = xR - detHiR;
            float midL = xL - detLowL - hiL, midR = xR - detLowR - hiR;

            float outL = soft(detLowL * dLow) * 0.72f
                + soft(midL * dMid + 0.12f * amt * midL * Math.abs(midL)) * 0.68f
                + hardClip(hiL * dHi, 0.72f) * 0.65f;
            float outR = soft(detLowR * dLow) * 0.72f
                + soft(midR * dMid + 0.12f * amt * midR * Math.abs(midR)) * 0.68f
                + hardClip(hiR * dHi, 0.72f) * 0.65f;

            l[i] += (outL * comp - xL) * amt;
            r[i] += (outR * comp - xR) * amt;
        }
    }

    /** 41: Auto-panning stereo sweep with gentle fade in and out. */
    private void cloak(float[] l, float[] r, float amt) {
        float rate = 0.25f + 4.25f * amt * amt;
        float dPh = rate / SR;
        for (int i = 0; i < N; i++) {
            clPh = wrap01(clPh + dPh);
            float pan = 0.5f + 0.5f * SynthCore.sin(clPh);
            float fade = 1f - amt * 0.55f * (0.5f + 0.5f * SynthCore.sin(wrap01(clPh * 2f)));
            float pL = 0.08f + 0.92f * (1f - pan);
            float pR = 0.08f + 0.92f * pan;
            float wL = l[i] * pL * fade;
            float wR = r[i] * pR * fade;
            l[i] += (wL - l[i]) * amt;
            r[i] += (wR - r[i]) * amt;
        }
    }

    /** 42: Smooth two-head backwards echo. */
    private void forceGhost(float[] l, float[] r, float amt, float step) {
        int len = step > 100f && !Float.isNaN(step) && !Float.isInfinite(step)
            ? (int) Math.min(FG_MAX_LEN, Math.max(1024f, step * 2f))
            : 4096;
        float dPh = 1f / len;
        float fb = 0.28f * amt;
        float wet = amt * 0.85f;
        float damp = 0.35f;
        for (int i = 0; i < N; i++) {
            float pA = fgPh;
            float pB = pA >= 0.5f ? pA - 0.5f : pA + 0.5f;
            float gA = 1f - Math.abs(2f * pA - 1f);
            float gB = 1f - gA;
            float offA = 2f + pA * (2f * len - 4f);
            float offB = 2f + pB * (2f * len - 4f);

            int iA = (fgAt - (int) offA + FG_BUF) & FG_M;
            int iB = (fgAt - (int) offB + FG_BUF) & FG_M;
            float revL = fgL[iA] * gA + fgL[iB] * gB;
            float revR = fgR[iA] * gA + fgR[iB] * gB;

            fgLpL += (revL - fgLpL) * damp;
            fgLpR += (revR - fgLpR) * damp;
            if (Math.abs(fgLpL) < 1e-18f) fgLpL = 0f;
            if (Math.abs(fgLpR) < 1e-18f) fgLpR = 0f;

            fgL[fgAt] = soft(l[i] + fgLpL * fb);
            fgR[fgAt] = soft(r[i] + fgLpR * fb);

            l[i] += fgLpL * wet;
            r[i] += fgLpR * wet;

            fgAt = (fgAt + 1) & FG_M;
            fgPh += dPh;
            if (fgPh >= 1f) fgPh -= 1f;
        }
    }

    /** 43: Deterministic stepped resonant filter locked to the song's sixteenth-note grid. */
    private void probeDroid(float[] l, float[] r, float amt, double beat, float step, float hz) {
        float st = (step > 64f && !Float.isNaN(step) && !Float.isInfinite(step)) ? step : SR * 0.125f;
        float base = (hz > 20f && !Float.isNaN(hz) && !Float.isInfinite(hz)) ? hz * 4f : 440f;
        if (base < 120f) base = 120f;
        if (base > 1600f) base = 1600f;
        if (beat >= 0 && !Double.isNaN(beat) && !Double.isInfinite(beat)) pdClock = beat;
        float rate = amt > 0.68f ? st * 0.5f : st;
        float loopLen = rate * PD_STEPS.length;
        float q = 0.62f - 0.28f * amt;
        float mix = Math.min(1f, amt * 1.4f);
        float maxCut = Math.min(SR * 0.4f, 12000f);
        for (int i = 0; i < N; i++) {
            pdClock += 1.0;
            if (pdClock >= loopLen) pdClock -= Math.floor(pdClock / loopLen) * loopLen;
            int idx = (int) (pdClock / rate);
            if (idx < 0) idx = 0;
            else if (idx >= PD_STEPS.length) idx = PD_STEPS.length - 1;
            pdIdx = idx;
            float target = PD_STEPS[pdIdx];
            pdCur += (target - pdCur) * 0.045f;
            float cut = base * (1f + (pdCur - 1f) * amt);
            if (cut < 120f) cut = 120f;
            else if (cut > maxCut) cut = maxCut;
            float g = (float) Math.tan(Math.PI * cut / SR);
            float fL = svfLow(l[i], pdZ, 0, g, q);
            float fR = svfLow(r[i], pdZ, 2, g, q);
            l[i] += (fL - l[i]) * mix;
            r[i] += (fR - r[i]) * mix;
        }
    }
}
