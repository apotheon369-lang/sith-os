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
 * Force Storm: an expressive XY touch pad. Across (X) plays notes along the open scale;
 * up (Y) shapes brightness, harmonic form and Force shiver via {@link SynthHand#shape}.
 * Multi-touch up to 10 fingers with dark-side plasma trails and crackling lightning arcs.
 */
final class SynthStorm extends View {
    private static final int MAX_F = 10;
    private static final int TRAIL = 14;
    private static final int RIPPLES = 24;
    private static final int BOLT_SEGS = 10;

    private final SynthHand by;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bolt = new Path();
    private final RectF box = new RectF();
    private final float minSpPx;

    // Active finger state
    private final boolean[] down = new boolean[MAX_F];
    private final int[] held = new int[MAX_F];
    private final float[] fx = new float[MAX_F];
    private final float[] fy = new float[MAX_F];
    private final float[] lastFx = new float[MAX_F];
    private final float[] motion = new float[MAX_F];
    private final float[] glowF = new float[MAX_F];

    // Ring-buffer plasma trails per finger (px in view space, alpha 0..1)
    private final float[] trailX = new float[MAX_F * TRAIL];
    private final float[] trailY = new float[MAX_F * TRAIL];
    private final float[] trailA = new float[MAX_F * TRAIL];
    private final int[] trailHead = new int[MAX_F];

    // Expanding shockwave ripples
    private final float[] rx = new float[RIPPLES];
    private final float[] ry = new float[RIPPLES];
    private final float[] rt = new float[RIPPLES];
    private int rn;

    // Animation state (no permanent idle loop)
    private long lastNs;
    private float time;
    private float shapeVal;
    private float brightVal;
    private float shiverVal;
    private boolean shaping;

    SynthStorm(Context c, SynthHand by) {
        super(c);
        this.by = by;
        java.util.Arrays.fill(held, -1);
        minSpPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, getResources().getDisplayMetrics());
        line.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);
        ink.setTypeface(SynthLook.bold());
        ink.setTextAlign(Paint.Align.CENTER);
        setContentDescription("Force storm pad. Slide across for scale notes, slide up to shape brightness and shiver. Supports up to 10 fingers");
    }

    private float railHeight() {
        return Math.max(SynthLook.dp(32), minSpPx * 2.1f);
    }

    private float padHeight(int h) {
        return Math.max(1f, h - railHeight());
    }

    private int noteCount() {
        return Math.max(1, by.count());
    }

    private int noteAtX(float px, int w) {
        int n = noteCount();
        float norm = Math.max(0f, Math.min(0.9999f, px / Math.max(1f, w)));
        return Math.max(0, Math.min(n - 1, (int) (norm * n)));
    }

    private float normY(float py, int h) {
        float ph = padHeight(h);
        return Math.max(0f, Math.min(1f, 1f - py / ph));
    }

    private static float hash(float v) {
        float s = (float) Math.sin(v * 127.1f + 311.7f) * 43758.5453f;
        return s - (float) Math.floor(s);
    }

    private void addRipple(float x, float y) {
        if (rn < RIPPLES) {
            rx[rn] = x;
            ry[rn] = y;
            rt[rn] = 0f;
            rn++;
        }
    }

    private void pushTrail(int id, float x, float y) {
        int base = id * TRAIL;
        int h = (trailHead[id] + 1) % TRAIL;
        trailHead[id] = h;
        trailX[base + h] = x;
        trailY[base + h] = y;
        trailA[base + h] = 1f;
    }

    private void updateShape() {
        boolean any = false;
        float sumY = 0f;
        float maxY = 0f;
        float maxMot = 0f;
        int cnt = 0;
        for (int i = 0; i < MAX_F; i++) {
            if (down[i]) {
                any = true;
                sumY += fy[i];
                if (fy[i] > maxY) maxY = fy[i];
                if (motion[i] > maxMot) maxMot = motion[i];
                cnt++;
            }
        }
        if (!any) {
            if (shaping) {
                shaping = false;
                brightVal = 0f;
                shapeVal = 0f;
                shiverVal = 0f;
                by.shape(0f, 0f, 0f);
            }
            return;
        }
        shaping = true;
        float y = cnt == 1 ? fy[firstDown()] : (sumY / cnt * 0.45f + maxY * 0.55f);
        brightVal = Math.max(-2f, Math.min(2f, y * 4f - 2f));
        shapeVal = Math.max(0f, Math.min(1f, y));
        shiverVal = Math.max(0f, Math.min(1f, Math.max(0f, (y - 0.12f) / 0.88f) * 0.72f + maxMot * 0.5f));
        by.shape(brightVal, shapeVal, shiverVal);
    }

    private int firstDown() {
        for (int i = 0; i < MAX_F; i++) if (down[i]) return i;
        return 0;
    }

    private void setFinger(int id, float px, float py, float vel) {
        if (id < 0 || id >= MAX_F) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = Math.max(0f, Math.min(w, px));
        float cy = Math.max(0f, Math.min(padHeight(h), py));
        float ny = normY(cy, h);
        float dx = Math.abs(cx - lastFx[id]) / Math.max(1f, w);
        motion[id] = Math.min(1f, Math.max(motion[id] * 0.82f, dx * 16f));
        lastFx[id] = cx;
        fx[id] = cx;
        fy[id] = ny;
        down[id] = true;
        glowF[id] = 1f;
        pushTrail(id, cx, cy);

        int note = noteAtX(cx, w);
        if (note != held[id]) {
            held[id] = note;
            by.on(id, note, vel);
            addRipple(cx, cy);
        }
    }

    private void releaseFinger(int id) {
        if (id < 0 || id >= MAX_F) return;
        if (down[id] || held[id] >= 0) {
            down[id] = false;
            held[id] = -1;
            motion[id] = 0f;
            by.off(id);
        }
    }

    private void drawBolt(Canvas k, float x1, float y1, float x2, float y2, float amp, float seed, int coreColor, int haloColor, float alpha) {
        if (alpha <= 0.01f) return;
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 2f) return;
        float nx = -dy / len;
        float ny = dx / len;

        bolt.rewind();
        bolt.moveTo(x1, y1);
        for (int s = 1; s < BOLT_SEGS; s++) {
            float t = s / (float) BOLT_SEGS;
            float env = (float) Math.sin(t * Math.PI);
            float n = (hash(seed + s * 13.37f + (int) (time * 28f) * 0.71f) - 0.5f) * 2f;
            float bx = x1 + dx * t + nx * n * amp * env;
            float byy = y1 + dy * t + ny * n * amp * env;
            bolt.lineTo(bx, byy);
        }
        bolt.lineTo(x2, y2);

        glow.setStrokeWidth(SynthLook.dp(4.5f));
        glow.setColor(T.alpha(haloColor, alpha * 0.35f));
        k.drawPath(bolt, glow);

        line.setStrokeWidth(SynthLook.dp(1.6f));
        line.setColor(T.alpha(coreColor, alpha * 0.9f));
        k.drawPath(bolt, line);
    }

    @Override
    protected void onDraw(Canvas k) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;

        float lv = Math.min(1f, (float) Math.sqrt(Math.max(0f, by.level())) * 1.45f);
        int hue = by.hue();
        int hotHue = SynthLook.mix(hue, 0xFFFFFFFF, 0.45f);
        float rad = SynthLook.dp(20);
        float rh = railHeight();
        float ph = padHeight(h);
        int n = noteCount();
        float lw = w / (float) n;

        boolean anyDown = false;
        int downCount = 0;
        boolean anyTrail = false;
        boolean anyGlow = false;

        for (int i = 0; i < MAX_F; i++) {
            if (down[i]) {
                anyDown = true;
                downCount++;
                motion[i] *= Math.max(0f, 1f - dt * 5f);
            } else {
                glowF[i] = Math.max(0f, glowF[i] - dt * 3.8f);
                if (glowF[i] > 0.01f) anyGlow = true;
            }
        }

        // Advance clock only while active
        if (anyDown || lv > 0.01f || rn > 0 || anyGlow) {
            time += dt;
        }

        // Backdrop (zero allocation rounded rect + layered atmospheric glow)
        p.setStyle(Paint.Style.FILL);
        p.setColor(SynthLook.VOID);
        box.set(0f, 0f, w, h);
        k.drawRoundRect(box, rad, rad, p);

        // Subtle dark atmospheric storm bands rising from bottom
        float bgEnergy = Math.max(lv, anyDown ? 0.25f + shapeVal * 0.5f : 0f);
        p.setColor(T.alpha(SynthLook.mix(hue, SynthLook.VOID, 0.72f), 0.35f + bgEnergy * 0.3f));
        k.drawCircle(w * 0.5f, ph * (0.95f - shapeVal * 0.35f), Math.max(w, ph) * 0.62f, p);
        p.setColor(T.alpha(hue, 0.06f + bgEnergy * 0.14f));
        k.drawCircle(w * 0.5f, ph * (0.85f - shapeVal * 0.45f), Math.max(w, ph) * 0.38f, p);

        // Horizontal expression guide lines (Y axis: shape / brightness / shiver)
        line.setStrokeWidth(Math.max(1f, SynthLook.dp(1)));
        for (int i = 1; i <= 3; i++) {
            float gy = ph * (1f - i * 0.25f);
            line.setColor(T.alpha(i == 2 ? hue : SynthLook.LINE, i == 2 ? 0.28f : 0.18f));
            k.drawLine(0f, gy, w, gy, line);
        }

        // Vertical scale lanes + bottom note rail
        p.setColor(T.alpha(SynthLook.PANEL, 0.85f));
        k.drawRect(0f, ph, w, h, p);

        // Highlight active lanes and roots
        for (int i = 0; i < n; i++) {
            float x0 = i * lw;
            boolean isRoot = by.root(i);
            boolean lit = false;
            float laneY = 0f;
            for (int f = 0; f < MAX_F; f++) {
                if (down[f] && held[f] == i) {
                    lit = true;
                    if (fy[f] > laneY) laneY = fy[f];
                }
            }
            if (lit) {
                p.setColor(T.alpha(hue, 0.14f + laneY * 0.18f));
                k.drawRect(x0, 0f, x0 + lw, ph, p);
                p.setColor(T.alpha(hotHue, 0.22f));
                k.drawRect(x0, ph * (1f - laneY), x0 + lw, ph, p);
                p.setColor(hue);
                k.drawRect(x0 + 1f, ph, x0 + lw - 1f, h, p);
            } else if (isRoot) {
                p.setColor(T.alpha(hue, 0.08f));
                k.drawRect(x0, 0f, x0 + lw, ph, p);
                p.setColor(T.alpha(hue, 0.2f));
                k.drawRect(x0, ph, x0 + lw, ph + SynthLook.dp(3), p);
            }
            if (i > 0) {
                line.setStrokeWidth(Math.max(1f, SynthLook.dp(isRoot ? 1.4f : 0.8f)));
                line.setColor(T.alpha(isRoot ? hue : SynthLook.LINE, isRoot ? 0.42f : 0.2f));
                k.drawLine(x0, 0f, x0, h, line);
            }
        }

        // Divider between pad and rail
        line.setStrokeWidth(Math.max(1f, SynthLook.dp(1.2f)));
        line.setColor(T.alpha(hue, 0.45f));
        k.drawLine(0f, ph, w, ph, line);

        // Rail note labels (skip non-roots if lanes are very narrow so text stays >= 11 sp and legible)
        float railTextSize = Math.max(minSpPx, Math.min(minSpPx * 1.15f, lw * 0.36f));
        ink.setTextSize(railTextSize);
        int step = lw < minSpPx * 1.8f ? (lw < minSpPx * 1.0f ? 3 : 2) : 1;
        float textBaseline = ph + rh * 0.5f - (ink.ascent() + ink.descent()) * 0.5f;
        for (int i = 0; i < n; i++) {
            boolean isRoot = by.root(i);
            boolean lit = false;
            for (int f = 0; f < MAX_F; f++) if (down[f] && held[f] == i) lit = true;
            if (!lit && !isRoot && i % step != 0) continue;
            float cx = i * lw + lw * 0.5f;
            ink.setColor(lit ? SynthLook.on(hue) : isRoot ? hotHue : SynthLook.INK);
            k.drawText(by.name(i), cx, textBaseline, ink);
        }

        // Left-edge Y-axis expression cues (>= 11 sp)
        ink.setTextAlign(Paint.Align.LEFT);
        ink.setTextSize(minSpPx);
        float padL = SynthLook.dp(10);
        ink.setColor(T.alpha(anyDown ? hotHue : SynthLook.DIM, anyDown ? 0.85f : 0.55f));
        k.drawText("STORM", padL, minSpPx + SynthLook.dp(8), ink);
        ink.setColor(T.alpha(SynthLook.DIM, 0.45f));
        k.drawText("SHAPE", padL, ph * 0.5f - SynthLook.dp(6), ink);
        k.drawText("DEEP", padL, ph - SynthLook.dp(8), ink);
        ink.setTextAlign(Paint.Align.CENTER);

        // Plasma trails & lightning tails per finger
        for (int i = 0; i < MAX_F; i++) {
            int base = i * TRAIL;
            int head = trailHead[i];
            int prevIdx = -1;
            for (int s = 0; s < TRAIL; s++) {
                int idx = (head - s + TRAIL) % TRAIL;
                float a = trailA[base + idx];
                if (a <= 0.01f) continue;
                anyTrail = true;
                trailA[base + idx] = Math.max(0f, a - dt * (down[i] ? 2.4f : 3.6f));
                float px = trailX[base + idx];
                float py = trailY[base + idx];
                if (prevIdx >= 0) {
                    float px0 = trailX[base + prevIdx];
                    float py0 = trailY[base + prevIdx];
                    float segA = Math.min(a, trailA[base + prevIdx]);
                    glow.setStrokeWidth(SynthLook.dp(6f) * segA);
                    glow.setColor(T.alpha(hue, segA * 0.35f));
                    k.drawLine(px0, py0, px, py, glow);

                    line.setStrokeWidth(SynthLook.dp(2f) * segA);
                    line.setColor(T.alpha(hotHue, segA * 0.85f));
                    k.drawLine(px0, py0, px, py, line);
                }
                prevIdx = idx;
            }
        }

        // Inter-finger Force lightning arcs when 2+ fingers are down
        if (downCount >= 2) {
            int prev = -1;
            for (int i = 0; i < MAX_F; i++) {
                if (!down[i]) continue;
                if (prev >= 0) {
                    float y1 = ph * (1f - fy[prev]);
                    float y2 = ph * (1f - fy[i]);
                    float amp = SynthLook.dp(10f + 16f * Math.max(fy[prev], fy[i]));
                    drawBolt(k, fx[prev], y1, fx[i], y2, amp, i * 17.3f + prev * 5.1f, 0xFFFFFFFF, hue, 0.9f);
                }
                prev = i;
            }
        }

        // Expanding ripples
        for (int i = 0; i < rn; i++) {
            rt[i] += dt;
            float a = rt[i] / 0.65f;
            if (a >= 1f) {
                int last = rn - 1;
                rx[i] = rx[last];
                ry[i] = ry[last];
                rt[i] = rt[last];
                rn--;
                i--;
                continue;
            }
            float rr = SynthLook.dp(16f) + a * SynthLook.dp(68f);
            line.setStrokeWidth(SynthLook.dp(2.2f) * (1f - a));
            line.setColor(T.alpha(hotHue, (1f - a) * 0.8f));
            k.drawCircle(rx[i], ry[i], rr, line);
        }

        // Active finger plasma orbs + vertical lightning tether to rail
        ink.setTextSize(Math.max(minSpPx, minSpPx * 1.15f));
        for (int i = 0; i < MAX_F; i++) {
            if (!down[i]) continue;
            float px = fx[i];
            float py = ph * (1f - fy[i]);

            // Crackling tether down to the pressed note on the rail
            if (held[i] >= 0) {
                float lx = held[i] * lw + lw * 0.5f;
                float amp = SynthLook.dp(6f + fy[i] * 14f);
                drawBolt(k, px, py, lx, ph, amp, i * 29.7f, hotHue, hue, 0.62f + fy[i] * 0.3f);
            }

            // Layered plasma orb
            float pulse = 1f + lv * 0.25f + fy[i] * 0.2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(T.alpha(hue, 0.16f));
            k.drawCircle(px, py, SynthLook.dp(34f) * pulse, p);
            p.setColor(T.alpha(hue, 0.36f));
            k.drawCircle(px, py, SynthLook.dp(19f) * pulse, p);
            p.setColor(T.alpha(hotHue, 0.88f));
            k.drawCircle(px, py, SynthLook.dp(9.5f), p);
            p.setColor(0xFFFFFFFF);
            k.drawCircle(px, py, SynthLook.dp(4.2f), p);

            // Floating note label
            if (held[i] >= 0) {
                float ty = py > minSpPx * 3.4f ? py - SynthLook.dp(30f) : py + SynthLook.dp(38f);
                float tx = Math.max(SynthLook.dp(24f), Math.min(w - SynthLook.dp(24f), px));
                ink.setColor(0xFFFFFFFF);
                k.drawText(by.name(held[i]), tx, ty, ink);
            }
        }

        // Idle prompt
        if (!anyDown && lv < 0.04f && !anyTrail) {
            ink.setTextSize(minSpPx);
            ink.setColor(T.alpha(SynthLook.DIM, 0.72f));
            k.drawText("Slide across for notes, up for Force shape", w * 0.5f, ph * 0.5f + minSpPx * 0.4f, ink);
        }

        // Border frame
        line.setStrokeWidth(Math.max(1f, SynthLook.dp(1.2f)));
        line.setColor(T.alpha(anyDown ? hotHue : SynthLook.LINE, anyDown ? 0.65f : 0.45f));
        k.drawRoundRect(box, rad, rad, line);

        // Redraw ONLY while touched, sounding, or fading
        if (anyDown || lv > 0.01f || anyTrail || anyGlow || rn > 0) {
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
            setFinger(id, m.getX(idx), m.getY(idx), 0.92f);
            updateShape();
        } else if (a == MotionEvent.ACTION_MOVE) {
            for (int q = 0; q < m.getPointerCount(); q++) {
                setFinger(m.getPointerId(q), m.getX(q), m.getY(q), 0.84f);
            }
            updateShape();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            releaseFinger(id);
            updateShape();
        } else if (a == MotionEvent.ACTION_CANCEL) {
            quiet();
        }

        invalidate();
        return true;
    }

    void quiet() {
        for (int i = 0; i < MAX_F; i++) {
            if (down[i] || held[i] >= 0) {
                down[i] = false;
                held[i] = -1;
                motion[i] = 0f;
                by.off(i);
            }
        }
        if (shaping) {
            shaping = false;
            brightVal = 0f;
            shapeVal = 0f;
            shiverVal = 0f;
            by.shape(0f, 0f, 0f);
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        quiet();
        super.onDetachedFromWindow();
    }
}
