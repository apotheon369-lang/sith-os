package com.sith.os;
import java.io.*; import java.util.*;
/** Off-phone check of Synthia's sound: every style and patch, peaks, clicks, silence and speed. */
public class SynthTest {
    static String err = "";
    static void check(boolean ok, String what) { if (!ok) err += " [" + what + "]"; }
    static float[] run(SynthCore c, int frames) { float[] o = new float[frames * 2]; c.render(o, frames); return o; }
    static double[] stat(float[] o, float ceil) { double pk = 0, s = 0, dc = 0, jump = 0; for (int i = 0; i < o.length; i++) { float x = o[i]; if (x != x || Float.isInfinite(x)) err += " NaN"; pk = Math.max(pk, Math.abs(x)); s += x * x; dc += x; if (i > 1) jump = Math.max(jump, Math.abs(x - o[i - 2])); } return new double[]{pk, Math.sqrt(s / o.length), dc / o.length, jump}; }
    public static void main(String[] a) throws Exception {
        float[][][] kits = new float[12][8][]; for (int k = 0; k < 12; k++) for (int p = 0; p < 8; p++) kits[k][p] = SynthKits.render(k, p);
        for (String st : SynthSong.STYLES) {
            SynthSong s = SynthSong.fresh(); s.shablam(st, 7); SynthCore c = new SynthCore(); c.song = s; c.kit = kits[s.kit]; run(c, 4800);
            int n = (int) (64 * 48000 * 15 / s.bpm) / 16 * 16; c.play(64, false); long t = System.nanoTime(); float[] o = run(c, n); double cpu = (System.nanoTime() - t) / 1e9 / (n / 48000.0);
            double[] q = stat(o, 0); float ceil = (float) Math.pow(10, s.ceiling / 20); float[] tail = run(c, 48000 * 10 / 16 * 16); double end = 0; for (int i = tail.length - 9600; i < tail.length; i++) end = Math.max(end, Math.abs(tail[i]));
            System.out.printf("%-13s bpm %.0f peak %.3f ceil %.3f rms %.1f dB dc %.4f jump %.2f cpu %.1f%% end %.5f busy %b%n", st, s.bpm, q[0], ceil, 20 * Math.log10(q[1]), q[2], q[3], cpu * 100, end, c.busy());
            if (q[0] > ceil + .001 || end > .002 || c.busy() || q[1] < .02) err += " " + st;
            if (a.length > 0) wav(new File(a[0], st.replace(' ', '-') + ".wav"), o);
        }
        for (int i = 0; i < 32; i++) {
            SynthSong s = SynthSong.fresh(); int y = i / 8; double A4 = 432; s.patch[y] = i; Arrays.fill(s.send, 0); Arrays.fill(s.delay, 0); s.glue = 0; s.drive = 0; s.ceiling = 0; SynthCore c = new SynthCore(); c.song = s; run(c, 48000);
            int m = new int[]{36, 72, 60, 60}[y]; c.noteOn(y, m, .8f, -1); float[] o = run(c, 48000); c.noteOff(y, m); float[] r = run(c, 48000 * 8); double[] q = stat(o, 1); double end = 0; for (int k = r.length - 9600; k < r.length; k++) end = Math.max(end, Math.abs(r[k]));
            // pitch by autocorrelation of the mid signal, around the expected period
            double f0 = 432 * Math.pow(2, (m - 69) / 12.0), best = -1, bf = 0; int from = 2 * 9600; for (double cents = -80; cents <= 80; cents += 4) { double P = 48000 / (f0 * Math.pow(2, cents / 1200)) * Math.max(1, Math.round(f0 / 60)), v = 0; for (int k = 0; k < 9600; k++) { double x = from / 2 + k + P; int b = (int) x; double fr = x - b; v += (o[(from / 2 + k) * 2]) * (o[b * 2] * (1 - fr) + o[b * 2 + 2] * fr); } if (v > best) { best = v; bf = cents; } }
            System.out.printf("%2d %-18s peak %.3f rms %.1f dB jump %.2f tune %+.0f end %.5f%n", i, SynthPatch.NAMES[i], q[0], 20 * Math.log10(q[1] + 1e-9), q[3], bf, end);
            if (q[0] < .03 || q[0] > 1 || end > .002 || c.busy()) err += " patch" + i;
        }
        // arrangement: lanes silent where empty, pattern bars run on, the end stops, JSON keeps it
        { SynthSong g = SynthSong.fresh(); g.shablam("Trap", 7); g.build(SynthSong.PLAN[0], 0, 0); check(g.songLength() == 52, "length"); check(g.barOf(0, 4) == 0 && g.barOf(0, 9) == 1, "barOf");
          SynthSong j = SynthSong.from(new org.json.JSONObject(g.toJson().toString())); check(Arrays.deepEquals(j.arr, g.arr) && j.songBars == g.songBars, "json"); check(SynthSong.from(new org.json.JSONObject("{\"arr\":[\"zz9\",5],\"songBars\":9999}")).songBars == 128, "bad json");
          SynthCore k = new SynthCore(); k.song = g; k.kit = kits[g.kit]; run(k, 4800); k.play(52 * 16, true); int bar16 = (int) (48000 * 15 / g.bpm * 16) / 16 * 16; run(k, bar16 * 3); check(k.peak[SynthSong.KICK] == 0 && k.peak[SynthSong.BASS] == 0 && k.peak[SynthSong.CHORDS] + k.peak[SynthSong.PAD] > 0, "intro lanes"); run(k, bar16 * 3); check(k.pattern == 0 && k.songStep / 16 == 5 || k.songStep / 16 == 6, "bar " + k.songStep); check(k.peak[SynthSong.KICK] + k.peak[SynthSong.HAT] > 0, "verse drums"); run(k, bar16 * 47); check(!k.playing && k.songStep == -1, "end");
          k.playSong(50); run(k, bar16 * 3); check(k.playing && k.songStep / 16 < 2, "loops"); k.play(); run(k, 4800); check(!k.songMode && k.songStep == -1, "back to pattern");
          g.songBars = 8; for (byte[] x : g.arr) Arrays.fill(x, (byte) 0); g.fill(0, 0, 4, 1); g.fill(0, 4, 4, 2); check(g.insert(8, 4, true) && g.arr[0][8] == 2 && g.songBars == 12, "copy"); check(g.insert(4, 1, false) && g.arr[0][4] == 0 && g.arr[0][5] == 2 && g.songLength() == 13, "insert"); g.remove(4, 1); check(g.arr[0][4] == 2 && g.songLength() == 12 && g.arr[0][12] == 0, "remove"); check(!g.insert(0, 127, false) && g.songBars == 12, "full"); g.remove(0, 99); check(g.songBars == 4 && g.songLength() == 0, "remove all");
          k.playSong(0); run(k, 480); check(!k.playing, "empty song"); System.out.println("arrangement checked"); }
        // harmony: every progression reads, chords reach the pattern, keys move, JSON keeps it all
        { for (int[] q : Harmony.STEPS) for (int i = 1; i < q.length; i++) check(q[i] > q[i - 1] && q[i] < 12, "scale order"); check(Harmony.STEPS.length == Harmony.SCALES.length && Harmony.TONES.length == Harmony.CHORDS.length, "tables");
          for (String[] q : Harmony.PROGRESSIONS) { int n = q[3].split(" ").length; check(Harmony.chords(q[3]).size() == n && (n == 2 || n == 4 || n == 8 || n == 12), "progression " + q[1]); check(Harmony.SCALES[Harmony.scale(q[2])].equals(q[2]), "scale of " + q[1]); }
          check(Harmony.spell("i bVI bIII bVII", 0).equals("Cm  Ab  Eb  Bb"), Harmony.spell("i bVI bIII bVII", 0)); check(Harmony.spell("ii7 V7 Imaj7 iim7b5", 2).equals("Em7  A7  Dmaj7  Em7b5"), Harmony.spell("ii7 V7 Imaj7 iim7b5", 2)); check(Harmony.diatonic(60, 0, 0, false) == 0 && Harmony.diatonic(62, 0, 0, true) == 6 && Harmony.diatonic(71, 0, 0, false) == 2 && Harmony.diatonic(67, 0, 2, true) == 4, "diatonic");
          SynthSong g = SynthSong.fresh(); g.shablam("Boom bap", 3); check(g.key.equals(SynthSong.NOTES[g.root] + " " + Harmony.SCALES[g.scale]), "key"); g.key(9, 2); g.chords(0, Harmony.chords("i bVI iv V7"), 3); check(g.note[0][10][0] == 57 && g.chord[0][2][0] == 2 && g.note[0][8][0] % 12 == 9 && g.chord[0][2][48] == 5, "chords"); g.transpose(3); check(g.note[0][10][0] == 60, "transpose");
          g.eqN = 7; g.eqType[6] = 3; g.eqF[6] = 120; g.eqG[1] = 4; g.chorus = .5f; g.phaser = .4f; SynthSong j = SynthSong.from(new org.json.JSONObject(g.toJson().toString())); check(Arrays.deepEquals(j.chord, g.chord) && j.root == 9 && j.scale == 2 && j.eqN == 7 && j.eqType[6] == 3 && j.eqG[1] == 4 && j.chorus == .5f, "json harmony"); System.out.println("harmony checked: " + Harmony.PROGRESSIONS.length + " progressions, " + Harmony.SCALES.length + " scales"); }
        // effects and metronome
        { SynthSong g = SynthSong.fresh(); g.shablam("Synthwave", 5); for (int b = 0; b < 20; b++) { g.eqType[b] = b % 5; g.eqF[b] = 30 * (float) Math.pow(1.38, b); g.eqG[b] = b % 2 == 0 ? 6 : -6; g.eqQ[b] = 1.2f; } g.eqN = 20; g.chorus = g.phaser = g.glue = g.drive = 1; SynthCore k = new SynthCore(); k.song = g; k.kit = kits[g.kit]; k.metro = true; k.play(); long t = System.nanoTime(); float[] o = run(k, 480000); double[] q = stat(o, 1); System.out.printf("everything on: peak %.3f dc %.4f cpu %.1f%%%n", q[0], q[2], (System.nanoTime() - t) / 1e10 * 100); check(q[0] <= 1.0001, "fx peak"); g.eqN = 5; k.pause(); run(k, 480000); check(!k.busy() && k.masterPeak < .001, "fx tail " + k.masterPeak);
          g = SynthSong.fresh(); g.glue = 0; k = new SynthCore(); k.song = g; k.metro = true; run(k, 4800); k.playCounted(); int bar = 48000 * 2; o = run(k, bar); int hits = 0; for (int b = 0; b < 4; b++) { double m = 0; for (int i = 0; i < 2000; i++) m = Math.max(m, Math.abs(o[(b * 24000 + i) * 2])); if (m > .1) hits++; } check(hits == 4 && k.step == -1, "count-in " + hits + " " + k.step); run(k, 4800); check(k.step == 0, "starts after count-in " + k.step);
          double[] c = new double[5]; for (int ty = 0; ty < 5; ty++) { SynthCore.band(ty, 1000, 6, .7, c); System.out.printf("band %d: 50 Hz %.1f, 1k %.1f, 15k %.1f dB%n", ty, SynthCore.gainAt(c, 50), SynthCore.gainAt(c, 1000), SynthCore.gainAt(c, 15000)); } }
        // worst case: 16 thick voices
        SynthSong s = SynthSong.fresh(); s.patch[3] = 30; SynthCore c = new SynthCore(); c.song = s; for (int i = 0; i < 16; i++) c.noteOn(3, 48 + i, .8f, -1); run(c, 48000); long t = System.nanoTime(); run(c, 96000); System.out.printf("16 thick voices: %.1f%% of one core%n", (System.nanoTime() - t) / 2e9 * 100);
        System.out.println(err.isEmpty() ? "ALL OK" : "PROBLEMS:" + err);
    }
    static void wav(File f, float[] o) throws IOException { java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + o.length * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".getBytes()).putInt(36 + o.length * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2).putInt(48000).putInt(192000).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(o.length * 2); for (float x : o) b.putShort((short) (x * 32767)); try (FileOutputStream w = new FileOutputStream(f)) { w.write(b.array()); } }
}
