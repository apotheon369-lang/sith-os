package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Sith Forge: themes, fonts and the lock face. Nothing changes until "Forge it". */
final class ForgeSheet extends FrameLayout implements Live {
    private final Context c; private final Host h;
    private Forge.Theme theme; private final String[] pick = new String[4];
    private int tab, slot; private String kind = "Sith"; private boolean warned;
    private final LinearLayout col, sample; private final FrameLayout stage;
    private final TextView[] tabs = new TextView[3]; private final TextView go;

    ForgeSheet(Context c, Host h) {
        super(c); this.c = c; this.h = h;
        theme = T.theme; for (int i = 0; i < 4; i++) pick[i] = h.store().get(Forge.SLOTS[i], "");
        col = column(); col.setPadding(T.dp(16), h.insetTop() + T.dp(12), T.dp(16), h.insetBottom() + T.dp(12)); addView(col, new LayoutParams(-1, -1));
        LinearLayout top = row(); top.addView(T.heading(c, "Sith Forge", 26)); TextView ru = T.text(c, "forge", 13, T.CRIMSON); ru.setTypeface(T.rune());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1); rl.leftMargin = T.dp(12); top.addView(ru, rl);
        ImageView x = new ImageView(c); x.setImageDrawable(new Glyph("close", T.INK)); x.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12)); x.setContentDescription("Close"); T.tap(x, h::dismiss);
        top.addView(x, new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); col.addView(top);
        sample = column(); sample.setPadding(T.dp(18), T.dp(16), T.dp(18), T.dp(16)); gap(sample, 12);
        LinearLayout bar = row(); String[] n = {"Themes", "Fonts", "Lock and bar"};
        for (int i = 0; i < 3; i++) { final int k = i; tabs[i] = chip(n[i], () -> { tab = k; fill(); }); bar.addView(tabs[i], chipAt()); }
        gap(bar, 14);
        stage = new FrameLayout(c); LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1); sl.topMargin = T.dp(12); col.addView(stage, sl);
        go = T.text(c, "Forge it", 17, T.INK); go.setGravity(Gravity.CENTER); go.setBackground(T.hot(26)); T.tap(go, this::forge);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, T.dp(54)); gl.topMargin = T.dp(10); col.addView(go, gl);
        fill();
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private void gap(View v, int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(top); col.addView(v, p); }
    private LinearLayout.LayoutParams chipAt() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, T.dp(48)); p.rightMargin = T.dp(8); return p; }
    private TextView chip(String s, Runnable r) { TextView t = T.text(c, s, 14, T.INK); t.setGravity(Gravity.CENTER); t.setPadding(T.dp(18), 0, T.dp(18), 0); T.tap(t, r); return t; }
    private void lit(TextView t, boolean on) { t.setBackground(on ? T.hot(24) : T.round(T.CARD, 24, T.LINE)); t.setSelected(on); }
    private Typeface face(int s) { return Forge.face(c, pick[s], T.font(c, s < 2 ? "orbitron-700.ttf" : s == 2 ? "chakrapetch-400.ttf" : "mono.ttf")); }
    private static GradientDrawable shade(int[] colors, float radius, int line) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors); g.setCornerRadius(T.dp(radius)); if (line != 0) g.setStroke(Math.max(1, T.dp(1)), line); return g;
    }
    /** A little of everything in the picked look. */
    private void preview() {
        Forge.Theme t = theme; sample.removeAllViews(); sample.setBackground(shade(t.plate, 26, t.line));
        TextView a = T.text(c, "Rise, " + t.name.toLowerCase(), 24, t.ink); a.setTypeface(face(0)); a.setMaxLines(1); sample.addView(a);
        TextView b = T.text(c, "Section heading", 17, t.ember); b.setTypeface(face(1)); b.setPadding(0, T.dp(8), 0, 0); sample.addView(b);
        TextView p = T.text(c, "Body text looks like this: 0123456789.", 14, t.dim); p.setTypeface(face(2)); p.setPadding(0, T.dp(6), 0, T.dp(10)); sample.addView(p);
        LinearLayout r = row(); TextView k = T.text(c, "Button", 14, t.ink); k.setTypeface(face(2)); k.setPadding(T.dp(18), T.dp(9), T.dp(18), T.dp(9)); k.setBackground(shade(t.hot, 18, 0)); r.addView(k);
        TextView m = T.text(c, "~ # terminal", 13, t.accent); m.setTypeface(face(3)); m.setPadding(T.dp(14), 0, 0, 0); r.addView(m); sample.addView(r);
    }
    private void fill() {
        for (int i = 0; i < 3; i++) lit(tabs[i], i == tab);
        stage.removeAllViews(); sample.setVisibility(tab == 2 ? GONE : VISIBLE); go.setVisibility(tab == 2 ? GONE : VISIBLE); preview();
        if (tab == 0) themes(); else if (tab == 1) fonts(); else lock();
    }
    private void changed() { warned = false; go.setText("Forge it"); preview(); }

    private void themes() {
        LinearLayout l = column(); final GridView g = new GridView(c); g.setNumColumns(2); g.setHorizontalSpacing(T.dp(10)); g.setVerticalSpacing(T.dp(10)); g.setVerticalScrollBarEnabled(false); g.setSelector(new android.graphics.drawable.ColorDrawable(0));
        g.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return Forge.THEMES.length; }
            @Override public Object getItem(int i) { return Forge.THEMES[i]; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Forge.Theme t = Forge.THEMES[i]; LinearLayout r = row(); boolean on = t == theme;
                r.setPadding(T.dp(14), 0, T.dp(12), 0); GradientDrawable b = shade(t.plate, 22, t.line); if (on) b.setStroke(T.dp(2), t.accent); r.setBackground(b);
                View dot = new View(c); dot.setBackground(shade(t.hot, 14, 0)); r.addView(dot, new LinearLayout.LayoutParams(T.dp(28), T.dp(28)));
                TextView n = T.text(c, t.name, 15, t.ink); n.setPadding(T.dp(12), 0, 0, 0); n.setMaxLines(1); r.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
                r.setContentDescription(t.name + (on ? ", picked" : "")); r.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, T.dp(64))); return r;
            }
        });
        g.setOnItemClickListener((a, v, i, id) -> { T.tick(v); theme = Forge.THEMES[i]; changed(); ((BaseAdapter) g.getAdapter()).notifyDataSetChanged(); });
        l.addView(g, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView match = chip("Use this theme's own fonts", () -> { System.arraycopy(theme.fonts, 0, pick, 0, 3); changed(); }); lit(match, false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, T.dp(48)); p.topMargin = T.dp(10); l.addView(match, p);
        stage.addView(l);
    }
    private void fonts() {
        LinearLayout l = column(), s = row(), k = row();
        for (int i = 0; i < 4; i++) { final int n = i; TextView t = chip(Forge.SLOT_NAMES[i], () -> { slot = n; kind = n == 3 ? "Mono" : n == 2 ? "Clean" : "Sith"; fill(); }); t.setPadding(0, 0, 0, 0); lit(t, i == slot);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, T.dp(48), 1); if (i > 0) p.leftMargin = T.dp(6); s.addView(t, p); }
        l.addView(s);
        // the terminal's grid needs letters of one width
        if (slot != 3) { for (String n : Forge.KINDS) { TextView t = chip(n, () -> { kind = n; fill(); }); t.setTextColor(n.equals(kind) ? T.EMBER : T.DIM); t.setPadding(T.dp(12), 0, T.dp(12), 0); k.addView(t, new LinearLayout.LayoutParams(-2, T.dp(48))); }
            HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.addView(k); l.addView(sc); }
        final List<Forge.Font> list = new ArrayList<>(); list.add(new Forge.Font("", "Original", ""));
        for (Forge.Font f : Forge.fonts(c)) if (f.kind.equals(slot == 3 ? "Mono" : kind)) list.add(f);
        final ListView v = new ListView(c); v.setDivider(null); v.setVerticalScrollBarEnabled(false); v.setSelector(new android.graphics.drawable.ColorDrawable(0));
        v.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int i) { return list.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                TextView t = old instanceof TextView ? (TextView) old : T.text(c, "", 20, T.INK); Forge.Font f = list.get(i); boolean on = f.id.equals(pick[slot]);
                t.setText(f.name); t.setMaxLines(1); t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(T.dp(18), 0, T.dp(18), 0); t.setTextColor(on ? T.EMBER : T.INK); t.setContentDescription(f.name + (on ? ", picked" : ""));
                t.setTypeface(Forge.face(c, f.id, T.font(c, slot < 2 ? "orbitron-700.ttf" : slot == 2 ? "chakrapetch-400.ttf" : "mono.ttf")));
                t.setBackground(on ? T.round(T.RAISED, 18, T.CRIMSON) : null); t.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, T.dp(56))); return t;
            }
        });
        v.setOnItemClickListener((a, w, i, id) -> { T.tick(w); pick[slot] = list.get(i).id; changed(); ((BaseAdapter) v.getAdapter()).notifyDataSetChanged(); });
        l.addView(v, new LinearLayout.LayoutParams(-1, 0, 1)); stage.addView(l);
    }
    private void lock() {
        LinearLayout l = column(); l.addView(T.heading(c, "Sith lock screen", 18));
        TextView t = T.text(c, "Our face over Android's lock. Swipe up, then Android asks for your usual code or fingerprint. Sith OS never sees or saves the code.", 15, T.DIM); t.setLineSpacing(T.dp(4), 1); t.setPadding(0, T.dp(10), 0, T.dp(18)); l.addView(t);
        final boolean on = h.store().get(LockActivity.ON, false);
        TextView a = chip("See it now", () -> h.start(new Intent(c, LockActivity.class))); lit(a, false); l.addView(a, new LinearLayout.LayoutParams(-1, T.dp(54)));
        TextView b = chip(on ? "On. Tap to turn off" : "Turn on", () -> { h.store().put(LockActivity.ON, !on); fill(); }); lit(b, !on); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, T.dp(54)); p.topMargin = T.dp(10); l.addView(b, p);
        TextView n = T.text(c, "It needs \"Claude stop button\" on in Accessibility settings, because that is the part that notices the screen turning off.", 13, T.DIM); n.setPadding(0, T.dp(16), 0, 0); l.addView(n);
        bar(l); android.widget.ScrollView s = new android.widget.ScrollView(c); s.setVerticalScrollBarEnabled(false); s.addView(l); stage.addView(s, new LayoutParams(-1, -1));
    }
    private void bar(LinearLayout l) {
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        final boolean on = h.store().get(Sentinel.BAR, true), ready = Sentinel.on();
        TextView head = T.heading(c, "Top bar in every app", 18); head.setPadding(0, T.dp(28), 0, 0); l.addView(head);
        TextView t = T.text(c, "Our bar covers Android's. Pulling down still works. It steps aside for full screen video and games.", 15, T.DIM); t.setLineSpacing(T.dp(4), 1); t.setPadding(0, T.dp(10), 0, T.dp(18)); l.addView(t);
        TextView b = chip(on ? "On. Tap to turn off" : "Turn on", () -> { h.store().put(Sentinel.BAR, !on); fill(); }); lit(b, !on); l.addView(b, new LinearLayout.LayoutParams(-1, T.dp(54)));
        if (ready) return;
        TextView n = T.text(c, "Not showing yet: switch on \"Claude stop button\" in Accessibility settings. If Android calls it a restricted setting, open App info, tap the three dots, then \"Allow restricted settings\".", 13, T.EMBER); n.setPadding(0, T.dp(16), 0, T.dp(12)); l.addView(n);
        TextView a = chip("Accessibility settings", () -> h.start(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))); lit(a, true); l.addView(a, new LinearLayout.LayoutParams(-1, T.dp(54)));
        TextView i = chip("App info", () -> h.start(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName())))); lit(i, false); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, T.dp(54)); p.topMargin = T.dp(10); l.addView(i, p);
    }
    private void forge() {
        int open = h.activity() instanceof MainActivity ? ((MainActivity) h.activity()).sessions() : 0;
        if (open > 0 && !warned) { warned = true; go.setText("This closes " + open + " terminal " + (open == 1 ? "tab" : "tabs") + ". Tap again"); return; }
        h.store().put(Forge.THEME, theme.name); for (int i = 0; i < 4; i++) h.store().put(Forge.SLOTS[i], pick[i]);
        if (h.activity() instanceof MainActivity) ((MainActivity) h.activity()).reforge();
    }
    @Override public void onShow() {}
    @Override public void onHide() {}
    @Override public void onApps() {}
}
