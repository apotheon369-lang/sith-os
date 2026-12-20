package com.sith.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

/**
 * The 3D instrument: a body whose form is the sound. Fold creases it, metal ripples it, bite grows spikes, and what it
 * plays runs over its skin. One finger plays: sideways is the note, up is brighter. Two fingers turn it.
 */
final class SynthOrb extends View {
    interface Player {
        SynthPatch sound(); float level(); /** How many keys run across. */ int keys(); float[] tap(); int tapAt(); String note(float across);
        /** A finger at 0-1 across and 0-1 up; again while it moves. */
        void play(int finger, float across, float up); void let(int finger);
    }
    static final String[] BODIES = {"Orb", "Star", "Ring", "Helix", "Crystal"};
    private static final int U = 44, V = 22, COUNT = (U + 1) * (V + 1), QUADS = U * V, BUCKETS = 96;
    private final Player by;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[COUNT], y = new float[COUNT], z = new float[COUNT], xy = new float[COUNT * 2], lines = new float[QUADS * 4], wave = new float[U + 1], q3 = new float[3];
    private final int[] color = new int[COUNT], bucket = new int[BUCKETS], next = new int[QUADS]; private final short[] order = new short[QUADS * 6];
    private final float[] stars = new float[70 * 3], fx = new float[10], fy = new float[10]; private final boolean[] on = new boolean[10]; private int turning = -1;
    private float yaw = .4f, tilt = -.35f, spin, time, fold, metal, bite, fat, glow, bright, tx, ty; private long last;

    SynthOrb(Context c, Player by) {
        super(c); this.by = by; java.util.Random r = new java.util.Random(7); for (int i = 0; i < stars.length; i++) stars[i] = r.nextFloat() * 2 - 1;
        ink.setTypeface(SynthLook.body()); ink.setTextSize(SynthLook.dp(13)); ink.setTextAlign(Paint.Align.CENTER); setContentDescription("3D synth. Touch to play: sideways for the note, up for a brighter sound. Two fingers turn it");
    }

    private void point(int body, float u, float v, float w) {
        // u goes round, v from pole to pole; both 0 to 1
        float a = u * 6.2831855f, b = v * 3.1415927f, sa = (float) Math.sin(a), ca = (float) Math.cos(a), sb = (float) Math.sin(b), cb = (float) Math.cos(b), t = time;
        float skin = 1 + metal * .16f * (float) Math.sin(a * 6 + t * 2.1f) * (float) Math.sin(b * 7 - t * 1.3f) * sb + fold * .2f * (float) Math.sin(b * 9 + Math.sin(a * 3 + t) * 2.2f) * sb + w * .34f * sb;
        if (body == 2) { float tube = .36f + .06f * fat, ring = .86f, k = v * 6.2831855f, d = tube * (skin + bite * .25f * Math.max(0, (float) Math.sin(a * 12 + t * 3))); float tw = k + fold * a * .5f; q3[0] = (ring + d * (float) Math.cos(tw)) * ca; q3[1] = d * (float) Math.sin(tw) * 1.15f; q3[2] = (ring + d * (float) Math.cos(tw)) * sa; return; }
        if (body == 3) { float h = v * 2 - 1, k = h * (2.6f + metal * 2) + t * .7f + a * .5f, rr = (.34f + .5f * (float) Math.abs(Math.sin(a * .5f + h * 2))) * (skin + bite * .2f * (float) Math.sin(h * 24 + t * 5)); q3[0] = rr * (float) Math.cos(k * 2 + a); q3[1] = h * 1.15f; q3[2] = rr * (float) Math.sin(k * 2 + a); return; }
        float rad = skin;
        if (body == 1) { float s = (float) Math.pow(Math.abs(Math.sin(a * 2.5f) * Math.sin(b * 3)), 3); rad *= .72f + (.55f + .7f * bite) * s; }
        else if (body == 4) { rad /= Math.max(.62f, Math.abs(sb * ca) + Math.abs(cb) * .9f + Math.abs(sb * sa)); rad *= .82f + bite * .3f * (float) Math.abs(Math.sin(a * 4) * Math.sin(b * 4)); }
        else rad += bite * .5f * (float) Math.pow(Math.max(0, Math.sin(a * 7 + t * .8f) * Math.sin(b * 8)), 4);
        q3[0] = rad * sb * ca; q3[1] = -rad * cb; q3[2] = rad * sb * sa;
    }
    private static int mix(int a, int b, float f) { f = Math.max(0, Math.min(1, f)); int r = 0; for (int s = 0; s < 24; s += 8) { int x = a >> s & 255, y = b >> s & 255; r |= (int) (x + (y - x) * f) << s; } return 0xFF000000 | r; }

    @Override protected void onDraw(Canvas k) {
        int w = getWidth(), h = getHeight(); if (w == 0 || h == 0) return; long now = System.nanoTime(); float dt = last == 0 ? .016f : Math.min(.05f, (now - last) / 1e9f); last = now;
        SynthPatch s = by.sound(); int body = Math.max(0, Math.min(4, s.face)); float lv = Math.min(1, (float) Math.sqrt(by.level()) * 1.5f), press = 0, up = 0; for (int i = 0; i < 10; i++) if (on[i]) { press = 1; up = Math.max(up, fy[i]); }
        float e = Math.min(1, dt * 9); fold += (Math.min(1, (s.engine > 0 ? Math.max(s.fold, s.m1 * .7f) : s.fold) + press * up * .3f) - fold) * e; metal += (Math.min(1, s.fmAmount / 4 + s.ring * .6f + (s.engine > 0 ? s.m2 * .7f : 0)) - metal) * e; bite += (Math.min(1, s.resonance * .8f + press * up * .35f) - bite) * e; fat += ((s.unison - 1) / 4f - fat) * e; glow += (Math.max(lv, press * .35f) - glow) * Math.min(1, dt * 14);
        bright += ((float) (Math.log(Math.max(40, s.cutoff) / 40) / Math.log(400)) + press * up * .3f - bright) * e;
        time += dt * (.5f + s.lfoRate * .05f + glow * 1.6f); yaw += dt * (.22f + glow * .7f) + spin; spin *= .94f;
        float[] tap = by.tap(); int at = by.tapAt(); for (int i = 0; i <= U; i++) { float v = tap[at + i * 18 & tap.length - 1]; wave[i] += (Math.max(-1, Math.min(1, v * 2.2f)) - wave[i]) * .5f; } wave[U] = wave[0] = (wave[0] + wave[U]) * .5f;
        p.setStyle(Paint.Style.FILL); p.setColor(SynthLook.VOID); k.drawRoundRect(0, 0, w, h, SynthLook.dp(26), SynthLook.dp(26), p); k.save(); android.graphics.Path clip = new android.graphics.Path(); clip.addRoundRect(0, 0, w, h, SynthLook.dp(26), SynthLook.dp(26), android.graphics.Path.Direction.CW); k.clipPath(clip);
        float cx = w / 2f, cy = h * .5f, size = Math.min(w, h * 1.12f) * .37f, cosY = (float) Math.cos(yaw), sinY = (float) Math.sin(yaw), cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
        for (int i = 0; i < stars.length; i += 3) { float a = stars[i] * cosY + stars[i + 2] * sinY, d = stars[i + 2] * cosY - stars[i] * sinY + 2.2f; p.setColor(T.alpha(SynthLook.EMBER, Math.min(1, .25f + glow * .6f) * (1 - (d - 1.2f) / 2.2f))); k.drawCircle(cx + a * w * .9f / d, cy + stars[i + 1] * h * .95f / d, SynthLook.dp(1.1f + glow) * 1.6f / d, p); }
        p.setStrokeWidth(SynthLook.dp(1)); for (int i = 1; i < 9; i++) { float d = i / 9f, yy = h * (.78f + .22f * d * d); p.setColor(T.alpha(SynthLook.BLOOD, .15f + .5f * d)); k.drawLine(0, yy, w, yy, p); } for (int i = -7; i <= 7; i++) { p.setColor(T.alpha(SynthLook.BLOOD, .35f)); k.drawLine(cx + i * w * .05f, h * .78f, cx + i * w * .19f, h, p); }
        p.setShader(new android.graphics.RadialGradient(cx, cy, size * (1.5f + glow * .5f), T.alpha(SynthLook.ACCENT, .28f + glow * .4f), T.alpha(SynthLook.ACCENT, 0), android.graphics.Shader.TileMode.CLAMP)); p.setAlpha(255); k.drawCircle(cx, cy, size * (1.5f + glow * .5f), p); p.setShader(null);
        for (int j = 0, n = 0; j <= V; j++) for (int i = 0; i <= U; i++, n++) { point(body, i == U ? 0 : i / (float) U, j / (float) V, wave[i]); float a = q3[0] * cosY + q3[2] * sinY, c = q3[2] * cosY - q3[0] * sinY, b = q3[1] * cosT - c * sinT; c = q3[1] * sinT + c * cosT; x[n] = a; y[n] = b; z[n] = c; float f = size * (1 + glow * .08f) * 3.4f / (3.4f + c); xy[n * 2] = cx + a * f; xy[n * 2 + 1] = cy + b * f; }
        // light from the upper left, and a rim that burns brighter the more open the sound is
        for (int j = 0, n = 0; j <= V; j++) for (int i = 0; i <= U; i++, n++) {
            int l = j * (U + 1) + (i + U - 1) % U, r = j * (U + 1) + (i + 1) % U, o = Math.max(0, j - 1) * (U + 1) + i, d = Math.min(V, j + 1) * (U + 1) + i; float ax = x[r] - x[l], ay = y[r] - y[l], az = z[r] - z[l], bx = x[d] - x[o], cyy = y[d] - y[o], bz = z[d] - z[o];
            float nx = ay * bz - az * cyy, ny = az * bx - ax * bz, nz = ax * cyy - ay * bx, m = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-6f; if (nz > 0) m = -m; nx /= m; ny /= m; nz /= m;
            float lit = Math.max(0, -.45f * nx - .62f * ny - .64f * nz), rim = (float) Math.pow(1 - Math.min(1, Math.abs(nz)), 2.2), hot = (float) Math.pow(lit, 14); int c = mix(SynthLook.VOID, SynthLook.BLOOD, .35f + lit * 1.1f); c = mix(c, SynthLook.ACCENT, lit * (.45f + bright * .5f) + Math.abs(wave[i]) * .5f); c = mix(c, SynthLook.EMBER, rim * (.35f + bright * .6f + glow * .3f)); color[n] = mix(c, SynthLook.INK, hot * .75f + glow * .12f);
        }
        java.util.Arrays.fill(bucket, -1); for (int j = 0, n = 0; j < V; j++) for (int i = 0; i < U; i++, n++) { int a = j * (U + 1) + i; float d = z[a] + z[a + 1] + z[a + U + 1] + z[a + U + 2]; int b = Math.max(0, Math.min(BUCKETS - 1, (int) ((d / 4 + 2) / 4 * BUCKETS))); next[n] = bucket[b]; bucket[b] = n; }
        int m = 0, ln = 0; for (int b = BUCKETS - 1; b >= 0; b--) for (int n = bucket[b]; n >= 0; n = next[n]) { int a = n / U * (U + 1) + n % U; order[m++] = (short) a; order[m++] = (short) (a + 1); order[m++] = (short) (a + U + 1); order[m++] = (short) (a + 1); order[m++] = (short) (a + U + 2); order[m++] = (short) (a + U + 1); if (b < BUCKETS / 2 && ln + 4 <= lines.length) { lines[ln++] = xy[a * 2]; lines[ln++] = xy[a * 2 + 1]; lines[ln++] = xy[a * 2 + 2]; lines[ln++] = xy[a * 2 + 3]; } }
        p.setColor(0xFFFFFFFF); if (Build.VERSION.SDK_INT >= 29) k.drawVertices(Canvas.VertexMode.TRIANGLES, xy.length, xy, 0, null, 0, color, 0, order, 0, m, p);
        p.setStrokeWidth(SynthLook.dp(.8f)); p.setColor(T.alpha(SynthLook.EMBER, Build.VERSION.SDK_INT >= 29 ? .14f + glow * .4f : .8f)); k.drawLines(lines, 0, ln, p);
        for (int i = 0; i < 10; i++) if (on[i]) { float a = fx[i] * w, b = (1 - fy[i]) * h; for (int r = 3; r > 0; r--) { p.setColor(T.alpha(SynthLook.EMBER, .16f * (4 - r))); k.drawCircle(a, b, SynthLook.dp(13 * r) * (1 + glow * .3f), p); } p.setStrokeWidth(SynthLook.dp(1.5f)); p.setColor(T.alpha(SynthLook.INK, .5f)); k.drawLine(a, b, cx, cy, p); String n = by.note(fx[i]); float yy = b > SynthLook.dp(64) ? b - SynthLook.dp(48) : b + SynthLook.dp(58); ink.setColor(SynthLook.INK); k.drawText(n, Math.max(SynthLook.dp(24), Math.min(w - SynthLook.dp(24), a)), yy, ink); }
        // the keys: a border between each, a lit lane under each finger, and every note's name along the bottom
        int nk = Math.max(1, by.keys()); float kw = w / (float) nk, band = SynthLook.dp(30); ink.setTextSize(Math.min(SynthLook.dp(11), kw * .42f));
        p.setColor(T.alpha(SynthLook.VOID, .6f)); k.drawRect(0, h - band, w, h, p);
        for (int i = 0; i < nk; i++) { float x0 = i * kw; boolean lit = false; for (int f = 0; f < 10; f++) if (on[f] && (int) (fx[f] * nk) == i) lit = true;
            if (lit) { p.setColor(T.alpha(SynthLook.ACCENT, .16f)); k.drawRect(x0, 0, x0 + kw, h - band, p); p.setColor(SynthLook.ACCENT); k.drawRect(x0 + 1, h - band, x0 + kw - 1, h, p); }
            if (i > 0) { p.setColor(T.alpha(SynthLook.INK, .1f)); k.drawRect(x0 - .5f, 0, x0 + .5f, h - band, p); p.setColor(T.alpha(SynthLook.INK, .45f)); k.drawRect(x0 - SynthLook.dp(.6f), h - band, x0 + SynthLook.dp(.6f), h, p); }
            ink.setColor(lit ? SynthLook.on(SynthLook.ACCENT) : SynthLook.INK); k.drawText(by.note((i + .5f) / nk), x0 + kw / 2, h - band / 2 - (ink.ascent() + ink.descent()) / 2, ink); }
        ink.setTextSize(SynthLook.dp(13));
        if (press == 0 && glow < .05f) { ink.setColor(SynthLook.DIM); k.drawText("Touch to play. Up is brighter, two fingers turn it", cx, h - band - SynthLook.dp(10), ink); } k.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent m) {
        int a = m.getActionMasked(), i = m.getActionIndex(), id = m.getPointerId(i);
        if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); turning = -1; if (Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER); set(id, m.getX(i), m.getY(i)); }
        else if (a == MotionEvent.ACTION_POINTER_DOWN) { quiet(); turning = m.getPointerCount(); tx = mid(m, true); ty = mid(m, false); }
        else if (a == MotionEvent.ACTION_MOVE) { if (turning > 0) { float nx = mid(m, true), ny = mid(m, false); spin = (nx - tx) / getWidth() * 1.6f; tilt = Math.max(-1.4f, Math.min(1.4f, tilt + (ny - ty) / getHeight() * 3)); tx = nx; ty = ny; } else set(m.getPointerId(0), m.getX(0), m.getY(0)); }
        else if (a == MotionEvent.ACTION_POINTER_UP) { tx = mid(m, true); ty = mid(m, false); turning = 99; int other = i == 0 ? 1 : 0; tx = m.getX(other); ty = m.getY(other); }
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { quiet(); turning = -1; }
        invalidate(); return true;
    }
    private static float mid(MotionEvent m, boolean across) { float s = 0; for (int i = 0; i < m.getPointerCount(); i++) s += across ? m.getX(i) : m.getY(i); return s / m.getPointerCount(); }
    private void set(int id, float px, float py) { if (id > 9) return; fx[id] = Math.max(0, Math.min(.999f, px / getWidth())); fy[id] = Math.max(0, Math.min(1, 1 - py / getHeight())); on[id] = true; by.play(id, fx[id], fy[id]); }
    void quiet() { for (int i = 0; i < 10; i++) if (on[i]) { on[i] = false; by.let(i); } }
    @Override protected void onDetachedFromWindow() { quiet(); super.onDetachedFromWindow(); }
}
