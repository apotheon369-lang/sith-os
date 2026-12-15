package com.sith.os;

/**
 * Parameters of one synth voice patch, plus 32 factory sounds ordered to match SynthSong.shablam:
 * 0-7 basses & 808s, 8-15 leads & plucks, 16-23 keys, bells & strings, 24-31 pads, choirs & drones.
 */
final class SynthPatch {
    static final int SINE = 0, TRI = 1, SAW = 2, SQUARE = 3;
    static final int LP = 0, BP = 1, HP = 2;

    static final String[] NAMES = {
            // 0-7: Bass & 808 (Trap, Drill, Boom bap, House/Lo-fi, Techno, Phonk, Synthwave, Ambient/Cinematic)
            "Trap 808", "Drill 808", "Warm sub", "Deep round",
            "Acid 303", "Phonk 808", "Neon saw bass", "Obsidian Reese",
            // 8-15: Leads & plucks
            "Dark bell pluck", "Ghost flute", "Dusty lead", "House pluck",
            "Techno acid lead", "Phonk cowbell", "Crimson saw lead", "Crystal bell",
            // 16-23: Keys, chords, bells & strings
            "Felt keys", "Cold music box", "Warm Rhodes", "House organ",
            "Dub chord", "Dark organ", "Juno poly", "Sith strings",
            // 24-31: Pads, choirs & drones
            "Velvet dark pad", "Cold mist pad", "Tape warm pad", "Shimmer strings",
            "Iron drone", "Haunted choir", "Retro sweep pad", "Obsidian choir"
    };

    private static final SynthPatch[] PRESETS = buildPresets();

    // Oscillators
    int osc1Wave = SAW;
    float osc1Level = 1f;
    float osc1Pw = 0.5f;

    int osc2Wave = SAW;
    float osc2Level = 0f;
    float osc2Semi = 0f;
    float osc2Detune = 0f; // cents
    float osc2Pw = 0.5f;

    float subLevel = 0f;
    int subWave = SINE; // SINE or SQUARE
    int subOct = -1;    // -1 or -2
    float noiseLevel = 0f;

    // Phase modulation (osc2 -> osc1)
    float fmAmount = 0f;
    float fmEnv = 0f; // 0 = constant FM, 1 = modulated by Env2

    // Unison (1-5)
    int unison = 1;
    float unisonDetune = 0f; // cents total spread
    float unisonSpread = 0f; // 0-1 stereo spread

    // Zero-delay SVF
    int filterType = LP;
    float cutoff = 2400f;    // Hz
    float resonance = 0.15f; // 0-1
    float filterEnv = 0f;    // octaves from Env2
    float keyTrack = 0.3f;   // 0-1
    float drive = 0f;        // 0-1

    // Amp ADSR (seconds, sustain 0-1)
    float ampA = 0.005f, ampD = 0.25f, ampS = 0.7f, ampR = 0.2f;
    // Mod / filter ADSR (seconds, sustain 0-1)
    float modA = 0.005f, modD = 0.25f, modS = 0.2f, modR = 0.25f;

    // Attack pitch punch (for 808s and percussive attacks)
    float pitchEnv = 0f;      // semitones
    float pitchDecay = 0.02f; // seconds

    // LFO
    int lfoWave = SINE;
    float lfoRate = 4f;     // Hz
    float lfoPitch = 0f;    // semitones
    float lfoCutoff = 0f;   // octaves
    float lfoAmp = 0f;      // 0-1 tremolo depth
    float lfoDelay = 0f;    // seconds

    // Voice behavior & mix trim
    boolean mono = false;
    float glide = 0f;        // seconds
    float velToFilter = 0.5f;
    float sidechain = 0f;    // 0-1 kick ducking depth
    float gain = 0.65f;      // output trim

    SynthPatch() {}

    /** Returns a fresh mutable copy of factory patch i (clamped to 0-31). */
    static SynthPatch get(int i) {
        return preset(i).copy();
    }

    /** Read-only factory preset for zero-allocation engine reads. Never mutate the returned instance. */
    static SynthPatch preset(int i) {
        if (i < 0) i = 0;
        else if (i >= PRESETS.length) i = PRESETS.length - 1;
        return PRESETS[i];
    }

    SynthPatch copy() {
        SynthPatch p = new SynthPatch();
        p.osc1Wave = osc1Wave; p.osc1Level = osc1Level; p.osc1Pw = osc1Pw;
        p.osc2Wave = osc2Wave; p.osc2Level = osc2Level; p.osc2Semi = osc2Semi;
        p.osc2Detune = osc2Detune; p.osc2Pw = osc2Pw;
        p.subLevel = subLevel; p.subWave = subWave; p.subOct = subOct;
        p.noiseLevel = noiseLevel;
        p.fmAmount = fmAmount; p.fmEnv = fmEnv;
        p.unison = unison; p.unisonDetune = unisonDetune; p.unisonSpread = unisonSpread;
        p.filterType = filterType; p.cutoff = cutoff; p.resonance = resonance;
        p.filterEnv = filterEnv; p.keyTrack = keyTrack; p.drive = drive;
        p.ampA = ampA; p.ampD = ampD; p.ampS = ampS; p.ampR = ampR;
        p.modA = modA; p.modD = modD; p.modS = modS; p.modR = modR;
        p.pitchEnv = pitchEnv; p.pitchDecay = pitchDecay;
        p.lfoWave = lfoWave; p.lfoRate = lfoRate; p.lfoPitch = lfoPitch;
        p.lfoCutoff = lfoCutoff; p.lfoAmp = lfoAmp; p.lfoDelay = lfoDelay;
        p.mono = mono; p.glide = glide; p.velToFilter = velToFilter;
        p.sidechain = sidechain; p.gain = gain;
        return p;
    }

    // ---------------------------------------------------------------- builder helpers

    private SynthPatch osc1(int w, float lv, float pw) { osc1Wave = w; osc1Level = lv; osc1Pw = pw; return this; }
    private SynthPatch osc2(int w, float lv, float semi, float det, float pw) {
        osc2Wave = w; osc2Level = lv; osc2Semi = semi; osc2Detune = det; osc2Pw = pw; return this;
    }
    private SynthPatch sub(float lv, int w, int oct) { subLevel = lv; subWave = w; subOct = oct; return this; }
    private SynthPatch noise(float lv) { noiseLevel = lv; return this; }
    private SynthPatch fm(float amt, float env) { fmAmount = amt; fmEnv = env; return this; }
    private SynthPatch uni(int n, float det, float spr) { unison = n; unisonDetune = det; unisonSpread = spr; return this; }
    private SynthPatch flt(int type, float cut, float res, float env, float kt, float drv) {
        filterType = type; cutoff = cut; resonance = res; filterEnv = env; keyTrack = kt; drive = drv; return this;
    }
    private SynthPatch amp(float a, float d, float s, float r) { ampA = a; ampD = d; ampS = s; ampR = r; return this; }
    private SynthPatch mod(float a, float d, float s, float r) { modA = a; modD = d; modS = s; modR = r; return this; }
    private SynthPatch punch(float semi, float dec) { pitchEnv = semi; pitchDecay = dec; return this; }
    private SynthPatch lfo(int w, float rate, float pit, float cut, float am, float del) {
        lfoWave = w; lfoRate = rate; lfoPitch = pit; lfoCutoff = cut; lfoAmp = am; lfoDelay = del; return this;
    }
    private SynthPatch voice(boolean m, float g, float vf, float sc, float gn) {
        mono = m; glide = g; velToFilter = vf; sidechain = sc; gain = gn; return this;
    }

    // ---------------------------------------------------------------- 32 factory presets

    private static SynthPatch[] buildPresets() {
        SynthPatch[] a = new SynthPatch[32];

        // 0: Trap 808 — punchy Spinz-style saturated 808, mono + glide
        a[0] = new SynthPatch()
                .osc1(SINE, 1f, 0.5f)
                .osc2(TRI, 0.22f, 12f, 0f, 0.5f)
                .sub(0.35f, SINE, -1)
                .flt(LP, 850f, 0.1f, 1.4f, 0.25f, 0.42f)
                .amp(0.002f, 0.9f, 0.35f, 0.18f)
                .mod(0.002f, 0.08f, 0f, 0.1f)
                .punch(14f, 0.022f)
                .voice(true, 0.045f, 0.35f, 0.4f, 0.85f);

        // 1: Drill 808 — expressive gliding 808 with warm growl
        a[1] = new SynthPatch()
                .osc1(SINE, 1f, 0.5f)
                .osc2(SAW, 0.18f, 0f, 4f, 0.5f)
                .sub(0.4f, SINE, -1)
                .fm(0.2f, 0.6f)
                .flt(LP, 980f, 0.15f, 1.8f, 0.25f, 0.52f)
                .amp(0.002f, 1.0f, 0.45f, 0.2f)
                .mod(0.002f, 0.12f, 0.1f, 0.12f)
                .punch(11f, 0.018f)
                .voice(true, 0.095f, 0.35f, 0.38f, 0.84f);

        // 2: Warm sub — woody round analog bass for boom bap
        a[2] = new SynthPatch()
                .osc1(TRI, 0.9f, 0.5f)
                .osc2(SINE, 0.45f, 12f, 2f, 0.5f)
                .sub(0.45f, SINE, -1)
                .flt(LP, 520f, 0.12f, 1.6f, 0.35f, 0.2f)
                .amp(0.004f, 0.45f, 0.55f, 0.14f)
                .mod(0.003f, 0.16f, 0.08f, 0.12f)
                .punch(3f, 0.014f)
                .voice(true, 0.022f, 0.45f, 0.25f, 0.82f);

        // 3: Deep round — warm FM-kissed sub/pluck bass for house & lo-fi
        a[3] = new SynthPatch()
                .osc1(SINE, 0.95f, 0.5f)
                .osc2(SINE, 0.3f, 12f, 0f, 0.5f)
                .sub(0.4f, SINE, -1)
                .fm(0.55f, 0.85f)
                .flt(LP, 580f, 0.2f, 2.3f, 0.35f, 0.24f)
                .amp(0.003f, 0.38f, 0.42f, 0.14f)
                .mod(0.002f, 0.13f, 0.05f, 0.1f)
                .punch(4f, 0.012f)
                .voice(true, 0.02f, 0.5f, 0.42f, 0.84f);

        // 4: Acid 303 — squelchy resonant saw/square bass for techno
        a[4] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SQUARE, 0.35f, 0f, 3f, 0.45f)
                .sub(0.3f, SINE, -1)
                .flt(LP, 340f, 0.72f, 4.1f, 0.45f, 0.46f)
                .amp(0.002f, 0.22f, 0.35f, 0.09f)
                .mod(0.002f, 0.17f, 0.04f, 0.08f)
                .voice(true, 0.042f, 0.65f, 0.48f, 0.74f);

        // 5: Phonk 808 — blown-out driven phonk 808
        a[5] = new SynthPatch()
                .osc1(SINE, 1f, 0.5f)
                .osc2(SQUARE, 0.28f, 0f, 5f, 0.5f)
                .sub(0.45f, SINE, -1)
                .flt(LP, 1650f, 0.2f, 1.5f, 0.2f, 0.82f)
                .amp(0.002f, 0.85f, 0.4f, 0.16f)
                .mod(0.002f, 0.1f, 0.08f, 0.1f)
                .punch(16f, 0.02f)
                .voice(true, 0.05f, 0.3f, 0.35f, 0.78f);

        // 6: Neon saw bass — punchy synthwave octave saw bass
        a[6] = new SynthPatch()
                .osc1(SAW, 0.9f, 0.5f)
                .osc2(SAW, 0.55f, 0f, 9f, 0.5f)
                .sub(0.45f, SQUARE, -1)
                .uni(2, 11f, 0.22f)
                .flt(LP, 380f, 0.26f, 3.2f, 0.45f, 0.28f)
                .amp(0.002f, 0.28f, 0.38f, 0.1f)
                .mod(0.002f, 0.15f, 0.06f, 0.09f)
                .voice(true, 0.015f, 0.55f, 0.35f, 0.72f);

        // 7: Obsidian Reese — massive dark detuned Reese drone for ambient & cinematic
        a[7] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SAW, 0.7f, 0.05f, 14f, 0.5f)
                .sub(0.6f, SINE, -1)
                .uni(3, 24f, 0.48f)
                .flt(LP, 310f, 0.28f, 1.9f, 0.3f, 0.36f)
                .amp(0.08f, 0.6f, 0.85f, 0.55f)
                .mod(0.22f, 0.9f, 0.4f, 0.5f)
                .lfo(SINE, 0.35f, 0.04f, 0.55f, 0f, 0.1f)
                .voice(true, 0.12f, 0.35f, 0.3f, 0.74f);

        // 8: Dark bell pluck — glassy FM trap pluck
        a[8] = new SynthPatch()
                .osc1(SINE, 0.95f, 0.5f)
                .osc2(SINE, 0.25f, 19.02f, 3f, 0.5f) // 3rd harmonic bell ratio
                .fm(1.35f, 0.9f)
                .uni(2, 7f, 0.38f)
                .flt(LP, 3800f, 0.18f, 1.4f, 0.4f, 0.12f)
                .amp(0.002f, 0.48f, 0.04f, 0.36f)
                .mod(0.002f, 0.22f, 0.02f, 0.2f)
                .voice(false, 0f, 0.65f, 0f, 0.66f);

        // 9: Ghost flute — haunting airy drill lead
        a[9] = new SynthPatch()
                .osc1(TRI, 0.95f, 0.5f)
                .osc2(SINE, 0.35f, 12f, 4f, 0.5f)
                .noise(0.07f)
                .flt(LP, 2100f, 0.22f, 1.0f, 0.55f, 0.08f)
                .amp(0.045f, 0.35f, 0.72f, 0.32f)
                .mod(0.05f, 0.4f, 0.45f, 0.3f)
                .lfo(SINE, 5.1f, 0.2f, 0.15f, 0.08f, 0.22f)
                .voice(true, 0.055f, 0.45f, 0f, 0.66f);

        // 10: Dusty lead — warm vintage synth lead for boom bap & lo-fi
        a[10] = new SynthPatch()
                .osc1(TRI, 0.85f, 0.5f)
                .osc2(SQUARE, 0.28f, 0f, 7f, 0.35f)
                .flt(LP, 1650f, 0.2f, 1.3f, 0.45f, 0.16f)
                .amp(0.012f, 0.35f, 0.62f, 0.24f)
                .mod(0.01f, 0.28f, 0.2f, 0.2f)
                .lfo(SINE, 0.9f, 0.11f, 0.18f, 0f, 0.05f)
                .voice(false, 0.03f, 0.5f, 0f, 0.64f);

        // 11: House pluck — bright percussive house melody pluck
        a[11] = new SynthPatch()
                .osc1(SAW, 0.8f, 0.5f)
                .osc2(SQUARE, 0.45f, 12f, 8f, 0.38f)
                .uni(2, 12f, 0.45f)
                .flt(LP, 480f, 0.28f, 3.8f, 0.5f, 0.15f)
                .amp(0.002f, 0.26f, 0.05f, 0.16f)
                .mod(0.002f, 0.13f, 0.02f, 0.1f)
                .voice(false, 0f, 0.7f, 0f, 0.62f);

        // 12: Techno acid lead — cutting hypnotic resonant lead
        a[12] = new SynthPatch()
                .osc1(SAW, 0.9f, 0.5f)
                .osc2(SQUARE, 0.45f, 12f, 5f, 0.42f)
                .fm(0.32f, 0.7f)
                .flt(LP, 620f, 0.62f, 3.5f, 0.5f, 0.34f)
                .amp(0.002f, 0.22f, 0.25f, 0.12f)
                .mod(0.002f, 0.14f, 0.05f, 0.1f)
                .voice(true, 0.028f, 0.65f, 0f, 0.6f);

        // 13: Phonk cowbell — metallic Memphis FM cowbell lead
        a[13] = new SynthPatch()
                .osc1(SQUARE, 0.85f, 0.5f)
                .osc2(SQUARE, 0.65f, 6.85f, 0f, 0.5f) // classic 808 cowbell tritone-fifth ratio
                .fm(0.75f, 0.65f)
                .flt(LP, 2300f, 0.52f, 1.3f, 0.35f, 0.52f)
                .amp(0.002f, 0.32f, 0.04f, 0.12f)
                .mod(0.002f, 0.15f, 0.05f, 0.1f)
                .voice(false, 0f, 0.45f, 0f, 0.58f);

        // 14: Crimson saw lead — lush heroic supersaw/brass lead for synthwave & cinematic
        a[14] = new SynthPatch()
                .osc1(SAW, 0.9f, 0.5f)
                .osc2(SQUARE, 0.45f, 0f, 10f, 0.34f)
                .uni(3, 18f, 0.62f)
                .flt(LP, 950f, 0.25f, 2.7f, 0.5f, 0.2f)
                .amp(0.028f, 0.45f, 0.75f, 0.34f)
                .mod(0.045f, 0.45f, 0.45f, 0.3f)
                .lfo(SINE, 5.2f, 0.14f, 0.12f, 0f, 0.28f)
                .voice(false, 0.03f, 0.55f, 0f, 0.58f);

        // 15: Crystal bell — shimmering long-tail ambient glass bell
        a[15] = new SynthPatch()
                .osc1(SINE, 0.95f, 0.5f)
                .osc2(SINE, 0.22f, 27.95f, 4f, 0.5f) // crystalline overtone
                .fm(1.75f, 0.85f)
                .uni(2, 7f, 0.65f)
                .flt(LP, 6800f, 0.15f, 1.1f, 0.4f, 0.05f)
                .amp(0.004f, 1.75f, 0.02f, 1.15f)
                .mod(0.003f, 0.75f, 0.02f, 0.6f)
                .voice(false, 0f, 0.65f, 0f, 0.6f);

        // 16: Felt keys — moody dark upright/felt piano for trap
        a[16] = new SynthPatch()
                .osc1(TRI, 0.9f, 0.5f)
                .osc2(SINE, 0.38f, 12f, 3f, 0.5f)
                .fm(0.35f, 0.9f)
                .flt(LP, 1450f, 0.12f, 2.1f, 0.45f, 0.12f)
                .amp(0.004f, 1.1f, 0.12f, 0.36f)
                .mod(0.003f, 0.38f, 0.04f, 0.25f)
                .voice(false, 0f, 0.7f, 0f, 0.56f);

        // 17: Cold music box — eerie icy bell-keys for drill
        a[17] = new SynthPatch()
                .osc1(SINE, 0.95f, 0.5f)
                .osc2(TRI, 0.3f, 24f, 5f, 0.5f)
                .fm(1.05f, 0.85f)
                .uni(2, 8f, 0.52f)
                .flt(LP, 5400f, 0.18f, 1.5f, 0.45f, 0.08f)
                .amp(0.002f, 0.9f, 0.02f, 0.45f)
                .mod(0.002f, 0.24f, 0.02f, 0.25f)
                .voice(false, 0f, 0.65f, 0f, 0.54f);

        // 18: Warm Rhodes — lush tine electric piano for boom bap & lo-fi
        a[18] = new SynthPatch()
                .osc1(SINE, 0.95f, 0.5f)
                .osc2(SINE, 0.22f, 12f, 2f, 0.5f)
                .fm(0.75f, 0.92f)
                .flt(LP, 2400f, 0.14f, 1.6f, 0.4f, 0.14f)
                .amp(0.004f, 1.35f, 0.2f, 0.38f)
                .mod(0.002f, 0.12f, 0.03f, 0.18f)
                .lfo(SINE, 3.8f, 0.04f, 0.1f, 0.18f, 0f)
                .voice(false, 0f, 0.7f, 0f, 0.58f);

        // 19: House organ — percussive M1-style house chord stab
        a[19] = new SynthPatch()
                .osc1(SQUARE, 0.8f, 0.34f)
                .osc2(SAW, 0.55f, 12f, 6f, 0.5f)
                .uni(2, 9f, 0.5f)
                .flt(LP, 850f, 0.25f, 3.1f, 0.45f, 0.18f)
                .amp(0.002f, 0.24f, 0.14f, 0.12f)
                .mod(0.002f, 0.15f, 0.1f, 0.1f)
                .voice(false, 0f, 0.6f, 0f, 0.54f);

        // 20: Dub chord — dark resonant Berlin dub-techno chord stab
        a[20] = new SynthPatch()
                .osc1(SAW, 0.8f, 0.5f)
                .osc2(SQUARE, 0.6f, 7f, 6f, 0.4f) // fifth harmonic stack
                .uni(2, 14f, 0.6f)
                .flt(LP, 420f, 0.64f, 3.1f, 0.45f, 0.28f)
                .amp(0.003f, 0.32f, 0.08f, 0.22f)
                .mod(0.002f, 0.18f, 0.04f, 0.15f)
                .voice(false, 0f, 0.65f, 0f, 0.54f);

        // 21: Dark organ — gritty gothic organ for phonk
        a[21] = new SynthPatch()
                .osc1(SQUARE, 0.85f, 0.42f)
                .osc2(SAW, 0.5f, 12f, 5f, 0.5f)
                .sub(0.35f, SINE, -1)
                .flt(LP, 1850f, 0.22f, 0.9f, 0.4f, 0.36f)
                .amp(0.006f, 0.3f, 0.72f, 0.22f)
                .mod(0.006f, 0.25f, 0.35f, 0.2f)
                .lfo(SINE, 5.4f, 0.05f, 0.18f, 0.12f, 0f)
                .voice(false, 0f, 0.4f, 0f, 0.52f);

        // 22: Juno poly — wide warm 80s polysynth keys for synthwave
        a[22] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SQUARE, 0.5f, 0f, 8f, 0.3f)
                .uni(3, 14f, 0.72f)
                .flt(LP, 1050f, 0.22f, 2.3f, 0.5f, 0.14f)
                .amp(0.006f, 0.45f, 0.42f, 0.34f)
                .mod(0.005f, 0.32f, 0.28f, 0.28f)
                .voice(false, 0f, 0.55f, 0f, 0.5f);

        // 23: Sith strings — expressive dark string ensemble for ambient & cinematic ostinatos
        a[23] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SAW, 0.65f, 0f, 12f, 0.5f)
                .uni(3, 18f, 0.72f)
                .flt(LP, 1550f, 0.2f, 1.9f, 0.5f, 0.14f)
                .amp(0.05f, 0.55f, 0.7f, 0.5f)
                .mod(0.065f, 0.5f, 0.5f, 0.45f)
                .lfo(SINE, 4.7f, 0.1f, 0.12f, 0f, 0.2f)
                .voice(false, 0f, 0.5f, 0f, 0.5f);

        // 24: Velvet dark pad — moody warm low-passed pad for trap
        a[24] = new SynthPatch()
                .osc1(SAW, 0.8f, 0.5f)
                .osc2(TRI, 0.6f, 12f, 8f, 0.5f)
                .uni(3, 16f, 0.8f)
                .flt(LP, 780f, 0.22f, 1.4f, 0.4f, 0.12f)
                .amp(0.35f, 0.6f, 0.82f, 0.9f)
                .mod(0.6f, 0.9f, 0.5f, 0.8f)
                .lfo(SINE, 0.3f, 0.05f, 0.38f, 0f, 0.1f)
                .voice(false, 0f, 0.35f, 0.42f, 0.56f);

        // 25: Cold mist pad — ghostly hollow pad for drill
        a[25] = new SynthPatch()
                .osc1(SQUARE, 0.75f, 0.26f)
                .osc2(SINE, 0.55f, 12f, 7f, 0.5f)
                .noise(0.04f)
                .uni(3, 15f, 0.85f)
                .flt(LP, 980f, 0.34f, 1.1f, 0.4f, 0.1f)
                .amp(0.45f, 0.7f, 0.78f, 1.05f)
                .mod(0.7f, 1.0f, 0.45f, 0.9f)
                .lfo(SINE, 0.25f, 0.06f, 0.65f, 0f, 0.15f)
                .voice(false, 0f, 0.3f, 0.38f, 0.54f);

        // 26: Tape warm pad — dusty mellow vintage pad for boom bap & lo-fi
        a[26] = new SynthPatch()
                .osc1(TRI, 0.85f, 0.5f)
                .osc2(SAW, 0.45f, 0f, 9f, 0.5f)
                .uni(2, 14f, 0.7f)
                .flt(LP, 980f, 0.18f, 1.0f, 0.4f, 0.16f)
                .amp(0.3f, 0.6f, 0.8f, 0.8f)
                .mod(0.45f, 0.8f, 0.45f, 0.7f)
                .lfo(SINE, 0.68f, 0.15f, 0.25f, 0.06f, 0f)
                .voice(false, 0f, 0.35f, 0.35f, 0.58f);

        // 27: Shimmer strings — airy wide string pad for house
        a[27] = new SynthPatch()
                .osc1(SAW, 0.8f, 0.5f)
                .osc2(SAW, 0.55f, 12f, 11f, 0.5f)
                .uni(3, 20f, 0.9f)
                .flt(LP, 2200f, 0.18f, 1.3f, 0.45f, 0.08f)
                .amp(0.32f, 0.6f, 0.82f, 0.85f)
                .mod(0.55f, 0.9f, 0.55f, 0.8f)
                .lfo(SINE, 0.4f, 0.06f, 0.3f, 0f, 0.15f)
                .voice(false, 0f, 0.35f, 0.55f, 0.52f);

        // 28: Iron drone — dark metallic industrial drone pad for techno
        a[28] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SQUARE, 0.55f, 7f, 9f, 0.45f)
                .fm(0.32f, 0.3f)
                .uni(3, 24f, 0.85f)
                .flt(LP, 620f, 0.48f, 1.4f, 0.35f, 0.44f)
                .amp(0.4f, 0.7f, 0.85f, 0.95f)
                .mod(0.8f, 1.2f, 0.5f, 0.85f)
                .lfo(TRI, 0.19f, 0.08f, 1.05f, 0f, 0f)
                .voice(false, 0f, 0.3f, 0.55f, 0.52f);

        // 29: Haunted choir — eerie dark vocal-formant choir pad for phonk
        a[29] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SQUARE, 0.5f, 0f, 10f, 0.36f)
                .uni(3, 18f, 0.85f)
                .flt(LP, 920f, 0.56f, 1.1f, 0.35f, 0.22f)
                .amp(0.42f, 0.7f, 0.85f, 1.05f)
                .mod(0.65f, 1.0f, 0.55f, 0.9f)
                .lfo(SINE, 4.6f, 0.13f, 0.28f, 0f, 0.25f)
                .voice(false, 0f, 0.35f, 0.4f, 0.54f);

        // 30: Retro sweep pad — lush wide 80s analog sweep pad for synthwave
        a[30] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(SAW, 0.65f, 0.04f, 14f, 0.5f)
                .uni(4, 22f, 0.95f)
                .flt(LP, 640f, 0.3f, 2.5f, 0.45f, 0.14f)
                .amp(0.28f, 0.7f, 0.85f, 0.95f)
                .mod(0.75f, 1.5f, 0.45f, 0.9f)
                .lfo(SINE, 0.35f, 0.08f, 0.42f, 0f, 0.1f)
                .voice(false, 0f, 0.4f, 0.45f, 0.5f);

        // 31: Obsidian choir — vast dark cathedral choir drone for ambient & cinematic
        a[31] = new SynthPatch()
                .osc1(SAW, 0.85f, 0.5f)
                .osc2(TRI, 0.55f, 7f, 11f, 0.5f)
                .sub(0.35f, SINE, -1)
                .uni(4, 21f, 0.95f)
                .flt(LP, 1080f, 0.44f, 1.6f, 0.35f, 0.18f)
                .amp(0.6f, 0.9f, 0.88f, 1.4f)
                .mod(1.05f, 1.4f, 0.6f, 1.2f)
                .lfo(SINE, 0.22f, 0.08f, 0.6f, 0f, 0.2f)
                .voice(false, 0f, 0.35f, 0.35f, 0.52f);

        return a;
    }
}
