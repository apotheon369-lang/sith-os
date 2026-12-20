package com.sith.os;

/**
 * The reverbs a track can choose besides the classic one. Each kind is one shared room: every track that picks it sends into it,
 * so ten tracks in the crypt cost as much as one. A room nobody plays in falls asleep. Pure Java, nothing allocated while it runs.
 */
final class SynthSpace {
    /** Saved by number: add at the end, never reorder. */
    static final String[] NAMES = {"Classic", "Crypt", "Throne hall", "Kyber plate", "Cantina spring", "Force shimmer", "The Void", "Blast door", "Time warp"};
    static final String[] SAYS = {"The smooth room Synthia always had", "Small, dark and stony. Good on drums", "Huge and slow, with a gap before it answers", "Bright and dense. Good on leads and voices", "A boingy metal spring, old and dirty", "An octave rises out of the tail, like light", "Almost endless and very dark. Use a little", "Big, then slammed shut. The 80s drum sound", "The tail plays backwards and swells up"};
    static final int CRYPT = 1, HALL = 2, PLATE = 3, SPRING = 4, SHIMMER = 5, VOID = 6, DOOR = 7, WARP = 8;
    private static final int SR = SynthCore.SR, N = SynthCore.N, SIZE = 8192, M = SIZE - 1;
    private static final float TINY = 1e-20f;
    private static final int[] LINE = {1423, 1777, 2137, 2473, 2819, 3259, 3643, 4001}, AP = {241, 557, 829, 1123};
    /** For each kind: size, seconds to fade, how much top stays, gap before it in samples, wobble in samples, level. */
    private static final float[][] KIND = {null, {.42f, .9f, .22f, 240, 0, 1.45f}, {1.7f, 4.4f, .4f, 1680, 5, .95f}, {.55f, 2.1f, .8f, 60, 3, .7f}, {0, 0, 0, 0, 0, 1.5f}, {1.55f, 4f, .5f, 960, 7, .8f}, {1.93f, 13f, .16f, 1200, 14, .75f}, {.8f, 2.6f, .62f, 0, 0, 1f}, {0, 0, 0, 0, 0, 2.6f}};

    final float[] in = new float[N]; private boolean fed; private int quiet = SR;
    private final int kind; private final float level, keep, wob; private final int gap;
    private final float[][] line, ap = new float[4][2048]; private final float[] low = new float[8], gain = new float[8], out = new float[8], pre; private final int[] len = new int[8]; private int at;
    private float ph, env, peak, gate; private int hold;
    // the spring
    private static final int COILS = 36; private final float[][] coil; private final float[] sLow = new float[2], sHigh = new float[2];
    // the octave above
    private final float[] up; private int upAt; private float upPos, upLow;
    // the backwards taps
    private static final int TAPS = 26; private final int[] tl = new int[TAPS], tr = new int[TAPS]; private final float[] tg = new float[TAPS];

    SynthSpace(int kind) {
        this.kind = kind; float[] k = KIND[kind]; level = k[5]; keep = k[2]; gap = (int) k[3]; wob = k[4]; boolean net = k[0] > 0;
        line = net ? new float[8][SIZE] : kind == SPRING ? new float[2][SIZE] : new float[0][]; coil = kind == SPRING ? new float[2][COILS * 2] : null; up = kind == SHIMMER ? new float[SIZE] : null; pre = new float[kind == WARP ? 32768 : SIZE];
        if (net) for (int i = 0; i < 8; i++) { len[i] = (int) (LINE[i] * k[0]) | 1; gain[i] = (float) Math.pow(10, -3.0 * len[i] / SR / k[1]); }
        if (kind == WARP) { java.util.Random r = new java.util.Random(66); float sum = 0; for (int i = 0; i < TAPS; i++) { float p = (i + 1f) / TAPS; tg[i] = p * p * (i % 2 == 0 ? 1 : -1); sum += tg[i] * tg[i]; tl[i] = (int) (1200 + p * 25500 + r.nextInt(700)); tr[i] = (int) (1200 + p * 25500 + r.nextInt(700)); } for (int i = 0; i < TAPS; i++) tg[i] /= (float) Math.sqrt(sum); }
    }
    /** Something was added to in. */
    void feed() { fed = true; }

    /** Plays the room into the mix and returns how loud it was. */
    float run(float[] ml, float[] mr, float lv) {
        if (!fed && quiet >= SR) return 0; float heard = 0, pk = 0; lv *= level;
        if (kind == DOOR) {
            // open while something hits, shut a moment later
            float p = 0; for (int i = 0; i < N; i++) p = Math.max(p, Math.abs(in[i])); peak = Math.max(p, peak * .9996f); if (p > 1e-4f && p > peak * .4f) hold = (int) (SR * .24f); else if (hold > 0) hold -= N;
        }
        ph += .31f * N / SR; if (ph >= 1) ph -= 1;
        for (int i = 0; i < N; i++) {
            float x = in[i] + TINY, a, b; in[i] = 0;
            if (kind == WARP) { pre[at & 32767] = diffuse(x, 4); a = b = 0; for (int t = 0; t < TAPS; t++) { a += pre[at - tl[t] & 32767] * tg[t]; b += pre[at - tr[t] & 32767] * tg[t]; } at = at + 1 & 0xFFFFFF; }
            else if (kind == SPRING) { x = diffuse(x, 1); a = spring(0, x, 1933, .62f); b = spring(1, x, 2311, .6f); at = at + 1 & 0xFFFFFF; }
            else {
                pre[at & M] = x; x = pre[at - gap & M]; if (up != null) x += octave() * .5f; x = diffuse(x, kind == PLATE || kind == DOOR || kind == VOID ? 4 : 2); float sum = 0;
                for (int j = 0; j < 8; j++) {
                    float d; if (wob > 0 && j < 4) { float p = at - len[j] - wob * (1 + SynthCore.sin((ph + j * .25f) % 1)) + SIZE * 4; int k = (int) p; float f = p - k; d = line[j][k & M] * (1 - f) + line[j][k + 1 & M] * f; } else d = line[j][at - len[j] & M];
                    low[j] += (d - low[j]) * keep; out[j] = low[j] * gain[j]; sum += out[j];
                }
                sum *= .25f; for (int j = 0; j < 8; j++) line[j][at & M] = out[j] - sum + ((j & 1) == 0 ? x : -x) + TINY; at = at + 1 & 0xFFFFFF;
                a = out[0] - out[2] + out[4] - out[6]; b = out[1] - out[3] + out[5] - out[7]; if (up != null) up[upAt & M] = Math.max(-2, Math.min(2, (a + b) * .3f));
                if (kind == DOOR) { gate += ((hold > 0 ? 1 : 0) - gate) * (hold > 0 ? .01f : .0022f); a *= gate; b *= gate; }
            }
            pk = Math.max(pk, Math.abs(a) + Math.abs(b)); a *= lv; b *= lv; ml[i] += a; mr[i] += b; heard = Math.max(heard, Math.abs(a) + Math.abs(b));
        }
        quiet = fed || pk > 1e-5f || hold > 0 ? 0 : quiet + N; fed = false; return heard;
    }
    private float diffuse(float x, int n) { for (int a = 0; a < n; a++) { float[] b = ap[a]; float d = b[at - AP[a] & 2047], w = x + .62f * d; b[at & 2047] = w; x = d - .62f * w; } return x; }
    /** A delay whose highs lag behind its lows, fed back on itself: the chirp of a spring. */
    private float spring(int s, float x, int by, float fb) {
        float d = line[s][at - by & M], v = x + d * fb; float[] z = coil[s]; int o = (at & 1) * COILS;
        for (int c = 0; c < COILS; c++) { float y = z[o + c] - .62f * v; z[o + c] = v + .62f * y + TINY; v = y; }
        sLow[s] += (v - sLow[s]) * .42f; sHigh[s] += (sLow[s] - sHigh[s]) * .016f; line[s][at & M] = sLow[s] - sHigh[s]; return d;
    }
    /** What came out a moment ago, read twice as fast by two heads that take turns. */
    private float octave() {
        upAt = at; upPos += 1; if (upPos >= 4096) upPos -= 4096; float a = upPos, b = a >= 2048 ? a - 2048 : a + 2048, ga = 1 - Math.abs(a / 2048 - 1), gb = 1 - ga;
        float v = up[(int) (upAt - 4097 + a) & M] * ga + up[(int) (upAt - 4097 + b) & M] * gb; upLow += (v - upLow) * .3f; return upLow;
    }
}
