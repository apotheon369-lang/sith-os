package com.sith.os;

/**
 * Parameters of one synth voice patch, plus 96 factory sounds, in this order:
 * 0-7 basses & 808s, 8-15 leads & plucks, 16-23 keys, bells & strings, 24-31 pads, choirs & drones, 32-55 wild ones, 56-95 modelled on instruments from around the world.
 */
final class SynthPatch {
    static final int SINE = 0, TRI = 1, SAW = 2, SQUARE = 3;
    static final int LP = 0, BP = 1, HP = 2;

    static final String[] NAMES = join(new String[]{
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
            "Iron drone", "Haunted choir", "Retro sweep pad", "Obsidian choir",
            // 32-55: Wild
            "Hydra scream", "Event horizon", "Lightsaber", "Plasma whip", "Alien throat", "Glass dragon", "Black hole bass", "Laser harp",
            "Mech growl", "Quantum pluck", "Hyperdrive", "Solar wind", "Ring of souls", "Vampire organ", "Nebula choir", "Data storm",
            "Obelisk", "Siren temple", "Cyber koto", "Swarm", "Time crystal", "War horn", "Toxic reese", "Ghost in the wires",
            // 56-95: World
            "Sitar", "Oud", "Koto", "Shakuhachi", "Erhu", "Kalimba", "Kora", "Balafon",
            "Santur", "Ney", "Duduk", "Didgeridoo", "Bagpipes", "Celtic harp", "Tanpura", "Singing bowl",
            "Bronze gong", "Handpan", "Marimba", "Steel pan", "Charango", "Pan flute", "Throat singer", "Bansuri",
            "Guzheng", "Hurdy-gurdy", "Accordion", "Bouzouki", "Flamenco guitar", "Temple bell", "Harmonium", "Shehnai",
            "Mbira", "Log bass", "Rebab", "Tin whistle", "Nyckelharpa", "Qanun", "Berimbau", "Monk choir",
            // 96-127: Crypt, raw sounds with no effects of their own
            "Crypt sub", "Velvet fang", "Gravedigger", "Bloodmoon 808", "Coffin bass", "Shadow pulse", "Nosferatu lead", "Bat wing pluck",
            "Raven glass", "Phantom whistle", "Crimson sine", "Silver bullet", "Wolf howl", "Dusk saw", "Hex brass", "Lilith lead",
            "Cathedral organ", "Undead organ", "Candlelight keys", "Midnight clav", "Velvet Rhodes", "Gothic harpsichord", "Count's music box", "Ghost piano",
            "Obsidian bell", "Mausoleum choir", "Eclipse pad", "Fog over Prague", "Black velvet strings", "Abbey drone", "Velour pad", "Moonlit glass pad",
            // 128-167: five instruments with an engine of their own, eight sounds each
            "Kyber heart", "Crystal lead", "Bleeding crystal", "Saber choir", "Padawan pluck", "Dark crystal bass", "Temple drift", "Red blade",
            "Holocron keys", "Frozen bell", "Jedi archive", "Glass palace", "Forbidden chime", "Cold data", "Hologram pad", "Black glass bass",
            "Sarlacc growl", "Rancor wobble", "Pit throat", "Hutt bass", "Krayt dragon", "Wookiee lead", "Beast sub", "Talking teeth",
            "Dune guitar", "Bantha bass", "Tusken harp", "Moisture koto", "Sand cello", "Twin suns", "Nylon exile", "Wind strings",
            "Nightsister choir", "Dathomir pad", "Ghost flutes", "Witch organ", "Green mist", "Coven lead", "Ichor bells", "Whisper keys"
    }, SynthToneBeskar.PRESET_NAMES, SynthToneDroid.PRESET_NAMES, SynthToneCantina.PRESET_NAMES, SynthToneThrone.PRESET_NAMES, SynthToneDeathStar.PRESET_NAMES); // 168-207: five more, eight each
    static String[] join(String[]... a) { int n = 0; for (String[] x : a) n += x.length; String[] o = new String[n]; n = 0; for (String[] x : a) { System.arraycopy(x, 0, o, n, x.length); n += x.length; } return o; }
    private static int[] join(int[]... a) { int n = 0; for (int[] x : a) n += x.length; int[] o = new int[n]; n = 0; for (int[] x : a) { System.arraycopy(x, 0, o, n, x.length); n += x.length; } return o; }
    /** Which kind of part each Crypt sound is: 0 bass, 1 lead, 2 keys, 3 pad. */
    static final int FIRST_VST = 128;
    static final int[] VST_ROLE = join(new int[]{1, 1, 1, 3, 2, 0, 3, 1, 2, 2, 2, 2, 2, 1, 3, 0, 0, 0, 0, 0, 0, 1, 0, 1, 2, 0, 2, 2, 3, 3, 2, 3, 3, 3, 1, 2, 3, 1, 2, 2}, SynthToneBeskar.ROLE, SynthToneDroid.ROLE, SynthToneCantina.ROLE, SynthToneThrone.ROLE, SynthToneDeathStar.ROLE);
    static final int[] CRYPT_ROLE = {0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3, 3};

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

    float fold = 0f;  // 0-1, bends the wave back on itself
    float ring = 0f;  // 0-1, osc1 times osc2
    /** Which body the 3D view gives it. */
    int face = 0;
    /** Which instrument makes the tone, a number in SynthVst.NAMES; 0 is the classic one. Its own four knobs are m1 to m4. */
    int engine = 0; float m1, m2, m3, m4;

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

    /** Returns a fresh mutable copy of factory patch i (clamped). */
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
        p.fold = fold; p.ring = ring; p.face = face; p.engine = engine; p.m1 = m1; p.m2 = m2; p.m3 = m3; p.m4 = m4;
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

    org.json.JSONObject toJson() throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject();
        for (int i = 0; i < KEYS.length; i++) o.put(KEYS[i], Math.round(get(i, this) * 100000) / 100000.0); return o;
    }
    static SynthPatch from(org.json.JSONObject o) {
        if (o == null) return null; SynthPatch p = new SynthPatch();
        for (int i = 0; i < KEYS.length; i++) { double v = o.optDouble(KEYS[i], get(i, p)); if (!Double.isNaN(v) && !Double.isInfinite(v)) set(i, p, (float) Math.max(LOW[i], Math.min(HIGH[i], v))); } return p;
    }
    private static final String[] KEYS = {"osc1Wave", "osc1Level", "osc1Pw", "osc2Wave", "osc2Level", "osc2Semi", "osc2Detune", "osc2Pw", "subLevel", "subWave", "subOct", "noiseLevel", "fmAmount", "fmEnv", "fold", "ring", "face", "unison", "unisonDetune", "unisonSpread", "filterType", "cutoff", "resonance", "filterEnv", "keyTrack", "drive", "ampA", "ampD", "ampS", "ampR", "modA", "modD", "modS", "modR", "pitchEnv", "pitchDecay", "lfoWave", "lfoRate", "lfoPitch", "lfoCutoff", "lfoAmp", "lfoDelay", "mono", "glide", "velToFilter", "sidechain", "gain", "engine", "m1", "m2", "m3", "m4"};
    private static final float[] LOW = {0, 0, .05f, 0, 0, -36, -100, .05f, 0, 0, -2, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 20, 0, -8, 0, 0, .001f, .003f, 0, .003f, .001f, .003f, 0, .003f, -48, .001f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final float[] HIGH = {3, 1.5f, .95f, 3, 1.5f, 36, 100, .95f, 1.5f, 3, -1, 1, 12, 1, 1, 1, 4, 5, 100, 1, 2, 17000, 1, 8, 1, 1, 10, 10, 1, 10, 10, 10, 1, 10, 48, 2, 3, 40, 24, 6, 1, 5, 1, 3, 1, 1, 1.5f, 10, 1, 1, 1, 1};
    private static float get(int i, SynthPatch p) {
        switch (i) {
            case 0: return p.osc1Wave; case 1: return p.osc1Level; case 2: return p.osc1Pw; case 3: return p.osc2Wave; case 4: return p.osc2Level; case 5: return p.osc2Semi; case 6: return p.osc2Detune; case 7: return p.osc2Pw;
            case 8: return p.subLevel; case 9: return p.subWave; case 10: return p.subOct; case 11: return p.noiseLevel; case 12: return p.fmAmount; case 13: return p.fmEnv; case 14: return p.fold; case 15: return p.ring; case 16: return p.face;
            case 17: return p.unison; case 18: return p.unisonDetune; case 19: return p.unisonSpread; case 20: return p.filterType; case 21: return p.cutoff; case 22: return p.resonance; case 23: return p.filterEnv; case 24: return p.keyTrack; case 25: return p.drive;
            case 26: return p.ampA; case 27: return p.ampD; case 28: return p.ampS; case 29: return p.ampR; case 30: return p.modA; case 31: return p.modD; case 32: return p.modS; case 33: return p.modR; case 34: return p.pitchEnv; case 35: return p.pitchDecay;
            case 36: return p.lfoWave; case 37: return p.lfoRate; case 38: return p.lfoPitch; case 39: return p.lfoCutoff; case 40: return p.lfoAmp; case 41: return p.lfoDelay; case 42: return p.mono ? 1 : 0; case 43: return p.glide; case 44: return p.velToFilter; case 45: return p.sidechain; case 47: return p.engine; case 48: return p.m1; case 49: return p.m2; case 50: return p.m3; case 51: return p.m4; default: return p.gain;
        }
    }
    private static void set(int i, SynthPatch p, float v) {
        int n = Math.round(v);
        switch (i) {
            case 0: p.osc1Wave = n; break; case 1: p.osc1Level = v; break; case 2: p.osc1Pw = v; break; case 3: p.osc2Wave = n; break; case 4: p.osc2Level = v; break; case 5: p.osc2Semi = v; break; case 6: p.osc2Detune = v; break; case 7: p.osc2Pw = v; break;
            case 8: p.subLevel = v; break; case 9: p.subWave = n; break; case 10: p.subOct = n; break; case 11: p.noiseLevel = v; break; case 12: p.fmAmount = v; break; case 13: p.fmEnv = v; break; case 14: p.fold = v; break; case 15: p.ring = v; break; case 16: p.face = n; break;
            case 17: p.unison = n; break; case 18: p.unisonDetune = v; break; case 19: p.unisonSpread = v; break; case 20: p.filterType = n; break; case 21: p.cutoff = v; break; case 22: p.resonance = v; break; case 23: p.filterEnv = v; break; case 24: p.keyTrack = v; break; case 25: p.drive = v; break;
            case 26: p.ampA = v; break; case 27: p.ampD = v; break; case 28: p.ampS = v; break; case 29: p.ampR = v; break; case 30: p.modA = v; break; case 31: p.modD = v; break; case 32: p.modS = v; break; case 33: p.modR = v; break; case 34: p.pitchEnv = v; break; case 35: p.pitchDecay = v; break;
            case 36: p.lfoWave = n; break; case 37: p.lfoRate = v; break; case 38: p.lfoPitch = v; break; case 39: p.lfoCutoff = v; break; case 40: p.lfoAmp = v; break; case 41: p.lfoDelay = v; break; case 42: p.mono = n > 0; break; case 43: p.glide = v; break; case 44: p.velToFilter = v; break; case 45: p.sidechain = v; break; case 47: p.engine = n; break; case 48: p.m1 = v; break; case 49: p.m2 = v; break; case 50: p.m3 = v; break; case 51: p.m4 = v; break; default: p.gain = v;
        }
    }

    // ---------------------------------------------------------------- builder helpers

    private SynthPatch osc1(int w, float lv, float pw) { osc1Wave = w; osc1Level = lv; osc1Pw = pw; return this; }
    private SynthPatch osc2(int w, float lv, float semi, float det, float pw) {
        osc2Wave = w; osc2Level = lv; osc2Semi = semi; osc2Detune = det; osc2Pw = pw; return this;
    }
    private SynthPatch sub(float lv, int w, int oct) { subLevel = lv; subWave = w; subOct = oct; return this; }
    private SynthPatch noise(float lv) { noiseLevel = lv; return this; }
    private SynthPatch fm(float amt, float env) { fmAmount = amt; fmEnv = env; return this; }
    private SynthPatch wild(float fo, float ri, int body) { fold = fo; ring = ri; face = body; return this; }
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

    /** The sounds of the five instruments: their four knobs; cutoff, bite, sweep; attack, decay, hold, fade; how long the sweep takes; one note at a time, glide; level; lfo speed, vibrato, wobble; sub. */
    private static void vst(SynthPatch[] a) {
        final float[][] old = {
            {0.5f, 0.15f, 0.4f, 0f, 3200f, 0.15f, 1f, 0.006f, 0.5f, 0.75f, 0.35f, 0.4f, 0f, 0f, 0.5f, 5f, 0.04f, 0f, 0f},
            {0.95f, 0.3f, 0.3f, 0.25f, 6500f, 0.1f, 0.6f, 0.004f, 0.6f, 0.6f, 0.3f, 0.35f, 1f, 0.05f, 0.5f, 5.5f, 0.08f, 0f, 0f},
            {0.62f, 0.2f, 0.9f, 0.6f, 4200f, 0.25f, 1.2f, 0.01f, 0.6f, 0.8f, 0.5f, 0.5f, 0f, 0f, 0.75f, 5f, 0.03f, 0.1f, 0f},
            {0.25f, 0.5f, 0.8f, 0.3f, 2600f, 0.1f, 0.5f, 0.5f, 1f, 0.85f, 1.4f, 1.2f, 0f, 0f, 0.5f, 0.3f, 0f, 0.4f, 0f},
            {0.72f, 0.1f, 0.2f, 0.35f, 2200f, 0.3f, 2.4f, 0.002f, 0.35f, 0f, 0.25f, 0.16f, 0f, 0f, 0.75f, 5f, 0f, 0f, 0f},
            {0.55f, 0f, 0.25f, 0.45f, 600f, 0.3f, 2.6f, 0.003f, 0.5f, 0.6f, 0.16f, 0.25f, 1f, 0.04f, 0.7f, 5f, 0f, 0f, 0.5f},
            {0.1f, 0.6f, 1f, 0f, 1900f, 0.1f, 0.6f, 1.1f, 1.5f, 0.85f, 2.2f, 1.5f, 0f, 0f, 0.5f, 0.15f, 0f, 0.6f, 0f},
            {0.78f, 0f, 0.5f, 1f, 5200f, 0.2f, 0.8f, 0.003f, 0.4f, 0.85f, 0.2f, 0.4f, 1f, 0.07f, 0.42f, 6f, 0.1f, 0f, 0f},
            {0.2f, 0.35f, 0.35f, 0.2f, 7000f, 0.05f, 0.3f, 0.002f, 1.3f, 0.2f, 0.6f, 0.35f, 0f, 0f, 0.6f, 5f, 0f, 0f, 0f},
            {0.62f, 0.5f, 0.5f, 0.4f, 9000f, 0.05f, 0.2f, 0.001f, 2f, 0f, 1.6f, 0.8f, 0f, 0f, 0.5f, 5f, 0f, 0f, 0f},
            {0.4f, 0.25f, 0.6f, 0.5f, 5000f, 0.1f, 0.5f, 0.002f, 0.9f, 0.25f, 0.7f, 0.3f, 0f, 0f, 0.55f, 4f, 0f, 0f, 0f},
            {0.52f, 0.6f, 0.25f, 0.7f, 8000f, 0.05f, 0.2f, 0.004f, 1.6f, 0.3f, 1.4f, 0.9f, 0f, 0f, 0.45f, 0.4f, 0f, 0.2f, 0f},
            {0.85f, 0.4f, 0.8f, 0.3f, 10000f, 0.05f, 0.1f, 0.001f, 1.4f, 0f, 1.2f, 0.25f, 0f, 0f, 0.5f, 5f, 0f, 0f, 0f},
            {0.72f, 0.7f, 0.6f, 0f, 4200f, 0.3f, 1.6f, 0.002f, 0.22f, 0.1f, 0.12f, 0.1f, 1f, 0.02f, 0.55f, 8f, 0f, 0f, 0f},
            {0.2f, 0.3f, 0.2f, 0.9f, 3400f, 0.05f, 0.3f, 0.9f, 1.5f, 0.85f, 2.2f, 1.6f, 0f, 0f, 0.45f, 0.2f, 0f, 0.4f, 0f},
            {0.02f, 0.45f, 0.8f, 0f, 1400f, 0.1f, 1.4f, 0.002f, 0.7f, 0.4f, 0.18f, 0.18f, 1f, 0.04f, 0.7f, 5f, 0f, 0f, 0.5f},
            {0.35f, 0.35f, 0.4f, 0.45f, 3000f, 0.1f, 0.4f, 0.004f, 0.4f, 0.9f, 0.14f, 0.3f, 1f, 0.05f, 0.6f, 3f, 0f, 0f, 0f},
            {0.3f, 0.9f, 0.5f, 0.4f, 3600f, 0.15f, 0.2f, 0.004f, 0.4f, 0.95f, 0.14f, 0.3f, 1f, 0.04f, 0.55f, 5.2f, 0f, 0.6f, 0f},
            {0.1f, 0.5f, 0.2f, 0.7f, 2200f, 0.1f, 0.5f, 0.01f, 0.5f, 0.85f, 0.2f, 0.5f, 1f, 0.08f, 0.65f, 0.8f, 0f, 0.2f, 0f},
            {0.2f, 0.2f, 0.65f, 0.85f, 1500f, 0.15f, 1f, 0.003f, 0.35f, 0.7f, 0.12f, 0.2f, 1f, 0.06f, 0.7f, 2f, 0f, 0f, 0.2f},
            {0.55f, 0.7f, 0.95f, 0.5f, 5500f, 0.1f, 0.5f, 0.004f, 0.5f, 0.9f, 0.2f, 0.6f, 1f, 0.06f, 0.42f, 1.4f, 0f, 0.2f, 0f},
            {0.5f, 0.6f, 0.6f, 0.15f, 5200f, 0.15f, 0.4f, 0.02f, 0.4f, 0.85f, 0.2f, 0.5f, 1f, 0.12f, 0.45f, 4.5f, 0.15f, 0.2f, 0f},
            {0.05f, 0.15f, 0.1f, 0.6f, 700f, 0.1f, 1.2f, 0.003f, 0.7f, 0.7f, 0.16f, 0.2f, 1f, 0.04f, 0.85f, 2f, 0f, 0f, 0.4f},
            {0.8f, 0.95f, 0.8f, 0.3f, 6000f, 0.1f, 0.3f, 0.004f, 0.4f, 0.9f, 0.12f, 0.25f, 1f, 0.03f, 0.42f, 6.5f, 0f, 0.2f, 0f},
            {0.55f, 0.45f, 0f, 0.5f, 7000f, 0.05f, 0.2f, 0.001f, 4f, 0.5f, 0.35f, 0.3f, 0f, 0f, 0.95f, 5f, 0f, 0f, 0f},
            {0.3f, 0.6f, 0f, 0.45f, 2200f, 0.05f, 0.4f, 0.001f, 3f, 0.4f, 0.2f, 0.3f, 1f, 0.03f, 1f, 5f, 0f, 0f, 0.15f},
            {0.85f, 0.25f, 0f, 0.75f, 11000f, 0.05f, 0.1f, 0.001f, 6f, 0.5f, 1.2f, 0.3f, 0f, 0f, 0.85f, 5f, 0f, 0f, 0f},
            {0.95f, 0.5f, 0f, 0.28f, 9000f, 0.1f, 0.3f, 0.001f, 2f, 0.3f, 0.4f, 0.2f, 0f, 0f, 0.95f, 5f, 0f, 0f, 0f},
            {0.15f, 0.8f, 0.75f, 0.5f, 2600f, 0.1f, 0.3f, 0.12f, 0.6f, 0.95f, 0.35f, 0.6f, 1f, 0.06f, 0.75f, 5.4f, 0.12f, 0f, 0f},
            {0.5f, 0.3f, 0.35f, 0.95f, 5200f, 0.05f, 0.2f, 0.05f, 3f, 0.9f, 1.8f, 1f, 0f, 0f, 0.7f, 0.2f, 0f, 0.3f, 0f},
            {0.2f, 0.55f, 0f, 0.4f, 3800f, 0.05f, 0.2f, 0.001f, 3f, 0.4f, 0.3f, 0.3f, 0f, 0f, 1.05f, 5f, 0f, 0f, 0f},
            {0.4f, 0.4f, 1f, 0.8f, 4200f, 0.05f, 0.3f, 0.5f, 1f, 0.95f, 1.4f, 1.2f, 0f, 0f, 0.6f, 4.8f, 0.06f, 0.1f, 0f},
            {0.5f, 0.7f, 0.25f, 0f, 4500f, 0.05f, 0.3f, 0.45f, 1f, 0.9f, 1.2f, 1f, 0f, 0f, 0.5f, 0.3f, 0f, 0.2f, 0f},
            {0.25f, 1f, 0.35f, 0.2f, 2200f, 0.05f, 0.5f, 1.2f, 1.5f, 0.9f, 2.4f, 1.6f, 0f, 0f, 0.55f, 0.15f, 0f, 0.5f, 0f},
            {0.15f, 0.15f, 0.6f, 0.9f, 5000f, 0.05f, 0.2f, 0.06f, 0.4f, 0.85f, 0.3f, 0.4f, 1f, 0.06f, 0.65f, 5.2f, 0.14f, 0f, 0f},
            {0.8f, 0.35f, 0.1f, 0.1f, 6500f, 0.05f, 0.1f, 0.006f, 0.4f, 0.95f, 0.15f, 0.3f, 0f, 0f, 0.45f, 6.2f, 0f, 0f, 0f},
            {0.35f, 0.9f, 0.9f, 0.5f, 1800f, 0.15f, 0.6f, 1.5f, 2f, 0.85f, 2.5f, 1.8f, 0f, 0f, 0.5f, 0.1f, 0f, 0.8f, 0f},
            {0.65f, 0.5f, 0.15f, 0.3f, 5200f, 0.1f, 0.5f, 0.02f, 0.5f, 0.85f, 0.35f, 0.4f, 1f, 0.08f, 0.5f, 5.6f, 0.1f, 0f, 0f},
            {0.7f, 0.4f, 0.1f, 0.8f, 8000f, 0.05f, 0.1f, 0.002f, 1.6f, 0f, 1.5f, 0.5f, 0f, 0f, 0.6f, 5f, 0f, 0f, 0f},
            {0.3f, 0.4f, 0.7f, 0.3f, 3800f, 0.05f, 0.6f, 0.004f, 0.9f, 0.2f, 0.6f, 0.4f, 0f, 0f, 0.65f, 5f, 0f, 0f, 0f}};
        final float[][][] all = {old, SynthToneBeskar.PRESETS, SynthToneDroid.PRESETS, SynthToneCantina.PRESETS, SynthToneThrone.PRESETS, SynthToneDeathStar.PRESETS}; final int[] body = {4, 1, 2, 3, 0, 4, 1, 3, 2, 0}; int i = -1;
        for (float[][] v : all) for (float[] q : v) { i++; SynthPatch p = new SynthPatch().osc2(SINE, 0f, 0f, 0f, .5f).flt(LP, q[4], q[5], q[6], .4f, 0f).amp(q[7], q[8], q[9], q[10]).mod(.002f, q[11], .25f, q[10]).voice(q[12] > 0, q[13], .35f, 0f, q[14]).lfo(SINE, q[15], q[16], q[17], 0f, .2f).sub(q[18], SINE, -1);
            p.engine = i / 8 + 1; p.face = body[i / 8]; p.m1 = q[0]; p.m2 = q[1]; p.m3 = q[2]; p.m4 = q[3]; a[FIRST_VST + i] = p;
        }
    }
    private static SynthPatch[] buildPresets() {
        SynthPatch[] a = new SynthPatch[NAMES.length];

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

        // 32-55: the wild ones
        a[32] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SAW,.7f,12f,9f,.5f).sub(.3f,SQUARE,-1).noise(0f).fm(0f,0f).uni(5,34f,.9f).flt(LP,1500f,.62f,2.2f,.5f,.5f).amp(.004f,.5f,.75f,.2f).mod(.01f,.4f,.35f,.2f).punch(5f,.03f).lfo(SINE,5.5f,.18f,.3f,0f,.25f).voice(true,.06f,.4f,.2f,.42f).wild(.45f,0f,1);
        a[33] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.5f,-12f,5f,.5f).sub(.5f,SINE,-1).noise(.04f).fm(3.2f,.7f).uni(3,14f,.9f).flt(LP,900f,.4f,2.6f,.3f,.3f).amp(.5f,1.2f,.85f,1.6f).mod(1.6f,2f,.5f,1.5f).punch(0f,.02f).lfo(SINE,.17f,.1f,1.1f,0f,0f).voice(false,0f,.3f,.3f,.5f).wild(.25f,0f,2);
        a[34] = new SynthPatch().osc1(SAW,.9f,.5f).osc2(SQUARE,.6f,.1f,7f,.3f).sub(.4f,SINE,-1).noise(.05f).fm(0f,0f).uni(3,18f,.6f).flt(BP,700f,.5f,1.2f,.8f,.6f).amp(.05f,.3f,.95f,.3f).mod(.05f,.3f,.8f,.3f).punch(-7f,.12f).lfo(SINE,31f,.35f,.1f,.15f,0f).voice(true,.16f,.3f,.1f,.62f).wild(.2f,.35f,3);
        a[35] = new SynthPatch().osc1(SAW,1f,.5f).osc2(TRI,.4f,7f,0f,.5f).sub(0f,SINE,-1).noise(.12f).fm(1.6f,1f).uni(1,0f,0f).flt(LP,700f,.7f,5f,.6f,.5f).amp(.001f,.16f,0f,.14f).mod(.001f,.1f,0f,.1f).punch(24f,.035f).lfo(SINE,7f,0f,0f,0f,0f).voice(false,0f,.7f,.1f,.8f).wild(.35f,0f,4);
        a[36] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SQUARE,.5f,0f,12f,.22f).sub(.2f,SINE,-1).noise(.03f).fm(0f,0f).uni(2,16f,.5f).flt(BP,620f,.82f,1.3f,.5f,.6f).amp(.03f,.4f,.8f,.25f).mod(.08f,.35f,.4f,.2f).punch(0f,.02f).lfo(TRI,3.2f,.25f,1.5f,0f,0f).voice(true,.09f,.5f,.2f,.95f).wild(.15f,0f,0);
        a[37] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.35f,19.02f,0f,.5f).sub(0f,SINE,-1).noise(.015f).fm(3.4f,1f).uni(2,9f,1f).flt(HP,220f,.1f,0f,.4f,0f).amp(.002f,1.4f,.05f,1.6f).mod(.001f,.8f,0f,.8f).punch(0f,.02f).lfo(SINE,5.1f,.05f,0f,.2f,.1f).voice(false,0f,.5f,0f,.5f).wild(0f,.25f,4);
        a[38] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SAW,.4f,0f,8f,.5f).sub(.6f,SINE,-1).noise(0f).fm(1.2f,.5f).uni(3,20f,.5f).flt(LP,420f,.45f,2.4f,.3f,.7f).amp(.004f,.6f,.8f,.18f).mod(.01f,.35f,.3f,.2f).punch(9f,.03f).lfo(SINE,.6f,.04f,.7f,0f,0f).voice(true,.07f,.4f,.45f,.62f).wild(.6f,0f,2);
        a[39] = new SynthPatch().osc1(SAW,.8f,.5f).osc2(SAW,.6f,12f,6f,.5f).sub(0f,SINE,-1).noise(0f).fm(.5f,1f).uni(4,12f,1f).flt(LP,3200f,.35f,2.4f,.6f,.1f).amp(.001f,.35f,0f,.5f).mod(.001f,.22f,0f,.3f).punch(0f,.02f).lfo(SINE,6f,0f,0f,0f,0f).voice(false,0f,.6f,.1f,.6f).wild(.1f,0f,1);
        a[40] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SQUARE,.8f,-12f,10f,.4f).sub(.5f,SQUARE,-1).noise(.02f).fm(.8f,.3f).uni(3,22f,.4f).flt(LP,480f,.72f,1.4f,.3f,.8f).amp(.004f,.4f,.9f,.1f).mod(.01f,.3f,.5f,.1f).punch(0f,.02f).lfo(TRI,5.33f,0f,2.4f,.2f,0f).voice(true,.03f,.4f,.4f,.5f).wild(.5f,0f,4);
        a[41] = new SynthPatch().osc1(TRI,1f,.5f).osc2(SINE,.5f,24f,0f,.5f).sub(.2f,SINE,-1).noise(.05f).fm(2.2f,1f).uni(2,7f,.8f).flt(LP,1400f,.5f,3f,.6f,.2f).amp(.001f,.2f,0f,.25f).mod(.001f,.09f,0f,.1f).punch(12f,.012f).lfo(SINE,5f,0f,0f,0f,0f).voice(false,0f,.6f,.1f,.95f).wild(.3f,0f,3);
        a[42] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SAW,1f,12f,14f,.5f).sub(.35f,SINE,-1).noise(.02f).fm(0f,0f).uni(5,46f,1f).flt(LP,5200f,.12f,1.2f,.4f,.2f).amp(.006f,.5f,.85f,.35f).mod(.01f,.6f,.5f,.4f).punch(0f,.02f).lfo(SINE,5.2f,.06f,0f,0f,.4f).voice(false,0f,.4f,.4f,.5f).wild(0f,0f,1);
        a[43] = new SynthPatch().osc1(SAW,.3f,.5f).osc2(TRI,.4f,7f,6f,.5f).sub(0f,SINE,-1).noise(.75f).fm(0f,0f).uni(3,15f,1f).flt(BP,900f,.68f,1.8f,.8f,.1f).amp(.8f,1f,.8f,1.8f).mod(1.4f,1.6f,.5f,1.5f).punch(0f,.02f).lfo(SINE,.23f,0f,1.6f,.2f,0f).voice(false,0f,.3f,.3f,1.1f).wild(0f,0f,2);
        a[44] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SINE,.6f,6.12f,0f,.5f).sub(.2f,SINE,-1).noise(0f).fm(0f,0f).uni(3,10f,.9f).flt(LP,1900f,.3f,1.4f,.4f,.2f).amp(.05f,.8f,.6f,1.1f).mod(.1f,.8f,.4f,.8f).punch(0f,.02f).lfo(SINE,.7f,.08f,.5f,.15f,0f).voice(false,0f,.4f,.2f,.7f).wild(0f,.9f,3);
        a[45] = new SynthPatch().osc1(SQUARE,.8f,.5f).osc2(SQUARE,.7f,12f,4f,.3f).sub(.6f,SQUARE,-1).noise(0f).fm(0f,0f).uni(3,11f,.8f).flt(LP,1700f,.35f,1f,.5f,.4f).amp(.01f,.3f,.9f,.25f).mod(.02f,.4f,.6f,.3f).punch(0f,.02f).lfo(SINE,6.4f,.09f,.12f,.2f,0f).voice(false,0f,.3f,.2f,.42f).wild(.12f,0f,4);
        a[46] = new SynthPatch().osc1(SAW,.9f,.5f).osc2(SAW,.6f,12f,17f,.5f).sub(.1f,SINE,-1).noise(.1f).fm(0f,0f).uni(5,28f,1f).flt(BP,1050f,.45f,.6f,.45f,0f).amp(.45f,.8f,.9f,1.5f).mod(.8f,1f,.6f,1.2f).punch(0f,.02f).lfo(SINE,4.6f,.1f,.35f,0f,.5f).voice(false,0f,.3f,.3f,1.1f).wild(0f,0f,2);
        a[47] = new SynthPatch().osc1(SQUARE,.9f,.3f).osc2(SAW,.5f,7f,0f,.5f).sub(.2f,SINE,-1).noise(.15f).fm(1f,1f).uni(1,0f,0f).flt(LP,800f,.75f,2f,.5f,.5f).amp(.001f,.3f,.7f,.08f).mod(.001f,.2f,.2f,.1f).punch(0f,.02f).lfo(SQUARE,10.7f,12f,1.6f,0f,0f).voice(false,0f,.5f,.2f,.5f).wild(.3f,0f,4);
        a[48] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.6f,1.6f,0f,.5f).sub(.8f,SINE,-2).noise(.08f).fm(2.6f,1f).uni(1,0f,0f).flt(LP,600f,.2f,2.2f,.2f,.5f).amp(.002f,1.6f,0f,1.2f).mod(.001f,.35f,0f,.3f).punch(7f,.05f).lfo(SINE,5f,0f,0f,0f,0f).voice(false,0f,.5f,.2f,.8f).wild(.2f,.3f,4);
        a[49] = new SynthPatch().osc1(TRI,1f,.5f).osc2(SINE,.5f,12f,3f,.5f).sub(0f,SINE,-1).noise(.06f).fm(.6f,0f).uni(2,9f,.7f).flt(LP,2600f,.3f,.8f,.6f,.1f).amp(.09f,.4f,.85f,.6f).mod(.2f,.5f,.6f,.5f).punch(-3f,.15f).lfo(SINE,5.6f,.45f,.15f,.1f,.3f).voice(true,.14f,.4f,.1f,.75f).wild(.12f,0f,0);
        a[50] = new SynthPatch().osc1(SAW,.9f,.5f).osc2(SINE,.6f,24.1f,0f,.5f).sub(0f,SINE,-1).noise(.1f).fm(1.8f,1f).uni(1,0f,0f).flt(LP,2100f,.4f,2.8f,.7f,.3f).amp(.001f,.5f,0f,.45f).mod(.001f,.12f,0f,.1f).punch(2f,.02f).lfo(SINE,6f,.06f,0f,0f,.2f).voice(false,0f,.7f,0f,.85f).wild(.15f,0f,3);
        a[51] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SAW,.9f,.5f,38f,.5f).sub(0f,SINE,-1).noise(.05f).fm(0f,0f).uni(5,95f,1f).flt(BP,1600f,.4f,1.2f,.5f,.4f).amp(.12f,.5f,.9f,.5f).mod(.3f,.6f,.5f,.5f).punch(0f,.02f).lfo(TRI,8.7f,.9f,.6f,.2f,0f).voice(false,0f,.4f,.2f,.75f).wild(.2f,0f,1);
        a[52] = new SynthPatch().osc1(SINE,.9f,.5f).osc2(TRI,.5f,31.02f,0f,.5f).sub(.2f,SINE,-1).noise(0f).fm(2.8f,.9f).uni(3,8f,1f).flt(LP,4200f,.15f,1f,.5f,0f).amp(.002f,2f,.12f,2.2f).mod(.001f,1.5f,.1f,1.2f).punch(0f,.02f).lfo(SINE,.31f,.04f,.4f,.35f,0f).voice(false,0f,.5f,0f,.6f).wild(.08f,.4f,3);
        a[53] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SAW,.8f,7f,5f,.5f).sub(.5f,SINE,-1).noise(.05f).fm(0f,0f).uni(4,18f,.7f).flt(LP,520f,.3f,2.6f,.3f,.6f).amp(.09f,.5f,.9f,.4f).mod(.18f,.7f,.6f,.4f).punch(-4f,.09f).lfo(SINE,4.4f,.1f,.1f,0f,.5f).voice(false,0f,.5f,.3f,.55f).wild(.25f,0f,0);
        a[54] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SAW,1f,.12f,28f,.5f).sub(.5f,SINE,-1).noise(.02f).fm(0f,0f).uni(4,44f,.8f).flt(LP,620f,.5f,1f,.3f,.8f).amp(.01f,.5f,.95f,.2f).mod(.1f,.6f,.5f,.2f).punch(0f,.02f).lfo(SINE,.41f,0f,1.3f,0f,0f).voice(true,.06f,.4f,.4f,.48f).wild(.35f,0f,2);
        a[55] = new SynthPatch().osc1(TRI,.8f,.5f).osc2(SINE,.7f,18.97f,0f,.5f).sub(.2f,SINE,-1).noise(.2f).fm(1.1f,0f).uni(2,20f,1f).flt(BP,1900f,.6f,1f,.6f,.1f).amp(.3f,.8f,.6f,1.4f).mod(.5f,.9f,.3f,1f).punch(12f,.4f).lfo(SQUARE,6.1f,.6f,.8f,.5f,.1f).voice(false,0f,.4f,.1f,1.2f).wild(.1f,.5f,4);

        // 56-95: the world
        a[56] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.2f,19.02f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.8f,1f).uni(2,7f,.6f).flt(LP,1500f,0.45f,2.6f,.6f,0.3f).amp(.002f,1.1f,0f,0.55f).mod(.001f,0.385f,0f,.2f).punch(0.6f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.8f).wild(0.22f,0f,3); // Sitar
        a[57] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.3f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.05f).fm(0f,1f).uni(1,0f,.6f).flt(LP,1300f,0.2f,1.8f,.6f,0.1f).amp(.002f,0.5f,0f,0.25f).mod(.001f,0.175f,0f,.2f).punch(0.2f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,1.0f).wild(0f,0f,3); // Oud
        a[58] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.2f,24f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.4f,1f).uni(2,7f,.6f).flt(LP,1900f,0.3f,2.2f,.6f,0.1f).amp(.002f,0.8f,0f,0.4f).mod(.001f,0.28f,0f,.2f).punch(0.5f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.8f).wild(0f,0f,3); // Koto
        a[59] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.2f,12f,4f,.4f).sub(0f,SINE,-1).noise(0.3f).fm(0f,0f).uni(1,0f,.5f).flt(LP,1700f,0.25f,.7f,.6f,0.1f).amp(0.07f,.4f,0.9f,.28f).mod(0.105f,.4f,.6f,.3f).punch(-2f,.06f).lfo(SINE,4.6f,0.35f,.1f,.05f,.28f).voice(true,0.06f,.4f,.1f,0.8f).wild(0f,0f,0); // Shakuhachi
        a[60] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SAW,0.3f,0f,4f,.4f).sub(0f,SINE,-1).noise(0.03f).fm(0f,0f).uni(1,0f,.5f).flt(LP,1500f,0.4f,.7f,.6f,0.1f).amp(0.08f,.4f,0.9f,.28f).mod(0.12f,.4f,.6f,.3f).punch(-1f,.06f).lfo(SINE,5.8f,0.4f,.1f,.05f,.28f).voice(true,0.1f,.4f,.1f,0.8f).wild(0f,0f,0); // Erhu
        a[61] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.25f,31.02f,0f,.5f).sub(0.1f,SINE,-1).noise(0.01f).fm(0.9f,1f).uni(1,0f,.8f).flt(LP,5000f,.1f,.6f,.5f,0f).amp(0.002f,0.7f,0f,0.42f).mod(.001f,0.21f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,0.9f).wild(0f,0f,4); // Kalimba
        a[62] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.2f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.5f,1f).uni(2,7f,.6f).flt(LP,2600f,0.2f,1.6f,.6f,0.1f).amp(.002f,0.9f,0f,0.45f).mod(.001f,0.315f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.95f).wild(0f,0f,3); // Kora
        a[63] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.25f,19.02f,0f,.5f).sub(0.2f,SINE,-1).noise(0.05f).fm(1.2f,1f).uni(1,0f,.8f).flt(LP,3200f,.1f,.6f,.5f,0f).amp(0.002f,0.3f,0f,0.18f).mod(.001f,0.09f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,1.0f).wild(0f,0f,4); // Balafon
        a[64] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.4f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.6f,1f).uni(3,7f,.6f).flt(LP,3400f,0.2f,1.5f,.6f,0.1f).amp(.002f,1.2f,0f,0.6f).mod(.001f,0.42f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.8f).wild(0f,0f,3); // Santur
        a[65] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.2f,12f,4f,.4f).sub(0f,SINE,-1).noise(0.42f).fm(0f,0f).uni(1,0f,.5f).flt(LP,1400f,0.25f,.7f,.6f,0.1f).amp(0.06f,.4f,0.9f,.28f).mod(0.09f,.4f,.6f,.3f).punch(-1f,.06f).lfo(SINE,5f,0.25f,.1f,.05f,.28f).voice(true,0.06f,.4f,.1f,0.8f).wild(0f,0f,0); // Ney
        a[66] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SQUARE,0.4f,0f,4f,.4f).sub(0f,SINE,-1).noise(0.06f).fm(0f,0f).uni(1,0f,.5f).flt(LP,900f,0.35f,.7f,.6f,0.1f).amp(0.1f,.4f,0.9f,.28f).mod(0.15f,.4f,.6f,.3f).punch(-1f,.06f).lfo(SINE,4.7f,0.3f,.1f,.05f,.28f).voice(true,0.06f,.4f,.1f,0.85f).wild(0f,0f,0); // Duduk
        a[67] = new SynthPatch().osc1(SAW,1f,.35f).osc2(SQUARE,0.6f,0f,6f,.35f).sub(0.6f,SINE,-1).noise(0.01f).fm(0f,0f).uni(1,8f,.6f).flt(LP,420f,0.6f,.6f,.4f,0.6f).amp(0.06f,.5f,0.95f,.5f).mod(0.06f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,3.1f,0.02f,1.1f,0f,.1f).voice(false,0f,.3f,.1f,0.7f).wild(0f,0f,2); // Didgeridoo
        a[68] = new SynthPatch().osc1(SQUARE,1f,.35f).osc2(SAW,0.6f,0f,6f,.35f).sub(0.1f,SINE,-1).noise(0.01f).fm(0f,0f).uni(2,8f,.6f).flt(LP,2600f,0.3f,.6f,.4f,0.4f).amp(0.02f,.5f,0.95f,.5f).mod(0.02f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,4f,0.03f,0.05f,0f,.1f).voice(false,0f,.3f,.1f,0.42f).wild(0f,0f,2); // Bagpipes
        a[69] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.2f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.2f,1f).uni(2,7f,.6f).flt(LP,3200f,0.2f,1f,.6f,0.1f).amp(.002f,1.4f,0f,0.7f).mod(.001f,0.49f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.95f).wild(0f,0f,3); // Celtic harp
        a[70] = new SynthPatch().osc1(SAW,1f,.35f).osc2(SAW,0.6f,7f,6f,.35f).sub(0.2f,SINE,-1).noise(0.01f).fm(0f,0f).uni(3,8f,.6f).flt(LP,1300f,0.5f,.6f,.4f,0.2f).amp(0.25f,.5f,0.95f,.5f).mod(0.25f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,0.4f,0.0f,1.0f,0f,.1f).voice(false,0f,.3f,.1f,0.5f).wild(0f,0f,2); // Tanpura
        a[71] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.5f,17.2f,0f,.5f).sub(0f,SINE,-1).noise(0.01f).fm(0.5f,1f).uni(2,6f,.8f).flt(LP,3800f,.1f,.6f,.5f,0f).amp(0.02f,2.6f,0f,1.5f).mod(.001f,0.78f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0.3f,.05f).voice(false,0f,.5f,0f,0.6f).wild(0f,0f,4); // Singing bowl
        a[72] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.4f,5.9f,0f,.5f).sub(0.5f,SINE,-1).noise(0.01f).fm(2.6f,1f).uni(2,6f,.8f).flt(LP,2400f,.1f,.6f,.5f,0f).amp(0.002f,2.4f,0f,1.44f).mod(.001f,0.72f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,0.6f).wild(0f,0.2f,4); // Bronze gong
        a[73] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.4f,12f,0f,.5f).sub(0.1f,SINE,-1).noise(0.01f).fm(0.7f,1f).uni(1,0f,.8f).flt(LP,3600f,.1f,.6f,.5f,0f).amp(0.002f,1.3f,0f,0.78f).mod(.001f,0.39f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,0.8f).wild(0f,0f,4); // Handpan
        a[74] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.25f,24f,0f,.5f).sub(0.15f,SINE,-1).noise(0.01f).fm(0.8f,1f).uni(1,0f,.8f).flt(LP,3400f,.1f,.6f,.5f,0f).amp(0.002f,0.35f,0f,0.21f).mod(.001f,0.105f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,1.0f).wild(0f,0f,4); // Marimba
        a[75] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.45f,12f,0f,.5f).sub(0f,SINE,-1).noise(0.01f).fm(1.4f,1f).uni(1,0f,.8f).flt(LP,5200f,.1f,.6f,.5f,0f).amp(0.002f,0.8f,0f,0.48f).mod(.001f,0.24f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0.1f,.05f).voice(false,0f,.5f,0f,0.75f).wild(0f,0f,4); // Steel pan
        a[76] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.5f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0f,1f).uni(3,7f,.6f).flt(LP,3000f,0.2f,1.6f,.6f,0.1f).amp(.002f,0.45f,0f,0.225f).mod(.001f,0.158f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.9f).wild(0f,0f,3); // Charango
        a[77] = new SynthPatch().osc1(SINE,1f,.3f).osc2(SINE,0.12f,12f,4f,.4f).sub(0f,SINE,-1).noise(0.35f).fm(0f,0f).uni(1,0f,.5f).flt(LP,3000f,0.25f,.7f,.6f,0.1f).amp(0.04f,.4f,0.9f,.28f).mod(0.06f,.4f,.6f,.3f).punch(1f,.06f).lfo(SINE,5f,0.1f,.1f,.05f,.28f).voice(true,0.06f,.4f,.1f,0.8f).wild(0f,0f,0); // Pan flute
        a[78] = new SynthPatch().osc1(SAW,1f,.35f).osc2(SAW,0.6f,-12f,6f,.35f).sub(0.4f,SINE,-1).noise(0.01f).fm(0f,0f).uni(1,8f,.6f).flt(BP,700f,0.85f,.6f,.4f,0.4f).amp(0.15f,.5f,0.95f,.5f).mod(0.15f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,0.8f,0.05f,1.6f,0f,.1f).voice(false,0f,.3f,.1f,0.75f).wild(0f,0f,0); // Throat singer
        a[79] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.2f,12f,4f,.4f).sub(0f,SINE,-1).noise(0.2f).fm(0f,0f).uni(1,0f,.5f).flt(LP,1900f,0.25f,.7f,.6f,0.1f).amp(0.08f,.4f,0.9f,.28f).mod(0.12f,.4f,.6f,.3f).punch(-1.5f,.06f).lfo(SINE,5.2f,0.3f,.1f,.05f,.28f).voice(true,0.12f,.4f,.1f,0.8f).wild(0f,0f,0); // Bansuri
        a[80] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.35f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.5f,1f).uni(2,7f,.6f).flt(LP,2600f,0.2f,2.0f,.6f,0.1f).amp(.002f,1.3f,0f,0.65f).mod(.001f,0.455f,0f,.2f).punch(0.8f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.8f).wild(0f,0f,3); // Guzheng
        a[81] = new SynthPatch().osc1(SAW,1f,.35f).osc2(SAW,0.6f,-12f,6f,.35f).sub(0.2f,SINE,-1).noise(0.01f).fm(0f,0f).uni(2,8f,.6f).flt(LP,1800f,0.4f,.6f,.4f,0.5f).amp(0.03f,.5f,0.95f,.5f).mod(0.03f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,6f,0.06f,0.3f,0f,.1f).voice(false,0f,.3f,.1f,0.45f).wild(0f,0f,2); // Hurdy-gurdy
        a[82] = new SynthPatch().osc1(SQUARE,1f,.35f).osc2(SAW,0.6f,0.08f,6f,.35f).sub(0.15f,SINE,-1).noise(0.01f).fm(0f,0f).uni(2,8f,.6f).flt(LP,2400f,0.15f,.6f,.4f,0.15f).amp(0.05f,.5f,0.95f,.5f).mod(0.05f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,5f,0.03f,0.05f,0f,.1f).voice(false,0f,.3f,.1f,0.45f).wild(0f,0f,2); // Accordion
        a[83] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.55f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0f,1f).uni(3,7f,.6f).flt(LP,2300f,0.2f,1.7f,.6f,0.1f).amp(.002f,0.6f,0f,0.3f).mod(.001f,0.21f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.85f).wild(0f,0f,3); // Bouzouki
        a[84] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.2f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.08f).fm(0.35f,1f).uni(1,0f,.6f).flt(LP,2200f,0.2f,2.0f,.6f,0.1f).amp(.002f,0.5f,0f,0.25f).mod(.001f,0.175f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,1.05f).wild(0f,0f,3); // Flamenco guitar
        a[85] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.35f,10.6f,0f,.5f).sub(0.35f,SINE,-1).noise(0.01f).fm(1.8f,1f).uni(2,6f,.8f).flt(LP,2800f,.1f,.6f,.5f,0f).amp(0.002f,2.4f,0f,1.44f).mod(.001f,0.72f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,0.65f).wild(0f,0f,4); // Temple bell
        a[86] = new SynthPatch().osc1(SQUARE,1f,.35f).osc2(SQUARE,0.6f,12f,6f,.35f).sub(0.2f,SINE,-1).noise(0.01f).fm(0f,0f).uni(2,8f,.6f).flt(LP,1500f,0.2f,.6f,.4f,0.2f).amp(0.07f,.5f,0.95f,.5f).mod(0.07f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,4f,0.02f,0.08f,0f,.1f).voice(false,0f,.3f,.1f,0.45f).wild(0f,0f,2); // Harmonium
        a[87] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SQUARE,0.5f,0f,4f,.4f).sub(0f,SINE,-1).noise(0.05f).fm(0f,0f).uni(1,0f,.5f).flt(LP,2300f,0.55f,.7f,.6f,0.5f).amp(0.04f,.4f,0.9f,.28f).mod(0.06f,.4f,.6f,.3f).punch(-1f,.06f).lfo(SINE,5.5f,0.4f,.1f,.05f,.28f).voice(true,0.06f,.4f,.1f,0.6f).wild(0f,0f,0); // Shehnai
        a[88] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,0.25f,28.6f,0f,.5f).sub(0f,SINE,-1).noise(0.06f).fm(1.3f,1f).uni(1,0f,.8f).flt(LP,4200f,.1f,.6f,.5f,0f).amp(0.002f,0.9f,0f,0.54f).mod(.001f,0.27f,0f,.3f).punch(0f,.02f).lfo(SINE,5f,0f,0f,0f,.05f).voice(false,0f,.5f,0f,0.9f).wild(0f,0.15f,4); // Mbira
        a[89] = new SynthPatch().osc1(TRI,1f,.3f).osc2(SINE,0.4f,-12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.9f,1f).uni(1,0f,.6f).flt(LP,700f,0.2f,2.4f,.6f,0.6f).amp(.002f,0.5f,0f,0.25f).mod(.001f,0.175f,0f,.2f).punch(7f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,1.0f).wild(0f,0f,3); // Log bass
        a[90] = new SynthPatch().osc1(SAW,1f,.3f).osc2(TRI,0.2f,12f,4f,.4f).sub(0f,SINE,-1).noise(0.08f).fm(0f,0f).uni(1,0f,.5f).flt(LP,1200f,0.5f,.7f,.6f,0.1f).amp(0.07f,.4f,0.9f,.28f).mod(0.105f,.4f,.6f,.3f).punch(-1f,.06f).lfo(SINE,5.3f,0.35f,.1f,.05f,.28f).voice(true,0.09f,.4f,.1f,0.85f).wild(0f,0f,0); // Rebab
        a[91] = new SynthPatch().osc1(SQUARE,1f,.3f).osc2(SINE,0.3f,12f,4f,.4f).sub(0f,SINE,-1).noise(0.12f).fm(0f,0f).uni(1,0f,.5f).flt(LP,3200f,0.25f,.7f,.6f,0.1f).amp(0.02f,.4f,0.9f,.28f).mod(0.03f,.4f,.6f,.3f).punch(0.5f,.06f).lfo(SINE,5.6f,0.12f,.1f,.05f,.28f).voice(true,0.06f,.4f,.1f,0.55f).wild(0f,0f,0); // Tin whistle
        a[92] = new SynthPatch().osc1(SAW,1f,.35f).osc2(SAW,0.6f,12f,6f,.35f).sub(0.2f,SINE,-1).noise(0.01f).fm(0f,0f).uni(3,8f,.6f).flt(LP,1600f,0.35f,.6f,.4f,0.2f).amp(0.08f,.5f,0.95f,.5f).mod(0.08f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,5.5f,0.12f,0.15f,0f,.1f).voice(false,0f,.3f,.1f,0.5f).wild(0f,0f,2); // Nyckelharpa
        a[93] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.5f,12f,3f,.5f).sub(0f,SINE,-1).noise(0.02f).fm(0.3f,1f).uni(3,7f,.6f).flt(LP,3800f,0.2f,1.2f,.6f,0.1f).amp(.002f,0.8f,0f,0.4f).mod(.001f,0.28f,0f,.2f).punch(0f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.85f).wild(0f,0f,3); // Qanun
        a[94] = new SynthPatch().osc1(SAW,1f,.3f).osc2(SINE,0.2f,7f,3f,.5f).sub(0f,SINE,-1).noise(0.08f).fm(0.3f,1f).uni(1,0f,.6f).flt(LP,900f,0.65f,2.8f,.6f,0.4f).amp(.002f,0.7f,0f,0.35f).mod(.001f,0.245f,0f,.2f).punch(1.5f,.03f).lfo(SINE,5.4f,0f,0f,0f,.3f).voice(false,0f,.6f,.1f,0.95f).wild(0f,0f,3); // Berimbau
        a[95] = new SynthPatch().osc1(SAW,1f,.35f).osc2(TRI,0.6f,-12f,6f,.35f).sub(0.4f,SINE,-1).noise(0.01f).fm(0f,0f).uni(4,8f,.6f).flt(LP,620f,0.5f,.6f,.4f,0.2f).amp(0.4f,.5f,0.95f,.5f).mod(0.4f,.6f,.7f,.5f).punch(0f,.02f).lfo(SINE,0.25f,0.04f,0.5f,0f,.1f).voice(false,0f,.3f,.1f,0.55f).wild(0f,0f,2); // Monk choir
        // 96-127: Crypt. Raw: no drive, no ducking; the user adds effects.
        a[96] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.2f,12f,0f,.5f).sub(.3f,SINE,-1).flt(LP,600f,.05f,.6f,.2f,0f).amp(.003f,1.2f,.7f,.2f).mod(.002f,.1f,0f,.1f).punch(5f,.02f).voice(true,.03f,.2f,0f,.9f);
        a[97] = new SynthPatch().osc1(SAW,.8f,.5f).osc2(SAW,.6f,0f,9f,.5f).sub(.5f,SINE,-1).flt(LP,520f,.25f,2.2f,.3f,0f).amp(.004f,.5f,.6f,.15f).mod(.002f,.18f,.1f,.1f).voice(true,.05f,.5f,0f,.7f);
        a[98] = new SynthPatch().osc1(SQUARE,.8f,.35f).osc2(SQUARE,.5f,-12f,5f,.5f).sub(.4f,SQUARE,-1).flt(LP,420f,.4f,3f,.3f,0f).amp(.003f,.35f,.5f,.12f).mod(.002f,.14f,.05f,.1f).voice(true,.04f,.6f,0f,.65f);
        a[99] = new SynthPatch().osc1(SINE,1f,.5f).osc2(TRI,.15f,12f,0f,.5f).sub(.35f,SINE,-1).flt(LP,900f,.05f,.8f,.2f,0f).amp(.002f,1.6f,.4f,.25f).mod(.002f,.08f,0f,.1f).punch(18f,.03f).voice(true,.07f,.2f,0f,.9f);
        a[100] = new SynthPatch().osc1(TRI,1f,.5f).osc2(SINE,.5f,-12f,0f,.5f).sub(.5f,SINE,-1).flt(LP,380f,.1f,1f,.2f,0f).amp(.005f,.6f,.8f,.2f).mod(.004f,.2f,.2f,.2f).voice(true,.02f,.3f,0f,.85f);
        a[101] = new SynthPatch().osc1(SQUARE,.7f,.5f).osc2(SAW,.5f,0f,6f,.5f).sub(.4f,SINE,-1).flt(LP,700f,.3f,1.6f,.3f,0f).amp(.003f,.25f,.75f,.12f).mod(.002f,.12f,.2f,.1f).lfo(SINE,2.2f,0f,.25f,0f,0f).voice(true,.03f,.4f,0f,.7f);
        a[102] = new SynthPatch().osc1(SAW,.9f,.5f).osc2(SAW,.7f,7f,4f,.5f).flt(LP,2600f,.3f,1.2f,.5f,0f).amp(.01f,.4f,.7f,.35f).mod(.01f,.3f,.3f,.3f).lfo(SINE,5.5f,.08f,0f,0f,.4f).voice(true,.06f,.4f,0f,.55f);
        a[103] = new SynthPatch().osc1(TRI,.9f,.5f).osc2(SINE,.4f,12f,0f,.5f).flt(LP,5000f,.1f,.4f,.6f,0f).amp(.002f,.5f,0f,.4f).mod(.001f,.2f,0f,.2f).voice(false,0f,.4f,0f,.7f);
        a[104] = new SynthPatch().osc1(SINE,.8f,.5f).osc2(TRI,.5f,24f,3f,.5f).fm(1.2f,.9f).flt(LP,7000f,.1f,.3f,.6f,0f).amp(.002f,.9f,0f,.7f).mod(.001f,.4f,0f,.4f).voice(false,0f,.3f,0f,.6f);
        a[105] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.3f,12f,0f,.5f).noise(.04f).flt(LP,3000f,.05f,.3f,.5f,0f).amp(.03f,.4f,.8f,.3f).mod(.02f,.2f,.5f,.3f).lfo(SINE,5.8f,.12f,0f,0f,.35f).voice(true,.04f,.3f,0f,.75f);
        a[106] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SAW,.15f,0f,0f,.5f).flt(LP,4200f,.05f,.2f,.6f,0f).amp(.004f,.6f,.85f,.25f).mod(.002f,.3f,.3f,.2f).voice(false,0f,.4f,0f,.7f);
        a[107] = new SynthPatch().osc1(SQUARE,.7f,.2f).osc2(SQUARE,.6f,12f,8f,.3f).flt(LP,3500f,.2f,.8f,.6f,0f).amp(.006f,.5f,.7f,.3f).mod(.004f,.25f,.3f,.3f).voice(true,.05f,.5f,0f,.55f);
        a[108] = new SynthPatch().osc1(SAW,.8f,.5f).osc2(SINE,.4f,-12f,0f,.5f).noise(.12f).flt(BP,1400f,.55f,1.6f,.6f,0f).amp(.08f,.6f,.7f,.4f).mod(.1f,.4f,.4f,.4f).lfo(SINE,4.8f,.18f,.2f,0f,.3f).voice(true,.12f,.3f,0f,.55f);
        a[109] = new SynthPatch().osc1(SAW,1f,.5f).osc2(SAW,.8f,0f,14f,.5f).uni(5,22f,.9f).flt(LP,3200f,.15f,.5f,.5f,0f).amp(.01f,.4f,.8f,.3f).mod(.01f,.3f,.5f,.3f).voice(false,0f,.3f,0f,.4f);
        a[110] = new SynthPatch().osc1(SQUARE,.8f,.4f).osc2(SAW,.6f,5f,6f,.5f).flt(LP,2200f,.25f,1.1f,.5f,0f).amp(.04f,.5f,.75f,.3f).mod(.05f,.35f,.4f,.3f).lfo(SINE,5f,.05f,0f,0f,.5f).voice(true,.08f,.4f,0f,.5f);
        a[111] = new SynthPatch().osc1(SINE,.9f,.5f).osc2(SINE,.6f,7f,0f,.5f).fm(.8f,.4f).flt(LP,6000f,.1f,.3f,.6f,0f).amp(.002f,.35f,.6f,.3f).mod(.001f,.15f,.3f,.2f).voice(true,.03f,.5f,0f,.6f);
        a[112] = new SynthPatch().osc1(SAW,.8f,.5f).osc2(SQUARE,.5f,0f,3f,.5f).sub(.3f,SINE,-1).flt(LP,1800f,.2f,.7f,.5f,0f).amp(.01f,.3f,.9f,.15f).mod(.005f,.2f,.6f,.15f).voice(false,0f,.3f,0f,.45f);
        a[113] = new SynthPatch().osc1(SAW,.6f,.5f).osc2(SQUARE,.7f,12f,2f,.25f).sub(.2f,SINE,-1).flt(LP,4500f,.1f,.2f,.5f,0f).amp(.004f,.3f,1f,.12f).mod(.002f,.1f,.8f,.1f).lfo(SINE,6.5f,0f,0f,.18f,0f).voice(false,0f,.2f,0f,.42f);
        a[114] = new SynthPatch().osc1(SQUARE,.8f,.5f).osc2(SQUARE,.7f,12f,4f,.25f).sub(.4f,SQUARE,-1).flt(LP,2400f,.15f,.4f,.5f,0f).amp(.005f,.3f,.95f,.2f).mod(.01f,.3f,.7f,.2f).lfo(SINE,5.2f,0f,0f,.12f,0f).voice(false,0f,.3f,0f,.42f);
        a[115] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.5f,0f,0f,.5f).fm(2.2f,.95f).flt(LP,6500f,.05f,.4f,.6f,0f).amp(.002f,.9f,.25f,.5f).mod(.001f,.25f,0f,.3f).voice(false,0f,.4f,0f,.55f);
        a[116] = new SynthPatch().osc1(SINE,.9f,.5f).osc2(SINE,.6f,24f,0f,.5f).fm(.6f,1f).flt(LP,5000f,.05f,.2f,.6f,0f).amp(.003f,1.4f,0f,1f).mod(.001f,.3f,0f,.4f).voice(false,0f,.3f,0f,.55f);
        a[117] = new SynthPatch().osc1(SQUARE,.6f,.12f).osc2(SAW,.4f,12f,0f,.5f).flt(LP,4800f,.3f,1.4f,.6f,0f).amp(.002f,.35f,.2f,.2f).mod(.001f,.18f,0f,.15f).voice(false,0f,.6f,0f,.55f);
        a[118] = new SynthPatch().osc1(SAW,.7f,.5f).osc2(TRI,.5f,12f,5f,.5f).flt(LP,3800f,.1f,.6f,.5f,0f).amp(.004f,.8f,.35f,.5f).mod(.002f,.4f,.2f,.4f).voice(false,0f,.4f,0f,.5f);
        a[119] = new SynthPatch().osc1(SINE,.9f,.5f).osc2(SINE,.5f,12f,7f,.5f).fm(.4f,.8f).noise(.02f).flt(LP,3500f,.05f,.3f,.6f,0f).amp(.002f,1.2f,.15f,.9f).mod(.001f,.5f,0f,.5f).voice(false,0f,.3f,0f,.5f);
        a[120] = new SynthPatch().osc1(SINE,1f,.5f).osc2(SINE,.7f,19f,0f,.5f).fm(1.6f,1f).flt(LP,9000f,.05f,.2f,.6f,0f).amp(.001f,1.8f,0f,1.6f).mod(.001f,.6f,0f,.6f).voice(false,0f,.2f,0f,.5f);
        a[121] = new SynthPatch().osc1(SAW,.6f,.5f).osc2(TRI,.7f,12f,6f,.5f).noise(.06f).uni(3,12f,.8f).flt(BP,1200f,.3f,.4f,.4f,0f).amp(.6f,1f,.85f,1.4f).mod(.6f,1f,.6f,1f).lfo(SINE,.3f,0f,.2f,0f,0f).voice(false,0f,.2f,0f,.6f);
        a[122] = new SynthPatch().osc1(SAW,.8f,.5f).osc2(SAW,.7f,7f,10f,.5f).uni(5,18f,1f).flt(LP,1500f,.2f,.8f,.4f,0f).amp(1.2f,1.5f,.85f,2f).mod(1.4f,1.5f,.5f,1.8f).lfo(SINE,.15f,0f,.4f,0f,0f).voice(false,0f,.2f,0f,.45f);
        a[123] = new SynthPatch().osc1(TRI,.8f,.5f).osc2(SINE,.6f,-5f,8f,.5f).noise(.08f).uni(3,9f,1f).flt(LP,1100f,.15f,.3f,.3f,0f).amp(1.8f,2f,.9f,2.5f).mod(1f,2f,.6f,2f).lfo(TRI,.08f,0f,.3f,.1f,0f).voice(false,0f,.1f,0f,.55f);
        a[124] = new SynthPatch().osc1(SAW,.9f,.5f).osc2(SAW,.8f,0f,7f,.5f).sub(.2f,SINE,-1).uni(5,14f,1f).flt(LP,2800f,.12f,.4f,.5f,0f).amp(.35f,1f,.9f,1.2f).mod(.4f,1f,.7f,1f).lfo(SINE,5.4f,.04f,0f,0f,.6f).voice(false,0f,.2f,0f,.42f);
        a[125] = new SynthPatch().osc1(SAW,.8f,.5f).osc2(SQUARE,.5f,-12f,0f,.5f).sub(.5f,SINE,-2).flt(LP,700f,.2f,.2f,.3f,0f).amp(1.5f,2f,1f,2.5f).mod(1f,2f,.8f,2f).lfo(SINE,.12f,0f,.25f,0f,0f).voice(false,0f,.1f,0f,.5f);
        a[126] = new SynthPatch().osc1(TRI,.8f,.5f).osc2(SINE,.5f,12f,4f,.5f).uni(3,10f,.9f).flt(LP,2600f,.1f,.3f,.5f,0f).amp(.9f,1.5f,.85f,2f).mod(.8f,1.4f,.6f,1.6f).lfo(SINE,.25f,0f,.15f,0f,0f).voice(false,0f,.2f,0f,.55f);
        a[127] = new SynthPatch().osc1(SINE,.8f,.5f).osc2(SINE,.6f,12f,9f,.5f).fm(.5f,.2f).uni(3,8f,1f).flt(LP,4200f,.08f,.3f,.5f,0f).amp(1f,1.5f,.9f,2.2f).mod(1f,1.5f,.7f,2f).lfo(SINE,.2f,0f,0f,.08f,0f).voice(false,0f,.2f,0f,.5f);
        vst(a);
        // raw: no filter drive or ducking on any factory sound; the user adds their own
        for (SynthPatch p : a) if (p != null) { p.drive = 0; p.sidechain = 0; }
        return a;
    }
}
