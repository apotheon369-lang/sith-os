package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.FileObserver;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The user's own widgets on the left page: every ~/widgets/*.json in Linux is a card. sith-widget checks the same rules. */
final class Widgets extends LinearLayout {
    private static final int MOST = 12; private static final Pattern HOLE = Pattern.compile("\\{([A-Za-z0-9_]{1,40})\\}");
    private final Context c; private final Host h; private final ExecutorService io = Executors.newSingleThreadExecutor(); private final Map<String, JSONObject> data = new HashMap<>(); private final Map<String, Long> ran = new HashMap<>(); private final Map<String, String> wrong = new HashMap<>();
    private List<String[]> files = new ArrayList<>(); private boolean live; private FileObserver eye; private final Runnable again = this::read, beat = this::beat;

    /** The one file this shows, on the home grid; null is all of them, on the left page. */
    private final String only;
    Widgets(Context c, Host h) { this(c, h, null); }
    Widgets(Context c, Host h, String only) { super(c); this.c = c; this.h = h; this.only = only; setOrientation(VERTICAL); }
    void end() { hide(); io.shutdown(); }
    private File dir() { return new File(Linux.root(c), "root/widgets"); }
    void show() {
        live = true; if (!Linux.installed(c)) return; File d = dir(); d.mkdirs();
        if (eye == null) { eye = new FileObserver(d.getPath(), FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO | FileObserver.DELETE | FileObserver.MOVED_FROM) { @Override public void onEvent(int e, String n) { if (n != null && n.endsWith(".json")) { removeCallbacks(again); postDelayed(again, 300); } } }; }
        eye.startWatching(); read();
    }
    void hide() { live = false; if (eye != null) eye.stopWatching(); removeCallbacks(again); removeCallbacks(beat); }
    private void read() {
        if (!live || io.isShutdown()) return; io.execute(() -> {
            final List<String[]> l = new ArrayList<>(); File[] f = dir().listFiles((d, n) -> n.endsWith(".json") && !n.startsWith(".") && (only == null || n.equals(only + ".json"))); if (f != null) { Arrays.sort(f); for (File x : f) if (l.size() < MOST && x.length() < 64000) try { l.add(new String[]{x.getName().substring(0, x.getName().length() - 5), new String(Files.readAllBytes(x.toPath()), StandardCharsets.UTF_8)}); } catch (IOException ignored) {} }
            post(() -> { for (String[] n : l) { boolean same = false; for (String[] o : files) same |= o[0].equals(n[0]) && o[1].equals(n[1]); if (!same) ran.remove(n[0]); } files = l; draw(); beat(); });
        });
    }
    /** Runs the commands that are due, one after the other, and looks again in a while. Only while the page is seen. */
    private void beat() {
        removeCallbacks(beat); if (!live) return; long now = System.currentTimeMillis(), next = Long.MAX_VALUE;
        for (String[] f : files) { JSONObject o = json(f[1]); if (o == null || o.optString("run").isEmpty()) continue; long every = Math.max(30, o.optLong("every", 300)) * 1000, at = ran.containsKey(f[0]) ? ran.get(f[0]) + every : 0; if (at <= now) { ran.put(f[0], now); fetch(f[0], o.optString("run")); at = now + every; } next = Math.min(next, at); }
        if (next != Long.MAX_VALUE) postDelayed(beat, Math.max(5000, next - now));
    }
    private void fetch(final String name, final String cmd) {
        io.execute(() -> { JSONObject got = null; String bad = null; String s = run(cmd, 40); int a = s.indexOf('{'), b = s.lastIndexOf('}'); try { if (a < 0 || b < a) throw new JSONException("none"); got = new JSONObject(s.substring(a, b + 1)); } catch (JSONException e) { String err = Linux.quietError(c); bad = "Its command gave no data. " + (err.isEmpty() ? "It must print one JSON object." : err.substring(Math.max(0, err.length() - 160))); }
            final JSONObject g = got; final String w = bad; post(() -> { if (g != null) { data.put(name, g); wrong.remove(name); } else wrong.put(name, w); draw(); }); });
    }
    private String run(String cmd, int seconds) {
        try { final Process p = Linux.quiet(c.getApplicationContext(), "cd ~/widgets; eval \"$1\"", cmd); Thread t = new Thread(() -> { try { if (!p.waitFor(seconds, java.util.concurrent.TimeUnit.SECONDS)) p.destroy(); } catch (InterruptedException ignored) {} }, "sith-widget-limit"); t.setDaemon(true); t.start(); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; InputStream in = p.getInputStream(); for (int n; o.size() < 64000 && (n = in.read(b)) > 0; ) o.write(b, 0, n); return o.toString("UTF-8"); } catch (IOException e) { return ""; }
    }
    private static JSONObject json(String s) { try { return new JSONObject(s); } catch (JSONException e) { return null; } }

    // ---------------------------------------------------------------- drawing

    private static Object fill(Object v, JSONObject d) {
        if (!(v instanceof String)) return v; String s = (String) v; Matcher m = HOLE.matcher(s); if (m.matches() && d != null && d.has(m.group(1))) return d.opt(m.group(1));
        StringBuffer b = new StringBuffer(); m.reset(); while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(d != null && d.has(m.group(1)) ? d.optString(m.group(1)) : "…")); m.appendTail(b); return b.toString();
    }
    private static String text(Object v, JSONObject d) { Object x = fill(v, d); return x == null || x == JSONObject.NULL ? "" : String.valueOf(x); }
    private static float number(Object v, JSONObject d) { try { return Float.parseFloat(text(v, d).replaceAll("[^0-9.+-]", "")); } catch (NumberFormatException e) { return Float.NaN; } }
    private static int color(String n, int other) { switch (n) { case "ink": return T.INK; case "dim": return T.DIM; case "crimson": return T.CRIMSON; case "ember": return T.EMBER; case "green": return T.GREEN; default: return other; } }
    private void draw() {
        removeAllViews(); if (only != null && files.isEmpty()) { LinearLayout gone = new LinearLayout(c); gone.setOrientation(VERTICAL); gone.setBackground(T.plate(26)); gone.setPadding(T.dp(16), T.dp(15), T.dp(16), T.dp(16)); addView(gone, new LayoutParams(-1, -1)); head(gone, only, "info"); line(gone, "~/widgets/" + only + ".json isn't there any more", 13, T.DIM, 8); }
        for (String[] f : files) { LinearLayout card = new LinearLayout(c); card.setOrientation(VERTICAL); card.setBackground(T.plate(26)); card.setPadding(T.dp(16), T.dp(15), T.dp(16), T.dp(16)); LayoutParams p = new LayoutParams(-1, only == null ? -2 : -1); p.topMargin = T.dp(getChildCount() == 0 ? 0 : 12); addView(card, p); JSONObject o = json(f[1]); if (o == null) { head(card, f[0], "info"); line(card, "This file isn't valid JSON. Run: sith-widget check " + f[0], 13, T.EMBER, 8); continue; } try { card(card, f[0], o); } catch (RuntimeException e) { line(card, "This widget has a fault. Run: sith-widget check " + f[0], 13, T.EMBER, 8); } }
    }
    private void head(LinearLayout card, String title, String icon) { LinearLayout r = new LinearLayout(c); r.setGravity(Gravity.CENTER_VERTICAL); ImageView i = new ImageView(c); i.setImageDrawable(new Glyph(icon, T.CRIMSON)); LayoutParams q = new LayoutParams(T.dp(18), T.dp(18)); q.rightMargin = T.dp(8); r.addView(i, q); r.addView(T.text(c, title, 14, T.INK)); card.addView(r); }
    private void line(LinearLayout card, String s, float sp, int color, int top) { TextView t = T.text(c, s, sp, color); t.setLineSpacing(T.dp(3), 1); t.setPadding(0, T.dp(top), 0, 0); card.addView(t); }
    private void card(LinearLayout card, String name, JSONObject o) {
        final JSONObject d = data.get(name); head(card, text(o.optString("title", name), d), o.optString("icon", "grid")); if (wrong.containsKey(name)) line(card, wrong.get(name), 12, T.EMBER, 8);
        JSONArray l = o.optJSONArray("show"); if (l == null) return;
        for (int i = 0; i < Math.min(24, l.length()); i++) {
            JSONObject x = l.optJSONObject(i); if (x == null) continue; int col = color(x.optString("color"), 0);
            if (x.has("big")) line(card, text(x.opt("big"), d), 30, col == 0 ? T.INK : col, 10); else if (x.has("text")) line(card, text(x.opt("text"), d), 14, col == 0 ? T.DIM : col, 8);
            else if (x.has("row")) { JSONArray a = x.optJSONArray("row"); if (a == null) continue; LinearLayout r = new LinearLayout(c); r.setPadding(0, T.dp(9), 0, 0); TextView k = T.text(c, text(a.opt(0), d), 14, T.DIM), v = T.text(c, text(a.opt(1), d), 14, col == 0 ? T.INK : col); v.setGravity(Gravity.END); r.addView(k, new LayoutParams(0, -2, 1)); LayoutParams q = new LayoutParams(0, -2, 1.4f); q.leftMargin = T.dp(10); r.addView(v, q); card.addView(r); }
            else if (x.has("bar")) { float v = number(x.opt("bar"), d); if (x.has("label")) { LinearLayout r = new LinearLayout(c); r.setPadding(0, T.dp(10), 0, 0); r.addView(T.text(c, text(x.opt("label"), d), 13, T.DIM), new LayoutParams(0, -2, 1)); r.addView(T.text(c, Float.isNaN(v) ? "…" : Math.round(v) + "%", 13, T.INK)); card.addView(r); } Bar b = new Bar(Float.isNaN(v) ? 0 : v / 100, col == 0 ? T.CRIMSON : col); LayoutParams q = new LayoutParams(-1, T.dp(8)); q.topMargin = T.dp(7); card.addView(b, q); }
            else if (x.has("graph")) { Object a = fill(x.opt("graph"), d); if (a instanceof JSONArray && ((JSONArray) a).length() > 1) { LayoutParams q = new LayoutParams(-1, T.dp(72)); q.topMargin = T.dp(10); card.addView(new Graph((JSONArray) a, col == 0 ? T.EMBER : col), q); } else line(card, "…", 14, T.DIM, 8); }
            else if (x.has("list")) { Object a = fill(x.opt("list"), d); if (a instanceof JSONArray) for (int n = 0; n < Math.min(10, ((JSONArray) a).length()); n++) line(card, text(((JSONArray) a).opt(n), d), 14, col == 0 ? T.INK : col, 8); }
            else if (x.has("buttons")) { JSONArray a = x.optJSONArray("buttons"); if (a == null) continue; LinearLayout r = new LinearLayout(c); r.setPadding(0, T.dp(12), 0, 0); for (int n = 0; n < Math.min(4, a.length()); n++) { final JSONObject b = a.optJSONObject(n); if (b == null) continue; TextView t = T.text(c, text(b.optString("label", "Go"), d), 14, T.INK); t.setGravity(Gravity.CENTER); t.setMaxLines(1); t.setBackground(b.optBoolean("hot") ? T.hot(22) : T.round(T.RAISED, 22, T.LINE)); T.tap(t, () -> press(name, b)); LayoutParams q = new LayoutParams(0, T.dp(48), 1); q.leftMargin = T.dp(n == 0 ? 0 : 8); r.addView(t, q); } card.addView(r); }
            else if (x.has("line")) { View v = new View(c); v.setBackgroundColor(T.LINE); LayoutParams q = new LayoutParams(-1, T.dp(1)); q.topMargin = T.dp(12); card.addView(v, q); }
        }
    }
    private void press(final String name, JSONObject b) {
        if (b.has("run")) { h.toast(b.optString("label", "Working")); final String cmd = b.optString("run"); io.execute(() -> { final String s = run(cmd, 60).trim(); post(() -> { if (!s.isEmpty() && b.optBoolean("say", true)) h.toast(s.length() > 160 ? s.substring(0, 160) : s); ran.remove(name); beat(); }); }); }
        else if (b.has("terminal")) h.terminal(b.optString("label", "Widget"), b.optString("terminal")); else if (b.has("url")) { String u = b.optString("url"); if (u.startsWith("https://") || u.startsWith("http://")) h.start(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
        else if (b.has("open") && h.activity() instanceof MainActivity) ((MainActivity) h.activity()).go(b.optString("open")); else if (b.has("app")) { for (App a : h.apps()) if (a.pkg.equals(b.optString("app")) || a.label.equalsIgnoreCase(b.optString("app"))) { h.launch(a, null); return; } h.toast(b.optString("app") + " isn't installed"); } else { ran.remove(name); beat(); }
    }
    private final class Bar extends View { final float v; final int col; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); Bar(float v, int col) { super(c); this.v = Math.max(0, Math.min(1, v)); this.col = col; } @Override protected void onDraw(Canvas k) { float r = getHeight() / 2f; p.setColor(T.LINE); k.drawRoundRect(0, 0, getWidth(), getHeight(), r, r, p); if (v > 0) { p.setColor(col); k.drawRoundRect(0, 0, Math.max(getHeight(), getWidth() * v), getHeight(), r, r, p); } } }
    private final class Graph extends View {
        final float[] v; final int col; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); final Path line = new Path();
        Graph(JSONArray a, int col) { super(c); this.col = col; int n = Math.min(240, a.length()); v = new float[n]; for (int i = 0; i < n; i++) { double d = a.optDouble(a.length() - n + i, 0); v[i] = Double.isNaN(d) ? 0 : (float) d; } setContentDescription("Graph of " + n + " values"); }
        @Override protected void onDraw(Canvas k) { float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE; for (float x : v) { lo = Math.min(lo, x); hi = Math.max(hi, x); } if (hi - lo < 1e-6f) { hi += 1; lo -= 1; } float w = getWidth(), g = T.dp(3), hh = getHeight() - 2 * g; line.rewind(); for (int i = 0; i < v.length; i++) { float x = i * w / (v.length - 1), y = g + hh * (1 - (v[i] - lo) / (hi - lo)); if (i == 0) line.moveTo(x, y); else line.lineTo(x, y); } p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(T.dp(2)); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(col); k.drawPath(line, p); line.lineTo(w, getHeight()); line.lineTo(0, getHeight()); line.close(); p.setStyle(Paint.Style.FILL); p.setColor(T.alpha(col, .16f)); k.drawPath(line, p); }
    }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); hide(); }
}
