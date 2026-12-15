package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

/** Kylo: pick built-in apps, remove them, bring them back. */
final class KyloSheet extends FrameLayout implements Live {
    private static final String[] TABS = {"Safe", "Google", "All", "Removed"}, RISK = {"Safe", "Careful", "Expert", "Unknown", "Keep"};
    private final Context c; private final Host h; private final TextView[] tabs = new TextView[4]; private final TextView go, note; private final LinearLayout gate; private final ListView list; private final EditText find;
    private List<Kylo.Item> all = Collections.emptyList(); private final List<Kylo.Item> shown = new ArrayList<>(); private final Set<String> picked = new LinkedHashSet<>();
    private final LruCache<String, Drawable> icons = new LruCache<>(80); private final ExecutorService io = Executors.newFixedThreadPool(2);
    private int tab; private boolean busy, live; private View panel;
    private final Shizuku.OnRequestPermissionResultListener allowed = (code, res) -> post(this::gate);
    private final Shizuku.OnBinderReceivedListener up = () -> post(this::gate);
    private final Shizuku.OnBinderDeadListener down = () -> post(this::gate);

    KyloSheet(Context c, Host h) {
        super(c); this.c = c; this.h = h;
        LinearLayout col = column(); col.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), h.insetBottom() + T.dp(10)); addView(col, new LayoutParams(-1, -1));
        LinearLayout top = row(); top.addView(T.heading(c, "Kylo", 26)); TextView ru = T.text(c, "kylo", 13, T.CRIMSON); ru.setTypeface(T.rune()); LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1); rl.leftMargin = T.dp(12); top.addView(ru, rl);
        ImageView x = new ImageView(c); x.setImageDrawable(new Glyph("close", T.INK)); x.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12)); x.setContentDescription("Close"); T.tap(x, h::dismiss); top.addView(x, new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); col.addView(top);
        gate = column(); gate.setBackground(T.plate(22)); gate.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(14)); gate.setVisibility(GONE); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(6); col.addView(gate, p);
        LinearLayout bar = row(); for (int i = 0; i < 4; i++) { final int k = i; tabs[i] = chip(TABS[i], () -> { if (busy) return; tab = k; picked.clear(); fill(); list().setSelection(0); }); bar.addView(tabs[i], part(i == 0 ? 0 : 6)); } p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(10); col.addView(bar, p);
        find = new EditText(c); find.setHint("Search built-in apps"); find.setHintTextColor(T.DIM); find.setTextColor(T.INK); find.setTextSize(15); find.setTypeface(T.body()); find.setSingleLine(true); find.setBackground(T.round(T.CARD, 22, T.LINE)); find.setPadding(T.dp(18), 0, T.dp(18), 0);
        find.addTextChangedListener(new TextWatcher() { @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) {} @Override public void onTextChanged(CharSequence s, int a, int b, int n) {} @Override public void afterTextChanged(Editable s) { fill(); } });
        p = new LinearLayout.LayoutParams(-1, T.dp(48)); p.topMargin = T.dp(8); col.addView(find, p);
        note = T.text(c, "Reading your apps", 13, T.DIM); note.setPadding(T.dp(2), T.dp(10), 0, T.dp(6)); note.setLineSpacing(T.dp(2), 1); col.addView(note);
        list = new ListView(c); list.setDivider(null); list.setSelector(new ColorDrawable(0)); list.setVerticalScrollBarEnabled(false); list.setAdapter(rows); col.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setOnItemClickListener((a, v, i, id) -> tapped(shown.get(i)));
        go = T.text(c, "", 17, T.INK); go.setGravity(Gravity.CENTER); T.tap(go, this::act); p = new LinearLayout.LayoutParams(-1, T.dp(54)); p.topMargin = T.dp(10); col.addView(go, p);
        fill();
    }
    private ListView list() { return list; }
    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private static LinearLayout.LayoutParams part(int left) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, T.dp(48), 1); p.leftMargin = T.dp(left); return p; }
    private TextView chip(String s, Runnable r) { TextView t = T.text(c, s, 14, T.INK); t.setGravity(Gravity.CENTER); t.setMaxLines(1); T.tap(t, r); return t; }

    // ---------------------------------------------------------------- the list

    private void read() {
        io.execute(() -> { List<Kylo.Item> l; try { l = Kylo.load(c.getApplicationContext()); } catch (java.io.IOException | RuntimeException e) { l = null; } final List<Kylo.Item> got = l; post(() -> { if (got == null) { note.setText("The app list couldn't be read. Close Kylo and open it again."); return; } all = got; fill(); }); });
    }
    private void fill() {
        String q = find.getText().toString().trim().toLowerCase(Locale.ROOT); shown.clear();
        for (Kylo.Item i : all) { if (tab == 3 != i.gone) continue; if (tab == 0 && i.risk != Kylo.SAFE || tab == 1 && !i.google) continue; if (!q.isEmpty() && !i.label.toLowerCase(Locale.ROOT).contains(q) && !i.pkg.toLowerCase(Locale.ROOT).contains(q)) continue; shown.add(i); }
        if (tab != 0) shown.sort((x, y) -> x.risk != y.risk ? x.risk - y.risk : x.label.compareToIgnoreCase(y.label));
        for (int i = 0; i < 4; i++) { tabs[i].setBackground(i == tab ? T.hot(24) : T.round(T.CARD, 24, T.LINE)); tabs[i].setSelected(i == tab); }
        if (!all.isEmpty()) note.setText(shown.isEmpty() ? !q.isEmpty() ? "Nothing matches" : tab == 3 ? "Nothing is removed. Apps you remove wait here, ready to come back." : "Nothing left to remove here"
            : tab == 0 ? shown.size() + " built-in apps that are known to be safe to remove" : tab == 1 ? "Google's apps, safest first. Play services at the bottom is what most apps lean on." : tab == 2 ? shown.size() + " built-in apps, safest first" : "Pick the ones to bring back. Their old data is gone, the apps aren't.");
        rows.notifyDataSetChanged(); button();
    }
    private void button() {
        int n = picked.size(); boolean on = n > 0 && !busy; go.setText(busy ? go.getText() : n == 0 ? tab == 3 ? "Pick apps to bring back" : "Pick apps to remove" : (tab == 3 ? "Bring back " : "Remove ") + n + (n == 1 ? " app" : " apps")); go.setBackground(on || busy ? T.hot(26) : T.round(T.CARD, 26, T.LINE)); go.setTextColor(on || busy ? T.INK : T.DIM);
    }
    private void tapped(Kylo.Item i) {
        if (busy) return; T.tick(this);
        if (tab != 3 && i.risk == Kylo.NEVER) { LinearLayout l = panel(i.label); say(l, i.about, T.INK); say(l, "Kylo won't remove it.", T.DIM); l.addView(wide("Close", true, this::shut)); return; }
        if (!picked.remove(i.pkg)) picked.add(i.pkg); rows.notifyDataSetChanged(); button();
    }
    private final BaseAdapter rows = new BaseAdapter() {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int at, View old, ViewGroup parent) {
            Kylo.Item i = shown.get(at); LinearLayout r = old instanceof LinearLayout ? (LinearLayout) old : make(); Object[] v = (Object[]) r.getTag(); boolean on = picked.contains(i.pkg), keep = i.risk == Kylo.NEVER && tab != 3;
            ((LinearLayout) r.getChildAt(0)).setBackground(on ? T.round(T.RAISED, 20, T.CRIMSON) : T.round(T.CARD, 20, T.LINE)); r.setAlpha(keep ? .6f : 1);
            ((TextView) v[1]).setText(i.label); ((TextView) v[2]).setText(i.about); TextView tag = (TextView) v[3]; tag.setText(RISK[i.risk]); tag.setTextColor(i.risk == Kylo.SAFE ? T.GREEN : i.risk == Kylo.CAREFUL ? T.INK : i.risk == Kylo.NEVER ? T.DIM : T.EMBER);
            ImageView tick = (ImageView) v[4]; tick.setImageDrawable(on ? new Glyph("check", T.INK) : null); tick.setBackground(on ? T.hot(13) : T.round(0, 13, keep ? 0 : T.DIM)); r.setContentDescription(i.label + ", " + RISK[i.risk] + (on ? ", picked. " : ". ") + i.about);
            ImageView ic = (ImageView) v[0]; ic.setTag(i.pkg); Drawable d = icons.get(i.pkg); ic.setImageDrawable(d); if (d == null) icon(i, ic); return r;
        }
    };
    private LinearLayout make() {
        LinearLayout out = column(); out.setPadding(0, 0, 0, T.dp(8)); LinearLayout r = row(); r.setPadding(T.dp(12), T.dp(11), T.dp(12), T.dp(11)); out.addView(r, new LinearLayout.LayoutParams(-1, -2));
        ImageView ic = new ImageView(c); r.addView(ic, new LinearLayout.LayoutParams(T.dp(40), T.dp(40))); LinearLayout m = column(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); p.leftMargin = p.rightMargin = T.dp(12); r.addView(m, p);
        LinearLayout t = row(); TextView n = T.text(c, "", 15, T.INK); n.setMaxLines(1); n.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(n, new LinearLayout.LayoutParams(0, -2, 1)); TextView tag = T.text(c, "", 12, T.DIM); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, -2); q.leftMargin = T.dp(8); t.addView(tag, q); m.addView(t);
        TextView about = T.text(c, "", 12, T.DIM); about.setMaxLines(3); about.setEllipsize(android.text.TextUtils.TruncateAt.END); about.setLineSpacing(T.dp(2), 1); about.setPadding(0, T.dp(4), 0, 0); m.addView(about);
        ImageView tick = new ImageView(c); tick.setPadding(T.dp(5), T.dp(5), T.dp(5), T.dp(5)); r.addView(tick, new LinearLayout.LayoutParams(T.dp(26), T.dp(26))); out.setTag(new Object[]{ic, n, about, tag, tick}); out.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2)); return out;
    }
    private void icon(final Kylo.Item i, final ImageView v) { if (io.isShutdown()) return; io.execute(() -> { Drawable d; try { d = i.info.loadIcon(c.getPackageManager()); } catch (RuntimeException e) { return; } if (d == null) return; final Drawable got = d; post(() -> { icons.put(i.pkg, got); if (i.pkg.equals(v.getTag())) v.setImageDrawable(got); }); }); }

    // ---------------------------------------------------------------- doing it

    private void act() {
        if (busy || picked.isEmpty()) return; int a = Kylo.access(c); if (a != 0) { h.toast("First finish the step at the top"); gate(); return; }
        final List<Kylo.Item> l = new ArrayList<>(); for (Kylo.Item i : all) if (picked.contains(i.pkg)) l.add(i); if (tab == 3) { run(l, false); return; }
        int risky = 0; for (Kylo.Item i : l) if (i.risk != Kylo.SAFE) risky++;
        LinearLayout p = panel("Remove " + l.size() + (l.size() == 1 ? " app?" : " apps?")); say(p, "They go from your phone's screens and stop running. What they saved on this phone is deleted. You can bring the apps back from the Removed tab.", T.INK);
        if (risky > 0) { say(p, risky == 1 ? "Look at this one again:" : "Look at these again:", T.EMBER); LinearLayout b = column(); for (Kylo.Item i : l) if (i.risk != Kylo.SAFE) { TextView t = T.text(c, i.label + " (" + RISK[i.risk].toLowerCase(Locale.ROOT) + "). " + i.about, 13, T.DIM); t.setLineSpacing(T.dp(2), 1); t.setPadding(0, 0, 0, T.dp(10)); b.addView(t); } ScrollView sc = new ScrollView(c) { @Override protected void onMeasure(int w, int hh) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(T.dp(260), MeasureSpec.AT_MOST)); } }; sc.addView(b); p.addView(sc); }
        LinearLayout r = row(); TextView no = wide("Cancel", false, this::shut), yes = wide(risky > 0 ? "Remove anyway" : "Remove", true, () -> { shut(); run(l, true); }); r.addView(no, part(0)); r.addView(yes, part(8)); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, -2); q.topMargin = T.dp(6); p.addView(r, q);
    }
    private void run(final List<Kylo.Item> l, final boolean remove) {
        busy = true; button(); io.execute(() -> {
            int ok = 0; final List<String> bad = new ArrayList<>(); for (int n = 0; n < l.size(); n++) { final int at = n + 1; post(() -> go.setText((remove ? "Removing " : "Bringing back ") + at + " of " + l.size())); String e = Kylo.set(l.get(n), remove); if (e == null) ok++; else bad.add(l.get(n).label + ": " + e); }
            final int done = ok; post(() -> { busy = false; picked.clear(); read(); button(); if (bad.isEmpty()) h.toast(done + (remove ? " removed. They wait in Removed" : " brought back")); else { LinearLayout p = panel(done + " done, " + bad.size() + " not"); StringBuilder s = new StringBuilder(); for (int i = 0; i < Math.min(8, bad.size()); i++) s.append(bad.get(i)).append("\n"); say(p, s.toString().trim(), T.DIM); p.addView(wide("Close", true, this::shut)); } });
        });
    }
    /** The one thing still missing before Kylo can work, at the top. */
    private void gate() {
        int a = Kylo.access(c); gate.removeAllViews(); gate.setVisibility(a == 0 ? GONE : VISIBLE); if (a == 0) return;
        say(gate, a == 1 ? "Kylo needs the free app Shizuku to remove built-in apps. Install it, start it, then come back." : a == 2 ? "Shizuku is installed but not started. Open it, choose Start via Wireless debugging, then come back. It has to be started again after a restart of the phone." : "Shizuku is running. Allow Sith OS to use it.", T.INK);
        gate.addView(wide(a == 1 ? "Get Shizuku" : a == 2 ? "Open Shizuku" : "Allow", true, () -> {
            if (a == 1) h.start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")));
            else if (a == 2) { Intent i = c.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api"); if (i != null) h.start(i); }
            else try { if (Shizuku.shouldShowRequestPermissionRationale()) h.toast("Allow Sith OS inside the Shizuku app, under Authorized applications"); else Shizuku.requestPermission(79); } catch (RuntimeException e) { h.toast("Shizuku didn't answer. Start it again"); }
        }));
    }

    // ---------------------------------------------------------------- panels

    private LinearLayout panel(String title) {
        shut(); FrameLayout f = new FrameLayout(c); f.setBackgroundColor(T.alpha(T.VOID, .74f)); f.setOnClickListener(v -> shut()); f.setContentDescription("Close"); LinearLayout l = column(); l.setClickable(true); l.setBackground(T.plate(26)); l.setPadding(T.dp(18), T.dp(18), T.dp(18), T.dp(18)); TextView t = T.heading(c, title, 18); t.setPadding(0, 0, 0, T.dp(12)); l.addView(t);
        LayoutParams p = new LayoutParams(-1, -2, Gravity.BOTTOM); p.setMargins(T.dp(10), 0, T.dp(10), h.insetBottom() + T.dp(10)); f.addView(l, p); addView(f, new LayoutParams(-1, -1)); panel = f; l.setTranslationY(T.dp(60)); l.animate().translationY(0).setDuration(240).setInterpolator(T.OUT).start(); return l;
    }
    private void say(LinearLayout l, String s, int color) { TextView t = T.text(c, s, 14, color); t.setLineSpacing(T.dp(3), 1); t.setPadding(0, 0, 0, T.dp(12)); l.addView(t); }
    private TextView wide(String s, boolean hot, Runnable r) { TextView t = chip(s, r); t.setBackground(hot ? T.hot(24) : T.round(T.CARD, 24, T.LINE)); t.setLayoutParams(new LinearLayout.LayoutParams(-1, T.dp(48))); return t; }
    private void shut() { if (panel != null) { removeView(panel); panel = null; } }
    boolean back() { if (panel == null) return false; shut(); return true; }

    @Override public void onShow() { if (!live) { live = true; Shizuku.addRequestPermissionResultListener(allowed); Shizuku.addBinderReceivedListener(up); Shizuku.addBinderDeadListener(down); } gate(); if (!busy) read(); }
    @Override public void onHide() { if (live) { live = false; Shizuku.removeRequestPermissionResultListener(allowed); Shizuku.removeBinderReceivedListener(up); Shizuku.removeBinderDeadListener(down); } }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); io.shutdown(); }
    @Override public void onApps() {}
}
