package com.sith.os;

/**
 * Droid: robot voices, Casio CZ-style phase distortion, and vintage chip synthesis.
 * Four knobs: Circuit (phase distortion shape), Logic (pulse-width and chip harmonics),
 * Glitch (bit/rate aliasing crunch), Chirp (fast attack pitch blip).
 * Pure Java, zero allocation after constructor, safe from MIDI 12 to 120 at 48/96 kHz.
 */
final class SynthToneDroid extends SynthTone {
    static final String NAME = "Droid";
    static final String SAYS = "Robot voices, bent phases and old chips";
    static final String[] KNOBS = {"Circuit", "Logic", "Glitch", "Chirp"};
    static final String[] TELLS = {
            "bends the wave from smooth to sharp",
            "pulse width and chip harmonics",
            "gritty bit and sample-rate crunch",
            "fast robot pitch blip on each hit"
    };
    static final String[] PRESET_NAMES = {
            "Binary chirp", "GONK bass", "Astromech lead", "Chip matrix",
            "Servo keys", "Protocol pad", "MSE-6 glitch", "B1 pulse bass"
    };
    /** 0 bass, 1 lead, 2 keys, 3 pad. */
    static final int[] ROLE = {1, 0, 1, 2, 2, 3, 1, 0};
    /** m1..m4, cutoff, bite, sweep, attack, decay, hold, fade, sweepTime, mono, glide, level, lfoSpeed, vibrato, wobble, sub. */
    static final float[][] PRESETS = {
            {0.42f, 0.35f, 0.18f, 0.78f, 5400f, 0.18f, 0.8f, 0.002f, 0.32f, 0.55f, 0.22f, 0.2f, 1f, 0.03f, 0.52f, 6.2f, 0.08f, 0f, 0f},
            {0.58f, 0.48f, 0.22f, 0.3f, 920f, 0.28f, 1.8f, 0.003f, 0.45f, 0.75f, 0.18f, 0.22f, 1f, 0.04f, 0.7f, 4.0f, 0f, 0f, 0.48f},
            {0.68f, 0.62f, 0.12f, 0.42f, 6200f, 0.14f, 0.6f, 0.004f, 0.4f, 0.8f, 0.26f, 0.3f, 1f, 0.05f, 0.48f, 5.8f, 0.12f, 0f, 0f},
            {0.35f, 0.72f, 0.25f, 0.18f, 4800f, 0.12f, 1.2f, 0.002f, 0.55f, 0.15f, 0.24f, 0.18f, 0f, 0f, 0.56f, 5.0f, 0f, 0f, 0f},
            {0.82f, 0.28f, 0.34f, 0.25f, 4200f, 0.2f, 0.9f, 0.003f, 0.65f, 0.25f, 0.35f, 0.28f, 0f, 0f, 0.52f, 3.8f, 0.04f, 0.08f, 0f},
            {0.26f, 0.45f, 0.08f, 0f, 2400f, 0.1f, 0.5f, 0.45f, 1.2f, 0.85f, 1.4f, 1.1f, 0f, 0f, 0.5f, 0.28f, 0f, 0.35f, 0f},
            {0.76f, 0.85f, 0.72f, 0.88f, 7000f, 0.22f, 1.1f, 0.001f, 0.25f, 0.4f, 0.16f, 0.14f, 1f, 0.02f, 0.46f, 7.5f, 0.06f, 0.12f, 0f},
            {0.18f, 0.92f, 0.3f, 0.15f, 1450f, 0.24f, 1.5f, 0.002f, 0.38f, 0.68f, 0.15f, 0.18f, 1f, 0.03f, 0.65f, 4.8f, 0f, 0f, 0.35f}
    };

    private float phL, phR, phF, f, fR, fF;
    private float a, b, c, d;
    private float knee, resMult, pw, formMix, velGain;
    private float chirp, chirpDecay, chirpAmt;
    private float holdL, holdR, qLevels;
    private int decim, holdCount;
    private float dcL, dcR;

    void start(SynthPatch p, int no, float vel) {
        phL = phR = phF = 0f;
        f = fR = fF = 0f;
        holdL = holdR = 0f;
        dcL = dcR = 0f;
        holdCount = 0;
        hit(p, vel);
    }

    void hit(SynthPatch p, float vel) {
        float v = clamp01(vel);
        velGain = 0.55f + 0.45f * v;
        chirp = 1f;
        holdCount = 0;
    }

    void chunk(SynthPatch p, float f, float env, float lfo, float bend, float rate) {
        float sr = rate > 1000f ? rate : 48000f;
        this.f = (f > 0f && !Float.isNaN(f) && !Float.isInfinite(f)) ? Math.min(0.4f, f) : 0f;
        a = clamp01(p.m1 + bend * 0.5f);
        b = clamp01(p.m2);
        c = clamp01(p.m3);
        d = clamp01(p.m4);

        // Circuit: phase distortion knee (0.5 = undistorted, 0.03 = sharp saw/pulse edge) + resonant harmonic mult
        float morph = clamp01(a * 0.85f + 0.15f * env);
        knee = 0.5f - 0.47f * morph;
        resMult = 1f + morph * 5f + b * 2f;

        // Logic: pulse width (0.5 -> 0.12) and secondary chip harmonic mix
        pw = 0.5f - 0.38f * b;
        formMix = b * (0.45f + 0.25f * env);

        // Slight stereo spread on the secondary oscillator
        float det = 0.002f + b * 0.005f;
        fR = Math.min(0.4f, this.f * (1f + det));
        fF = Math.min(0.45f, this.f * (b > 0.65f ? 3f : 2f));

        // Glitch: deterministic sample-rate decimation and bit quantization
        decim = c <= 0.002f ? 1 : 1 + (int) (c * c * 15f);
        qLevels = c <= 0.002f ? 0f : 3f + (1f - c) * 61f;

        // Chirp: fast attack pitch sweep (rate-independent decay ~18..65 ms)
        float dur = 0.018f + 0.047f * d;
        chirpDecay = (float) Math.exp(-1.0 / (sr * dur));
        chirpAmt = d * d * 2.8f;
    }

    void next() {
        if (f <= 0f) {
            l = 0f;
            r = 0f;
            return;
        }

        // Chirp multiplier bends frequency down cleanly over attack without Math.pow per sample
        float cm = 1f;
        if (chirp > 0.001f) {
            if (chirpAmt > 0.001f) cm = 1f + chirpAmt * chirp;
            chirp *= chirpDecay;
        } else {
            chirp = 0f;
        }

        float incL = Math.min(0.45f, f * cm);
        float incR = Math.min(0.45f, fR * cm);
        float incF = Math.min(0.45f, fF * cm);

        // Casio CZ-style phase distortion wave
        float pdL = phaseDistort(phL, knee);
        float pdR = phaseDistort(phR, knee);
        float x = SynthCore.sin(pdL);
        float y = SynthCore.sin(pdR);

        // Resonant windowed harmonic sweep when Circuit > 0.35
        if (a > 0.35f) {
            float rw = Math.min(1f, (a - 0.35f) * 1.54f);
            float wL = SynthCore.sin(wrap(phL * resMult)) * (1f - phL);
            float wR = SynthCore.sin(wrap(phR * resMult)) * (1f - phR);
            x += (wL - x) * rw * 0.55f;
            y += (wR - y) * rw * 0.55f;
        }

        // Logic: blend in pulse-width chip wave and stepped formant harmonic
        if (formMix > 0.002f) {
            float pulseL = phL < pw ? 0.65f : -0.65f;
            float pulseR = phR < pw ? 0.65f : -0.65f;
            float fm = SynthCore.sin(wrap(phF));
            x = x * (1f - formMix * 0.45f) + (pulseL * 0.65f + fm * 0.35f) * formMix * 0.7f;
            y = y * (1f - formMix * 0.45f) + (pulseR * 0.65f - fm * 0.35f) * formMix * 0.7f;
        }

        // Glitch: sample-and-hold aliasing + smooth bit quantization
        if (decim > 1 || qLevels > 0f) {
            if (holdCount <= 0) {
                holdCount = decim;
                if (qLevels > 0f) {
                    x = Math.round(x * qLevels) / qLevels;
                    y = Math.round(y * qLevels) / qLevels;
                }
                holdL = x;
                holdR = y;
            }
            holdCount--;
            x = holdL;
            y = holdR;
        }

        // Gentle DC blocker for asymmetric pulse widths
        dcL += (x - dcL) * 0.0015f;
        dcR += (y - dcR) * 0.0015f;
        x -= dcL;
        y -= dcR;

        // Soft clip & velocity trim
        x = clip(x * 0.85f * velGain);
        y = clip(y * 0.85f * velGain);
        l = Float.isNaN(x) || Float.isInfinite(x) ? 0f : x;
        r = Float.isNaN(y) || Float.isInfinite(y) ? 0f : y;

        phL = turn(phL + incL);
        phR = turn(phR + incR);
        phF = turn(phF + incF);
    }

    private static float phaseDistort(float p, float k) {
        if (p < k) return 0.5f * p / k;
        float rem = 1f - k;
        return rem > 1e-4f ? wrap(0.5f + 0.5f * (p - k) / rem) : 0.5f;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private static float clip(float v) {
        if (v > 1f) return 1f;
        if (v < -1f) return -1f;
        return v;
    }

    private static float turn(float p) {
        if (p >= 1f) p -= 1f;
        if (p >= 1f || p < 0f) p = wrap(p);
        return p;
    }

    private static float wrap(float p) {
        p -= (float) Math.floor(p);
        return p >= 1f || p < 0f ? 0f : p;
    }
}
