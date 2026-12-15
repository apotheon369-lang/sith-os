package com.sith.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;

/** A real 4D hypercube whose 16 corners are apps. One finger spins in 3D; two fingers or the outer rim turn through W. */
final class Tesseract extends FrameLayout implements Live {
    private static final int VERTS = 16, EDGES = 32, ITEMS = VERTS + EDGES;
    private static final int PLANE_XZ = 0, PLANE_YZ = 1, PLANE_XY = 2, PLANE_XW = 3, PLANE_YW = 4, PLANE_ZW = 5;
    private static final float D4 = 3.4f, K4_NUM = 2.2f, D3 = 4.2f;
    private static final float STOP_VEL = 0.008f, MAX_VEL = 8.5f, FRICTION = 3.3f;
    private static final float SPRING_K = 190f, SPRING_D = 20f;
    private static final int RIM_TICKS = 36;

    private final Host host;
    private final CubeCanvas canvasView;
    private final View anchor;
    private final LinearLayout header, bottomBar;
    private int lastInsetTop = -1, lastInsetBottom = -1;

    Tesseract(Context c, Host h) {
        super(c);
        this.host = h;
        setBackgroundColor(T.VOID);
        setClickable(true);

        canvasView = new CubeCanvas(c);
        canvasView.setContentDescription("4D hypercube app launcher. Drag inside to spin in 3D, drag the outer rim or use two fingers to rotate through the fourth dimension, double tap to reset.");
        addView(canvasView, new LayoutParams(-1, -1));

        anchor = new View(c);
        anchor.setVisibility(INVISIBLE);
        anchor.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(anchor, new LayoutParams(1, 1));

        header = new LinearLayout(c);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setClickable(false);
        header.setFocusable(false);

        LinearLayout titleRow = new LinearLayout(c);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = T.heading(c, "Tesseract", 22);
        titleRow.addView(title);
        TextView rune = T.text(c, "Tesseract", 13, T.alpha(T.CRIMSON, 0.72f));
        rune.setTypeface(T.rune());
        rune.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(-2, -2);
        runeLp.leftMargin = T.dp(10);
        titleRow.addView(rune, runeLp);
        header.addView(titleRow);

        TextView hint = T.text(c, "Drag to spin 3D · Rim or two fingers for 4D", 12, T.DIM);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-2, -2);
        hintLp.topMargin = T.dp(4);
        header.addView(hint, hintLp);

        addView(header, new LayoutParams(-1, -2, Gravity.TOP));

        bottomBar = new LinearLayout(c);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView resetBtn = T.text(c, "Reset view", 14, T.INK);
        resetBtn.setGravity(Gravity.CENTER);
        resetBtn.setBackground(T.plate(24));
        resetBtn.setPadding(T.dp(22), 0, T.dp(22), 0);
        resetBtn.setMinHeight(T.dp(48));
        T.tap(resetBtn, () -> canvasView.resetWithSpring());
        bottomBar.addView(resetBtn, new LinearLayout.LayoutParams(-2, T.dp(48)));

        ImageView closeBtn = new ImageView(c);
        closeBtn.setImageDrawable(new Glyph("close", T.INK));
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int cp = T.dp(13);
        closeBtn.setPadding(cp, cp, cp, cp);
        closeBtn.setBackground(T.plate(24));
        closeBtn.setContentDescription("Close Tesseract");
        T.tap(closeBtn, () -> host.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
        closeLp.leftMargin = T.dp(12);
        bottomBar.addView(closeBtn, closeLp);

        addView(bottomBar, new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        applyInsets();
        canvasView.loadApps();
    }

    private void applyInsets() {
        int top = host.insetTop();
        int bot = host.insetBottom();
        if (top == lastInsetTop && bot == lastInsetBottom) return;
        lastInsetTop = top;
        lastInsetBottom = bot;
        int side = T.dp(16);
        header.setPadding(side, top + T.dp(14), side, 0);
        LayoutParams blp = (LayoutParams) bottomBar.getLayoutParams();
        blp.bottomMargin = bot + T.dp(16);
        bottomBar.setLayoutParams(blp);
        canvasView.setSafeBounds(top + T.dp(74), bot + T.dp(82));
    }

    private void positionAnchor(float cx, float cy, float half) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int l = Math.max(0, Math.min(w - 2, Math.round(cx - half)));
        int t = Math.max(0, Math.min(h - 2, Math.round(cy - half)));
        int r = Math.max(l + 1, Math.min(w, Math.round(cx + half)));
        int b = Math.max(t + 1, Math.min(h, Math.round(cy + half)));
        anchor.layout(l, t, r, b);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyInsets();
    }

    @Override protected void onDetachedFromWindow() {
        canvasView.stopAll();
        super.onDetachedFromWindow();
    }

    @Override public void onShow() {
        applyInsets();
        canvasView.loadApps();
    }

    @Override public void onHide() {
        canvasView.stopAll();
    }

    @Override public void onApps() {
        canvasView.loadApps();
    }

    /** Custom zero-allocation 4D Canvas renderer and multi-touch controller. */
    private final class CubeCanvas extends View {
        // Canonical hypercube topology (allocated once)
        private final float[] baseX = new float[VERTS];
        private final float[] baseY = new float[VERTS];
        private final float[] baseZ = new float[VERTS];
        private final float[] baseW = new float[VERTS];
        private final int[] edgeU = new int[EDGES];
        private final int[] edgeV = new int[EDGES];
        private final boolean[] edgeIsW = new boolean[EDGES];
        private final int[] slotToVertex = new int[VERTS];

        // SO(4) orientation via double-cover unit quaternions (qL, qR): v' = qL * v * conj(qR)
        private final float[] qL = {1, 0, 0, 0};
        private final float[] qR = {1, 0, 0, 0};
        private final float[] restL = {1, 0, 0, 0};
        private final float[] restR = {1, 0, 0, 0};
        private final float[] springStartL = new float[4];
        private final float[] springStartR = new float[4];
        private final float[] springTargetL = new float[4];
        private final float[] springTargetR = new float[4];
        private final float[] tmpA = new float[4];
        private final float[] tmpB = new float[4];
        private final float[] tmpC = new float[4];
        private final float[] rotMat = new float[16];

        // Projected per-vertex state (reused every frame)
        private final float[] sx = new float[VERTS];
        private final float[] sy = new float[VERTS];
        private final float[] sortZ = new float[VERTS];
        private final float[] depthNorm = new float[VERTS];
        private final float[] halfSz = new float[VERTS];

        // Back-to-front draw list (32 edges + 16 vertices)
        private final int[] drawOrder = new int[ITEMS];
        private final float[] drawDepth = new float[ITEMS];

        // Apps bound to the 16 vertices
        private final App[] vertexApps = new App[VERTS];
        private final Bitmap[] vertexBitmaps = new Bitmap[VERTS];
        private final Drawable[] vertexDrawables = new Drawable[VERTS];
        private final String[] shortLabels = new String[VERTS];
        private final float[] labelWidths = new float[VERTS];

        // Layout geometry (updated in onSizeChanged / setSafeBounds)
        private final float density, spScale;
        private int safeTop, safeBottom;
        private float cx, cy, rimR, projScale, baseIconHalf;
        private final float[] tickLines = new float[RIM_TICKS * 4];
        private final float[] cardinalLines = new float[4 * 4];
        private RadialGradient bgGrad;

        // Preallocated paints and geometry helpers (ZERO allocations in onDraw)
        private final Paint bgPaint = new Paint();
        private final Paint rimTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimInnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimCardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimTagPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgeGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgeBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgeCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint fallbackFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint nodePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint.FontMetrics labelFm = new Paint.FontMetrics();
        private final Paint.FontMetrics rimTagFm = new Paint.FontMetrics();
        private final RectF workRect = new RectF();
        private final RectF arcRect = new RectF();

        // Motion state: 6-plane velocities (rad/s), spring reset, rim/4D glow
        private float vXZ, vYZ, vXY, vXW, vYW, vZW;
        private boolean springing;
        private float springPos, springVel, springStartRim, springTargetRim;
        private float rimPhase, rimTouchAngle, rimGlow, glow4D;
        private boolean rimActive, twoActive;
        private boolean framePosted;
        private long lastFrameNs;

        // Touch & gesture state
        private static final int MODE_NONE = 0, MODE_3D = 1, MODE_RIM = 2, MODE_TWO = 3, MODE_TWO_DONE = 4;
        private final float touchSlop, doubleTapSlop, minHitHalf, maxLabelW;
        private final int longPressMs, doubleTapMs;
        private int mode = MODE_NONE;
        private int pid0 = -1, pid1 = -1;
        private float downX, downY, lastX, lastY;
        private float lastMidX, lastMidY, lastAngle, lastSpan, lastRimAngle;
        private long downMs, lastMoveNs;
        private boolean moved, longPressed, secondTapDown;
        private int downHit = -1, pressedIdx = -1, nearestIdx = -1;
        private long lastTapUpMs;
        private float lastTapX, lastTapY;
        private App pendingLaunchApp;
        private int pendingLaunchIdx = -1;

        private final Choreographer choreographer = Choreographer.getInstance();
        private final Choreographer.FrameCallback frameCb = new Choreographer.FrameCallback() {
            @Override public void doFrame(long frameTimeNanos) {
                framePosted = false;
                stepFrame(frameTimeNanos);
            }
        };

        private final Runnable longPressRun = new Runnable() {
            @Override public void run() {
                if (mode != MODE_3D && mode != MODE_RIM) return;
                if (moved || downHit < 0) return;
                App app = vertexApps[downHit];
                if (app == null) return;
                longPressed = true;
                secondTapDown = false;
                int hit = downHit;
                pressedIdx = -1;
                cancelPendingTap();
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                positionAnchor(sx[hit], sy[hit], halfSz[hit]);
                invalidate();
                host.menu(app, anchor);
            }
        };

        private final Runnable singleTapRun = new Runnable() {
            @Override public void run() {
                App app = pendingLaunchApp;
                int idx = pendingLaunchIdx;
                pendingLaunchApp = null;
                pendingLaunchIdx = -1;
                if (app == null || idx < 0) return;
                T.tick(CubeCanvas.this);
                positionAnchor(sx[idx], sy[idx], halfSz[idx]);
                host.launch(app, anchor);
            }
        };

        CubeCanvas(Context c) {
            super(c);
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            density = dm.density > 0f ? dm.density : 1f;
            spScale = clamp(dm.scaledDensity > 0f ? dm.scaledDensity : density, density * 0.85f, density * 1.35f);

            ViewConfiguration vc = ViewConfiguration.get(c);
            touchSlop = vc.getScaledTouchSlop();
            doubleTapSlop = vc.getScaledDoubleTapSlop();
            longPressMs = ViewConfiguration.getLongPressTimeout();
            doubleTapMs = Math.min(220, ViewConfiguration.getDoubleTapTimeout());
            minHitHalf = dp(24f);
            maxLabelW = dp(190f);

            initTopology();
            initRestOrientation();
            initPaints();
            project();
        }

        private float dp(float v) { return v * density; }
        private float sp(float v) { return v * spScale; }

        private void initTopology() {
            for (int i = 0; i < VERTS; i++) {
                baseX[i] = ((i & 1) == 0) ? -1f : 1f;
                baseY[i] = ((i & 2) == 0) ? -1f : 1f;
                baseZ[i] = ((i & 4) == 0) ? -1f : 1f;
                baseW[i] = ((i & 8) == 0) ? -1f : 1f;
            }
            int e = 0;
            for (int i = 0; i < VERTS; i++) {
                for (int bit = 0; bit < 4; bit++) {
                    int j = i | (1 << bit);
                    if (j > i) {
                        edgeU[e] = i;
                        edgeV[e] = j;
                        edgeIsW[e] = (bit == 3);
                        e++;
                    }
                }
            }
            for (int i = 0; i < ITEMS; i++) drawOrder[i] = i;
        }

        private void initRestOrientation() {
            // Iconic asymmetric 4D pose: all 16 vertices well-separated, inner & outer cubes clear
            rotatePlane(PLANE_XW, 0.38f);
            rotatePlane(PLANE_YW, -0.26f);
            rotatePlane(PLANE_ZW, 0.22f);
            rotatePlane(PLANE_XZ, -0.44f);
            rotatePlane(PLANE_YZ, 0.32f);
            rotatePlane(PLANE_XY, 0.10f);
            System.arraycopy(qL, 0, restL, 0, 4);
            System.arraycopy(qR, 0, restR, 0, 4);

            // Rank vertices by resting front-ness so Sith & recent apps take the front corners
            buildMatrix();
            float[] restDepth = new float[VERTS];
            for (int i = 0; i < VERTS; i++) {
                float rz = rotMat[8] * baseX[i] + rotMat[9] * baseY[i] + rotMat[10] * baseZ[i] + rotMat[11] * baseW[i];
                float rw = rotMat[12] * baseX[i] + rotMat[13] * baseY[i] + rotMat[14] * baseZ[i] + rotMat[15] * baseW[i];
                float z3 = rz * (K4_NUM / (D4 - rw));
                restDepth[i] = z3 + 0.08f * rw;
                slotToVertex[i] = i;
            }
            for (int i = 1; i < VERTS; i++) {
                int key = slotToVertex[i];
                float kd = restDepth[key];
                int j = i - 1;
                while (j >= 0 && restDepth[slotToVertex[j]] < kd) {
                    slotToVertex[j + 1] = slotToVertex[j];
                    j--;
                }
                slotToVertex[j + 1] = key;
            }
        }

        private void initPaints() {
            rimTrackPaint.setStyle(Paint.Style.STROKE);
            rimTrackPaint.setStrokeWidth(dp(1.5f));
            rimTrackPaint.setColor(T.LINE);

            rimInnerPaint.setStyle(Paint.Style.STROKE);
            rimInnerPaint.setStrokeWidth(Math.max(1f, dp(1f)));
            rimInnerPaint.setColor(T.alpha(T.LINE, 0.45f));

            rimGlowPaint.setStyle(Paint.Style.STROKE);
            rimGlowPaint.setStrokeCap(Paint.Cap.ROUND);

            rimTickPaint.setStyle(Paint.Style.STROKE);
            rimTickPaint.setStrokeWidth(Math.max(1f, dp(1f)));
            rimTickPaint.setColor(T.alpha(T.DIM, 0.32f));

            rimCardPaint.setStyle(Paint.Style.STROKE);
            rimCardPaint.setStrokeWidth(dp(1.5f));
            rimCardPaint.setColor(T.alpha(T.CRIMSON, 0.72f));

            rimPipPaint.setStyle(Paint.Style.FILL);

            rimTagPaint.setTypeface(T.body());
            rimTagPaint.setTextSize(sp(12f));
            rimTagPaint.setTextAlign(Paint.Align.CENTER);
            rimTagPaint.getFontMetrics(rimTagFm);

            edgeGlowPaint.setStyle(Paint.Style.STROKE);
            edgeGlowPaint.setStrokeCap(Paint.Cap.ROUND);

            edgeBodyPaint.setStyle(Paint.Style.STROKE);
            edgeBodyPaint.setStrokeCap(Paint.Cap.ROUND);

            edgeCorePaint.setStyle(Paint.Style.STROKE);
            edgeCorePaint.setStrokeCap(Paint.Cap.ROUND);

            fallbackFillPaint.setStyle(Paint.Style.FILL);
            fallbackFillPaint.setColor(T.CARD);

            focusHaloPaint.setStyle(Paint.Style.STROKE);
            focusHaloPaint.setStrokeWidth(dp(4f));

            focusBorderPaint.setStyle(Paint.Style.STROKE);
            focusBorderPaint.setStrokeWidth(dp(1.5f));

            nodePaint.setStyle(Paint.Style.FILL);

            labelBgPaint.setStyle(Paint.Style.FILL);
            labelBgPaint.setColor(T.alpha(T.CARD, 0.92f));

            labelBorderPaint.setStyle(Paint.Style.STROKE);
            labelBorderPaint.setStrokeWidth(Math.max(1f, dp(1f)));
            labelBorderPaint.setColor(T.alpha(T.CRIMSON, 0.68f));

            labelTextPaint.setTypeface(T.body());
            labelTextPaint.setTextSize(sp(13f));
            labelTextPaint.setColor(T.INK);
            labelTextPaint.setTextAlign(Paint.Align.LEFT);
            labelTextPaint.getFontMetrics(labelFm);
        }

        void setSafeBounds(int top, int bottom) {
            if (safeTop == top && safeBottom == bottom) return;
            safeTop = top;
            safeBottom = bottom;
            updateGeometry(getWidth(), getHeight());
            project();
            invalidate();
        }

        void loadApps() {
            List<App> all = host.apps();
            Store st = host.store();
            Set<String> hidden = new HashSet<>();
            if (st != null) {
                JSONArray hidArr = st.array(Store.HIDDEN);
                for (int i = 0; i < hidArr.length(); i++) {
                    String k = hidArr.optString(i);
                    if (!k.isEmpty()) hidden.add(k);
                }
            }

            List<App> picked = new ArrayList<>(VERTS);
            Set<String> seen = new HashSet<>();

            // 1. Sith apps first
            if (all != null) {
                for (int i = 0; i < all.size() && picked.size() < VERTS; i++) {
                    App a = all.get(i);
                    if (a != null && a.sith && !hidden.contains(a.key()) && seen.add(a.key())) {
                        picked.add(a);
                    }
                }
            }
            // 2. Recent apps from Store.RECENT
            if (st != null) {
                JSONArray rec = st.array(Store.RECENT);
                for (int i = 0; i < rec.length() && picked.size() < VERTS; i++) {
                    String k = rec.optString(i);
                    if (k.isEmpty()) continue;
                    App a = host.app(k);
                    if (a != null && !hidden.contains(a.key()) && seen.add(a.key())) {
                        picked.add(a);
                    }
                }
            }
            // 3. Other visible apps
            if (all != null) {
                for (int i = 0; i < all.size() && picked.size() < VERTS; i++) {
                    App a = all.get(i);
                    if (a != null && !hidden.contains(a.key()) && seen.add(a.key())) {
                        picked.add(a);
                    }
                }
                // 4. Fallback to hidden apps only if fewer than 16 visible apps exist
                if (picked.size() < VERTS && !hidden.isEmpty()) {
                    for (int i = 0; i < all.size() && picked.size() < VERTS; i++) {
                        App a = all.get(i);
                        if (a != null && seen.add(a.key())) {
                            picked.add(a);
                        }
                    }
                }
            }

            float ellipsisW = labelTextPaint.measureText("…");
            for (int slot = 0; slot < VERTS; slot++) {
                int vi = slotToVertex[slot];
                App a = slot < picked.size() ? picked.get(slot) : null;
                vertexApps[vi] = a;
                vertexBitmaps[vi] = null;
                vertexDrawables[vi] = null;
                shortLabels[vi] = null;
                labelWidths[vi] = 0f;
                if (a != null) {
                    if (a.icon instanceof BitmapDrawable) {
                        Bitmap bm = ((BitmapDrawable) a.icon).getBitmap();
                        if (bm != null && !bm.isRecycled()) vertexBitmaps[vi] = bm;
                    } else if (a.icon != null) {
                        Drawable.ConstantState cs = a.icon.getConstantState();
                        vertexDrawables[vi] = cs != null ? cs.newDrawable(getResources()).mutate() : a.icon;
                    }
                    String lbl = a.label != null ? a.label : "";
                    if (labelTextPaint.measureText(lbl) > maxLabelW) {
                        int n = labelTextPaint.breakText(lbl, true, Math.max(density, maxLabelW - ellipsisW), null);
                        lbl = lbl.substring(0, Math.max(1, n)).trim() + "…";
                    }
                    shortLabels[vi] = lbl;
                    labelWidths[vi] = labelTextPaint.measureText(lbl);
                }
            }
            updateNearest();
            invalidate();
        }

        void resetWithSpring() {
            T.tick(this);
            cancelPendingTap();
            removeCallbacks(longPressRun);
            vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;
            rimActive = false;
            twoActive = false;

            float twoPi = (float) (Math.PI * 2.0);
            float targetRim = Math.round(rimPhase / twoPi) * twoPi;
            float dotL = dot4(qL, restL);
            float dotR = dot4(qR, restR);
            boolean atRest = Math.abs(dotL) > 0.9999f && Math.abs(dotR) > 0.9999f
                    && dotL * dotR > 0f && Math.abs(rimPhase - targetRim) < 0.01f;
            if (atRest) {
                System.arraycopy(restL, 0, qL, 0, 4);
                System.arraycopy(restR, 0, qR, 0, 4);
                rimPhase = 0f;
                springing = false;
                project();
                if (rimGlow > 0.004f || glow4D > 0.004f) startAnim();
                invalidate();
                return;
            }

            System.arraycopy(qL, 0, springStartL, 0, 4);
            System.arraycopy(qR, 0, springStartR, 0, 4);
            float sign = (dotL + dotR < 0f) ? -1f : 1f;
            for (int k = 0; k < 4; k++) {
                springTargetL[k] = restL[k] * sign;
                springTargetR[k] = restR[k] * sign;
            }
            springStartRim = rimPhase;
            springTargetRim = targetRim;
            springing = true;
            springPos = 0f;
            springVel = 0f;
            startAnim();
        }

        void stopAll() {
            stopAnim();
            cancelPendingTap();
            removeCallbacks(longPressRun);
            if (springing) {
                System.arraycopy(restL, 0, qL, 0, 4);
                System.arraycopy(restR, 0, qR, 0, 4);
                rimPhase = 0f;
                springing = false;
                project();
            }
            vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;
            rimActive = false;
            twoActive = false;
            rimGlow = 0f;
            glow4D = 0f;
            mode = MODE_NONE;
            pid0 = pid1 = -1;
            downHit = pressedIdx = -1;
            secondTapDown = false;
        }

        private void cancelPendingTap() {
            removeCallbacks(singleTapRun);
            pendingLaunchApp = null;
            pendingLaunchIdx = -1;
        }

        private void startAnim() {
            if (!framePosted) {
                framePosted = true;
                lastFrameNs = System.nanoTime();
                choreographer.postFrameCallback(frameCb);
            }
        }

        private void stopAnim() {
            if (framePosted) {
                choreographer.removeFrameCallback(frameCb);
                framePosted = false;
            }
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updateGeometry(w, h);
            project();
        }

        private void updateGeometry(int w, int h) {
            if (w <= 0 || h <= 0) return;
            float availH = Math.max(dp(180f), h - safeTop - safeBottom);
            cx = w * 0.5f;
            cy = safeTop + availH * 0.5f;
            float maxR = Math.min(w * 0.5f - dp(16f), availH * 0.5f - dp(10f));
            rimR = Math.max(dp(96f), maxR);
            float innerR = Math.max(dp(56f), rimR - dp(44f));
            projScale = innerR / 1.74f;
            baseIconHalf = clamp(rimR * 0.138f, dp(18f), dp(24f));

            arcRect.set(cx - rimR, cy - rimR, cx + rimR, cy + rimR);
            bgGrad = new RadialGradient(cx, cy, rimR * 1.18f,
                    new int[]{T.alpha(T.BLOOD, 0.26f), T.alpha(T.BLOOD, 0.07f), T.VOID},
                    new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP);
            bgPaint.setShader(bgGrad);

            float rOuter = rimR - dp(2f);
            float rTick = rimR - dp(7f);
            float rCard = rimR - dp(11f);
            int ci = 0;
            for (int i = 0; i < RIM_TICKS; i++) {
                double a = (i * Math.PI * 2.0) / RIM_TICKS;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                int idx = i * 4;
                tickLines[idx] = cx + ca * rOuter;
                tickLines[idx + 1] = cy + sa * rOuter;
                tickLines[idx + 2] = cx + ca * rTick;
                tickLines[idx + 3] = cy + sa * rTick;
                if (i % 9 == 0 && ci < 4) {
                    int cIdx = ci * 4;
                    cardinalLines[cIdx] = cx + ca * (rimR + dp(1f));
                    cardinalLines[cIdx + 1] = cy + sa * (rimR + dp(1f));
                    cardinalLines[cIdx + 2] = cx + ca * rCard;
                    cardinalLines[cIdx + 3] = cy + sa * rCard;
                    ci++;
                }
            }
        }

        // ---- 4D SO(4) quaternion math (zero allocations) ----

        private void rotatePlane(int plane, float angle) {
            if (angle == 0f) return;
            float half = angle * 0.5f;
            float c = (float) Math.cos(half);
            float s = (float) Math.sin(half);
            // dL in tmpA, dR in tmpB
            tmpA[0] = c; tmpA[1] = 0f; tmpA[2] = 0f; tmpA[3] = 0f;
            tmpB[0] = c; tmpB[1] = 0f; tmpB[2] = 0f; tmpB[3] = 0f;
            switch (plane) {
                case PLANE_XZ: tmpA[2] = s;  tmpB[2] = s;  break;
                case PLANE_YZ: tmpA[1] = -s; tmpB[1] = -s; break;
                case PLANE_XY: tmpA[3] = s;  tmpB[3] = s;  break;
                case PLANE_XW: tmpA[1] = s;  tmpB[1] = -s; break;
                case PLANE_YW: tmpA[2] = s;  tmpB[2] = -s; break;
                case PLANE_ZW: tmpA[3] = s;  tmpB[3] = -s; break;
                default: return;
            }
            qmul(tmpA, qL, tmpC);
            System.arraycopy(tmpC, 0, qL, 0, 4);
            qmul(tmpB, qR, tmpC);
            System.arraycopy(tmpC, 0, qR, 0, 4);
            normalize4(qL);
            normalize4(qR);
        }

        private void buildMatrix() {
            // conj(qR) in tmpA
            tmpA[0] = qR[0]; tmpA[1] = -qR[1]; tmpA[2] = -qR[2]; tmpA[3] = -qR[3];
            basisImage(0f, 1f, 0f, 0f, 0); // x
            basisImage(0f, 0f, 1f, 0f, 1); // y
            basisImage(0f, 0f, 0f, 1f, 2); // z
            basisImage(1f, 0f, 0f, 0f, 3); // w
        }

        private void basisImage(float bw, float bx, float by, float bz, int col) {
            tmpB[0] = bw; tmpB[1] = bx; tmpB[2] = by; tmpB[3] = bz;
            qmul(qL, tmpB, tmpC);
            qmul(tmpC, tmpA, tmpB);
            rotMat[col] = tmpB[1];
            rotMat[4 + col] = tmpB[2];
            rotMat[8 + col] = tmpB[3];
            rotMat[12 + col] = tmpB[0];
        }

        private void qmul(float[] a, float[] b, float[] out) {
            float a0 = a[0], a1 = a[1], a2 = a[2], a3 = a[3];
            float b0 = b[0], b1 = b[1], b2 = b[2], b3 = b[3];
            out[0] = a0 * b0 - a1 * b1 - a2 * b2 - a3 * b3;
            out[1] = a0 * b1 + a1 * b0 + a2 * b3 - a3 * b2;
            out[2] = a0 * b2 - a1 * b3 + a2 * b0 + a3 * b1;
            out[3] = a0 * b3 + a1 * b2 - a2 * b1 + a3 * b0;
        }

        private float dot4(float[] a, float[] b) {
            return a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
        }

        private void normalize4(float[] q) {
            float len = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
            if (len > 1e-6f) {
                float inv = 1f / len;
                q[0] *= inv; q[1] *= inv; q[2] *= inv; q[3] *= inv;
            }
        }

        private void slerp4(float[] a, float[] b, float t, float[] out) {
            float d = clamp(dot4(a, b), -1f, 1f);
            if (d > 0.9995f) {
                for (int k = 0; k < 4; k++) out[k] = a[k] + t * (b[k] - a[k]);
                normalize4(out);
            } else if (d < -0.9995f) {
                float ang = t * (float) Math.PI;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                out[0] = ca * a[0] - sa * a[1];
                out[1] = ca * a[1] + sa * a[0];
                out[2] = ca * a[2] - sa * a[3];
                out[3] = ca * a[3] + sa * a[2];
                normalize4(out);
            } else {
                float omega = (float) Math.acos(d);
                float sinO = (float) Math.sin(omega);
                float w0 = (float) Math.sin((1f - t) * omega) / sinO;
                float w1 = (float) Math.sin(t * omega) / sinO;
                for (int k = 0; k < 4; k++) out[k] = w0 * a[k] + w1 * b[k];
                normalize4(out);
            }
        }

        // ---- 4D -> 3D -> 2D projection and depth sort ----

        private void project() {
            buildMatrix();
            float m0 = rotMat[0], m1 = rotMat[1], m2 = rotMat[2], m3 = rotMat[3];
            float m4 = rotMat[4], m5 = rotMat[5], m6 = rotMat[6], m7 = rotMat[7];
            float m8 = rotMat[8], m9 = rotMat[9], m10 = rotMat[10], m11 = rotMat[11];
            float m12 = rotMat[12], m13 = rotMat[13], m14 = rotMat[14], m15 = rotMat[15];

            for (int i = 0; i < VERTS; i++) {
                float x = baseX[i], y = baseY[i], z = baseZ[i], w = baseW[i];
                float rx = m0 * x + m1 * y + m2 * z + m3 * w;
                float ry = m4 * x + m5 * y + m6 * z + m7 * w;
                float rz = m8 * x + m9 * y + m10 * z + m11 * w;
                float rw = m12 * x + m13 * y + m14 * z + m15 * w;

                // 4D -> 3D perspective
                float k4 = K4_NUM / (D4 - rw);
                float x3 = rx * k4;
                float y3 = ry * k4;
                float z3 = rz * k4;

                // 3D -> 2D perspective
                float k3 = D3 / (D3 - z3);
                sx[i] = cx + x3 * k3 * projScale;
                sy[i] = cy + y3 * k3 * projScale;

                float sz = z3 + 0.08f * rw;
                sortZ[i] = sz;
                float dn = clamp((sz + 1.42f) / 2.84f, 0f, 1f);
                depthNorm[i] = dn;
                halfSz[i] = baseIconHalf * (0.56f + 0.58f * dn);
            }

            // Populate depth array for back-to-front painter's sort
            for (int e = 0; e < EDGES; e++) {
                drawDepth[e] = 0.5f * (sortZ[edgeU[e]] + sortZ[edgeV[e]]);
            }
            for (int v = 0; v < VERTS; v++) {
                drawDepth[EDGES + v] = sortZ[v] + 0.001f;
            }
            // Insertion sort on preallocated drawOrder (nearly O(N) across frames)
            for (int i = 1; i < ITEMS; i++) {
                int id = drawOrder[i];
                float dd = drawDepth[id];
                int j = i - 1;
                while (j >= 0 && drawDepth[drawOrder[j]] > dd) {
                    drawOrder[j + 1] = drawOrder[j];
                    j--;
                }
                drawOrder[j + 1] = id;
            }
            updateNearest();
        }

        private void updateNearest() {
            int best = -1;
            float bestZ = -1e9f;
            for (int i = 0; i < VERTS; i++) {
                if (vertexApps[i] != null && sortZ[i] > bestZ) {
                    bestZ = sortZ[i];
                    best = i;
                }
            }
            nearestIdx = best;
        }

        // ---- Animation step (only runs while springing or coasting) ----

        private void stepFrame(long nowNs) {
            float dt = (nowNs - lastFrameNs) * 1e-9f;
            lastFrameNs = nowNs;
            dt = clamp(dt, 0.004f, 0.05f);

            boolean keepGoing = false;
            if (springing) {
                int steps = dt > 0.016f ? 2 : 1;
                float subDt = dt / steps;
                for (int s = 0; s < steps; s++) {
                    float acc = SPRING_K * (1f - springPos) - SPRING_D * springVel;
                    springVel += acc * subDt;
                    springPos += springVel * subDt;
                }
                if (Math.abs(1f - springPos) < 0.0005f && Math.abs(springVel) < 0.002f) {
                    System.arraycopy(restL, 0, qL, 0, 4);
                    System.arraycopy(restR, 0, qR, 0, 4);
                    rimPhase = 0f;
                    springing = false;
                } else {
                    slerp4(springStartL, springTargetL, springPos, qL);
                    slerp4(springStartR, springTargetR, springPos, qR);
                    rimPhase = springStartRim + (springTargetRim - springStartRim) * springPos;
                    keepGoing = true;
                }
            } else if (mode == MODE_NONE) {
                if (vXZ != 0f) rotatePlane(PLANE_XZ, vXZ * dt);
                if (vYZ != 0f) rotatePlane(PLANE_YZ, vYZ * dt);
                if (vXY != 0f) rotatePlane(PLANE_XY, vXY * dt);
                if (vXW != 0f) rotatePlane(PLANE_XW, vXW * dt);
                if (vYW != 0f) rotatePlane(PLANE_YW, vYW * dt);
                if (vZW != 0f) {
                    rotatePlane(PLANE_ZW, vZW * dt);
                    rimPhase += vZW * dt;
                }
                float decay = (float) Math.exp(-FRICTION * dt);
                vXZ *= decay; vYZ *= decay; vXY *= decay;
                vXW *= decay; vYW *= decay; vZW *= decay;

                float maxV = Math.max(Math.max(Math.abs(vXZ), Math.abs(vYZ)),
                        Math.max(Math.abs(vXY), Math.max(Math.abs(vXW), Math.max(Math.abs(vYW), Math.abs(vZW)))));
                if (maxV < STOP_VEL) {
                    vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;
                } else {
                    keepGoing = true;
                }
            }

            float targetRim = rimActive ? 1f : 0f;
            float wSpeed = Math.abs(vXW) + Math.abs(vYW) + Math.abs(vZW);
            float target4D = (rimActive || twoActive) ? 1f : clamp(wSpeed * 0.45f, 0f, 1f);
            float blend = 1f - (float) Math.exp(-10f * dt);
            rimGlow += (targetRim - rimGlow) * blend;
            glow4D += (target4D - glow4D) * blend;
            if (!rimActive && rimGlow < 0.004f) rimGlow = 0f;
            if (!rimActive && !twoActive && target4D == 0f && glow4D < 0.004f) glow4D = 0f;
            if ((rimGlow > 0f || glow4D > 0f) && !rimActive && !twoActive) {
                keepGoing = true;
            }

            project();
            invalidate();

            if (keepGoing) {
                framePosted = true;
                choreographer.postFrameCallback(frameCb);
            }
        }

        // ---- Rendering (ZERO allocations per frame) ----

        @Override protected void onDraw(Canvas c) {
            if (bgGrad != null) {
                c.drawRect(0, 0, getWidth(), getHeight(), bgPaint);
            }
            drawRim(c);

            // Draw all 32 edges and 16 vertices in exact back-to-front depth order
            for (int i = 0; i < ITEMS; i++) {
                int id = drawOrder[i];
                if (id < EDGES) {
                    drawEdge(c, id);
                } else {
                    drawVertex(c, id - EDGES);
                }
            }

            drawNearestLabel(c);
        }

        private void drawRim(Canvas c) {
            if (rimR <= 0f) return;
            c.drawCircle(cx, cy, rimR, rimTrackPaint);
            c.drawCircle(cx, cy, rimR - dp(10f), rimInnerPaint);
            c.drawLines(tickLines, rimTickPaint);
            c.drawLines(cardinalLines, rimCardPaint);

            // Subtle 4D orbital glow when turning through W
            float g = clamp(Math.max(rimGlow, glow4D * 0.72f), 0f, 1f);
            if (g > 0.01f) {
                rimGlowPaint.setStrokeWidth(dp(5f));
                rimGlowPaint.setColor(T.alpha(T.CRIMSON, 0.24f * g));
                c.drawCircle(cx, cy, rimR, rimGlowPaint);
                rimGlowPaint.setStrokeWidth(dp(1.8f));
                rimGlowPaint.setColor(T.alpha(T.EMBER, 0.78f * g));
                if (rimGlow > 0.05f) {
                    float deg = (float) Math.toDegrees(rimTouchAngle);
                    c.drawArc(arcRect, deg - 28f, 56f, false, rimGlowPaint);
                } else {
                    c.drawCircle(cx, cy, rimR, rimGlowPaint);
                }
            }

            // Twin 4D phase pips riding the rim
            float pCos = (float) Math.cos(rimPhase);
            float pSin = (float) Math.sin(rimPhase);
            float pipR = dp(2.6f) + dp(1.2f) * g;
            rimPipPaint.setColor(g > 0.05f ? lerpColor(T.CRIMSON, T.EMBER, g) : T.alpha(T.CRIMSON, 0.72f));
            c.drawCircle(cx + pCos * rimR, cy + pSin * rimR, pipR, rimPipPaint);
            c.drawCircle(cx - pCos * rimR, cy - pSin * rimR, pipR * 0.78f, rimPipPaint);

            // Subtle 4D rim caption below the ring when vertical room permits
            float tagY = cy + rimR + dp(15f);
            if (tagY + dp(8f) <= getHeight() - safeBottom + dp(6f)) {
                rimTagPaint.setColor(g > 0.05f ? lerpColor(T.DIM, T.EMBER, g) : T.alpha(T.DIM, 0.72f));
                c.drawText("4D rim", cx, tagY - (rimTagFm.ascent + rimTagFm.descent) * 0.5f, rimTagPaint);
            }
        }

        private void drawEdge(Canvas c, int e) {
            int u = edgeU[e], v = edgeV[e];
            float x1 = sx[u], y1 = sy[u];
            float x2 = sx[v], y2 = sy[v];
            float dx = x2 - x1, dy = y2 - y1;
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            if (dist < 1f) return;

            float inv = 1f / dist;
            float ux = dx * inv, uy = dy * inv;
            float trimU = vertexApps[u] != null ? squircleRadius(ux, uy, halfSz[u]) : dp(2.4f + 2.8f * depthNorm[u]);
            float trimV = vertexApps[v] != null ? squircleRadius(ux, uy, halfSz[v]) : dp(2.4f + 2.8f * depthNorm[v]);
            if (dist <= trimU + trimV + 1f) return;

            x1 += ux * trimU;
            y1 += uy * trimU;
            x2 -= ux * trimV;
            y2 -= uy * trimV;

            float d = 0.5f * (depthNorm[u] + depthNorm[v]);
            float wBoost = (edgeIsW[e] && glow4D > 0.01f) ? (0.28f * glow4D) : 0f;

            // Pass 1: wide crimson outer aura (no blur)
            float glowA = clamp(0.03f + 0.24f * d * d + 0.14f * wBoost, 0f, 0.42f);
            edgeGlowPaint.setStrokeWidth(dp(2.2f + 4.8f * d + 1.4f * wBoost));
            edgeGlowPaint.setColor(T.alpha(T.CRIMSON, glowA));
            c.drawLine(x1, y1, x2, y2, edgeGlowPaint);

            // Pass 2: crimson body, blood-dark in back to vivid crimson in front
            int bodyCol = lerpColor(T.BLOOD, T.CRIMSON, d);
            if (wBoost > 0f) bodyCol = lerpColor(bodyCol, T.EMBER, wBoost * 0.65f);
            float bodyA = clamp(0.24f + 0.74f * d + 0.12f * wBoost, 0f, 1f);
            edgeBodyPaint.setStrokeWidth(dp(0.85f + 1.50f * d));
            edgeBodyPaint.setColor(T.alpha(bodyCol, bodyA));
            c.drawLine(x1, y1, x2, y2, edgeBodyPaint);

            // Pass 3: ember filament core on foreground edges
            float coreT = clamp((d - 0.28f) / 0.72f + wBoost * 0.55f, 0f, 1f);
            if (coreT > 0.02f) {
                edgeCorePaint.setStrokeWidth(dp(0.45f + 0.70f * coreT));
                edgeCorePaint.setColor(T.alpha(T.EMBER, clamp(coreT * coreT * 0.88f, 0f, 0.92f)));
                c.drawLine(x1, y1, x2, y2, edgeCorePaint);
            }
        }

        private void drawVertex(Canvas c, int v) {
            float x = sx[v], y = sy[v], d = depthNorm[v];
            App app = vertexApps[v];
            if (app == null) {
                float r = dp(2.4f + 3.0f * d);
                nodePaint.setColor(T.alpha(T.CRIMSON, clamp(0.16f + 0.30f * d, 0f, 1f)));
                c.drawCircle(x, y, r * 1.9f, nodePaint);
                nodePaint.setColor(T.alpha(lerpColor(T.BLOOD, T.EMBER, d), clamp(0.35f + 0.65f * d, 0f, 1f)));
                c.drawCircle(x, y, r, nodePaint);
                return;
            }

            float half = halfSz[v];
            boolean isPressed = (v == pressedIdx);
            boolean isNearest = (v == nearestIdx);
            if (isPressed) half *= 0.92f;

            workRect.set(x - half, y - half, x + half, y + half);
            float cr = half * 0.56f;

            if (isNearest || isPressed) {
                focusHaloPaint.setColor(T.alpha(T.CRIMSON, isPressed ? 0.45f : 0.28f));
                c.drawRoundRect(workRect, cr, cr, focusHaloPaint);
                focusBorderPaint.setColor(isPressed ? T.EMBER : T.alpha(T.EMBER, 0.82f));
                c.drawRoundRect(workRect, cr, cr, focusBorderPaint);
            }

            float alpha = clamp(0.28f + 0.72f * (d * 0.62f + d * d * 0.38f), 0f, 1f);
            if (isNearest) alpha = 1f;
            int alphaByte = Math.round(255f * alpha);

            Bitmap bm = vertexBitmaps[v];
            if (bm != null && !bm.isRecycled()) {
                iconPaint.setAlpha(alphaByte);
                c.drawBitmap(bm, null, workRect, iconPaint);
            } else {
                Drawable dr = vertexDrawables[v];
                if (dr != null) {
                    dr.setAlpha(alphaByte);
                    dr.setBounds(Math.round(workRect.left), Math.round(workRect.top),
                            Math.round(workRect.right), Math.round(workRect.bottom));
                    dr.draw(c);
                } else {
                    fallbackFillPaint.setAlpha(alphaByte);
                    c.drawRoundRect(workRect, cr, cr, fallbackFillPaint);
                    focusBorderPaint.setColor(T.alpha(T.CRIMSON, alpha));
                    c.drawRoundRect(workRect, cr, cr, focusBorderPaint);
                }
            }
        }

        private void drawNearestLabel(Canvas c) {
            if (nearestIdx < 0) return;
            String lbl = shortLabels[nearestIdx];
            if (lbl == null || lbl.isEmpty()) return;

            float padH = dp(11f);
            float pw = labelWidths[nearestIdx] + padH * 2f;
            float ph = dp(26f);
            float margin = dp(16f);
            float left = clamp(sx[nearestIdx] - pw * 0.5f, margin, Math.max(margin, getWidth() - margin - pw));
            float maxTop = Math.max(safeTop, getHeight() - safeBottom - ph - dp(6f));
            float top = clamp(sy[nearestIdx] + halfSz[nearestIdx] + dp(8f), safeTop, maxTop);

            workRect.set(left, top, left + pw, top + ph);
            float r = ph * 0.5f;
            c.drawRoundRect(workRect, r, r, labelBgPaint);
            c.drawRoundRect(workRect, r, r, labelBorderPaint);

            float textY = top + ph * 0.5f - (labelFm.ascent + labelFm.descent) * 0.5f;
            c.drawText(lbl, left + padH, textY, labelTextPaint);
        }

        // ---- Touch handling: 1-finger 3D, rim 4D, 2-finger 4D, tap, long press, double tap ----

        @Override public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            long nowNs = System.nanoTime();

            switch (action) {
                case MotionEvent.ACTION_DOWN: {
                    stopAnim();
                    cancelPendingTap();
                    springing = false;
                    vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;

                    pid0 = e.getPointerId(0);
                    pid1 = -1;
                    downX = lastX = e.getX(0);
                    downY = lastY = e.getY(0);
                    downMs = e.getEventTime();
                    lastMoveNs = nowNs;
                    moved = false;
                    longPressed = false;
                    secondTapDown = (downMs - lastTapUpMs <= doubleTapMs)
                            && Math.hypot(downX - lastTapX, downY - lastTapY) <= doubleTapSlop;

                    downHit = hitVertex(downX, downY);
                    pressedIdx = secondTapDown ? -1 : downHit;

                    float distFromCenter = (float) Math.hypot(downX - cx, downY - cy);
                    boolean onRim = (downHit < 0) && (distFromCenter >= rimR - dp(32f));
                    mode = onRim ? MODE_RIM : MODE_3D;
                    rimActive = onRim;
                    twoActive = false;
                    if (onRim) {
                        lastRimAngle = (float) Math.atan2(downY - cy, downX - cx);
                        rimTouchAngle = lastRimAngle;
                        rimGlow = 1f;
                        glow4D = 1f;
                    }

                    removeCallbacks(longPressRun);
                    if (downHit >= 0 && !secondTapDown) {
                        postDelayed(longPressRun, longPressMs);
                    }
                    invalidate();
                    return true;
                }

                case MotionEvent.ACTION_POINTER_DOWN: {
                    if (e.getPointerCount() >= 2 && mode != MODE_TWO) {
                        removeCallbacks(longPressRun);
                        cancelPendingTap();
                        pressedIdx = -1;
                        downHit = -1;
                        moved = true;
                        secondTapDown = false;
                        mode = MODE_TWO;
                        rimActive = false;
                        twoActive = true;
                        glow4D = 1f;

                        pid0 = e.getPointerId(0);
                        pid1 = e.getPointerId(1);
                        float x0 = e.getX(0), y0 = e.getY(0);
                        float x1 = e.getX(1), y1 = e.getY(1);
                        lastMidX = 0.5f * (x0 + x1);
                        lastMidY = 0.5f * (y0 + y1);
                        lastAngle = (float) Math.atan2(y1 - y0, x1 - x0);
                        lastSpan = (float) Math.hypot(x1 - x0, y1 - y0);
                        lastMoveNs = nowNs;
                        vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;
                        invalidate();
                    }
                    return true;
                }

                case MotionEvent.ACTION_MOVE: {
                    if (longPressed || mode == MODE_NONE || mode == MODE_TWO_DONE) return true;
                    float dt = clamp((nowNs - lastMoveNs) * 1e-9f, 0.004f, 0.05f);

                    if (mode == MODE_TWO) {
                        int i0 = e.findPointerIndex(pid0);
                        int i1 = e.findPointerIndex(pid1);
                        if (i0 < 0 || i1 < 0) return true;
                        float x0 = e.getX(i0), y0 = e.getY(i0);
                        float x1 = e.getX(i1), y1 = e.getY(i1);
                        float mx = 0.5f * (x0 + x1);
                        float my = 0.5f * (y0 + y1);
                        float ang = (float) Math.atan2(y1 - y0, x1 - x0);
                        float span = (float) Math.hypot(x1 - x0, y1 - y0);

                        float dmx = mx - lastMidX;
                        float dmy = my - lastMidY;
                        float dAng = wrapAngle(ang - lastAngle);
                        float dSpan = span - lastSpan;
                        lastMidX = mx; lastMidY = my; lastAngle = ang; lastSpan = span;
                        lastMoveNs = nowNs;

                        float invR = 1f / Math.max(dp(100f), rimR);
                        float dXW = dmx * invR * 2.1f;
                        float dYW = dmy * invR * 2.1f;
                        float dZW = dAng * 1.20f + dSpan * invR * 1.5f;
                        float dXY = dAng * 0.35f;

                        rotatePlane(PLANE_XW, dXW);
                        rotatePlane(PLANE_YW, dYW);
                        rotatePlane(PLANE_ZW, dZW);
                        rotatePlane(PLANE_XY, dXY);
                        rimPhase += dZW;

                        vXW = blendVel(vXW, dXW / dt);
                        vYW = blendVel(vYW, dYW / dt);
                        vZW = blendVel(vZW, dZW / dt);
                        vXY = blendVel(vXY, dXY / dt);

                        project();
                        invalidate();
                        return true;
                    }

                    int idx = e.findPointerIndex(pid0);
                    if (idx < 0) return true;
                    float x = e.getX(idx), y = e.getY(idx);

                    if (!moved) {
                        if (Math.hypot(x - downX, y - downY) <= touchSlop) return true;
                        moved = true;
                        secondTapDown = false;
                        pressedIdx = -1;
                        removeCallbacks(longPressRun);
                        cancelPendingTap();
                        lastX = x;
                        lastY = y;
                        lastMoveNs = nowNs;
                        if (mode == MODE_RIM) {
                            lastRimAngle = (float) Math.atan2(y - cy, x - cx);
                            rimTouchAngle = lastRimAngle;
                        }
                        invalidate();
                        return true;
                    }

                    float dx = x - lastX;
                    float dy = y - lastY;
                    lastX = x; lastY = y;
                    lastMoveNs = nowNs;

                    float invR = 1f / Math.max(dp(100f), rimR);
                    if (mode == MODE_RIM) {
                        float ang = (float) Math.atan2(y - cy, x - cx);
                        float dTheta = wrapAngle(ang - lastRimAngle);
                        lastRimAngle = ang;
                        rimTouchAngle = ang;

                        float dZW = dTheta * 1.55f;
                        float dXW = dx * invR * 0.85f;
                        float dYW = dy * invR * 0.85f;

                        rotatePlane(PLANE_ZW, dZW);
                        rotatePlane(PLANE_XW, dXW);
                        rotatePlane(PLANE_YW, dYW);
                        rimPhase += dTheta;

                        vZW = blendVel(vZW, dZW / dt);
                        vXW = blendVel(vXW, dXW / dt);
                        vYW = blendVel(vYW, dYW / dt);
                    } else {
                        // Single finger inside: 3D arcball rotation (xz, yz, plus subtle edge xy roll)
                        float dXZ = dx * invR * 2.15f;
                        float dYZ = dy * invR * 2.15f;
                        float rx = (x - cx) * invR;
                        float ry = (y - cy) * invR;
                        float dXY = (rx * dy - ry * dx) * invR * 0.55f;

                        rotatePlane(PLANE_XZ, dXZ);
                        rotatePlane(PLANE_YZ, dYZ);
                        rotatePlane(PLANE_XY, dXY);

                        vXZ = blendVel(vXZ, dXZ / dt);
                        vYZ = blendVel(vYZ, dYZ / dt);
                        vXY = blendVel(vXY, dXY / dt);
                    }

                    project();
                    invalidate();
                    return true;
                }

                case MotionEvent.ACTION_POINTER_UP: {
                    int upId = e.getPointerId(e.getActionIndex());
                    if (mode == MODE_TWO && (upId == pid0 || upId == pid1)) {
                        // Preserve 4D fling velocity until the final finger releases
                        mode = MODE_TWO_DONE;
                        twoActive = false;
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP: {
                    removeCallbacks(longPressRun);
                    int finishedMode = mode;
                    boolean wasMoved = moved;
                    boolean wasLong = longPressed;
                    boolean wasSecondTap = secondTapDown;
                    int hit = downHit;

                    mode = MODE_NONE;
                    pid0 = pid1 = -1;
                    rimActive = false;
                    twoActive = false;
                    pressedIdx = -1;
                    secondTapDown = false;

                    if (wasLong) {
                        if (rimGlow > 0.004f || glow4D > 0.004f) startAnim();
                        invalidate();
                        return true;
                    }

                    if (!wasMoved && finishedMode != MODE_TWO && finishedMode != MODE_TWO_DONE) {
                        long upMs = e.getEventTime();
                        if (wasSecondTap && (upMs - downMs < longPressMs)) {
                            lastTapUpMs = 0L;
                            resetWithSpring();
                        } else {
                            lastTapUpMs = upMs;
                            lastTapX = downX;
                            lastTapY = downY;
                            if (hit >= 0 && vertexApps[hit] != null) {
                                pendingLaunchApp = vertexApps[hit];
                                pendingLaunchIdx = hit;
                                removeCallbacks(singleTapRun);
                                postDelayed(singleTapRun, doubleTapMs);
                            }
                            if (rimGlow > 0.004f || glow4D > 0.004f) startAnim();
                            invalidate();
                        }
                        return true;
                    }

                    // If the finger stopped moving before lifting, zero out residual fling
                    if (nowNs - lastMoveNs > 90_000_000L) {
                        vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;
                    }
                    float speed = Math.max(Math.max(Math.abs(vXZ), Math.abs(vYZ)),
                            Math.max(Math.abs(vXY), Math.max(Math.abs(vXW), Math.max(Math.abs(vYW), Math.abs(vZW)))));
                    if (speed >= STOP_VEL || rimGlow > 0.004f || glow4D > 0.004f) {
                        startAnim();
                    }
                    invalidate();
                    return true;
                }

                case MotionEvent.ACTION_CANCEL: {
                    removeCallbacks(longPressRun);
                    cancelPendingTap();
                    mode = MODE_NONE;
                    pid0 = pid1 = -1;
                    rimActive = false;
                    twoActive = false;
                    pressedIdx = -1;
                    secondTapDown = false;
                    vXZ = vYZ = vXY = vXW = vYW = vZW = 0f;
                    if (rimGlow > 0.004f || glow4D > 0.004f) startAnim();
                    invalidate();
                    return true;
                }

                default:
                    return super.onTouchEvent(e);
            }
        }

        private int hitVertex(float x, float y) {
            int best = -1;
            float bestZ = -1e9f;
            for (int i = 0; i < VERTS; i++) {
                if (vertexApps[i] == null) continue;
                float r = Math.max(halfSz[i] * 1.12f, minHitHalf);
                float dx = x - sx[i], dy = y - sy[i];
                if (Math.abs(dx) <= r && Math.abs(dy) <= r && (dx * dx + dy * dy) <= (r * r * 1.32f)) {
                    if (sortZ[i] > bestZ) {
                        bestZ = sortZ[i];
                        best = i;
                    }
                }
            }
            return best;
        }

        private float blendVel(float cur, float sample) {
            float s = clamp(sample, -MAX_VEL, MAX_VEL);
            return cur * 0.62f + s * 0.38f;
        }
    }

    private static float squircleRadius(float ux, float uy, float r) {
        float ax = ux * ux; ax = ax * ax;
        float ay = uy * uy; ay = ay * ay;
        float denom = (float) Math.sqrt(Math.sqrt(ax + ay));
        return denom > 1e-4f ? r / denom : r;
    }

    private static float wrapAngle(float a) {
        float pi = (float) Math.PI;
        if (a > pi) a -= 2f * pi;
        else if (a < -pi) a += 2f * pi;
        return a;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int lerpColor(int a, int b, float t) {
        float f = clamp(t, 0f, 1f);
        int aA = (a >>> 24) & 0xFF, aR = (a >>> 16) & 0xFF, aG = (a >>> 8) & 0xFF, aB = a & 0xFF;
        int bA = (b >>> 24) & 0xFF, bR = (b >>> 16) & 0xFF, bG = (b >>> 8) & 0xFF, bB = b & 0xFF;
        return (Math.round(aA + (bA - aA) * f) << 24)
                | (Math.round(aR + (bR - aR) * f) << 16)
                | (Math.round(aG + (bG - aG) * f) << 8)
                | Math.round(aB + (bB - aB) * f);
    }
}
