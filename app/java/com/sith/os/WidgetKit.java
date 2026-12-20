package com.sith.os;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The widgets on the home grid: other apps' (Android's AppWidgetHost) and the owner's own ~/widgets files. */
final class WidgetKit {
    /** Our number with Android's widget service. Never change it: the widgets people placed hang on it. */
    static final int HOST = 0x5174;
    /** Store key: widgets and apps waiting to be put on the grid. Anything may add to it; HomePager takes them. */
    static final String QUEUE = "homeAdd";

    private final Context c; private final Host h; private final AppWidgetHost host; private final AppWidgetManager mgr;
    private final Map<String, View> views = new HashMap<>(); private final Map<Integer, String> told = new HashMap<>(); private boolean live;

    WidgetKit(Context c, Host h) { this.c = c; this.h = h; host = new AppWidgetHost(c.getApplicationContext(), HOST); mgr = AppWidgetManager.getInstance(c); }

    static void queue(Store s, int id, String card, int size) {
        JSONObject o = new JSONObject();
        try { if (card != null) o.put("card", card); else o.put("widget", id); o.put("size", size); } catch (JSONException ignored) {}
        s.put(QUEUE, s.array(QUEUE).put(o));
    }
    /** An app's icon, from its menu. */
    static void queueApp(Store s, String key) {
        try { s.put(QUEUE, s.array(QUEUE).put(new JSONObject().put("app", key))); } catch (JSONException ignored) {}
    }
    static void forget(Context c, int id) { try { new AppWidgetHost(c.getApplicationContext(), HOST).deleteAppWidgetId(id); } catch (RuntimeException ignored) {} }
    static int size(AppWidgetProviderInfo i, float density) {
        int w = (int) Math.ceil((i.minWidth / density + 30) / 70), t = (int) Math.ceil((i.minHeight / density + 30) / 70);
        if (Build.VERSION.SDK_INT >= 31 && i.targetCellWidth > 0 && i.targetCellHeight > 0) { w = i.targetCellWidth; t = i.targetCellHeight; }
        return WidgetGrid.sizeFor(w, t);
    }

    void show() {
        if (live) return; live = true;
        try { host.startListening(); } catch (RuntimeException ignored) {} // too many pictures at once: the views keep what they have
        for (View v : views.values()) if (v instanceof Card) ((Card) v).w.show();
    }
    void hide() {
        if (!live) return; live = false;
        try { host.stopListening(); } catch (RuntimeException ignored) {}
        for (View v : views.values()) if (v instanceof Card) ((Card) v).w.hide();
    }
    /** Drops ids that belong to no widget on the grid, such as one whose setup was interrupted. */
    void sweep(Set<Integer> keep) { try { for (int id : host.getAppWidgetIds()) if (!keep.contains(id)) host.deleteAppWidgetId(id); } catch (RuntimeException ignored) {} }

    AppWidgetProviderInfo info(int id) { try { return mgr.getAppWidgetInfo(id); } catch (RuntimeException e) { return null; } }
    String name(int id, String card) {
        if (card != null) return card;
        AppWidgetProviderInfo i = info(id); return i == null ? "Widget" : String.valueOf(i.loadLabel(c.getPackageManager()));
    }
    /** The view, always the same one for the same widget, so it keeps its state when the grid is rebuilt. */
    View view(int id, String card) {
        String k = card != null ? "c" + card : "w" + id; View v = views.get(k);
        if (v instanceof Gone && info(id) != null) v = null; // its app is back
        if (v == null) { v = card != null ? new Card(card) : android(id); views.put(k, v); }
        return v;
    }
    /** Called after the grid let go of the views: file widgets stop by themselves when detached. */
    void revive(String card) { View v = views.get("c" + card); if (live && v instanceof Card) ((Card) v).w.show(); }
    void remove(int id, String card) {
        View v = views.remove(card != null ? "c" + card : "w" + id);
        if (v instanceof Card) ((Card) v).w.end();
        if (card == null) { told.remove(id); try { host.deleteAppWidgetId(id); } catch (RuntimeException ignored) {} }
    }
    private View android(int id) {
        AppWidgetProviderInfo i = info(id);
        if (i != null) try { AppWidgetHostView v = host.createView(c, id, i); v.setPadding(0, 0, 0, 0); return v; } catch (RuntimeException ignored) {}
        return new Gone();
    }
    /** Tells the widget's app how big it is, once for every new size. */
    void sized(int id, int wPx, int hPx) {
        float d = c.getResources().getDisplayMetrics().density; int w = Math.round(wPx / d), t = Math.round(hPx / d);
        if (w <= 0 || t <= 0 || (w + "x" + t).equals(told.get(id))) return; told.put(id, w + "x" + t);
        try { mgr.updateAppWidgetOptions(id, options(w, t)); } catch (RuntimeException ignored) {}
    }
    static Bundle options(int w, int t) {
        Bundle b = new Bundle();
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w); b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, t); b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, t);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        if (Build.VERSION.SDK_INT >= 31) { ArrayList<SizeF> l = new ArrayList<>(); l.add(new SizeF(w, t)); b.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, l); }
        return b;
    }

    private final class Gone extends TextView {
        Gone() { super(c); setText("This widget's app isn't available"); setTextSize(13); setTextColor(T.DIM); setTypeface(T.body()); setGravity(Gravity.CENTER); setBackground(T.plate(26)); setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12)); }
    }
    /** One ~/widgets file in a fixed space; it scrolls when the file says more than fits. */
    private final class Card extends ScrollView {
        final Widgets w;
        Card(String name) { super(c); w = new Widgets(c, h, name); setFillViewport(true); setVerticalScrollBarEnabled(false); setOverScrollMode(OVER_SCROLL_NEVER); addView(w, new LayoutParams(-1, -2)); }
        private boolean longer() { return canScrollVertically(1) || canScrollVertically(-1); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) { return longer() && super.onInterceptTouchEvent(e); }
        @Override public boolean onTouchEvent(MotionEvent e) { return longer() && super.onTouchEvent(e); }
    }
}
