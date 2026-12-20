package com.sith.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

/**
 * Hex Nebula: a honeycomb of keys standing out of the screen like tiles. Right is a whole tone up, up-right a fifth,
 * up-left a fourth, so every chord has the same shape everywhere. Notes in the key glow, the root burns brightest,
 * and every touch sends out a ring. Each key carries its note name and a border.
 */
final class SynthHex extends View {
    interface Player { int low(); boolean inKey(int midi); boolean root(int midi); String name(int midi); int hue(); void on(int finger, int midi, float bright); void off(int finger); float level(); }
    private final Player by; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] held = new int[10]; private final float[] rx = new float[24], ry = new float[24], rt = new float[24]; private int rn; private long last; private float time;
    private static final int COLS = 7, ROWS = 6; private final Path hex = new Path();

    SynthHex(Context c, Player by) {
        super(c); this.by = by; java.util.Arrays.fill(held, -1); ink.setTypeface(SynthLook.bold()); ink.setTextAlign(Paint.Align.CENTER); edge.setStyle(Paint.Style.STROKE);
        setContentDescription("Hex Nebula keyboard. Right is a whole tone up, up and right a fifth, up and left a fourth");
    }
    private float size() { return Math.min(getWidth() / (COLS * 1.75f + .9f), getHeight() / (ROWS * 1.5f + .9f)); }
    private float cx(int col, int row) { float s = size(), w = s * 1.732f; return (getWidth() - COLS * w - w / 2) / 2 + w / 2 + col * w + (row % 2 == 1 ? w / 2 : 0); }
    private float cy(int row) { float s = size(); return getHeight() - (getHeight() - (ROWS - 1) * s * 1.5f) / 2 - row * s * 1.5f; }
    /** Wicki-Hayden: right is +2, each row up is +5 or +7 depending on the side. */
    private int midi(int col, int row) { return by.low() + col * 2 + row / 2 * 12 + (row % 2) * 7; }

    @Override protected void onDraw(Canvas k) {
        long now = System.nanoTime(); float dt = last == 0 ? .016f : Math.min(.05f, (now - last) / 1e9f); last = now; time += dt;
        int w = getWidth(), h = getHeight(); if (w == 0) return; float s = size(), lv = Math.min(1, (float) Math.sqrt(by.level()) * 1.4f); int hue = by.hue();
        p.setStyle(Paint.Style.FILL); p.setShader(new android.graphics.RadialGradient(w / 2f, h * .55f, Math.max(w, h) * .7f, SynthLook.mix(hue, SynthLook.VOID, .8f - lv * .2f), SynthLook.VOID, android.graphics.Shader.TileMode.CLAMP)); k.drawRoundRect(0, 0, w, h, SynthLook.dp(20), SynthLook.dp(20), p); p.setShader(null);
        for (int i = 0; i < 40; i++) { float a = (i * 97.13f) % w, b = (i * 53.7f + time * (6 + i % 5)) % h; p.setColor(T.alpha(0xFFFFFFFF, .05f + .08f * ((i * 7) % 5) / 5f + lv * .1f)); k.drawCircle(a, h - b, SynthLook.dp(1 + i % 2), p); }
        ink.setTextSize(Math.max(SynthLook.dp(9), s * .36f));
        for (int row = 0; row < ROWS; row++) for (int col = 0; col < COLS; col++) {
            int m = midi(col, row); if (m > 120) continue; float x = cx(col, row), y = cy(row); boolean key = by.inKey(m), root = by.root(m), on = down(m);
            int face = on ? SynthLook.mix(hue, 0xFFFFFFFF, .35f) : root ? SynthLook.mix(hue, SynthLook.VOID, .25f) : key ? SynthLook.mix(hue, SynthLook.VOID, .62f) : SynthLook.mix(SynthLook.RAISED, SynthLook.VOID, .4f);
            float r = s * .94f, lift = on ? s * .04f : s * .14f;
            shape(x, y + lift, r); p.setColor(SynthLook.mix(face, 0xFF000000, .65f)); k.drawPath(hex, p);
            shape(x, y - (on ? 0 : s * .04f), r); p.setShader(new android.graphics.LinearGradient(0, y - r, 0, y + r, SynthLook.mix(face, 0xFFFFFFFF, on ? .25f : .14f), face, android.graphics.Shader.TileMode.CLAMP)); k.drawPath(hex, p); p.setShader(null);
            edge.setStrokeWidth(SynthLook.dp(on ? 2.2f : 1.2f)); edge.setColor(on ? 0xFFFFFFFF : root ? SynthLook.mix(hue, 0xFFFFFFFF, .4f) : key ? T.alpha(hue, .85f) : T.alpha(SynthLook.LINE, .9f)); k.drawPath(hex, edge);
            ink.setColor(on ? SynthLook.on(face) : key ? 0xFFFFFFFF : T.alpha(SynthLook.DIM, .6f)); k.drawText(by.name(m), x, y - (on ? 0 : s * .04f) - (ink.ascent() + ink.descent()) / 2, ink);
        }
        for (int i = 0; i < rn; i++) { rt[i] += dt; float a = rt[i] / .9f; if (a >= 1) { rx[i] = rx[rn - 1]; ry[i] = ry[rn - 1]; rt[i] = rt[rn - 1]; rn--; i--; continue; } edge.setStrokeWidth(SynthLook.dp(2) * (1 - a)); edge.setColor(T.alpha(SynthLook.mix(hue, 0xFFFFFFFF, .5f), 1 - a)); k.drawCircle(rx[i], ry[i], s * (.6f + a * 3), edge); }
        if (rn > 0 || lv > .01f) postInvalidateOnAnimation();
    }
    private void shape(float x, float y, float r) { hex.rewind(); for (int i = 0; i < 6; i++) { double a = Math.PI / 3 * i + Math.PI / 6; float px = x + r * (float) Math.cos(a), py = y + r * (float) Math.sin(a); if (i == 0) hex.moveTo(px, py); else hex.lineTo(px, py); } hex.close(); }
    private boolean down(int m) { for (int x : held) if (x == m) return true; return false; }
    private int hit(float x, float y) {
        int best = -1; float d = Float.MAX_VALUE; for (int row = 0; row < ROWS; row++) for (int col = 0; col < COLS; col++) { float dx = x - cx(col, row), dy = y - cy(row), e = dx * dx + dy * dy; if (e < d) { d = e; best = midi(col, row); } }
        return d < size() * size() * 1.3f ? best : -1;
    }
    private void set(int id, float x, float y, float bright) {
        if (id > 9) return; int m = hit(x, y); if (m == held[id]) return; if (held[id] >= 0) by.off(id); held[id] = m;
        if (m >= 0) { by.on(id, m, bright); if (rn < rx.length) { rx[rn] = x; ry[rn] = y; rt[rn] = 0; rn++; } }
    }
    @Override public boolean onTouchEvent(MotionEvent m) {
        int a = m.getActionMasked(), i = m.getActionIndex(), id = m.getPointerId(i);
        if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); if (Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER); }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) set(id, m.getX(i), m.getY(i), .9f);
        else if (a == MotionEvent.ACTION_MOVE) for (int q = 0; q < m.getPointerCount(); q++) set(m.getPointerId(q), m.getX(q), m.getY(q), .8f);
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) { if (id < 10 && held[id] >= 0) { by.off(id); held[id] = -1; } }
        else if (a == MotionEvent.ACTION_CANCEL) quiet();
        invalidate(); return true;
    }
    void quiet() { for (int q = 0; q < 10; q++) if (held[q] >= 0) { by.off(q); held[q] = -1; } }
    @Override protected void onDetachedFromWindow() { quiet(); super.onDetachedFromWindow(); }
}
