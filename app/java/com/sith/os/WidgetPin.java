package com.sith.os;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.pm.LauncherApps;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Another app's "Add to home screen" button for a widget ends here. Nothing is added without a tap on Add. */
public final class WidgetPin extends Activity {
    private boolean busy;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); T.init(this); final LauncherApps.PinItemRequest r;
        try { r = getSystemService(LauncherApps.class).getPinItemRequest(getIntent()); } catch (RuntimeException e) { finish(); return; }
        final AppWidgetProviderInfo i = r != null && r.isValid() && r.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET ? r.getAppWidgetProviderInfo(this) : null;
        if (i == null) { finish(); return; }
        final int size = WidgetKit.size(i, getResources().getDisplayMetrics().density); CharSequence app;
        try { app = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(i.provider.getPackageName(), 0)); } catch (android.content.pm.PackageManager.NameNotFoundException e) { app = i.provider.getPackageName(); }
        FrameLayout back = new FrameLayout(this); back.setBackgroundColor(T.alpha(T.VOID, .72f)); back.setOnClickListener(v -> finish());
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(T.plate(26)); card.setPadding(T.dp(20), T.dp(20), T.dp(20), T.dp(20)); card.setClickable(true);
        card.addView(T.heading(this, "Add to home?", 20));
        TextView what = T.text(this, i.loadLabel(getPackageManager()) + " from " + app + ", " + WidgetGrid.NAMES[size].toLowerCase(java.util.Locale.ROOT), 14, T.DIM); what.setPadding(0, T.dp(10), 0, T.dp(18)); card.addView(what);
        LinearLayout row = new LinearLayout(this);
        TextView no = button("Cancel", false), yes = button("Add", true);
        T.tap(no, this::finish);
        T.tap(yes, () -> {
            if (busy) return; busy = true;
            WidgetAsk.start(this, i, size, new WidgetAsk.Done() {
                @Override public void ready(int id) {
                    boolean ok; try { Bundle o = new Bundle(); o.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id); ok = r.accept(o); } catch (RuntimeException e) { ok = false; }
                    if (ok) WidgetKit.queue(new Store(WidgetPin.this), id, null, size); else WidgetKit.forget(WidgetPin.this, id);
                    Toast.makeText(WidgetPin.this, ok ? "Added to your home screen" : "That request has expired. Try again", Toast.LENGTH_SHORT).show(); finish();
                }
                @Override public void failed(String why) { busy = false; if (!why.isEmpty()) Toast.makeText(WidgetPin.this, why, Toast.LENGTH_LONG).show(); }
            });
        });
        row.addView(no, new LinearLayout.LayoutParams(0, T.dp(48), 1)); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, T.dp(48), 1); q.leftMargin = T.dp(10); row.addView(yes, q); card.addView(row);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER); p.setMargins(T.dp(24), 0, T.dp(24), 0); back.addView(card, p); setContentView(back);
    }
    private TextView button(String s, boolean hot) { TextView t = T.text(this, s, 15, T.INK); t.setGravity(Gravity.CENTER); t.setBackground(hot ? T.hot(24) : T.round(T.RAISED, 24, T.LINE)); return t; }
}
