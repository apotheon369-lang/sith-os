package com.sith.os;

/**
 * Death Star: seven bandlimited (polyBLEP) detuned saws with a hard-sync lead oscillator,
 * stereo spread, and sub-beam punch for huge leads, basses, brass keys and dark walls.
 * Pure Java; zero allocations after constructor.
 */
final class SynthToneDeathStar extends SynthTone {
    static final String NAME = "Death Star";
    static final String SAYS = "Seven saws and hard sync, huge leads and basses";
    static final String[] KNOBS = {"Beam", "Swarm", "Sync", "Width"};
    static final String[] TELLS = {
        "sub-octave beam and warm drive under the saws",
        "one focused saw to seven detuned saws",
        "hard-sync harmonic edge driven by the envelope",
        "mono center to wide stereo wall"
    };
    static final String[] PRESET_NAMES = {
        "Superlaser", "Trench run", "Battle station", "Thermal core",
        "Alderaan", "Reactor hum", "Imperial brass", "Starfield wall"
    };
    /** 0 bass, 1 lead, 2 keys, 3 pad. */
    static final int[] ROLE = {1, 0, 3, 0, 1, 0, 2, 3};
    /** m1..m4, cutoff, bite, sweep, attack, decay, hold, fade, sweepTime, mono, glide, level, lfoSpeed, vibrato, wobble, sub. */
    static final float[][] PRESETS = {
        {0.30f, 0.85f, 0.55f, 0.80f, 5600f, 0.18f, 1.4f, 0.008f, 0.45f, 0.80f, 0.30f, 0.32f, 1f, 0.04f, 0.52f, 5.2f, 0.07f, 0.0f, 0.0f},
        {0.75f, 0.45f, 0.65f, 0.35f, 1450f, 0.25f, 2.8f, 0.003f, 0.32f, 0.65f, 0.16f, 0.18f, 1f, 0.03f, 0.64f, 4.0f, 0.0f, 0.0f, 0.35f},
        {0.40f, 0.95f, 0.20f, 1.00f, 2400f, 0.12f, 1.1f, 0.650f, 1.20f, 0.88f, 1.60f, 1.10f, 0f, 0.0f, 0.46f, 0.25f, 0.0f, 0.45f, 0.15f},
        {0.92f, 0.30f, 0.15f, 0.20f, 820f,  0.20f, 2.2f, 0.003f, 0.50f, 0.72f, 0.18f, 0.22f, 1f, 0.05f, 0.70f, 2.2f, 0.0f, 0.0f, 0.45f},
        {0.20f, 0.50f, 0.90f, 0.60f, 6800f, 0.22f, 2.4f, 0.005f, 0.40f, 0.75f, 0.28f, 0.26f, 1f, 0.06f, 0.50f, 5.8f, 0.12f, 0.0f, 0.0f},
        {0.85f, 0.70f, 0.35f, 0.55f, 960f,  0.30f, 1.6f, 0.020f, 0.70f, 0.85f, 0.35f, 0.50f, 1f, 0.08f, 0.62f, 0.5f, 0.0f, 0.35f, 0.30f},
        {0.35f, 0.72f, 0.18f, 0.75f, 3400f, 0.16f, 2.1f, 0.018f, 0.42f, 0.62f, 0.28f, 0.28f, 0f, 0.0f, 0.48f, 4.8f, 0.04f, 0.0f, 0.0f},
        {0.18f, 1.00f, 0.08f, 1.00f, 3800f, 0.08f, 0.8f, 0.950f, 1.50f, 0.90f, 2.20f, 1.40f, 0f, 0.0f, 0.44f, 0.18f, 0.0f, 0.55f, 0.0f}
    };

    /** JP-inspired non-uniform detune curve for 7 saws: center is index 0. */
    private static final float[] DETUNE = {0f, -1f, 1f, -0.62f, 0.62f, -0.27f, 0.27f};
    /** Natural stereo positions for the 6 outer saws (-1 left .. +1 right); center stays dead center. */
    private static final float[] PAN = {0f, -1f, 1f, -0.68f, 0.68f, -0.36f, 0.36f};
    private static final float GOLDEN = 0.61803399f;
    private static final float MIN_F = 1e-5f, MAX_F = 0.45f;

    private final float[] ph = new float[7];
    private final float[] pf = new float[7];
    private final float[] pl = new float[7];
    private final float[] pr = new float[7];
    private float subPh, masterPh, slavePh;
    private float f0, fs, subF;
    private float sideMix, centerMix, syncMix, beamMix, beamDrive, outScale, velG;

    void start(SynthPatch p, int no, float vel) {
        l = r = 0f;
        subPh = 0f;
        masterPh = 0f;
        slavePh = 0f;
        // Scatter initial phases deterministically so notes don't spike in phase.
        int n = no < 0 ? -no : no;
        ph[0] = (n * 0.137f) % 1f;
        for (int i = 1; i < 7; i++) {
            ph[i] = wrap(ph[0] + i * GOLDEN * 0.5f + (n & 7) * 0.091f);
        }
        hit(p, vel);
    }

    void hit(SynthPatch p, float vel) {
        velG = 0.72f + 0.28f * clamp01(vel);
    }

    void chunk(SynthPatch p, float f, float env, float lfo, float bend, float rate) {
        float beam = clamp01(p.m1);
        float swarm = clamp01(p.m2);
        float sync = clamp01(p.m3 + bend * 0.35f);
        float width = clamp01(p.m4);

        f0 = clampF(f);
        subF = clampF(f0 * 0.5f);

        // Non-linear detune curve up to ~48 cents (+/- 2.8%) with subtle LFO drift.
        float spread = swarm * swarm * 0.028f + swarm * 0.002f;
        float drift = 1f + lfo * 0.0008f * swarm;
        pf[0] = f0;
        for (int i = 1; i < 7; i++) {
            pf[i] = clampF(f0 * (1f + DETUNE[i] * spread) * drift);
        }

        // Smooth supersaw mix: center dominant at low swarm, thick 7-saw wall at high swarm.
        sideMix = swarm * (0.42f + 0.30f * swarm);
        centerMix = 1.0f - 0.22f * swarm;

        // Constant-power-like stereo spread for the 6 outer saws; center stays at 0.
        pl[0] = centerMix;
        pr[0] = centerMix;
        for (int i = 1; i < 7; i++) {
            float pan = PAN[i] * width;
            // pan in [-1, 1] -> L/R weights
            float gl = (1f - pan * 0.65f) * 0.72f;
            float gr = (1f + pan * 0.65f) * 0.72f;
            pl[i] = gl * sideMix;
            pr[i] = gr * sideMix;
        }

        // Hard-sync slave ratio swept by knob + envelope.
        float ratio = 1f + sync * (1.2f + 3.8f * env) + sync * sync * 1.4f;
        fs = clampF(f0 * ratio);
        // Mute sync cleanly when knob is at zero.
        syncMix = sync <= 0.002f ? 0f : Math.min(0.85f, sync * 0.75f + 0.10f * sync * env);

        // Sub-beam punch and gentle saturation drive.
        beamMix = beam * 0.70f;
        beamDrive = 1f + beam * 1.35f;

        // Normalization so peak stays comfortably around [-1, 1] across knob extremes.
        float norm = 1f / (float) Math.sqrt(centerMix * centerMix + 6f * sideMix * sideMix * 0.52f + syncMix * syncMix * 0.65f + beamMix * beamMix * 0.6f + 0.15f);
        outScale = norm * 0.92f * velG;
    }

    void next() {
        // 1. Center sawtooth (polyBLEP)
        float p0 = ph[0];
        float s0 = 2f * p0 - 1f - blep(p0, pf[0]);
        float xl = s0 * pl[0];
        float xr = s0 * pr[0];
        p0 += pf[0];
        ph[0] = p0 >= 1f ? p0 - 1f : p0;

        // 2. Six detuned swarm saws (skip when Swarm is zero)
        if (sideMix > 0.001f) {
            for (int i = 1; i < 7; i++) {
                float pi = ph[i];
                float fi = pf[i];
                float si = 2f * pi - 1f - blep(pi, fi);
                xl += si * pl[i];
                xr += si * pr[i];
                pi += fi;
                ph[i] = pi >= 1f ? pi - 1f : pi;
            }
        }

        // 3. Hard-sync slave saw oscillator locked to masterPh
        if (syncMix > 0.001f) {
            float mp = masterPh + f0;
            float sp = slavePh;
            float sy;
            if (mp >= 1f) {
                mp -= 1f;
                float t = mp / f0;
                if (t < 0f) t = 0f;
                else if (t > 1f) t = 1f;
                // Advance slave up to reset instant, measure jump, apply scaled polyBLEP.
                float sBefore = sp + fs * (1f - t);
                sBefore -= (float) Math.floor(sBefore);
                float spNew = t * fs;
                if (spNew >= 1f) spNew -= (float) Math.floor(spNew);
                float jump = spNew - sBefore;
                sy = 2f * spNew - 1f - blep(spNew, fs) + jump * (2f * blep(t, 1f));
                sp = spNew;
            } else {
                sy = 2f * sp - 1f - blep(sp, fs);
                sp += fs;
                if (sp >= 1f) sp -= 1f;
            }
            masterPh = mp;
            slavePh = sp;
            float sw = sy * syncMix;
            xl += sw * 1.05f;
            xr += sw * 0.92f;
        }

        // 4. Sub-beam octave oscillator (sine + slight odd warmth, dead center for low-end focus)
        if (beamMix > 0.001f) {
            float sub = SynthCore.sin(subPh) * 0.85f + (2f * subPh - 1f - blep(subPh, subF)) * 0.15f;
            subPh += subF;
            if (subPh >= 1f) subPh -= 1f;
            float sb = sub * beamMix;
            xl += sb;
            xr += sb;
        }

        // 5. Scale and gentle beam soft-clip (rational tanh-like saturator, zero allocations)
        xl *= outScale;
        xr *= outScale;
        if (beamDrive > 1.02f) {
            xl = sat(xl * beamDrive) / (0.6f + 0.4f * beamDrive);
            xr = sat(xr * beamDrive) / (0.6f + 0.4f * beamDrive);
        }

        // Final safety clamp against any extreme overshoot
        l = xl > 1.5f ? 1.5f : xl < -1.5f ? -1.5f : xl;
        r = xr > 1.5f ? 1.5f : xr < -1.5f ? -1.5f : xr;
    }

    private static float blep(float p, float dt) {
        if (dt <= 0f) return 0f;
        if (p < dt) {
            float t = p / dt;
            return t + t - t * t - 1f;
        }
        if (p > 1f - dt) {
            float t = (p - 1f) / dt;
            return t * t + t + t + 1f;
        }
        return 0f;
    }

    private static float sat(float x) {
        if (x > 3f) return 1f;
        if (x < -3f) return -1f;
        float q = x * x;
        return x * (27f + q) / (27f + 9f * q);
    }

    private static float clamp01(float x) {
        return x < 0f ? 0f : x > 1f ? 1f : x;
    }

    private static float clampF(float f) {
        return f < MIN_F ? MIN_F : f > MAX_F ? MAX_F : f;
    }

    private static float wrap(float p) {
        p -= (float) Math.floor(p);
        return p >= 1f ? 0f : p;
    }
}
