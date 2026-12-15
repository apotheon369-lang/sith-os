package com.sith.os;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Procedural dark-crimson parallax wallpapers rendered once off the main thread into three
 * depth layers (opaque RGB_565 backdrop + two ARGB_8888 midground/foreground layers).
 * Nothing animates while idle; changing styles crossfades smoothly.
 */
final class Wallpaper extends View {
    static final String[] STYLES = {"eclipse", "throne", "saber", "void"};

    private static final float OVER_0 = 0.04f, OVER_1 = 0.08f, OVER_2 = 0.13f;
    private static final int MAX_DIM_0 = 540, MAX_DIM_1 = 960, MAX_DIM_2 = 960;
    private static final long FADE_MS = 280L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sith-wall");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private final Store store;
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private final AtomicInteger renderGen = new AtomicInteger();

    private String currentStyle;
    private boolean followStore = true;
    private boolean attached;
    private float pageOffset;
    private float fade = 1f;
    private int viewW, viewH;

    private Layers current;
    private Layers previous;
    private ValueAnimator fadeAnim;

    private final SharedPreferences.OnSharedPreferenceChangeListener storeListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                    if (!Store.WALL.equals(key) || !followStore || store == null) return;
                    final String next = normalize(store.get(Store.WALL, STYLES[0]));
                    if (Looper.myLooper() == Looper.getMainLooper()) applyStyle(next, true);
                    else MAIN.post(() -> { if (attached) applyStyle(next, true); });
                }
            };

    Wallpaper(Context c, Host h) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        this.store = h != null ? h.store() : null;
        this.currentStyle = normalize(store != null ? store.get(Store.WALL, STYLES[0]) : STYLES[0]);
    }

    /** Horizontal parallax from page scroll; smoothly bounded so edges never show. */
    void offset(float pageOffset) {
        if (!Float.isFinite(pageOffset)) return;
        if (Math.abs(pageOffset - this.pageOffset) < 0.0005f) return;
        this.pageOffset = pageOffset;
        invalidate();
    }

    /** Switches wallpaper style with a smooth crossfade. */
    void style(String id) {
        if (!attached) followStore = false;
        applyStyle(normalize(id), true);
    }

    private void applyStyle(String next, boolean crossfade) {
        if (next.equals(currentStyle)) return;
        currentStyle = next;
        if (viewW <= 0 || viewH <= 0 || !attached) return;
        if (current != null && next.equals(current.style)
                && Math.abs(current.viewW - viewW) <= 2 && Math.abs(current.viewH - viewH) <= 2) {
            renderGen.incrementAndGet();
            return;
        }
        requestRender(crossfade);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (store != null && followStore) {
            store.onChange(storeListener);
            String saved = normalize(store.get(Store.WALL, STYLES[0]));
            if (!saved.equals(currentStyle)) currentStyle = saved;
        }
        if (viewW > 0 && viewH > 0 && (current == null || !currentStyle.equals(current.style))) {
            requestRender(false);
        }
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        renderGen.incrementAndGet();
        if (store != null) store.off(storeListener);
        cancelFade();
        if (previous != null) { previous.recycle(); previous = null; }
        if (current != null) { current.recycle(); current = null; }
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        viewW = w;
        viewH = h;
        if (w <= 0 || h <= 0 || !attached) return;
        if (current != null && current.style.equals(currentStyle)
                && Math.abs(current.viewW - w) <= 2 && Math.abs(current.viewH - h) <= 2) {
            return;
        }
        requestRender(false);
    }

    private void requestRender(final boolean crossfade) {
        final int w = viewW, h = viewH;
        if (w <= 0 || h <= 0) return;
        final String target = currentStyle;
        final int gen = renderGen.incrementAndGet();
        WORK.execute(() -> {
            if (gen != renderGen.get()) return;
            final Layers built = buildLayers(target, w, h, gen, renderGen);
            if (built == null) return;
            if (gen != renderGen.get()) {
                built.recycle();
                return;
            }
            MAIN.post(() -> {
                if (!attached || gen != renderGen.get()) {
                    built.recycle();
                    return;
                }
                acceptLayers(built, crossfade);
            });
        });
    }

    private void acceptLayers(Layers next, boolean crossfade) {
        cancelFade();
        if (previous != null) { previous.recycle(); previous = null; }
        if (current == null) {
            current = next;
            fade = 0f;
            startFade(200L);
            return;
        }
        if (!crossfade) {
            current.recycle();
            current = next;
            fade = 1f;
            invalidate();
            return;
        }
        previous = current;
        current = next;
        fade = 0f;
        startFade(FADE_MS);
    }

    private void startFade(long durationMs) {
        final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(durationMs);
        anim.setInterpolator(T.OUT);
        anim.addUpdateListener(a -> {
            fade = (Float) a.getAnimatedValue();
            invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (fadeAnim == a) fadeAnim = null;
                if (cancelled) return;
                fade = 1f;
                if (previous != null) { previous.recycle(); previous = null; }
                invalidate();
            }
        });
        fadeAnim = anim;
        anim.start();
    }

    private void cancelFade() {
        if (fadeAnim != null) {
            ValueAnimator a = fadeAnim;
            fadeAnim = null;
            a.cancel();
        }
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (current == null || (previous == null && fade < 1f)) {
            c.drawColor(T.VOID);
        }
        if (current == null && previous == null) return;

        float k = pageOffset * 0.65f;
        float norm = k / (1f + Math.abs(k));

        if (previous != null && fade < 1f) {
            drawLayers(c, previous, w, h, norm, 255);
            int curAlpha = Math.max(0, Math.min(255, Math.round(fade * 255f)));
            if (curAlpha > 0 && current != null) {
                drawLayers(c, current, w, h, norm, curAlpha);
            }
        } else if (current != null) {
            int curAlpha = fade >= 1f ? 255 : Math.max(0, Math.min(255, Math.round(fade * 255f)));
            if (curAlpha > 0) drawLayers(c, current, w, h, norm, curAlpha);
        }
    }

    private void drawLayers(Canvas c, Layers l, int w, int h, float norm, int alpha) {
        bmpPaint.setAlpha(alpha);
        drawOne(c, l.l0, w, h, OVER_0, -norm * (w * OVER_0 * 0.85f));
        drawOne(c, l.l1, w, h, OVER_1, -norm * (w * OVER_1 * 0.88f));
        drawOne(c, l.l2, w, h, OVER_2, -norm * (w * OVER_2 * 0.90f));
    }

    private void drawOne(Canvas c, Bitmap b, int w, int h, float overscan, float shiftPx) {
        if (b == null || b.isRecycled()) return;
        float margin = w * overscan;
        float clamped = Math.max(-margin, Math.min(margin, shiftPx));
        dst.set(-margin + clamped, 0f, w + margin + clamped, h);
        c.drawBitmap(b, null, dst, bmpPaint);
    }

    private static String normalize(String id) {
        if (id != null) {
            for (String s : STYLES) {
                if (s.equals(id)) return s;
            }
        }
        return STYLES[0];
    }

    private static final class Layers {
        final String style;
        final int viewW, viewH;
        final Bitmap l0, l1, l2;

        Layers(String style, int viewW, int viewH, Bitmap l0, Bitmap l1, Bitmap l2) {
            this.style = style;
            this.viewW = viewW;
            this.viewH = viewH;
            this.l0 = l0;
            this.l1 = l1;
            this.l2 = l2;
        }

        void recycle() {
            if (l0 != null && !l0.isRecycled()) l0.recycle();
            if (l1 != null && !l1.isRecycled()) l1.recycle();
            if (l2 != null && !l2.isRecycled()) l2.recycle();
        }
    }

    private static Layers buildLayers(String style, int vw, int vh, int gen, AtomicInteger currentGen) {
        Bitmap b0 = null, b1 = null, b2 = null;
        try {
            int[] d0 = layerSize(vw, vh, MAX_DIM_0, OVER_0);
            int[] d1 = layerSize(vw, vh, MAX_DIM_1, OVER_1);
            int[] d2 = layerSize(vw, vh, MAX_DIM_2, OVER_2);

            b0 = Bitmap.createBitmap(d0[0], d0[1], Bitmap.Config.RGB_565);
            if (gen != currentGen.get()) { b0.recycle(); return null; }
            b1 = Bitmap.createBitmap(d1[0], d1[1], Bitmap.Config.ARGB_8888);
            if (gen != currentGen.get()) { b0.recycle(); b1.recycle(); return null; }
            b2 = Bitmap.createBitmap(d2[0], d2[1], Bitmap.Config.ARGB_8888);
            if (gen != currentGen.get()) { b0.recycle(); b1.recycle(); b2.recycle(); return null; }

            Canvas c0 = new Canvas(b0);
            Canvas c1 = new Canvas(b1);
            Canvas c2 = new Canvas(b2);

            switch (style) {
                case "throne":
                    drawThrone(c0, d0[0], d0[1], d0[2], c1, d1[0], d1[1], d1[2], c2, d2[0], d2[1], d2[2]);
                    break;
                case "saber":
                    drawSaber(c0, d0[0], d0[1], d0[2], c1, d1[0], d1[1], d1[2], c2, d2[0], d2[1], d2[2]);
                    break;
                case "void":
                    drawVoid(c0, d0[0], d0[1], d0[2], c1, d1[0], d1[1], d1[2], c2, d2[0], d2[1], d2[2]);
                    break;
                case "eclipse":
                default:
                    drawEclipse(c0, d0[0], d0[1], d0[2], c1, d1[0], d1[1], d1[2], c2, d2[0], d2[1], d2[2]);
                    break;
            }
            return new Layers(style, vw, vh, b0, b1, b2);
        } catch (OutOfMemoryError e) {
            if (b0 != null && !b0.isRecycled()) b0.recycle();
            if (b1 != null && !b1.isRecycled()) b1.recycle();
            if (b2 != null && !b2.isRecycled()) b2.recycle();
            return null;
        }
    }

    /** Returns {bitmapWidth, bitmapHeight, visibleViewportWidth}. */
    private static int[] layerSize(int vw, int vh, int maxDim, float overscan) {
        float scale = Math.min(1f, maxDim / (float) Math.max(vw, vh));
        int visW = Math.max(16, Math.round(vw * scale));
        int h = Math.max(16, Math.round(vh * scale));
        int w = Math.max(visW + 2, Math.round(visW * (1f + 2f * overscan)));
        return new int[]{w, h, visW};
    }

    // -------------------------------------------------------------------------
    // Style 1: ECLIPSE — Black sun with a crimson corona over a 3D ridge
    // -------------------------------------------------------------------------

    private static void drawEclipse(
            Canvas c0, float w0, float h0, float vis0,
            Canvas c1, float w1, float h1, float vis1,
            Canvas c2, float w2, float h2, float vis2) {

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        Path path = new Path();

        // Layer 0: Deep atmospheric crimson-black sky, wide halo, faint high stars, low horizon mist
        float cx0 = w0 * 0.5f, sunY0 = h0 * 0.215f;
        p.setShader(new LinearGradient(0, 0, 0, h0,
                new int[]{T.VOID, mix(T.VOID, T.CARD, 0.72f), T.VOID, T.VOID, mix(T.VOID, T.CARD, 0.85f), T.VOID},
                new float[]{0f, 0.21f, 0.44f, 0.64f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        c0.drawRect(0, 0, w0, h0, p);

        float haloR0 = Math.max(1f, vis0 * 0.92f);
        p.setShader(new RadialGradient(cx0, sunY0, haloR0,
                new int[]{T.alpha(T.BLOOD, 0.38f), T.alpha(T.LINE, 0.22f), T.alpha(T.CARD, 0.12f), 0},
                new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c0.drawCircle(cx0, sunY0, haloR0, p);

        // Distant red-tinted horizon mist below the calm middle zone
        c0.save();
        c0.translate(cx0, h0 * 0.74f);
        c0.scale(1.8f, 0.52f);
        float mistR = Math.max(1f, vis0 * 0.42f);
        p.setShader(new RadialGradient(0, 0, mistR,
                new int[]{T.alpha(T.BLOOD, 0.26f), T.alpha(T.LINE, 0.12f), 0},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c0.drawCircle(0, 0, mistR, p);
        c0.restore();

        // Faint stars strictly in the upper sky (avoiding middle label area & eclipse disc)
        p.setShader(null);
        Rng rng0 = new Rng(0xEC1195EL);
        float sunExclude = Math.min(vis0 * 0.24f, h0 * 0.125f);
        for (int i = 0; i < 48; i++) {
            float sx = rng0.next() * w0;
            float sy = rng0.next() * h0 * 0.37f;
            float dx = sx - cx0, dy = sy - sunY0;
            if (dx * dx + dy * dy < sunExclude * sunExclude) continue;
            float sr = 0.55f + rng0.next() * 0.95f;
            float sa = (0.10f + rng0.next() * 0.28f) * (1f - sy / (h0 * 0.42f));
            p.setColor(T.alpha(i % 4 == 0 ? T.EMBER : T.DIM, sa));
            c0.drawCircle(sx, sy, sr, p);
        }

        // Layer 1: Crimson corona, streamers, black sun, and distant sculpted 3D ridge
        float cx1 = w1 * 0.5f, sunY1 = h1 * 0.215f;
        float sunR = Math.min(vis1 * 0.165f, h1 * 0.088f);

        float outerR = Math.max(1f, sunR * 3.15f);
        p.setShader(new RadialGradient(cx1, sunY1, outerR,
                new int[]{T.alpha(T.CRIMSON, 0.48f), T.alpha(T.BLOOD, 0.28f), T.alpha(T.LINE, 0.10f), 0},
                new float[]{0.26f, 0.50f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(cx1, sunY1, outerR, p);

        float innerR = Math.max(1f, sunR * 1.72f);
        p.setShader(new RadialGradient(cx1, sunY1, innerR,
                new int[]{T.alpha(T.EMBER, 0.88f), T.alpha(T.CRIMSON, 0.68f), T.alpha(T.BLOOD, 0.24f), 0},
                new float[]{0.52f, 0.66f, 0.84f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(cx1, sunY1, innerR, p);

        // Coronal streamers (dipole-weighted, shorter downward to keep middle calm)
        Rng rng1 = new Rng(0xC0209AL);
        int rays = 36;
        for (int i = 0; i < rays; i++) {
            float angle = (float) (i * (Math.PI * 2.0 / rays) + (rng1.next() - 0.5f) * 0.08f);
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            float dipole = (float) Math.abs(Math.cos(angle + 0.42f));
            float downDamp = sin > 0.2f ? 0.74f : 1f;
            float len = sunR * (1.24f + (0.48f * dipole + 0.34f * rng1.next()) * downDamp);
            float halfW = sunR * (0.045f + rng1.next() * 0.045f);
            float px = -sin, py = cos;

            path.reset();
            path.moveTo(cx1 + cos * (sunR * 0.96f) - px * halfW, sunY1 + sin * (sunR * 0.96f) - py * halfW);
            path.lineTo(cx1 + cos * len, sunY1 + sin * len);
            path.lineTo(cx1 + cos * (sunR * 0.96f) + px * halfW, sunY1 + sin * (sunR * 0.96f) + py * halfW);
            path.close();

            p.setShader(new LinearGradient(
                    cx1 + cos * sunR, sunY1 + sin * sunR,
                    cx1 + cos * len, sunY1 + sin * len,
                    new int[]{T.alpha(T.EMBER, 0.38f), T.alpha(T.CRIMSON, 0.16f), 0},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c1.drawPath(path, p);
        }

        // Razor bright eclipse ring + top-right diamond crescent flare
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, sunR * 0.048f));
        p.setColor(T.alpha(T.EMBER, 0.86f));
        c1.drawCircle(cx1, sunY1, sunR * 1.015f, p);

        RectF arcBounds = new RectF(cx1 - sunR * 1.015f, sunY1 - sunR * 1.015f, cx1 + sunR * 1.015f, sunY1 + sunR * 1.015f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1.5f, sunR * 0.042f));
        p.setColor(T.alpha(mix(T.EMBER, T.INK, 0.68f), 0.92f));
        c1.drawArc(arcBounds, -66f, 62f, false, p);

        // Black sun disc
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx1 + sunR * 0.28f, sunY1 - sunR * 0.28f, Math.max(1f, sunR * 1.25f),
                new int[]{mix(T.VOID, T.CARD, 0.28f), T.VOID, T.VOID},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(cx1, sunY1, sunR, p);

        // Subtle flare glint on top-right rim
        float glintAngle = (float) Math.toRadians(-36.0);
        float gx = cx1 + (float) Math.cos(glintAngle) * sunR * 1.01f;
        float gy = sunY1 + (float) Math.sin(glintAngle) * sunR * 1.01f;
        float glintR = Math.max(1f, sunR * 0.34f);
        p.setShader(new RadialGradient(gx, gy, glintR,
                new int[]{T.alpha(T.INK, 0.85f), T.alpha(T.EMBER, 0.55f), T.alpha(T.CRIMSON, 0.16f), 0},
                new float[]{0f, 0.22f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(gx, gy, glintR, p);

        // Far 3D sculpted mountain ridge on Layer 1
        float[] farX = {-0.04f, 0.06f, 0.17f, 0.28f, 0.38f, 0.48f, 0.56f, 0.67f, 0.78f, 0.88f, 0.96f, 1.04f};
        float[] farY = {0.72f, 0.67f, 0.725f, 0.695f, 0.745f, 0.73f, 0.755f, 0.715f, 0.685f, 0.725f, 0.675f, 0.73f};
        drawRidge3D(c1, p, path, w1, h1, cx1, farX, farY,
                mix(T.CARD, T.LINE, 0.46f), T.CARD, T.VOID,
                T.alpha(T.BLOOD, 0.38f), T.alpha(T.CRIMSON, 0.46f), Math.max(1.1f, vis1 * 0.0032f));

        // Layer 2: Valley mist separator + bold foreground 3D obsidian-crimson ridge
        p.setShader(new LinearGradient(0, h2 * 0.68f, 0, h2 * 0.86f,
                new int[]{0, T.alpha(T.VOID, 0.42f), T.alpha(T.CARD, 0.32f), 0},
                new float[]{0f, 0.42f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c2.drawRect(0, h2 * 0.68f, w2, h2 * 0.86f, p);

        float cx2 = w2 * 0.5f;
        float[] nearX = {-0.04f, 0.08f, 0.19f, 0.31f, 0.42f, 0.51f, 0.62f, 0.73f, 0.84f, 0.94f, 1.04f};
        float[] nearY = {0.77f, 0.73f, 0.79f, 0.765f, 0.815f, 0.795f, 0.82f, 0.77f, 0.735f, 0.78f, 0.745f};
        drawRidge3D(c2, p, path, w2, h2, cx2, nearX, nearY,
                mix(T.RAISED, T.BLOOD, 0.36f), T.CARD, T.VOID,
                T.alpha(T.BLOOD, 0.55f), 0, 0f);

        // Specular crimson-ember crest highlight peaking directly under the eclipse
        path.reset();
        path.moveTo(nearX[0] * w2, nearY[0] * h2);
        for (int i = 1; i < nearX.length; i++) path.lineTo(nearX[i] * w2, nearY[i] * h2);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.BEVEL);
        p.setStrokeWidth(Math.max(1.5f, vis2 * 0.0046f));
        p.setShader(new LinearGradient(0, 0, w2, 0,
                new int[]{T.alpha(T.LINE, 0.45f), T.alpha(T.BLOOD, 0.75f), T.alpha(T.EMBER, 0.85f),
                        T.alpha(T.BLOOD, 0.75f), T.alpha(T.LINE, 0.45f)},
                new float[]{0f, 0.28f, 0.50f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c2.drawPath(path, p);

        // Deep foreground corner crags anchoring the very bottom
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        float[] lowX = {-0.04f, 0.14f, 0.28f, 0.50f, 0.72f, 0.88f, 1.04f};
        float[] lowY = {0.87f, 0.845f, 0.91f, 0.945f, 0.905f, 0.84f, 0.88f};
        drawRidge3D(c2, p, path, w2, h2, cx2, lowX, lowY,
                T.CARD, T.VOID, T.VOID,
                T.alpha(T.LINE, 0.38f), T.alpha(T.LINE, 0.42f), Math.max(1.0f, vis2 * 0.0028f));
    }

    private static void drawRidge3D(
            Canvas c, Paint p, Path path, float w, float h, float lightX,
            float[] rx, float[] ry, int topColor, int midColor, int botColor,
            int litFaceColor, int crestColor, float crestStroke) {
        int n = rx.length;
        float minY = h;
        for (int i = 0; i < n; i++) minY = Math.min(minY, ry[i] * h);

        // Solid mountain silhouette body
        path.reset();
        path.moveTo(rx[0] * w, ry[0] * h);
        for (int i = 1; i < n; i++) path.lineTo(rx[i] * w, ry[i] * h);
        path.lineTo(rx[n - 1] * w, h);
        path.lineTo(rx[0] * w, h);
        path.close();

        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, minY, 0, Math.max(minY + 1f, h),
                new int[]{topColor, midColor, botColor},
                new float[]{0f, 0.38f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(path, p);

        // Faceted 3D slope planes descending from each peak
        for (int i = 1; i < n - 1; i++) {
            if (ry[i] < ry[i - 1] && ry[i] < ry[i + 1]) {
                float px = rx[i] * w, py = ry[i] * h;
                float lx = rx[i - 1] * w, ly = ry[i - 1] * h;
                float rrx = rx[i + 1] * w, rry = ry[i + 1] * h;
                float spineX = px + (px < lightX ? w * 0.025f : -w * 0.025f);
                float spineY = Math.min(h, py + (h - py) * 0.72f);

                boolean rightLit = px < lightX;

                // Left triangular slope
                path.reset();
                path.moveTo(px, py);
                path.lineTo(lx, ly);
                path.lineTo(spineX, spineY);
                path.close();
                p.setShader(new LinearGradient(px, py, spineX, spineY,
                        rightLit ? T.alpha(T.VOID, 0.76f) : litFaceColor,
                        0, Shader.TileMode.CLAMP));
                c.drawPath(path, p);

                // Right triangular slope
                path.reset();
                path.moveTo(px, py);
                path.lineTo(rrx, rry);
                path.lineTo(spineX, spineY);
                path.close();
                p.setShader(new LinearGradient(px, py, spineX, spineY,
                        rightLit ? litFaceColor : T.alpha(T.VOID, 0.76f),
                        0, Shader.TileMode.CLAMP));
                c.drawPath(path, p);
            }
        }

        if (crestColor != 0 && crestStroke > 0f) {
            path.reset();
            path.moveTo(rx[0] * w, ry[0] * h);
            for (int i = 1; i < n; i++) path.lineTo(rx[i] * w, ry[i] * h);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.BEVEL);
            p.setStrokeWidth(crestStroke);
            p.setColor(crestColor);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    // -------------------------------------------------------------------------
    // Style 2: THRONE — Perspective hall of pillars with a red light
    // -------------------------------------------------------------------------

    private static void drawThrone(
            Canvas c0, float w0, float h0, float vis0,
            Canvas c1, float w1, float h1, float vis1,
            Canvas c2, float w2, float h2, float vis2) {

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        Path path = new Path();
        float vyFrac = 0.285f;

        // Layer 0: Vaulted obsidian hall, perspective floor & ceiling, distant red sanctuary light
        float cx0 = w0 * 0.5f, vy0 = h0 * vyFrac;
        c0.drawColor(T.VOID);

        // Subtle ceiling & floor base tones
        p.setShader(new LinearGradient(0, 0, 0, h0,
                new int[]{T.CARD, T.VOID, T.VOID, mix(T.VOID, T.CARD, 0.68f), T.VOID},
                new float[]{0f, vyFrac, 0.54f, 0.84f, 1f}, Shader.TileMode.CLAMP));
        c0.drawRect(0, 0, w0, h0, p);

        // Sanctuary atmospheric red glow (concentrated near vy, fades cleanly before middle labels)
        c0.save();
        c0.translate(cx0, vy0);
        c0.scale(1.0f, 1.35f);
        float glowR0 = Math.max(1f, vis0 * 0.62f);
        p.setShader(new RadialGradient(0, 0, glowR0,
                new int[]{T.alpha(T.BLOOD, 0.56f), T.alpha(T.LINE, 0.28f), T.alpha(T.CARD, 0.14f), 0},
                new float[]{0f, 0.34f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        c0.drawCircle(0, 0, glowR0, p);
        c0.restore();

        // Perspective ceiling ribs
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, vis0 * 0.003f));
        for (int i = -3; i <= 3; i++) {
            float tx = cx0 + i * vis0 * 0.22f;
            p.setShader(new LinearGradient(cx0, vy0, tx, 0,
                    T.alpha(T.LINE, 0.28f), T.alpha(T.CARD, 0.45f), Shader.TileMode.CLAMP));
            c0.drawLine(cx0, vy0, tx, 0, p);
        }

        // Perspective polished obsidian floor lines
        float floorTop = vy0 + h0 * 0.075f;
        for (int i = -4; i <= 4; i++) {
            float bx = cx0 + i * vis0 * 0.26f;
            p.setShader(new LinearGradient(cx0, floorTop, bx, h0,
                    new int[]{0, T.alpha(T.LINE, 0.22f), T.alpha(T.LINE, 0.32f)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c0.drawLine(cx0, floorTop, bx, h0, p);
        }
        for (int i = 1; i <= 6; i++) {
            float t = i / 6f;
            float y = floorTop + (h0 - floorTop) * (t * t * 0.85f + t * 0.15f);
            float alpha = (i <= 3) ? 0.12f : 0.24f;
            p.setShader(new LinearGradient(0, y, w0, y,
                    new int[]{0, T.alpha(T.LINE, alpha), T.alpha(T.BLOOD, alpha * 0.8f), T.alpha(T.LINE, alpha), 0},
                    new float[]{0.08f, 0.32f, 0.50f, 0.68f, 0.92f}, Shader.TileMode.CLAMP));
            c0.drawLine(0, y, w0, y, p);
        }

        // Soft vertical red reflection down the polished obsidian floor (subdued in the middle!)
        p.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(cx0 - vis0 * 0.055f, floorTop);
        path.lineTo(cx0 + vis0 * 0.055f, floorTop);
        path.lineTo(cx0 + vis0 * 0.24f, h0);
        path.lineTo(cx0 - vis0 * 0.24f, h0);
        path.close();
        p.setShader(new LinearGradient(0, floorTop, 0, h0,
                new int[]{T.alpha(T.BLOOD, 0.34f), T.alpha(T.LINE, 0.14f), T.alpha(T.LINE, 0.10f), T.alpha(T.BLOOD, 0.24f), 0},
                new float[]{0f, 0.26f, 0.62f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        c0.drawPath(path, p);

        // Distant glowing red sanctuary doorway at vanishing point
        float doorW = vis0 * 0.064f, doorH = h0 * 0.135f;
        float doorTop = vy0 - doorH * 0.56f, doorBot = vy0 + doorH * 0.44f;

        // Recessed sanctuary frame
        float framePad = doorW * 0.42f;
        p.setShader(new LinearGradient(0, doorTop - framePad, 0, doorBot,
                T.RAISED, T.VOID, Shader.TileMode.CLAMP));
        c0.drawRect(cx0 - doorW * 0.5f - framePad, doorTop - framePad * 0.8f,
                cx0 + doorW * 0.5f + framePad, doorBot + framePad * 0.4f, p);

        // Red light portal core
        p.setShader(new LinearGradient(0, doorTop, 0, doorBot,
                new int[]{T.EMBER, T.CRIMSON, T.BLOOD},
                new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
        c0.drawRect(cx0 - doorW * 0.5f, doorTop, cx0 + doorW * 0.5f, doorBot, p);

        // Hot narrow vertical heart of the doorway light
        p.setShader(new LinearGradient(0, doorTop, 0, doorBot,
                new int[]{T.alpha(T.INK, 0.72f), T.alpha(T.EMBER, 0.75f), T.alpha(T.CRIMSON, 0.35f)},
                new float[]{0f, 0.40f, 1f}, Shader.TileMode.CLAMP));
        c0.drawRect(cx0 - doorW * 0.16f, doorTop + doorH * 0.06f, cx0 + doorW * 0.16f, doorBot - doorH * 0.10f, p);

        // Three subtle receding obsidian steps beneath the doorway
        p.setShader(null);
        for (int s = 0; s < 3; s++) {
            float sw = doorW * (1.25f + s * 0.45f);
            float sy = doorBot + s * (h0 * 0.011f);
            p.setColor(T.alpha(T.LINE, 0.45f - s * 0.10f));
            c0.drawRect(cx0 - sw, sy, cx0 + sw, sy + Math.max(1f, h0 * 0.004f), p);
        }

        // Layer 1: Three receding pairs of 3D Sith hall pillars + overhead stone beams
        float cx1 = w1 * 0.5f, vy1 = h1 * vyFrac;
        float[] scales = {0.34f, 0.55f, 0.82f};
        float[] lightStrengths = {0.95f, 0.72f, 0.52f};
        for (int i = 0; i < scales.length; i++) {
            drawPillarPair(c1, p, path, cx1, vy1, vis1, h1, scales[i], lightStrengths[i], true);
        }

        // Layer 2: Massive foreground pillars framing the left/right edges for deep parallax
        float cx2 = w2 * 0.5f, vy2 = h2 * vyFrac;
        drawPillarPair(c2, p, path, cx2, vy2, vis2, h2, 1.18f, 0.38f, false);

        // Subtle dark foreground ceiling crown and bottom step vignette
        p.setShader(new LinearGradient(0, 0, 0, h2 * 0.075f,
                T.alpha(T.VOID, 0.88f), 0, Shader.TileMode.CLAMP));
        c2.drawRect(0, 0, w2, h2 * 0.075f, p);

        p.setShader(new LinearGradient(0, h2 * 0.90f, 0, h2,
                0, T.alpha(T.VOID, 0.85f), Shader.TileMode.CLAMP));
        c2.drawRect(0, h2 * 0.90f, w2, h2, p);
    }

    private static void drawPillarPair(
            Canvas c, Paint p, Path path, float cx, float vy, float visW, float h,
            float scale, float lightStr, boolean drawBeam) {
        float hallHalf = visW * 0.34f * scale;
        float frontW = visW * 0.135f * scale;
        float yTop = vy - h * 0.44f * scale;
        float yBot = vy + h * 0.58f * scale;
        float backScale = scale * 0.84f;
        float yTopBack = vy - h * 0.44f * backScale;
        float yBotBack = vy + h * 0.58f * backScale;

        // Overhead monolithic arch lintel connecting the pillar pair
        if (drawBeam) {
            float beamH = h * 0.042f * scale;
            // Beam underside catching red bounce light
            path.reset();
            path.moveTo(cx - hallHalf, yTop + beamH);
            path.lineTo(cx + hallHalf, yTop + beamH);
            path.lineTo(cx + hallHalf * 0.84f, yTopBack + beamH * 0.84f);
            path.lineTo(cx - hallHalf * 0.84f, yTopBack + beamH * 0.84f);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(cx - hallHalf, 0, cx + hallHalf, 0,
                    new int[]{T.CARD, T.alpha(T.BLOOD, 0.48f * lightStr), T.CARD},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, p);

            // Beam front face
            p.setShader(new LinearGradient(0, yTop, 0, yTop + beamH,
                    T.VOID, T.CARD, Shader.TileMode.CLAMP));
            c.drawRect(cx - hallHalf - frontW, yTop, cx + hallHalf + frontW, yTop + beamH, p);

            // Crisp bottom lip highlight
            p.setShader(null);
            p.setColor(T.alpha(T.LINE, 0.55f * lightStr));
            c.drawRect(cx - hallHalf, yTop + beamH - Math.max(1f, scale * 1.4f),
                    cx + hallHalf, yTop + beamH, p);
        }

        // Draw symmetric left (-1) and right (+1) pillars
        for (int dir = -1; dir <= 1; dir += 2) {
            float xIn = cx + dir * hallHalf;
            float xOut = cx + dir * (hallHalf + frontW);
            float xBack = cx + dir * (hallHalf * 0.84f);

            // 1. Inner 3D face (angled toward the red sanctuary light)
            path.reset();
            path.moveTo(xIn, yTop);
            path.lineTo(xBack, yTopBack);
            path.lineTo(xBack, yBotBack);
            path.lineTo(xIn, yBot);
            path.close();

            int litPeak = mix(T.LINE, T.BLOOD, 0.35f + 0.55f * lightStr);
            float peakFrac = Math.max(0.15f, Math.min(0.65f, (vy - yTop) / Math.max(1f, yBot - yTop)));
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, yTop, 0, yBot,
                    new int[]{T.CARD, litPeak, mix(T.CARD, T.LINE, 0.35f * lightStr), T.VOID},
                    new float[]{0f, peakFrac, peakFrac + 0.32f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, p);

            // 2. Front 3D face (facing viewer, deeply shadowed obsidian)
            float left = Math.min(xIn, xOut), right = Math.max(xIn, xOut);
            p.setShader(new LinearGradient(xIn, 0, xOut, 0,
                    mix(T.CARD, T.RAISED, 0.45f * lightStr), T.VOID, Shader.TileMode.CLAMP));
            c.drawRect(left, yTop, right, yBot, p);

            // Subtle carved horizontal monolithic joints on front face
            p.setShader(null);
            float segStep = (yBot - yTop) / 5f;
            for (int k = 1; k < 5; k++) {
                float sy = yTop + k * segStep;
                p.setColor(T.alpha(T.VOID, 0.70f));
                c.drawRect(left, sy, right, sy + Math.max(1f, 1.5f * scale), p);
                p.setColor(T.alpha(T.LINE, 0.25f * lightStr));
                c.drawRect(left, sy + Math.max(1f, 1.5f * scale), right, sy + Math.max(2f, 2.8f * scale), p);
            }

            // Stepped 3D base plinth & upper capital
            float capH = (yBot - yTop) * 0.048f;
            float capExt = frontW * 0.14f;
            p.setColor(mix(T.VOID, T.CARD, 0.85f));
            c.drawRect(left - capExt * 0.4f, yBot - capH, right + capExt * 0.4f, yBot, p);
            c.drawRect(left - capExt * 0.4f, yTop, right + capExt * 0.4f, yTop + capH * 0.9f, p);

            // 3. Specular vertical crimson rim along the inner pillar edge
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.1f, 1.8f * scale));
            p.setShader(new LinearGradient(0, yTop, 0, yBot,
                    new int[]{T.alpha(T.LINE, 0.35f),
                            T.alpha(mix(T.CRIMSON, T.EMBER, lightStr * 0.55f), 0.72f * lightStr + 0.18f),
                            T.alpha(T.BLOOD, 0.55f * lightStr),
                            T.alpha(T.LINE, 0.22f)},
                    new float[]{0f, peakFrac, peakFrac + 0.34f, 1f}, Shader.TileMode.CLAMP));
            c.drawLine(xIn, yTop, xIn, yBot, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    // -------------------------------------------------------------------------
    // Style 3: SABER — One glowing crimson blade in fog
    // -------------------------------------------------------------------------

    private static void drawSaber(
            Canvas c0, float w0, float h0, float vis0,
            Canvas c1, float w1, float h1, float vis1,
            Canvas c2, float w2, float h2, float vis2) {

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        // Shared normalized blade endpoints (diagonal lower-left hilt -> upper-right tip)
        float emXFrac = -0.17f, emYFrac = 0.72f;
        float tipXFrac = 0.31f, tipYFrac = 0.145f;

        // Layer 0: Deep obsidian sky + broad diagonal crimson scattering in distant fog
        float cx0 = w0 * 0.5f;
        c0.drawColor(T.VOID);

        float ex0 = cx0 + vis0 * emXFrac, ey0 = h0 * emYFrac;
        float tx0 = cx0 + vis0 * tipXFrac, ty0 = h0 * tipYFrac;

        // Soft volumetric glow puffs scattered along the blade trajectory
        for (int i = 0; i <= 6; i++) {
            float t = i / 6f;
            float px = ex0 + (tx0 - ex0) * t;
            float py = ey0 + (ty0 - ey0) * t;
            // Slightly calmer in the middle icon band (t ~ 0.35..0.65)
            float midCalm = 1f - 0.32f * (float) Math.sin(t * Math.PI);
            float rad = Math.max(1f, vis0 * (0.48f + 0.10f * (1f - t)));
            p.setShader(new RadialGradient(px, py, rad,
                    new int[]{T.alpha(T.BLOOD, 0.24f * midCalm), T.alpha(T.LINE, 0.13f * midCalm), 0},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            c0.drawCircle(px, py, rad, p);
        }

        // Corner shadows to deepen the fog mood
        p.setShader(new RadialGradient(cx0 - vis0 * 0.42f, h0 * 0.16f, Math.max(1f, vis0 * 0.75f),
                new int[]{T.alpha(T.VOID, 0.75f), 0}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c0.drawRect(0, 0, w0, h0, p);

        // Layer 1: Mid-fog banks, sculpted 3D Sith hilt, and glowing crimson plasma blade
        float cx1 = w1 * 0.5f;
        float ex1 = cx1 + vis1 * emXFrac, ey1 = h1 * emYFrac;
        float tx1 = cx1 + vis1 * tipXFrac, ty1 = h1 * tipYFrac;
        float bdx = tx1 - ex1, bdy = ty1 - ey1;
        float bladeLen = (float) Math.hypot(bdx, bdy);
        float angleDeg = (float) Math.toDegrees(Math.atan2(bdy, bdx));

        // Back-lit fog clouds drifting behind the blade
        Rng rng1 = new Rng(0x5ABE201L);
        for (int i = 0; i < 10; i++) {
            float t = rng1.next();
            float fx = ex1 + bdx * t + (rng1.next() - 0.5f) * vis1 * 0.65f;
            float fy = ey1 + bdy * t + (rng1.next() - 0.5f) * h1 * 0.22f;
            float rx = vis1 * (0.28f + rng1.next() * 0.28f);
            float ry = rx * (0.34f + rng1.next() * 0.20f);
            c1.save();
            c1.translate(fx, fy);
            c1.scale(1f, ry / Math.max(1f, rx));
            float puffA = (fy > h1 * 0.32f && fy < h1 * 0.68f) ? 0.14f : 0.22f;
            p.setShader(new RadialGradient(0, 0, Math.max(1f, rx),
                    new int[]{T.alpha(i % 2 == 0 ? T.BLOOD : T.LINE, puffA), 0},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            c1.drawCircle(0, 0, rx, p);
            c1.restore();
        }

        // Draw blade & hilt in blade-aligned local coordinates (emitter at origin, blade along +X)
        c1.save();
        c1.translate(ex1, ey1);
        c1.rotate(angleDeg);

        float outerHalf = vis1 * 0.19f;
        float midHalf = vis1 * 0.056f;
        float coreHalf = Math.max(2.2f, vis1 * 0.0135f);
        float hotHalf = Math.max(1.0f, vis1 * 0.0052f);

        // 1. Broad crimson fog sheath around blade
        RectF sheath = new RectF(-outerHalf * 0.35f, -outerHalf, bladeLen + outerHalf * 0.65f, outerHalf);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, -outerHalf, 0, outerHalf,
                new int[]{0, T.alpha(T.BLOOD, 0.24f), T.alpha(T.CRIMSON, 0.36f), T.alpha(T.BLOOD, 0.24f), 0},
                new float[]{0f, 0.30f, 0.50f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        c1.drawRoundRect(sheath, outerHalf, outerHalf, p);

        // Soft tip & emitter glow caps
        p.setShader(new RadialGradient(bladeLen, 0, Math.max(1f, outerHalf * 0.85f),
                new int[]{T.alpha(T.CRIMSON, 0.42f), T.alpha(T.BLOOD, 0.16f), 0},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(bladeLen, 0, outerHalf * 0.85f, p);

        // 2. Tight intense crimson plasma bloom
        RectF bloom = new RectF(-midHalf * 0.25f, -midHalf, bladeLen + midHalf * 0.45f, midHalf);
        p.setShader(new LinearGradient(0, -midHalf, 0, midHalf,
                new int[]{0, T.alpha(T.CRIMSON, 0.72f), T.alpha(T.EMBER, 0.86f), T.alpha(T.CRIMSON, 0.72f), 0},
                new float[]{0f, 0.34f, 0.50f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        c1.drawRoundRect(bloom, midHalf, midHalf, p);

        // 3. Sleek crimson-ember blade body
        p.setShader(new LinearGradient(0, -coreHalf, 0, coreHalf,
                new int[]{T.CRIMSON, T.EMBER, T.CRIMSON},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c1.drawRoundRect(new RectF(-coreHalf * 0.2f, -coreHalf, bladeLen, coreHalf), coreHalf, coreHalf, p);

        // 4. Razor hot plasma heart filament
        p.setShader(null);
        p.setColor(T.alpha(mix(T.EMBER, T.INK, 0.78f), 0.94f));
        c1.drawRoundRect(new RectF(0, -hotHalf, bladeLen - coreHalf * 0.5f, hotHalf), hotHalf, hotHalf, p);

        // Emitter ignition flare
        float flareR = Math.max(1f, midHalf * 1.45f);
        p.setShader(new RadialGradient(coreHalf * 0.4f, 0, flareR,
                new int[]{T.alpha(T.INK, 0.78f), T.alpha(T.EMBER, 0.65f), T.alpha(T.CRIMSON, 0.26f), 0},
                new float[]{0f, 0.24f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(coreHalf * 0.4f, 0, flareR, p);

        // Subtle unstable plasma micro-sparks near the emitter
        p.setShader(null);
        for (int i = 0; i < 10; i++) {
            float sx = bladeLen * (0.02f + rng1.next() * 0.32f);
            float sy = (rng1.next() - 0.5f) * midHalf * 2.2f;
            float sr = 0.8f + rng1.next() * 1.5f;
            p.setColor(T.alpha(i % 2 == 0 ? T.EMBER : T.CRIMSON, 0.45f + rng1.next() * 0.45f));
            c1.drawCircle(sx, sy, sr, p);
        }

        // 5. Detailed 3D Sith Hilt extending along -X
        float hiltLen = vis1 * 0.28f;
        float hiltR = Math.max(4f, vis1 * 0.028f);

        // Main cylindrical barrel (3D metallic obsidian shading)
        p.setShader(new LinearGradient(0, -hiltR, 0, hiltR,
                new int[]{T.VOID, T.CARD, T.RAISED, T.LINE, T.CARD, T.VOID},
                new float[]{0f, 0.18f, 0.38f, 0.52f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        c1.drawRoundRect(new RectF(-hiltLen, -hiltR, hiltR * 0.25f, hiltR), hiltR * 0.35f, hiltR * 0.35f, p);

        // Angled Sith emitter shroud flanking the blade base
        Path shroud = new Path();
        shroud.moveTo(-hiltLen * 0.22f, -hiltR * 1.24f);
        shroud.lineTo(hiltR * 0.72f, -hiltR * 1.02f);
        shroud.lineTo(hiltR * 0.12f, -hiltR * 0.58f);
        shroud.lineTo(-hiltLen * 0.22f, -hiltR * 0.58f);
        shroud.close();
        p.setShader(new LinearGradient(-hiltLen * 0.22f, -hiltR * 1.24f, hiltR * 0.72f, -hiltR * 0.58f,
                T.CARD, T.BLOOD, Shader.TileMode.CLAMP));
        c1.drawPath(shroud, p);

        shroud.reset();
        shroud.moveTo(-hiltLen * 0.22f, hiltR * 1.24f);
        shroud.lineTo(hiltR * 0.58f, hiltR * 0.96f);
        shroud.lineTo(hiltR * 0.08f, hiltR * 0.58f);
        shroud.lineTo(-hiltLen * 0.22f, hiltR * 0.58f);
        shroud.close();
        p.setShader(new LinearGradient(-hiltLen * 0.22f, hiltR * 1.24f, hiltR * 0.58f, hiltR * 0.58f,
                T.VOID, T.LINE, Shader.TileMode.CLAMP));
        c1.drawPath(shroud, p);

        // Emitter lip specular red catch-light
        p.setShader(null);
        p.setColor(T.alpha(T.CRIMSON, 0.85f));
        c1.drawRect(-hiltR * 0.08f, -hiltR * 0.95f, hiltR * 0.14f, hiltR * 0.95f, p);

        // Carved grip ribs along lower hilt
        for (int g = 0; g < 6; g++) {
            float gx = -hiltLen * (0.34f + g * 0.095f);
            p.setColor(T.alpha(T.VOID, 0.85f));
            c1.drawRect(gx - hiltR * 0.14f, -hiltR * 1.04f, gx + hiltR * 0.14f, hiltR * 1.04f, p);
            p.setColor(T.alpha(T.DIM, 0.22f));
            c1.drawRect(gx + hiltR * 0.14f, -hiltR * 0.88f, gx + hiltR * 0.22f, hiltR * 0.40f, p);
        }

        // Small glowing activation stud
        float studX = -hiltLen * 0.26f, studY = -hiltR * 0.22f;
        float studGlow = Math.max(1f, hiltR * 0.65f);
        p.setShader(new RadialGradient(studX, studY, studGlow,
                new int[]{T.EMBER, T.alpha(T.CRIMSON, 0.45f), 0},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c1.drawCircle(studX, studY, studGlow, p);

        // Pommel cap
        p.setShader(null);
        p.setColor(T.CARD);
        c1.drawRoundRect(new RectF(-hiltLen - hiltR * 0.35f, -hiltR * 1.12f, -hiltLen + hiltR * 0.15f, hiltR * 1.12f),
                hiltR * 0.3f, hiltR * 0.3f, p);
        p.setColor(T.alpha(T.LINE, 0.65f));
        c1.drawRect(-hiltLen + hiltR * 0.12f, -hiltR * 1.05f, -hiltLen + hiltR * 0.22f, hiltR * 1.05f, p);

        c1.restore();

        // Layer 2: Foreground dark fog curtains drifting across the blade + subtle near embers
        Rng rng2 = new Rng(0xF06102L);
        for (int i = 0; i < 12; i++) {
            float fx = (0.06f + rng2.next() * 0.88f) * w2;
            // Cluster thicker fog along the lower third, upper corners, and gently across the mid-blade
            float fy = (i < 5) ? (0.64f + rng2.next() * 0.34f) * h2
                    : (i < 9) ? (0.28f + rng2.next() * 0.38f) * h2
                    : (0.04f + rng2.next() * 0.22f) * h2;
            float rx = vis2 * (0.34f + rng2.next() * 0.34f);
            float ry = rx * (0.26f + rng2.next() * 0.18f);
            boolean redTint = (i == 4 || i == 7 || i == 10);
            int baseColor = redTint ? T.BLOOD : (i % 2 == 0 ? T.VOID : T.CARD);
            float puffAlpha = redTint ? 0.16f : (i % 2 == 0 ? 0.56f : 0.42f);

            c2.save();
            c2.translate(fx, fy);
            c2.rotate((rng2.next() - 0.5f) * 18f);
            c2.scale(1f, ry / Math.max(1f, rx));
            p.setShader(new RadialGradient(0, 0, Math.max(1f, rx),
                    new int[]{T.alpha(baseColor, puffAlpha), T.alpha(baseColor, puffAlpha * 0.35f), 0},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c2.drawCircle(0, 0, rx, p);
            c2.restore();
        }

        // Drifting foreground heat embers (mostly top & bottom, keeping middle calm)
        for (int i = 0; i < 20; i++) {
            float ex = (0.08f + rng2.next() * 0.84f) * w2;
            float ey = (i < 10) ? (0.06f + rng2.next() * 0.28f) * h2 : (0.68f + rng2.next() * 0.28f) * h2;
            float er = Math.max(1.2f, vis2 * (0.0045f + rng2.next() * 0.0065f));
            drawEmber(c2, p, ex, ey, er, 0.55f + rng2.next() * 0.40f, 0f);
        }
    }

    // -------------------------------------------------------------------------
    // Style 4: VOID — Embers and 3D faceted diamonds
    // -------------------------------------------------------------------------

    private static void drawVoid(
            Canvas c0, float w0, float h0, float vis0,
            Canvas c1, float w1, float h1, float vis1,
            Canvas c2, float w2, float h2, float vis2) {

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        Path path = new Path();

        // Layer 0: Abyssal void, two subtle off-center crimson nebulae, faint corner diamond lattice, distant embers
        float cx0 = w0 * 0.5f;
        c0.drawColor(T.VOID);

        float neb1R = Math.max(1f, vis0 * 0.78f);
        p.setShader(new RadialGradient(cx0 + vis0 * 0.28f, h0 * 0.17f, neb1R,
                new int[]{T.alpha(T.LINE, 0.36f), T.alpha(T.CARD, 0.24f), 0},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c0.drawCircle(cx0 + vis0 * 0.28f, h0 * 0.17f, neb1R, p);

        float neb2R = Math.max(1f, vis0 * 0.82f);
        p.setShader(new RadialGradient(cx0 - vis0 * 0.28f, h0 * 0.84f, neb2R,
                new int[]{T.alpha(T.BLOOD, 0.28f), T.alpha(T.LINE, 0.16f), 0},
                new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
        c0.drawCircle(cx0 - vis0 * 0.28f, h0 * 0.84f, neb2R, p);

        // Subtle etched diagonal diamond lines only near top & bottom edges
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f, vis0 * 0.0022f));
        float step0 = vis0 * 0.22f;
        for (float x = -h0 * 0.3f; x < w0 + h0 * 0.3f; x += step0) {
            p.setShader(new LinearGradient(0, 0, 0, h0 * 0.28f,
                    T.alpha(T.LINE, 0.16f), 0, Shader.TileMode.CLAMP));
            c0.drawLine(x, 0, x + h0 * 0.28f, h0 * 0.28f, p);
            c0.drawLine(x, 0, x - h0 * 0.28f, h0 * 0.28f, p);

            p.setShader(new LinearGradient(0, h0 * 0.72f, 0, h0,
                    0, T.alpha(T.LINE, 0.18f), Shader.TileMode.CLAMP));
            c0.drawLine(x, h0, x + h0 * 0.28f, h0 * 0.72f, p);
            c0.drawLine(x, h0, x - h0 * 0.28f, h0 * 0.72f, p);
        }
        p.setStyle(Paint.Style.FILL);

        // Deep distant embers
        Rng rng0 = new Rng(0x701D00L);
        for (int i = 0; i < 56; i++) {
            float ex = rng0.next() * w0;
            float ey = rng0.next() * h0;
            boolean inMid = ey > h0 * 0.28f && ey < h0 * 0.72f && Math.abs(ex - cx0) < vis0 * 0.34f;
            if (inMid && i % 3 != 0) continue;
            float er = Math.max(0.9f, vis0 * (0.003f + rng0.next() * 0.0045f));
            float ea = inMid ? 0.18f : (0.24f + rng0.next() * 0.34f);
            drawEmber(c0, p, ex, ey, er, ea, 0f);
        }

        // Layer 1: Midground 3D faceted diamonds + glowing rising embers
        float cx1 = w1 * 0.5f;
        // Curated deterministic diamond coordinates: {xOffVis, yFrac, rxVis, aspect, tiltDeg, prominence}
        float[][] midDiamonds = {
                {-0.34f, 0.12f, 0.056f, 1.72f, -8f, 0.72f},
                { 0.28f, 0.14f, 0.068f, 1.68f,  6f, 0.85f},
                {-0.06f, 0.19f, 0.040f, 1.75f, -4f, 0.55f},
                { 0.44f, 0.27f, 0.048f, 1.65f, 10f, 0.62f},
                {-0.43f, 0.31f, 0.044f, 1.78f, -11f, 0.52f},
                // Two very quiet, low-prominence distant diamonds in the calm middle
                {-0.22f, 0.46f, 0.026f, 1.70f, -5f, 0.16f},
                { 0.24f, 0.57f, 0.028f, 1.66f,  7f, 0.18f},
                // Lower frame diamonds
                {-0.42f, 0.68f, 0.052f, 1.72f, -7f, 0.60f},
                { 0.39f, 0.71f, 0.054f, 1.68f,  9f, 0.66f},
                {-0.18f, 0.79f, 0.062f, 1.74f, -6f, 0.78f},
                { 0.16f, 0.82f, 0.046f, 1.66f,  5f, 0.68f},
                {-0.36f, 0.90f, 0.050f, 1.62f, -9f, 0.58f},
                { 0.34f, 0.91f, 0.058f, 1.70f,  6f, 0.70f},
                { 0.02f, 0.93f, 0.036f, 1.72f,  2f, 0.48f}
        };
        for (float[] d : midDiamonds) {
            float rx = vis1 * d[2];
            drawDiamond3D(c1, p, path, cx1 + vis1 * d[0], h1 * d[1], rx, rx * d[3], d[4], d[5]);
        }

        Rng rng1 = new Rng(0x701D01L);
        for (int i = 0; i < 40; i++) {
            float ex = (0.04f + rng1.next() * 0.92f) * w1;
            float ey = rng1.next() * h1;
            boolean inMid = ey > h1 * 0.28f && ey < h1 * 0.72f && Math.abs(ex - cx1) < vis1 * 0.32f;
            if (inMid && i % 4 != 0) continue;
            float er = Math.max(1.2f, vis1 * (0.0042f + rng1.next() * 0.0065f));
            float ea = inMid ? 0.24f : (0.45f + rng1.next() * 0.45f);
            drawEmber(c1, p, ex, ey, er, ea, 0f);
        }

        // Layer 2: Foreground hero 3D obsidian-crimson diamonds framing edges + near rising embers
        float cx2 = w2 * 0.5f;
        float[][] nearDiamonds = {
                {-0.42f, 0.08f, 0.088f, 1.70f, -10f, 0.82f},
                { 0.41f, 0.11f, 0.096f, 1.74f,   8f, 0.92f},
                {-0.48f, 0.44f, 0.078f, 1.76f,  -6f, 0.56f},
                { 0.49f, 0.53f, 0.082f, 1.70f,   9f, 0.60f},
                {-0.39f, 0.82f, 0.092f, 1.72f,  -8f, 0.88f},
                { 0.42f, 0.86f, 0.086f, 1.68f,   7f, 0.84f},
                { 0.05f, 0.89f, 0.052f, 1.74f,  -3f, 0.64f}
        };
        for (float[] d : nearDiamonds) {
            float rx = vis2 * d[2];
            drawDiamond3D(c2, p, path, cx2 + vis2 * d[0], h2 * d[1], rx, rx * d[3], d[4], d[5]);
        }

        Rng rng2 = new Rng(0x701D02L);
        for (int i = 0; i < 24; i++) {
            float ex = (0.04f + rng2.next() * 0.92f) * w2;
            float ey = (i < 11) ? (0.04f + rng2.next() * 0.26f) * h2
                    : (i < 20) ? (0.72f + rng2.next() * 0.25f) * h2
                    : (0.30f + rng2.next() * 0.40f) * h2;
            if (i >= 20 && Math.abs(ex - cx2) < vis2 * 0.34f) {
                ex = cx2 + (ex < cx2 ? -vis2 * 0.40f : vis2 * 0.40f);
            }
            float er = Math.max(1.5f, vis2 * (0.0055f + rng2.next() * 0.0075f));
            float tail = vis2 * (0.014f + rng2.next() * 0.018f);
            drawEmber(c2, p, ex, ey, er, 0.62f + rng2.next() * 0.36f, tail);
        }
    }

    private static void drawDiamond3D(
            Canvas c, Paint p, Path path, float x, float y, float rx, float ry, float tiltDeg, float prominence) {
        c.save();
        c.translate(x, y);
        c.rotate(tiltDeg);

        // Subtle crimson aura behind prominent diamonds
        if (prominence > 0.35f) {
            float glowR = Math.max(1f, ry * 1.45f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(0, -ry * 0.15f, glowR,
                    new int[]{T.alpha(T.BLOOD, 0.30f * prominence), T.alpha(T.LINE, 0.12f * prominence), 0},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(0, -ry * 0.15f, glowR, p);
        }

        // Off-center 3D apex lit from above-left
        float ax = -rx * 0.12f, ay = -ry * 0.14f;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);

        // Upper-left facet (brightest top-lit plane)
        drawTri(c, p, path, 0, -ry, -rx, 0, ax, ay, mix(T.RAISED, T.LINE, 0.45f + 0.45f * prominence));
        // Upper-right facet (mid-lit plane)
        drawTri(c, p, path, 0, -ry, rx, 0, ax, ay, mix(T.CARD, T.LINE, 0.28f + 0.32f * prominence));
        // Lower-left facet (shaded plane)
        drawTri(c, p, path, -rx, 0, 0, ry, ax, ay, mix(T.VOID, T.CARD, 0.72f));
        // Lower-right facet (deep shadow plane)
        drawTri(c, p, path, rx, 0, 0, ry, ax, ay, T.VOID);

        // Inner crystalline ridge highlights
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(0.8f, rx * 0.045f));
        p.setColor(T.alpha(mix(T.LINE, T.CRIMSON, prominence), 0.35f + 0.42f * prominence));
        c.drawLine(0, -ry, ax, ay, p);
        c.drawLine(-rx, 0, ax, ay, p);

        // Outer beveled edges: top edges catch crimson light, bottom edges stay subtle
        p.setStrokeWidth(Math.max(0.9f, rx * 0.055f));
        p.setColor(T.alpha(mix(T.LINE, T.CRIMSON, prominence * 0.85f), 0.48f + 0.44f * prominence));
        c.drawLine(-rx, 0, 0, -ry, p);
        c.drawLine(0, -ry, rx, 0, p);

        p.setColor(T.alpha(T.LINE, 0.24f + 0.22f * prominence));
        c.drawLine(-rx, 0, 0, ry, p);
        c.drawLine(0, ry, rx, 0, p);

        // Crisp top-vertex glint on hero diamonds
        p.setStyle(Paint.Style.FILL);
        if (prominence > 0.65f) {
            float gr = Math.max(1.2f, rx * 0.24f);
            p.setShader(new RadialGradient(0, -ry, gr,
                    new int[]{T.alpha(T.EMBER, 0.82f * prominence), T.alpha(T.CRIMSON, 0.28f * prominence), 0},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(0, -ry, gr, p);
        }

        c.restore();
    }

    private static void drawTri(Canvas c, Paint p, Path path, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        path.reset();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        p.setColor(color);
        c.drawPath(path, p);
    }

    private static void drawEmber(Canvas c, Paint p, float x, float y, float r, float intensity, float tailLen) {
        if (tailLen > 1f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(0.9f, r * 0.65f));
            p.setShader(new LinearGradient(x, y, x - tailLen * 0.28f, y + tailLen,
                    T.alpha(T.CRIMSON, 0.48f * intensity), 0, Shader.TileMode.CLAMP));
            c.drawLine(x, y, x - tailLen * 0.28f, y + tailLen, p);
            p.setStyle(Paint.Style.FILL);
        }
        float halo = Math.max(1f, r * 3.4f);
        p.setShader(new RadialGradient(x, y, halo,
                new int[]{T.alpha(T.EMBER, 0.92f * intensity), T.alpha(T.CRIMSON, 0.52f * intensity),
                        T.alpha(T.BLOOD, 0.18f * intensity), 0},
                new float[]{0f, 0.26f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, halo, p);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static int mix(int c1, int c2, float t) {
        if (t <= 0f) return c1;
        if (t >= 1f) return c2;
        int a = Math.round(Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * t);
        int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
        int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
        int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
        return Color.argb(a, r, g, b);
    }

    private static final class Rng {
        private long state;
        Rng(long seed) { this.state = seed; }
        float next() {
            state = state * 6364136223846793005L + 1442695040888963407L;
            return ((int) (state >>> 40) & 0xFFFFFF) / (float) 0x1000000;
        }
    }
}
