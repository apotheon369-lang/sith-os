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
 * Plasma harp / zither: vertical glowing strings across an obsidian frame.
 * Tap or strum across the strings to pluck them; faster swipes pluck harder.
 * Supports up to 10 simultaneous fingers and smooth ring-out across 10 voices.
 */
final class SynthHarp extends View {
    private static final int MAX_FINGERS = 10;
    private static final int MAX_VOICES = 10;
    private static final int MAX_STRINGS = 24;
    private static final int MAX_TRAIL = 28;
    private static final float RING_SECONDS = 1.15f;

    private final SynthHand by;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path strPath = new Path();
    private final RectF bounds = new RectF();
    private final RectF tmpRect = new RectF();

    // Physical pointers
    private final boolean[] pDown = new boolean[MAX_FINGERS];
    private final float[] prevX = new float[MAX_FINGERS];
    private final float[] prevY = new float[MAX_FINGERS];
    private final long[] prevMs = new long[MAX_FINGERS];

    // Round-robin polyphonic voice pool for strummed strings
    private final int[] vNote = new int[MAX_VOICES];
    private final float[] vLife = new float[MAX_VOICES];
    private int nextVoice;

    // Per-string visual animation state
    private final float[] sx = new float[MAX_STRINGS];
    private final float[] amp = new float[MAX_STRINGS];
    private final float[] phase = new float[MAX_STRINGS];
    private final float[] flash = new float[MAX_STRINGS];
    private final float[] pluckY = new float[MAX_STRINGS];
    private int stringCount = 12;

    // Pre-allocated strum trail points
    private final float[] trX = new float[MAX_TRAIL];
    private final float[] trY = new float[MAX_TRAIL];
    private final float[] trLife = new float[MAX_TRAIL];
    private int trCount;

    // Cached layout & shaders
    private int lastW, lastH, lastHue, lastCount;
    private float minTextPx;
    private float padX, topBridge, botBridge;
    private RadialGradient bgGrad;
    private LinearGradient bridgeTopGrad;
    private LinearGradient bridgeBotGrad;

    private long lastNs;

    SynthHarp(Context c, SynthHand by) {
        super(c);
        this.by = by;
        java.util.Arrays.fill(vNote, -1);
        minTextPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11f, c.getResources().getDisplayMetrics());
        ink.setTypeface(SynthLook.bold());
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextSize(minTextPx);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Plasma harp. Strum across the strings to pluck notes. Faster swipes play louder");
    }

    private void rebuildMetrics(int w, int h, int hue, int count) {
        lastW = w;
        lastH = h;
        lastHue = hue;
        lastCount = count;
        stringCount = Math.max(8, Math.min(MAX_STRINGS, count));

        float corner = SynthLook.dp(20);
        bounds.set(0, 0, w, h);
        clipPath.rewind();
        clipPath.addRoundRect(bounds, corner, corner, Path.Direction.CW);

        padX = Math.max(SynthLook.dp(18), w * 0.055f);
        topBridge = Math.max(SynthLook.dp(28), h * 0.14f);
        botBridge = h - Math.max(SynthLook.dp(34), h * 0.16f);

        float usableW = Math.max(1f, w - padX * 2f);
        float step = stringCount > 1 ? usableW / (stringCount - 1) : 0f;
        for (int i = 0; i < stringCount; i++) {
            sx[i] = padX + i * step;
        }

        bgGrad = new RadialGradient(
                w * 0.5f, (topBridge + botBridge) * 0.5f,
                Math.max(w, h) * 0.72f,
                SynthLook.mix(hue, SynthLook.VOID, 0.80f),
                SynthLook.VOID,
                Shader.TileMode.CLAMP);

        bridgeTopGrad = new LinearGradient(
                0, 0, 0, topBridge,
                new int[]{0xFF282B33, 0xFF14161C, 0xFF0A0B0F},
                new float[]{0f, 0.6f, 1f},
                Shader.TileMode.CLAMP);

        bridgeBotGrad = new LinearGradient(
                0, botBridge, 0, h,
                new int[]{0xFF0A0B0F, 0xFF14161C, 0xFF282B33},
                new float[]{0f, 0.4f, 1f},
                Shader.TileMode.CLAMP);
    }

    private void addTrail(float x, float y) {
        if (trCount < MAX_TRAIL) {
            trX[trCount] = x;
            trY[trCount] = y;
            trLife[trCount] = 0f;
            trCount++;
        } else {
            // Overwrite oldest
            for (int i = 1; i < MAX_TRAIL; i++) {
                trX[i - 1] = trX[i];
                trY[i - 1] = trY[i];
                trLife[i - 1] = trLife[i];
            }
            trX[MAX_TRAIL - 1] = x;
            trY[MAX_TRAIL - 1] = y;
            trLife[MAX_TRAIL - 1] = 0f;
        }
    }

    private void pluck(int s, float py, float vel) {
        if (s < 0 || s >= stringCount) return;
        float clampedVel = Math.max(0.32f, Math.min(1f, vel));
        int v = nextVoice;
        nextVoice = (nextVoice + 1) % MAX_VOICES;
        if (vNote[v] >= 0) {
            by.off(v);
        }
        vNote[v] = s;
        vLife[v] = RING_SECONDS;
        by.on(v, s, clampedVel);

        float cy = Math.max(topBridge + 4f, Math.min(botBridge - 4f, py));
        amp[s] = SynthLook.dp(5f + 13f * clampedVel);
        phase[s] = 0f;
        flash[s] = 1f;
        pluckY[s] = cy;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) rebuildMetrics(w, h, by.hue(), by.count());
    }

    @Override protected void onDraw(Canvas k) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int hue = by.hue();
        int cnt = Math.max(8, by.count());
        if (w != lastW || h != lastH || hue != lastHue || cnt != lastCount || bgGrad == null) {
            rebuildMetrics(w, h, hue, cnt);
        }

        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;

        // Tick voice ring-out timers
        boolean anyVoice = false;
        for (int v = 0; v < MAX_VOICES; v++) {
            if (vNote[v] >= 0) {
                vLife[v] -= dt;
                if (vLife[v] <= 0f) {
                    by.off(v);
                    vNote[v] = -1;
                    vLife[v] = 0f;
                } else {
                    anyVoice = true;
                }
            }
        }

        boolean anyDown = false;
        for (int i = 0; i < MAX_FINGERS; i++) if (pDown[i]) { anyDown = true; break; }

        boolean animating = anyDown || anyVoice || trCount > 0;
        float lv = Math.min(1f, (float) Math.sqrt(Math.max(0f, by.level())) * 1.4f);
        if (lv > 0.01f) animating = true;

        // Background
        k.save();
        k.clipPath(clipPath);
        p.setStyle(Paint.Style.FILL);
        p.setShader(bgGrad);
        k.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Top and bottom obsidian bridges
        p.setShader(bridgeTopGrad);
        k.drawRect(0, 0, w, topBridge, p);
        p.setShader(bridgeBotGrad);
        k.drawRect(0, botBridge, w, h, p);
        p.setShader(null);

        stroke.setStrokeWidth(SynthLook.dp(1.2f));
        stroke.setColor(T.alpha(hue, 0.5f));
        k.drawLine(0, topBridge, w, topBridge, stroke);
        k.drawLine(0, botBridge, w, botBridge, stroke);

        // Determine label thinning so text stays legible at >= 11 sp
        float spacing = stringCount > 1 ? (w - padX * 2f) / (stringCount - 1) : w;
        ink.setTextSize(minTextPx);
        int labelStep = 1;
        while (labelStep < stringCount && spacing * labelStep < minTextPx * 1.9f) labelStep++;

        float strSpan = botBridge - topBridge;
        float strMidY = (topBridge + botBridge) * 0.5f;

        // Draw strings
        for (int i = 0; i < stringCount; i++) {
            if (amp[i] > 0.08f) {
                animating = true;
                float freq = 34f + (i / (float) stringCount) * 32f;
                phase[i] += dt * freq;
                amp[i] *= (float) Math.exp(-dt * 3.8f);
                if (amp[i] < 0.08f) amp[i] = 0f;
            }
            if (flash[i] > 0.008f) {
                animating = true;
                flash[i] -= dt * 2.8f;
                if (flash[i] < 0f) flash[i] = 0f;
            }

            boolean root = by.root(i);
            float baseX = sx[i];
            float vib = amp[i] * (float) Math.sin(phase[i]);
            float energy = Math.min(1f, flash[i] + amp[i] / Math.max(1f, SynthLook.dp(14)));
            int strCol = root ? SynthLook.mix(hue, 0xFFFFFFFF, 0.45f) : hue;

            strPath.rewind();
            strPath.moveTo(baseX, topBridge);
            if (Math.abs(vib) > 0.2f) {
                strPath.quadTo(baseX + vib * 1.4f, strMidY, baseX, botBridge);
            } else {
                strPath.lineTo(baseX, botBridge);
            }

            // Glow halo while vibrating
            if (energy > 0.03f) {
                stroke.setStrokeWidth(SynthLook.dp(5f + 7f * energy));
                stroke.setColor(T.alpha(strCol, 0.28f * energy));
                k.drawPath(strPath, stroke);

                stroke.setStrokeWidth(SynthLook.dp(2.6f + 2.2f * energy));
                stroke.setColor(T.alpha(SynthLook.mix(strCol, 0xFFFFFFFF, 0.4f), 0.65f * energy));
                k.drawPath(strPath, stroke);
            }

            // Core string
            float thick = SynthLook.dp(root ? 2.1f : 1.35f) + (stringCount - i) / (float) stringCount * SynthLook.dp(0.8f);
            stroke.setStrokeWidth(thick);
            stroke.setColor(energy > 0.05f ? SynthLook.mix(strCol, 0xFFFFFFFF, 0.65f * energy)
                    : root ? strCol : T.alpha(SynthLook.mix(strCol, SynthLook.INK, 0.25f), 0.62f));
            k.drawPath(strPath, stroke);

            // Tuning peg on top bridge
            p.setColor(energy > 0.05f ? 0xFFFFFFFF : root ? strCol : SynthLook.RAISED);
            k.drawCircle(baseX, topBridge * 0.5f, SynthLook.dp(root ? 4.8f : 3.5f), p);
            stroke.setStrokeWidth(SynthLook.dp(1f));
            stroke.setColor(T.alpha(strCol, 0.6f));
            k.drawCircle(baseX, topBridge * 0.5f, SynthLook.dp(root ? 4.8f : 3.5f), stroke);

            // Bottom anchor bead
            p.setColor(T.alpha(strCol, 0.5f + 0.5f * energy));
            k.drawCircle(baseX, botBridge, SynthLook.dp(2.6f), p);

            // Pluck flash flare
            if (flash[i] > 0.02f) {
                float r = SynthLook.dp(6f + (1f - flash[i]) * 26f);
                p.setColor(T.alpha(0xFFFFFFFF, 0.65f * flash[i]));
                k.drawCircle(baseX + vib * 0.7f, pluckY[i], SynthLook.dp(5f * flash[i]), p);
                stroke.setStrokeWidth(SynthLook.dp(1.8f * flash[i]));
                stroke.setColor(T.alpha(SynthLook.mix(strCol, 0xFFFFFFFF, 0.5f), 0.75f * flash[i]));
                k.drawCircle(baseX, pluckY[i], r, stroke);
            }

            // Note name on bottom bridge
            if (i % labelStep == 0 || root || energy > 0.15f) {
                ink.setColor(energy > 0.15f ? 0xFFFFFFFF : root ? SynthLook.mix(hue, 0xFFFFFFFF, 0.5f) : SynthLook.DIM);
                float labelY = botBridge + (h - botBridge) * 0.5f - (ink.ascent() + ink.descent()) * 0.5f;
                k.drawText(by.name(i), baseX, labelY, ink);
            }
        }

        // Draw subtle horizontal hint when completely idle
        if (!anyDown && !anyVoice && trCount == 0 && lv <= 0.01f) {
            ink.setColor(T.alpha(SynthLook.DIM, 0.55f));
            k.drawText("STRUM", w * 0.5f, strMidY - SynthLook.dp(6), ink);
            // Tiny subtle divider line inside harp frame
            p.setColor(T.alpha(hue, 0.1f));
            tmpRect.set(padX, strMidY + SynthLook.dp(6), w - padX, strMidY + SynthLook.dp(7));
            k.drawRect(tmpRect, p);
        }

        // Update & draw strum trails
        for (int i = 0; i < trCount; i++) {
            trLife[i] += dt;
            if (trLife[i] >= 0.28f) {
                trCount--;
                trX[i] = trX[trCount];
                trY[i] = trY[trCount];
                trLife[i] = trLife[trCount];
                i--;
                continue;
            }
            float a = 1f - trLife[i] / 0.28f;
            p.setColor(T.alpha(SynthLook.mix(hue, 0xFFFFFFFF, 0.6f), 0.55f * a));
            k.drawCircle(trX[i], trY[i], SynthLook.dp(3f + 4f * a), p);
        }

        // Outer frame border
        stroke.setStrokeWidth(SynthLook.dp(1.2f));
        stroke.setColor(T.alpha(anyDown ? hue : SynthLook.LINE, anyDown ? 0.85f : 0.65f));
        k.drawRoundRect(bounds, SynthLook.dp(20), SynthLook.dp(20), stroke);
        k.restore();

        if (animating || trCount > 0) {
            postInvalidateOnAnimation();
        } else {
            lastNs = 0;
        }
    }

    private int nearestString(float x) {
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < stringCount; i++) {
            float d = Math.abs(x - sx[i]);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    @Override public boolean onTouchEvent(MotionEvent m) {
        int a = m.getActionMasked();
        int idx = m.getActionIndex();
        int id = m.getPointerId(idx);
        long evMs = m.getEventTime();

        if (a == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (Build.VERSION.SDK_INT >= 30) {
                requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER);
            }
        }

        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            if (id >= 0 && id < MAX_FINGERS) {
                float x = m.getX(idx);
                float y = m.getY(idx);
                pDown[id] = true;
                prevX[id] = x;
                prevY[id] = y;
                prevMs[id] = evMs;
                addTrail(x, y);
                int s = nearestString(x);
                float posNorm = (y - topBridge) / Math.max(1f, botBridge - topBridge);
                float vel = 0.65f + 0.30f * Math.max(0f, Math.min(1f, posNorm));
                pluck(s, y, vel);
            }
        } else if (a == MotionEvent.ACTION_MOVE) {
            int count = m.getPointerCount();
            for (int q = 0; q < count; q++) {
                int pid = m.getPointerId(q);
                if (pid < 0 || pid >= MAX_FINGERS) continue;
                float x = m.getX(q);
                float y = m.getY(q);
                if (!pDown[pid]) {
                    pDown[pid] = true;
                    prevX[pid] = x;
                    prevY[pid] = y;
                    prevMs[pid] = evMs;
                    continue;
                }
                float px = prevX[pid];
                float dx = x - px;
                if (Math.abs(dx) > 0.5f) {
                    long dtMs = Math.max(4L, evMs - prevMs[pid]);
                    float speedPxPerMs = Math.abs(dx) / dtMs;
                    float refSpeed = Math.max(0.4f, SynthLook.dp(1.2f));
                    float vel = 0.35f + 0.65f * Math.min(1f, speedPxPerMs / refSpeed);
                    float lo = Math.min(px, x);
                    float hi = Math.max(px, x);
                    for (int s = 0; s < stringCount; s++) {
                        float stringX = sx[s];
                        boolean crossed = dx > 0f
                                ? (stringX > px && stringX <= x)
                                : (stringX < px && stringX >= x);
                        if (crossed) {
                            pluck(s, y, vel);
                        }
                    }
                    if (Math.abs(x - px) > SynthLook.dp(4) || Math.abs(y - prevY[pid]) > SynthLook.dp(4)) {
                        addTrail(x, y);
                    }
                }
                prevX[pid] = x;
                prevY[pid] = y;
                prevMs[pid] = evMs;
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            if (id >= 0 && id < MAX_FINGERS) {
                pDown[id] = false;
            }
        } else if (a == MotionEvent.ACTION_CANCEL) {
            quiet();
        }
        invalidate();
        return true;
    }

    void quiet() {
        for (int i = 0; i < MAX_FINGERS; i++) {
            pDown[i] = false;
        }
        for (int v = 0; v < MAX_VOICES; v++) {
            if (vNote[v] >= 0) {
                by.off(v);
                vNote[v] = -1;
                vLife[v] = 0f;
            }
        }
    }

    @Override protected void onDetachedFromWindow() {
        quiet();
        super.onDetachedFromWindow();
    }
}
