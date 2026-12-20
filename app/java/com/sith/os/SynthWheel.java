package com.sith.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

/**
 * Holocron Wheel: a crisp geometric radial instrument built around the open scale.
 * Outer ring plays chords ({@link SynthHand#chord}), inner ring plays single notes
 * ({@link SynthHand#on}), and the glowing Sith holocron core triggers the root chord.
 * Supports up to 10 simultaneous fingers.
 */
final class SynthWheel extends View {
    private static final int MAX_F = 10;
    private static final int RIPPLES = 20;
    private static final int RING_NONE = 0;
    private static final int RING_NOTE = 1;
    private static final int RING_CHORD = 2;
    private static final int RING_CORE = 3;

    private static final String[] ROMAN = {
            "I", "II", "III", "IV", "V", "VI", "VII", "VIII",
            "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI"
    };

    private final SynthHand by;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedge = new Path();
    private final Path sigil = new Path();
    private final RectF box = new RectF();
    private final RectF outerRect = new RectF();
    private final RectF midRect = new RectF();
    private final RectF innerRect = new RectF();
    private final float minSpPx;

    // Finger states
    private final int[] heldDeg = new int[MAX_F];
    private final int[] heldRing = new int[MAX_F];
    private final float[] fx = new float[MAX_F];
    private final float[] fy = new float[MAX_F];
    private final float[] coreGlow = new float[1];

    // Expanding shockwave ripples
    private final float[] rx = new float[RIPPLES];
    private final float[] ry = new float[RIPPLES];
    private final float[] rt = new float[RIPPLES];
    private int rn;

    // Per-degree visual fade (supports up to 24 scale degrees in an octave)
    private final float[] outerFade = new float[24];
    private final float[] innerFade = new float[24];

    // Cached geometry
    private float cx, cy, rOuter, rMid, rCore;

    // Animation state (never loops when idle)
    private long lastNs;
    private float spin;
    private int lastPlayedNote = -1;
    private boolean lastWasChord;

    SynthWheel(Context c, SynthHand by) {
        super(c);
        this.by = by;
        java.util.Arrays.fill(heldDeg, -1);
        minSpPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, getResources().getDisplayMetrics());
        line.setStyle(Paint.Style.STROKE);
        ink.setTypeface(SynthLook.bold());
        ink.setTextAlign(Paint.Align.CENTER);
        setContentDescription("Holocron chord wheel. Outer ring plays chords, inner ring plays single notes, center core plays the root chord. Supports up to 10 fingers");
    }

    private int wedges() {
        return Math.max(1, Math.min(24, by.octave()));
    }

    private int noteForDegree(int deg) {
        int cnt = Math.max(1, by.count());
        return Math.max(0, Math.min(cnt - 1, deg));
    }

    private void updateGeometry(int w, int h) {
        cx = w * 0.5f;
        cy = h * 0.5f;
        float rMax = Math.min(w, h) * 0.5f - SynthLook.dp(14f);
        rOuter = Math.max(SynthLook.dp(60f), rMax);
        rMid = rOuter * 0.62f;
        rCore = rOuter * 0.28f;
        outerRect.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter);
        midRect.set(cx - rMid, cy - rMid, cx + rMid, cy + rMid);
        innerRect.set(cx - rCore, cy - rCore, cx + rCore, cy + rCore);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) updateGeometry(w, h);
    }

    private void buildWedge(float rIn, float rOut, float startDeg, float sweepDeg, RectF rectOut, RectF rectIn) {
        wedge.rewind();
        wedge.arcTo(rectOut, startDeg, sweepDeg, true);
        wedge.arcTo(rectIn, startDeg + sweepDeg, -sweepDeg, false);
        wedge.close();
    }

    private void addRipple(float x, float y) {
        if (rn < RIPPLES) {
            rx[rn] = x;
            ry[rn] = y;
            rt[rn] = 0f;
            rn++;
        }
    }

    private int hitRing(float x, float y) {
        float dx = x - cx;
        float dy = y - cy;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d <= rCore) return RING_CORE;
        if (d <= rMid) return RING_NOTE;
        if (d <= rOuter + SynthLook.dp(12f)) return RING_CHORD;
        return RING_NONE;
    }

    private int hitDegree(float x, float y) {
        int n = wedges();
        float ang = (float) Math.toDegrees(Math.atan2(y - cy, x - cx));
        // Shift so degree 0 is centered at top (-90 deg)
        float start0 = -90f - 180f / n;
        float rel = (ang - start0) % 360f;
        if (rel < 0f) rel += 360f;
        return Math.max(0, Math.min(n - 1, (int) (rel / (360f / n))));
    }

    private void setFinger(int id, float x, float y) {
        if (id < 0 || id >= MAX_F) return;
        fx[id] = x;
        fy[id] = y;

        int ring = hitRing(x, y);
        if (ring == RING_NONE) {
            if (heldRing[id] != RING_NONE) {
                by.off(id);
                heldRing[id] = RING_NONE;
                heldDeg[id] = -1;
            }
            return;
        }

        int deg = ring == RING_CORE ? 0 : hitDegree(x, y);
        if (ring == heldRing[id] && deg == heldDeg[id]) return;

        heldRing[id] = ring;
        heldDeg[id] = deg;
        int note = noteForDegree(deg);

        float dx = x - cx;
        float dy = y - cy;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float vel = Math.max(0.76f, Math.min(0.96f, 0.78f + (dist / Math.max(1f, rOuter)) * 0.18f));

        if (ring == RING_CHORD || ring == RING_CORE) {
            by.chord(id, note, vel);
            lastPlayedNote = note;
            lastWasChord = true;
            if (ring == RING_CORE) coreGlow[0] = 1f;
            else outerFade[deg] = 1f;
        } else {
            by.on(id, note, vel);
            lastPlayedNote = note;
            lastWasChord = false;
            innerFade[deg] = 1f;
        }
        addRipple(x, y);
    }

    private void releaseFinger(int id) {
        if (id < 0 || id >= MAX_F) return;
        if (heldRing[id] != RING_NONE) {
            heldRing[id] = RING_NONE;
            heldDeg[id] = -1;
            by.off(id);
        }
    }

    private boolean isDegDown(int deg, int ring) {
        for (int i = 0; i < MAX_F; i++) {
            if (heldRing[i] == ring && heldDeg[i] == deg) return true;
        }
        return false;
    }

    private boolean isCoreDown() {
        for (int i = 0; i < MAX_F; i++) {
            if (heldRing[i] == RING_CORE) return true;
        }
        return false;
    }

    @Override
    protected void onDraw(Canvas k) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (rOuter <= 0f) updateGeometry(w, h);

        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;

        int n = wedges();
        int hue = by.hue();
        int hotHue = SynthLook.mix(hue, 0xFFFFFFFF, 0.45f);
        float lv = Math.min(1f, (float) Math.sqrt(Math.max(0f, by.level())) * 1.45f);
        float rad = SynthLook.dp(20f);
        float sweep = 360f / n;
        float gap = n > 1 ? 2.2f : 0f;

        boolean anyDown = false;
        for (int i = 0; i < MAX_F; i++) {
            if (heldRing[i] != RING_NONE) anyDown = true;
        }

        boolean anyFade = false;
        for (int i = 0; i < n; i++) {
            if (isDegDown(i, RING_CHORD)) outerFade[i] = 1f;
            else if (outerFade[i] > 0.005f) {
                outerFade[i] = Math.max(0f, outerFade[i] - dt * 3.4f);
                anyFade = true;
            }
            if (isDegDown(i, RING_NOTE)) innerFade[i] = 1f;
            else if (innerFade[i] > 0.005f) {
                innerFade[i] = Math.max(0f, innerFade[i] - dt * 3.4f);
                anyFade = true;
            }
        }

        if (isCoreDown()) coreGlow[0] = 1f;
        else if (coreGlow[0] > 0.005f) {
            coreGlow[0] = Math.max(0f, coreGlow[0] - dt * 3.2f);
            anyFade = true;
        }

        if (anyDown || lv > 0.01f || anyFade) {
            spin += dt * (0.28f + lv * 0.9f + (anyDown ? 0.3f : 0f));
        }

        // Backdrop
        p.setStyle(Paint.Style.FILL);
        p.setColor(SynthLook.VOID);
        box.set(0f, 0f, w, h);
        k.drawRoundRect(box, rad, rad, p);

        // Ambient radial holocron halo behind the wheel
        float halo = Math.max(lv, anyDown ? 0.35f : 0f);
        p.setColor(T.alpha(hue, 0.06f + halo * 0.14f));
        k.drawCircle(cx, cy, rOuter * (1.06f + lv * 0.05f), p);

        // Outer geometric astrolabe tick ring
        line.setStrokeWidth(Math.max(1f, SynthLook.dp(1f)));
        line.setColor(T.alpha(hue, 0.24f + halo * 0.2f));
        k.drawCircle(cx, cy, rOuter + SynthLook.dp(6f), line);

        // Subtle Sith corner reticles
        float m = SynthLook.dp(12f);
        float cl = SynthLook.dp(14f);
        line.setStrokeWidth(Math.max(1f, SynthLook.dp(1.4f)));
        line.setColor(T.alpha(hue, 0.42f));
        k.drawLine(m, m, m + cl, m, line);
        k.drawLine(m, m, m, m + cl, line);
        k.drawLine(w - m, m, w - m - cl, m, line);
        k.drawLine(w - m, m, w - m, m + cl, line);
        k.drawLine(m, h - m, m + cl, h - m, line);
        k.drawLine(m, h - m, m, h - m - cl, line);
        k.drawLine(w - m, h - m, w - m - cl, h - m, line);
        k.drawLine(w - m, h - m, w - m, h - m - cl, line);

        // Corner ring legend (>= 11 sp)
        ink.setTextSize(minSpPx);
        ink.setTextAlign(Paint.Align.LEFT);
        ink.setColor(T.alpha(SynthLook.DIM, 0.72f));
        k.drawText("OUTER: CHORD", m + SynthLook.dp(6f), m + minSpPx + SynthLook.dp(4f), ink);
        ink.setTextAlign(Paint.Align.RIGHT);
        k.drawText("INNER: NOTE", w - m - SynthLook.dp(6f), m + minSpPx + SynthLook.dp(4f), ink);
        ink.setTextAlign(Paint.Align.CENTER);

        // Draw outer chord ring and inner single-note ring
        float startBase = -90f - sweep * 0.5f;
        for (int i = 0; i < n; i++) {
            int note = noteForDegree(i);
            boolean root = by.root(note);
            float sa = startBase + i * sweep + gap * 0.5f;
            float sw = sweep - gap;

            // --- Outer wedge (CHORD) ---
            float of = outerFade[i];
            boolean od = isDegDown(i, RING_CHORD);
            int oBase = root ? SynthLook.mix(hue, SynthLook.VOID, 0.48f) : SynthLook.mix(SynthLook.CARD, SynthLook.VOID, 0.2f);
            int oFill = of > 0f ? SynthLook.mix(oBase, od ? hotHue : hue, 0.25f + of * 0.65f) : oBase;
            buildWedge(rMid + SynthLook.dp(3f), rOuter, sa, sw, outerRect, midRect);
            p.setColor(oFill);
            k.drawPath(wedge, p);

            line.setStrokeWidth(SynthLook.dp(od ? 2.2f : root ? 1.5f : 1.0f));
            line.setColor(od ? 0xFFFFFFFF : of > 0.05f ? hotHue : root ? T.alpha(hue, 0.85f) : T.alpha(SynthLook.LINE, 0.65f));
            k.drawPath(wedge, line);

            // Outer wedge labels: Roman degree + note name
            float midAng = (float) Math.toRadians(sa + sw * 0.5f);
            float oLabelR = (rOuter + rMid) * 0.5f;
            float olx = cx + oLabelR * (float) Math.cos(midAng);
            float oly = cy + oLabelR * (float) Math.sin(midAng);
            float oFont = Math.max(minSpPx, rOuter * 0.11f);
            ink.setTextSize(oFont);
            ink.setColor(od ? SynthLook.on(oFill) : root ? hotHue : 0xFFFFFFFF);
            String roman = i < ROMAN.length ? ROMAN[i] : "";
            float yOff = roman.length() > 0 ? oFont * 0.12f : -(ink.ascent() + ink.descent()) * 0.5f;
            k.drawText(by.name(note), olx, oly - yOff, ink);
            if (roman.length() > 0) {
                ink.setTextSize(minSpPx);
                ink.setColor(od ? SynthLook.on(oFill) : T.alpha(SynthLook.DIM, 0.85f));
                k.drawText(roman, olx, oly + minSpPx * 0.95f, ink);
            }

            // --- Inner wedge (NOTE) ---
            float nf = innerFade[i];
            boolean nd = isDegDown(i, RING_NOTE);
            int iBase = root ? SynthLook.mix(hue, SynthLook.VOID, 0.62f) : SynthLook.mix(SynthLook.PANEL, SynthLook.VOID, 0.3f);
            int iFill = nf > 0f ? SynthLook.mix(iBase, nd ? hotHue : hue, 0.25f + nf * 0.65f) : iBase;
            buildWedge(rCore + SynthLook.dp(3f), rMid - SynthLook.dp(2f), sa, sw, midRect, innerRect);
            p.setColor(iFill);
            k.drawPath(wedge, p);

            line.setStrokeWidth(SynthLook.dp(nd ? 2.0f : root ? 1.2f : 0.9f));
            line.setColor(nd ? 0xFFFFFFFF : nf > 0.05f ? hotHue : root ? T.alpha(hue, 0.65f) : T.alpha(SynthLook.LINE, 0.5f));
            k.drawPath(wedge, line);

            // Inner wedge label: note name
            float iLabelR = (rMid + rCore) * 0.5f;
            float ilx = cx + iLabelR * (float) Math.cos(midAng);
            float ily = cy + iLabelR * (float) Math.sin(midAng);
            ink.setTextSize(minSpPx);
            ink.setColor(nd ? SynthLook.on(iFill) : root ? hotHue : T.alpha(SynthLook.INK, 0.88f));
            k.drawText(by.name(note), ilx, ily - (ink.ascent() + ink.descent()) * 0.5f, ink);
        }

        // --- Center Holocron Core ---
        float cg = Math.max(coreGlow[0], lv * 0.7f);
        boolean cd = isCoreDown();
        int coreFill = SynthLook.mix(SynthLook.VOID, cd ? hotHue : hue, 0.24f + cg * 0.45f);
        p.setColor(coreFill);
        k.drawCircle(cx, cy, rCore - SynthLook.dp(2f), p);

        // Rotating geometric Sith holocron triangles inside core
        float triR = rCore * (0.76f + lv * 0.1f);
        for (int t = 0; t < 2; t++) {
            float rot = (t == 0 ? spin : -spin * 0.7f) + t * (float) Math.PI / 3f;
            sigil.rewind();
            for (int v = 0; v < 3; v++) {
                float a = rot + v * (float) (Math.PI * 2.0 / 3.0);
                float px = cx + triR * (float) Math.cos(a);
                float py = cy + triR * (float) Math.sin(a);
                if (v == 0) sigil.moveTo(px, py);
                else sigil.lineTo(px, py);
            }
            sigil.close();
            line.setStrokeWidth(SynthLook.dp(t == 0 ? 1.6f : 1.0f));
            line.setColor(T.alpha(cd ? 0xFFFFFFFF : hotHue, t == 0 ? 0.55f + cg * 0.4f : 0.28f + cg * 0.3f));
            k.drawPath(sigil, line);
        }

        line.setStrokeWidth(SynthLook.dp(cd ? 2.4f : 1.6f));
        line.setColor(cd ? 0xFFFFFFFF : SynthLook.mix(hue, 0xFFFFFFFF, 0.25f));
        k.drawCircle(cx, cy, rCore - SynthLook.dp(2f), line);

        // Core text (root or active note)
        int showNote = anyDown && lastPlayedNote >= 0 ? lastPlayedNote : 0;
        float coreText = Math.max(minSpPx, rCore * 0.34f);
        ink.setTextSize(coreText);
        ink.setColor(cd ? SynthLook.on(coreFill) : 0xFFFFFFFF);
        k.drawText(by.name(showNote), cx, cy - coreText * 0.08f, ink);

        ink.setTextSize(minSpPx);
        ink.setColor(cd ? SynthLook.on(coreFill) : T.alpha(hotHue, 0.85f));
        k.drawText(anyDown ? (lastWasChord ? "CHORD" : "NOTE") : "ROOT", cx, cy + minSpPx * 0.98f, ink);

        // Expanding ripples
        for (int i = 0; i < rn; i++) {
            rt[i] += dt;
            float a = rt[i] / 0.6f;
            if (a >= 1f) {
                int last = rn - 1;
                rx[i] = rx[last];
                ry[i] = ry[last];
                rt[i] = rt[last];
                rn--;
                i--;
                continue;
            }
            line.setStrokeWidth(SynthLook.dp(2.2f) * (1f - a));
            line.setColor(T.alpha(hotHue, (1f - a) * 0.85f));
            k.drawCircle(rx[i], ry[i], SynthLook.dp(12f) + a * SynthLook.dp(54f), line);
        }

        // Active finger touch markers
        for (int i = 0; i < MAX_F; i++) {
            if (heldRing[i] == RING_NONE) continue;
            p.setColor(T.alpha(hue, 0.25f));
            k.drawCircle(fx[i], fy[i], SynthLook.dp(20f), p);
            p.setColor(0xFFFFFFFF);
            k.drawCircle(fx[i], fy[i], SynthLook.dp(5f), p);
        }

        // Frame border
        line.setStrokeWidth(Math.max(1f, SynthLook.dp(1.2f)));
        line.setColor(T.alpha(anyDown ? hotHue : SynthLook.LINE, anyDown ? 0.65f : 0.45f));
        k.drawRoundRect(box, rad, rad, line);

        // Redraw ONLY while touched, sounding, or fading
        if (anyDown || lv > 0.01f || anyFade || rn > 0) {
            postInvalidateOnAnimation();
        } else {
            lastNs = 0L;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent m) {
        int a = m.getActionMasked();
        int idx = m.getActionIndex();
        int id = m.getPointerId(idx);

        if (a == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (Build.VERSION.SDK_INT >= 30) {
                requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER);
            }
        }

        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            setFinger(id, m.getX(idx), m.getY(idx));
        } else if (a == MotionEvent.ACTION_MOVE) {
            for (int q = 0; q < m.getPointerCount(); q++) {
                setFinger(m.getPointerId(q), m.getX(q), m.getY(q));
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            releaseFinger(id);
        } else if (a == MotionEvent.ACTION_CANCEL) {
            quiet();
        }

        invalidate();
        return true;
    }

    void quiet() {
        for (int i = 0; i < MAX_F; i++) {
            if (heldRing[i] != RING_NONE) {
                heldRing[i] = RING_NONE;
                heldDeg[i] = -1;
                by.off(i);
            }
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        quiet();
        super.onDetachedFromWindow();
    }
}
