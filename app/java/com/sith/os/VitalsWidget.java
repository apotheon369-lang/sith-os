package com.sith.os;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/** Square raised plate showing battery ring, charging state, RAM, and storage usage. */
final class VitalsWidget extends FrameLayout implements Live {
    private static final long POLL_MS = 10_000L;
    private static final double GIB = 1024.0 * 1024.0 * 1024.0;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "sith-vitals");
            t.setDaemon(true);
            return t;
        }
    });

    private final Context appCtx;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RingView ring;
    private final TextView pctView;
    private final TextView stateView;
    private final TextView ramVal;
    private final TextView storageVal;
    private final BarView ramBar;
    private final BarView storageBar;

    private boolean shown;
    private boolean receiverRegistered;
    private int sessionGen;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            applyBattery(intent);
        }
    };

    private final Runnable pollTask = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            refreshVitalsAsync();
            main.postDelayed(this, POLL_MS);
        }
    };

    VitalsWidget(Context c, Host h) {
        super(c);
        this.appCtx = c.getApplicationContext();
        this.host = h;

        setBackground(T.plate(26));
        setClipToOutline(true);
        setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12));
        setContentDescription("Battery, RAM, and storage. Tap to open battery settings.");

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top section: thick 3D crimson battery ring with percent and charging state inside.
        FrameLayout ringBox = new FrameLayout(c);
        LinearLayout.LayoutParams ringBoxLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, 0, 1f);
        ringBoxLp.bottomMargin = T.dp(8);
        root.addView(ringBox, ringBoxLp);

        ring = new RingView(c);
        ringBox.addView(ring, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout centerLabels = new LinearLayout(c);
        centerLabels.setOrientation(LinearLayout.VERTICAL);
        centerLabels.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams centerLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        centerLp.gravity = Gravity.CENTER;
        ringBox.addView(centerLabels, centerLp);

        pctView = T.text(c, "--%", 18, T.INK);
        pctView.setTypeface(T.body(), Typeface.BOLD);
        pctView.setSingleLine(true);
        centerLabels.addView(pctView);

        stateView = T.text(c, "Battery", 11, T.DIM);
        stateView.setSingleLine(true);
        LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stateLp.topMargin = T.dp(2);
        centerLabels.addView(stateView, stateLp);

        // Bottom section: RAM and storage thin bars with numbers.
        ramVal = T.text(c, "-- / -- GB", 12, T.INK);
        ramBar = new BarView(c);
        root.addView(buildMeterRow(c, "RAM", ramVal, ramBar, 0));

        storageVal = T.text(c, "-- / -- GB", 12, T.INK);
        storageBar = new BarView(c);
        root.addView(buildMeterRow(c, "Storage", storageVal, storageBar, T.dp(8)));

        T.tap(this, this::openBatterySettings);
    }

    private LinearLayout buildMeterRow(Context c, String label, TextView valView, BarView bar, int topMargin) {
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blockLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blockLp.topMargin = topMargin;
        block.setLayoutParams(blockLp);

        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        block.addView(header, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView name = T.text(c, label, 12, T.DIM);
        name.setSingleLine(true);
        header.addView(name, new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        valView.setSingleLine(true);
        valView.setEllipsize(TextUtils.TruncateAt.END);
        valView.setGravity(Gravity.END);
        LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f);
        valLp.leftMargin = T.dp(8);
        header.addView(valView, valLp);

        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, T.dp(6));
        barLp.topMargin = T.dp(4);
        block.addView(bar, barLp);

        return block;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wMode = MeasureSpec.getMode(widthMeasureSpec);
        int wSize = MeasureSpec.getSize(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);
        int hSize = MeasureSpec.getSize(heightMeasureSpec);

        if (wMode == MeasureSpec.EXACTLY && hMode != MeasureSpec.EXACTLY) {
            int side = (hMode == MeasureSpec.AT_MOST) ? Math.min(wSize, hSize) : wSize;
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
        } else if (hMode == MeasureSpec.EXACTLY && wMode != MeasureSpec.EXACTLY) {
            int side = (wMode == MeasureSpec.AT_MOST) ? Math.min(wSize, hSize) : hSize;
            super.onMeasure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY), heightMeasureSpec);
        } else if (wMode == MeasureSpec.AT_MOST && hMode == MeasureSpec.UNSPECIFIED) {
            int side = wSize;
            super.onMeasure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    @Override
    public void onShow() {
        if (shown) return;
        shown = true;
        sessionGen++;

        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        try {
            Intent sticky;
            if (Build.VERSION.SDK_INT >= 33) {
                sticky = appCtx.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                sticky = appCtx.registerReceiver(batteryReceiver, filter);
            }
            receiverRegistered = true;
            if (sticky != null) applyBattery(sticky);
        } catch (Exception ignored) {
            receiverRegistered = false;
        }

        refreshVitalsAsync();
        main.removeCallbacks(pollTask);
        main.postDelayed(pollTask, POLL_MS);
    }

    @Override
    public void onHide() {
        if (!shown) return;
        shown = false;
        sessionGen++;
        main.removeCallbacksAndMessages(null);
        if (receiverRegistered) {
            receiverRegistered = false;
            try {
                appCtx.unregisterReceiver(batteryReceiver);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onApps() {
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        onHide();
    }

    private void openBatterySettings() {
        if (host != null) {
            host.start(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
        }
    }

    private void applyBattery(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

        int pct = (level >= 0 && scale > 0) ? Math.max(0, Math.min(100, (level * 100) / scale)) : -1;
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL;

        if (pct >= 0) {
            pctView.setText(pct + "%");
            ring.setProgress(pct / 100f, charging || full);
        } else {
            pctView.setText("--%");
            ring.setProgress(0f, false);
        }

        if (charging) {
            stateView.setText("Charging");
            stateView.setTextColor(T.GREEN);
        } else if (full) {
            stateView.setText("Full");
            stateView.setTextColor(T.GREEN);
        } else {
            stateView.setText("Battery");
            stateView.setTextColor(T.DIM);
        }
    }

    private void refreshVitalsAsync() {
        final int gen = sessionGen;
        IO.execute(new Runnable() {
            @Override public void run() {
                long ramUsed = -1L, ramTotal = -1L;
                try {
                    ActivityManager am = (ActivityManager) appCtx.getSystemService(Context.ACTIVITY_SERVICE);
                    if (am != null) {
                        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                        am.getMemoryInfo(mi);
                        ramTotal = mi.totalMem;
                        ramUsed = Math.max(0L, mi.totalMem - mi.availMem);
                    }
                } catch (Exception ignored) {
                }

                long stUsed = -1L, stTotal = -1L;
                try {
                    StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
                    stTotal = sf.getTotalBytes();
                    stUsed = Math.max(0L, stTotal - sf.getAvailableBytes());
                } catch (Exception ignored) {
                }

                final long fRamUsed = ramUsed, fRamTotal = ramTotal;
                final long fStUsed = stUsed, fStTotal = stTotal;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!shown || gen != sessionGen) return;
                        applyMeter(ramVal, ramBar, fRamUsed, fRamTotal, true);
                        applyMeter(storageVal, storageBar, fStUsed, fStTotal, false);
                    }
                });
            }
        });
    }

    private static void applyMeter(TextView label, BarView bar, long used, long total, boolean decimal) {
        if (total <= 0L || used < 0L) {
            label.setText("-- / -- GB");
            bar.setFraction(0f);
            return;
        }
        double u = used / GIB;
        double t = total / GIB;
        if (decimal || t < 10.0) {
            label.setText(String.format(Locale.US, "%.1f / %.1f GB", u, t));
        } else {
            label.setText(String.format(Locale.US, "%.0f / %.0f GB", u, t));
        }
        bar.setFraction((float) Math.max(0.0, Math.min(1.0, (double) used / (double) total)));
    }

    /** Thick 3D crimson battery ring with recessed groove and top specular highlight. */
    private static final class RingView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF arcRect = new RectF();
        private final RectF shadowRect = new RectF();
        private final RectF hiRect = new RectF();

        private float cx, cy, radius, strokeW;
        private float progress;
        private boolean powered;
        private Shader crimsonShader;
        private Shader poweredShader;

        RingView(Context c) {
            super(c);
            trackPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(1f, T.dp(1)));
            rimPaint.setColor(T.alpha(T.LINE, 0.75f));

            shadowPaint.setStyle(Paint.Style.STROKE);
            shadowPaint.setStrokeCap(Paint.Cap.ROUND);
            shadowPaint.setColor(T.alpha(T.VOID, 0.8f));

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);

            hiPaint.setStyle(Paint.Style.STROKE);
            hiPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setProgress(float fraction, boolean powered) {
            float clamped = Math.max(0f, Math.min(1f, fraction));
            if (clamped == this.progress && powered == this.powered) return;
            this.progress = clamped;
            this.powered = powered;
            arcPaint.setShader(powered ? poweredShader : crimsonShader);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            int size = Math.min(w, h);
            if (size <= 0) return;

            strokeW = Math.max(T.dp(7), Math.min(T.dp(18), size * 0.13f));
            float inset = strokeW * 0.5f + T.dp(2);
            radius = Math.max(1f, size * 0.5f - inset);
            cx = w * 0.5f;
            cy = h * 0.5f;

            arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
            float drop = T.dp(2);
            shadowRect.set(arcRect.left, arcRect.top + drop, arcRect.right, arcRect.bottom + drop);
            float lift = T.dp(1);
            hiRect.set(arcRect.left, arcRect.top - lift, arcRect.right, arcRect.bottom - lift);

            trackPaint.setStrokeWidth(strokeW);
            trackPaint.setShader(new LinearGradient(
                    cx, cy - radius - strokeW * 0.5f,
                    cx, cy + radius + strokeW * 0.5f,
                    new int[]{T.VOID, T.CARD, T.RAISED},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));

            shadowPaint.setStrokeWidth(strokeW);

            arcPaint.setStrokeWidth(strokeW);
            crimsonShader = new LinearGradient(
                    cx, cy - radius - strokeW * 0.5f,
                    cx, cy + radius + strokeW * 0.5f,
                    new int[]{T.EMBER, T.CRIMSON, T.BLOOD},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP);
            poweredShader = new LinearGradient(
                    cx, cy - radius - strokeW * 0.5f,
                    cx, cy + radius + strokeW * 0.5f,
                    new int[]{T.EMBER, T.EMBER, T.CRIMSON},
                    new float[]{0f, 0.35f, 1f},
                    Shader.TileMode.CLAMP);
            arcPaint.setShader(powered ? poweredShader : crimsonShader);

            hiPaint.setStrokeWidth(Math.max(1.5f, strokeW * 0.24f));
            hiPaint.setShader(new LinearGradient(
                    cx, cy - radius - strokeW * 0.5f,
                    cx, cy + radius * 0.25f,
                    T.alpha(T.INK, 0.32f),
                    T.alpha(T.INK, 0f),
                    Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (radius <= 1f) return;

            // Recessed channel + crisp outer/inner rims.
            canvas.drawCircle(cx, cy, radius, trackPaint);
            canvas.drawCircle(cx, cy, radius + strokeW * 0.5f, rimPaint);
            float innerR = radius - strokeW * 0.5f;
            if (innerR > 1f) {
                canvas.drawCircle(cx, cy, innerR, rimPaint);
            }

            if (progress > 0f) {
                float sweep = Math.max(4f, 360f * progress);
                canvas.drawArc(shadowRect, -90f, sweep, false, shadowPaint);
                canvas.drawArc(arcRect, -90f, sweep, false, arcPaint);
                canvas.drawArc(hiRect, -90f, sweep, false, hiPaint);
            }
        }
    }

    /** Thin pill-shaped usage bar with recessed track and 3D crimson fill. */
    private static final class BarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private float corner;
        private float fraction;

        BarView(Context c) {
            super(c);
            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(T.VOID);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1f, T.dp(1)));
            borderPaint.setColor(T.alpha(T.LINE, 0.8f));

            fillPaint.setStyle(Paint.Style.FILL);
        }

        void setFraction(float f) {
            float clamped = Math.max(0f, Math.min(1f, f));
            if (clamped == this.fraction) return;
            this.fraction = clamped;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float halfStroke = borderPaint.getStrokeWidth() * 0.5f;
            trackRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
            corner = h * 0.5f;
            fillPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{T.EMBER, T.CRIMSON, T.BLOOD},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (trackRect.width() <= 0f || trackRect.height() <= 0f) return;
            canvas.drawRoundRect(trackRect, corner, corner, trackPaint);
            canvas.drawRoundRect(trackRect, corner, corner, borderPaint);

            if (fraction > 0f) {
                float w = getWidth();
                float h = getHeight();
                float fillW = Math.max(h, w * fraction);
                if (fillW > w) fillW = w;
                fillRect.set(0f, 0f, fillW, h);
                canvas.drawRoundRect(fillRect, corner, corner, fillPaint);
            }
        }
    }
}
