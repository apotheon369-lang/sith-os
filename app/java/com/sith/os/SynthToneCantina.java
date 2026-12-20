package com.sith.os;

/**
 * Cantina: blown reeds and brass with nonlinear reed/lip pressure shaping,
 * turbulent breath noise, onset chiff, bell formant resonance and flutter-tongue growl.
 * Pure Java, zero allocation after constructor, no large delay buffers.
 */
final class SynthToneCantina extends SynthTone {
    static final String NAME = "Cantina";
    static final String SAYS = "Blown reeds and brass with breath and growl";
    static final String[] KNOBS = {"Breath", "Reed", "Brass", "Growl"};
    static final String[] TELLS = {
            "air noise and chiff burst at the start of a note",
            "hollow clarinet reed to warm sax and flared brass",
            "lip pressure bloom and bright stereo brass edge",
            "throat flutter and raspy modulation"
    };
    static final String[] PRESET_NAMES = {
            "Jizz horn", "Mos Eisley sax", "Sith trombone", "Imperial fanfare",
            "Bith clarinet", "Kloo horn", "Tuba of Hoth", "Senatorial brass"
    };
    /** 0 bass, 1 lead, 2 keys, 3 pad. */
    static final int[] ROLE = {1, 1, 0, 2, 1, 2, 0, 3};
    /**
     * Exact order of SynthPatch.vst():
     * m1..m4; cutoff, bite, sweep; attack, decay, hold, fade; sweepTime; mono, glide; level; lfoSpeed, vibrato, wobble; sub.
     */
    static final float[][] PRESETS = {
            // Jizz horn (lead): snappy woody-brass cantina horn
            {0.35f, 0.58f, 0.48f, 0.18f, 3800f, 0.14f, 1.3f, 0.012f, 0.35f, 0.85f, 0.18f, 0.14f, 1f, 0.03f, 0.62f, 5.4f, 0.10f, 0.05f, 0f},
            // Mos Eisley sax (lead): breathy expressive sax with growl
            {0.55f, 0.48f, 0.42f, 0.52f, 3200f, 0.16f, 1.1f, 0.025f, 0.45f, 0.88f, 0.24f, 0.22f, 1f, 0.05f, 0.60f, 5.1f, 0.14f, 0.08f, 0f},
            // Sith trombone (bass): dark heavy low brass bass
            {0.28f, 0.82f, 0.78f, 0.30f, 1400f, 0.18f, 1.8f, 0.028f, 0.50f, 0.85f, 0.25f, 0.24f, 1f, 0.06f, 0.72f, 4.2f, 0.05f, 0.08f, 0.35f},
            // Imperial fanfare (keys): punchy wide brass stabs
            {0.22f, 0.90f, 0.88f, 0.08f, 5200f, 0.12f, 2.1f, 0.018f, 0.40f, 0.78f, 0.30f, 0.20f, 0f, 0f, 0.52f, 4.8f, 0.04f, 0f, 0f},
            // Bith clarinet (lead): hollow odd-harmonic woodwind
            {0.42f, 0.10f, 0.12f, 0.05f, 2900f, 0.15f, 0.7f, 0.018f, 0.35f, 0.90f, 0.20f, 0.12f, 1f, 0.035f, 0.66f, 5.6f, 0.09f, 0f, 0f},
            // Kloo horn (keys): warm mellow cantina horn
            {0.38f, 0.32f, 0.35f, 0.12f, 2400f, 0.12f, 0.9f, 0.024f, 0.48f, 0.82f, 0.28f, 0.18f, 0f, 0f, 0.58f, 4.9f, 0.07f, 0.04f, 0f},
            // Tuba of Hoth (bass): deep icy blown sub brass
            {0.48f, 0.68f, 0.32f, 0.16f, 920f, 0.14f, 1.4f, 0.038f, 0.60f, 0.85f, 0.28f, 0.26f, 1f, 0.05f, 0.78f, 3.6f, 0.03f, 0.06f, 0.45f},
            // Senatorial brass (pad): slow swelling dark brass section
            {0.26f, 0.78f, 0.72f, 0.06f, 2600f, 0.10f, 1.6f, 0.42f, 1.2f, 0.92f, 1.1f, 0.95f, 0f, 0f, 0.48f, 0.35f, 0.03f, 0.22f, 0.15f}
    };

    private static final float TINY = 1e-20f;

    private int seed;
    private float f, fR, ph0, ph1, phGrowl;
    private float vel, chiffEnv, chiffDecay, chiffGain, breathGain;
    private float reedShape, brassDrive, brassMix, growlAmt, growlInc;
    private float gNoise, kNoise, nz1, nz2;
    private float gBody, kBody, bz1, bz2;
    private float gLip, lzL, lzR, dcL, dcR;
    private float outGain;

    @Override
    void start(SynthPatch p, int no, float vel) {
        seed = 7919 * (no + 1) | 1;
        l = r = lzL = lzR = dcL = dcR = nz1 = nz2 = bz1 = bz2 = 0f;
        ph0 = ph1 = 0f;
        phGrowl = (no * 0.381966f) % 1f;
        if (phGrowl < 0f) phGrowl += 1f;
        hit(p, vel);
    }

    @Override
    void hit(SynthPatch p, float vel) {
        this.vel = Math.max(0f, Math.min(1.5f, vel));
        chiffEnv = 1f;
    }

    @Override
    void chunk(SynthPatch p, float f, float env, float lfo, float bend, float rate) {
        float sr = rate > 1000f ? rate : 48000f;
        float fc = f > 1e-5f ? (f < 0.42f ? f : 0.42f) : 1e-5f;
        this.f = fc;

        float a = clamp01(p.m1 + bend * 0.45f); // Breath
        float b = clamp01(p.m2);                // Reed
        float c = clamp01(p.m3);                // Brass
        float d = clamp01(p.m4);                // Growl
        float e = clamp01(env);

        float det = 0.0005f + c * 0.0042f;
        fR = fc * (1f + det);
        if (fR > 0.42f) fR = 0.42f;

        chiffDecay = (float) Math.exp(-1.0 / ((0.015f + 0.028f * a) * sr));
        chiffGain = (0.16f + 0.78f * a) * (0.4f + 0.6f * vel);
        breathGain = (0.02f + 0.34f * a * a) * (0.45f + 0.55f * e) * vel;

        reedShape = b;
        brassMix = c;
        brassDrive = 1.0f + c * 3.4f * (0.42f + 0.58f * e) + bend * 1.2f;

        growlInc = (22f + 16f * d) / sr;
        growlAmt = d * d * (0.55f + 0.45f * e);

        float nHz = Math.min(sr * 0.38f, 680f + fc * sr * 2.0f + 2100f * a + 800f * b);
        gNoise = (float) Math.tan(Math.PI * Math.min(0.38f, nHz / sr));
        kNoise = 0.34f + 0.44f * (1f - b);

        float bHz = Math.min(sr * 0.36f, 460f + 980f * b + 1300f * c * (0.35f + 0.65f * e) + fc * sr * 0.6f);
        gBody = (float) Math.tan(Math.PI * Math.min(0.36f, bHz / sr));
        kBody = 0.54f - 0.16f * b;

        float lpHz = Math.min(sr * 0.40f, 1050f + 3800f * c * (0.32f + 0.68f * e) + 1900f * b + fc * sr * 2.8f);
        gLip = (float) Math.min(0.95, 1.0 - Math.exp(-2.0 * Math.PI * lpHz / sr));

        outGain = (0.72f / (1f + 0.28f * c)) * (0.35f + 0.65f * Math.min(1f, vel));
    }

    @Override
    void next() {
        // Turbulent breath + onset chiff through SVF bandpass
        float wn = noise();
        float na1 = 1f / (1f + gNoise * (gNoise + kNoise));
        float nv1 = na1 * (nz1 + gNoise * (wn + TINY - nz2));
        float nv2 = nz2 + gNoise * nv1;
        nz1 = 2f * nv1 - nz1;
        nz2 = 2f * nv2 - nz2;
        float air = nv1 * (breathGain + chiffEnv * chiffGain * vel);
        chiffEnv *= chiffDecay;

        // Flutter-tongue / throat growl modulation
        float gWave = SynthCore.sin(phGrowl);
        phGrowl = turn(phGrowl + growlInc);
        float gFm = gWave * growlAmt * 0.011f * f;
        float gAm = 1f - growlAmt * 0.32f * (0.5f + 0.5f * gWave);

        // Nonlinear reed/lip oscillator
        float x = reedOsc(ph0, f);
        float y = brassMix > 0.01f ? reedOsc(ph1, fR) : x;

        ph0 = turn(ph0 + f + gFm);
        ph1 = turn(ph1 + fR - gFm * 0.7f);

        // Blown-pipe pressure shaping (creates brassy harmonic bloom)
        float airDrive = air * (0.45f + 0.45f * growlAmt);
        x = soft((x + airDrive) * brassDrive) * gAm;
        y = brassMix > 0.01f ? soft((y + airDrive * 0.85f) * brassDrive) * gAm : x;

        // Subtle air shimmer around the tone
        x += air * 0.42f;
        y += air * 0.38f;

        // Bore / lip one-pole smoothing
        lzL += (x - lzL) * gLip;
        lzR += (y - lzR) * gLip;
        x = lzL;
        y = lzR;

        // DC blocker for asymmetric reed pulse
        dcL += (x - dcL) * 0.0018f;
        dcR += (y - dcR) * 0.0018f;
        x -= dcL;
        y -= dcR;

        // Bell / body formant resonance
        float mid = (x + y) * 0.5f;
        float ba1 = 1f / (1f + gBody * (gBody + kBody));
        float bv1 = ba1 * (bz1 + gBody * (mid + TINY - bz2));
        float bv2 = bz2 + gBody * bv1;
        bz1 = 2f * bv1 - bz1;
        bz2 = 2f * bv2 - bz2;
        float bodyAdd = bv1 * (0.28f + 0.28f * reedShape + 0.24f * brassMix);

        l = (x + bodyAdd) * outGain;
        r = (y + bodyAdd) * outGain;
    }

    private float reedOsc(float p, float d) {
        float fund = SynthCore.sin(p);
        float pw = 0.5f - 0.12f * reedShape;
        float hollow = SynthCore.wave(SynthPatch.SQUARE, p, d, pw) * 0.65f;
        float saw = SynthCore.wave(SynthPatch.SAW, p, d, 0.5f) * 0.72f;
        float pipe = reedShape < 0.5f
                ? hollow + (saw - hollow) * (reedShape * 2f)
                : saw;
        return fund * 0.45f + pipe * 0.55f;
    }

    private float noise() {
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return seed * 4.6566e-10f;
    }

    private static float soft(float x) {
        if (x > 3f) return 1f;
        if (x < -3f) return -1f;
        float q = x * x;
        return x * (27f + q) / (27f + 9f * q);
    }

    private static float clamp01(float x) {
        return x < 0f ? 0f : (x > 1f ? 1f : x);
    }

    private static float turn(float p) {
        if (p >= 1f) return p - 1f;
        if (p < 0f) return p + 1f;
        return p;
    }
}
