package com.sith.os;

import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Synthia's song: up to 32 tracks, each with its own sound, name, notes in 8 patterns of up to 4 bars, effects, EQ,
 * channel in the mixer and row in the arrangement. Plus the master.
 * Plain data: the UI writes while the engine reads, so arrays are fixed and never replaced.
 * Units: bpm 40-240; swing 0-0.6 (how late every second 16th falls, as a part of a 16th);
 * gain linear 0-2 (1 = unity); pan -1 left to 1 right; send (reverb) and delay 0-1;
 * master low, mid, high in dB (-12 to 12), drive 0-1, glue 0-1 (bus compression), width 0-2 (1 = as is),
 * ceiling in dBFS (-12 to 0).
 * Every step keeps a playable note and length even while off, so turning a step on sounds in key.
 */
final class SynthSong {
    /** The twelve parts a beat is written for; src of a track is one of them, or CLIP for an audio file. */
    static final int TRACKS = 12, PATTERNS = 8, STEPS = 64, MAX = 32, EXTRA = 3;
    static final int KICK = 0, SNARE = 1, CLAP = 2, HAT = 3, OPEN = 4, PERC = 5, BOOM = 6, FX = 7,
            BASS = 8, LEAD = 9, CHORDS = 10, PAD = 11, CLIP = 12;
    static final String[] PART = {"Kick", "Snare", "Clap", "Hat", "Open hat", "Perc", "808", "FX", "Bass", "Lead", "Keys", "Pad", "Audio"};
    static final String[] NOTES = {"C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"};
    static final int[] DEF_NOTE = {60, 60, 60, 60, 60, 60, 60, 60, 36, 72, 60, 60};
    static final int[] DEF_LEN = {1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 4, 8};
    static final float[] DEF_GAIN = {.9f, .75f, .6f, .5f, .45f, .55f, .8f, .5f, .8f, .6f, .5f, .45f};
    static final float[] DEF_PAN = {0, 0, .05f, .18f, .22f, -.25f, 0, 0, 0, .08f, -.12f, 0};
    static final float[] DEF_SEND = new float[12];
    static final float[] DEF_DELAY = new float[12];
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    // ---------------------------------------------------------------- tracks

    /** Tracks in use, in the order they are shown. Everything else is kept by a track's number, which never changes. */
    final int[] order = new int[MAX]; volatile int count;
    final int[] src = new int[MAX], color = new int[MAX];
    /** Drums: a built-in kit of their own, or -1 for the song's. Synths: the factory sound, unless own has one. */
    final int[] kitOf = new int[MAX], patch = new int[MAX];
    final SynthPatch[] own = new SynthPatch[MAX];
    /** An audio track's sound file, or the user's kit a drum track takes its sound from. */
    final String[] file = new String[MAX], name = new String[MAX];
    /** [pattern][track][step]: 0 off, 1-127. */
    final byte[][][] vel = new byte[PATTERNS][MAX][STEPS];
    /** Midi note; 60 is a drum's own pitch. */
    final byte[][][] note = new byte[PATTERNS][MAX][STEPS];
    /** Length in steps, 1-64. */
    final byte[][][] len = new byte[PATTERNS][MAX][STEPS];
    /** Hits per step, 1-4 (hi-hat rolls). */
    final byte[][][] ratchet = new byte[PATTERNS][MAX][STEPS];
    /** Where a drum hit is cut off, in steps; 0 lets it ring out. */
    final byte[][][] cut = new byte[PATTERNS][MAX][STEPS];
    /** Chord on each step of a synth track: 0 for a single note, else its number in Harmony.CHORDS plus 1. */
    final byte[][][] chord = new byte[PATTERNS][MAX][STEPS];
    /** Up to three more notes that start on the same step, at [step * EXTRA + i]; 0 is none. */
    final byte[][][] more = new byte[PATTERNS][MAX][STEPS * EXTRA], moreLen = new byte[PATTERNS][MAX][STEPS * EXTRA];

    boolean drum(int t) { return src[t] < 8; }
    boolean synth(int t) { return src[t] >= 8 && src[t] < CLIP; }
    boolean clip(int t) { return src[t] == CLIP; }
    private boolean used(int t) { for (int i = 0; i < count; i++) if (order[i] == t) return true; return false; }
    /** A new track at the bottom; -1 when all 32 are in use. */
    int add(int part, int sound, String from, String called) {
        int t = 0; while (t < MAX && used(t)) t++; if (t == MAX) return -1;
        blank(t, part); if (part < 8) kitOf[t] = sound; else if (part < CLIP && sound >= 0) patch[t] = sound; file[t] = from; if (!called.isEmpty()) name[t] = called;
        color[t] = count % 12; order[count] = t; count++; return t;
    }
    private void blank(int t, int part) {
        src[t] = part; kitOf[t] = -1; patch[t] = part < 8 || part >= CLIP ? 0 : (part - 8) * 8; own[t] = null; file[t] = ""; name[t] = PART[part]; mute[t] = solo[t] = false;
        for (int p = 0; p < PATTERNS; p++) wipe(p, t); Arrays.fill(arr[t], (byte) 0); still(t); resetStrip(t); eqs[t].flat();
    }
    void drop(int t) { int i = at(t); if (i < 0) return; for (int k = i; k < count - 1; k++) order[k] = order[k + 1]; count--; mute[t] = solo[t] = false; Arrays.fill(arr[t], (byte) 0); still(t); }
    /** Where a track stands, or -1. */
    int at(int t) { for (int i = 0; i < count; i++) if (order[i] == t) return i; return -1; }
    void move(int t, int by) { int i = at(t), j = i + by; if (i < 0 || j < 0 || j >= count) return; order[i] = order[j]; order[j] = t; }
    /** A second track just like this one, right under it. */
    int copy(int t) {
        int n = add(src[t], -1, file[t], ""); if (n < 0) return n; kitOf[n] = kitOf[t]; patch[n] = patch[t]; own[n] = own[t] == null ? null : own[t].copy(); name[n] = fresh(name[t]);
        for (int p = 0; p < PATTERNS; p++) for (byte[][][] a : all()) System.arraycopy(a[p][t], 0, a[p][n], 0, a[p][t].length);
        System.arraycopy(arr[t], 0, arr[n], 0, MAX_BARS); for (int k = 0; k < KNOBS; k++) knobTo(n, k, knobAt(t, k)); space[n] = space[t]; eqs[n].from(eqs[t]); mute[n] = mute[t]; System.arraycopy(lines[t], 0, lines[n], 0, KNOBS);
        for (int i = count - 1; i > at(t) + 1; i--) { order[i] = order[i - 1]; order[i - 1] = n; } return n;
    }
    /** A name no other track has. */
    String fresh(String n) { String base = n.replaceFirst(" \\d+$", ""), x = n; for (int i = 2; named(x); i++) x = base + " " + i; return x; }
    private boolean named(String n) { for (int i = 0; i < count; i++) if (name[order[i]].equalsIgnoreCase(n)) return true; return false; }
    /** The first track that plays a part of a beat, made when there is none; -1 when the song is full. */
    int role(int part) { for (int i = 0; i < count; i++) if (src[order[i]] == part) return order[i]; return add(part, -1, "", ""); }
    private int has(int part) { for (int i = 0; i < count; i++) if (src[order[i]] == part) return order[i]; return -1; }
    private byte[][][][] all() { return new byte[][][][]{note, len, ratchet, cut, chord, more, moreLen, vel}; }

    // ---------------------------------------------------------------- mix

    /** The key: 0-11 and a number in Harmony.SCALES. */
    volatile int root = 0, scale = 1;
    /** One of the user's own kits, or empty for the built-in kit. */
    volatile String userKit = "";
    static final int BANDS = 20, SOME = 8;
    /** A parametric EQ: type 0 bell, 1 low shelf, 2 high shelf, 3 low cut, 4 high cut; Hz, dB, Q. */
    static final class Eqs {
        final int[] type; final float[] f, g, q; volatile int n;
        Eqs(int most) { type = new int[most]; f = new float[most]; g = new float[most]; q = new float[most]; flat(); }
        void flat() { float[] h = type.length > SOME ? new float[]{80, 250, 1000, 4000, 10000} : new float[]{100, 400, 2500, 9000}; int m = h.length; for (int i = 0; i < type.length; i++) { type[i] = i == 0 ? 1 : i == m - 1 ? 2 : 0; f[i] = i < m ? h[i] : 1000; g[i] = 0; q[i] = i == 0 || i == m - 1 ? .7f : 1; } n = m; }
        void from(Eqs o) { for (int i = 0; i < type.length; i++) { type[i] = o.type[i]; f[i] = o.f[i]; g[i] = o.g[i]; q[i] = o.q[i]; } n = o.n; }
        boolean works() { for (int i = 0; i < n; i++) if (type[i] > 2 || Math.abs(g[i]) >= .05f) return true; return false; }
        void remove(int b) { for (int i = b; i < n - 1; i++) { type[i] = type[i + 1]; f[i] = f[i + 1]; g[i] = g[i + 1]; q[i] = q[i + 1]; } if (n > 0) n--; }
        /** A new band goes into the widest gap. Returns it, or -1 when full. */
        int add() {
            if (n >= type.length) return -1; float[] h = Arrays.copyOf(f, n + 2); h[n] = 20; h[n + 1] = 20000; Arrays.sort(h); float best = 0, at = 1000; for (int i = 1; i < h.length; i++) if (h[i] / h[i - 1] > best) { best = h[i] / h[i - 1]; at = (float) Math.sqrt(h[i] * h[i - 1]); }
            type[n] = 0; f[n] = at; g[n] = 0; q[n] = 1; return n++;
        }
        JSONArray json() throws JSONException { JSONArray a = new JSONArray(); for (int i = 0; i < n; i++) a.put(new JSONArray().put(type[i]).put(r3(f[i])).put(r3(g[i])).put(r3(q[i]))); return a; }
        void read(JSONArray a) { if (a == null) return; int m = clamp(a.length(), 0, type.length); for (int i = 0; i < m; i++) { JSONArray b = a.optJSONArray(i); if (b == null) continue; type[i] = clamp(b.optInt(0), 0, 4); f[i] = num(b.optDouble(1), 20, 20000, 1000); g[i] = num(b.optDouble(2), -18, 18, 0); q[i] = num(b.optDouble(3), .2f, 12, 1); } n = m; }
    }
    final Eqs eq = new Eqs(BANDS); final Eqs[] eqs = new Eqs[MAX]; { for (int i = 0; i < MAX; i++) eqs[i] = new Eqs(SOME); }
    volatile float chorus = 0, phaser = 0;
    volatile int bars = 1;
    volatile float bpm = 120, swing = 0;
    volatile int kit = 0;
    final float[] gain = new float[MAX], pan = new float[MAX], send = new float[MAX], delay = new float[MAX];
    final boolean[] mute = new boolean[MAX], solo = new boolean[MAX];
    /** How loud the reverb and the echo come back, and the master fader. */
    volatile float reverbLevel = 1, echoLevel = 1, out = 1;
    /** A strip of effects for each track and one on top of them all. */
    static final int STRIPS = MAX + 1, ALL = MAX;
    static final int LEVEL = 0, PLACE = 1, PITCH = 2, LENGTH = 3, LOWCUT = 4, HIGHCUT = 5, BITE = 6, DIRT = 7, CRUSH = 8, SWIRL = 9, ROOM = 10, ECHO = 11, SQUEEZE = 12, PUMP = 13, WIDE = 14, CHOP = 15, PULSE = 16, KESSEL = 17, HYPER = 18, CARBON = 19, SABER = 20,
            DRY = 21, REVLOW = 22, REVHIGH = 23, MUSTAFAR = 24, EDGE = 25, STAR = 26, DUST = 27, POD = 28, ORDER = 29, BACTA = 30, HOLO = 31, PUNCH = 32, CHOKE = 33, SPEECH = 34, DROID = 35,
            TIE = 36, TRACTOR = 37, BOWCASTER = 38, BLASTER = 39, KRAYT = 40, CLOAK = 41, GHOST = 42, PROBE = 43, KNOBS = 44;
    /** Which reverb each track plays in, a number in SynthSpace.NAMES; 0 is the classic one. */
    final int[] space = new int[MAX];
    static final float[] USUAL = {1, 0, .5f, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    /** [strip][knob], 0 to 1, but LEVEL is a factor and PLACE runs from -1 to 1. Those two, ROOM and ECHO of a track live in gain, pan, send and delay. */
    final float[][] fx = new float[STRIPS][]; { for (int i = 0; i < STRIPS; i++) fx[i] = USUAL.clone(); }
    private float[] home(int strip, int k) { return strip >= MAX ? null : k == LEVEL ? gain : k == PLACE ? pan : k == ROOM ? send : k == ECHO ? delay : null; }
    private float usual(int strip, int k) { int r = strip >= MAX ? CLIP : src[strip]; if (r >= CLIP) return k == LEVEL && strip < MAX ? .8f : USUAL[k]; return k == LEVEL ? DEF_GAIN[r] : k == PLACE ? DEF_PAN[r] : k == ROOM ? DEF_SEND[r] : k == ECHO ? DEF_DELAY[r] : USUAL[k]; }
    static float turn(int k, float v) { return k == LEVEL ? v / 1.5f : k == PLACE ? (v + 1) / 2 : v; }
    private float knobAt(int strip, int k) { float[] a = home(strip, k); return a != null ? a[strip] : fx[strip][k]; }
    private void knobTo(int strip, int k, float v) { float[] a = home(strip, k); if (a != null) a[strip] = v; else fx[strip][k] = v; }
    /** A knob as a turn from 0 to 1. */
    float knob(int strip, int k) { return Math.min(1, turn(k, knobAt(strip, k))); }
    void knob(int strip, int k, float t) { knobTo(strip, k, k == LEVEL ? t * 1.5f : k == PLACE ? t * 2 - 1 : t); }
    float knobHome(int strip, int k) { return turn(k, usual(strip, k)); }
    /** Seconds the reverbs in use need to fade after the last bar, 0 when the usual time will do. */
    int ring() { int n = 0; for (int i = 0; i < count; i++) { int t = order[i]; if (space[t] > 0 && (knob(t, ROOM) > .01f || knob(ALL, ROOM) > .01f || lines[t][ROOM] != null || lines[ALL][ROOM] != null)) n = Math.max(n, space[t] == 6 ? 10 : space[t] == 2 || space[t] == 5 ? 6 : 0); } return n; }
    void resetStrip(int strip) { for (int k = 0; k < KNOBS; k++) knobTo(strip, k, usual(strip, k)); if (strip < MAX) space[strip] = 0; }
    /** How many effects of this strip are in use; level, place, reverb and echo of a track don't count. */
    int effects(int strip) { int n = 0; for (int k = 0; k < KNOBS; k++) if (home(strip, k) == null && Math.abs(fx[strip][k] - USUAL[k]) > .005f) n++; return n; }
    boolean touched(int strip) { return effects(strip) > 0 || strip < MAX && eqs[strip].works(); }
    /** Curves: how a strip's knob moves through the arrangement, [strip][knob], or null. They rule while the song plays, and LEVEL's works on top of the fader, where 2/3 is as is. */
    final SynthLine[][] lines = new SynthLine[STRIPS][KNOBS];
    boolean moves(int strip) { for (SynthLine l : lines[strip]) if (l != null) return true; return false; }
    /** Where a knob's curve starts from when there is none yet. */
    float rest(int strip, int k) { return k == LEVEL ? 2 / 3f : knob(strip, k); }
    /** Every knob of a strip as the engine uses it, at a step of the arrangement. */
    void knobsAt(int strip, double step, float[] to) {
        for (int k = 0; k < KNOBS; k++) { float a = knobAt(strip, k); SynthLine l = lines[strip][k]; if (l != null) { float v = l.at(step); a = k == LEVEL ? a * v * 1.5f : k == PLACE ? v * 2 - 1 : v; } to[k] = a; }
    }
    void still(int strip) { Arrays.fill(lines[strip], null); }
    private JSONObject linesJson(int strip) throws JSONException { JSONObject o = new JSONObject(); for (int k = 0; k < KNOBS; k++) if (lines[strip][k] != null) o.put("" + k, lines[strip][k].json()); return o; }
    private void readLines(int strip, JSONObject o) { if (o != null) for (int k = 0; k < KNOBS; k++) lines[strip][k] = SynthLine.from(o.optJSONArray("" + k)); }
    /** Pattern order; empty loops the current pattern. */
    volatile int[] chain = new int[0];
    volatile int current = 0;
    /** The arrangement, [track][bar]: 0 for silence or a pattern's number plus 1. */
    static final int MAX_BARS = 128;
    final byte[][] arr = new byte[MAX][MAX_BARS];
    /** Compressor attack and release as knobs, 0 fast to 1 slow, and the level after it in dB. */
    volatile float attack = .35f, release = .35f, makeup = 0;
    /** Bars shown on the timeline; the song itself ends at the last filled one. */
    volatile int songBars = 16;
    volatile float low = 0, mid = 0, high = 0, drive = 0, glue = 0, width = 1, ceiling = -1;
    /** Name and key of the beat, for display: "Trap", "F# phrygian". Empty when unknown. */
    volatile String style = "", key = "";

    SynthSong() { for (int t = 0; t < MAX; t++) blank(t, 0); for (int r = 0; r < TRACKS; r++) add(r, -1, "", ""); }

    /** Drum kits without the reverb that the older ones have built in. Only new songs start this way: one from before 0.38 sounds as it did. */
    boolean dry;
    static SynthSong fresh() { SynthSong s = new SynthSong(); s.dry = true; s.christen(); return s; }
    /** Calls each synth by its sound instead of Bass, Lead, Keys or Pad. Names the user chose, and all of older songs, stay. */
    void christen() {
        if (!dry) return; java.util.List<String> all = Arrays.asList(SynthPatch.NAMES);
        for (int i = 0; i < count; i++) { int t = order[i]; if (!synth(t) || own[t] != null || !name[t].equals(PART[src[t]]) && !all.contains(name[t])) continue; name[t] = ""; name[t] = fresh(SynthPatch.NAMES[patch[t]]); }
    }

    /** Empties one pattern, leaving playable defaults under every step. */
    void clear(int p) { if (p >= 0 && p < PATTERNS) for (int t = 0; t < MAX; t++) wipe(p, t); }
    void wipe(int p, int t) {
        int r = Math.min(src[t], TRACKS - 1); Arrays.fill(vel[p][t], (byte) 0); Arrays.fill(chord[p][t], (byte) 0); Arrays.fill(cut[p][t], (byte) 0); Arrays.fill(more[p][t], (byte) 0); Arrays.fill(moreLen[p][t], (byte) 1);
        Arrays.fill(note[p][t], (byte) DEF_NOTE[r]); Arrays.fill(len[p][t], (byte) DEF_LEN[r]); Arrays.fill(ratchet[p][t], (byte) 1);
    }

    // ---------------------------------------------------------------- notes, for the piano roll

    /** Note i of a step: 0 is the step's own, then its extras; 0 for none. */
    int pitch(int p, int t, int st, int i) { return vel[p][t][st] <= 0 ? 0 : i == 0 ? note[p][t][st] : more[p][t][st * EXTRA + i - 1]; }
    int length(int p, int t, int st, int i) { return i > 0 ? moreLen[p][t][st * EXTRA + i - 1] : drum(t) ? Math.max(1, cut[p][t][st]) : len[p][t][st]; }
    /** Adds a note and returns its number in the step, or -1 when there is no room. A drum plays one note at a time. */
    int put(int p, int t, int st, int midi, int steps, int ch, int v) {
        steps = clamp(steps, 1, Math.max(1, bars * 16 - st));
        if (vel[p][t][st] <= 0 || drum(t)) { note[p][t][st] = (byte) midi; if (drum(t)) cut[p][t][st] = 0; else len[p][t][st] = (byte) steps; chord[p][t][st] = (byte) (drum(t) ? 0 : ch); ratchet[p][t][st] = 1; for (int i = 0; i < EXTRA; i++) more[p][t][st * EXTRA + i] = 0; vel[p][t][st] = (byte) v; return 0; }
        for (int i = 0; i < EXTRA; i++) if (more[p][t][st * EXTRA + i] == 0) { moreLen[p][t][st * EXTRA + i] = (byte) steps; more[p][t][st * EXTRA + i] = (byte) midi; return i + 1; }
        return -1;
    }
    /** Takes a note away; an extra takes the place of the step's own. */
    void take(int p, int t, int st, int i) {
        int b = st * EXTRA; byte[] m = more[p][t], l = moreLen[p][t];
        if (i == 0) { int k = 0; while (k < EXTRA && m[b + k] == 0) k++; chord[p][t][st] = 0; if (k == EXTRA) { vel[p][t][st] = 0; return; } note[p][t][st] = m[b + k]; len[p][t][st] = l[b + k]; m[b + k] = 0; }
        else m[b + i - 1] = 0;
    }
    void pitch(int p, int t, int st, int i, int midi) { if (i == 0) note[p][t][st] = (byte) midi; else more[p][t][st * EXTRA + i - 1] = (byte) midi; }
    void length(int p, int t, int st, int i, int steps) { byte b = (byte) clamp(steps, 1, bars * 16 - st); if (i > 0) moreLen[p][t][st * EXTRA + i - 1] = b; else (drum(t) ? cut : len)[p][t][st] = b; }

    // ---------------------------------------------------------------- key and chords

    void keyFrom(String k) { if (k == null) return; int i = k.indexOf(' '); if (i < 1) return; for (int n = 0; n < 12; n++) if (NOTES[n].equals(k.substring(0, i))) { root = n; scale = Harmony.scale(k.substring(i + 1)); } }
    void key(int newRoot, int newScale) { root = newRoot; scale = newScale; key = NOTES[newRoot] + " " + Harmony.SCALES[newScale]; }
    /** Moves every synth note to another key, the short way round. */
    void transpose(int by) {
        by = Math.floorMod(by, 12); if (by > 6) by -= 12;
        for (int p = 0; p < PATTERNS; p++) for (int t = 0; t < MAX; t++) if (synth(t)) { for (int i = 0; i < STEPS; i++) note[p][t][i] = shift(note[p][t][i], by); for (int i = 0; i < STEPS * EXTRA; i++) if (more[p][t][i] > 0) more[p][t][i] = shift(more[p][t][i], by); }
    }
    private static byte shift(int n, int by) { n += by; return (byte) (n > 108 ? n - 12 : n < 21 ? n + 12 : n); }
    /** Makes a pattern four bars long by repeating what it has. */
    void stretch(int p) {
        int n = bars; if (n >= 4) return;
        for (int q = 0; q < PATTERNS; q++) { for (int b = n; b < 4; b++) copyBar(q, b % n, b); }
        bars = 4;
    }
    void copyBar(int p, int from, int to) { for (int t = 0; t < MAX; t++) for (byte[][][] a : all()) { int w = a[p][t].length / 4; System.arraycopy(a[p][t], from * w, a[p][t], to * w, w); } }
    /** Steps a hit covers on the grid: its length, but never past the next hit of its track. */
    int reach(int p, int t, int st) {
        int n = bars * 16, w = Math.max(1, drum(t) ? cut[p][t][st] : len[p][t][st]), to = st + 1;
        while (to < n && to < st + w && vel[p][t][to] <= 0) to++; return to - st;
    }
    /** The hit that covers a step, or -1. */
    int holder(int p, int t, int st) { for (int a = st; a >= 0; a--) if (vel[p][t][a] > 0) return a + reach(p, t, a) > st ? a : -1; return -1; }
    /** The longest a hit can get: up to the next one, or the pattern's end. */
    int room(int p, int t, int st) { int to = st + 1; while (to < bars * 16 && vel[p][t][to] <= 0) to++; return to - st; }
    void size(int p, int t, int st, int steps) { (drum(t) ? cut : len)[p][t][st] = (byte) clamp(steps, 1, room(p, t, st)); }
    /** True when a track has something to play in a pattern. */
    boolean plays(int p, int t) { for (byte v : vel[p][t]) if (v > 0) return true; return false; }
    void copyPattern(int from, int to) { for (int t = 0; t < MAX; t++) for (byte[][][] a : all()) System.arraycopy(a[from][t], 0, a[to][t], 0, a[from][t].length); }
    // ---------------------------------------------------------------- loops written as text

    private static final String[] PARTS = {"kick", "snare", "clap", "hat", "open", "perc", "808", "fx"};
    /** Puts a loop written as text into a pattern's eight drum parts. Returns the loop's name, or null when the text holds no loop; then nothing has changed. */
    String loop(String answer, int p, int newBars) {
        if (answer == null || p < 0 || p >= PATTERNS) return null; JSONObject o = null;
        for (int a = answer.indexOf('{'); a >= 0 && o == null; a = answer.indexOf('{', a + 1)) { int b = answer.lastIndexOf('}'); if (b <= a) return null; try { JSONObject x = new JSONObject(answer.substring(a, b + 1)); for (String k : PARTS) if (x.has(k)) o = x; } catch (JSONException e) { /* try the next brace */ } }
        if (o == null) return null; int n = clamp(newBars, 1, 4) * 16, hits = 0; byte[][] v = new byte[8][STEPS], r = new byte[8][STEPS];
        for (int t = 0; t < 8; t++) {
            String s = o.optString(PARTS[t], "").replaceAll("[\\s|]", ""); int l = s.length(); Arrays.fill(r[t], (byte) 1); if (l == 0) continue;
            for (int i = 0; i < n; i++) { char c = i < l ? s.charAt(i) : l % 16 == 0 ? s.charAt(i % l) : '.'; int f = c >= '1' && c <= '9' ? (c - '0') * 14 + 1 : c == 'x' || c == 'X' ? 100 : 0; int q = c == 'r' ? 2 : c == 't' ? 3 : c == 'q' ? 4 : 1; if (q > 1) { f = 92; r[t][i] = (byte) q; } v[t][i] = (byte) f; if (f > 0) hits++; }
        }
        if (hits == 0) return null;
        while (bars * 16 < n) { for (int q = 0; q < PATTERNS; q++) copyBar(q, bars - 1, bars); bars++; }
        for (int part = 0; part < 8; part++) {
            boolean any = false; for (byte x : v[part]) any |= x > 0; int t = any ? role(part) : has(part); if (t < 0) continue;
            for (int i = 0; i < bars * 16; i++) { ratchet[p][t][i] = r[part][i % n]; cut[p][t][i] = 0; len[p][t][i] = 1; note[p][t][i] = 60; vel[p][t][i] = v[part][i % n]; }
        }
        double b = o.optDouble("bpm", bpm), sw = o.optDouble("swing", swing); bpm = num(b, 40, 240, bpm); swing = num(sw, 0, .6f, swing); if (userKit.isEmpty()) kit = clamp(o.optInt("kit", kit), 0, SynthKits.KITS.length - 1);
        String name = o.optString("name", "").replaceAll("[\\p{Cntrl}]", " ").trim(); return name.isEmpty() ? "Your loop" : name.length() > 40 ? name.substring(0, 40) : name;
    }
    /** Music from Linux: drums as in loop(), and a key, chords and notes. Returns its name, or null when there is no music in it; then nothing has changed. */
    String piece(String text, int p) {
        if (text == null || p < 0 || p >= PATTERNS) return null; JSONObject o; try { o = new JSONObject(text.trim()); } catch (JSONException e) { return null; }
        String[] lines = {"bass", "lead", "keys", "pad"}; int longest = 0, root = -1, scale = -1; for (String k : PARTS) longest = Math.max(longest, o.optString(k, "").replaceAll("[\\s|]", "").length());
        java.util.List<int[]> ch = new java.util.ArrayList<>(); for (String t : o.optString("chords", "").trim().split("\\s+")) { int[] c = Harmony.parse(t); if (c != null && ch.size() < 16) ch.add(c); }
        int[][][] add = new int[4][][]; boolean any = !ch.isEmpty(); int far = 0;
        for (int t = 0; t < 4; t++) { JSONArray a = o.optJSONArray(lines[t]); if (a == null) continue; java.util.List<int[]> l = new java.util.ArrayList<>(); for (int i = 0; i < a.length() && i < STEPS; i++) { JSONArray n = a.optJSONArray(i); if (n == null) continue; int at = n.optInt(0, -1), midi = n.optInt(1, -1); if (at < 0 || at >= STEPS || midi < 21 || midi > 108) continue; l.add(new int[]{at, midi, clamp(n.optInt(2, 1), 1, STEPS - at), clamp(n.optInt(3, 96), 1, 127)}); far = Math.max(far, at + 1); } if (!l.isEmpty()) { add[t] = l.toArray(new int[0][]); any = true; } }
        int n = clamp(o.optInt("bars", (Math.max(longest, far) + 15) / 16), 1, 4); if (n == 3) n = 4;
        String name = loop(text, p, n); if (name == null && !any) return null;
        if (name == null) { while (bars < n) { for (int q = 0; q < PATTERNS; q++) copyBar(q, bars - 1, bars); bars++; } bpm = num(o.optDouble("bpm", bpm), 40, 240, bpm); swing = num(o.optDouble("swing", swing), 0, .6f, swing); name = o.optString("name", "").replaceAll("[\\p{Cntrl}]", " ").trim(); if (name.isEmpty()) name = "Your music"; if (name.length() > 40) name = name.substring(0, 40); }
        String[] k = o.optString("key", "").trim().split("\\s+", 2); for (int i = 0; i < 12; i++) if (NOTES[i].equalsIgnoreCase(k[0])) root = i; for (int i = 0; k.length > 1 && i < Harmony.SCALES.length; i++) if (Harmony.SCALES[i].equalsIgnoreCase(k[1])) scale = i; if (root >= 0) key(root, scale < 0 ? this.scale : scale);
        if (!ch.isEmpty()) chords(p, ch, clamp(o.optInt("feel", 2), 0, 3));
        for (int i = 0; i < 4; i++) if (add[i] != null) { int t = role(8 + i); if (t < 0) continue; wipe(p, t); for (int from = 0; from < bars * 16; from += n * 16) for (int[] x : add[i]) if (from + x[0] < STEPS) put(p, t, from + x[0], x[1], x[2], 0, x[3]); }
        return name;
    }
    static final String[] FEELS = {"Keys, held", "Keys, bouncing", "Keys and bass", "Keys, bass and pad"};
    /** Spreads up to 16 chords over a pattern's four bars. */
    void chords(int p, java.util.List<int[]> list, int feel) {
        int n = list.size(); if (n == 0) return; int slots = n <= 1 ? 1 : n <= 2 ? 2 : n <= 4 ? 4 : n <= 8 ? 8 : 16, w = STEPS / slots; stretch(p);
        int key = role(CHORDS), bass = feel >= 2 ? role(BASS) : -1, pad = feel == 3 ? role(PAD) : -1; for (int t : new int[]{key, bass, pad}) if (t >= 0) wipe(p, t);
        for (int i = 0; i < slots; i++) {
            int[] c = list.get(Math.min(i, n - 1)); int pc = (root + c[0]) % 12, at = i * w, keys = 48 + pc > 57 ? 36 + pc : 48 + pc, low = 24 + pc < 28 ? 36 + pc : 24 + pc;
            if (feel == 1) { for (int s = 0; s < w; s += 8) for (int o : new int[]{0, 3, 6}) if (s + o < w) step(p, key, at + s + o, keys, o == 6 ? 2 : 3, c[1] + 1, o == 0 ? 96 : 78); }
            else step(p, key, at, keys, w, c[1] + 1, 92);
            if (feel >= 2) { if (w >= 8) { step(p, bass, at, low, w / 2, 0, 104); step(p, bass, at + w * 5 / 8, low, w * 3 / 8, 0, 90); } else step(p, bass, at, low, w, 0, 100); }
            if (feel == 3) step(p, pad, at, keys, w, c[1] + 1, 80);
        }
    }
    private void step(int p, int t, int st, int midi, int length, int ch, int v) { if (t < 0) return; note[p][t][st] = (byte) midi; len[p][t][st] = (byte) clamp(length, 1, STEPS); ratchet[p][t][st] = 1; chord[p][t][st] = (byte) ch; vel[p][t][st] = (byte) v; }

    // ---------------------------------------------------------------- arrangement

    boolean heard(int t) { if (mute[t]) return false; int n = count; for (int i = 0; i < n; i++) if (solo[order[i]]) return solo[t]; return true; }
    /** Bars until the last filled one; 0 for an empty song. */
    int songLength() { int n = count; for (int b = Math.min(songBars, MAX_BARS) - 1; b >= 0; b--) for (int i = 0; i < n; i++) if (arr[order[i]][b] != 0) return b + 1; return 0; }
    /** Which bar of its pattern a cell plays: the same pattern side by side runs on and starts over after its last bar. */
    int barOf(int t, int bar) { int c = arr[t][bar], n = 0; while (bar - n - 1 >= 0 && arr[t][bar - n - 1] == c) n++; return n % Math.max(1, Math.min(4, bars)); }
    void fill(int t, int from, int count, int cell) { for (int b = Math.max(0, from); b < Math.min(songBars, from + count); b++) arr[t][b] = (byte) cell; }
    /** Makes room at a bar, moving the rest later. Copies the bars before it when copy is true, else leaves them empty. False when the song is full. */
    boolean insert(int at, int count, boolean copy) {
        if (count <= 0 || songBars + count > MAX_BARS) return false;
        at = clamp(at, 0, songBars); int n = songBars; songBars = n + count;
        for (byte[] a : arr) { System.arraycopy(a, at, a, at + count, n - at); for (int i = 0; i < count; i++) a[at + i] = copy && at - count + i >= 0 ? a[at - count + i] : 0; }
        for (SynthLine[] a : lines) for (int k = 0; k < KNOBS; k++) if (a[k] != null) a[k] = a[k].insert(at * 16, count * 16, copy);
        return true;
    }
    void remove(int at, int count) {
        if (at < 0 || at >= songBars) return;
        count = Math.min(count, songBars - at); int n = songBars;
        for (byte[] a : arr) { System.arraycopy(a, at + count, a, at, n - at - count); Arrays.fill(a, n - count, n, (byte) 0); }
        for (SynthLine[] a : lines) for (int k = 0; k < KNOBS; k++) if (a[k] != null) a[k] = a[k].remove(at * 16, count * 16);
        songBars = Math.max(4, n - count);
    }

    // ---------------------------------------------------------------- JSON

    /** Each track holds its patterns as strings of hex pairs, one event after the other: step, velocity, note, length, ratchet, chord, cut, how many extra notes, then note and length of each. */
    JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("v", 2).put("bpm", r3(bpm)).put("swing", r3(swing)).put("bars", bars).put("kit", kit).put("current", current).put("style", style == null ? "" : style).put("key", key == null ? "" : key);
            JSONArray ch = new JSONArray(); int[] c = chain; if (c != null) for (int x : c) ch.put(x); o.put("chain", ch);
            o.put("songBars", songBars).put("attack", r3(attack)).put("release", r3(release)).put("makeup", r3(makeup)).put("root", root).put("scale", Harmony.SCALES[scale]).put("userKit", userKit).put("dry", dry).put("chorus", r3(chorus)).put("phaser", r3(phaser));
            if (moves(ALL)) o.put("linesAll", linesJson(ALL)); o.put("eq", eq.json()).put("fxAll", floats(fx[ALL])).put("reverbLevel", r3(reverbLevel)).put("echoLevel", r3(echoLevel)).put("out", r3(out));
            o.put("master", new JSONObject().put("low", r3(low)).put("mid", r3(mid)).put("high", r3(high)).put("drive", r3(drive)).put("glue", r3(glue)).put("width", r3(width)).put("ceiling", r3(ceiling)));
            JSONArray ts = new JSONArray();
            for (int i = 0; i < count; i++) {
                int t = order[i]; JSONObject x = new JSONObject().put("id", t).put("src", src[t]).put("kit", kitOf[t]).put("patch", patch[t]).put("file", file[t]).put("name", name[t]).put("color", color[t]).put("mute", mute[t]).put("solo", solo[t]).put("eq", eqs[t].json());
                if (own[t] != null) x.put("own", own[t].toJson()); JSONArray k = new JSONArray(); for (int q = 0; q < KNOBS; q++) k.put(r3(knobAt(t, q))); x.put("fx", k); if (space[t] > 0) x.put("space", space[t]); if (moves(t)) x.put("lines", linesJson(t));
                StringBuilder b = new StringBuilder(); for (int q = 0; q < songBars; q++) b.append((char) ('0' + arr[t][q])); x.put("arr", b.toString());
                JSONArray ps = new JSONArray(); for (int p = 0; p < PATTERNS; p++) ps.put(events(p, t)); x.put("p", ps); ts.put(x);
            }
            o.put("tracks", ts);
        } catch (JSONException ignored) {
            // Only from a non-finite number, which r3 already prevents.
        }
        return o;
    }

    /** Never throws: missing or broken parts keep their defaults, numbers are clamped. Reads songs from before every sound had a track of its own, too. */
    static SynthSong from(JSONObject o) {
        SynthSong s = new SynthSong();
        if (o == null) return s;
        try {
            s.bpm = num(o.optDouble("bpm", 120), 40, 240, 120); s.swing = num(o.optDouble("swing", 0), 0, .6f, 0); s.bars = clamp(o.optInt("bars", 1), 1, 4);
            s.kit = clamp(o.optInt("kit", 0), 0, SynthKits.KITS.length - 1); s.current = clamp(o.optInt("current", 0), 0, PATTERNS - 1); s.style = o.optString("style", ""); s.key = o.optString("key", "");
            JSONArray ch = o.optJSONArray("chain");
            if (ch != null) { int[] tmp = new int[Math.min(ch.length(), 64)]; int k = 0; for (int i = 0; i < tmp.length; i++) { int x = ch.optInt(i, -1); if (x >= 0 && x < PATTERNS) tmp[k++] = x; } s.chain = Arrays.copyOf(tmp, k); }
            s.keyFrom(s.key); s.root = clamp(o.optInt("root", s.root), 0, 11); if (o.has("scale")) s.scale = Harmony.scale(o.optString("scale")); s.userKit = o.optString("userKit", ""); s.dry = o.optBoolean("dry", false);
            s.chorus = num(o.optDouble("chorus", 0), 0, 1, 0); s.phaser = num(o.optDouble("phaser", 0), 0, 1, 0); s.eq.read(o.optJSONArray("eq"));
            s.songBars = clamp(o.optInt("songBars", 16), 4, MAX_BARS);
            s.attack = num(o.optDouble("attack", .35), 0, 1, .35f); s.release = num(o.optDouble("release", .35), 0, 1, .35f); s.makeup = num(o.optDouble("makeup", 0), -12, 12, 0);
            s.reverbLevel = num(o.optDouble("reverbLevel", 1), 0, 1.5f, 1); s.echoLevel = num(o.optDouble("echoLevel", 1), 0, 1.5f, 1); s.out = num(o.optDouble("out", 1), 0, 1.5f, 1);
            JSONObject m = o.optJSONObject("master");
            if (m != null) { s.low = num(m.optDouble("low", 0), -12, 12, 0); s.mid = num(m.optDouble("mid", 0), -12, 12, 0); s.high = num(m.optDouble("high", 0), -12, 12, 0); s.drive = num(m.optDouble("drive", 0), 0, 1, 0); s.glue = num(m.optDouble("glue", .25), 0, 1, .25f); s.width = num(m.optDouble("width", 1), 0, 2, 1); s.ceiling = num(m.optDouble("ceiling", -1), -12, 0, -1); }
            JSONArray ts = o.optJSONArray("tracks"); if (ts == null) { s.old(o); return s; }
            s.strip(ALL, o.optJSONArray("fxAll")); s.readLines(ALL, o.optJSONObject("linesAll")); s.count = 0;
            for (int i = 0; i < ts.length() && s.count < MAX; i++) {
                JSONObject x = ts.optJSONObject(i); if (x == null) continue; int t = x.optInt("id", -1); if (t < 0 || t >= MAX || s.used(t)) { t = 0; while (s.used(t)) t++; }
                s.blank(t, clamp(x.optInt("src"), 0, CLIP)); s.kitOf[t] = clamp(x.optInt("kit", -1), -1, SynthKits.KITS.length - 1); s.patch[t] = clamp(x.optInt("patch"), 0, SynthPatch.NAMES.length - 1); s.own[t] = SynthPatch.from(x.optJSONObject("own"));
                s.file[t] = x.optString("file", ""); String n = x.optString("name", "").trim(); if (!n.isEmpty()) s.name[t] = n; s.color[t] = clamp(x.optInt("color"), 0, 11); s.mute[t] = x.optBoolean("mute"); s.solo[t] = x.optBoolean("solo"); s.eqs[t].read(x.optJSONArray("eq")); s.strip(t, x.optJSONArray("fx")); s.space[t] = clamp(x.optInt("space"), 0, SynthSpace.NAMES.length - 1); s.readLines(t, x.optJSONObject("lines"));
                String b = x.optString("arr", ""); for (int q = 0; q < Math.min(b.length(), s.songBars); q++) s.arr[t][q] = (byte) clamp(b.charAt(q) - '0', 0, PATTERNS);
                JSONArray ps = x.optJSONArray("p"); if (ps != null) for (int p = 0; p < Math.min(ps.length(), PATTERNS); p++) s.read(p, t, ps.optString(p, ""));
                s.order[s.count] = t; s.count++;
            }
        } catch (RuntimeException ignored) {
            // Keep what was read.
        }
        return s;
    }
    private void strip(int t, JSONArray a) { if (a != null) for (int k = 0; k < Math.min(a.length(), KNOBS); k++) { float d = usual(t, k); knobTo(t, k, num(a.optDouble(k, d), k == PLACE ? -1 : 0, k == LEVEL ? 2 : 1, d)); } }

    private String events(int p, int t) {
        StringBuilder b = new StringBuilder(); byte[] v = vel[p][t], x = more[p][t];
        for (int s = 0; s < STEPS; s++) {
            if (v[s] <= 0) continue; hex(b, s); hex(b, v[s]); hex(b, note[p][t][s]); hex(b, len[p][t][s]); hex(b, ratchet[p][t][s]); hex(b, chord[p][t][s]); hex(b, cut[p][t][s]);
            int n = 0; for (int i = 0; i < EXTRA; i++) if (x[s * EXTRA + i] > 0) n++; hex(b, n); for (int i = 0; i < EXTRA; i++) if (x[s * EXTRA + i] > 0) { hex(b, x[s * EXTRA + i]); hex(b, moreLen[p][t][s * EXTRA + i]); }
        }
        return b.toString();
    }
    private void read(int p, int t, String s) {
        for (int i = 0; i + 16 <= s.length(); ) {
            int[] e = new int[8]; for (int k = 0; k < 8; k++) { e[k] = hx(s, i + k * 2); if (e[k] < 0) return; } i += 16; int st = e[0]; boolean ok = st < STEPS;
            for (int k = 0; k < e[7]; k++, i += 4) { if (i + 4 > s.length()) return; int n = hx(s, i), l = hx(s, i + 2); if (ok && k < EXTRA && n > 0 && l > 0) { more[p][t][st * EXTRA + k] = (byte) clamp(n, 0, 127); moreLen[p][t][st * EXTRA + k] = (byte) clamp(l, 1, STEPS); } }
            if (!ok) continue; note[p][t][st] = (byte) clamp(e[2], 0, 127); len[p][t][st] = (byte) clamp(e[3], 1, STEPS); ratchet[p][t][st] = (byte) clamp(e[4], 1, 4); chord[p][t][st] = (byte) clamp(e[5], 0, Harmony.CHORDS.length); cut[p][t][st] = (byte) clamp(e[6], 0, STEPS); vel[p][t][st] = (byte) clamp(e[1], 0, 127);
        }
    }

    // ---------------------------------------------------------------- songs from before 0.35: twelve shared sounds, and lanes that borrowed them

    private void old(JSONObject o) {
        JSONArray pa = o.optJSONArray("patch"); if (pa != null) for (int i = 0; i < Math.min(pa.length(), 4); i++) patch[8 + i] = clamp(pa.optInt(i, patch[8 + i]), 0, 31);
        readFloats(o.optJSONArray("gain"), gain, 0, 2); readFloats(o.optJSONArray("pan"), pan, -1, 1); readFloats(o.optJSONArray("send"), send, 0, 1); readFloats(o.optJSONArray("delay"), delay, 0, 1);
        readBits(o.opt("mute"), mute); readBits(o.opt("solo"), solo);
        JSONArray cs = o.optJSONArray("chords"), cu = o.optJSONArray("cut"), ps = o.optJSONArray("p");
        if (cs != null) for (int k = 0; k < Math.min(cs.length(), PATTERNS * 4); k++) pairs(cs.optString(k, ""), chord[k / 4][8 + k % 4], Harmony.CHORDS.length);
        if (cu != null) for (int k = 0; k < Math.min(cu.length(), PATTERNS * 8); k++) pairs(cu.optString(k, ""), cut[k / 8][k % 8], STEPS);
        if (ps != null) for (int p = 0; p < Math.min(ps.length(), PATTERNS); p++) { JSONArray ts = ps.optJSONArray(p); if (ts != null) for (int t = 0; t < Math.min(ts.length(), TRACKS); t++) oldEvents(p, t, ts.optString(t, "")); }
        JSONArray fa = o.optJSONArray("fx"), clips = fa == null ? null : fa.optJSONArray(12);
        if (fa != null) { for (int t = 0; t < TRACKS; t++) { JSONArray b = fa.optJSONArray(t); if (b != null) for (int k = 0; k < Math.min(b.length(), KNOBS); k++) if (home(t, k) == null) fx[t][k] = num(b.optDouble(k, USUAL[k]), 0, 1, USUAL[k]); } strip(ALL, fa.optJSONArray(13)); }
        JSONArray la = o.optJSONArray("lanes"), ar = o.optJSONArray("arr"); boolean[] seen = new boolean[6]; float[] was = gain.clone(); boolean[] off = mute.clone(), on = solo.clone();
        for (int i = 0; i < (la == null ? 5 : Math.min(la.length(), 16)); i++) {
            JSONObject x = la == null ? new JSONObject() : la.optJSONObject(i); if (x == null) continue; int k = la == null ? i : clamp(x.optInt("kind"), 0, 5), sound = clamp(x.optInt("patch", -1), -1, 31); String called = x.optString("name", ""), cells = ar == null ? "" : ar.optString(i, ""); float g = num(x.optDouble("gain", 1), 0, 2, 1);
            if (k == 5) { int t = add(CLIP, -1, x.optString("file", ""), called); if (t < 0) continue; strip(t, clips); gain[t] = Math.min(2, (clips == null ? 1 : gain[t]) * g * .8f); cells(t, cells); mute[t] = x.optBoolean("mute"); solo[t] = x.optBoolean("solo"); continue; }
            for (int r = k == 0 ? 0 : 7 + k; r < (k == 0 ? 8 : 8 + k); r++) {
                int t = r;
                if (seen[k]) { // a second lane of the same kind played the same notes
                    boolean any = false; for (int b = 0; b < Math.min(cells.length(), songBars) && !any; b++) { int c = cells.charAt(b) - '0'; any = c > 0 && c <= PATTERNS && plays(c - 1, r); }
                    if (!any) continue; t = copy(r); if (t < 0) continue; gain[t] = was[r]; mute[t] = off[r]; solo[t] = on[r];
                }
                if (k > 0 && sound >= 0) { patch[t] = sound; if (seen[k]) name[t] = fresh(SynthPatch.NAMES[sound]); } if (k > 0 && !called.isEmpty()) name[t] = called;
                cells(t, cells); gain[t] = Math.min(2, gain[t] * g); mute[t] |= x.optBoolean("mute"); solo[t] |= x.optBoolean("solo");
            }
            seen[k] = true;
        }
    }
    private void cells(int t, String b) { Arrays.fill(arr[t], (byte) 0); for (int q = 0; q < Math.min(b.length(), songBars); q++) arr[t][q] = (byte) clamp(b.charAt(q) - '0', 0, PATTERNS); }
    private static void pairs(String b, byte[] to, int most) { for (int i = 0; i + 4 <= b.length(); i += 4) { int st = hx(b, i), v = hx(b, i + 2); if (st >= 0 && st < STEPS && v >= 0) to[st] = (byte) clamp(v, 0, most); } }
    private void oldEvents(int p, int t, String s) {
        for (int i = 0; i + 10 <= s.length(); i += 10) {
            int st = hx(s, i), v = hx(s, i + 2), n = hx(s, i + 4), l = hx(s, i + 6), r = hx(s, i + 8); if (st < 0 || v < 0 || n < 0 || l < 0 || r < 0 || st >= STEPS) continue;
            note[p][t][st] = (byte) (t < 8 ? 60 : clamp(n, 0, 127)); len[p][t][st] = (byte) clamp(l, 1, STEPS); ratchet[p][t][st] = (byte) clamp(r, 1, 4); vel[p][t][st] = (byte) clamp(v, 0, 127);
        }
    }

    private static void hex(StringBuilder b, int x) { x &= 0xFF; b.append(HEX[x >> 4]).append(HEX[x & 15]); }

    private static int hx(String s, int i) {
        int a = Character.digit(s.charAt(i), 16), b = Character.digit(s.charAt(i + 1), 16);
        return a < 0 || b < 0 ? -1 : a * 16 + b;
    }

    private static JSONArray floats(float[] a) throws JSONException {
        JSONArray j = new JSONArray();
        for (float f : a) j.put(r3(f));
        return j;
    }

    private static void readBits(Object x, boolean[] out) {
        if (x instanceof JSONArray) {
            JSONArray a = (JSONArray) x;
            for (int i = 0; i < Math.min(a.length(), out.length); i++) out[i] = a.optBoolean(i, false);
        } else if (x instanceof Number) {
            int m = ((Number) x).intValue();
            for (int i = 0; i < out.length; i++) out[i] = (m >> i & 1) != 0;
        }
    }

    private static void readFloats(JSONArray a, float[] out, float lo, float hi) {
        if (a == null) return;
        for (int i = 0; i < Math.min(a.length(), out.length); i++) out[i] = num(a.optDouble(i, out[i]), lo, hi, out[i]);
    }

    private static double r3(double f) {
        if (Double.isNaN(f) || Double.isInfinite(f)) return 0;
        return Math.round(f * 1000) / 1000.0;
    }

    private static float num(double v, float lo, float hi, float def) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return def;
        return (float) Math.max(lo, Math.min(hi, v));
    }

    static int clamp(int x, int lo, int hi) { return x < lo ? lo : x > hi ? hi : x; }
}
