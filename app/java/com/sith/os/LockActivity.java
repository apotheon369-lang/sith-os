package com.sith.os;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/** The lock screen's face. It lies over Android's own lock and opens nothing itself: swiping up asks Android to unlock,
 *  and Android checks the code or fingerprint. The app never sees, asks for or keeps the code. */
public class LockActivity extends Activity {
    static final String ON = "lockFace";
    private Face face; private TextView time, date, power, hint; private LinearLayout alerts; private View body;
    private final Runnable alertsChanged = this::alerts;
    private final BroadcastReceiver ticks = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) leave(); else update(); }
    };
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); T.init(this);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true); else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0); getWindow().getDecorView().setBackgroundColor(T.VOID);
        FrameLayout root = new FrameLayout(this);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        face = new Face(this); root.addView(face, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL); body = col;
        time = T.heading(this, "", 62); date = T.text(this, "", 17, T.INK); power = T.text(this, "", 14, T.DIM);
        FrameLayout ring = new FrameLayout(this); LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL); mid.setGravity(Gravity.CENTER);
        time.setMaxLines(1); time.setAutoSizeTextTypeUniformWithConfiguration(28, 62, 2, android.util.TypedValue.COMPLEX_UNIT_SP); time.setGravity(Gravity.CENTER);
        mid.addView(time, new LinearLayout.LayoutParams(T.dp(230), T.dp(80))); date.setGravity(Gravity.CENTER); power.setGravity(Gravity.CENTER); mid.addView(date, new LinearLayout.LayoutParams(-1, -2)); LinearLayout.LayoutParams pw = new LinearLayout.LayoutParams(-1, -2); pw.topMargin = T.dp(10); mid.addView(power, pw);
        ring.addView(mid, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, T.dp(300)); rp.topMargin = T.dp(96); col.addView(ring, rp);
        alerts = new LinearLayout(this); alerts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2); al.setMargins(T.dp(24), T.dp(36), T.dp(24), 0); col.addView(alerts, al);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        hint = T.text(this, "Swipe up to open", 15, T.INK); hint.setGravity(Gravity.CENTER); hint.setOnClickListener(v -> open());
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, T.dp(56), Gravity.BOTTOM); hp.bottomMargin = T.dp(40); root.addView(hint, hp);
        root.setOnTouchListener(new View.OnTouchListener() {
            private float y;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) y = e.getRawY();
                float up = Math.max(0, y - e.getRawY()), part = Math.min(1, up / T.dp(220));
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { body.setTranslationY(-up * .5f); body.setAlpha(1 - part * .8f); hint.setAlpha(1 - part); }
                else if (e.getActionMasked() == MotionEvent.ACTION_UP && part > .45f) { T.tick(v); open(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) settle();
                return true;
            }
        });
        setContentView(root);
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK); f.addAction(Intent.ACTION_TIME_CHANGED); f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED); f.addAction(Intent.ACTION_USER_PRESENT); registerReceiver(ticks, f);
    }
    @Override protected void onStart() { super.onStart(); NoticeService.watch(alertsChanged); settle(); update(); alerts(); }
    @Override protected void onStop() { NoticeService.unwatch(alertsChanged); super.onStop(); }
    @Override protected void onDestroy() { unregisterReceiver(ticks); super.onDestroy(); }
    @Override public void onBackPressed() { open(); }
    private void settle() { body.animate().translationY(0).alpha(1).setDuration(240).setInterpolator(T.OUT).start(); hint.animate().alpha(1).setDuration(240).start(); }
    private void leave() { finish(); overridePendingTransition(0, android.R.anim.fade_out); }
    private void open() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km == null || !km.isKeyguardLocked()) { leave(); return; }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { leave(); }
            @Override public void onDismissCancelled() { settle(); }
            @Override public void onDismissError() { leave(); } // Android's own screen is right behind
        });
    }
    private void update() {
        Date now = new Date();
        time.setText(DateFormat.format(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm", now)); date.setText(DateFormat.format("EEEE, MMMM d", now));
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE); int p = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        power.setText(p + "%" + (bm.isCharging() ? ", charging" : ""));
        Calendar c = Calendar.getInstance(); face.set(c.get(Calendar.MINUTE), p / 100f);
    }
    /** Which apps have something, never what it says: anyone can look at a locked phone. */
    private void alerts() {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (NoticeService.Entry e : NoticeService.snapshot()) if (!e.ongoing && !e.groupSummary) { Integer o = n.get(e.pkg); n.put(e.pkg, o == null ? 1 : o + 1); }
        alerts.removeAllViews(); int shown = 0;
        for (Map.Entry<String, Integer> e : n.entrySet()) {
            if (shown++ == 4) break;
            String label; PackageManager pm = getPackageManager();
            try { label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(e.getKey(), 0))); } catch (PackageManager.NameNotFoundException x) { continue; }
            TextView t = T.text(this, label + (e.getValue() > 1 ? "  ·  " + e.getValue() : ""), 15, T.INK);
            t.setPadding(T.dp(20), T.dp(14), T.dp(20), T.dp(14)); t.setBackground(T.plate(20)); t.setMaxLines(1);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = T.dp(8); alerts.addView(t, lp);
        }
    }
    /** A dying star: the minutes burn round the clock, the battery glows under them. */
    private static final class Face extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int minute; private float charge; private float cx, cy, r;
        Face(Context c) { super(c); p.setStrokeCap(Paint.Cap.ROUND); }
        void set(int m, float c) { if (m != minute || c != charge) { minute = m; charge = c; invalidate(); } }
        @Override protected void onSizeChanged(int w, int h, int a, int b) {
            cx = w / 2f; cy = T.dp(96 + 150); r = T.dp(146);
            glow.setShader(new RadialGradient(cx, cy, r * 2.1f, new int[]{0, 0, T.alpha(T.CRIMSON, .42f), T.alpha(T.BLOOD, .18f), 0}, new float[]{0, .44f, .48f, .62f, 1}, Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas k) {
            k.drawRect(0, 0, getWidth(), getHeight(), glow);
            p.setStyle(Paint.Style.FILL); p.setColor(T.VOID); k.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 60; i++) {
                boolean big = i % 5 == 0; p.setStrokeWidth(T.dp(big ? 3 : 1.5f)); p.setColor(i <= minute ? T.CRIMSON : T.LINE);
                k.save(); k.rotate(i * 6, cx, cy); k.drawLine(cx, cy - r + T.dp(6), cx, cy - r + T.dp(big ? 18 : 12), p); k.restore();
            }
            p.setStrokeWidth(T.dp(2)); p.setColor(T.EMBER); float q = r - T.dp(26); k.drawArc(cx - q, cy - q, cx + q, cy + q, 90 - 180 * charge / 2, 180 * charge / 2 * 2, false, p);
        }
    }
}
