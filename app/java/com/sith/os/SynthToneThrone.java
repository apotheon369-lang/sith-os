package com.sith.os;

/**
 * Throne: dark additive drawbar organ with gothic chapel harmonic stops,
 * detuned reed chorus pipes, subtle key click, and stereo rotary speaker modulation.
 * Pure Java, zero allocation after construction, 532 floats of buffers per voice.
 */
final class SynthToneThrone extends SynthTone {
    static final String NAME = "Throne";
    static final String SAYS = "Dark organ, drawbars and a turning speaker";
    static final String[] KNOBS = {"Stops", "Chapel", "Reeds", "Spin"};
    static final String[] TELLS = {
            "sub-octave rumble to full pipe organ drawbars",
            "adds gothic fifth, twelfth and high chapel stops",
            "detuned reed chorus pipes and subtle key click",
            "turns the stereo horn and woofer speaker"
    };
    static final String[] PRESET_NAMES = {
            "Imperial organ", "Exegol liturgy", "Mustafar pipes", "Sith drawbars",
            "Throne pedal", "Dark chapel", "Crimson rotary", "Sith vespers"
    };
    /** 0 bass, 1 lead, 2 keys, 3 pad */
    static final int[] ROLE = {2, 3, 2, 2, 0, 3, 1, 2};
    /** Exact order of SynthPatch.vst(): m1..m4, cutoff, bite, sweep, attack, decay, hold, fade, sweepTime, mono, glide, level, lfoSpeed, vibrato, wobble, sub. */
    static final float[][] PRESETS = {
            {0.68f, 0.45f, 0.30f, 0.25f, 4600f, 0.12f, 0.5f, 0.008f, 0.40f, 0.90f, 0.28f, 0.30f, 0f, 0f, 0.60f, 4.50f, 0f, 0f, 0.15f},
            {0.52f, 0.85f, 0.22f, 0.45f, 3400f, 0.08f, 0.6f, 0.350f, 1.20f, 0.92f, 1.60f, 1.10f, 0f, 0f, 0.55f, 0.35f, 0f, 0.25f, 0.20f},
            {0.82f, 0.62f, 0.88f, 0.18f, 5800f, 0.18f, 0.8f, 0.006f, 0.50f, 0.88f, 0.24f, 0.35f, 0f, 0f, 0.52f, 5.20f, 0f, 0f, 0f},
            {0.48f, 0.22f, 0.52f, 0.55f, 4200f, 0.10f, 0.4f, 0.004f, 0.35f, 0.85f, 0.18f, 0.22f, 0f, 0f, 0.62f, 4.80f, 0f, 0f, 0f},
            {0.10f, 0.12f, 0.20f, 0.08f, 1100f, 0.15f, 1.1f, 0.006f, 0.45f, 0.92f, 0.22f, 0.25f, 1f, 0.04f, 0.72f, 2.50f, 0f, 0f, 0.55f},
            {0.35f, 0.92f, 0.18f, 0.62f, 3800f, 0.06f, 0.4f, 0.220f, 1.10f, 0.88f, 1.35f, 0.90f, 0f, 0f, 0.56f, 0.28f, 0f, 0.20f, 0f},
            {0.92f, 0.55f, 0.45f, 0.90f, 6400f, 0.16f, 0.7f, 0.004f, 0.30f, 0.92f, 0.20f, 0.25f, 1f, 0.03f, 0.54f, 6.20f, 0.05f, 0f, 0f},
            {0.42f, 0.70f, 0.40f, 0.32f, 3200f, 0.10f, 0.5f, 0.014f, 0.60f, 0.88f, 0.42f, 0.40f, 0f, 0f, 0.58f, 0.60f, 0f, 0.15f, 0.10f}
    };

    // Classic 9 drawbar ratios: 16', 5 1/3', 8', 4', 2 2/3', 2', 1 3/5', 1 1/3', 1'
    private static final int BARS = 9;
    private static final float[] RATIO = {0.5f, 1.5f, 1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f, 8.0f};
    // Foundation profile across Stops (low = dark 16'+8', mid = 8'+4'+16', high = full organ)
    private static final float[] BASE_LOW  = {0.95f, 0.00f, 0.82f, 0.10f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f};
    private static final float[] BASE_MID  = {0.72f, 0.22f, 0.95f, 0.65f, 0.28f, 0.32f, 0.00f, 0.00f, 0.00f};
    private static final float[] BASE_HIGH = {0.80f, 0.55f, 1.00f, 0.88f, 0.68f, 0.72f, 0.48f, 0.50f, 0.62f};
    // Gothic chapel mutation weights added by Chapel knob
    private static final float[] CHAPEL_W  = {0.00f, 0.65f, 0.00f, 0.18f, 0.78f, 0.22f, 0.62f, 0.55f, 0.72f};

    private static final int DEL_LEN = 256, DEL_MASK = DEL_LEN - 1;

    private final float[] barAmp = new float[BARS];
    private final float[] ph = new float[BARS];
    private final float[] reedPh = new float[2];
    private final float[] delL = new float[DEL_LEN];
    private final float[] delR = new float[DEL_LEN];

    private int seed, delAt, clickLeft;
    private float f, fReedL, fReedR;
    private float normGain, reedGain, reedDrive, clickAmp, clickEnv, clickLp, clickDecay;
    private float spinAmt, hornPh, hornInc, wooferPh, wooferInc, delScale;
    private float velAmt;

    private static float clamp01(float x) {
        return x < 0f ? 0f : x > 1f ? 1f : x;
    }

    private static float wrap(float p) {
        p -= (float) Math.floor(p);
        return p >= 1f ? 0f : p;
    }

    private static float turn(float p) {
        return p >= 1f ? p - 1f : p;
    }

    private float noise() {
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return seed * 4.6566129e-10f;
    }

    @Override
    void start(SynthPatch p, int no, float vel) {
        seed = (7919 * (no + 1)) | 1;
        l = r = 0f;
        delAt = 0;
        clickLp = 0f;
        for (int i = 0; i < BARS; i++) {
            // Subtle deterministic phase offsets prevent artificial click spike when all drawbars align
            ph[i] = wrap(i * 0.381966f + no * 0.173f);
            barAmp[i] = 0f;
        }
        reedPh[0] = wrap(no * 0.291f);
        reedPh[1] = wrap(no * 0.617f + 0.31f);
        hornPh = wrap(no * 0.137f);
        wooferPh = wrap(no * 0.419f + 0.5f);
        java.util.Arrays.fill(delL, 0f);
        java.util.Arrays.fill(delR, 0f);
        hit(p, vel);
    }

    @Override
    void hit(SynthPatch p, float vel) {
        velAmt = clamp01(vel);
        // Schedule a short key click burst (~3 ms at 48 kHz; updated in chunk with exact rate)
        clickLeft = 144;
        clickEnv = 1f;
        clickDecay = 0.965f;
    }

    @Override
    void chunk(SynthPatch p, float fIn, float env, float lfo, float bend, float rate) {
        float sr = rate > 1000f ? rate : 48000f;
        float fc = fIn < 0.0001f ? 0.0001f : fIn > 0.46f ? 0.46f : fIn;
        this.f = fc;

        float stops = clamp01(p.m1 + clamp01(bend) * 0.25f);
        float chapel = clamp01(p.m2);
        float reeds = clamp01(p.m3);
        float spin = clamp01(p.m4);

        // Compute drawbar amplitudes with smooth Nyquist anti-aliasing rolloff
        float sumSq = 0f;
        float chapelOpen = chapel * (0.65f + 0.35f * clamp01(env));
        for (int i = 0; i < BARS; i++) {
            float base;
            if (stops <= 0.5f) {
                float u = stops * 2f;
                base = BASE_LOW[i] + (BASE_MID[i] - BASE_LOW[i]) * u;
            } else {
                float u = (stops - 0.5f) * 2f;
                base = BASE_MID[i] + (BASE_HIGH[i] - BASE_MID[i]) * u;
            }
            float amp = base + CHAPEL_W[i] * chapelOpen * 0.75f;
            float fi = fc * RATIO[i];
            // Smooth rolloff between 0.38*sr and 0.46*sr to stay completely alias-free
            float alias = (0.46f - fi) * 12.5f;
            if (alias <= 0f) amp = 0f;
            else if (alias < 1f) amp *= alias;
            barAmp[i] = amp;
            sumSq += amp * amp;
        }

        // Reed chorus pipes: gently detuned pair with warm odd-harmonic saturation
        float reedDetune = 0.0022f + 0.0048f * reeds;
        fReedL = Math.min(0.45f, fc * (1f + reedDetune));
        fReedR = Math.min(0.45f, fc * (1f - reedDetune * 0.87f));
        reedGain = reeds * 0.42f * Math.max(0f, Math.min(1f, (0.45f - fc) * 8f));
        reedDrive = 1.0f + reeds * 2.4f;

        // Subtle key click scaled by velocity and Reeds knob
        clickAmp = (0.04f + 0.24f * reeds) * (0.45f + 0.55f * velAmt);
        clickDecay = (float) Math.exp(-1.0 / (0.0022f * sr));

        // Normalize overall level to keep output comfortably inside [-1, 1]
        float energy = sumSq + reedGain * reedGain * 2f + 0.35f;
        normGain = 0.82f / (float) Math.sqrt(energy);

        // Stereo rotary speaker (Leslie horn & woofer)
        spinAmt = spin;
        if (spin > 0.002f) {
            float hornHz = 0.75f + 5.8f * spin * spin;
            float wooferHz = 0.45f + 4.3f * spin * spin;
            hornInc = hornHz / sr;
            wooferInc = wooferHz / sr;
            // Scale delay excursion to sample rate (~1.2 ms depth at 48 kHz, doubled samples at 96 kHz)
            delScale = Math.min(90f, 0.0012f * sr * spin);
        } else {
            hornInc = 0f;
            wooferInc = 0f;
            delScale = 0f;
        }
    }

    private float readDelay(float[] buf, float delaySamples) {
        float pos = delAt - delaySamples + DEL_LEN;
        int idx = (int) pos;
        float frac = pos - idx;
        return buf[idx & DEL_MASK] * (1f - frac) + buf[(idx + 1) & DEL_MASK] * frac;
    }

    @Override
    void next() {
        float lowSum = 0f;   // 16' and 8' routed through slower woofer
        float highSum = 0f;  // upper drawbars routed through faster rotary horn

        for (int i = 0; i < BARS; i++) {
            float a = barAmp[i];
            if (a > 0.001f) {
                float s = SynthCore.sin(ph[i]) * a;
                if (i == 0 || i == 2) lowSum += s;
                else highSum += s;
            }
            float fi = f * RATIO[i];
            if (fi < 0.48f) {
                ph[i] = turn(ph[i] + fi);
            }
        }

        // Reed chorus pipes (soft-clipped fundamental + gentle 2nd/3rd harmonics)
        float reedL = 0f, reedR = 0f;
        if (reedGain > 0.001f) {
            float sL = SynthCore.sin(reedPh[0]) * 0.72f;
            float sR = SynthCore.sin(reedPh[1]) * 0.72f;
            if (fReedL * 2f < 0.45f) sL += SynthCore.sin(wrap(reedPh[0] * 2f)) * 0.28f;
            if (fReedR * 2f < 0.45f) sR += SynthCore.sin(wrap(reedPh[1] * 2f)) * 0.28f;
            if (fReedL * 3f < 0.45f) sL += SynthCore.sin(wrap(reedPh[0] * 3f)) * 0.16f;
            if (fReedR * 3f < 0.45f) sR += SynthCore.sin(wrap(reedPh[1] * 3f)) * 0.16f;
            float dL = sL * reedDrive;
            float dR = sR * reedDrive;
            reedL = (dL / (1f + Math.abs(dL))) * reedGain * 1.4f;
            reedR = (dR / (1f + Math.abs(dR))) * reedGain * 1.4f;
            reedPh[0] = turn(reedPh[0] + fReedL);
            reedPh[1] = turn(reedPh[1] + fReedR);
        }

        // Subtle deterministic mechanical key click on attack
        float click = 0f;
        if (clickLeft > 0) {
            clickLeft--;
            float n = noise();
            clickLp += (n - clickLp) * 0.35f;
            click = clickLp * clickAmp * clickEnv;
            clickEnv *= clickDecay;
        }

        float hornInL = (highSum + reedL + click) * normGain;
        float hornInR = (highSum + reedR + click) * normGain;
        float wooferIn = lowSum * normGain;

        if (spinAmt <= 0.002f) {
            l = wooferIn + hornInL;
            r = wooferIn + hornInR;
            return;
        }

        // Advance rotary horn and woofer LFO phases
        hornPh = turn(hornPh + hornInc);
        wooferPh = turn(wooferPh + wooferInc);

        float hSinL = SynthCore.sin(hornPh);
        float hSinR = SynthCore.sin(wrap(hornPh + 0.5f));
        float wSinL = SynthCore.sin(wooferPh);
        float wSinR = SynthCore.sin(wrap(wooferPh + 0.5f));

        // Write horn signal to stereo Doppler delay buffer
        delL[delAt] = hornInL;
        delR[delAt] = hornInR;

        float dlyL = 12f + delScale * (0.5f + 0.5f * hSinL);
        float dlyR = 12f + delScale * (0.5f + 0.5f * hSinR);
        float hornOutL = readDelay(delL, dlyL);
        float hornOutR = readDelay(delR, dlyR);
        delAt = (delAt + 1) & DEL_MASK;

        // Stereo amplitude modulation (gentle Leslie sweep)
        float hMod = 0.28f * spinAmt;
        float wMod = 0.16f * spinAmt;
        float hGainL = 1f + hMod * hSinL;
        float hGainR = 1f + hMod * hSinR;
        float wGainL = 1f + wMod * wSinL;
        float wGainR = 1f + wMod * wSinR;

        // Slight stereo crossfeed preserves mono compatibility and fullness
        float hl = hornOutL * hGainL;
        float hr = hornOutR * hGainR;
        l = wooferIn * wGainL + hl * 0.85f + hr * 0.15f;
        r = wooferIn * wGainR + hr * 0.85f + hl * 0.15f;
    }
}
