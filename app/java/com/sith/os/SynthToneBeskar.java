package com.sith.os;

/**
 * Beskar: struck metal and tuned resonators using a 10-mode stereo coupled-form modal bank.
 * Pure Java, zero allocation after construction, unconditional stability from MIDI 12 to 120 at 48/96 kHz.
 */
final class SynthToneBeskar extends SynthTone {
    static final String NAME = "Beskar";
    static final String SAYS = "Struck metal, bells and tuned resonators";
    static final String[] KNOBS = {"Strike", "Forge", "Alloy", "Ring"};
    static final String[] TELLS = {
            "soft mallet to hard iron hammer",
            "chime, bar, foundry bell and forged anvil",
            "warm bronze to cold bright steel",
            "short damped knock to massive gong tail"
    };
    static final String[] PRESET_NAMES = {
            "Beskar anvil", "Mandalor chime", "Forge gong", "Darksaber tine",
            "Carbonite bell", "Bounty kalimba", "Foundry bass", "Alloy shimmer"
    };
    /** 0 bass, 1 lead, 2 keys, 3 pad. */
    static final int[] ROLE = {2, 2, 3, 1, 2, 2, 0, 3};
    /**
     * Exact order of SynthPatch.vst():
     * m1..m4, cutoff, bite, sweep, attack, decay, hold, fade, sweepTime, mono, glide, level, lfoSpeed, vibrato, wobble, sub.
     */
    static final float[][] PRESETS = {
            // Beskar anvil (keys)
            {0.95f, 0.98f, 0.82f, 0.45f, 9500f, 0.12f, 0.4f, 0.001f, 0.95f, 0.05f, 0.45f, 0.25f, 0f, 0f, 0.62f, 5f, 0f, 0f, 0f},
            // Mandalor chime (keys)
            {0.42f, 0.04f, 0.78f, 0.72f, 11000f, 0.05f, 0.2f, 0.002f, 1.8f, 0.1f, 1.1f, 0.4f, 0f, 0f, 0.58f, 4.5f, 0.04f, 0f, 0f},
            // Forge gong (pad)
            {0.28f, 1.00f, 0.65f, 0.98f, 6500f, 0.08f, 0.6f, 0.012f, 2.8f, 0.35f, 2.4f, 1.2f, 0f, 0f, 0.56f, 0.25f, 0f, 0.25f, 0f},
            // Darksaber tine (lead)
            {0.72f, 0.35f, 0.70f, 0.38f, 5800f, 0.18f, 1.1f, 0.001f, 0.55f, 0.2f, 0.32f, 0.22f, 1f, 0.03f, 0.64f, 5.4f, 0.06f, 0f, 0f},
            // Carbonite bell (keys)
            {0.62f, 0.68f, 0.88f, 0.82f, 9200f, 0.06f, 0.3f, 0.002f, 2.2f, 0.08f, 1.6f, 0.55f, 0f, 0f, 0.55f, 3.8f, 0f, 0.08f, 0f},
            // Bounty kalimba (keys)
            {0.18f, 0.32f, 0.22f, 0.42f, 4200f, 0.08f, 0.5f, 0.002f, 0.78f, 0.02f, 0.42f, 0.18f, 0f, 0f, 0.72f, 5f, 0f, 0f, 0f},
            // Foundry bass (bass)
            {0.78f, 0.16f, 0.18f, 0.34f, 1600f, 0.16f, 1.6f, 0.002f, 0.52f, 0.35f, 0.22f, 0.16f, 1f, 0.035f, 0.72f, 4f, 0f, 0f, 0.45f},
            // Alloy shimmer (pad)
            {0.14f, 0.58f, 0.96f, 0.92f, 10500f, 0.05f, 0.3f, 0.06f, 2.4f, 0.55f, 2.2f, 1.4f, 0f, 0f, 0.50f, 0.35f, 0.05f, 0.35f, 0f}
    };

    private static final int MODES = 10;
    private static final float TWO_PI = (float) (2.0 * Math.PI);
    private static final float LN1000 = 6.907755f;

    /**
     * Four forged archetypes interpolated by m2 (Forge):
     * 0: harmonic chime, 1: kalimba/tine free-free bar, 2: foundry bell (with minor-third tierce), 3: anvil/gong plate.
     */
    private static final float[][] RATIOS = {
            {1.000f, 2.000f, 3.000f, 4.000f, 5.000f, 6.000f, 7.000f, 8.000f, 9.000f, 10.000f},
            {1.000f, 1.004f, 2.000f, 2.756f, 3.992f, 5.404f, 6.271f, 8.933f, 9.810f, 11.420f},
            {1.000f, 1.998f, 2.400f, 3.000f, 3.994f, 4.182f, 5.430f, 6.798f, 7.910f, 9.020f},
            {1.000f, 1.593f, 2.135f, 2.295f, 2.653f, 2.917f, 3.598f, 4.214f, 5.140f, 6.082f}
    };

    /** Base excitation weights for each mode before Alloy spectral tilt. */
    private static final float[] MODE_W = {
            1.00f, 0.62f, 0.56f, 0.44f, 0.38f, 0.32f, 0.27f, 0.22f, 0.18f, 0.15f
    };

    // Per-voice modal state: 70 floats total (well under the 4096-float budget).
    private final float[] re = new float[MODES];
    private final float[] im = new float[MODES];
    private final float[] cosW = new float[MODES];
    private final float[] sinW = new float[MODES];
    private final float[] dec = new float[MODES];
    private final float[] gain = new float[MODES];
    private final float[] panL = new float[MODES];
    private final float[] panR = new float[MODES];

    private int seed = 7919;
    private int strikeLeft;
    private int strikeTotal = 16;
    private float velGain = 1f;
    private float hitLp;
    private float hitPrev;
    private float hitCut = 0.5f;
    private float a, excNorm = 0.18f;
    private boolean pendingHit;
    /** At 96 kHz each step of the strike lasts two samples at half the force, so it hits as hard as at 48. */
    private boolean twice, second; private float held;
    private float lastRate = 48000f;

    @Override
    void start(SynthPatch p, int no, float vel) {
        seed = (7919 * (no + 1)) | 1;
        l = r = 0f;
        hitLp = hitPrev = 0f;
        for (int i = 0; i < MODES; i++) {
            re[i] = 0f;
            im[i] = 0f;
        }
        hit(p, vel);
    }

    @Override
    void hit(SynthPatch p, float vel) {
        velGain = 0.28f + 0.72f * clamp01(vel);
        pendingHit = true; second = false;
    }

    private float noise() {
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return seed * 4.6566129e-10f;
    }

    private static float clamp01(float x) {
        return x < 0f ? 0f : (x > 1f ? 1f : x);
    }

    private static float softClip(float x) {
        if (x > 3f) return 1f;
        if (x < -3f) return -1f;
        float q = x * x;
        return x * (27f + q) / (27f + 9f * q);
    }

    @Override
    void chunk(SynthPatch p, float f, float env, float lfo, float bend, float rate) {
        if (rate < 1000f) rate = 48000f;
        lastRate = rate;

        float fBase = f;
        if (Float.isNaN(fBase) || Float.isInfinite(fBase)) fBase = 0.01f;
        if (fBase < 0.0001f) fBase = 0.0001f;
        if (fBase > 0.42f) fBase = 0.42f;

        a = clamp01(p.m1 + bend * 0.45f); // Strike
        float b = clamp01(p.m2);          // Forge
        float c = clamp01(p.m3);          // Alloy
        float d = clamp01(p.m4);          // Ring

        if (pendingHit) {
            pendingHit = false;
            float ms = 4.5f - 3.6f * a; // soft mallet ~4.5ms, hard iron ~0.9ms
            strikeTotal = Math.max(4, Math.min(256, Math.round(ms * 48f)));
            strikeLeft = strikeTotal;
        }

        // Excitation burst filter cutoff (higher Strike = brighter, sharper click)
        hitCut = 0.06f + 0.88f * a * a;
        // Scale burst amplitude so soft long mallets and hard short hammers match in perceived punch
        twice = rate > 72000f; excNorm = (twice ? 0.64f : 1.28f) / (1f + 0.22f * strikeTotal);

        // Interpolate modal frequency ratios across the 4 physical archetypes
        float bm = b * 3f;
        int idx0 = (int) bm;
        if (idx0 > 2) idx0 = 2;
        float frac = bm - idx0;
        float[] r0 = RATIOS[idx0];
        float[] r1 = RATIOS[idx0 + 1];

        // Overall decay time: 0.08s (tight knock) to ~8.5s (massive gong)
        // Slight inverse pitch scaling so bass metal rings longer than tiny chimes.
        float pitchScale = 0.7f + 0.6f * (1f - Math.min(1f, fBase * 6f));
        float baseSec = (0.08f * (float) Math.pow(105.0, d)) * pitchScale;

        // Alloy controls spectral brightness & upper-mode sustain & subtle beating spread
        float tiltPow = 2.6f - 2.35f * c; // low Alloy: dark bronze; high Alloy: bright steel
        float beatBase = 0.0004f + 0.0055f * c * c;
        float width = 0.18f + 0.62f * c;

        float normSum = 0f;
        for (int i = 0; i < MODES; i++) {
            float ratio = r0[i] + (r1[i] - r0[i]) * frac;
            // Subtle mode beating & shimmer detuning (fundamental stays dead on pitch)
            float det = 0f;
            if (i > 0) {
                float sign = (i & 1) == 0 ? -1f : 1f;
                det = sign * beatBase * (0.35f + 0.08f * i) + lfo * 0.0005f * c * sign;
            }
            float fm = fBase * ratio * (1f + det);
            if (fm <= 0f || fm >= 0.44f) {
                gain[i] = 0f;
                dec[i] = 0f;
                cosW[i] = 1f;
                sinW[i] = 0f;
                panL[i] = 0f;
                panR[i] = 0f;
                continue;
            }
            // Smooth rolloff approaching Nyquist to prevent aliasing on high notes
            float aa = fm > 0.36f ? (0.44f - fm) / 0.08f : 1f;

            float w = TWO_PI * fm;
            cosW[i] = (float) Math.cos(w);
            sinW[i] = (float) Math.sin(w);

            // Upper modes decay faster when Alloy is low, ring longer when Alloy is high
            float modeT60 = baseSec / (1f + (1.6f - 1.15f * c) * i * 0.42f);
            float modeDec = (float) Math.exp(-LN1000 / Math.max(1f, modeT60 * rate));
            if (modeDec > 0.99999f) modeDec = 0.99999f;
            if (modeDec < 0f) modeDec = 0f;
            dec[i] = modeDec;

            float g = MODE_W[i] * (float) Math.pow(1f + i * 0.55f, -tiltPow) * aa;
            // Extra high-mode bite when Strike is pushed hard
            if (i > 0) g *= 0.65f + 0.70f * a * (i / (float) MODES);
            gain[i] = g;
            normSum += g * g;

            // Stereo fanning: fundamental centered, higher modes widen left/right
            if (i == 0) {
                panL[i] = 0.7071f;
                panR[i] = 0.7071f;
            } else {
                float pPos = ((i & 1) == 0 ? -1f : 1f) * width * (0.25f + 0.75f * i / (MODES - 1f));
                float angle = (pPos * 0.5f + 0.5f) * 1.5707963f;
                panL[i] = (float) Math.cos(angle);
                panR[i] = (float) Math.sin(angle);
            }
        }

        // Normalize total modal drive so all knob combinations sit at a consistent, clean level
        float invNorm = 1f / (float) Math.sqrt(normSum + 0.05f);
        for (int i = 0; i < MODES; i++) {
            gain[i] *= invNorm;
        }
    }

    @Override
    void next() {
        float exc = 0f;
        if (second) {
            exc = held;
            second = false;
        } else if (strikeLeft > 0) {
            float u = (float) strikeLeft / strikeTotal;
            float pulse = u * u * (3f - 2f * u);
            float n = noise();
            hitLp += (n - hitLp) * hitCut;
            float shaped = hitLp * (0.35f + 0.65f * a) + pulse * (0.85f - 0.35f * a);
            if (a > 0.35f) {
                shaped += (n - hitPrev) * (a - 0.35f) * 0.50f;
            }
            hitPrev = n;
            exc = shaped * velGain * excNorm;
            strikeLeft--;
            held = exc;
            second = twice;
        }

        float sumL = 0f;
        float sumR = 0f;
        for (int i = 0; i < MODES; i++) {
            float g = gain[i];
            if (g == 0f) {
                re[i] = 0f;
                im[i] = 0f;
                continue;
            }
            float x = re[i] + exc * g;
            float y = im[i];
            float cw = cosW[i];
            float sw = sinW[i];
            float d = dec[i];
            float nx = (x * cw - y * sw) * d;
            float ny = (x * sw + y * cw) * d;
            if (nx * nx + ny * ny < 1e-24f) {
                nx = 0f;
                ny = 0f;
            }
            re[i] = nx;
            im[i] = ny;
            sumL += ny * panL[i];
            sumR += ny * panR[i];
        }

        if (sumL == 0f && sumR == 0f) {
            l = 0f;
            r = 0f;
        } else {
            l = softClip(sumL);
            r = softClip(sumR);
        }
    }
}
