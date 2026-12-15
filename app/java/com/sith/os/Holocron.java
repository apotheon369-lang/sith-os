package com.sith.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** A fan-like 3D ring of all apps low on the screen, spun with one thumb. */
class Holocron extends FrameLayout implements Live {
    private static final String[] LETTERS = {
            "#", "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
            "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z"
    };
    private static final int RING_SLOTS = 13;
    private static final int MAX_DRAWN = 17;
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float FRICTION_K = 3.8f;

    private final Host host;
    private final ArrayList<App> apps = new ArrayList<>();
    private final int[] letterIndex = new int[27];

    private final RingView ringView;
    private final IndexStrip indexStrip;
    private final View frontAnchor;
    private final LinearLayout headerBar;
    private final TextView countView;
    private final LinearLayout nameBox;
    private final TextView nameView;
    private final TextView hintView;
    private final TextView loupeView;

    private String focusKey;

    Holocron(Context c, Host h) {
        super(c);
        this.host = h;
        setBackgroundColor(T.VOID);
        setClickable(true);

        for (int i = 0; i < letterIndex.length; i++) letterIndex[i] = -1;

        // Main 3D ring surface fills the sheet
        ringView = new RingView(c);
        ringView.setContentDescription("App ring");
        addView(ringView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Invisible non-interactive anchor positioned over the front icon for launch/menu transitions
        frontAnchor = new View(c);
        frontAnchor.setClickable(false);
        frontAnchor.setFocusable(false);
        addView(frontAnchor, new LayoutParams(T.dp(88), T.dp(88)));

        // Top header bar
        headerBar = new LinearLayout(c);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setPadding(T.dp(16), T.dp(8), T.dp(16), T.dp(8));

        LinearLayout titleCol = new LinearLayout(c);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(c);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleView = T.heading(c, "Holocron", 20);
        titleRow.addView(titleView);

        TextView runeView = T.text(c, "HOLOCRON", 12, T.alpha(T.CRIMSON, 0.72f));
        runeView.setTypeface(T.rune());
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        runeLp.leftMargin = T.dp(10);
        titleRow.addView(runeView, runeLp);

        titleCol.addView(titleRow);

        countView = T.text(c, "0 apps", 12, T.DIM);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        countLp.topMargin = T.dp(2);
        titleCol.addView(countView, countLp);

        headerBar.addView(titleCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout closeBtn = new FrameLayout(c);
        closeBtn.setContentDescription("Close");
        closeBtn.setBackground(T.plate(24));
        ImageView closeIcon = new ImageView(c);
        closeIcon.setImageDrawable(new Glyph("close", T.INK));
        closeIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LayoutParams ciLp = new LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER);
        closeBtn.addView(closeIcon, ciLp);
        T.tap(closeBtn, () -> host.dismiss());
        headerBar.addView(closeBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        addView(headerBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Bottom focused app title + hint (fixed heights so setText never triggers requestLayout while dragging)
        nameBox = new LinearLayout(c);
        nameBox.setOrientation(LinearLayout.VERTICAL);
        nameBox.setGravity(Gravity.CENTER);
        nameBox.setMinimumHeight(T.dp(60));
        nameBox.setPadding(T.dp(20), T.dp(6), T.dp(48), T.dp(6));

        nameView = T.heading(c, "", 22);
        nameView.setSingleLine(true);
        nameView.setMaxLines(1);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setGravity(Gravity.CENTER);
        nameBox.addView(nameView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(38)));

        hintView = T.text(c, "Tap or flick up to launch", 12, T.DIM);
        hintView.setSingleLine(true);
        hintView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(18));
        hintLp.topMargin = T.dp(4);
        nameBox.addView(hintView, hintLp);

        T.tap(nameBox, this::launchFront);
        LayoutParams nameLp = new LayoutParams(LayoutParams.MATCH_PARENT, T.dp(74), Gravity.BOTTOM);
        addView(nameBox, nameLp);

        // Right-edge A-Z jump strip (48 dp wide touch target)
        indexStrip = new IndexStrip(c);
        indexStrip.setContentDescription("Alphabet index");
        LayoutParams stripLp = new LayoutParams(T.dp(48), LayoutParams.MATCH_PARENT, Gravity.END);
        addView(indexStrip, stripLp);

        // Floating crimson loupe shown while scrubbing the A-Z strip
        loupeView = T.heading(c, "A", 24);
        loupeView.setGravity(Gravity.CENTER);
        loupeView.setBackground(T.hot(28));
        loupeView.setAlpha(0f);
        loupeView.setScaleX(0.84f);
        loupeView.setScaleY(0.84f);
        loupeView.setVisibility(INVISIBLE);
        LayoutParams loupeLp = new LayoutParams(T.dp(56), T.dp(56), Gravity.END | Gravity.TOP);
        loupeLp.rightMargin = T.dp(56);
        addView(loupeView, loupeLp);

        applyInsets();
        onApps();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        WindowInsets out = super.onApplyWindowInsets(insets);
        applyInsets();
        return out;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyInsets();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAll();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        positionFrontAnchor();
    }

    private void positionFrontAnchor() {
        int half = Math.round(ringView.frontSize * 0.5f);
        int cx = Math.round(ringView.cx);
        int cy = Math.round(ringView.frontY);
        if (half <= 0) half = T.dp(44);
        frontAnchor.layout(cx - half, cy - half, cx + half, cy + half);
    }

    private void applyInsets() {
        int top = host.insetTop();
        int bot = host.insetBottom();

        LayoutParams hLp = (LayoutParams) headerBar.getLayoutParams();
        if (hLp.topMargin != top + T.dp(4)) {
            hLp.topMargin = top + T.dp(4);
            headerBar.setLayoutParams(hLp);
        }

        LayoutParams nLp = (LayoutParams) nameBox.getLayoutParams();
        int nameBottom = bot + T.dp(16);
        if (nLp.bottomMargin != nameBottom) {
            nLp.bottomMargin = nameBottom;
            nameBox.setLayoutParams(nLp);
        }

        LayoutParams sLp = (LayoutParams) indexStrip.getLayoutParams();
        int stripTop = top + T.dp(72);
        int stripBot = bot + T.dp(24);
        if (sLp.topMargin != stripTop || sLp.bottomMargin != stripBot) {
            sLp.topMargin = stripTop;
            sLp.bottomMargin = stripBot;
            indexStrip.setLayoutParams(sLp);
        }

        ringView.setInsets(top, bot);
    }

    @Override
    public void onShow() {
        applyInsets();
        onApps();
    }

    @Override
    public void onHide() {
        stopAll();
    }

    private void stopAll() {
        ringView.stopAndClean();
        indexStrip.hideLoupeImmediate();
    }

    @Override
    public void onApps() {
        List<App> src = host.apps();
        apps.clear();
        if (src != null) apps.addAll(src);

        for (int i = 0; i < letterIndex.length; i++) letterIndex[i] = -1;
        int n = apps.size();
        for (int i = 0; i < n; i++) {
            int slot = letterSlot(apps.get(i).label);
            if (letterIndex[slot] == -1) letterIndex[slot] = i;
        }

        countView.setText(n == 1 ? "1 app" : n + " apps");

        int keepIdx = 0;
        if (focusKey != null && n > 0) {
            for (int i = 0; i < n; i++) {
                if (focusKey.equals(apps.get(i).key())) {
                    keepIdx = i;
                    break;
                }
            }
        }
        ringView.onAppsChanged(keepIdx);
        indexStrip.invalidate();
        syncFrontLabels(ringView.nearestIndex());
    }

    private void syncFrontLabels(int idx) {
        int n = apps.size();
        if (n == 0 || idx < 0 || idx >= n) {
            focusKey = null;
            nameView.setText("");
            hintView.setVisibility(INVISIBLE);
            indexStrip.setActiveLetter(-1);
            return;
        }
        App a = apps.get(idx);
        focusKey = a.key();
        if (!a.label.contentEquals(nameView.getText())) {
            nameView.setText(a.label);
        }
        if (hintView.getVisibility() != VISIBLE) hintView.setVisibility(VISIBLE);
        indexStrip.setActiveLetter(letterSlot(a.label));
    }

    private void launchFront() {
        int n = apps.size();
        if (n == 0) return;
        int idx = ringView.nearestIndex();
        if (idx < 0 || idx >= n) return;
        positionFrontAnchor();
        host.launch(apps.get(idx), frontAnchor);
    }

    private void openFrontMenu() {
        int n = apps.size();
        if (n == 0) return;
        int idx = ringView.nearestIndex();
        if (idx < 0 || idx >= n) return;
        positionFrontAnchor();
        T.tick(ringView);
        host.menu(apps.get(idx), frontAnchor);
    }

    private void jumpToLetter(int slot, boolean dragging) {
        int n = apps.size();
        if (n == 0) return;
        int target = resolveLetterTarget(slot);
        if (target < 0) return;
        ringView.jumpToIndex(target, dragging ? 180L : 250L, true);
    }

    private int resolveLetterTarget(int slot) {
        if (slot < 0 || slot >= 27) return -1;
        if (letterIndex[slot] != -1) return letterIndex[slot];
        for (int i = slot + 1; i < 27; i++) {
            if (letterIndex[i] != -1) return letterIndex[i];
        }
        for (int i = slot - 1; i >= 0; i--) {
            if (letterIndex[i] != -1) return letterIndex[i];
        }
        return -1;
    }

    private static int letterSlot(String label) {
        if (label == null) return 0;
        int len = label.length();
        for (int i = 0; i < len; i++) {
            char ch = label.charAt(i);
            if (!Character.isWhitespace(ch)) {
                char up = Character.toUpperCase(ch);
                if (up >= 'A' && up <= 'Z') return 1 + (up - 'A');
                return 0;
            }
        }
        return 0;
    }

    private static float wrapPos(float p, int n) {
        if (n <= 0) return 0f;
        float r = p % n;
        return r < 0f ? r + n : r;
    }

    private static float wrapSigned(float d, int n) {
        if (n <= 0) return 0f;
        float half = n * 0.5f;
        float r = (d + half) % n;
        if (r < 0f) r += n;
        return r - half;
    }

    private static int mod(int a, int n) {
        int r = a % n;
        return r < 0 ? r + n : r;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** 3D fan-like app ring canvas. Zero per-frame allocations, zero frames drawn while still. */
    private final class RingView extends View {
        private static final int MODE_NONE = 0;
        private static final int MODE_SPIN = 1;
        private static final int MODE_LIFT = 2;

        private static final int ANIM_NONE = 0;
        private static final int ANIM_COAST = 1;
        private static final int ANIM_TWEEN = 2;

        // Pre-allocated paints and geometry (zero allocations in onDraw)
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint backPlatePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint frontRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint placeholderFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint placeholderStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint placeholderText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liftBeamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emptyTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Rect savedBounds = new Rect();
        private final RectF outerOval = new RectF();
        private final RectF innerOval = new RectF();
        private final RectF iconRectF = new RectF();
        private final RectF rimRectF = new RectF();
        private final RectF liftBeamRect = new RectF();
        private final char[] charBuf = new char[1];

        // Painter's-order draw buffer (at most MAX_DRAWN items, sorted in-place)
        private final int[] slotIdx = new int[MAX_DRAWN];
        private final float[] slotZ = new float[MAX_DRAWN];
        private final float[] slotX = new float[MAX_DRAWN];
        private final float[] slotY = new float[MAX_DRAWN];
        private final float[] slotSize = new float[MAX_DRAWN];
        private final float[] slotRot = new float[MAX_DRAWN];
        private final float[] slotFocus = new float[MAX_DRAWN];
        private final int[] slotAlpha = new int[MAX_DRAWN];
        private final int[] slotBackAlpha = new int[MAX_DRAWN];
        private int drawnCount;

        // Layout geometry (updated only in onSizeChanged / setInsets)
        private int insetTopPx, insetBottomPx;
        float cx, cy, rx, ry, frontY, frontSize;
        private float slotDragPx;
        private float liftThresholdPx;
        private float touchSlop;
        private float maxFlingVel;

        // Ring state
        private float pos;
        private int lastTickIdx = -1;
        private long lastTickMs;

        // Lift-to-launch state
        private float liftY;
        private boolean liftArmed;
        private boolean liftReturning;
        private float liftStartY;
        private long liftAnimStartNs;

        // Ring animation state
        private int animKind = ANIM_NONE;
        private float coastTarget;
        private float coastRemain;
        private float tweenStart;
        private float tweenDelta;
        private long tweenStartNs;
        private long tweenDurNs;
        private boolean suppressTicks;
        private boolean framePosted;
        private long lastFrameNs;

        // Touch tracking
        private int touchMode = MODE_NONE;
        private float downX, downY, lastX;
        private VelocityTracker vt;
        private boolean longPressed;
        private boolean stoppedCoastOnDown;

        private final Runnable longPressTask = new Runnable() {
            @Override
            public void run() {
                if (touchMode == MODE_NONE && apps.size() > 0) {
                    int hit = hitTest(downX, downY);
                    if (hit == nearestIndex()) {
                        longPressed = true;
                        openFrontMenu();
                    }
                }
            }
        };

        private final Choreographer.FrameCallback frameCb = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                framePosted = false;
                if (animKind == ANIM_NONE && !liftReturning) return;

                float dt = lastFrameNs == 0L ? (1f / 90f) : (frameTimeNanos - lastFrameNs) * 1e-9f;
                if (dt > 0.05f) dt = 0.05f;
                if (dt < 0f) dt = 0f;
                lastFrameNs = frameTimeNanos;

                boolean keepGoing = false;
                int n = apps.size();

                if (animKind == ANIM_COAST && n > 1) {
                    float decay = (float) Math.exp(-FRICTION_K * dt);
                    coastRemain *= decay;
                    if (Math.abs(coastRemain) < 0.003f) {
                        pos = wrapPos(coastTarget, n);
                        coastRemain = 0f;
                        animKind = ANIM_NONE;
                    } else {
                        pos = wrapPos(coastTarget - coastRemain, n);
                        keepGoing = true;
                    }
                    checkIndexTick(!suppressTicks);
                } else if (animKind == ANIM_TWEEN && n > 0) {
                    float t = tweenDurNs <= 0L ? 1f : (float) (frameTimeNanos - tweenStartNs) / (float) tweenDurNs;
                    if (t >= 1f) {
                        pos = wrapPos(tweenStart + tweenDelta, n);
                        animKind = ANIM_NONE;
                        suppressTicks = false;
                    } else {
                        float k = T.OUT.getInterpolation(t < 0f ? 0f : t);
                        pos = wrapPos(tweenStart + tweenDelta * k, n);
                        keepGoing = true;
                    }
                    checkIndexTick(!suppressTicks);
                } else {
                    animKind = ANIM_NONE;
                }

                if (liftReturning) {
                    float t = (float) (frameTimeNanos - liftAnimStartNs) / (210f * 1_000_000f);
                    if (t >= 1f) {
                        liftY = 0f;
                        liftReturning = false;
                    } else {
                        float k = T.OUT.getInterpolation(t < 0f ? 0f : t);
                        liftY = liftStartY * (1f - k);
                        keepGoing = true;
                    }
                }

                invalidate();
                if (keepGoing) {
                    scheduleNextFrame();
                } else {
                    lastFrameNs = 0L;
                }
            }
        };

        RingView(Context c) {
            super(c);
            ViewConfiguration vc = ViewConfiguration.get(c);
            touchSlop = vc.getScaledTouchSlop();
            maxFlingVel = vc.getScaledMaximumFlingVelocity();
            liftThresholdPx = T.dp(64);
            slotDragPx = T.dp(74);

            outerRingPaint.setStyle(Paint.Style.STROKE);
            outerRingPaint.setStrokeWidth(Math.max(1f, T.dp(1.5f)));

            innerRingPaint.setStyle(Paint.Style.STROKE);
            innerRingPaint.setStrokeWidth(Math.max(1f, T.dp(1f)));
            innerRingPaint.setColor(T.alpha(T.LINE, 0.42f));

            tickPaint.setStyle(Paint.Style.STROKE);
            tickPaint.setStrokeCap(Paint.Cap.ROUND);

            backPlatePaint.setStyle(Paint.Style.FILL);
            backPlatePaint.setColor(T.VOID);

            frontRimPaint.setStyle(Paint.Style.STROKE);
            frontRimPaint.setStrokeWidth(Math.max(1.5f, T.dp(1.5f)));

            placeholderFill.setStyle(Paint.Style.FILL);
            placeholderFill.setColor(T.CARD);

            placeholderStroke.setStyle(Paint.Style.STROKE);
            placeholderStroke.setStrokeWidth(Math.max(1f, T.dp(1f)));
            placeholderStroke.setColor(T.LINE);

            placeholderText.setStyle(Paint.Style.FILL);
            placeholderText.setColor(T.INK);
            placeholderText.setTypeface(T.title());
            placeholderText.setTextAlign(Paint.Align.CENTER);

            chevronPaint.setStyle(Paint.Style.STROKE);
            chevronPaint.setStrokeWidth(Math.max(1.5f, T.dp(2f)));
            chevronPaint.setStrokeCap(Paint.Cap.ROUND);
            chevronPaint.setStrokeJoin(Paint.Join.ROUND);

            liftBeamPaint.setStyle(Paint.Style.FILL);

            emptyTextPaint.setColor(T.DIM);
            emptyTextPaint.setTypeface(T.body());
            emptyTextPaint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 14f, c.getResources().getDisplayMetrics()));
            emptyTextPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setInsets(int top, int bottom) {
            if (insetTopPx != top || insetBottomPx != bottom) {
                insetTopPx = top;
                insetBottomPx = bottom;
                if (getWidth() > 0 && getHeight() > 0) {
                    updateGeometry(getWidth(), getHeight());
                    positionFrontAnchor();
                    invalidate();
                }
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                updateGeometry(w, h);
                positionFrontAnchor();
            }
        }

        private void updateGeometry(int w, int h) {
            float topSafe = insetTopPx + T.dp(72);
            float bottomSafe = h - insetBottomPx - T.dp(98);
            float availH = Math.max(T.dp(180), bottomSafe - topSafe);

            // Slight left shift so the ring balances gracefully beside the right-edge A-Z strip
            cx = (w - T.dp(28)) * 0.5f;
            rx = Math.max(T.dp(40), Math.min((w - T.dp(68)) * 0.48f, T.dp(156)));
            frontSize = clamp(Math.min(w * 0.23f, availH * 0.30f), T.dp(62), T.dp(90));
            ry = clamp(availH * 0.20f, T.dp(34), T.dp(80));
            frontY = bottomSafe - T.dp(18) - frontSize * 0.5f;
            cy = frontY - ry;
            slotDragPx = Math.max(T.dp(56), rx * 0.48f);

            outerOval.set(cx - rx * 1.05f, cy - ry * 1.02f, cx + rx * 1.05f, cy + ry * 1.08f);
            innerOval.set(cx - rx * 0.78f, cy - ry * 0.72f, cx + rx * 0.78f, cy + ry * 0.78f);

            float beamHalf = frontSize * 0.34f;
            liftBeamRect.set(cx - beamHalf, frontY - T.dp(120), cx + beamHalf, frontY);

            glowPaint.setShader(new RadialGradient(
                    cx, frontY + T.dp(4), Math.max(1f, rx * 0.92f),
                    new int[]{T.alpha(T.BLOOD, 0.44f), T.alpha(T.BLOOD, 0.14f), T.alpha(T.VOID, 0f)},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP
            ));

            outerRingPaint.setShader(new LinearGradient(
                    cx, outerOval.top, cx, outerOval.bottom,
                    new int[]{T.alpha(T.LINE, 0.24f), T.alpha(T.BLOOD, 0.62f), T.alpha(T.CRIMSON, 0.88f)},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            ));

            float rimHalf = (frontSize + T.dp(6)) * 0.5f;
            frontRimPaint.setShader(new LinearGradient(
                    0f, -rimHalf, 0f, rimHalf,
                    new int[]{T.EMBER, T.CRIMSON, T.BLOOD},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));

            liftBeamPaint.setShader(new LinearGradient(
                    cx, liftBeamRect.top, cx, liftBeamRect.bottom,
                    new int[]{T.alpha(T.CRIMSON, 0f), T.alpha(T.CRIMSON, 0.38f)},
                    null,
                    Shader.TileMode.CLAMP
            ));
        }

        void onAppsChanged(int keepIdx) {
            stopAnim();
            int n = apps.size();
            pos = n == 0 ? 0f : wrapPos(keepIdx, n);
            lastTickIdx = n == 0 ? -1 : keepIdx;
            liftY = 0f;
            liftArmed = false;
            liftReturning = false;
            invalidate();
        }

        int nearestIndex() {
            int n = apps.size();
            if (n == 0) return -1;
            return mod(Math.round(pos), n);
        }

        void jumpToIndex(int targetIdx, long durationMs, boolean quietTicks) {
            liftY = 0f;
            liftArmed = false;
            liftReturning = false;
            int n = apps.size();
            if (n <= 1) {
                pos = 0f;
                syncFrontLabels(nearestIndex());
                invalidate();
                return;
            }
            float delta = wrapSigned(targetIdx - pos, n);
            if (Math.abs(delta) < 0.001f) {
                pos = wrapPos(targetIdx, n);
                animKind = ANIM_NONE;
                syncFrontLabels(targetIdx);
                invalidate();
                return;
            }
            // Cap ultra-long jump spin distance so high-speed jumps stay velvety and readable
            if (Math.abs(delta) > 14f) {
                float sign = delta > 0f ? 1f : -1f;
                tweenStart = wrapPos(targetIdx - sign * 14f, n);
                tweenDelta = sign * 14f;
            } else {
                tweenStart = pos;
                tweenDelta = delta;
            }
            tweenStartNs = System.nanoTime();
            tweenDurNs = durationMs * 1_000_000L;
            suppressTicks = quietTicks;
            animKind = ANIM_TWEEN;
            lastFrameNs = 0L;
            scheduleNextFrame();
        }

        private void startSnap(float velIconsPerSec) {
            int n = apps.size();
            if (n <= 1) {
                pos = 0f;
                animKind = ANIM_NONE;
                invalidate();
                return;
            }
            suppressTicks = false;
            if (Math.abs(velIconsPerSec) < 1.1f) {
                int target = Math.round(pos);
                float delta = target - pos;
                if (Math.abs(delta) < 0.002f) {
                    pos = wrapPos(target, n);
                    animKind = ANIM_NONE;
                    checkIndexTick(true);
                    invalidate();
                    return;
                }
                tweenStart = pos;
                tweenDelta = delta;
                tweenStartNs = System.nanoTime();
                tweenDurNs = 200L * 1_000_000L;
                animKind = ANIM_TWEEN;
            } else {
                float projected = pos + velIconsPerSec / FRICTION_K;
                float target = Math.round(projected);
                coastTarget = target;
                coastRemain = target - pos;
                animKind = ANIM_COAST;
            }
            lastFrameNs = 0L;
            scheduleNextFrame();
        }

        private void startLiftReturn() {
            if (Math.abs(liftY) < 0.5f) {
                liftY = 0f;
                liftReturning = false;
                invalidate();
                return;
            }
            liftStartY = liftY;
            liftAnimStartNs = System.nanoTime();
            liftReturning = true;
            lastFrameNs = 0L;
            scheduleNextFrame();
        }

        private void scheduleNextFrame() {
            if (!framePosted) {
                framePosted = true;
                Choreographer.getInstance().postFrameCallback(frameCb);
            }
        }

        private void stopAnim() {
            animKind = ANIM_NONE;
            liftReturning = false;
            suppressTicks = false;
            lastFrameNs = 0L;
            if (framePosted) {
                Choreographer.getInstance().removeFrameCallback(frameCb);
                framePosted = false;
            }
        }

        void stopAndClean() {
            stopAnim();
            removeCallbacks(longPressTask);
            if (vt != null) {
                vt.recycle();
                vt = null;
            }
            touchMode = MODE_NONE;
            liftY = 0f;
            liftArmed = false;
            int n = apps.size();
            if (n > 0) pos = wrapPos(Math.round(pos), n);
        }

        private void checkIndexTick(boolean allowHaptic) {
            int cur = nearestIndex();
            if (cur != lastTickIdx) {
                lastTickIdx = cur;
                syncFrontLabels(cur);
                if (allowHaptic) {
                    long now = System.currentTimeMillis();
                    if (now - lastTickMs >= 18L) {
                        lastTickMs = now;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                }
            }
        }

        private int hitTest(float x, float y) {
            float minR = T.dp(24);
            for (int k = drawnCount - 1; k >= 0; k--) {
                float half = Math.max(slotSize[k] * 0.54f, minR);
                float dx = x - slotX[k];
                float dy = y - slotY[k];
                if (Math.abs(dx) <= half && Math.abs(dy) <= half) {
                    return slotIdx[k];
                }
            }
            return -1;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int n = apps.size();
            if (n == 0) return false;

            int action = e.getActionMasked();
            float x = e.getX();
            float y = e.getY();

            if (action == MotionEvent.ACTION_DOWN) {
                stoppedCoastOnDown = (animKind == ANIM_COAST && Math.abs(coastRemain) > 0.25f);
                stopAnim();
                liftY = 0f;
                liftArmed = false;
                touchMode = MODE_NONE;
                longPressed = false;
                downX = x;
                downY = y;
                lastX = x;

                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);

                removeCallbacks(longPressTask);
                if (!stoppedCoastOnDown && hitTest(x, y) == nearestIndex()) {
                    postDelayed(longPressTask, ViewConfiguration.getLongPressTimeout());
                }
                return true;
            }

            if (vt != null) vt.addMovement(e);

            if (action == MotionEvent.ACTION_MOVE) {
                if (longPressed) return true;
                float totalDx = x - downX;
                float totalDy = y - downY;

                if (touchMode == MODE_NONE) {
                    float distSq = totalDx * totalDx + totalDy * totalDy;
                    if (distSq > touchSlop * touchSlop) {
                        removeCallbacks(longPressTask);
                        if (totalDy < 0f && -totalDy > Math.abs(totalDx) * 1.35f) {
                            touchMode = MODE_LIFT;
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            // Settle onto nearest integer when pulling up to launch
                            pos = wrapPos(Math.round(pos), n);
                            checkIndexTick(false);
                        } else if (Math.abs(totalDx) >= Math.abs(totalDy) * 0.65f) {
                            touchMode = MODE_SPIN;
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                }

                if (touchMode == MODE_SPIN && n > 1) {
                    float dx = x - lastX;
                    pos = wrapPos(pos - dx / slotDragPx, n);
                    checkIndexTick(true);
                    invalidate();
                } else if (touchMode == MODE_LIFT) {
                    float raw = Math.min(0f, totalDy);
                    // Gentle rubber-band past 100 dp
                    float maxPull = T.dp(112);
                    if (-raw > maxPull) {
                        float extra = -raw - maxPull;
                        liftY = -(maxPull + extra * 0.25f);
                    } else {
                        liftY = raw;
                    }
                    boolean nowArmed = -liftY >= liftThresholdPx;
                    if (nowArmed && !liftArmed) {
                        liftArmed = true;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (!nowArmed && liftArmed) {
                        liftArmed = false;
                    }
                    invalidate();
                }

                lastX = x;
                return true;
            }

            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                removeCallbacks(longPressTask);
                float vx = 0f;
                float vy = 0f;
                if (vt != null) {
                    vt.computeCurrentVelocity(1000, maxFlingVel);
                    vx = vt.getXVelocity();
                    vy = vt.getYVelocity();
                    vt.recycle();
                    vt = null;
                }

                if (action == MotionEvent.ACTION_CANCEL || longPressed) {
                    touchMode = MODE_NONE;
                    startSnap(0f);
                    startLiftReturn();
                    return true;
                }

                if (touchMode == MODE_LIFT) {
                    touchMode = MODE_NONE;
                    if (liftArmed || vy < -T.dp(560)) {
                        T.tick(this);
                        launchFront();
                    }
                    liftArmed = false;
                    startLiftReturn();
                } else if (touchMode == MODE_SPIN) {
                    touchMode = MODE_NONE;
                    float velIcons = clamp(-vx / slotDragPx, -40f, 40f);
                    startSnap(velIcons);
                } else {
                    // Clean tap (if catching a fast spin, snap cleanly instead of launching)
                    int hit = stoppedCoastOnDown ? -1 : hitTest(x, y);
                    stoppedCoastOnDown = false;
                    if (hit != -1) {
                        int front = nearestIndex();
                        if (hit == front && Math.abs(wrapSigned(hit - pos, n)) < 0.35f) {
                            T.tick(this);
                            launchFront();
                        } else {
                            jumpToIndex(hit, 260L, false);
                        }
                    } else {
                        startSnap(0f);
                    }
                }
                return true;
            }

            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (getWidth() <= 0 || getHeight() <= 0) return;

            // 1. Subtle crimson ambient glow under the front of the ring
            canvas.drawCircle(cx, frontY + T.dp(4), rx * 0.92f, glowPaint);

            // 2. 3D elliptical Holocron orbital tracks
            canvas.drawOval(outerOval, outerRingPaint);
            canvas.drawOval(innerOval, innerRingPaint);

            // 3. Rotating etched dial ticks around the outer track
            int n = apps.size();
            int ringSlots = n > 0 && n <= RING_SLOTS ? n : RING_SLOTS;
            float stepAngle = TWO_PI / Math.max(1, ringSlots);
            float dialOffset = -pos * stepAngle;
            float orx = outerOval.width() * 0.5f;
            float ory = outerOval.height() * 0.5f;
            float ocx = outerOval.centerX();
            float ocy = outerOval.centerY();

            for (int t = 0; t < 36; t++) {
                float a = dialOffset + t * (TWO_PI / 36f);
                float sa = (float) Math.sin(a);
                float ca = (float) Math.cos(a);
                float depth = (ca + 1f) * 0.5f;
                boolean major = (t % 3) == 0;
                float len = major ? 0.055f : 0.028f;
                tickPaint.setStrokeWidth(major ? Math.max(1f, T.dp(1.25f)) : Math.max(1f, T.dp(0.8f)));
                tickPaint.setColor(major
                        ? T.alpha(T.CRIMSON, 0.16f + 0.50f * depth)
                        : T.alpha(T.LINE, 0.18f + 0.42f * depth));
                float x1 = ocx + orx * sa;
                float y1 = ocy + ory * ca;
                float x2 = ocx + orx * (1f - len) * sa;
                float y2 = ocy + ory * (1f - len) * ca;
                canvas.drawLine(x1, y1, x2, y2, tickPaint);
            }

            // 4. Empty state if apps haven't loaded yet
            if (n == 0) {
                drawnCount = 0;
                canvas.drawText("No apps yet", cx, cy + T.dp(6), emptyTextPaint);
                return;
            }

            // 5. Flick-up crimson launch trail when lifting the front icon
            if (liftY < -1f) {
                float ratio = clamp(-liftY / liftThresholdPx, 0f, 1f);
                liftBeamPaint.setAlpha(Math.round(255f * ratio));
                canvas.drawRect(liftBeamRect.left, frontY + liftY, liftBeamRect.right, frontY, liftBeamPaint);
            }

            // 6. Front snap detent chevron below the active slot
            float chevY = frontY + frontSize * 0.5f + T.dp(11);
            float chevW = T.dp(6);
            float chevH = T.dp(3.5f);
            chevronPaint.setColor(liftArmed ? T.EMBER : T.CRIMSON);
            canvas.drawLine(cx - chevW, chevY + chevH, cx, chevY, chevronPaint);
            canvas.drawLine(cx, chevY, cx + chevW, chevY + chevH, chevronPaint);

            // 7. Compute visible icon slots (O(1) regardless of total app count)
            drawnCount = 0;
            int frontIdx = nearestIndex();
            if (n <= RING_SLOTS) {
                for (int i = 0; i < n; i++) {
                    float d = wrapSigned(i - pos, n);
                    addSlot(i, d, stepAngle, false, i == frontIdx);
                }
            } else {
                int center = Math.round(pos);
                float maxSpan = RING_SLOTS * 0.5f;
                for (int k = -6; k <= 6; k++) {
                    int idx = mod(center + k, n);
                    float d = wrapSigned(idx - pos, n);
                    if (Math.abs(d) < maxSpan && drawnCount < MAX_DRAWN) {
                        addSlot(idx, d, stepAngle, true, idx == frontIdx);
                    }
                }
            }

            // 8. Insertion sort back-to-front by Z (zero allocations)
            for (int i = 1; i < drawnCount; i++) {
                float kz = slotZ[i];
                int ki = slotIdx[i];
                float kx = slotX[i];
                float ky = slotY[i];
                float ks = slotSize[i];
                float kr = slotRot[i];
                float kf = slotFocus[i];
                int ka = slotAlpha[i];
                int kb = slotBackAlpha[i];
                int j = i - 1;
                while (j >= 0 && slotZ[j] > kz) {
                    slotZ[j + 1] = slotZ[j];
                    slotIdx[j + 1] = slotIdx[j];
                    slotX[j + 1] = slotX[j];
                    slotY[j + 1] = slotY[j];
                    slotSize[j + 1] = slotSize[j];
                    slotRot[j + 1] = slotRot[j];
                    slotFocus[j + 1] = slotFocus[j];
                    slotAlpha[j + 1] = slotAlpha[j];
                    slotBackAlpha[j + 1] = slotBackAlpha[j];
                    j--;
                }
                slotZ[j + 1] = kz;
                slotIdx[j + 1] = ki;
                slotX[j + 1] = kx;
                slotY[j + 1] = ky;
                slotSize[j + 1] = ks;
                slotRot[j + 1] = kr;
                slotFocus[j + 1] = kf;
                slotAlpha[j + 1] = ka;
                slotBackAlpha[j + 1] = kb;
            }

            // 9. Draw icons back-to-front
            float rimPad = T.dp(3);
            for (int k = 0; k < drawnCount; k++) {
                App app = apps.get(slotIdx[k]);
                float x = slotX[k];
                float y = slotY[k];
                float s = slotSize[k];
                float half = s * 0.5f;
                float rot = slotRot[k];
                float focus = slotFocus[k];
                int alpha = slotAlpha[k];
                int backAlpha = slotBackAlpha[k];

                canvas.save();
                canvas.translate(x, y);
                if (rot != 0f) canvas.rotate(rot);

                // Subtle crimson 3D top-lit rim around the active front icon
                if (focus > 0.02f) {
                    float rh = half + rimPad;
                    rimRectF.set(-rh, -rh, rh, rh);
                    frontRimPaint.setAlpha(Math.round(230f * focus));
                    float rad = rh * 0.48f;
                    canvas.drawRoundRect(rimRectF, rad, rad, frontRimPaint);
                }

                // Opaque dark VOID backing slightly inset inside the squircle so darker back icons
                // blend cleanly into darkness without farther icons bleeding through
                float inset = s * 0.035f;
                iconRectF.set(-half + inset, -half + inset, half - inset, half - inset);
                float backRad = (s - inset * 2f) * 0.24f;
                backPlatePaint.setAlpha(backAlpha);
                canvas.drawRoundRect(iconRectF, backRad, backRad, backPlatePaint);

                Drawable icon = app.icon;
                if (icon != null) {
                    int hInt = Math.round(half);
                    icon.copyBounds(savedBounds);
                    icon.setBounds(-hInt, -hInt, hInt, hInt);
                    icon.setAlpha(alpha);
                    icon.draw(canvas);
                    // Restore shared drawable state immediately so other views are unaffected
                    icon.setAlpha(255);
                    icon.setBounds(savedBounds);
                } else {
                    float pRad = s * 0.24f;
                    iconRectF.set(-half, -half, half, half);
                    placeholderFill.setAlpha(alpha);
                    placeholderStroke.setAlpha(alpha);
                    canvas.drawRoundRect(iconRectF, pRad, pRad, placeholderFill);
                    canvas.drawRoundRect(iconRectF, pRad, pRad, placeholderStroke);
                    charBuf[0] = firstChar(app.label);
                    placeholderText.setTextSize(s * 0.38f);
                    placeholderText.setAlpha(alpha);
                    float textY = -(placeholderText.descent() + placeholderText.ascent()) * 0.5f;
                    canvas.drawText(charBuf, 0, 1, 0f, textY, placeholderText);
                }

                canvas.restore();
            }
        }

        private void addSlot(int idx, float d, float stepAngle, boolean fadeBackEdge, boolean isFront) {
            float theta = d * stepAngle;
            float sinT = (float) Math.sin(theta);
            float cosT = (float) Math.cos(theta);
            float depth = (cosT + 1f) * 0.5f; // 1.0 front, 0.0 back

            // Smooth front-focus curve (1 at d=0, 0 for |d|>=1)
            float rawFocus = clamp(1f - Math.abs(d), 0f, 1f);
            float focus = rawFocus * rawFocus * (3f - 2f * rawFocus);

            // Perspective projection with a gentle fan curve
            float persp = 2.5f / (2.5f - cosT); // 1.67 front, 1.0 side, 0.71 back
            float baseScale = (persp / 1.6667f); // 1.0 front, 0.60 side, 0.43 back
            float size = frontSize * (0.34f + 0.48f * baseScale + 0.18f * focus);

            float x = cx + rx * sinT * (0.78f + 0.22f * depth);
            float y = cy + ry * cosT * (0.86f + 0.14f * depth);

            // Lift front icon smoothly during upward flick-to-launch
            if (isFront && liftY < 0f) {
                y += liftY;
                float liftBoost = clamp(-liftY / liftThresholdPx, 0f, 1f);
                size *= (1f + 0.07f * liftBoost);
            }

            // Fan-like tilt: side icons fan gently outward, front stays upright
            float rot = sinT * 14f * (0.35f + 0.65f * depth);

            // Edge fade for rings with > RING_SLOTS apps so icons emerge silently from the dark back
            float edgeFade = 1f;
            if (fadeBackEdge) {
                float ad = Math.abs(d);
                if (ad > 5.2f) {
                    float ef = clamp((6.5f - ad) / 1.3f, 0f, 1f);
                    edgeFade = ef * ef * (3f - 2f * ef);
                }
            }

            // Front is 100% bright; icons grow steadily darker toward the back
            float bright = (0.22f + 0.58f * depth * depth + 0.20f * focus) * edgeFade;
            int alpha = Math.round(clamp(bright, 0f, 1f) * 255f);
            int backAlpha = Math.round(clamp(edgeFade, 0f, 1f) * 255f);

            int k = drawnCount++;
            slotIdx[k] = idx;
            slotZ[k] = cosT + (isFront && liftY < 0f ? 0.1f : 0f);
            slotX[k] = x;
            slotY[k] = y;
            slotSize[k] = size;
            slotRot[k] = rot;
            slotFocus[k] = focus * edgeFade;
            slotAlpha[k] = alpha;
            slotBackAlpha[k] = backAlpha;
        }

        private char firstChar(String label) {
            if (label == null) return '?';
            int len = label.length();
            for (int i = 0; i < len; i++) {
                char ch = label.charAt(i);
                if (!Character.isWhitespace(ch)) return Character.toUpperCase(ch);
            }
            return '?';
        }
    }

    /** Right-edge A-Z jump strip with 48 dp touch target and zero per-frame allocations. */
    private final class IndexStrip extends View {
        private final Paint railFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint railStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activeDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF railRect = new RectF();

        private final float baseTextPx;
        private int activeLetter = -1;
        private int touchLetter = -1;
        private boolean scrubbing;

        IndexStrip(Context c) {
            super(c);
            railFill.setStyle(Paint.Style.FILL);
            railFill.setColor(T.alpha(T.CARD, 0.88f));

            railStroke.setStyle(Paint.Style.STROKE);
            railStroke.setStrokeWidth(Math.max(1f, T.dp(1f)));
            railStroke.setColor(T.LINE);

            activeDot.setStyle(Paint.Style.FILL);
            activeDot.setColor(T.CRIMSON);

            baseTextPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 11f, c.getResources().getDisplayMetrics());
            textPaint.setTypeface(T.body());
            textPaint.setTextSize(baseTextPx);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setActiveLetter(int slot) {
            if (activeLetter != slot) {
                activeLetter = slot;
                invalidate();
            }
        }

        void hideLoupeImmediate() {
            scrubbing = false;
            touchLetter = -1;
            loupeView.animate().cancel();
            loupeView.setAlpha(0f);
            loupeView.setScaleX(0.84f);
            loupeView.setScaleY(0.84f);
            loupeView.setVisibility(INVISIBLE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float railW = T.dp(24);
            float rightPad = T.dp(8);
            railRect.set(w - rightPad - railW, T.dp(4), w - rightPad, h - T.dp(4));
            float step = Math.max(1f, (railRect.height() - T.dp(16)) / 27f);
            textPaint.setTextSize(Math.min(baseTextPx, step * 0.82f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (railRect.height() <= 0f) return;

            float rad = railRect.width() * 0.5f;
            canvas.drawRoundRect(railRect, rad, rad, railFill);
            canvas.drawRoundRect(railRect, rad, rad, railStroke);

            float padV = T.dp(8);
            float usableH = Math.max(1f, railRect.height() - padV * 2f);
            float step = usableH / 27f;
            float cx = railRect.centerX();
            float textOffset = -(textPaint.descent() + textPaint.ascent()) * 0.5f;
            float dotR = Math.min(railRect.width() * 0.38f, step * 0.44f);
            int highlight = scrubbing ? touchLetter : activeLetter;

            for (int i = 0; i < 27; i++) {
                float cy = railRect.top + padV + (i + 0.5f) * step;
                boolean isSel = (i == highlight);
                boolean hasApps = letterIndex[i] != -1;
                if (isSel) {
                    canvas.drawCircle(cx, cy, dotR, activeDot);
                    textPaint.setColor(T.INK);
                } else {
                    textPaint.setColor(hasApps ? T.DIM : T.alpha(T.DIM, 0.35f));
                }
                canvas.drawText(LETTERS[i], cx, cy + textOffset, textPaint);
            }
        }

        private int letterForY(float y) {
            float padV = T.dp(8);
            float usableH = Math.max(1f, railRect.height() - padV * 2f);
            int slot = (int) (((y - (railRect.top + padV)) / usableH) * 27f);
            return slot < 0 ? 0 : (slot > 26 ? 26 : slot);
        }

        private void showLoupeAt(int slot) {
            float padV = T.dp(8);
            float usableH = Math.max(1f, railRect.height() - padV * 2f);
            float step = usableH / 27f;
            float lh = loupeView.getHeight() > 0 ? loupeView.getHeight() : T.dp(56);
            float letterCenterY = getTop() + railRect.top + padV + (slot + 0.5f) * step;
            float lo = host.insetTop() + T.dp(68);
            float hi = Math.max(lo, Holocron.this.getHeight() - host.insetBottom() - lh - T.dp(16));
            float targetY = clamp(letterCenterY - lh * 0.5f, lo, hi);
            loupeView.setText(LETTERS[slot]);
            loupeView.setTranslationY(targetY);
            if (loupeView.getVisibility() != VISIBLE) {
                loupeView.setVisibility(VISIBLE);
                loupeView.animate().cancel();
                loupeView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setDuration(180).setInterpolator(T.OUT).start();
            }
        }

        private void hideLoupe() {
            loupeView.animate().cancel();
            loupeView.animate().alpha(0f).scaleX(0.84f).scaleY(0.84f)
                    .setDuration(200).setInterpolator(T.OUT)
                    .withEndAction(() -> loupeView.setVisibility(INVISIBLE))
                    .start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (apps.size() == 0) return false;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                scrubbing = true;
                int slot = letterForY(e.getY());
                touchLetter = slot;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                showLoupeAt(slot);
                jumpToLetter(slot, false);
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE && scrubbing) {
                int slot = letterForY(e.getY());
                if (slot != touchLetter) {
                    touchLetter = slot;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    showLoupeAt(slot);
                    jumpToLetter(slot, true);
                    invalidate();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                scrubbing = false;
                touchLetter = -1;
                hideLoupe();
                invalidate();
                return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
