package com.sith.os;

import java.util.Arrays;
import java.util.Random;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Synthia's song: 8 patterns of up to 4 bars of 16 steps for 12 tracks, plus the mix and the master.
 * Plain data: the UI writes while the engine reads, so the step arrays are fixed and never replaced (only chain is).
 * Units: bpm 40-240; swing 0-0.6 (how late every second 16th falls, as a part of a 16th);
 * gain linear 0-2 (1 = unity); pan -1 left to 1 right; send (reverb) and delay 0-1;
 * master low, mid, high in dB (-12 to 12), drive 0-1, glue 0-1 (bus compression), width 0-2 (1 = as is),
 * ceiling in dBFS (-12 to 0).
 * Every step keeps a playable note and length even while off, so turning a step on sounds in key.
 */
final class SynthSong {
    static final int TRACKS = 12, PATTERNS = 8, STEPS = 64;
    static final int KICK = 0, SNARE = 1, CLAP = 2, HAT = 3, OPEN = 4, PERC = 5, BOOM = 6, FX = 7,
            BASS = 8, LEAD = 9, CHORDS = 10, PAD = 11;
    static final String[] STYLES = {"Trap", "Drill", "Boom bap", "House", "Techno", "Phonk", "Synthwave", "Dark ambient", "Lo-fi", "Cinematic"};
    static final String[] MODES = {"minor", "phrygian", "dorian"};
    static final String[] NOTES = {"C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"};
    private static final int[][] SCALES = {{0, 2, 3, 5, 7, 8, 10}, {0, 1, 3, 5, 7, 8, 10}, {0, 2, 3, 5, 7, 9, 10}};
    private static final int[] DEF_NOTE = {60, 60, 60, 60, 60, 60, 60, 60, 36, 72, 60, 60};
    private static final int[] DEF_LEN = {1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 4, 8};
    private static final float[] DEF_GAIN = {.9f, .75f, .6f, .5f, .45f, .55f, .8f, .5f, .8f, .6f, .5f, .45f};
    private static final float[] DEF_PAN = {0, 0, .05f, .18f, .22f, -.25f, 0, 0, 0, .08f, -.12f, 0};
    private static final float[] DEF_SEND = {0, .12f, .18f, .05f, .1f, .2f, 0, .35f, 0, .25f, .3f, .45f};
    private static final float[] DEF_DELAY = {0, 0, 0, 0, 0, .1f, 0, .15f, 0, .2f, .1f, 0};
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /** [pattern][track][step]: 0 off, 1-127. */
    final byte[][][] vel = new byte[PATTERNS][TRACKS][STEPS];
    /** Midi note, used by the synth tracks. */
    final byte[][][] note = new byte[PATTERNS][TRACKS][STEPS];
    /** Length in steps, 1-64. */
    final byte[][][] len = new byte[PATTERNS][TRACKS][STEPS];
    /** Hits per step, 1-4 (hi-hat rolls). */
    final byte[][][] ratchet = new byte[PATTERNS][TRACKS][STEPS];
    /** Where a drum hit is cut off, in steps; 0 lets it ring out. */
    final byte[][][] cut = new byte[PATTERNS][8][STEPS];
    /** Chord on each step of the synth tracks: 0 for a single note, else its number in Harmony.CHORDS plus 1. */
    final byte[][][] chord = new byte[PATTERNS][4][STEPS];
    /** The key: 0-11 and a number in Harmony.SCALES. */
    volatile int root = 0, scale = 1;
    /** One of the user's own kits, or empty for the built-in kit. */
    volatile String userKit = "";
    static final int BANDS = 20;
    /** The parametric EQ: type 0 bell, 1 low shelf, 2 high shelf, 3 low cut, 4 high cut; Hz, dB, Q. */
    final int[] eqType = new int[BANDS];
    final float[] eqF = new float[BANDS], eqG = new float[BANDS], eqQ = new float[BANDS];
    volatile int eqN = 5;
    volatile float chorus = 0, phaser = 0;
    void flat() { float[] f = {80, 250, 1000, 4000, 10000}; for (int i = 0; i < BANDS; i++) { eqType[i] = i == 0 ? 1 : i == 4 ? 2 : 0; eqF[i] = i < 5 ? f[i] : 1000; eqG[i] = 0; eqQ[i] = i == 0 || i == 4 ? .7f : 1; } eqN = 5; }
    volatile int bars = 1;
    volatile float bpm = 120, swing = 0;
    volatile int kit = 0;
    /** Sound of each synth: bass, lead, chords, pad. */
    final int[] patch = {0, 8, 16, 24};
    final float[] gain = DEF_GAIN.clone(), pan = DEF_PAN.clone(), send = DEF_SEND.clone(), delay = DEF_DELAY.clone();
    final boolean[] mute = new boolean[TRACKS], solo = new boolean[TRACKS];
    /** The sound bin: a strip of effects for each track, one for the user's own clips and one on top of them all. */
    static final int STRIPS = 14, CLIPS = 12, ALL = 13;
    static final int LEVEL = 0, PLACE = 1, PITCH = 2, LENGTH = 3, LOWCUT = 4, HIGHCUT = 5, BITE = 6, DIRT = 7, CRUSH = 8, SWIRL = 9, ROOM = 10, ECHO = 11, KNOBS = 12;
    private static final float[] USUAL = {1, 0, .5f, 1, 0, 1, 0, 0, 0, 0, 0, 0};
    /** [strip][knob], 0 to 1, but LEVEL is a factor and PLACE runs from -1 to 1. Those two, ROOM and ECHO of a track live in gain, pan, send and delay. */
    final float[][] fx = new float[STRIPS][]; { for (int i = 0; i < STRIPS; i++) fx[i] = USUAL.clone(); }
    private float[] home(int strip, int k) { return strip >= TRACKS ? null : k == LEVEL ? gain : k == PLACE ? pan : k == ROOM ? send : k == ECHO ? delay : null; }
    private static float usual(int strip, int k) { return strip >= TRACKS ? USUAL[k] : k == LEVEL ? DEF_GAIN[strip] : k == PLACE ? DEF_PAN[strip] : k == ROOM ? DEF_SEND[strip] : k == ECHO ? DEF_DELAY[strip] : USUAL[k]; }
    private static float turn(int k, float v) { return k == LEVEL ? v / 1.5f : k == PLACE ? (v + 1) / 2 : v; }
    /** A knob of the bin as a turn from 0 to 1. */
    float knob(int strip, int k) { float[] a = home(strip, k); return Math.min(1, turn(k, a != null ? a[strip] : fx[strip][k])); }
    void knob(int strip, int k, float t) { float v = k == LEVEL ? t * 1.5f : k == PLACE ? t * 2 - 1 : t; float[] a = home(strip, k); if (a != null) a[strip] = v; else fx[strip][k] = v; }
    static float knobHome(int strip, int k) { return turn(k, usual(strip, k)); }
    void resetStrip(int strip) { for (int k = 0; k < KNOBS; k++) { float[] a = home(strip, k); if (a != null) a[strip] = usual(strip, k); else fx[strip][k] = USUAL[k]; } }
    /** True when an effect of this strip is in use; level, place, reverb and echo of a track don't count. */
    boolean touched(int strip) { for (int k = 0; k < KNOBS; k++) if (home(strip, k) == null && Math.abs(fx[strip][k] - USUAL[k]) > .005f) return true; return false; }
    /** Pattern order; empty loops the current pattern. */
    volatile int[] chain = new int[0];
    volatile int current = 0;
    /** The arrangement: up to 16 lanes of cells, 0 for silence or a pattern's number plus 1. */
    static final int LANES = 16, MAX_BARS = 128, DRUMS = 0, AUDIO = 5;
    static final String[] KINDS = {"Drums", "Bass", "Lead", "Keys", "Pad", "Audio"};
    /** Lanes in use, and for each: what it plays (a number in KINDS), its own sound or -1 for the song's, its sound file, name, level, mute and solo. */
    volatile int lanes = 5;
    final int[] kind = new int[LANES], lanePatch = new int[LANES];
    final String[] laneFile = new String[LANES], laneName = new String[LANES];
    final float[] laneGain = new float[LANES];
    final boolean[] laneMute = new boolean[LANES], laneSolo = new boolean[LANES];
    final byte[][] arr = new byte[LANES][MAX_BARS];
    { for (int i = 0; i < LANES; i++) lane(i, i < 5 ? i : 0); }
    /** Compressor attack and release as knobs, 0 fast to 1 slow, and the level after it in dB. */
    volatile float attack = .35f, release = .35f, makeup = 0;
    /** Bars shown on the timeline; the song itself ends at the last filled one. */
    volatile int songBars = 16;
    volatile float low = 0, mid = 0, high = 0, drive = 0, glue = .25f, width = 1, ceiling = -1;
    /** What shablam made last, for display: "Trap", "F# phrygian". Empty when unknown. */
    volatile String style = "", key = "";

    SynthSong() { flat(); for (int p = 0; p < PATTERNS; p++) clear(p); }

    static SynthSong fresh() { return new SynthSong(); }

    /** Empties one pattern, leaving playable defaults under every step. */
    void clear(int p) {
        if (p < 0 || p >= PATTERNS) return;
        for (byte[] a : chord[p]) Arrays.fill(a, (byte) 0); for (byte[] a : cut[p]) Arrays.fill(a, (byte) 0);
        for (int t = 0; t < TRACKS; t++) {
            Arrays.fill(vel[p][t], (byte) 0);
            Arrays.fill(note[p][t], (byte) DEF_NOTE[t]);
            Arrays.fill(len[p][t], (byte) DEF_LEN[t]);
            Arrays.fill(ratchet[p][t], (byte) 1);
        }
    }

    // ---------------------------------------------------------------- key and chords

    private void keyFrom(String k) { if (k == null) return; int i = k.indexOf(' '); if (i < 1) return; for (int n = 0; n < 12; n++) if (NOTES[n].equals(k.substring(0, i))) { root = n; scale = Harmony.scale(k.substring(i + 1)); } }
    void key(int newRoot, int newScale) { root = newRoot; scale = newScale; key = NOTES[newRoot] + " " + Harmony.SCALES[newScale]; }
    /** Moves every synth note to another key, the short way round. */
    void transpose(int by) {
        by = Math.floorMod(by, 12); if (by > 6) by -= 12;
        for (byte[][] p : note) for (int t = 8; t < TRACKS; t++) for (int i = 0; i < STEPS; i++) { int n = p[t][i] + by; p[t][i] = (byte) (n > 108 ? n - 12 : n < 21 ? n + 12 : n); }
    }
    /** Makes a pattern four bars long by repeating what it has. */
    void stretch(int p) {
        int n = bars; if (n >= 4) return;
        for (int q = 0; q < PATTERNS; q++) { for (int b = n; b < 4; b++) copyBar(q, b % n, b); }
        bars = 4;
    }
    void copyBar(int p, int from, int to) {
        for (int t = 0; t < TRACKS; t++) for (byte[][][] a : new byte[][][][]{note, len, ratchet, vel}) System.arraycopy(a[p][t], from * 16, a[p][t], to * 16, 16);
        for (byte[] a : chord[p]) System.arraycopy(a, from * 16, a, to * 16, 16); for (byte[] a : cut[p]) System.arraycopy(a, from * 16, a, to * 16, 16);
    }
    /** Steps a hit covers on the grid: its length, but never past the next hit of its track. */
    int reach(int p, int t, int st) {
        int n = bars * 16, w = Math.max(1, t < 8 ? cut[p][t][st] : len[p][t][st]), to = st + 1;
        while (to < n && to < st + w && vel[p][t][to] <= 0) to++; return to - st;
    }
    /** The hit that covers a step, or -1. */
    int holder(int p, int t, int st) { for (int a = st; a >= 0; a--) if (vel[p][t][a] > 0) return a + reach(p, t, a) > st ? a : -1; return -1; }
    /** The longest a hit can get: up to the next one, or the pattern's end. */
    int room(int p, int t, int st) { int to = st + 1; while (to < bars * 16 && vel[p][t][to] <= 0) to++; return to - st; }
    void size(int p, int t, int st, int steps) { (t < 8 ? cut : len)[p][t][st] = (byte) clamp(steps, 1, room(p, t, st)); }
    /** True when a pattern has something for a kind of lane to play. */
    boolean plays(int p, int kind) { for (int t = kind == DRUMS ? 0 : 7 + kind; t < (kind == DRUMS ? 8 : 8 + kind); t++) for (byte v : vel[p][t]) if (v > 0) return true; return false; }
    void copyPattern(int from, int to) { for (int t = 0; t < TRACKS; t++) for (byte[][][] a : new byte[][][][]{note, len, ratchet, vel}) System.arraycopy(a[from][t], 0, a[to][t], 0, STEPS); for (int t = 0; t < 4; t++) System.arraycopy(chord[from][t], 0, chord[to][t], 0, STEPS); for (int t = 0; t < 8; t++) System.arraycopy(cut[from][t], 0, cut[to][t], 0, STEPS); }
    // ---------------------------------------------------------------- loops written by an AI

    private static final String[] PARTS = {"kick", "snare", "clap", "hat", "open", "perc", "808", "fx"};
    /** What to ask a language model, for a loop this long. */
    static String loopPrompt(String wish, int bars) {
        wish = wish == null ? "" : wish.replaceAll("[\\p{Cntrl}]+", " ").trim(); if (wish.length() > 400) wish = wish.substring(0, 400); if (wish.isEmpty()) wish = "surprise me with something that grooves";
        return "You are a drum programmer. Write one drum loop of " + bars + (bars == 1 ? " bar" : " bars") + " in 4/4, 16 steps a bar, so every part is exactly " + bars * 16 + " characters. The wish: \"" + wish + "\".\n"
            + "Each character is one 16th step: . is silence, 1 to 9 is a hit from quiet to loud, r is a fast roll of two hits, t of three, q of four.\n"
            + "Answer with one JSON object and nothing else, no code fence, no comments, using no tools: {\"name\":\"two or three words\",\"bpm\":number,\"swing\":0 to 0.6,\"kit\":0 to 11,\"kick\":\"...\",\"snare\":\"...\",\"clap\":\"...\",\"hat\":\"...\",\"open\":\"...\",\"perc\":\"...\",\"808\":\"...\",\"fx\":\"...\"}\n"
            + "Kits: 0 classic 808, 1 modern trap, 2 drill, 3 phonk, 4 boom bap, 5 house, 6 techno, 7 industrial, 8 lo-fi, 9 cinematic, 10 glitch, 11 dark sci-fi. Use only the parts the groove needs and leave the others silent. Vary loudness like a real player, keep space, make the last bar lead back to the first. hat is the closed hi-hat; a closed hat on a step cuts off the open one.";
    }
    /** Puts a model's answer into a pattern's eight drum tracks. Returns the loop's name, or null when the answer holds no loop; then nothing has changed. */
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
        for (int t = 0; t < 8; t++) for (int i = 0; i < bars * 16; i++) { ratchet[p][t][i] = r[t][i % n]; cut[p][t][i] = 0; len[p][t][i] = 1; vel[p][t][i] = v[t][i % n]; }
        double b = o.optDouble("bpm", bpm), sw = o.optDouble("swing", swing); bpm = num(b, 40, 240, bpm); swing = num(sw, 0, .6f, swing); if (userKit.isEmpty()) kit = clamp(o.optInt("kit", kit), 0, 11);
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
        for (int t = 0; t < 4; t++) if (add[t] != null) { int tr = 8 + t; Arrays.fill(vel[p][tr], (byte) 0); Arrays.fill(chord[p][t], (byte) 0); for (int from = 0; from < bars * 16; from += n * 16) for (int[] x : add[t]) if (from + x[0] < STEPS) step(p, tr, from + x[0], x[1], x[2], 0, x[3]); }
        return name;
    }
    static final String[] FEELS = {"Keys, held", "Keys, bouncing", "Keys and bass", "Keys, bass and pad"};
    /** Spreads up to 16 chords over a pattern's four bars. */
    void chords(int p, java.util.List<int[]> list, int feel) {
        int n = list.size(); if (n == 0) return; int slots = n <= 1 ? 1 : n <= 2 ? 2 : n <= 4 ? 4 : n <= 8 ? 8 : 16, w = STEPS / slots; stretch(p);
        int[] lanes = feel == 3 ? new int[]{CHORDS, BASS, PAD} : feel == 2 ? new int[]{CHORDS, BASS} : new int[]{CHORDS};
        for (int t : lanes) { Arrays.fill(vel[p][t], (byte) 0); Arrays.fill(chord[p][t - 8], (byte) 0); Arrays.fill(ratchet[p][t], (byte) 1); }
        for (int i = 0; i < slots; i++) {
            int[] c = list.get(Math.min(i, n - 1)); int pc = (root + c[0]) % 12, at = i * w, keys = 48 + pc > 57 ? 36 + pc : 48 + pc, low = 24 + pc < 28 ? 36 + pc : 24 + pc;
            if (feel == 1) { for (int s = 0; s < w; s += 8) for (int o : new int[]{0, 3, 6}) if (s + o < w) step(p, CHORDS, at + s + o, keys, o == 6 ? 2 : 3, c[1] + 1, o == 0 ? 96 : 78); }
            else step(p, CHORDS, at, keys, w, c[1] + 1, 92);
            if (feel >= 2) { if (w >= 8) { step(p, BASS, at, low, w / 2, 0, 104); step(p, BASS, at + w * 5 / 8, low, w * 3 / 8, 0, 90); } else step(p, BASS, at, low, w, 0, 100); }
            if (feel == 3) step(p, PAD, at, keys, w, c[1] + 1, 80);
        }
    }
    private void step(int p, int t, int st, int midi, int length, int ch, int v) { note[p][t][st] = (byte) midi; len[p][t][st] = (byte) clamp(length, 1, STEPS); ratchet[p][t][st] = 1; chord[p][t - 8][st] = (byte) ch; vel[p][t][st] = (byte) v; }

    // ---------------------------------------------------------------- arrangement

    private void lane(int i, int k) { kind[i] = k; lanePatch[i] = -1; laneFile[i] = ""; laneName[i] = ""; laneGain[i] = 1; laneMute[i] = laneSolo[i] = false; Arrays.fill(arr[i], (byte) 0); }
    /** A new lane at the bottom; -1 when all are in use. */
    int addLane(int k, int patch, String file, String name) { int i = lanes; if (i >= LANES) return -1; lane(i, k); lanePatch[i] = patch; laneFile[i] = file; laneName[i] = name; lanes = i + 1; return i; }
    void removeLane(int at) {
        int n = lanes; if (at < 0 || at >= n) return;
        for (int i = at; i < n - 1; i++) { kind[i] = kind[i + 1]; lanePatch[i] = lanePatch[i + 1]; laneFile[i] = laneFile[i + 1]; laneName[i] = laneName[i + 1]; laneGain[i] = laneGain[i + 1]; laneMute[i] = laneMute[i + 1]; laneSolo[i] = laneSolo[i + 1]; System.arraycopy(arr[i + 1], 0, arr[i], 0, MAX_BARS); }
        lane(n - 1, 0); lanes = n - 1;
    }
    boolean heard(int l) { if (laneMute[l]) return false; for (int i = 0; i < lanes; i++) if (laneSolo[i]) return laneSolo[l]; return true; }
    /** Bars until the last filled one; 0 for an empty song. */
    int songLength() { for (int b = Math.min(songBars, MAX_BARS) - 1; b >= 0; b--) for (int l = 0; l < lanes; l++) if (arr[l][b] != 0) return b + 1; return 0; }
    /** Which bar of its pattern a cell plays: the same pattern side by side runs on and starts over after its last bar. */
    int barOf(int lane, int bar) { int c = arr[lane][bar], n = 0; while (bar - n - 1 >= 0 && arr[lane][bar - n - 1] == c) n++; return n % Math.max(1, Math.min(4, bars)); }
    void fill(int lane, int from, int count, int cell) { for (int b = Math.max(0, from); b < Math.min(songBars, from + count); b++) arr[lane][b] = (byte) cell; }
    /** Makes room at a bar, moving the rest later. Copies the bars before it when copy is true, else leaves them empty. False when the song is full. */
    boolean insert(int at, int count, boolean copy) {
        if (count <= 0 || songBars + count > MAX_BARS) return false;
        at = clamp(at, 0, songBars); int n = songBars; songBars = n + count;
        for (byte[] a : arr) { System.arraycopy(a, at, a, at + count, n - at); for (int i = 0; i < count; i++) a[at + i] = copy && at - count + i >= 0 ? a[at - count + i] : 0; }
        return true;
    }
    void remove(int at, int count) {
        if (at < 0 || at >= songBars) return;
        count = Math.min(count, songBars - at); int n = songBars;
        for (byte[] a : arr) { System.arraycopy(a, at + count, a, at, n - at - count); Arrays.fill(a, n - count, n, (byte) 0); }
        songBars = Math.max(4, n - count);
    }
    /** A whole song from one or two patterns: {bars, lanes as bits (1 drums, 2 bass, 4 lead, 8 keys, 16 pad), 1 for the hook's pattern}. */
    void build(int[][] plan, int verse, int hook) {
        int n = 0; for (int[] p : plan) n += p[0]; songBars = Math.min(MAX_BARS, Math.max(16, n)); int used = 0; boolean[] take = new boolean[LANES];
        for (int l = 0; l < lanes; l++) { take[l] = kind[l] != AUDIO && (used >> kind[l] & 1) == 0; if (take[l]) { used |= 1 << kind[l]; Arrays.fill(arr[l], (byte) 0); } } // sounds the user added stay as they are
        int at = 0; for (int[] p : plan) { for (int l = 0; l < lanes; l++) if (take[l] && (p[1] >> kind[l] & 1) != 0) fill(l, at, p[0], 1 + (p[2] == 1 ? hook : verse)); at += p[0]; }
    }
    static final String[] PLANS = {"Full song", "Club build and drop", "Short clip"};
    static final int[][][] PLAN = {
        {{4, 24, 0}, {8, 11, 0}, {8, 31, 1}, {8, 27, 0}, {8, 31, 1}, {4, 28, 0}, {8, 31, 1}, {4, 24, 0}},
        {{8, 1, 0}, {8, 3, 0}, {4, 24, 0}, {4, 28, 0}, {16, 31, 1}, {8, 24, 0}, {4, 28, 0}, {16, 31, 1}, {8, 3, 0}},
        {{2, 24, 0}, {8, 31, 0}, {4, 31, 1}, {2, 24, 0}}};

    // ---------------------------------------------------------------- JSON

    /** Compact: each track is a string of 10 hex digit events "SSVVNNLLRR" (step, velocity, note, length, ratchet). */
    JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("v", 1);
            o.put("bpm", r3(bpm));
            o.put("swing", r3(swing));
            o.put("bars", bars);
            o.put("kit", kit);
            o.put("current", current);
            o.put("style", style == null ? "" : style);
            o.put("key", key == null ? "" : key);
            JSONArray pa = new JSONArray();
            for (int x : patch) pa.put(x);
            o.put("patch", pa);
            o.put("gain", floats(gain));
            o.put("pan", floats(pan));
            o.put("send", floats(send));
            o.put("delay", floats(delay));
            o.put("mute", bits(mute));
            o.put("solo", bits(solo));
            JSONArray ch = new JSONArray();
            int[] c = chain;
            if (c != null) for (int x : c) ch.put(x);
            o.put("chain", ch);
            JSONArray ar = new JSONArray();
            for (int l = 0; l < lanes; l++) { byte[] a = arr[l]; StringBuilder b = new StringBuilder(); for (int i = 0; i < songBars; i++) b.append((char) ('0' + a[i])); ar.put(b.toString()); }
            o.put("arr", ar);
            o.put("songBars", songBars);
            JSONArray la = new JSONArray(); for (int i = 0; i < lanes; i++) la.put(new JSONObject().put("kind", kind[i]).put("patch", lanePatch[i]).put("file", laneFile[i]).put("name", laneName[i]).put("gain", r3(laneGain[i])).put("mute", laneMute[i]).put("solo", laneSolo[i])); o.put("lanes", la);
            o.put("attack", r3(attack)); o.put("release", r3(release)); o.put("makeup", r3(makeup));
            o.put("root", root); o.put("scale", Harmony.SCALES[scale]); o.put("userKit", userKit); o.put("chorus", r3(chorus)); o.put("phaser", r3(phaser));
            JSONArray eq = new JSONArray(); for (int i = 0; i < eqN; i++) eq.put(new JSONArray().put(eqType[i]).put(r3(eqF[i])).put(r3(eqG[i])).put(r3(eqQ[i]))); o.put("eq", eq);
            JSONArray cs = new JSONArray();
            for (int p = 0; p < PATTERNS; p++) for (int t = 0; t < 4; t++) { StringBuilder b = new StringBuilder(); for (int i = 0; i < STEPS; i++) if (chord[p][t][i] > 0 && vel[p][8 + t][i] > 0) { hex(b, i); hex(b, chord[p][t][i]); } cs.put(b.toString()); }
            o.put("chords", cs);
            JSONArray cu = new JSONArray();
            for (int p = 0; p < PATTERNS; p++) for (int t = 0; t < 8; t++) { StringBuilder b = new StringBuilder(); for (int i = 0; i < STEPS; i++) if (cut[p][t][i] > 0 && vel[p][t][i] > 0) { hex(b, i); hex(b, cut[p][t][i]); } cu.put(b.toString()); }
            o.put("cut", cu);
            JSONArray fa = new JSONArray(); for (float[] f : fx) fa.put(floats(f)); o.put("fx", fa);
            JSONObject m = new JSONObject();
            m.put("low", r3(low)); m.put("mid", r3(mid)); m.put("high", r3(high));
            m.put("drive", r3(drive)); m.put("glue", r3(glue)); m.put("width", r3(width)); m.put("ceiling", r3(ceiling));
            o.put("master", m);
            JSONArray ps = new JSONArray();
            for (int p = 0; p < PATTERNS; p++) {
                JSONArray ts = new JSONArray();
                boolean any = false;
                for (int t = 0; t < TRACKS; t++) {
                    String s = events(p, t);
                    any |= s.length() > 0;
                    ts.put(s);
                }
                if (any) ps.put(ts); else ps.put(0);
            }
            o.put("p", ps);
        } catch (JSONException ignored) {
            // Only from a non-finite number, which r3 already prevents.
        }
        return o;
    }

    /** Never throws: missing or broken parts keep their defaults, numbers are clamped. */
    static SynthSong from(JSONObject o) {
        SynthSong s = new SynthSong();
        if (o == null) return s;
        try {
            s.bpm = num(o.optDouble("bpm", 120), 40, 240, 120);
            s.swing = num(o.optDouble("swing", 0), 0, .6f, 0);
            s.bars = clamp(o.optInt("bars", 1), 1, 4);
            s.kit = clamp(o.optInt("kit", 0), 0, 11);
            s.current = clamp(o.optInt("current", 0), 0, PATTERNS - 1);
            s.style = o.optString("style", "");
            s.key = o.optString("key", "");
            JSONArray pa = o.optJSONArray("patch");
            if (pa != null) for (int i = 0; i < Math.min(pa.length(), 4); i++) s.patch[i] = clamp(pa.optInt(i, s.patch[i]), 0, 31);
            readFloats(o.optJSONArray("gain"), s.gain, 0, 2);
            readFloats(o.optJSONArray("pan"), s.pan, -1, 1);
            readFloats(o.optJSONArray("send"), s.send, 0, 1);
            readFloats(o.optJSONArray("delay"), s.delay, 0, 1);
            readBits(o.opt("mute"), s.mute);
            readBits(o.opt("solo"), s.solo);
            JSONArray ch = o.optJSONArray("chain");
            if (ch != null) {
                int[] tmp = new int[Math.min(ch.length(), 64)];
                int k = 0;
                for (int i = 0; i < tmp.length; i++) {
                    int x = ch.optInt(i, -1);
                    if (x >= 0 && x < PATTERNS) tmp[k++] = x;
                }
                s.chain = Arrays.copyOf(tmp, k);
            }
            s.keyFrom(s.key);
            s.root = clamp(o.optInt("root", s.root), 0, 11); if (o.has("scale")) s.scale = Harmony.scale(o.optString("scale")); s.userKit = o.optString("userKit", "");
            s.chorus = num(o.optDouble("chorus", 0), 0, 1, 0); s.phaser = num(o.optDouble("phaser", 0), 0, 1, 0);
            JSONArray eq = o.optJSONArray("eq");
            if (eq != null) { s.eqN = clamp(eq.length(), 0, BANDS); for (int i = 0; i < s.eqN; i++) { JSONArray b = eq.optJSONArray(i); if (b == null) continue; s.eqType[i] = clamp(b.optInt(0), 0, 4); s.eqF[i] = num(b.optDouble(1), 20, 20000, 1000); s.eqG[i] = num(b.optDouble(2), -18, 18, 0); s.eqQ[i] = num(b.optDouble(3), .2f, 12, 1); } }
            JSONArray cs = o.optJSONArray("chords");
            if (cs != null) for (int k = 0; k < Math.min(cs.length(), PATTERNS * 4); k++) { String b = cs.optString(k, ""); for (int i = 0; i + 4 <= b.length(); i += 4) { int st = hx(b, i), v = hx(b, i + 2); if (st >= 0 && st < STEPS && v >= 0) s.chord[k / 4][k % 4][st] = (byte) clamp(v, 0, Harmony.CHORDS.length); } }
            JSONArray cu = o.optJSONArray("cut");
            if (cu != null) for (int k = 0; k < Math.min(cu.length(), PATTERNS * 8); k++) { String b = cu.optString(k, ""); for (int i = 0; i + 4 <= b.length(); i += 4) { int st = hx(b, i), v = hx(b, i + 2); if (st >= 0 && st < STEPS && v >= 0) s.cut[k / 8][k % 8][st] = (byte) clamp(v, 0, STEPS); } }
            JSONArray fa = o.optJSONArray("fx");
            if (fa != null) for (int i = 0; i < Math.min(fa.length(), STRIPS); i++) { JSONArray b = fa.optJSONArray(i); if (b == null) continue; for (int k = 0; k < Math.min(b.length(), KNOBS); k++) s.fx[i][k] = num(b.optDouble(k, USUAL[k]), k == PLACE ? -1 : 0, k == LEVEL ? 1.5f : 1, USUAL[k]); }
            s.songBars = clamp(o.optInt("songBars", 16), 4, MAX_BARS);
            s.attack = num(o.optDouble("attack", .35), 0, 1, .35f); s.release = num(o.optDouble("release", .35), 0, 1, .35f); s.makeup = num(o.optDouble("makeup", 0), -12, 12, 0);
            JSONArray la = o.optJSONArray("lanes");
            if (la != null) { s.lanes = 0; for (int i = 0; i < Math.min(la.length(), LANES); i++) { JSONObject x = la.optJSONObject(i); if (x == null) continue; int k = s.addLane(clamp(x.optInt("kind"), 0, AUDIO), clamp(x.optInt("patch", -1), -1, 31), x.optString("file", ""), x.optString("name", "")); s.laneGain[k] = num(x.optDouble("gain", 1), 0, 2, 1); s.laneMute[k] = x.optBoolean("mute"); s.laneSolo[k] = x.optBoolean("solo"); } }
            JSONArray ar = o.optJSONArray("arr");
            if (ar != null) for (int l = 0; l < Math.min(ar.length(), LANES); l++) { String b = ar.optString(l, ""); for (int i = 0; i < Math.min(b.length(), s.songBars); i++) s.arr[l][i] = (byte) clamp(b.charAt(i) - '0', 0, PATTERNS); }
            JSONObject m = o.optJSONObject("master");
            if (m != null) {
                s.low = num(m.optDouble("low", 0), -12, 12, 0);
                s.mid = num(m.optDouble("mid", 0), -12, 12, 0);
                s.high = num(m.optDouble("high", 0), -12, 12, 0);
                s.drive = num(m.optDouble("drive", 0), 0, 1, 0);
                s.glue = num(m.optDouble("glue", .25), 0, 1, .25f);
                s.width = num(m.optDouble("width", 1), 0, 2, 1);
                s.ceiling = num(m.optDouble("ceiling", -1), -12, 0, -1);
            }
            JSONArray ps = o.optJSONArray("p");
            if (ps != null) {
                for (int p = 0; p < Math.min(ps.length(), PATTERNS); p++) {
                    JSONArray ts = ps.optJSONArray(p);
                    if (ts == null) continue;
                    for (int t = 0; t < Math.min(ts.length(), TRACKS); t++) s.readEvents(p, t, ts.optString(t, ""));
                }
            }
        } catch (RuntimeException ignored) {
            // Keep what was read.
        }
        return s;
    }

    private String events(int p, int t) {
        StringBuilder b = new StringBuilder();
        byte[] v = vel[p][t], n = note[p][t], l = len[p][t], r = ratchet[p][t];
        for (int s = 0; s < STEPS; s++) {
            if (v[s] <= 0) continue;
            hex(b, s); hex(b, v[s]); hex(b, n[s]); hex(b, l[s]); hex(b, r[s]);
        }
        return b.toString();
    }

    private void readEvents(int p, int t, String s) {
        if (s == null) return;
        for (int i = 0; i + 10 <= s.length(); i += 10) {
            int st = hx(s, i), v = hx(s, i + 2), n = hx(s, i + 4), l = hx(s, i + 6), r = hx(s, i + 8);
            if (st < 0 || v < 0 || n < 0 || l < 0 || r < 0 || st >= STEPS) continue;
            note[p][t][st] = (byte) clamp(n, 0, 127);
            len[p][t][st] = (byte) clamp(l, 1, STEPS);
            ratchet[p][t][st] = (byte) clamp(r, 1, 4);
            vel[p][t][st] = (byte) clamp(v, 0, 127);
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

    private static int bits(boolean[] a) {
        int m = 0;
        for (int i = 0; i < a.length; i++) if (a[i]) m |= 1 << i;
        return m;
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

    // ---------------------------------------------------------------- shablam

    /** Index of a style by name, ignoring case; -1 when unknown. */
    static int styleIndex(String s) {
        if (s != null) for (int i = 0; i < STYLES.length; i++) if (STYLES[i].equalsIgnoreCase(s.trim())) return i;
        return -1;
    }

    /**
     * Composes a full 4-bar beat into the current pattern and sets tempo, swing, kit, sounds, mix and master.
     * The same style and seed always give the same beat. An unknown style picks one from the seed.
     */
    void shablam(String styleName, long seed) {
        int si = styleIndex(styleName);
        if (si < 0) si = (int) Math.floorMod(seed, (long) STYLES.length);
        Maker m = new Maker(si, seed);
        m.make();
        int p = clamp(current, 0, PATTERNS - 1);
        // Notes first, velocities last, so the engine never plays a new step with an old note.
        for (int t = 0; t < TRACKS; t++) {
            System.arraycopy(m.n[t], 0, note[p][t], 0, STEPS);
            System.arraycopy(m.l[t], 0, len[p][t], 0, STEPS);
            System.arraycopy(m.ra[t], 0, ratchet[p][t], 0, STEPS);
        }
        for (byte[] a : chord[p]) Arrays.fill(a, (byte) 0);
        for (byte[] a : cut[p]) Arrays.fill(a, (byte) 0);
        for (int t = 0; t < TRACKS; t++) System.arraycopy(m.v[t], 0, vel[p][t], 0, STEPS);
        bars = 4;
        bpm = m.bpm;
        swing = m.swing;
        kit = m.kit;
        System.arraycopy(m.patch, 0, patch, 0, 4);
        System.arraycopy(m.gain, 0, gain, 0, TRACKS);
        System.arraycopy(m.pan, 0, pan, 0, TRACKS);
        System.arraycopy(m.send, 0, send, 0, TRACKS);
        System.arraycopy(m.delay, 0, delay, 0, TRACKS);
        Arrays.fill(mute, false);
        Arrays.fill(solo, false);
        low = m.low; mid = m.mid; high = m.high; drive = m.drive; glue = m.glue; width = m.width; ceiling = m.ceiling;
        style = STYLES[si];
        key = NOTES[m.tonic] + " " + MODES[m.mode]; keyFrom(key);
    }

    /** The rule-based composer. One use per beat; everything comes from one seeded Random. */
    private static final class Maker {
        static final int TRAP = 0, DRILL = 1, BOOMBAP = 2, HOUSE = 3, TECHNO = 4, PHONK = 5, WAVE = 6, AMBIENT = 7, LOFI = 8, CINE = 9;
        static final int SEQ = 0, VAR = 1, ECHO = 2, REST = 3;
        static final int[] BPM_LO = {130, 140, 84, 120, 126, 128, 88, 60, 72, 80};
        static final int[] BPM_HI = {150, 146, 96, 126, 134, 145, 108, 72, 88, 96};
        static final float[] SW_LO = {0, 0, .22f, .08f, 0, .04f, 0, 0, .28f, 0};
        static final float[] SW_HI = {.08f, .06f, .38f, .2f, .06f, .14f, .04f, 0, .45f, .02f};
        /** Kits: 0 classic 808, 1 modern trap, 2 drill, 3 phonk, 4 boom bap, 5 house, 6 techno, 7 industrial, 8 lo-fi, 9 cinematic, 10 glitch, 11 Sith. */
        static final int[][] KIT_OF = {{1, 0, 11}, {2, 1}, {4, 8}, {5}, {6, 7}, {3}, {0, 5}, {11, 9, 7}, {8, 4}, {9, 11}};
        /** 0 minor, 1 phrygian, 2 dorian; the first is the favourite. */
        static final int[][] MODE_OF = {{0, 1}, {1, 0}, {2, 0}, {2, 0}, {1, 0}, {1, 0}, {0, 2}, {1, 0}, {2, 0}, {0, 2}};
        /** Bass, lead, chords, pad sounds, assuming SynthPatch groups 8 basses, 8 leads, 8 keys, 8 pads. */
        static final int[][] PATCH_OF = {{0, 8, 16, 24}, {1, 9, 17, 25}, {2, 10, 18, 26}, {3, 11, 19, 27}, {4, 12, 20, 28},
                {5, 13, 21, 29}, {6, 14, 22, 30}, {7, 15, 23, 31}, {3, 10, 18, 26}, {7, 14, 23, 31}};
        static final int[] HUM = {6, 6, 9, 4, 3, 6, 3, 5, 10, 6};
        static final int[] BASS_LO = {29, 29, 33, 33, 33, 29, 33, 28, 33, 28};
        static final int[] LEAD_LO = {67, 64, 64, 67, 57, 67, 64, 60, 64, 62};
        static final int[] CH_LO = {55, 53, 53, 55, 53, 53, 55, 48, 53, 50};
        static final int[] CH_HI = {77, 74, 74, 76, 74, 74, 77, 70, 74, 72};
        static final boolean[] PAD_ON = {true, true, false, true, true, true, true, true, true, true};
        static final int[] LEAD_VEL = {94, 96, 92, 92, 90, 100, 96, 82, 86, 94};
        static final int[][] PROG_MINOR = {{0, 5, 2, 6}, {0, 3, 5, 4}, {0, 6, 5, 6}, {0, 3, 6, 2}, {5, 6, 0, 0}, {0, 5, 3, 4}, {0, 0, 5, 6}, {0, 2, 6, 3}};
        static final int[][] PROG_PHRYG = {{0, 1, 0, 6}, {0, 1, 6, 0}, {0, 3, 1, 0}, {0, 6, 5, 1}, {0, 0, 1, 1}, {0, 5, 1, 0}, {0, 3, 5, 1}};
        static final int[][] PROG_DORIAN = {{0, 3, 0, 3}, {0, 6, 3, 0}, {0, 2, 3, 0}, {1, 4, 0, 0}, {0, 4, 3, 0}, {0, 3, 6, 0}};
        static final String[] L_SPARSE = {"x-----..x-x-----", "......x-x---x---", "x---..x.x-------", "..x-x-..x-------", "x-------....x-x-", "...x--x-x-------", "x--x--x---------"};
        static final String[] L_GROOVE = {"..x-x...x-..x---", "x-.x..x-....x-x-", "....x-x-..x-----", "x-..x-.x--x-----", "..x..x..x-------", ".x-x....x---x-.."};
        static final String[] L_DENSE = {"x..x..x.x..x..x.", "x.xx..x.x.xx..x.", "x..x..x...x.x.x.", "x.x..x.xx..x.x.."};
        static final String[] L_LONG = {"x-------x---x---", "x-----x-x-------", "x---x---x-------", "x-------------x-", "....x-------x---", "x-----------x---"};
        static final int[] ROLL_SPOTS = {3, 6, 7, 7, 10, 11, 14, 15, 15};

        final Random r;
        final int st, spread;
        final byte[][] v = new byte[TRACKS][STEPS], n = new byte[TRACKS][STEPS], l = new byte[TRACKS][STEPS], ra = new byte[TRACKS][STEPS];
        int mode, tonic, kit, leadTonic;
        float bpm, swing;
        boolean seventh;
        final int[] deg = new int[4], root = new int[4];
        final int[][] tdeg = new int[4][], pcs = new int[4][], voi = new int[4][];
        final int[] patch = new int[4];
        final float[] gain = DEF_GAIN.clone(), pan = DEF_PAN.clone(), send = DEF_SEND.clone(), delay = DEF_DELAY.clone();
        float low = 0, mid = 0, high = 0, drive = .08f, glue = .3f, width = 1, ceiling = -1;

        Maker(int style, long seed) {
            st = style;
            spread = HUM[style];
            r = new Random(seed * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL * (style + 1));
        }

        void make() {
            bpm = BPM_LO[st] + r.nextInt(BPM_HI[st] - BPM_LO[st] + 1);
            swing = Math.round((SW_LO[st] + r.nextFloat() * (SW_HI[st] - SW_LO[st])) * 100) / 100f;
            int[] ks = KIT_OF[st];
            kit = r.nextFloat() < .6f ? ks[0] : ks[r.nextInt(ks.length)];
            int[] ms = MODE_OF[st];
            mode = r.nextFloat() < .65f ? ms[0] : ms[r.nextInt(ms.length)];
            tonic = r.nextInt(12);
            System.arraycopy(PATCH_OF[st], 0, patch, 0, 4);
            harmony();
            for (int t = 0; t < TRACKS; t++) {
                Arrays.fill(n[t], (byte) DEF_NOTE[t]);
                Arrays.fill(l[t], (byte) DEF_LEN[t]);
                Arrays.fill(ra[t], (byte) 1);
            }
            Arrays.fill(n[BASS], (byte) root[0]);
            Arrays.fill(n[LEAD], (byte) lp(0));
            Arrays.fill(n[CHORDS], (byte) voi[0][0]);
            Arrays.fill(n[PAD], (byte) voi[0][voi[0].length - 1]);
            switch (st) {
                case TRAP: trap(); bassKick(.3f, 12); if (r.nextBoolean()) roll(1, false, 78); else arp(2, new int[]{0, 1, 2, 1}, 74); break;
                case DRILL: drill(); bassKick(.6f, 12); if (r.nextFloat() < .6f) roll(2, false, 76); else arp(2, new int[]{0, 2, 1, 2}, 72); break;
                case BOOMBAP: boomBap(); bassFollow(); roll(1, false, 80); break;
                case HOUSE: house(); bassOff(); stab(new String[]{"...x..x...x..x..", "..x..x..x...x...", "..x...x...x...x.", "...x..x....x..x."}, 88, 1); break;
                case TECHNO: techno(); bassRoll(); stab(new String[]{"......x.........", "...x......x.....", "..........x..x..", "..x............."}, 84, 2); break;
                case PHONK: phonk(); bassKick(.25f, 8); if (r.nextFloat() < .7f) roll(2, true, 70); break;
                case WAVE: wave(); bassOct(); arp(1, r.nextBoolean() ? new int[]{0, 1, 2, 3} : new int[]{0, 1, 2, 3, 2, 1}, 72); break;
                case AMBIENT: ambient(); bassDrone(true); roll(3, true, 70); break;
                case LOFI: lofi(); bassFollow(); roll(1, false, 74); break;
                default: cine(); bassDrone(false); ostinato(80); break;
            }
            pad();
            lead();
            mix();
        }

        // ------------------------------------------------ harmony

        int semis(int d) { return 12 * Math.floorDiv(d, 7) + SCALES[mode][Math.floorMod(d, 7)]; }
        int pc(int d) { return Math.floorMod(tonic + semis(d), 12); }
        int interval(int a, int b) { return Math.floorMod(semis(b) - semis(a), 12); }
        /** Lead pitch of scale degree d (0 = the lead's tonic). */
        int lp(int d) { return leadTonic + semis(d); }
        /** Bass note k scale steps above the root of a bar. */
        int up(int bar, int k) { return root[bar] + semis(deg[bar] + k) - semis(deg[bar]); }

        void harmony() {
            int[][] progs = mode == 0 ? PROG_MINOR : mode == 1 ? PROG_PHRYG : PROG_DORIAN;
            int[] pr = progs[r.nextInt(progs.length)];
            if (st == AMBIENT) {
                int b = mode == 1 ? 1 : 5;
                for (int i = 0; i < 4; i++) if (pr[i] != 0) { b = pr[i]; break; }
                deg[0] = deg[1] = 0; deg[2] = deg[3] = b;
            } else if (st == TECHNO && r.nextBoolean()) {
                deg[0] = deg[1] = pr[0]; deg[2] = deg[3] = pr[1] != pr[0] ? pr[1] : pr[2];
            } else {
                System.arraycopy(pr, 0, deg, 0, 4);
            }
            seventh = st == BOOMBAP || st == LOFI || st == HOUSE;
            int lo = BASS_LO[st], prev = -1;
            for (int b = 0; b < 4; b++) {
                tdeg[b] = b > 0 && deg[b] == deg[b - 1] ? tdeg[b - 1] : tones(deg[b]);
                pcs[b] = new int[tdeg[b].length];
                for (int i = 0; i < pcs[b].length; i++) pcs[b][i] = pc(tdeg[b][i]);
                voi[b] = b > 0 && deg[b] == deg[b - 1] ? voi[b - 1] : voice(pcs[b], b == 0 ? null : voi[b - 1], CH_LO[st], CH_HI[st]);
                root[b] = near(pcs[b][0], lo, lo + 12, prev < 0 ? lo + 5 : prev);
                prev = root[b];
            }
            leadTonic = near(tonic, LEAD_LO[st], LEAD_LO[st] + 11, LEAD_LO[st]);
        }

        /** Chord tones as scale degrees, root first; never a flat ninth. */
        int[] tones(int d) {
            if (st == AMBIENT) return interval(d, d + 8) == 1 ? new int[]{d, d + 2, d + 4} : new int[]{d, d + 2, d + 4, d + 8};
            if (seventh) {
                if ((st == LOFI || st == BOOMBAP) && r.nextFloat() < .4f && interval(d, d + 8) != 1) return new int[]{d, d + 2, d + 6, d + 8};
                return new int[]{d, d + 2, d + 4, d + 6};
            }
            if (st == WAVE && r.nextFloat() < .35f && interval(d, d + 8) != 1) return new int[]{d, d + 2, d + 4, d + 8};
            return new int[]{d, d + 2, d + 4};
        }

        static int near(int pc, int lo, int hi, int target) {
            int best = -1;
            for (int m = lo; m <= hi; m++)
                if (Math.floorMod(m, 12) == pc && (best < 0 || Math.abs(m - target) < Math.abs(best - target))) best = m;
            return best < 0 ? lo : best;
        }

        /** The voicing in range that moves least from the last one: smooth voice leading. Sorted low to high. */
        static int[] voice(int[] pcs, int[] prev, int lo, int hi) {
            int k = pcs.length, center = (lo + hi) / 2, maxSpan = k > 3 ? 16 : 12;
            int[][] opts = new int[k][];
            for (int i = 0; i < k; i++) {
                int[] tmp = new int[8];
                int c = 0;
                for (int m = lo; m <= hi && c < 8; m++) if (Math.floorMod(m, 12) == pcs[i]) tmp[c++] = m;
                if (c == 0) tmp[c++] = lo + Math.floorMod(pcs[i] - lo, 12);
                opts[i] = Arrays.copyOf(tmp, c);
            }
            int[] idx = new int[k], cur = new int[k], best = null;
            double bestCost = Double.MAX_VALUE;
            while (true) {
                for (int i = 0; i < k; i++) cur[i] = opts[i][idx[i]];
                int[] s = cur.clone();
                Arrays.sort(s);
                int span = s[k - 1] - s[0];
                if (span <= maxSpan) {
                    double sum = 0;
                    for (int x : s) sum += x;
                    double avg = sum / k;
                    double cost = prev == null ? Math.abs(avg - center) + span * .25 : move(s, prev) + Math.abs(avg - center) * .35;
                    if (k > 1 && s[1] - s[0] <= 2 && s[0] < 60) cost += 1.5;
                    if (cost < bestCost) { bestCost = cost; best = s; }
                }
                int i = 0;
                while (i < k && ++idx[i] >= opts[i].length) { idx[i] = 0; i++; }
                if (i == k) break;
            }
            if (best == null) {
                best = new int[k];
                int m = lo;
                for (int i = 0; i < k; i++) {
                    while (Math.floorMod(m, 12) != pcs[i]) m++;
                    best[i] = m++;
                }
                Arrays.sort(best);
            }
            return best;
        }

        static double move(int[] a, int[] b) {
            double m = 0;
            for (int x : a) { int d = 99; for (int y : b) d = Math.min(d, Math.abs(x - y)); m += d; }
            for (int y : b) { int d = 99; for (int x : a) d = Math.min(d, Math.abs(x - y)); m += d; }
            return m;
        }

        /** Bars where a chord starts, then 4; merge joins repeated chords into one block. */
        int[] blocks(boolean merge) {
            int[] b = new int[5];
            int c = 0;
            for (int bar = 0; bar < 4; bar++) if (bar == 0 || !merge || deg[bar] != deg[bar - 1]) b[c++] = bar;
            b[c] = 4;
            return Arrays.copyOf(b, c + 1);
        }

        // ------------------------------------------------ writing steps

        int hum(int base) { return clamp(base + (int) Math.round(r.nextGaussian() * spread), 1, 127); }

        <X> X pick(X[] a) { return a[r.nextInt(a.length)]; }

        void put(int t, int s, int midi, int length, int velocity) {
            if (s < 0 || s >= STEPS) return;
            n[t][s] = (byte) clamp(midi, 0, 127);
            l[t][s] = (byte) clamp(length, 1, STEPS);
            ra[t][s] = 1;
            v[t][s] = (byte) clamp(velocity, 1, 127);
        }

        void hit(int t, int s, int velocity, int rolls) {
            if (s < 0 || s >= STEPS) return;
            put(t, s, 60, 1, velocity);
            ra[t][s] = (byte) clamp(rolls, 1, 4);
        }

        /** One bar of a drum: X accent, x hit, o ghost, 2-4 a roll; acc lifts downbeats and softens off 16ths. */
        void row(int t, int bar, String p, int base, int acc) {
            for (int i = 0; i < 16 && i < p.length(); i++) {
                char c = p.charAt(i);
                if (c == '.') continue;
                int s = bar * 16 + i, b = base + (i % 4 == 0 ? acc : i % 2 == 1 ? -acc : 0);
                if (c == 'X') hit(t, s, hum(b + 14), 1);
                else if (c == 'x') hit(t, s, hum(b), 1);
                else if (c == 'o') hit(t, s, hum(b * 2 / 5), 1);
                else if (c >= '2' && c <= '4') hit(t, s, hum(b - 6), c - '0');
            }
        }

        void ghosts(int t, int bar, int[] spots, int count, int base) {
            for (int i = 0; i < count; i++) {
                int s = bar * 16 + spots[r.nextInt(spots.length)];
                if (v[t][s] == 0) hit(t, s, hum(base), 1);
            }
        }

        /** Hi-hat rolls near the ends of phrases. */
        void rolls(int bar, int count, int base, boolean triplets) {
            for (int i = 0; i < count; i++) {
                int s = bar * 16 + ROLL_SPOTS[r.nextInt(ROLL_SPOTS.length)];
                if (v[OPEN][s] != 0) continue;
                hit(HAT, s, hum(base - 6), triplets ? 3 : 2 + r.nextInt(3));
            }
        }

        /** A rising hat run through the last beat of a bar. */
        void run(int bar, int base) {
            int[] k = {2, 3, 3, 4};
            for (int i = 0; i < 4; i++) {
                int s = bar * 16 + 12 + i;
                v[OPEN][s] = 0;
                hit(HAT, s, hum(base - 18 + i * 8), k[i]);
            }
        }

        void open(int s, int base) {
            v[HAT][s] = 0;
            hit(OPEN, s, hum(base), 1);
        }

        // ------------------------------------------------ drums per style

        void trap() {
            String[] kicks = {"x.....x...x.....", "x......x..x.....", "x..x......x..x..", "x.....x.......x.", "x......x.....x..", "x..x.....x......"};
            String ka = pick(kicks), kb = pick(kicks);
            String hats = pick(new String[]{"x.x.x.x.x.x.x.x.", "xxxxxxxxxxxxxxxx", "x.xxx.x.x.xxx.x.", "x.x.x.xxx.x.x.xx"});
            String perc = pick(new String[]{"...........x....", "...x.......x....", "......x.......x."});
            boolean clap = r.nextFloat() < .8f, usePerc = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 || (b == 1 && r.nextBoolean()) ? kb : ka, 112, 0);
                row(SNARE, b, "........X.......", 106, 0);
                if (clap) row(CLAP, b, "........x.......", 100, 0);
                row(HAT, b, hats, 90, 10);
                rolls(b, b % 2 == 1 ? 2 : 1, 90, false);
                if (b % 2 == 1) ghosts(SNARE, b, new int[]{11, 13, 15}, 1, 46);
                if (usePerc && b % 2 == 1) row(PERC, b, perc, 74, 0);
            }
            if (r.nextFloat() < .4f) open(30, 80);
            if (r.nextFloat() < .45f) run(3, 92);
            if (r.nextBoolean()) hit(FX, 0, hum(96), 1);
        }

        void drill() {
            String[] kicks = {"x.........x.....", "x......x........", "x.....x....x....", "x..x......x.....", "x.....x..x......"};
            String ka = pick(kicks), kb = pick(kicks);
            String late = pick(new String[]{"........X.....x.", "........X..x....", "........X....x.."});
            String hats = pick(new String[]{"x..x..x.x..x..x.", "x..x..x...x..x..", "x.x..x.x.x..x.x.", "x..x.x..x..x.x.."});
            String perc = pick(new String[]{"......x.......x.", "...x.......x....", "..........x....."});
            boolean clap = r.nextFloat() < .7f, usePerc = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 ? kb : ka, 110, 0);
                row(SNARE, b, b % 2 == 0 ? "........X......." : late, 104, 0);
                if (clap) row(CLAP, b, "........x.......", 96, 0);
                row(HAT, b, hats, 88, 8);
                rolls(b, 1 + b % 2, 88, true);
                if (r.nextBoolean()) ghosts(SNARE, b, new int[]{3, 5, 13}, 1, 40);
                if (usePerc && b > 0) row(PERC, b, perc, 70, 0);
            }
            if (r.nextFloat() < .3f) open(58, 78);
            if (r.nextFloat() < .4f) hit(FX, 0, hum(94), 1);
        }

        void boomBap() {
            String[] kicks = {"x.........x.....", "x......x..x.....", "x.........xx....", "x..x......x.....", "x.x.......x..x.."};
            String ka = pick(kicks), kb = pick(kicks);
            boolean tamb = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 || (b == 1 && r.nextBoolean()) ? kb : ka, 108, 0);
                row(SNARE, b, "....X.......X...", 104, 0);
                ghosts(SNARE, b, new int[]{3, 7, 9, 11, 15}, 1 + r.nextInt(2), 32);
                row(HAT, b, "x.x.x.x.x.x.x.x.", 80, 12);
                if (r.nextFloat() < .4f) hit(HAT, b * 16 + 15, hum(42), 1);
                if (tamb) row(PERC, b, "....x.......x...", 58, 0);
            }
            if (r.nextFloat() < .6f) { open(30, 74); open(62, 74); }
            if (r.nextBoolean() && v[KICK][63] == 0) hit(KICK, 63, hum(56), 1);
        }

        void house() {
            String closed = r.nextBoolean() ? "xx.xxx.xxx.xxx.x" : ".x.x.x.x.x.x.x.x";
            String[] percs = {"...x..x....x..x.", "..x....x..x...x.", "......x..x....x.", "...x...x.x....x."};
            String pa = pick(percs), pb = pick(percs);
            boolean kickFill = r.nextFloat() < .4f;
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 && kickFill ? "x...x...x...x..o" : "x...x...x...x...", 112, 0);
                row(CLAP, b, "....x.......x...", 100, 0);
                row(OPEN, b, "..x...x...x...x.", 80, 0);
                row(HAT, b, closed, 62, 10);
                row(PERC, b, b == 3 ? pb : pa, 66, 0);
            }
            if (r.nextBoolean()) row(SNARE, 3, "............x.xx", 70, 0);
            if (r.nextBoolean()) hit(FX, 0, hum(90), 1);
        }

        void techno() {
            boolean clap = r.nextFloat() < .6f, kickFill = r.nextFloat() < .3f;
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 && kickFill ? "x...x...x...x.x." : "x...x...x...x...", 116, 0);
                if (clap) row(CLAP, b, "....x.......x...", 92, 0);
                else row(SNARE, b, "....x.......x...", 72, 0);
                row(OPEN, b, "..x...x...x...x.", 84, 0);
                row(HAT, b, "xx.xxx.xxx.xxx.x", 64, 12);
            }
            // A 3 (or 5) step loop against the 4/4 grid: hypnotic, shifts every bar.
            int per = r.nextFloat() < .7f ? 3 : 5, off = r.nextInt(per);
            for (int s = 0; s < STEPS; s++) if (s % per == off && r.nextFloat() > .12f) hit(PERC, s, hum(s % 4 == 0 ? 82 : 64), 1);
            if (r.nextFloat() < .6f) hit(FX, 0, hum(92), 1);
            if (r.nextFloat() < .3f) hit(FX, 32, hum(76), 1);
        }

        void phonk() {
            String[] kicks = {"x..x..x...x..x..", "x.....x.x.....x.", "x..x....x.x..x..", "x.x...x...x..x.."};
            String ka = pick(kicks), kb = pick(kicks);
            String bell = pick(new String[]{"x..x..x.x..x..x.", "..x..x..x..x.x..", "x..x..x...x.x..."});
            boolean snare = r.nextFloat() < .6f, cowbell = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 ? kb : ka, 114, 0);
                row(CLAP, b, "....X.......X...", 106, 0);
                if (snare) row(SNARE, b, "....x.......x...", 92, 0);
                row(HAT, b, "x.x.x.x.x.x.x.x.", 86, 10);
                if (r.nextBoolean()) rolls(b, 1, 86, false);
                if (cowbell) row(PERC, b, bell, 82, 6);
                else if (b % 2 == 1) row(PERC, b, "......x.......x.", 70, 0);
            }
            if (r.nextBoolean()) { open(30, 80); open(62, 80); }
            if (r.nextBoolean()) hit(FX, 0, hum(96), 1);
        }

        void wave() {
            String kick = pick(new String[]{"x.......x.......", "x...x...x...x...", "x.......x.x....."});
            boolean sixteenths = r.nextBoolean(), clap = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, kick, 110, 0);
                row(SNARE, b, "....X.......X...", 106, 0);
                if (clap) row(CLAP, b, "....x.......x...", 92, 0);
                if (sixteenths) row(HAT, b, "xxxxxxxxxxxxxxxx", 70, 14);
                else row(HAT, b, "x.x.x.x.x.x.x.x.", 72, 8);
            }
            if (r.nextBoolean()) row(PERC, 3, "............Xxxx", 92, 0);
            else if (r.nextFloat() < .4f) open(62, 76);
            if (r.nextFloat() < .4f) hit(FX, 0, hum(90), 1);
        }

        void ambient() {
            hit(KICK, 0, hum(96), 1);
            if (r.nextBoolean()) hit(KICK, 32, hum(84), 1);
            if (r.nextFloat() < .3f) hit(KICK, 44, hum(58), 1);
            if (r.nextFloat() < .4f) { hit(SNARE, 24, hum(60), 1); hit(SNARE, 56, hum(64), 1); }
            if (r.nextBoolean()) {
                int k = 3 + r.nextInt(3);
                for (int i = 0; i < k; i++) { int s = 16 + r.nextInt(32); if (v[HAT][s] == 0) hit(HAT, s, 38 + r.nextInt(18), 1); }
            }
            int k = 4 + r.nextInt(4);
            for (int i = 0; i < k; i++) { int s = r.nextInt(STEPS) | 1; if (v[PERC][s] == 0) hit(PERC, s, 50 + r.nextInt(30), 1); }
            hit(FX, 0, hum(90), 1);
            if (r.nextFloat() < .4f) hit(FX, 32, hum(72), 1);
        }

        void lofi() {
            String[] kicks = {"x......x..x.....", "x.........x.....", "x..x......x.....", "x.....x...x..x.."};
            String ka = pick(kicks), kb = pick(kicks);
            boolean shaker = r.nextFloat() < .4f;
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 ? kb : ka, 96, 0);
                row(SNARE, b, "....x.......x...", 88, 0);
                if (r.nextBoolean()) ghosts(SNARE, b, new int[]{7, 9, 15}, 1, 28);
                row(HAT, b, "x.x.x.x.x.x.x.x.", 64, 10);
                if (r.nextFloat() < .25f) v[HAT][b * 16 + 2 + 4 * r.nextInt(4)] = 0; // a lazy, missing hat
                if (r.nextFloat() < .4f) hit(HAT, b * 16 + 15, hum(34), 1);
                if (shaker) row(PERC, b, "..x...x...x...x.", 42, 0);
            }
            if (r.nextFloat() < .3f) open(62, 66);
            if (r.nextBoolean()) hit(FX, 0, hum(70), 1);
        }

        void cine() {
            row(KICK, 0, "X.......x.......", 112, 0);
            row(KICK, 1, "x.....x.x.......", 108, 0);
            row(KICK, 2, "X.......x.......", 112, 0);
            row(KICK, 3, "x.......x...x.x.", 110, 0);
            String taiko = pick(new String[]{"x..x..x.x..x..x.", "x...x..xx...x...", "x.x...x.x.x...x."});
            row(PERC, 0, "x.......x.......", 84, 0);
            for (int b = 1; b < 4; b++) row(PERC, b, taiko, 90, 8);
            row(PERC, 3, "............xxxx", 88, 0);
            if (r.nextFloat() < .7f) for (int b = 1; b < 3; b++) row(SNARE, b, "........X.......", 100, 0);
            int[] k = {1, 1, 2, 2, 3, 3, 4, 4};
            for (int i = 0; i < 8; i++) hit(SNARE, 56 + i, hum(50 + i * 8), k[i]);
            hit(FX, 0, hum(112), 1);
            if (r.nextBoolean()) hit(FX, 32, hum(80), 1);
        }

        // ------------------------------------------------ bass

        static int next(int[] line, int s) {
            int x = s + 1;
            while (x < STEPS && line[x] < 0) x++;
            return x;
        }

        void flush(int t, int[] line, int maxLen, int gap, int base) {
            for (int s = 0; s < STEPS; s++) {
                if (line[s] < 0) continue;
                int ln = clamp(next(line, s) - s - gap, 1, maxLen);
                put(t, s, line[s], ln, hum(base + (s % 16 == 0 ? 8 : 0)));
            }
        }

        int[] emptyLine() { int[] a = new int[STEPS]; Arrays.fill(a, -1); return a; }

        /** An 808 that lands on every kick and rings until the next, with octave pops and slides. */
        void bassKick(float glide, int maxLen) {
            int[] line = emptyLine();
            for (int s = 0; s < STEPS; s++) if (v[KICK][s] > 0) line[s] = root[s / 16];
            for (int b = 0; b < 4; b++) line[b * 16] = root[b];
            for (int s = 1; s < STEPS; s++)
                if (line[s] >= 0 && s % 16 != 0 && r.nextFloat() < .18f) line[s] = up(s / 16, r.nextBoolean() ? 7 : 4);
            for (int s = 0; s < STEPS; s++) {
                if (line[s] < 0) continue;
                int nx = next(line, s);
                if (nx - s >= 6 && r.nextFloat() < glide) {
                    int g = nx - 2, b = g / 16;
                    int[] moves = mode == 1 && deg[b] == 0 ? new int[]{1, 7, -1} : new int[]{7, 4, -1, 2};
                    line[g] = up(b, moves[r.nextInt(moves.length)]);
                    s = g;
                }
            }
            if (r.nextFloat() < .4f) { line[62] = up(3, 7); line[63] = up(3, 4); }
            flush(BASS, line, maxLen, 0, 108);
        }

        /** Boom bap and lo-fi: on the kicks, with fifths, octaves and a step into each new chord. */
        void bassFollow() {
            int[] line = emptyLine();
            for (int s = 0; s < STEPS; s++) if (v[KICK][s] > 0) line[s] = root[s / 16];
            for (int b = 0; b < 4; b++) {
                line[b * 16] = root[b];
                if (r.nextFloat() < .4f) {
                    int s = b * 16 + (r.nextBoolean() ? 7 : 14);
                    if (line[s] < 0) line[s] = up(b, r.nextBoolean() ? 4 : 7);
                }
                if (b < 3 && line[b * 16 + 15] < 0 && r.nextFloat() < .4f)
                    line[b * 16 + 15] = root[b + 1] + semis(deg[b + 1] + (r.nextBoolean() ? -1 : 1)) - semis(deg[b + 1]);
            }
            flush(BASS, line, 6, 1, 100);
        }

        /** House: the bass answers the kick on the offbeats. */
        void bassOff() {
            String tp = pick(new String[]{"..x...x...x...x.", "..x..x.x..x...x.", "..x...xx..x...x.", ".xx...x..xx...x."});
            int[] line = emptyLine();
            for (int b = 0; b < 4; b++) {
                int k = 0;
                for (int i = 0; i < 16; i++) {
                    if (tp.charAt(i) != 'x') continue;
                    float x = r.nextFloat();
                    line[b * 16 + i] = k % 4 == 3 && x < .5f ? up(b, 7) : x > .88f ? up(b, 4) : root[b];
                    k++;
                }
            }
            flush(BASS, line, 2, 0, 100);
        }

        /** Techno: rolling 16ths between the kicks. */
        void bassRoll() {
            String beat = pick(new String[]{".xxx", "..xx", ".x.x", "..x.", ".xx."});
            int[] line = emptyLine();
            for (int s = 0; s < STEPS; s++) if (beat.charAt(s % 4) == 'x') line[s] = r.nextFloat() < .12f ? up(s / 16, 7) : root[s / 16];
            flush(BASS, line, 1, 0, 96);
        }

        /** Synthwave: driving octaves or a pulsing 16th root. */
        void bassOct() {
            boolean pulse = r.nextFloat() < .4f;
            for (int s = 0; s < STEPS; s += pulse ? 1 : 2) {
                int b = s / 16;
                int midi = pulse ? root[b] : (s / 2) % 2 == 1 ? root[b] + 12 : root[b];
                put(BASS, s, midi, 1, hum(s % 4 == 0 ? 104 : 88));
            }
        }

        void bassDrone(boolean merge) {
            int[] bl = blocks(merge);
            for (int i = 0; i + 1 < bl.length; i++) put(BASS, bl[i] * 16, root[bl[i]], (bl[i + 1] - bl[i]) * 16, hum(96));
            if (!merge) for (int b = 0; b < 4; b++) if (r.nextFloat() < .35f) put(BASS, b * 16 + 8, root[b], 8, hum(84));
            if (!merge) for (int b = 0; b < 4; b++) if (v[BASS][b * 16 + 8] > 0) l[BASS][b * 16] = 8;
        }

        // ------------------------------------------------ chords and pad

        /** Rolled chords, low to high, ringing to the end of the chord. */
        void roll(int spacing, boolean merge, int base) {
            int[] bl = blocks(merge);
            for (int i = 0; i + 1 < bl.length; i++) {
                int s0 = bl[i] * 16, end = bl[i + 1] * 16;
                int[] vc = voi[bl[i]];
                for (int k = 0; k < vc.length; k++) {
                    int s = s0 + k * spacing;
                    if (s >= end) break;
                    put(CHORDS, s, vc[k], end - s, hum(base - k * 4));
                }
            }
        }

        void arp(int rate, int[] shape, int base) {
            for (int b = 0; b < 4; b++) {
                int[] vc = voi[b];
                int[] seq = Arrays.copyOf(vc, vc.length + 1);
                seq[vc.length] = vc[0] + 12;
                int i = 0;
                for (int s = 0; s < 16; s += rate) {
                    int idx = Math.min(shape[i % shape.length], seq.length - 1);
                    put(CHORDS, b * 16 + s, seq[idx], rate, hum(base + (s % 4 == 0 ? 8 : 0)));
                    i++;
                }
            }
        }

        void stab(String[] templates, int base, int length) {
            String tp = pick(templates);
            for (int b = 0; b < 4; b++) {
                int[] vc = voi[b];
                int top = vc.length - 1;
                int[] order = {top, Math.min(1, top), top, 0};
                int k = 0;
                for (int i = 0; i < 16; i++) {
                    if (tp.charAt(i) != 'x') continue;
                    put(CHORDS, b * 16 + i, vc[order[k % 4]], length, hum(base));
                    k++;
                }
            }
        }

        /** Cinematic strings: low, high, middle, high in 8ths. */
        void ostinato(int base) {
            for (int b = 0; b < 4; b++) {
                int[] vc = voi[b];
                int top = vc.length - 1;
                int[] order = {0, top, Math.min(1, top), top};
                for (int i = 0; i < 8; i++) put(CHORDS, b * 16 + i * 2, vc[order[i % 4]], 2, hum(base + (i % 2 == 0 ? 8 : 0)));
            }
        }

        /** One held inner voice per chord, moving as little as it can. */
        void pad() {
            if (!PAD_ON[st]) return;
            int lo = st == AMBIENT ? 50 : 55, hi = lo + 17, center = lo + 8, prev = -1;
            int[] bl = blocks(true);
            for (int i = 0; i + 1 < bl.length; i++) {
                int b = bl[i], best = -1;
                double bestCost = Double.MAX_VALUE;
                for (int k = 0; k < pcs[b].length; k++)
                    for (int m = lo; m <= hi; m++) {
                        if (Math.floorMod(m, 12) != pcs[b][k]) continue;
                        double cost = (prev < 0 ? Math.abs(m - center) : Math.abs(m - prev)) + (k == 0 ? 2 : 0);
                        if (cost < bestCost) { bestCost = cost; best = m; }
                    }
                if (best < 0) continue;
                put(PAD, b * 16, best, (bl[i + 1] - b) * 16, hum(88));
                prev = best;
            }
        }

        // ------------------------------------------------ lead

        boolean isTone(int d, int bar) {
            int m = Math.floorMod(d, 7);
            for (int t : tdeg[bar]) if (Math.floorMod(t, 7) == m) return true;
            return false;
        }

        /** Nearest chord tone, preferring to fall: tension resolves down. */
        int snap(int d, int bar) {
            for (int dist = 0; dist < 4; dist++) {
                if (isTone(d - dist, bar)) return d - dist;
                if (isTone(d + dist, bar)) return d + dist;
            }
            return d;
        }

        static int norm(int x) { x = Math.floorMod(x, 7); return x > 3 ? x - 7 : x; }

        int[] vary(int[] od, int cnt) {
            int[] c = od.clone();
            c[cnt - 1] += (r.nextBoolean() ? 1 : -1) * (1 + r.nextInt(2));
            if (cnt > 2 && r.nextFloat() < .4f) c[cnt - 2] += r.nextBoolean() ? 1 : -1;
            return c;
        }

        void place(int bar, int[] os, int[] ol, int[] od, int cnt, int shift, int from) {
            for (int i = from; i < cnt; i++) {
                int d = clamp(od[i] + shift, -3, 10);
                if (os[i] % 4 == 0 || ol[i] >= 3 || i == cnt - 1) d = snap(d, bar);
                put(LEAD, bar * 16 + os[i], lp(d), ol[i], hum(LEAD_VEL[st] + (os[i] % 4 == 0 ? 6 : 0) + (i == from ? 4 : 0)));
            }
        }

        /** Bar 4: the first half of the motif, then it comes home to the key's root (or the nearest chord tone). */
        void cadence(int[] os, int[] ol, int[] od, int cnt) {
            int last = -1, lastD = od[0];
            for (int i = 0; i < cnt && os[i] < 8; i++) last = os[i];
            int e = last <= 5 ? 8 : 10;
            boolean approach = last >= 0 && e - last >= 4 && r.nextBoolean();
            int limit = approach ? e - 2 : e;
            for (int i = 0; i < cnt && os[i] < 8; i++) {
                int d = clamp(od[i], -3, 10);
                if (os[i] % 4 == 0 || ol[i] >= 3) d = snap(d, 3);
                put(LEAD, 48 + os[i], lp(d), Math.min(ol[i], limit - os[i]), hum(LEAD_VEL[st] + (os[i] % 4 == 0 ? 6 : 0)));
                lastD = d;
            }
            int home = snap(Math.abs(lastD) <= Math.abs(lastD - 7) ? 0 : 7, 3);
            if (approach) put(LEAD, 48 + e - 2, lp(home + 1), 2, hum(LEAD_VEL[st] - 8));
            put(LEAD, 48 + e, lp(home), 16 - e - (r.nextBoolean() ? 0 : 2), hum(LEAD_VEL[st] - 2));
        }

        /** A short motif in bar 1, answered and varied over 4 bars. */
        void lead() {
            String[] fam;
            int[] forms;
            switch (st) {
                case TRAP: fam = r.nextFloat() < .7f ? L_SPARSE : L_LONG; forms = new int[]{SEQ, VAR, ECHO}; break;
                case DRILL: fam = L_SPARSE; forms = new int[]{VAR, ECHO}; break;
                case BOOMBAP: fam = L_GROOVE; forms = new int[]{SEQ, ECHO, VAR}; break;
                case HOUSE: fam = L_GROOVE; forms = new int[]{ECHO, SEQ}; break;
                case TECHNO: fam = L_DENSE; forms = new int[]{VAR}; break;
                case PHONK: fam = L_DENSE; forms = new int[]{VAR, SEQ}; break;
                case WAVE: fam = r.nextBoolean() ? L_LONG : L_GROOVE; forms = new int[]{SEQ, VAR}; break;
                case AMBIENT: fam = L_LONG; forms = new int[]{REST}; break;
                case LOFI: fam = L_GROOVE; forms = new int[]{ECHO, SEQ, VAR}; break;
                default: fam = L_LONG; forms = new int[]{SEQ}; break;
            }
            String rh = pick(fam);
            int[] os = new int[16], ol = new int[16];
            int cnt = 0;
            for (int i = 0; i < 16; i++) {
                if (rh.charAt(i) != 'x') continue;
                if (st == TECHNO && cnt > 0 && (cnt >= 6 || r.nextFloat() < .35f)) continue;
                int j = i + 1;
                while (j < 16 && rh.charAt(j) == '-') j++;
                os[cnt] = i;
                ol[cnt] = j - i;
                cnt++;
            }
            if (cnt == 0) return;
            // Contour: mostly steps, a few skips, rising then falling, kept in a singable range.
            int[] od = new int[cnt];
            int[] t0 = tdeg[0];
            int d = Math.floorMod(t0[r.nextInt(Math.min(3, t0.length))], 7);
            if (d < 2 && r.nextBoolean()) d += 7;
            od[0] = d;
            for (int i = 1; i < cnt; i++) {
                float x = r.nextFloat();
                int step = x < .45f ? 1 : x < .7f ? 2 : x < .82f ? 0 : x < .94f ? 3 : 4;
                int dir = i <= cnt / 2 ? (r.nextFloat() < .65f ? 1 : -1) : (r.nextFloat() < .65f ? -1 : 1);
                if (od[i - 1] >= 7) dir = -1;
                if (od[i - 1] <= 0) dir = 1;
                od[i] = clamp(od[i - 1] + dir * step, -2, 9);
            }
            int form = forms[r.nextInt(forms.length)];
            place(0, os, ol, od, cnt, 0, 0);
            switch (form) {
                case SEQ: place(1, os, ol, od, cnt, norm(deg[1] - deg[0]), 0); break;
                case VAR: place(1, os, ol, vary(od, cnt), cnt, 0, 0); break;
                case ECHO: place(1, os, ol, od, cnt, 0, Math.max(0, cnt - 2)); break;
                default: break;
            }
            if (form == REST) { place(2, os, ol, vary(od, cnt), cnt, 0, 0); return; }
            place(2, os, ol, od, cnt, 0, 0);
            if (st == TECHNO || st == PHONK) { place(3, os, ol, vary(od, cnt), cnt, 0, 0); return; }
            cadence(os, ol, od, cnt);
        }

        // ------------------------------------------------ mix

        void mix() {
            float hp = .12f + r.nextFloat() * .14f;
            boolean flip = r.nextBoolean();
            pan[HAT] = flip ? -hp : hp;
            pan[OPEN] = pan[HAT] * 1.2f;
            pan[PERC] = -pan[HAT] * 1.4f;
            pan[LEAD] = flip ? .06f : -.06f;
            pan[CHORDS] = -pan[LEAD] * 1.5f;
            switch (st) {
                case TRAP: gain[KICK] = .85f; gain[BASS] = .88f; gain[HAT] = .45f; gain[LEAD] = .55f; delay[LEAD] = .22f; send[CHORDS] = .3f;
                    low = 1.5f; drive = .12f; break;
                case DRILL: gain[BASS] = .88f; gain[HAT] = .45f; send[CHORDS] = .35f; delay[LEAD] = .18f; low = 1.5f; drive = .12f; break;
                case BOOMBAP: gain[SNARE] = .8f; gain[HAT] = .45f; gain[BASS] = .75f; send[CHORDS] = .2f; send[SNARE] = .1f;
                    low = 1; high = -1; drive = .15f; glue = .35f; break;
                case HOUSE: gain[OPEN] = .4f; gain[BASS] = .72f; gain[PAD] = .35f; delay[CHORDS] = .25f; send[CHORDS] = .25f;
                    glue = .4f; width = 1.1f; break;
                case TECHNO: gain[KICK] = .95f; gain[PERC] = .45f; delay[PERC] = .25f; delay[CHORDS] = .45f; send[CHORDS] = .35f;
                    gain[PAD] = .3f; gain[BASS] = .72f; glue = .45f; drive = .12f; low = 1; break;
                case PHONK: gain[BASS] = .9f; gain[PERC] = .55f; drive = .35f; low = 2; high = .5f; glue = .4f; break;
                case WAVE: send[SNARE] = .45f; send[CLAP] = .45f; delay[LEAD] = .3f; send[LEAD] = .3f; send[CHORDS] = .4f;
                    delay[CHORDS] = .15f; width = 1.25f; high = 1; break;
                case AMBIENT: gain[KICK] = .75f; send[KICK] = .25f; send[PERC] = .6f; send[SNARE] = .6f; send[HAT] = .4f;
                    send[LEAD] = .6f; delay[LEAD] = .35f; send[CHORDS] = .55f; send[PAD] = .7f; gain[PAD] = .55f; send[FX] = .6f;
                    width = 1.35f; glue = .15f; drive = .04f; low = .5f; high = -1; break;
                case LOFI: gain[KICK] = .8f; gain[SNARE] = .65f; gain[HAT] = .38f; gain[BASS] = .7f; send[CHORDS] = .25f;
                    high = -3.5f; low = 1; drive = .22f; glue = .35f; width = .9f; break;
                default: gain[PERC] = .7f; send[PERC] = .35f; send[SNARE] = .4f; send[FX] = .45f; send[CHORDS] = .4f;
                    gain[PAD] = .5f; send[PAD] = .6f; send[LEAD] = .45f; width = 1.3f; drive = .06f; break;
            }
        }
    }
}
