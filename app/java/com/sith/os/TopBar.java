package com.sith.os;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The clock, notices, signal and battery in the theme's own colors. Android's bar can't be restyled, so on our
 *  screens it is hidden and this stands there. Wherever Android shows its own again (a split, a dialog), this steps aside. */
final class TopBar extends View {
    private static final String TAG = "sith-top";
    private static final float EXTRA = 8, LEAST = 28, SIDE = 17, ICON = 18, GAP = 6;
    private static final int MOST = 8;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Puts the bar on an activity's window. Safe to call again. Needs Android 11. */
    static void wear(final Activity a) {
        if (Build.VERSION.SDK_INT < 30 || a == null) return;
        final ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null || TAG.equals(content.getTag())) return;
        content.setTag(TAG);
        final TopBar bar = new TopBar(a); bar.setVisibility(GONE);
        Window w = a.getWindow();
        WindowManager.LayoutParams lp = w.getAttributes(); lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; w.setAttributes(lp);
        content.setOnApplyWindowInsetsListener((v, in) -> bar.insets(a, in));
        hide(a, true);
        // posted: this can run while the window is still handing out its views
        content.post(() -> { content.addView(bar, new FrameLayout.LayoutParams(-1, Math.max(1, bar.tall))); content.requestApplyInsets(); });
    }
    private static void hide(Activity a, boolean hide) {
        WindowInsetsController k = a.getWindow().getInsetsController(); if (k == null) return;
        // Not the transient kind: Android slides those over ours without telling us, and both show at once
        k.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_DEFAULT);
        if (hide) k.hide(WindowInsets.Type.statusBars()); else k.show(WindowInsets.Type.statusBars());
    }

    private boolean over;
    /** The same bar for a window of its own above Android's, in every app. It steps aside whenever Android's bar is
     *  hidden: full screen video, games, and our own screens, which wear theirs. */
    static View over(Context c) {
        final TopBar bar = new TopBar(c); bar.over = true;
        FrameLayout strip = new FrameLayout(c); strip.addView(bar, new FrameLayout.LayoutParams(-1, -1));
        strip.setOnApplyWindowInsetsListener((v, in) -> {
            bar.holes(in.getDisplayCutout()); bar.setVisibility(in.isVisible(WindowInsets.Type.statusBars()) ? VISIBLE : GONE);
            bar.arrange(); return in;
        });
        return strip;
    }
    private void holes(DisplayCutout cut) {
        left = cut == null ? 0 : cut.getSafeInsetLeft(); right = cut == null ? 0 : cut.getSafeInsetRight(); holeL = holeR = 0;
        if (cut != null) { Rect r = cut.getBoundingRectTop(); if (!r.isEmpty()) { holeL = r.left; holeR = r.right; } }
    }

    private Boolean split; private int tall, left, right, holeL, holeR;
    /** Tells the views below that the bar is there, and a little taller than Android's. */
    private WindowInsets insets(final Activity a, WindowInsets in) {
        final boolean multi = a.isInMultiWindowMode();
        if (split == null || split != multi) { split = multi; post(() -> hide(a, !multi)); }
        if (multi) { setVisibility(GONE); return in; }
        int bars = WindowInsets.Type.statusBars(); DisplayCutout cut = in.getDisplayCutout();
        int base = Math.max(in.getInsetsIgnoringVisibility(bars).top, cut == null ? 0 : cut.getSafeInsetTop());
        int h = Math.max(base, T.dp(LEAST)) + T.dp(EXTRA);
        holes(cut);
        setVisibility(VISIBLE); guest(a, in.isVisible(bars));
        if (h != tall) { tall = h; ViewGroup.LayoutParams p = getLayoutParams(); if (p != null) { p.height = h; setLayoutParams(p); } }
        arrange(); Insets top = Insets.of(0, h, 0, 0);
        return new WindowInsets.Builder(in).setInsets(bars, top).setInsetsIgnoringVisibility(bars, top).build();
    }

    /** Android's own bar is up after a swipe: only our background stays under it, until it is sent away again. */
    private boolean bare; private Runnable away;
    private void guest(final Activity a, boolean here) {
        if (bare != here) { bare = here; invalidate(); }
        if (away == null) away = () -> { if (bare && hasWindowFocus() && !a.isInMultiWindowMode()) hide(a, true); };
        removeCallbacks(away); if (here) postDelayed(away, 1500);
    }
    /** Back from the pulled down shade or a dialog. */
    @Override public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (away == null) return; removeCallbacks(away); if (on && bare) postDelayed(away, 400);
    }

    // What it shows
    String clock = "", net = "", more = ""; int bars = -1, wifi = -1, charge = 100; boolean plugged, quiet, buzz, flying;
    private String chargeText = "100";
    private List<Bitmap> icons = new ArrayList<>(); private int iconGen;

    // How it looks; all made in arrange, nothing while drawing
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG), pour = new Paint(Paint.ANTI_ALIAS_FLAG), back = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), off = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cell = new RectF(), full = new RectF(); private final RectF[] fan = {new RectF(), new RectF(), new RectF()};
    private final Path bolt = new Path(), bell = new Path(), plane = new Path();
    private float clockX, clockSize, iconX, moreX, netX, barsX, wifiX, bellX, planeX, mid; private int shown;

    TopBar(Context c) {
        super(c); setWillNotDraw(false); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        ink.setTypeface(T.title()); bold(ink, .075f); num.setTypeface(T.title()); num.setTextAlign(Paint.Align.CENTER); num.setColor(T.INK); bold(num, .03f);
        line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); edge.setStyle(Paint.Style.FILL); off.setColor(T.alpha(T.DIM, .38f));
    }
    /** Thicker strokes than the font has, the same for any font chosen in the Forge. */
    private static void bold(Paint p, float part) { p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(part); }
    private static void size(Paint p, float px, float part) { p.setTextSize(px); p.setStrokeWidth(px * part); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { arrange(); }

    void arrange() {
        int w = getWidth(), h = getHeight(); if (w == 0 || h == 0) return;
        mid = h * .5f; float d = T.dp(100) / 100f, u = 11 * d;
        int hi = Forge.mix(T.EMBER, T.INK, .5f), lo = Forge.mix(T.CRIMSON, T.EMBER, .08f);
        Shader blade = new LinearGradient(0, mid - u, 0, mid + u, new int[]{hi, T.EMBER, lo}, new float[]{0, .42f, 1}, Shader.TileMode.CLAMP);
        ink.setShader(blade); pour.setShader(blade); line.setShader(blade);
        fill.setShader(new LinearGradient(0, mid - u, 0, mid + u, T.CRIMSON, T.BLOOD, Shader.TileMode.CLAMP));
        back.setShader(new LinearGradient(0, 0, 0, h, T.alpha(Forge.mix(T.VOID, T.BLOOD, .10f), over ? 1 : .96f), T.alpha(Forge.mix(T.VOID, T.BLOOD, .42f), over ? 1 : .86f), Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(0, 0, w, 0, new int[]{T.CRIMSON, T.EMBER, T.alpha(T.CRIMSON, .25f), T.EMBER, T.CRIMSON}, new float[]{0, .2f, .5f, .8f, 1}, Shader.TileMode.CLAMP));
        // the camera sits in the middle; without one the bar still leaves the middle free
        float hl = holeL > 0 ? holeL : w / 2f, hr = holeR > 0 ? holeR : w / 2f, gap = GAP * d;
        hl -= gap; hr += gap;

        // right side, from the edge in
        float x = w - right - SIDE * d, bw = 38 * d, bh = 20 * d;
        x -= 3 * d; cell.set(x - bw, mid - bh / 2, x, mid + bh / 2);
        size(num, 13.5f * d, .03f); chargeText = String.valueOf(charge);
        float room = bw - (plugged ? 13 * d : 6 * d), tw = num.measureText(chargeText); if (tw > room) size(num, 13.5f * d * room / tw, .03f);
        bolt.reset(); float bx = cell.right - 7.5f * d; bolt.moveTo(bx + 1.5f * d, mid - 6 * d); bolt.lineTo(bx - 3.5f * d, mid + 1 * d); bolt.lineTo(bx, mid + 1 * d); bolt.lineTo(bx - 1.5f * d, mid + 6 * d); bolt.lineTo(bx + 3.5f * d, mid - 1 * d); bolt.lineTo(bx, mid - 1 * d); bolt.close();
        x = cell.left - gap - d;
        netX = barsX = wifiX = bellX = planeX = -1;
        if (flying) { x -= 17 * d; planeX = x; plane(plane, x + 8.5f * d, d); x -= gap; }
        else { x -= 19 * d; barsX = x; x -= 4 * d; }
        size(ink, 15 * d, .075f);
        if (!flying && !net.isEmpty()) { float n = ink.measureText(net); if (x - n > hr) { x -= n; netX = x; x -= gap; } }
        if (wifi >= 0 && x - 20 * d > hr) { x -= 20 * d; wifiX = x; float cx = x + 10 * d, cy = mid + 7 * d; for (int i = 0; i < 3; i++) { float r = (5 + 5 * i) * d; fan[i].set(cx - r, cy - r, cx + r, cy + r); } x -= gap; }
        if (quiet && x - 19 * d > hr) { x -= 19 * d; bellX = x; bell(bell, x + 8.5f * d, d); }

        // left side, from the edge out
        x = left + SIDE * d; clockX = x; clockSize = 21 * d; size(ink, clockSize, .075f);
        float most = (hl - x) * .62f, cw = ink.measureText(clock); if (cw > most) { clockSize *= most / cw; cw = most; }
        x += cw + gap + 3 * d; iconX = x;
        float step = (ICON + GAP) * d, space = hl - x; int fit = Math.max(0, (int) ((space + gap) / step)); shown = Math.min(icons.size(), fit); more = "";
        if (shown < icons.size()) {
            size(ink, 12 * d, .075f);
            while (shown > 0 && shown * step + ink.measureText("+" + (icons.size() - shown)) > space) shown--;
            if (shown * step + ink.measureText("+" + (icons.size() - shown)) <= space) more = "+" + (icons.size() - shown);
        }
        moreX = iconX + shown * step;
        setContentDescription(clock + ", battery " + charge + " percent" + (plugged ? ", charging" : "") + (net.isEmpty() || flying ? "" : ", " + net) + (wifi >= 0 ? ", Wi-Fi" : "") + (icons.isEmpty() ? "" : ", " + icons.size() + " apps with notices"));
        invalidate();
    }
    private void plane(Path p, float x, float d) {
        p.reset(); p.moveTo(x, mid - 9 * d); p.lineTo(x + 1.8f * d, mid - 6 * d); p.lineTo(x + 1.8f * d, mid - 2 * d); p.lineTo(x + 8.5f * d, mid + 3 * d); p.lineTo(x + 8.5f * d, mid + 5 * d); p.lineTo(x + 1.8f * d, mid + 3 * d); p.lineTo(x + 1.5f * d, mid + 6.5f * d); p.lineTo(x + 4 * d, mid + 9 * d);
        p.lineTo(x - 4 * d, mid + 9 * d); p.lineTo(x - 1.5f * d, mid + 6.5f * d); p.lineTo(x - 1.8f * d, mid + 3 * d); p.lineTo(x - 8.5f * d, mid + 5 * d); p.lineTo(x - 8.5f * d, mid + 3 * d); p.lineTo(x - 1.8f * d, mid - 2 * d); p.lineTo(x - 1.8f * d, mid - 6 * d); p.close();
    }
    private void bell(Path p, float x, float d) {
        p.reset(); p.moveTo(x - 7 * d, mid + 4.5f * d); p.lineTo(x - 5 * d, mid + 2 * d); p.lineTo(x - 5 * d, mid - 2 * d); p.cubicTo(x - 5 * d, mid - 9.5f * d, x + 5 * d, mid - 9.5f * d, x + 5 * d, mid - 2 * d);
        p.lineTo(x + 5 * d, mid + 2 * d); p.lineTo(x + 7 * d, mid + 4.5f * d); p.close(); p.moveTo(x - 2.5f * d, mid + 6 * d); p.lineTo(x + 2.5f * d, mid + 6 * d); p.lineTo(x, mid + 8.5f * d); p.close();
    }

    @Override protected void onDraw(Canvas k) {
        float d = T.dp(100) / 100f, w = getWidth(), h = getHeight();
        k.drawRect(0, 0, w, h, back); k.drawRect(0, h - 2 * d, w, h, edge);
        if (bare) return;
        size(ink, clockSize, .075f); k.drawText(clock, clockX, mid + clockSize * .36f, ink);
        for (int i = 0; i < shown; i++) k.drawBitmap(icons.get(i), iconX + i * (ICON + GAP) * d, mid - ICON * d / 2, pour);
        if (!more.isEmpty()) { size(ink, 12 * d, .075f); k.drawText(more, moreX, mid + 12 * d * .36f, ink); }

        if (bellX >= 0) { ink.setStrokeWidth(d); k.drawPath(bell, ink); line.setStrokeWidth(2.2f * d); if (buzz) { k.drawLine(bellX, mid - 5 * d, bellX, mid + d, line); k.drawLine(bellX + 17 * d, mid - 5 * d, bellX + 17 * d, mid + d, line); } else k.drawLine(bellX + d, mid - 8 * d, bellX + 16 * d, mid + 8 * d, line); }
        if (wifiX >= 0) {
            line.setStrokeWidth(3 * d); off.setStyle(Paint.Style.STROKE); off.setStrokeWidth(3 * d); off.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 3; i++) k.drawArc(fan[i], 225, 90, false, i < wifi ? line : off);
            ink.setStrokeWidth(.5f * d); k.drawCircle(wifiX + 10 * d, mid + 6.5f * d, 2 * d, ink); off.setStyle(Paint.Style.FILL);
        }
        if (netX >= 0) { size(ink, 15 * d, .075f); k.drawText(net, netX, mid + 15 * d * .36f, ink); }
        if (barsX >= 0) { ink.setStrokeWidth(.3f * d); for (int i = 0; i < 4; i++) { float l = barsX + i * 5 * d; k.drawRoundRect(l, mid + 8 * d - (5 + i * 3.7f) * d, l + 3.8f * d, mid + 8 * d, 1.2f * d, 1.2f * d, i < bars ? ink : off); } }
        if (planeX >= 0) { ink.setStrokeWidth(.5f * d); k.drawPath(plane, ink); }

        float r = 6.5f * d; k.drawRoundRect(cell, r, r, off);
        k.save(); k.clipRect(cell.left, cell.top, cell.left + cell.width() * charge / 100f, cell.bottom); k.drawRoundRect(cell, r, r, fill); k.restore();
        line.setStrokeWidth(1.8f * d); k.drawRoundRect(cell, r, r, line); ink.setStrokeWidth(.3f * d); k.drawRoundRect(cell.right + 1.5f * d, mid - 4 * d, cell.right + 4 * d, mid + 4 * d, 1.2f * d, 1.2f * d, ink);
        k.drawText(chargeText, cell.centerX() - (plugged ? 4.5f * d : 0), mid + num.getTextSize() * .36f, num);
        if (plugged) { num.setStrokeWidth(.4f * d); k.drawPath(bolt, num); num.setStrokeWidth(num.getTextSize() * .03f); }
    }

    // Where it comes from; only while the window can be seen
    private boolean listening; private Object signal, kind; private TelephonyManager tel; private ConnectivityManager conn;
    private final Runnable notices = this::notices;
    private final BroadcastReceiver ticks = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { read(i); arrange(); } };
    private final ConnectivityManager.NetworkCallback link = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) { wifi(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? reach(c) : -1); }
        @Override public void onLost(Network n) { wifi(-1); }
    };
    private static int reach(NetworkCapabilities c) {
        int s = Build.VERSION.SDK_INT >= 29 ? c.getSignalStrength() : 0;
        return s >= 0 || s < -200 ? 3 : s >= -62 ? 3 : s >= -73 ? 2 : s >= -84 ? 1 : 0;
    }
    private void wifi(int n) { if (n != wifi) { wifi = n; arrange(); } }

    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); listen(v == VISIBLE); }
    @Override protected void onDetachedFromWindow() { listen(false); super.onDetachedFromWindow(); }

    private void listen(boolean on) {
        if (on == listening) return; listening = on; Context c = getContext();
        if (!on) {
            try { c.unregisterReceiver(ticks); } catch (IllegalArgumentException ignored) {}
            NoticeService.unwatch(notices);
            try { if (conn != null) conn.unregisterNetworkCallback(link); } catch (RuntimeException ignored) {}
            if (Build.VERSION.SDK_INT >= 31 && tel != null) { Phone.end(tel, signal); Phone.end(tel, kind); } signal = kind = null; return;
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK); f.addAction(Intent.ACTION_TIME_CHANGED); f.addAction(Intent.ACTION_TIMEZONE_CHANGED); f.addAction(Intent.ACTION_BATTERY_CHANGED); f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION); f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        Intent now = c.registerReceiver(ticks, f); if (now != null) read(now); read(new Intent());
        try { Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); if (b != null) read(b); } catch (RuntimeException ignored) {}
        wifi = -1; conn = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        try { if (conn != null) conn.registerDefaultNetworkCallback(link, MAIN); } catch (RuntimeException ignored) {}
        if (Build.VERSION.SDK_INT >= 31) {
            tel = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            if (tel != null) { int sub = SubscriptionManager.getDefaultDataSubscriptionId(); if (sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID) tel = tel.createForSubscriptionId(sub); signal = Phone.start(tel, new Phone.Strength(this)); kind = Phone.start(tel, new Phone.Kind(this)); }
        }
        NoticeService.watch(notices); notices(); arrange();
    }
    private void read(Intent i) {
        Context c = getContext(); clock = DateFormat.format(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", new Date()).toString();
        if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
            int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (l >= 0 && s > 0) charge = Math.max(0, Math.min(100, l * 100 / s)); plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE); int m = am == null ? AudioManager.RINGER_MODE_NORMAL : am.getRingerMode();
        quiet = m != AudioManager.RINGER_MODE_NORMAL; buzz = m == AudioManager.RINGER_MODE_VIBRATE;
        flying = Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    }
    /** One icon for each app, newest first; what only runs in the background comes last. */
    private void notices() {
        final int gen = ++iconGen; final Context c = getContext().getApplicationContext(); final int px = T.dp(ICON); final List<NoticeService.Entry> all = new ArrayList<>(NoticeService.snapshot());
        IO.execute(() -> {
            all.sort((a, b) -> a.ongoing != b.ongoing ? (a.ongoing ? 1 : -1) : Long.compare(b.when, a.when));
            Map<String, Bitmap> got = new LinkedHashMap<>();
            for (NoticeService.Entry e : all) {
                if (e.secret || got.containsKey(e.pkg)) continue;
                Bitmap b = got.size() < MOST ? mask(c, e.sbn.getNotification().getSmallIcon(), px) : null;
                if (b == null && got.size() < MOST) continue;
                got.put(e.pkg, b);
            }
            final List<Bitmap> l = new ArrayList<>(got.values());
            MAIN.post(() -> { if (gen == iconGen) { icons = l; arrange(); } });
        });
    }
    /** The icon's shape alone, so the gradient can be poured into it. */
    private static Bitmap mask(Context c, Icon i, int px) {
        try {
            Drawable d = i == null ? null : i.loadDrawable(c); if (d == null) return null;
            Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); d = d.mutate(); d.setTint(Color.WHITE);
            int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight()); float s = px / (float) Math.max(w, h); int dw = Math.round(w * s), dh = Math.round(h * s);
            d.setBounds((px - dw) / 2, (px - dh) / 2, (px + dw) / 2, (px + dh) / 2); d.draw(new Canvas(b)); return b.extractAlpha();
        } catch (RuntimeException | OutOfMemoryError e) { return null; }
    }

    /** Signal and network kind, Android 12 and later; kept apart so older ones never load it. */
    private static final class Phone {
        static Object start(TelephonyManager t, TelephonyCallback k) { try { t.registerTelephonyCallback(MAIN::post, k); return k; } catch (RuntimeException e) { return null; } }
        static void end(TelephonyManager t, Object k) { if (k != null) try { t.unregisterTelephonyCallback((TelephonyCallback) k); } catch (RuntimeException ignored) {} }
        static final class Strength extends TelephonyCallback implements TelephonyCallback.SignalStrengthsListener {
            private final TopBar b; Strength(TopBar b) { this.b = b; }
            @Override public void onSignalStrengthsChanged(SignalStrength s) { int n = s.getLevel(); if (n != b.bars) { b.bars = n; b.arrange(); } }
        }
        static final class Kind extends TelephonyCallback implements TelephonyCallback.DisplayInfoListener {
            private final TopBar b; Kind(TopBar b) { this.b = b; }
            @Override public void onDisplayInfoChanged(TelephonyDisplayInfo i) { String n = name(i.getNetworkType(), i.getOverrideNetworkType()); if (!n.equals(b.net)) { b.net = n; b.arrange(); } }
        }
        private static String name(int t, int o) {
            if (o == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED) return "5G+";
            if (o == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA || t == TelephonyManager.NETWORK_TYPE_NR) return "5G";
            switch (t) {
                case TelephonyManager.NETWORK_TYPE_LTE: return o == 0 ? "4G" : "4G+";
                case TelephonyManager.NETWORK_TYPE_UMTS: case TelephonyManager.NETWORK_TYPE_HSDPA: case TelephonyManager.NETWORK_TYPE_HSUPA: case TelephonyManager.NETWORK_TYPE_HSPA: case TelephonyManager.NETWORK_TYPE_HSPAP: case TelephonyManager.NETWORK_TYPE_TD_SCDMA: return "3G";
                case TelephonyManager.NETWORK_TYPE_GPRS: case TelephonyManager.NETWORK_TYPE_EDGE: case TelephonyManager.NETWORK_TYPE_GSM: return "2G";
                default: return "";
            }
        }
    }
}
