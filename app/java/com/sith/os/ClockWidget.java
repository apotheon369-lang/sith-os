package com.sith.os;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.provider.AlarmClock;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Square raised plate with a 3D analog Sith clock, cached face bitmap, and digital time. */
final class ClockWidget extends FrameLayout implements Live {
    private final Host host;
    private final DialView dial;
    private final TextView timeText;
    private final TextView ampmText;
    private final Calendar cal = Calendar.getInstance();

    private boolean shown;
    private int lastMinute = -1;
    private boolean last24h;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            updateTime();
            dial.invalidate();
            scheduleNext();
        }
    };

    ClockWidget(Context c, Host h) {
        super(c);
        this.host = h;

        setBackground(T.plate(26));
        setElevation(T.dp(6));
        setClipToOutline(true);
        int padH = T.dp(12), padV = T.dp(8);
        setPadding(padH, padV, padH, padV);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        dial = new DialView(c);
        LinearLayout.LayoutParams dialLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, 0, 1f);
        col.addView(dial, dialLp);

        LinearLayout digitalRow = new LinearLayout(c);
        digitalRow.setOrientation(LinearLayout.HORIZONTAL);
        digitalRow.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = T.dp(4);
        col.addView(digitalRow, rowLp);

        timeText = T.heading(c, "00:00", 18);
        timeText.setSingleLine(true);
        timeText.setLetterSpacing(0.06f);
        digitalRow.addView(timeText);

        ampmText = T.text(c, "", 11, T.DIM);
        ampmText.setSingleLine(true);
        LinearLayout.LayoutParams ampmLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        ampmLp.leftMargin = T.dp(4);
        ampmLp.bottomMargin = T.dp(1);
        digitalRow.addView(ampmText, ampmLp);

        T.tap(this, this::openAlarm);
        updateTime();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wMode = MeasureSpec.getMode(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);
        int wSize = MeasureSpec.getSize(widthMeasureSpec);
        int hSize = MeasureSpec.getSize(heightMeasureSpec);

        if (wMode == MeasureSpec.EXACTLY && hMode != MeasureSpec.EXACTLY) {
            int side = hMode == MeasureSpec.AT_MOST ? Math.min(wSize, hSize) : wSize;
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
        } else if (hMode == MeasureSpec.EXACTLY && wMode != MeasureSpec.EXACTLY) {
            int side = wMode == MeasureSpec.AT_MOST ? Math.min(wSize, hSize) : hSize;
            widthMeasureSpec = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
        } else if (wMode != MeasureSpec.EXACTLY && hMode != MeasureSpec.EXACTLY) {
            int side = T.dp(168);
            if (wMode == MeasureSpec.AT_MOST) side = Math.min(side, wSize);
            if (hMode == MeasureSpec.AT_MOST) side = Math.min(side, hSize);
            widthMeasureSpec = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override public void onShow() {
        shown = true;
        cal.setTimeZone(TimeZone.getDefault());
        updateTime();
        dial.setShowSeconds(true);
        dial.invalidate();
        scheduleNext();
    }

    @Override public void onHide() {
        shown = false;
        removeCallbacks(tick);
        dial.setShowSeconds(false);
        dial.invalidate();
    }

    @Override public void onApps() {
        // Alarm app is resolved on tap.
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        shown = false;
        removeCallbacks(tick);
        dial.setShowSeconds(false);
    }

    private void scheduleNext() {
        removeCallbacks(tick);
        long now = System.currentTimeMillis();
        long delay = 1000L - (now % 1000L);
        postDelayed(tick, delay);
    }

    private void updateTime() {
        cal.setTimeInMillis(System.currentTimeMillis());
        int h24 = cal.get(Calendar.HOUR_OF_DAY);
        int min = cal.get(Calendar.MINUTE);
        int sec = cal.get(Calendar.SECOND);

        float secDeg = sec * 6f;
        float minDeg = min * 6f + sec * 0.1f;
        float hourDeg = (h24 % 12) * 30f + min * 0.5f + sec * (0.5f / 60f);
        dial.setAngles(hourDeg, minDeg, secDeg);

        boolean is24 = DateFormat.is24HourFormat(getContext());
        int key = h24 * 60 + min;
        if (key != lastMinute || is24 != last24h) {
            lastMinute = key;
            last24h = is24;
            if (is24) {
                timeText.setText(String.format(Locale.US, "%02d:%02d", h24, min));
                ampmText.setVisibility(GONE);
                setContentDescription("Clock " + timeText.getText() + ", open alarms");
            } else {
                int h12 = h24 % 12;
                if (h12 == 0) h12 = 12;
                String suffix = h24 < 12 ? "AM" : "PM";
                timeText.setText(String.format(Locale.US, "%d:%02d", h12, min));
                ampmText.setText(suffix);
                ampmText.setVisibility(VISIBLE);
                setContentDescription("Clock " + timeText.getText() + " " + suffix + ", open alarms");
            }
        }
    }

    private void openAlarm() {
        Intent alarm = new Intent(AlarmClock.ACTION_SHOW_ALARMS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(alarm);
            return;
        } catch (ActivityNotFoundException | SecurityException ignored) {
        }

        if (host == null) return;
        List<App> apps = host.apps();
        for (int i = 0; i < apps.size(); i++) {
            App a = apps.get(i);
            String pkg = a.pkg != null ? a.pkg.toLowerCase(Locale.US) : "";
            String lbl = a.label != null ? a.label.toLowerCase(Locale.US) : "";
            if (pkg.contains("clock") || pkg.contains("alarm")
                    || lbl.contains("clock") || lbl.contains("alarm")) {
                host.launch(a, this);
                return;
            }
        }
        host.start(alarm);
    }

    /** Analog dial with pre-rendered 3D bevelled face and faceted hands. */
    private static final class DialView extends View {
        private Bitmap face;
        private int faceSize;

        private float cx, cy, r;
        private float shadowDx, shadowDy;
        private float hourDeg, minDeg, secDeg;
        private boolean showSeconds;

        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint handShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handLightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handDarkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint secPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint secGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bossRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bossCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bossSpecPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path hourFull = new Path();
        private final Path hourLeft = new Path();
        private final Path hourRight = new Path();
        private final Path minFull = new Path();
        private final Path minLeft = new Path();
        private final Path minRight = new Path();
        private final Path secPath = new Path();

        DialView(Context c) {
            super(c);
            handShadowPaint.setColor(T.alpha(T.VOID, 0.72f));
            handShadowPaint.setStyle(Paint.Style.FILL);

            handLightPaint.setColor(T.INK);
            handLightPaint.setStyle(Paint.Style.FILL);

            handDarkPaint.setColor(T.DIM);
            handDarkPaint.setStyle(Paint.Style.FILL);

            secPaint.setColor(T.CRIMSON);
            secPaint.setStyle(Paint.Style.FILL);

            secGlowPaint.setColor(T.EMBER);
            secGlowPaint.setStyle(Paint.Style.STROKE);
            secGlowPaint.setStrokeCap(Paint.Cap.ROUND);

            bossRimPaint.setColor(T.LINE);
            bossRimPaint.setStyle(Paint.Style.FILL);

            bossCorePaint.setColor(T.BLOOD);
            bossCorePaint.setStyle(Paint.Style.FILL);

            bossSpecPaint.setColor(T.alpha(T.EMBER, 0.85f));
            bossSpecPaint.setStyle(Paint.Style.FILL);
        }

        void setAngles(float hour, float min, float sec) {
            hourDeg = hour;
            minDeg = min;
            secDeg = sec;
        }

        void setShowSeconds(boolean show) {
            showSeconds = show;
            bossCorePaint.setColor(show ? T.CRIMSON : T.BLOOD);
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            cx = w * 0.5f;
            cy = h * 0.5f;
            int size = Math.min(w, h);
            if (size <= 0) {
                releaseFace();
                return;
            }
            if (size != faceSize || face == null) {
                buildFace(size);
                buildHands(size * 0.5f);
            }
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            int size = Math.min(getWidth(), getHeight());
            if (size > 0 && face == null) {
                buildFace(size);
                buildHands(size * 0.5f);
            }
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            releaseFace();
        }

        private void releaseFace() {
            if (face != null) {
                face.recycle();
                face = null;
                faceSize = 0;
            }
        }

        private void buildHands(float half) {
            r = half * 0.94f;
            shadowDx = r * 0.025f;
            shadowDy = r * 0.045f;

            // Hour blade (faceted dagger)
            float hLen = r * 0.45f;
            float hTail = r * 0.11f;
            float hHalfW = r * 0.052f;
            float hShoulder = -r * 0.09f;
            buildBlade(hourFull, hourLeft, hourRight, hLen, hTail, hHalfW, hShoulder);

            // Minute blade (longer, sleeker dagger)
            float mLen = r * 0.64f;
            float mTail = r * 0.13f;
            float mHalfW = r * 0.038f;
            float mShoulder = -r * 0.11f;
            buildBlade(minFull, minLeft, minRight, mLen, mTail, mHalfW, mShoulder);

            // Second needle with diamond counterweight
            secPath.reset();
            float sLen = r * 0.69f;
            float sTail = r * 0.18f;
            float sNeck = r * 0.014f;
            float sTip = r * 0.006f;
            float sCW = r * 0.036f;
            float sCWY = r * 0.11f;
            secPath.moveTo(0f, -sLen);
            secPath.lineTo(sTip, -sLen * 0.94f);
            secPath.lineTo(sNeck, sCWY * 0.5f);
            secPath.lineTo(sCW, sCWY);
            secPath.lineTo(0f, sTail);
            secPath.lineTo(-sCW, sCWY);
            secPath.lineTo(-sNeck, sCWY * 0.5f);
            secPath.lineTo(-sTip, -sLen * 0.94f);
            secPath.close();

            secGlowPaint.setStrokeWidth(Math.max(1f, r * 0.015f));
        }

        private static void buildBlade(Path full, Path left, Path right,
                float len, float tail, float halfW, float shoulderY) {
            full.reset();
            full.moveTo(0f, -len);
            full.lineTo(halfW, shoulderY);
            full.lineTo(halfW * 0.48f, tail);
            full.lineTo(0f, tail + halfW * 0.5f);
            full.lineTo(-halfW * 0.48f, tail);
            full.lineTo(-halfW, shoulderY);
            full.close();

            left.reset();
            left.moveTo(0f, -len);
            left.lineTo(0f, tail + halfW * 0.5f);
            left.lineTo(-halfW * 0.48f, tail);
            left.lineTo(-halfW, shoulderY);
            left.close();

            right.reset();
            right.moveTo(0f, -len);
            right.lineTo(halfW, shoulderY);
            right.lineTo(halfW * 0.48f, tail);
            right.lineTo(0f, tail + halfW * 0.5f);
            right.close();
        }

        private void buildFace(int size) {
            releaseFace();
            faceSize = size;
            face = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(face);

            float mid = size * 0.5f;
            float rad = mid * 0.94f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            // 1. Grounded dark drop shadow beneath bezel
            p.setStyle(Paint.Style.FILL);
            p.setColor(T.alpha(T.VOID, 0.85f));
            c.drawCircle(mid, mid + rad * 0.035f, rad, p);

            // 2. Outer bevel ring (lit from top, dark at bottom)
            p.setShader(new LinearGradient(
                    mid, mid - rad, mid, mid + rad,
                    new int[]{T.LINE, T.RAISED, T.CARD, T.VOID},
                    new float[]{0f, 0.28f, 0.68f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(mid, mid, rad, p);

            // 3. Top rim catch-light arc
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f, rad * 0.022f));
            p.setShader(new LinearGradient(
                    mid, mid - rad, mid, mid + rad * 0.25f,
                    new int[]{T.alpha(T.EMBER, 0.45f), T.alpha(T.LINE, 0.15f), T.alpha(T.LINE, 0f)},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(mid, mid, rad - p.getStrokeWidth() * 0.5f, p);

            // 4. Deep recessed inner bevel (inverted gradient: dark top, lit bottom)
            float bevelIn = rad * 0.855f;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(
                    mid, mid - bevelIn, mid, mid + bevelIn,
                    new int[]{T.VOID, T.CARD, T.BLOOD, T.LINE},
                    new float[]{0f, 0.42f, 0.82f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(mid, mid, bevelIn, p);

            // 5. Sunken dark dial well
            float dialR = rad * 0.775f;
            p.setShader(new RadialGradient(
                    mid, mid - dialR * 0.18f, dialR * 1.15f,
                    new int[]{T.RAISED, T.CARD, T.VOID},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(mid, mid, dialR, p);
            p.setShader(null);

            // 6. Subtle crimson inner rim & chapter ring
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, rad * 0.012f));
            p.setColor(T.alpha(T.BLOOD, 0.65f));
            c.drawCircle(mid, mid, dialR - p.getStrokeWidth() * 0.5f, p);

            p.setStrokeWidth(Math.max(1f, rad * 0.008f));
            p.setColor(T.alpha(T.LINE, 0.45f));
            c.drawCircle(mid, mid, rad * 0.54f, p);

            // 7. Minute ticks (skipping 5-minute hour positions)
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(1f, rad * 0.011f));
            p.setColor(T.alpha(T.DIM, 0.36f));
            float tickOut = rad * 0.735f;
            float tickIn = rad * 0.695f;
            for (int i = 0; i < 60; i++) {
                if (i % 5 == 0) continue;
                c.save();
                c.rotate(i * 6f, mid, mid);
                c.drawLine(mid, mid - tickOut, mid, mid - tickIn, p);
                c.restore();
            }

            // 8. Faceted diamond hour marks
            Path dLeft = new Path();
            Path dRight = new Path();
            Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
            pFill.setStyle(Paint.Style.FILL);
            Paint pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
            pEdge.setStyle(Paint.Style.STROKE);
            pEdge.setStrokeWidth(Math.max(0.8f, rad * 0.009f));
            pEdge.setColor(T.alpha(T.VOID, 0.8f));

            for (int i = 0; i < 12; i++) {
                boolean top12 = (i == 0);
                boolean cardinal = (i % 3 == 0);
                float outer = rad * (top12 ? 0.745f : (cardinal ? 0.735f : 0.725f));
                float inner = rad * (top12 ? 0.565f : (cardinal ? 0.595f : 0.635f));
                float halfW = rad * (top12 ? 0.052f : (cardinal ? 0.042f : 0.028f));
                float midY = (outer + inner) * 0.5f;

                dLeft.reset();
                dLeft.moveTo(mid, mid - outer);
                dLeft.lineTo(mid, mid - inner);
                dLeft.lineTo(mid - halfW, mid - midY);
                dLeft.close();

                dRight.reset();
                dRight.moveTo(mid, mid - outer);
                dRight.lineTo(mid + halfW, mid - midY);
                dRight.lineTo(mid, mid - inner);
                dRight.close();

                int litColor = top12 ? T.EMBER : (cardinal ? T.INK : T.DIM);
                int darkColor = top12 ? T.CRIMSON : (cardinal ? T.DIM : T.LINE);

                c.save();
                c.rotate(i * 30f, mid, mid);
                pFill.setColor(litColor);
                c.drawPath(dLeft, pFill);
                pFill.setColor(darkColor);
                c.drawPath(dRight, pFill);
                c.drawPath(dLeft, pEdge);
                c.drawPath(dRight, pEdge);
                c.restore();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            if (face == null || face.isRecycled()) return;

            canvas.drawBitmap(face, cx - faceSize * 0.5f, cy - faceSize * 0.5f, bitmapPaint);

            // Hour hand + drop shadow
            canvas.save();
            canvas.translate(cx + shadowDx, cy + shadowDy);
            canvas.rotate(hourDeg);
            canvas.drawPath(hourFull, handShadowPaint);
            canvas.restore();

            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(hourDeg);
            canvas.drawPath(hourLeft, handLightPaint);
            canvas.drawPath(hourRight, handDarkPaint);
            canvas.restore();

            // Minute hand + drop shadow
            canvas.save();
            canvas.translate(cx + shadowDx, cy + shadowDy);
            canvas.rotate(minDeg);
            canvas.drawPath(minFull, handShadowPaint);
            canvas.restore();

            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(minDeg);
            canvas.drawPath(minLeft, handLightPaint);
            canvas.drawPath(minRight, handDarkPaint);
            canvas.restore();

            // Crimson second hand (only while shown)
            if (showSeconds) {
                canvas.save();
                canvas.translate(cx + shadowDx * 0.8f, cy + shadowDy * 0.8f);
                canvas.rotate(secDeg);
                canvas.drawPath(secPath, handShadowPaint);
                canvas.restore();

                canvas.save();
                canvas.translate(cx, cy);
                canvas.rotate(secDeg);
                canvas.drawPath(secPath, secPaint);
                canvas.drawLine(0f, -r * 0.69f, 0f, -r * 0.48f, secGlowPaint);
                canvas.restore();
            }

            // 3D center pivot boss
            canvas.drawCircle(cx + shadowDx * 0.5f, cy + shadowDy * 0.5f, r * 0.068f, handShadowPaint);
            canvas.drawCircle(cx, cy, r * 0.066f, bossRimPaint);
            canvas.drawCircle(cx, cy, r * 0.044f, bossCorePaint);
            canvas.drawCircle(cx - r * 0.012f, cy - r * 0.014f, r * 0.015f, bossSpecPaint);
        }
    }
}
