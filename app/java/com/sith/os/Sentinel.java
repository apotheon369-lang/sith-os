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
    /** Store key: our top bar over Android's in every app. */
    static final String BAR = "barEverywhere";
    static boolean on() { return live != null; }
    private static final int RED = 0xFFE0122F; // a warning: red in every theme
    private static final long FORGET = 4 * 60_000;
    private static Sentinel live;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable forget = this::hide;
    private View frame, strip; private TextView pill; private Store store;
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
        registerReceiver(dark, new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF));
        android.content.IntentFilter f = new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF);
        f.addAction(android.content.Intent.ACTION_SCREEN_ON); f.addAction(android.content.Intent.ACTION_USER_PRESENT); registerReceiver(face, f);
        store = new Store(this); store.onChange(changed); bar();
    }
    // Our top bar in every app. Never over the lock screen, and never over the stop button.
    private final Runnable bar = this::bar, forged = () -> { T.init(this); unbar(); bar(); };
    private final android.content.BroadcastReceiver face = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, android.content.Intent i) { if (android.content.Intent.ACTION_SCREEN_OFF.equals(i.getAction())) unbar(); else { bar(); main.postDelayed(bar, 500); } }
    };
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener changed = (p, k) -> {
        if (BAR.equals(k)) main.post(bar);
        else if (k != null && (k.equals(Forge.THEME) || java.util.Arrays.asList(Forge.SLOTS).contains(k))) { main.removeCallbacks(forged); main.postDelayed(forged, 600); }
    };
    private void bar() {
        android.app.KeyguardManager lock = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean want = android.os.Build.VERSION.SDK_INT >= 30 && live == this && store != null && store.get(BAR, true) && frame == null
            && (lock == null || !lock.isKeyguardLocked()) && (power == null || power.isInteractive());
        if (!want) { unbar(); return; }
        if (strip != null) return;
        int keep = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, barHeight(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, keep, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT; p.setFitInsetsTypes(0); p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; p.setTitle("SithTopBar");
        View v = TopBar.over(this);
        try { ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(v, p); strip = v; } catch (RuntimeException e) { android.util.Log.w("SithOS", "top bar", e); }
    }
    private void unbar() {
        if (strip == null) return; View v = strip; strip = null;
        try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeViewImmediate(v); } catch (RuntimeException e) { android.util.Log.w("SithOS", "top bar", e); }
    }
    /** As tall as Android's own bar, so nothing of an app is covered. */
    private int barHeight() {
        int h = 0;
        try { h = ((WindowManager) getSystemService(WINDOW_SERVICE)).getMaximumWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top; }
        catch (RuntimeException e) { /* the resource below */ }
        if (h <= 0) { int id = getResources().getIdentifier("status_bar_height", "dimen", "android"); if (id != 0) h = getResources().getDimensionPixelSize(id); }
        return h > 0 ? h : T.dp(28);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); if (strip != null) { unbar(); main.post(bar); } }
    /** The screen went dark: the lock face waits under it. During a call the ear turns the screen off, so not then. */
    private final android.content.BroadcastReceiver dark = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, android.content.Intent i) {
            if (!new Store(c).get(LockActivity.ON, false)) return;
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && am.getMode() != android.media.AudioManager.MODE_NORMAL) return;
            try { startActivity(new android.content.Intent(c, LockActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION)); }
            catch (RuntimeException e) { android.util.Log.w("SithOS", "lock face", e); }
        }
    };
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        if (live == this) live = null; hide(); unbar(); main.removeCallbacksAndMessages(null); if (store != null) store.off(changed);
        try { unregisterReceiver(face); } catch (IllegalArgumentException e) { /* never connected */ }
        try { unregisterReceiver(dark); } catch (IllegalArgumentException e) { /* never connected */ }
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
            unbar();
            int keep = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            WindowManager.LayoutParams f = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                keep | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            if (android.os.Build.VERSION.SDK_INT >= 30) f.setFitInsetsTypes(0);
            if (android.os.Build.VERSION.SDK_INT >= 28) f.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            frame = new Frame(this); wm.addView(frame, f);
            pill = T.text(this, "", 14, 0xFFFFFFFF); pill.setPadding(T.dp(16), T.dp(9), T.dp(16), T.dp(9)); pill.setBackground(T.round(0xFFC80D28, 20, 0)); pill.setMaxLines(1);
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
        main.post(bar);
    }
    /** A crimson glow along the screen's edges. */
    private static final class Frame extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Frame(Context c) { super(c); p.setStyle(Paint.Style.STROKE); }
        @Override protected void onDraw(Canvas k) {
            float r = T.dp(34);
            for (int i = 0; i < 6; i++) {
                float w = T.dp(3 + i * 3);
                p.setStrokeWidth(w); p.setColor(T.alpha(RED, i == 0 ? .95f : .13f));
                k.drawRoundRect(w / 2, w / 2, getWidth() - w / 2, getHeight() - w / 2, r, r, p);
            }
        }
    }
}
