package com.sith.os;

import android.accessibilityservice.AccessibilityButtonController;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;
import android.widget.Toast;

/** Shows on top of everything while Claude drives the phone, and lets its owner stop that with the accessibility
 *  shortcut or a tap on the pill. It asks for no events and can't read the screen. */
public class Sentinel extends AccessibilityService {
    /** Settings.Global key the Linux side checks before every tap: 1 = hands off. */
    static final String PAUSE = "sith_claude_paused";
    private static final long FORGET = 4 * 60_000;
    private static Sentinel live;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable forget = this::hide;
    private View frame; private TextView pill;
    private AccessibilityButtonController.AccessibilityButtonCallback button;

    /** Shows the sign with this text; null hides it. False when the service is off. */
    static boolean sign(String text) {
        if (live == null) return false;
        if (text == null || text.isEmpty()) live.hide(); else live.show(text);
        return true;
    }
    @Override protected void onServiceConnected() {
        live = this; T.init(this);
        button = new AccessibilityButtonController.AccessibilityButtonCallback() {
            @Override public void onClicked(AccessibilityButtonController c) { flip(); }
        };
        getAccessibilityButtonController().registerAccessibilityButtonCallback(button);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        hide(); if (live == this) live = null;
        if (button != null) getAccessibilityButtonController().unregisterAccessibilityButtonCallback(button);
        super.onDestroy();
    }
    private void flip() {
        boolean pause = Settings.Global.getInt(getContentResolver(), PAUSE, 0) == 0;
        try { Settings.Global.putInt(getContentResolver(), PAUSE, pause ? 1 : 0); }
        catch (SecurityException e) { Toast.makeText(this, "Sith OS needs its permission from Linux first", Toast.LENGTH_LONG).show(); return; }
        if (pause) hide();
        Toast.makeText(this, pause ? "Claude is stopped. Press again to allow it" : "Claude may tap again", Toast.LENGTH_LONG).show();
    }
    private void show(String text) {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (frame == null) {
            int keep = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            WindowManager.LayoutParams f = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                keep | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            if (android.os.Build.VERSION.SDK_INT >= 30) f.setFitInsetsTypes(0);
            if (android.os.Build.VERSION.SDK_INT >= 28) f.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            frame = new Frame(this); wm.addView(frame, f);
            pill = T.text(this, "", 14, 0xFFFFFFFF); pill.setPadding(T.dp(16), T.dp(9), T.dp(16), T.dp(9)); pill.setBackground(T.hot(20)); pill.setMaxLines(1);
            pill.setOnClickListener(v -> flip());
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, keep, PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; p.y = T.dp(4);
            wm.addView(pill, p);
        }
        pill.setText("❗ " + text + "  ·  tap to stop");
        pill.setContentDescription(text + ". Tap to stop Claude");
        main.removeCallbacks(forget); main.postDelayed(forget, FORGET);
    }
    private void hide() {
        main.removeCallbacks(forget);
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (frame != null) { wm.removeView(frame); frame = null; }
        if (pill != null) { wm.removeView(pill); pill = null; }
    }
    /** A crimson glow along the screen's edges. */
    private static final class Frame extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Frame(Context c) { super(c); p.setStyle(Paint.Style.STROKE); }
        @Override protected void onDraw(Canvas k) {
            float r = T.dp(34);
            for (int i = 0; i < 6; i++) {
                float w = T.dp(3 + i * 3);
                p.setStrokeWidth(w); p.setColor(T.alpha(T.CRIMSON, i == 0 ? .95f : .13f));
                k.drawRoundRect(w / 2, w / 2, getWidth() - w / 2, getHeight() - w / 2, r, r, p);
            }
        }
    }
}
