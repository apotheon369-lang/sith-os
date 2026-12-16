package com.sith.os;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Every widget there is: the owner's ~/widgets files first, then each app's. A tap puts one on the home grid. */
final class WidgetPicker extends FrameLayout {
    private static final class Row { String head, title, under, card; AppWidgetProviderInfo info; int size; }
    private final Host h; private final List<Row> rows = new ArrayList<>(); private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> pics = new LruCache<>(40); private final Adapter adapter = new Adapter(); private boolean busy;

    WidgetPicker(Context c, Host h) {
        super(c); this.h = h;
        LinearLayout all = new LinearLayout(c); all.setOrientation(LinearLayout.VERTICAL); all.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), 0);
        LinearLayout top = new LinearLayout(c); top.setGravity(Gravity.CENTER_VERTICAL); top.addView(T.heading(c, "Add a widget", 24), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView x = new ImageView(c); x.setImageDrawable(new Glyph("close", T.INK)); x.setPadding(T.dp(14), T.dp(14), T.dp(14), T.dp(14)); x.setContentDescription("Close"); T.tap(x, h::dismiss); top.addView(x, new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); all.addView(top);
        ListView l = new ListView(c); l.setDivider(null); l.setSelector(new android.graphics.drawable.ColorDrawable(0)); l.setVerticalScrollBarEnabled(false); l.setClipToPadding(false); l.setPadding(0, 0, 0, h.insetBottom() + T.dp(24)); l.setAdapter(adapter);
        l.setOnItemClickListener((p, v, at, id) -> pick(rows.get(at))); all.addView(l, new LinearLayout.LayoutParams(-1, 0, 1)); addView(all, new LayoutParams(-1, -1));
        io.execute(this::load);
    }
    private static Row head(String s) { Row r = new Row(); r.head = s; return r; }
    private void load() {
        final Context c = getContext(); final PackageManager pm = c.getPackageManager(); final List<Row> l = new ArrayList<>(); l.add(head("Your own files"));
        File[] f = new File(Linux.root(c), "root/widgets").listFiles((d, n) -> n.endsWith(".json") && !n.startsWith("."));
        if (f != null) { Arrays.sort(f); for (File x : f) { Row r = new Row(); r.card = x.getName().substring(0, x.getName().length() - 5); r.title = r.card; r.under = "~/widgets/" + x.getName(); r.size = 1; l.add(r); } }
        if (l.size() == 1) { Row r = new Row(); r.title = "None yet"; r.under = "Ask Claude in the terminal for a widget, or run: sith-widget new NAME"; l.add(r); }
        List<Row> apps = new ArrayList<>(); float d = c.getResources().getDisplayMetrics().density;
        try {
            for (AppWidgetProviderInfo i : AppWidgetManager.getInstance(c).getInstalledProvidersForProfile(Process.myUserHandle())) {
                if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
                Row r = new Row(); r.info = i; r.title = String.valueOf(i.loadLabel(pm)); r.size = WidgetKit.size(i, d); r.under = WidgetGrid.NAMES[r.size];
                try { r.card = null; r.head = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(i.provider.getPackageName(), 0))); } catch (PackageManager.NameNotFoundException e) { r.head = i.provider.getPackageName(); }
                apps.add(r);
            }
        } catch (RuntimeException ignored) {}
        apps.sort((a, b) -> { int n = a.head.compareToIgnoreCase(b.head); return n != 0 ? n : a.title.compareToIgnoreCase(b.title); });
        String last = null; for (Row r : apps) { if (!r.head.equals(last)) l.add(head(last = r.head)); r.head = null; l.add(r); }
        post(() -> { rows.clear(); rows.addAll(l); adapter.notifyDataSetChanged(); });
    }
    private void pick(Row r) {
        if (busy || r.card == null && r.info == null) return; T.tick(this);
        if (r.card != null) { WidgetKit.queue(h.store(), 0, r.card, r.size); h.dismiss(); return; }
        busy = true; Activity a = h.activity();
        WidgetAsk.start(a, r.info, r.size, new WidgetAsk.Done() {
            @Override public void ready(int id) { busy = false; WidgetKit.queue(h.store(), id, null, r.size); if (isAttachedToWindow()) h.dismiss(); }
            @Override public void failed(String why) { busy = false; if (!why.isEmpty()) h.toast(why); }
        });
    }
    /** The preview, shrunk: some apps ship pictures as big as the screen. */
    private void picture(ImageView v, Row r) {
        final String k = r.card != null ? "" : r.info.provider.flattenToString(); v.setTag(k); v.setImageDrawable(null); if (r.card != null) { v.setImageDrawable(new Glyph("grid", T.CRIMSON)); return; }
        Bitmap b = pics.get(k); if (b != null) { v.setImageBitmap(b); return; }
        if (io.isShutdown()) return; io.execute(() -> {
            try {
                Drawable p = r.info.loadPreviewImage(getContext(), 0); if (p == null) p = r.info.loadIcon(getContext(), 0); if (p == null) return;
                int w = Math.max(1, p.getIntrinsicWidth()), t = Math.max(1, p.getIntrinsicHeight()); float s = T.dp(72) / (float) Math.max(w, t); w = Math.max(1, Math.round(w * s)); t = Math.max(1, Math.round(t * s));
                final Bitmap m = Bitmap.createBitmap(w, t, Bitmap.Config.ARGB_8888); p.setBounds(0, 0, w, t); p.draw(new Canvas(m)); post(() -> { pics.put(k, m); if (k.equals(v.getTag())) v.setImageBitmap(m); });
            } catch (RuntimeException | OutOfMemoryError ignored) {}
        });
    }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); io.shutdownNow(); }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i).head != null ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { Row r = rows.get(i); return r.card != null || r.info != null; }
        @Override public View getView(int i, View old, ViewGroup g) {
            Context c = getContext(); Row r = rows.get(i);
            if (r.head != null) { TextView t = old != null ? (TextView) old : T.text(c, "", 13, T.CRIMSON); t.setText(r.head); t.setPadding(T.dp(4), T.dp(20), 0, T.dp(8)); return t; }
            LinearLayout l = (LinearLayout) old;
            if (l == null) {
                l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); l.setPadding(T.dp(4), T.dp(6), T.dp(4), T.dp(6)); l.addView(new ImageView(c), new LinearLayout.LayoutParams(T.dp(72), T.dp(72)));
                LinearLayout w = new LinearLayout(c); w.setOrientation(LinearLayout.VERTICAL); w.setPadding(T.dp(14), 0, 0, 0); w.addView(T.text(c, "", 16, T.INK)); TextView u = T.text(c, "", 13, T.DIM); u.setPadding(0, T.dp(4), 0, 0); w.addView(u); l.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
            }
            boolean real = isEnabled(i); ImageView p = (ImageView) l.getChildAt(0); p.setVisibility(real ? VISIBLE : GONE); int pad = r.card != null ? T.dp(22) : 0; p.setPadding(pad, pad, pad, pad); if (real) picture(p, r);
            LinearLayout w = (LinearLayout) l.getChildAt(1); ((TextView) w.getChildAt(0)).setText(r.title); ((TextView) w.getChildAt(1)).setText(r.under); return l;
        }
    }
}
