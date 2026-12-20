package com.sith.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.TypedValue;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

/**
 * Saber ribbon synth: a glowing plasma blade extending from a machined hilt.
 * Slide along the blade to move through the scale; move up or down across the
 * blade axis to shape brightness, timbre and shiver. Supports up to 10 fingers.
 */
final class SynthSaber extends View {
    private static final int MAX_FINGERS = 10;
    private static final int MAX_SPARKS = 32;
    private static final int CRACKLE_SEGS = 28;

    private final SynthHand by;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path cracklePath = new Path();
    private final RectF bounds = new RectF();
    private final RectF tmpRect = new RectF();

    private final int[] held = new int[MAX_FINGERS];
    private final float[] fx = new float[MAX_FINGERS];
    private final float[] fy = new float[MAX_FINGERS];
    private final float[] fGlow = new float[MAX_FINGERS];
    private final boolean[] fDown = new boolean[MAX_FINGERS];

    // Pre-allocated spark pool
    private final float[] spX = new float[MAX_SPARKS];
    private final float[] spY = new float[MAX_SPARKS];
    private final float[] spVx = new float[MAX_SPARKS];
    private final float[] spVy = new float[MAX_SPARKS];
    private final float[] spLife = new float[MAX_SPARKS];
    private final float[] spMax = new float[MAX_SPARKS];
    private int spCount;
    private int rng = 0x5A3E91;

    // Cached shaders and layout metrics
    private int lastW, lastH, lastHue;
    private float minTextPx;
    private float hiltRight, bladeLeft, bladeRight, bladeCy, bladeLen;
    private RadialGradient bgGrad;
    private LinearGradient hiltGrad;
    private LinearGradient bladeHaloGrad;
    private LinearGradient bladeAuraGrad;
    private LinearGradient bladeCoreGrad;

    private long lastNs;
    private float time;
    private float activeGlow;
    private float lastBright, lastShape, lastShiver;
    private boolean shaping;

    SynthSaber(Context c, SynthHand by) {
        super(c);
        this.by = by;
        java.util.Arrays.fill(held, -1);
        minTextPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11f, c.getResources().getDisplayMetrics());
        ink.setTypeface(SynthLook.bold());
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextSize(minTextPx);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription("Saber blade ribbon synth. Slide along the blade for notes, move up or down to shape the sound");
    }

    private float nextRand() {
        rng = rng * 1664525 + 1013904223;
        return ((rng >>> 8) & 0xFFFF) / 65535f;
    }

    private void rebuildMetrics(int w, int h, int hue) {
        lastW = w;
        lastH = h;
        lastHue = hue;
        float corner = SynthLook.dp(20);
        bounds.set(0, 0, w, h);
        clipPath.rewind();
        clipPath.addRoundRect(bounds, corner, corner, Path.Direction.CW);

        float pad = SynthLook.dp(10);
        hiltRight = pad + Math.min(w * 0.14f, SynthLook.dp(74));
        bladeLeft = hiltRight + SynthLook.dp(2);
        bladeRight = w - pad - SynthLook.dp(12);
        bladeLen = Math.max(1f, bladeRight - bladeLeft);
        bladeCy = h * 0.5f;

        bgGrad = new RadialGradient(
                bladeLeft + bladeLen * 0.45f, bladeCy,
                Math.max(w, h) * 0.72f,
                SynthLook.mix(hue, SynthLook.VOID, 0.78f),
                SynthLook.VOID,
                Shader.TileMode.CLAMP);

        hiltGrad = new LinearGradient(
                0, bladeCy - SynthLook.dp(24), 0, bladeCy + SynthLook.dp(24),
                new int[]{0xFF3A3E48, 0xFF7B8292, 0xFF20232A, 0xFF4C5260, 0xFF15171C},
                new float[]{0f, 0.22f, 0.52f, 0.8f, 1f},
                Shader.TileMode.CLAMP);

        int haloEdge = T.alpha(hue, 0f);
        int haloMid = T.alpha(hue, 0.42f);
        int auraCol = SynthLook.mix(hue, 0xFFFFFFFF, 0.35f);
        int coreCol = SynthLook.mix(hue, 0xFFFFFFFF, 0.88f);

        bladeHaloGrad = new LinearGradient(
                0, bladeCy - SynthLook.dp(42), 0, bladeCy + SynthLook.dp(42),
                new int[]{haloEdge, haloMid, T.alpha(hue, 0.65f), haloMid, haloEdge},
                new float[]{0f, 0.3f, 0.5f, 0.7f, 1f},
                Shader.TileMode.CLAMP);

        bladeAuraGrad = new LinearGradient(
                0, bladeCy - SynthLook.dp(14), 0, bladeCy + SynthLook.dp(14),
                new int[]{T.alpha(hue, 0f), auraCol, coreCol, auraCol, T.alpha(hue, 0f)},
                new float[]{0f, 0.28f, 0.5f, 0.72f, 1f},
                Shader.TileMode.CLAMP);

        bladeCoreGrad = new LinearGradient(
                0, bladeCy - SynthLook.dp(4), 0, bladeCy + SynthLook.dp(4),
                new int[]{T.alpha(coreCol, 0.5f), 0xFFFFFFFF, T.alpha(coreCol, 0.5f)},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);
    }

    private void spawnSparks(float x, float y, int count) {
        for (int i = 0; i < count; i++) {
            if (spCount >= MAX_SPARKS) break;
            float angle = nextRand() * 6.2831855f;
            float speed = SynthLook.dp(45 + nextRand() * 140);
            spX[spCount] = x;
            spY[spCount] = y;
            spVx[spCount] = (float) Math.cos(angle) * speed;
            spVy[spCount] = (float) Math.sin(angle) * speed;
            spMax[spCount] = 0.22f + nextRand() * 0.28f;
            spLife[spCount] = 0f;
            spCount++;
        }
    }

    private int noteAt(float x) {
        int count = Math.max(1, by.count());
        float norm = (x - bladeLeft) / bladeLen;
        if (norm < 0f) norm = 0f;
        if (norm > 0.9999f) norm = 0.9999f;
        return Math.min(count - 1, (int) (norm * count));
    }

    private float noteCenterX(int note, int count) {
        return bladeLeft + (note + 0.5f) / Math.max(1, count) * bladeLen;
    }

    private void updateShape() {
        int active = 0;
        float sumBright = 0f, sumShape = 0f, maxShiver = 0f;
        float halfSpan = Math.max(1f, getHeight() * 0.44f);
        for (int i = 0; i < MAX_FINGERS; i++) {
            if (!fDown[i]) continue;
            active++;
            float ny = (bladeCy - fy[i]) / halfSpan;
            if (ny < -1f) ny = -1f;
            if (ny > 1f) ny = 1f;
            float absY = Math.abs(ny);
            sumBright += ny * 1.8f;
            sumShape += absY;
            float sh = absY > 0.35f ? (absY - 0.35f) / 0.65f : 0f;
            if (sh > maxShiver) maxShiver = sh;
        }
        if (active > 0) {
            float b = Math.max(-2f, Math.min(2f, sumBright / active));
            float s = Math.max(0f, Math.min(1f, sumShape / active));
            float v = Math.max(0f, Math.min(1f, maxShiver));
            if (Math.abs(b - lastBright) > 0.005f || Math.abs(s - lastShape) > 0.005f || Math.abs(v - lastShiver) > 0.005f) {
                lastBright = b;
                lastShape = s;
                lastShiver = v;
                by.shape(b, s, v);
            }
            shaping = true;
        } else if (shaping) {
            lastBright = 0f;
            lastShape = 0f;
            lastShiver = 0f;
            shaping = false;
            by.shape(0f, 0f, 0f);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) rebuildMetrics(w, h, by.hue());
    }

    @Override protected void onDraw(Canvas k) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int hue = by.hue();
        if (w != lastW || h != lastH || hue != lastHue || bgGrad == null) {
            rebuildMetrics(w, h, hue);
        }

        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;

        boolean anyDown = false;
        for (int i = 0; i < MAX_FINGERS; i++) {
            if (fDown[i]) anyDown = true;
            float target = fDown[i] ? 1f : 0f;
            fGlow[i] += (target - fGlow[i]) * Math.min(1f, dt * (fDown[i] ? 22f : 7f));
            if (fGlow[i] < 0.004f) fGlow[i] = 0f;
        }

        float lv = Math.min(1f, (float) Math.sqrt(Math.max(0f, by.level())) * 1.5f);
        float glowTarget = Math.max(lv, anyDown ? 0.55f : 0f);
        activeGlow += (glowTarget - activeGlow) * Math.min(1f, dt * (glowTarget > activeGlow ? 18f : 6f));
        if (activeGlow < 0.005f) activeGlow = 0f;

        boolean animating = anyDown || lv > 0.01f || activeGlow > 0.01f || spCount > 0;
        for (int i = 0; i < MAX_FINGERS; i++) if (fGlow[i] > 0.005f) { animating = true; break; }
        if (animating) time += dt;

        // Background
        k.save();
        k.clipPath(clipPath);
        p.setStyle(Paint.Style.FILL);
        p.setShader(bgGrad);
        k.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Fret/note lanes & labels
        int count = Math.max(1, by.count());
        float laneW = bladeLen / count;
        float textSize = Math.max(minTextPx, Math.min(SynthLook.dp(13), laneW * 0.42f));
        ink.setTextSize(textSize);
        int labelStep = 1;
        while (labelStep < count && laneW * labelStep < textSize * 2.15f) labelStep++;

        for (int n = 0; n < count; n++) {
            float x0 = bladeLeft + n * laneW;
            float cx = x0 + laneW * 0.5f;
            boolean root = by.root(n);
            boolean lit = false;
            for (int f = 0; f < MAX_FINGERS; f++) {
                if (fDown[f] && held[f] == n) { lit = true; break; }
            }
            if (lit) {
                p.setColor(T.alpha(hue, 0.14f));
                k.drawRect(x0, 0, x0 + laneW, h, p);
            }
            stroke.setStrokeWidth(SynthLook.dp(root ? 1.5f : 0.8f));
            stroke.setColor(root ? T.alpha(SynthLook.mix(hue, 0xFFFFFFFF, 0.3f), 0.45f)
                    : T.alpha(SynthLook.LINE, 0.35f));
            k.drawLine(x0, SynthLook.dp(16), x0, h - SynthLook.dp(16), stroke);

            if (n % labelStep == 0 || root || lit) {
                ink.setColor(lit ? 0xFFFFFFFF : root ? SynthLook.mix(hue, 0xFFFFFFFF, 0.55f) : SynthLook.DIM);
                float topY = Math.max(SynthLook.dp(22), bladeCy - SynthLook.dp(54));
                float botY = Math.min(h - SynthLook.dp(14), bladeCy + SynthLook.dp(62));
                k.drawText(by.name(n), cx, lit ? topY : botY, ink);
            }
        }
        // Final right edge divider
        stroke.setStrokeWidth(SynthLook.dp(0.8f));
        stroke.setColor(T.alpha(SynthLook.LINE, 0.35f));
        k.drawLine(bladeRight, SynthLook.dp(16), bladeRight, h - SynthLook.dp(16), stroke);

        // Axis guide labels on top/bottom edges
        ink.setTextSize(minTextPx);
        ink.setColor(T.alpha(SynthLook.DIM, anyDown ? 0.85f : 0.48f));
        float hintX = bladeLeft + bladeLen * 0.5f;
        if (anyDown) {
            ink.setColor(T.alpha(SynthLook.EMBER, 0.85f));
        }
        k.drawText("BRIGHT", hintX, minTextPx + SynthLook.dp(6), ink);
        k.drawText("DARK", hintX, h - SynthLook.dp(8), ink);

        // Blade plasma layers
        float shimmer = activeGlow * (float) Math.sin(time * 43f) * SynthLook.dp(1.3f);
        float swell = 1f + activeGlow * 0.45f;
        float haloHalf = SynthLook.dp(34) * swell + shimmer;
        float auraHalf = SynthLook.dp(11) * (1f + activeGlow * 0.38f) + shimmer * 0.5f;
        float coreHalf = SynthLook.dp(3.4f) * (1f + activeGlow * 0.32f);

        // Outer halo
        p.setShader(bladeHaloGrad);
        tmpRect.set(bladeLeft - SynthLook.dp(8), bladeCy - haloHalf, bladeRight + SynthLook.dp(8), bladeCy + haloHalf);
        k.drawRoundRect(tmpRect, haloHalf, haloHalf, p);

        // Inner colored plasma aura
        p.setShader(bladeAuraGrad);
        tmpRect.set(bladeLeft - SynthLook.dp(2), bladeCy - auraHalf, bladeRight + SynthLook.dp(2), bladeCy + auraHalf);
        k.drawRoundRect(tmpRect, auraHalf, auraHalf, p);

        // White-hot core
        p.setShader(bladeCoreGrad);
        tmpRect.set(bladeLeft - SynthLook.dp(1), bladeCy - coreHalf, bladeRight, bladeCy + coreHalf);
        k.drawRoundRect(tmpRect, coreHalf, coreHalf, p);
        p.setShader(null);

        // Crackle arcs along the blade when active or sounding
        if (activeGlow > 0.04f) {
            cracklePath.rewind();
            float segLen = bladeLen / CRACKLE_SEGS;
            float amp = SynthLook.dp(4f + activeGlow * 10f);
            cracklePath.moveTo(bladeLeft, bladeCy);
            for (int i = 1; i < CRACKLE_SEGS; i++) {
                float sx = bladeLeft + i * segLen;
                float wave = (float) Math.sin(i * 1.9f + time * 31f) * (float) Math.cos(i * 0.7f - time * 17f);
                float nearBoost = 0f;
                for (int f = 0; f < MAX_FINGERS; f++) {
                    if (fGlow[f] > 0.01f) {
                        float d = Math.abs(sx - fx[f]) / Math.max(1f, SynthLook.dp(60));
                        if (d < 1f) nearBoost += (1f - d) * fGlow[f];
                    }
                }
                float sy = bladeCy + wave * amp * (0.35f + Math.min(1.2f, nearBoost));
                cracklePath.lineTo(sx, sy);
            }
            cracklePath.lineTo(bladeRight, bladeCy);
            stroke.setStrokeWidth(SynthLook.dp(1.4f + activeGlow * 0.8f));
            stroke.setColor(T.alpha(SynthLook.mix(hue, 0xFFFFFFFF, 0.72f), Math.min(0.9f, activeGlow * 0.85f)));
            k.drawPath(cracklePath, stroke);
        }

        // Machined hilt on left
        float hiltH = Math.min(h * 0.34f, SynthLook.dp(44));
        float hiltLeft = SynthLook.dp(8);
        tmpRect.set(hiltLeft, bladeCy - hiltH * 0.5f, hiltRight, bladeCy + hiltH * 0.5f);
        p.setShader(hiltGrad);
        k.drawRoundRect(tmpRect, SynthLook.dp(6), SynthLook.dp(6), p);
        p.setShader(null);
        stroke.setStrokeWidth(SynthLook.dp(1.2f));
        stroke.setColor(0xFF8C94A4);
        k.drawRoundRect(tmpRect, SynthLook.dp(6), SynthLook.dp(6), stroke);

        // Hilt grip ribs
        float gripStart = hiltLeft + SynthLook.dp(8);
        float gripEnd = hiltRight - SynthLook.dp(14);
        float ribGap = Math.max(SynthLook.dp(5), (gripEnd - gripStart) / 6f);
        p.setColor(0xFF0E1014);
        for (float rx = gripStart; rx < gripEnd; rx += ribGap) {
            tmpRect.set(rx, bladeCy - hiltH * 0.42f, rx + Math.max(2f, ribGap * 0.45f), bladeCy + hiltH * 0.42f);
            k.drawRoundRect(tmpRect, 2f, 2f, p);
        }
        // Emitter shroud
        p.setColor(0xFF282C35);
        tmpRect.set(hiltRight - SynthLook.dp(11), bladeCy - hiltH * 0.62f, hiltRight + SynthLook.dp(2), bladeCy + hiltH * 0.62f);
        k.drawRoundRect(tmpRect, SynthLook.dp(3), SynthLook.dp(3), p);
        // Activation LED
        p.setColor(anyDown || lv > 0.05f ? SynthLook.mix(hue, 0xFFFFFFFF, 0.35f) : T.alpha(hue, 0.45f));
        k.drawCircle(hiltRight - SynthLook.dp(18), bladeCy, SynthLook.dp(4), p);

        // Active finger plasma flares and note badges
        for (int i = 0; i < MAX_FINGERS; i++) {
            float g = fGlow[i];
            if (g <= 0.005f) continue;
            float x = fx[i], y = fy[i];
            // Vertical laser axis line
            stroke.setStrokeWidth(SynthLook.dp(1.2f));
            stroke.setColor(T.alpha(hue, 0.38f * g));
            k.drawLine(x, bladeCy, x, y, stroke);

            // Blade contact flare
            p.setColor(T.alpha(0xFFFFFFFF, 0.65f * g));
            k.drawCircle(x, bladeCy, SynthLook.dp(7 + 8 * g), p);
            stroke.setStrokeWidth(SynthLook.dp(2f * g));
            stroke.setColor(T.alpha(SynthLook.mix(hue, 0xFFFFFFFF, 0.5f), 0.7f * g));
            k.drawCircle(x, bladeCy, SynthLook.dp(14 + 18 * (1f - g)), stroke);

            // Finger ring
            stroke.setStrokeWidth(SynthLook.dp(2.2f));
            stroke.setColor(T.alpha(0xFFFFFFFF, 0.9f * g));
            k.drawCircle(x, y, SynthLook.dp(18 + 6 * g), stroke);
            p.setColor(T.alpha(hue, 0.25f * g));
            k.drawCircle(x, y, SynthLook.dp(18), p);

            if (held[i] >= 0) {
                float byY = y > bladeCy ? y - SynthLook.dp(30) : y + SynthLook.dp(38);
                byY = Math.max(minTextPx + SynthLook.dp(6), Math.min(h - SynthLook.dp(8), byY));
                ink.setTextSize(Math.max(minTextPx, SynthLook.dp(13)));
                ink.setColor(T.alpha(0xFFFFFFFF, g));
                k.drawText(by.name(held[i]), Math.max(bladeLeft + SynthLook.dp(16), Math.min(bladeRight - SynthLook.dp(16), x)), byY, ink);
            }
        }

        // Update & draw sparks
        for (int i = 0; i < spCount; i++) {
            spLife[i] += dt;
            if (spLife[i] >= spMax[i]) {
                spCount--;
                spX[i] = spX[spCount];
                spY[i] = spY[spCount];
                spVx[i] = spVx[spCount];
                spVy[i] = spVy[spCount];
                spLife[i] = spLife[spCount];
                spMax[i] = spMax[spCount];
                i--;
                continue;
            }
            spX[i] += spVx[i] * dt;
            spY[i] += spVy[i] * dt;
            spVx[i] *= 0.94f;
            spVy[i] *= 0.94f;
            float a = 1f - spLife[i] / spMax[i];
            p.setColor(T.alpha(a > 0.5f ? 0xFFFFFFFF : hue, a));
            k.drawCircle(spX[i], spY[i], SynthLook.dp(1.2f + 2f * a), p);
        }

        // Outer border
        stroke.setStrokeWidth(SynthLook.dp(1.2f));
        stroke.setColor(T.alpha(anyDown ? hue : SynthLook.LINE, anyDown ? 0.85f : 0.65f));
        k.drawRoundRect(bounds, SynthLook.dp(20), SynthLook.dp(20), stroke);
        k.restore();

        if (animating || spCount > 0) {
            postInvalidateOnAnimation();
        } else {
            lastNs = 0;
        }
    }

    private void setFinger(int id, float px, float py, boolean isNew) {
        if (id < 0 || id >= MAX_FINGERS) return;
        float cx = Math.max(bladeLeft, Math.min(bladeRight, px));
        float cy = Math.max(0f, Math.min(getHeight(), py));
        int n = noteAt(cx);
        fx[id] = cx;
        fy[id] = cy;
        fDown[id] = true;
        if (isNew || held[id] != n) {
            held[id] = n;
            float dist = Math.abs(cy - bladeCy) / Math.max(1f, getHeight() * 0.5f);
            float vel = Math.max(0.45f, Math.min(1f, 0.95f - dist * 0.35f));
            by.on(id, n, vel);
            spawnSparks(cx, bladeCy, isNew ? 6 : 3);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent m) {
        int a = m.getActionMasked();
        int idx = m.getActionIndex();
        int id = m.getPointerId(idx);
        if (a == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (Build.VERSION.SDK_INT >= 30) {
                requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER);
            }
        }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            setFinger(id, m.getX(idx), m.getY(idx), true);
            updateShape();
        } else if (a == MotionEvent.ACTION_MOVE) {
            int n = m.getPointerCount();
            for (int q = 0; q < n; q++) {
                setFinger(m.getPointerId(q), m.getX(q), m.getY(q), false);
            }
            updateShape();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            if (id >= 0 && id < MAX_FINGERS) {
                if (held[id] >= 0) {
                    by.off(id);
                    held[id] = -1;
                }
                fDown[id] = false;
            }
            updateShape();
        } else if (a == MotionEvent.ACTION_CANCEL) {
            quiet();
        }
        invalidate();
        return true;
    }

    void quiet() {
        for (int i = 0; i < MAX_FINGERS; i++) {
            if (held[i] >= 0) {
                by.off(i);
                held[i] = -1;
            }
            fDown[i] = false;
        }
        if (shaping) {
            shaping = false;
            lastBright = 0f;
            lastShape = 0f;
            lastShiver = 0f;
            by.shape(0f, 0f, 0f);
        }
    }

    @Override protected void onDetachedFromWindow() {
        quiet();
        super.onDetachedFromWindow();
    }
}
