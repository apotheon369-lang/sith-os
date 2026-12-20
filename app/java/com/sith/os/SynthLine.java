package com.sith.os;

import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONException;

/**
 * How one knob moves through the song: points at 16ths of the arrangement, straight lines between them, level before the first and after the last.
 * Two points on the same step make a jump. Never changes once made, so the engine can read it while the screen puts a new one in its place.
 */
final class SynthLine {
    static final int MOST = 1024, END = SynthSong.MAX_BARS * 16;
    /** Steps, never falling, and the knob's turn there from 0 to 1. */
    final int[] x; final float[] v;
    private SynthLine(int[] x, float[] v) { this.x = x; this.v = v; }
    int size() { return x.length; }
    static SynthLine flat(float v) { return new Maker().add(0, v).raw(); }

    /** Where the last point at or before a place is, or -1. */
    private int left(double at) { int lo = 0, hi = x.length; while (lo < hi) { int m = lo + hi >>> 1; if (x[m] <= at) lo = m + 1; else hi = m; } return lo - 1; }
    /** The knob at a place; on a jump, what comes after it. */
    float at(double p) {
        int i = left(p); if (i < 0) return v[0]; if (i >= x.length - 1) return v[x.length - 1];
        return v[i] + (v[i + 1] - v[i]) * (float) ((p - x[i]) / (x[i + 1] - x[i]));
    }
    /** The knob just before a step. */
    float before(int p) { int i = 0; while (i < x.length && x[i] < p) i++; if (i == x.length) return v[i - 1]; if (x[i] == p || i == 0) return v[i]; return at(p); }

    /** Collects points from left to right. */
    static final class Maker {
        private int[] x = new int[64]; private float[] v = new float[64]; private int n;
        Maker add(int at, float to) {
            at = SynthSong.clamp(at, n > 0 ? x[n - 1] : 0, END); to = Float.isNaN(to) ? 0 : Math.max(0, Math.min(1, to));
            if (n > 0 && x[n - 1] == at && Math.abs(v[n - 1] - to) < 1e-4f) return this;
            if (n > 1 && x[n - 1] == at && x[n - 2] == at) { v[n - 1] = to; return this; } // a jump needs only its two ends
            if (n == x.length) { x = Arrays.copyOf(x, n * 2); v = Arrays.copyOf(v, n * 2); } x[n] = at; v[n++] = to; return this;
        }
        /** Part of a line, from one step to another, set down at a third. Its ends keep the height they had. */
        Maker part(SynthLine l, int from, int to, int at) {
            if (to <= from) return this; add(at, l.at(from)); for (int i = 0; i < l.x.length; i++) if (l.x[i] > from && l.x[i] < to) add(l.x[i] - from + at, l.v[i]);
            return add(to - from + at, l.before(to));
        }
        /** Null when there is nothing in it. Points on a straight line between their neighbours go. */
        SynthLine done() {
            int m = 0; for (int i = 0; i < n; i++) {
                if (m > 0 && i < n - 1 && x[m - 1] < x[i] && x[i] < x[i + 1] && Math.abs(v[m - 1] + (v[i + 1] - v[m - 1]) * (x[i] - x[m - 1]) / (x[i + 1] - x[m - 1]) - v[i]) < 2e-4f) continue;
                x[m] = x[i]; v[m++] = v[i];
            }
            if (m > 1 && x[m - 1] > x[m - 2] && Math.abs(v[m - 1] - v[m - 2]) < 2e-4f) m--; // level to the end anyway
            n = m; return raw();
        }
        /** The same, with every point kept. */
        SynthLine raw() { int m = Math.min(n, MOST); return m == 0 ? null : new SynthLine(Arrays.copyOf(x, m), Arrays.copyOf(v, m)); }
    }

    /** This line with a stretch of it drawn anew. What lies outside keeps its place; past the song's end nothing is kept, so a fade stays down. line may be null: then the knob stood still at rest. */
    static SynthLine draw(SynthLine line, float rest, int from, int to, int songEnd, int[] px, float[] pv, int n) {
        Maker m = new Maker(); SynthLine l = line != null ? line : flat(rest);
        if (from > 0) m.part(l, 0, from, 0); for (int i = 0; i < n; i++) m.add(px[i], pv[i]); if (to < songEnd) m.part(l, to, END, to); return m.done();
    }
    /** One point more. */
    SynthLine with(int at, float to) { Maker m = new Maker(); boolean in = false; for (int i = 0; i < x.length; i++) { if (!in && x[i] > at) { m.add(at, to); in = true; } m.add(x[i], v[i]); } if (!in) m.add(at, to); return m.raw(); }
    /** One point elsewhere, but never past its neighbours. */
    SynthLine moved(int i, int at, float to) { int[] a = x.clone(); float[] b = v.clone(); a[i] = SynthSong.clamp(at, i > 0 ? x[i - 1] : 0, i < x.length - 1 ? x[i + 1] : END); b[i] = Math.max(0, Math.min(1, to)); return new SynthLine(a, b); }
    /** One point less; null after the last. */
    SynthLine without(int i) { Maker m = new Maker(); for (int k = 0; k < x.length; k++) if (k != i) m.add(x[k], v[k]); return m.raw(); }
    /** Follows bars that are put into the song. */
    SynthLine insert(int at, int count, boolean copy) {
        Maker m = new Maker(); if (at > 0) m.part(this, 0, at, 0);
        if (copy && at >= count) m.part(this, at - count, at, at); else { float h = at > 0 ? before(at) : at(0); m.add(at, h).add(at + count, h); }
        if (at + count < END) m.part(this, at, END - count, at + count); return m.done();
    }
    /** Follows bars that are taken out. */
    SynthLine remove(int at, int count) { Maker m = new Maker(); if (at > 0) m.part(this, 0, at, 0); if (at + count < END) m.part(this, at + count, END, at); return m.done(); }

    static final String[] SHAPES = {"Rise", "Fall", "Dip", "Pulse"};
    /** A ready-made movement between two heights, over some steps. */
    static SynthLine shape(SynthLine line, float rest, int kind, int from, int steps, float lo, float hi, int songEnd) {
        int[] px = new int[steps / 2 + 4]; float[] pv = new float[px.length]; int n = 0, to = from + steps;
        if (kind == 0 || kind == 1) { px[0] = from; pv[0] = kind == 0 ? lo : hi; px[1] = to; pv[1] = kind == 0 ? hi : lo; n = 2; }
        else if (kind == 2) { px[0] = from; pv[0] = hi; px[1] = from + steps / 2; pv[1] = lo; px[2] = to; pv[2] = hi; n = 3; }
        else for (int a = from; a < to; a += 4) { px[n] = a; pv[n++] = lo; px[n] = Math.min(to, a + 4); pv[n++] = hi; }
        return draw(line, rest, from, to, songEnd, px, pv, n);
    }
    /** Keeps only the points of a drawn line that bend it. Returns how many are left, at the front. */
    static int thin(int[] px, float[] pv, int n, float by) {
        if (n < 3) return n; boolean[] keep = new boolean[n]; keep[0] = keep[n - 1] = true; split(px, pv, 0, n - 1, by, keep); int m = 0; for (int i = 0; i < n; i++) if (keep[i]) { px[m] = px[i]; pv[m++] = pv[i]; } return m;
    }
    private static void split(int[] px, float[] pv, int a, int b, float by, boolean[] keep) {
        int at = -1; float most = by; for (int i = a + 1; i < b; i++) { float d = Math.abs(pv[a] + (pv[b] - pv[a]) * (px[i] - px[a]) / Math.max(1, px[b] - px[a]) - pv[i]); if (d > most) { most = d; at = i; } }
        if (at > 0) { keep[at] = true; split(px, pv, a, at, by, keep); split(px, pv, at, b, by, keep); }
    }

    JSONArray json() throws JSONException { JSONArray a = new JSONArray(); for (int i = 0; i < x.length; i++) a.put(x[i]).put(Math.round(v[i] * 10000) / 10000.0); return a; }
    /** Null when there is no line in it. */
    static SynthLine from(JSONArray a) { if (a == null) return null; Maker m = new Maker(); for (int i = 0; i + 1 < a.length() && i < MOST * 2; i += 2) { double v = a.optDouble(i + 1, Double.NaN); if (!Double.isNaN(v)) m.add(a.optInt(i), (float) v); } return m.raw(); }
}
