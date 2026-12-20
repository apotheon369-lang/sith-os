package com.sith.os;

/**
 * The ten instruments with an engine of their own. One object is what one note needs; its sound then goes through the same filter,
 * envelopes and effects as every other synth. Four knobs each, kept in the patch as m1 to m4. Pure Java, nothing allocated while it plays.
 */
final class SynthVst {
    static final int KYBER = 1, HOLOCRON = 2, SARLACC = 3, SANDSTORM = 4, NIGHTSISTER = 5, TONES = 6;
    /** 0 is the classic synth. Saved by number: add at the end. */
    static final String[] NAMES = {"Classic", "Kyber", "Holocron", "Sarlacc", "Sandstorm", "Nightsister", SynthToneBeskar.NAME, SynthToneDroid.NAME, SynthToneCantina.NAME, SynthToneThrone.NAME, SynthToneDeathStar.NAME};
    static final String[] SAYS = {"", "One wave that melts into the next", "Glass, bells and cold metal keys", "A growling throat for basses", "Real plucked and bowed strings", "A choir of ghosts", SynthToneBeskar.SAYS, SynthToneDroid.SAYS, SynthToneCantina.SAYS, SynthToneThrone.SAYS, SynthToneDeathStar.SAYS};
    static final String[][] KNOBS = {null, {"Morph", "Split", "Drift", "Edge"}, {"Ratio", "Glass", "Strike", "Halo"}, {"Vowel", "Growl", "Teeth", "Size"}, {"Pluck", "Wood", "Sand", "Ring"}, {"Veil", "Coven", "Breath", "Hollow"}, SynthToneBeskar.KNOBS, SynthToneDroid.KNOBS, SynthToneCantina.KNOBS, SynthToneThrone.KNOBS, SynthToneDeathStar.KNOBS};
    static final String[][] TELLS = {null, {"sine to triangle, saw, square and crystal", "adds a layer an octave up", "three crystals drifting apart", "a sharp edge that sings"}, {"how far apart the two tones stand", "soft to shattering", "how hard the start hits", "a wide shine above it"}, {"oo, oh, ah, eh, ee", "how far the throat moves", "bites and roars", "small creature to giant"}, {"soft thumb to sharp nail", "the box around the strings", "sand on the strings, like a bow", "how long it rings"}, {"dark to bright", "one voice to a crowd", "air between the voices", "only every second tone, like a flute in a cave"}, SynthToneBeskar.TELLS, SynthToneDroid.TELLS, SynthToneCantina.TELLS, SynthToneThrone.TELLS, SynthToneDeathStar.TELLS};
    private static final float TINY = 1e-20f; private static final int LONG = 4096, MASK = LONG - 1;
    private static final float[] RATIO = {.5f, 1, 1.5f, 2, 3, 3.5f, 5, 7, 11};
    private static final float[][] VOWEL = {{310, 820, 2200}, {480, 880, 2400}, {760, 1180, 2500}, {470, 1850, 2500}, {280, 2200, 2950}};

    float l, r; private int kind, seed, at, burst; private float f, f1, f2, f3, a, b, c, d, g0, g1, g2, dc, dcr, soft, lastL, lastR, bowL, rest, loop, lenL, lenR, t;
    private final float[] ph = new float[6], z = new float[12], sl = new float[LONG], sr = new float[LONG], amp = new float[7], fg = new float[3]; private float w1, w2;

    /** The five newer instruments, each in a file of its own. */
    private final SynthTone[] tones = {new SynthToneBeskar(), new SynthToneDroid(), new SynthToneCantina(), new SynthToneThrone(), new SynthToneDeathStar()}; private SynthTone tone;

    void start(SynthPatch p, int no, float vel) { kind = p.engine; tone = kind >= TONES ? tones[Math.min(tones.length - 1, kind - TONES)] : null; if (tone != null) { l = r = 0; tone.start(p, no, vel); return; } seed = 7919 * (no + 1) | 1; l = r = dc = dcr = soft = lastL = lastR = bowL = t = 0; for (int i = 0; i < 6; i++) ph[i] = kind == NIGHTSISTER || kind == KYBER ? (i * .381966f + no * .137f) % 1 : 0; java.util.Arrays.fill(z, 0); if (kind == SANDSTORM) { java.util.Arrays.fill(sl, 0); java.util.Arrays.fill(sr, 0); at = 0; } hit(p, vel); }
    /** A new note on the same voice. */
    void hit(SynthPatch p, float vel) { if (tone != null) { tone.hit(p, vel); return; } burst = -1; w1 = vel; }
    private float noise() { seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5; return seed * 4.6566e-10f; }

    /** What stays the same for sixteen samples. f: turns a sample; env: the sound's second envelope; lfo and bend come from the voice. */
    void chunk(SynthPatch p, float f, float env, float lfo, float bend, float rate) {
        if (tone != null) { tone.chunk(p, Math.min(.2f, f), env, lfo, Math.max(0, Math.min(1, bend)), rate); return; }
        this.f = Math.min(.2f, f); t += SynthCore.N; a = Math.max(0, Math.min(1, p.m1 + bend * .5f)); b = p.m2; c = p.m3; d = p.m4;
        switch (kind) {
            case KYBER: { float q = Math.max(0, Math.min(3.999f, a * 4)); w2 = q; float o = c * c * .018f; f1 = this.f * (1 + o); f2 = this.f * (1 - o * .83f); g0 = d * (.35f + .65f * env); g1 = 1 / (float) Math.sqrt(1 + 2 * c + b * b * .6f); break; }
            case HOLOCRON: { int q = Math.min(RATIO.length - 1, (int) (a * RATIO.length)); f1 = this.f * RATIO[q]; float top = Math.max(0, Math.min(1, (.46f - f1 - this.f) * 6)); g0 = (b * b * .9f + c * env * env * .9f) * top; g1 = d * .5f; f2 = this.f * (1 + d * .0035f); f3 = this.f * 2 * (1 - d * .003f); break; }
            case SARLACC: {
                float v = Math.max(0, Math.min(3.999f, (a + b * .45f * lfo + b * .5f * (env - .3f)) * 4)), big = (float) Math.pow(2, .8f - 1.6f * d); int q = (int) v; float u = v - q;
                for (int i = 0; i < 3; i++) fg[i] = (float) Math.tan(Math.PI * Math.min(.4f, (VOWEL[q][i] + (VOWEL[Math.min(4, q + 1)][i] - VOWEL[q][i]) * u) * big / rate)); g0 = 1 + c * 9; g1 = 1 / (1 + c * 1.7f); f1 = this.f * 1.006f; break; }
            case SANDSTORM: {
                float period = 1 / Math.max(.0003f, this.f), sec = .6f * (float) Math.pow(22, d); soft = .4f - .36f * Math.min(1, a * .7f + .3f * d); loop = (float) Math.pow(10, -3 * period / (sec * rate)); lenL = Math.max(3, Math.min(LONG - 4, period - soft)); lenR = Math.max(3, Math.min(LONG - 4, period * 1.0007f - soft));
                if (burst < 0) burst = (int) period + 1; g0 = .08f + .9f * a * a; g1 = c * c * (.12f + .2f * env); f1 = (float) Math.tan(Math.PI * 190 / rate); f2 = (float) Math.tan(Math.PI * 410 / rate); break; }
            default: {
                float sum = 0, s = .3f + .62f * a; for (int i = 1; i < 7; i++) { float q = (float) Math.pow(s, i - 1) * ((i & 1) == 0 ? 1 - d : 1) * Math.max(0, Math.min(1, (.45f - this.f * i) * 10)); q *= 1 + .35f * SynthCore.sin((t / rate * (.17f + .07f * i) + i * .3f) % 1); amp[i] = q; sum += q * q; } for (int i = 1; i < 7; i++) amp[i] *= 1 / (float) Math.sqrt(sum + .01f);
                float o = b * .011f, v = .0025f * b; f1 = this.f * (1 + o + v * SynthCore.sin(t / rate * 4.7f % 1)); f2 = this.f * (1 - o * .9f + v * SynthCore.sin((t / rate * 5.3f + .4f) % 1)); g0 = b * .8f; g1 = c * .9f; g2 = 1 / (float) Math.sqrt(1 + 2 * g0 * g0); f3 = (float) Math.tan(Math.PI * Math.min(9000, 900 + 2600 * a) / rate); }
        }
    }
    private static float turn(float p) { return p >= 1 ? p - 1 : p; }
    private static float wrap(float p) { p -= (float) Math.floor(p); return p >= 1 ? 0 : p; }

    void next() {
        if (tone != null) { tone.next(); l = tone.l; r = tone.r; return; }
        switch (kind) {
            case KYBER: {
                float m = crystal(ph[0], f), x = m, y = m; if (c > .002f) { float p = crystal(ph[1], f1), q = crystal(ph[2], f2); x += p * 1.2f * c + q * .3f * c; y += q * 1.2f * c + p * .3f * c; }
                if (b > .002f) { float u = crystal(ph[3], Math.min(.4f, f * 2)) * b * .7f; x += u; y += u; } ph[0] = turn(ph[0] + f); ph[1] = turn(ph[1] + f1); ph[2] = turn(ph[2] + f2); ph[3] = turn(ph[3] + Math.min(.4f, f * 2.003f)); l = x * g1; r = y * g1; return; }
            case HOLOCRON: {
                float m = SynthCore.sin(ph[0]), x = SynthCore.sin(wrap(ph[1] + m * g0)), y = SynthCore.sin(wrap(ph[2] + m * g0)), u = SynthCore.sin(wrap(ph[3] + m * g0 * .5f)) * g1; l = x * .75f + u + y * .15f; r = y * .75f - u * .6f + x * .15f;
                ph[0] = turn(ph[0] + f1); ph[1] = turn(ph[1] + f); ph[2] = turn(ph[2] + f2); ph[3] = turn(ph[3] + Math.min(.45f, f3)); return; }
            case SARLACC: {
                float s = SynthCore.wave(SynthPatch.SAW, ph[0], f, .5f), q = SynthCore.wave(SynthPatch.SQUARE, ph[1], f1, .35f), x = (s * .7f + q * .4f) * g0; x = x / (1 + Math.abs(x)) * (1 + c * .5f); float o = 0, e = 0;
                for (int i = 0; i < 3; i++) { float g = fg[i], k = .16f, a1 = 1 / (1 + g * (g + k)), v1 = a1 * (z[i * 2] + g * (x + TINY - z[i * 2 + 1])), v2 = z[i * 2 + 1] + g * v1; z[i * 2] = 2 * v1 - z[i * 2]; z[i * 2 + 1] = 2 * v2 - z[i * 2 + 1]; float v = v1 * (i == 0 ? .34f : i == 1 ? .27f : .17f); o += v; e += i == 1 ? -v : v; }
                float low = SynthCore.sin(ph[0]) * .75f + x * .12f; l = low + o * .85f + e * .15f; r = low + o * .85f - e * .15f; ph[0] = turn(ph[0] + f); ph[1] = turn(ph[1] + f1); return; }
            case SANDSTORM: {
                float in = 0, jn = 0; if (burst > 0) { burst--; float n = noise(); bowL += (n - bowL) * g0; in = jn = bowL * (.55f + .45f * w1) * (1.9f - .9f * a); } if (g1 > 1e-5f) { float n = noise(); rest += (n - rest) * .25f; in += rest * g1; jn += rest * g1; }
                float x = read(sl, lenL), y = read(sr, lenR), u = x * (1 - soft) + lastL * soft, v = y * (1 - soft) + lastR * soft; lastL = x; lastR = y; sl[at] = clip(u * loop + in) + TINY; sr[at] = clip(v * loop + jn) + TINY; at = at + 1 & MASK;
                dc += (u - dc) * .0012f; dcr += (v - dcr) * .0012f; u -= dc; v -= dcr; if (b > .01f) { float m = (u + v) * .5f, w = body(0, f1, m) + body(2, f2, m) * .8f; u += w * b; v += w * b; } l = u * 1.5f; r = v * 1.5f; return; }
            default: {
                float m = choir(ph[0]), x = m, y = m; if (g0 > .002f) { float p = choir(ph[1]) * g0, q = choir(ph[2]) * g0; x += p * 1.3f; y += q * 1.3f; } x *= g2; y *= g2;
                if (g1 > .002f) { float k = .5f, a1 = 1 / (1 + f3 * (f3 + k)), v1 = a1 * (z[0] + f3 * (noise() + TINY - z[1])), v2 = z[1] + f3 * v1; z[0] = 2 * v1 - z[0]; z[1] = 2 * v2 - z[1]; float n = v1 * g1 * (.55f + .45f * m); x += n; y += n * .8f; }
                ph[0] = turn(ph[0] + f); ph[1] = turn(ph[1] + f1); ph[2] = turn(ph[2] + f2); l = x * .85f; r = y * .85f; }
        }
    }
    private static float clip(float x) { return x > 2 ? 2 : x < -2 ? -2 : x; }
    private float read(float[] s, float by) { float p = at - by + LONG; int k = (int) p; float u = p - k; return s[k & MASK] * (1 - u) + s[k + 1 & MASK] * u; }
    private float body(int o, float g, float x) { float k = .22f, a1 = 1 / (1 + g * (g + k)), v1 = a1 * (z[o] + g * (x - z[o + 1])), v2 = z[o + 1] + g * v1; z[o] = 2 * v1 - z[o]; z[o + 1] = 2 * v2 - z[o + 1]; return v1 * k * 1.6f; }
    private float choir(float p) { float x = 0; for (int i = 1; i < 7; i++) if (amp[i] > .004f) x += SynthCore.sin(wrap(p * i)) * amp[i]; return x; }
    private static float one(int k, float p, float d) { return k < 4 ? k == 3 ? SynthCore.wave(SynthPatch.SQUARE, p, d, .5f) * .8f : SynthCore.wave(k, p, d, .5f) : SynthCore.sin(wrap(p + .22f * SynthCore.sin(wrap(p * 3)) + .1f * SynthCore.sin(wrap(p * 7)))); }
    private float crystal(float p, float d) {
        int k = (int) w2; float u = w2 - k, x = one(k, p, d); if (u > .003f) x += (one(k + 1, p, d) - x) * u;
        if (g0 > .003f) x += SynthCore.sin(wrap(p * (2 + 7 * g0 * Math.max(0, 1 - d * 14)))) * (1 - p) * Math.min(1, p * 24) * g0 * .9f; return x;
    }
}
