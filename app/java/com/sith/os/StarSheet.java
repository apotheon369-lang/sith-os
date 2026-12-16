package com.sith.os;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Death Star: one file manager for the phone's storage, Sith Linux and Android behind Revan. */
final class StarSheet extends FrameLayout implements Live {
    private static final int FOLDER = 0, FLAT = 1, BIN = 2; private static final String SORT = "starSort", HIDE = "starHidden"; private static final String[] SORTS = {"Name", "Newest", "Largest"};
    private interface Job { String run() throws IOException; }
    private final Context c; private final Host h; private final LinearLayout col, foot; private final FrameLayout body; private final TextView title, note; private final ImageView up; private final HorizontalScrollView trail; private final LinearLayout crumbs; private final ListView list;
    private final ExecutorService io = Executors.newSingleThreadExecutor(), art = Executors.newFixedThreadPool(2); private final LruCache<String, Bitmap> small = new LruCache<String, Bitmap>(6 << 20) { @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };
    private final List<Star.Item> shown = new ArrayList<>(); private final Set<Star.Item> picked = new LinkedHashSet<>(); private final List<Star.Item> held = new ArrayList<>(); private boolean heldMove, awake, home = true, busy; private volatile boolean stop;
    private int zone, mode, turn; private String path = "", flat = ""; private View panel; private EditText writing; private Star.Item written; private String before; private TextView bridgeSays; private final SimpleDateFormat day = new SimpleDateFormat("d MMM yyyy", Locale.getDefault());

    StarSheet(Context c, Host h) {
        super(c); this.c = c; this.h = h; col = column(); col.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), h.insetBottom() + T.dp(10)); addView(col, new LayoutParams(-1, -1));
        LinearLayout top = row(); up = icon("back", "Up", this::up); top.addView(up, new LinearLayout.LayoutParams(T.dp(44), T.dp(48))); title = T.heading(c, "Death Star", 24); title.setMaxLines(1); title.setEllipsize(TextUtils.TruncateAt.END); top.addView(title, new LinearLayout.LayoutParams(0, -2, 1)); top.addView(icon("search", "Search", this::search), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); top.addView(icon("close", "Close", h::dismiss), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); col.addView(top);
        crumbs = row(); trail = new HorizontalScrollView(c); trail.setHorizontalScrollBarEnabled(false); trail.addView(crumbs); col.addView(trail, new LinearLayout.LayoutParams(-1, T.dp(44)));
        body = new FrameLayout(c); col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        list = new ListView(c); list.setDivider(null); list.setSelector(new ColorDrawable(0)); list.setVerticalScrollBarEnabled(false); list.setClipToPadding(false); list.setPadding(0, T.dp(4), 0, T.dp(8)); list.setAdapter(rows); list.setOnItemClickListener((a, v, i, id) -> tapped(shown.get(i))); list.setOnItemLongClickListener((a, v, i, id) -> { if (busy) return true; v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); pick(shown.get(i)); return true; });
        note = T.text(c, "", 14, T.DIM); note.setGravity(Gravity.CENTER); note.setLineSpacing(T.dp(4), 1); note.setPadding(T.dp(30), 0, T.dp(30), T.dp(60)); foot = row(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(8); col.addView(foot, p);
        setOnApplyWindowInsetsListener((v, in) -> { if (Build.VERSION.SDK_INT >= 30) { int k = in.getInsets(android.view.WindowInsets.Type.ime()).bottom; setPadding(0, 0, 0, k > h.insetBottom() ? k - h.insetBottom() : 0); } return in; }); home();
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private ImageView icon(String id, String says, Runnable r) { ImageView v = new ImageView(c); v.setImageDrawable(new Glyph(id, T.INK)); v.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12)); v.setContentDescription(says); T.tap(v, r); return v; }
    private TextView chip(String s, boolean hot, Runnable r) { TextView t = T.text(c, s, 14, T.INK); t.setGravity(Gravity.CENTER); t.setMaxLines(1); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(T.dp(8), 0, T.dp(8), 0); t.setBackground(hot ? T.hot(24) : T.round(T.CARD, 24, T.LINE)); T.tap(t, r); return t; }
    private static LinearLayout.LayoutParams part(int left) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, T.dp(48), 1); p.leftMargin = T.dp(left); return p; }
    private static LinearLayout.LayoutParams wide(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, T.dp(48)); p.topMargin = T.dp(top); return p; }
    private static String size(long b) { return b < 1000 ? b + " B" : b < 1000000 ? b / 1000 + " KB" : b < 1000000000 ? String.format(Locale.ROOT, b < 10000000 ? "%.1f MB" : "%.0f MB", b / 1e6) : String.format(Locale.ROOT, "%.1f GB", b / 1e9); }

    // ---------------------------------------------------------------- home: the station, six kinds, the zones

    private void home() {
        turn++; home = true; picked.clear(); shown.clear(); title.setText("Death Star"); up.setVisibility(GONE); trail.setVisibility(GONE); body.removeAllViews(); foot.removeAllViews();
        ScrollView s = new ScrollView(c); s.setVerticalScrollBarEnabled(false); LinearLayout l = column(); s.addView(l); body.addView(s, new LayoutParams(-1, -1)); File d = android.os.Environment.getDataDirectory(); long all = d.getTotalSpace(), free = d.getUsableSpace();
        LinearLayout hero = row(); final Station st = new Station(all <= 0 ? 0 : (all - free) / (float) all); st.setContentDescription("Find the biggest files"); T.tap(st, () -> st.fire(() -> { if (needPhone()) flat(5); })); hero.addView(st, new LinearLayout.LayoutParams(T.dp(148), T.dp(148)));
        LinearLayout say = column(); TextView n = T.heading(c, size(free), 26); n.setMaxLines(1); say.addView(n); TextView f = T.text(c, "free of " + size(all), 14, T.DIM); f.setPadding(0, T.dp(6), 0, T.dp(12)); say.addView(f); say.addView(T.text(c, "Tap the station to find\nthe biggest files", 13, T.EMBER)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); p.leftMargin = T.dp(16); hero.addView(say, p); hero.setPadding(0, T.dp(6), 0, T.dp(14)); l.addView(hero);
        for (int y = 0; y < 5; y += 3) { LinearLayout r = row(); for (int k = y; k < y + 3; k++) { final int at = k; r.addView(chip(Star.KINDS[k], false, () -> { if (needPhone()) flat(at); }), part(k == y ? 0 : 8)); } p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(y == 0 ? 0 : 8); l.addView(r, p); }
        zone(l, "folder", "Phone storage", Star.phoneAllowed(c) ? "Downloads, pictures, music and the rest" : "Tap to allow Death Star to see your files", T.dp(16), () -> { if (needPhone()) go(Star.PHONE, Star.PHONE_ROOT); });
        boolean lin = Linux.installed(c); zone(l, "terminal", "Linux home", lin ? "Projects and files of Sith Linux" : "Open the terminal once to set up Linux", T.dp(8), () -> { if (lin) go(Star.HOME, "/root"); else h.terminal("Shell", "") ; }); if (lin) zone(l, "gear", "Linux core", "All of Linux. System parts can't be deleted", T.dp(8), () -> go(Star.CORE, "/"));
        bridgeSays = zone(l, "bolt", "Bridge root", "Android's own folders, through Revan", T.dp(8), () -> { if (awake) go(Star.BRIDGE, "/"); else wake(); }); zone(l, "trash", "Trash", "Deleted files wait here for 30 days", T.dp(8), this::bin); bridge();
    }
    private TextView zone(LinearLayout l, String glyph, String name, String about, int top, Runnable r) {
        LinearLayout z = row(); z.setBackground(T.plate(22)); z.setPadding(T.dp(14), T.dp(13), T.dp(14), T.dp(13)); ImageView i = new ImageView(c); i.setImageDrawable(new Glyph(glyph, T.CRIMSON)); z.addView(i, new LinearLayout.LayoutParams(T.dp(26), T.dp(26))); LinearLayout t = column(); t.addView(T.text(c, name, 16, T.INK)); TextView a = T.text(c, about, 12, T.DIM); a.setPadding(0, T.dp(4), 0, 0); t.addView(a); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1); p.leftMargin = T.dp(14); z.addView(t, p); z.setContentDescription(name + ". " + about); T.tap(z, r); p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = top; l.addView(z, p); return a;
    }
    private void bridge() { if (io.isShutdown()) return; art.execute(() -> { final String u = Revan.awake(Linux.key(c)); post(() -> { awake = u != null; if (home && bridgeSays != null) bridgeSays.setText(awake ? "Revan is awake. Android's own folders" : "Revan is asleep. Tap to wake it"); }); }); }
    private void wake() { LinearLayout l = panel("Wake Revan"); say(l, "Revan is Sith OS's own bridge to Android. It opens folders that apps can't see, with the same power a computer has over a cable. It isn't full root.\n\nYou need Wi-Fi and Wireless debugging for a moment, once after each restart.", T.INK); l.addView(chip("Wake Revan", true, () -> { shut(); h.terminal("Revan", "sith-revan start"); }), wide(0)); }
    private boolean needPhone() {
        if (Star.phoneAllowed(c)) return true; LinearLayout l = panel("Allow your files"); say(l, "Android asks you once. On the next screen, switch on access for Sith OS, then come back. Linux can then use your phone's files too, as /sdcard.", T.INK);
        l.addView(chip("Open the switch", true, () -> { shut(); if (Build.VERSION.SDK_INT >= 30) { try { h.activity().startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + c.getPackageName()))); } catch (RuntimeException e) { h.start(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } } else h.activity().requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 81); }), wide(0)); return false;
    }

    // ---------------------------------------------------------------- folders

    private void go(int z, String p) { zone = z; path = p; mode = FOLDER; load(true); }
    private void flat(int kind) { zone = Star.PHONE; mode = FLAT; flat = "" + kind; load(true); }
    private void bin() { mode = BIN; load(true); }
    /** Fills the list for where we are; late answers of an earlier place are ignored. */
    private void load(final boolean fresh) {
        final int mine = ++turn, z = zone, m = mode; final String p = path, f = flat; home = false; picked.clear(); up.setVisibility(VISIBLE); title.setText(m == BIN ? "Trash" : m == FLAT ? f.length() == 1 ? Star.KINDS[f.charAt(0) - '0'] : "Found: " + f.substring(1) : p.equals(Star.top(z)) ? Star.NAMES[z] : p.substring(p.lastIndexOf('/') + 1)); crumbs(); foot(); body.removeAllViews(); body.addView(list, new LayoutParams(-1, -1)); body.addView(note, new LayoutParams(-1, -1)); if (fresh) { shown.clear(); rows.notifyDataSetChanged(); note.setText(""); list.setSelection(0); }
        final Iterator<Boolean> going = new Iterator<Boolean>() { @Override public boolean hasNext() { return mine == turn; } @Override public Boolean next() { return true; } }; if (m == FLAT && f.length() > 1) note.setText("Searching");
        io.execute(() -> { List<Star.Item> l; String bad = null; try { l = m == BIN ? Star.trash(c, h.store()) : m == FLAT ? f.length() == 1 ? Star.kind(c, f.charAt(0) - '0') : Star.search(c, z, p, f.substring(1), going) : Star.list(c, z, p); } catch (IOException e) { l = new ArrayList<>(); bad = e.getMessage(); }
            final int s = h.store().get(SORT, 0); final boolean hid = h.store().get(HIDE, false); if (!hid && m == FOLDER) for (Iterator<Star.Item> i = l.iterator(); i.hasNext(); ) if (i.next().name.startsWith(".")) i.remove(); if (m != FLAT || f.length() > 1) Collections.sort(l, (a, b) -> m == BIN ? Long.compare(b.time, a.time) : a.dir != b.dir ? a.dir ? -1 : 1 : s == 1 ? Long.compare(b.time, a.time) : s == 2 && !a.dir ? Long.compare(b.size, a.size) : a.name.compareToIgnoreCase(b.name));
            final List<Star.Item> got = l; final String why = bad; post(() -> { if (mine != turn) return; shown.clear(); shown.addAll(got); rows.notifyDataSetChanged(); note.setText(why != null ? why : !got.isEmpty() ? "" : m == BIN ? "The trash is empty" : m == FLAT ? "Nothing found" : "This folder is empty"); if (fresh) { list.setAlpha(0); list.setTranslationY(T.dp(14)); list.animate().alpha(1).translationY(0).setDuration(220).setInterpolator(T.OUT).start(); } foot(); }); });
    }
    private void crumbs() {
        crumbs.removeAllViews(); trail.setVisibility(mode == FOLDER ? VISIBLE : GONE); if (mode != FOLDER) return; String top = Star.top(zone), rest = path.equals(top) ? "" : path.substring(top.equals("/") ? 1 : top.length() + 1); crumb(Star.NAMES[zone], top, rest.isEmpty()); String at = top; String[] l = rest.isEmpty() ? new String[0] : rest.split("/"); for (int i = 0; i < l.length; i++) { at = DeathStar.join(at, l[i]); ImageView a = new ImageView(c); a.setImageDrawable(new Glyph("chevron", T.DIM)); crumbs.addView(a, new LinearLayout.LayoutParams(T.dp(14), T.dp(14))); crumb(l[i], at, i == l.length - 1); } trail.post(() -> trail.fullScroll(FOCUS_RIGHT));
    }
    private void crumb(String s, final String p, boolean last) { TextView t = T.text(c, s, 13, last ? T.EMBER : T.DIM); t.setGravity(Gravity.CENTER); t.setPadding(T.dp(7), 0, T.dp(7), 0); if (!last) T.tap(t, () -> go(zone, p)); crumbs.addView(t, new LinearLayout.LayoutParams(-2, T.dp(44))); }
    private void up() { if (busy) return; if (!picked.isEmpty()) { picked.clear(); rows.notifyDataSetChanged(); foot(); return; } if (mode != FOLDER) { if (mode == FLAT && flat.length() > 1) { mode = FOLDER; load(true); } else home(); return; } if (path.equals(Star.top(zone))) home(); else go(zone, DeathStar.parent(path)); }
    /** The bar at the bottom: what fits the moment, three or four things. */
    private void foot() {
        foot.removeAllViews(); if (home) return; List<View> l = new ArrayList<>(); int n = picked.size();
        if (busy) { l.add(chip("Stop", true, () -> stop = true)); }
        else if (mode == BIN) { if (n > 0) { l.add(chip("Bring back " + n, true, this::back1)); l.add(chip("Delete for good", false, () -> sure(new ArrayList<>(picked)))); } else if (!shown.isEmpty()) l.add(chip("Empty the trash", false, () -> sure(new ArrayList<>(shown)))); }
        else if (n > 0) { l.add(chip("Copy", false, () -> hold(false))); l.add(chip("Move", false, () -> hold(true))); l.add(chip("More", false, this::more)); l.add(chip("Delete", true, this::delete)); }
        else if (!held.isEmpty() && mode == FOLDER) { l.add(chip("Cancel", false, () -> { held.clear(); foot(); })); l.add(chip((heldMove ? "Move " : "Copy ") + held.size() + " here", true, this::drop)); }
        else { l.add(chip(SORTS[h.store().get(SORT, 0)], false, () -> { h.store().put(SORT, (h.store().get(SORT, 0) + 1) % 3); load(false); })); if (mode == FOLDER) { boolean hid = h.store().get(HIDE, false); l.add(chip(hid ? "All shown" : "Hidden off", hid, () -> { h.store().put(HIDE, !hid); load(false); })); if (Star.open(zone, path)) l.add(chip("New", true, this::fresh)); } }
        for (int i = 0; i < l.size(); i++) foot.addView(l.get(i), part(i == 0 ? 0 : 8));
    }

    private final BaseAdapter rows = new BaseAdapter() {
        @Override public int getCount() { return shown.size(); } @Override public Object getItem(int i) { return shown.get(i); } @Override public long getItemId(int i) { return i; }
        @Override public View getView(int at, View old, ViewGroup parent) {
            Star.Item i = shown.get(at); LinearLayout r = old instanceof LinearLayout ? (LinearLayout) old : make(); Object[] v = (Object[]) r.getTag(); boolean on = picked.contains(i); ((TextView) v[2]).setText(i.name); int k = i.name.lastIndexOf('.'); String x = k > 0 && i.name.length() - k < 6 ? i.name.substring(k + 1).toUpperCase(Locale.ROOT) : "FILE";
            String say = mode == BIN ? "Deleted " + day.format(new Date(i.time)) : (i.dir ? "Folder" : size(i.size)) + (i.time > 0 ? "  " + day.format(new Date(i.time)) : "") + (i.link ? "  link" : ""); if (mode == FLAT) say += "  in " + DeathStar.parent(i.path).replace(Star.PHONE_ROOT, "").replaceFirst("^/", ""); ((TextView) v[3]).setText(say);
            TextView b = (TextView) v[1]; ImageView p = (ImageView) v[0]; p.setTag(i.path); p.setImageDrawable(on ? new Glyph("check", T.INK) : i.dir ? new Glyph("folder", T.CRIMSON) : null); p.setScaleType(ImageView.ScaleType.CENTER_INSIDE); p.setPadding(T.dp(10), T.dp(10), T.dp(10), T.dp(10)); p.setBackground(on ? T.hot(14) : T.round(i.dir ? T.alpha(T.CRIMSON, .12f) : T.RAISED, 14, 0)); b.setText(on || i.dir ? "" : x); r.getChildAt(0).setBackground(on ? T.round(T.RAISED, 18, T.CRIMSON) : null); r.setContentDescription(i.name + ", " + say + (on ? ", picked" : "")); if (!on && !i.dir && picture(x)) thumb(i, p, b); return r;
        }
    };
    private LinearLayout make() {
        LinearLayout out = column(), r = row(); r.setPadding(T.dp(8), T.dp(7), T.dp(8), T.dp(7)); out.addView(r, new LinearLayout.LayoutParams(-1, -2)); FrameLayout f = new FrameLayout(c); ImageView p = new ImageView(c); p.setClipToOutline(true); f.addView(p, new LayoutParams(-1, -1)); TextView b = T.text(c, "", 10, T.EMBER); b.setGravity(Gravity.CENTER); b.setMaxLines(1); f.addView(b, new LayoutParams(-1, -1)); r.addView(f, new LinearLayout.LayoutParams(T.dp(44), T.dp(44)));
        LinearLayout t = column(); TextView n = T.text(c, "", 15, T.INK); n.setMaxLines(1); n.setEllipsize(TextUtils.TruncateAt.MIDDLE); t.addView(n); TextView s = T.text(c, "", 12, T.DIM); s.setMaxLines(1); s.setEllipsize(TextUtils.TruncateAt.END); s.setPadding(0, T.dp(5), 0, 0); t.addView(s); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -2, 1); q.leftMargin = T.dp(14); r.addView(t, q); out.setTag(new Object[]{p, b, n, s}); return out;
    }
    private static boolean picture(String x) { return x.equals("JPG") || x.equals("JPEG") || x.equals("PNG") || x.equals("WEBP") || x.equals("GIF") || x.equals("HEIC"); }
    private void thumb(final Star.Item i, final ImageView v, final TextView b) {
        if (i.zone == Star.BRIDGE || i.size > 30000000) return; final String k = i.path + i.time; Bitmap m = small.get(k); if (m != null) { dress(v, b, m); return; } if (art.isShutdown()) return;
        art.execute(() -> { try { BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; try (InputStream in = Star.read(c, i)) { BitmapFactory.decodeStream(in, null, o); } int w = T.dp(44), s = 1; while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= w) s *= 2; if (o.outWidth <= 0) return; o.inJustDecodeBounds = false; o.inSampleSize = s; final Bitmap got; try (InputStream in = Star.read(c, i)) { got = BitmapFactory.decodeStream(in, null, o); } if (got != null) post(() -> { small.put(k, got); if (i.path.equals(v.getTag()) && !picked.contains(i)) dress(v, b, got); }); } catch (IOException | RuntimeException | OutOfMemoryError ignored) {} });
    }
    private static void dress(ImageView v, TextView b, Bitmap m) { v.setPadding(0, 0, 0, 0); v.setScaleType(ImageView.ScaleType.CENTER_CROP); v.setImageBitmap(m); b.setText(""); }

    // ---------------------------------------------------------------- doing things

    private void tapped(Star.Item i) { if (busy) return; T.tick(this); if (!picked.isEmpty() || mode == BIN) { pick(i); return; } if (i.dir) { go(i.zone, i.path); return; } open(i); }
    private void pick(Star.Item i) { if (!picked.remove(i)) picked.add(i); rows.notifyDataSetChanged(); foot(); }
    /** One piece of work at a time; what it says at the end is shown, and the list is read again. */
    private void work(final String doing, final Job j) { if (busy) return; busy = true; stop = false; title.setText(doing); foot(); io.execute(() -> { String s; try { s = j.run(); } catch (IOException | RuntimeException e) { s = e instanceof java.nio.file.AccessDeniedException || e.getMessage() == null ? "Android doesn't allow that" : e.getMessage(); } final String end = s; post(() -> { busy = false; if (end != null) h.toast(end); if (!home) load(false); }); }); }
    private static String count(int n) { return n == 1 ? "1 item" : n + " items"; }
    private void hold(boolean move) { held.clear(); held.addAll(picked); heldMove = move; picked.clear(); rows.notifyDataSetChanged(); if (mode != FOLDER) home(); else foot(); h.toast("Open the folder it should go to"); }
    private void drop() {
        final List<Star.Item> l = new ArrayList<>(held); final boolean mv = heldMove; final int z = zone; final String p = path; held.clear(); final long[] last = {0};
        work(mv ? "Moving" : "Copying", () -> { int left = 0, n = 0; for (Star.Item i : l) { final long base = n++; left += Star.put(c, i, z, p, mv, b -> { long now = System.currentTimeMillis(); if (now - last[0] > 250) { last[0] = now; post(() -> { if (busy) title.setText((mv ? "Moving " : "Copying ") + size(b)); }); } return !stop; }); if (stop) return "Stopped after " + n + " of " + l.size(); } return (mv ? "Moved " : "Copied ") + count(l.size()) + (left > 0 ? ". " + left + " links to folders were left out" : ""); });
    }
    private void delete() {
        final List<Star.Item> l = new ArrayList<>(picked); boolean bridge = false; for (Star.Item i : l) bridge |= i.zone == Star.BRIDGE; if (bridge) { sure(l); return; }
        work("Deleting", () -> { for (Star.Item i : l) Star.drop(c, h.store(), i); return count(l.size()) + " moved to the trash"; });
    }
    private void sure(final List<Star.Item> l) { LinearLayout p = panel("Delete for good?"); say(p, (l.size() == 1 ? "“" + l.get(0).name + "”" : count(l.size())) + " can't be brought back after this.", T.INK); LinearLayout r = row(); r.addView(chip("Keep", false, this::shut), part(0)); r.addView(chip("Delete", true, () -> { shut(); work("Deleting", () -> { for (Star.Item i : l) { if (stop) return "Stopped"; Star.gone(c, i.zone, i.path); } return count(l.size()) + " deleted"; }); }), part(8)); p.addView(r); }
    private void back1() { final List<Star.Item> l = new ArrayList<>(picked); work("Bringing back", () -> { for (Star.Item i : l) Star.back(c, i); return count(l.size()) + " back where it was"; }); }
    private void more() {
        final List<Star.Item> l = new ArrayList<>(picked); LinearLayout p = panel(l.size() == 1 ? l.get(0).name : count(l.size())); boolean file = true; for (Star.Item i : l) file &= !i.dir;
        if (l.size() == 1) { final Star.Item i = l.get(0); p.addView(chip("Rename", false, () -> ask("Rename", i.name, "Rename", s -> work("Renaming", () -> { Star.rename(c, i, s); return null; }))), wide(0)); say2(p, Star.NAMES[i.zone] + "\n" + i.path); if (!i.dir) p.addView(chip("Open with another app", false, () -> { shut(); other(i); }), wide(8)); }
        if (file) p.addView(chip("Share", false, () -> { shut(); share(l); }), wide(8)); p.addView(chip("Pick all in this list", false, () -> { shut(); picked.addAll(shown); rows.notifyDataSetChanged(); foot(); }), wide(8));
    }
    private void fresh() {
        final int z = zone; final String p = path; LinearLayout l = panel("New"); l.addView(chip("Folder", true, () -> ask("New folder", "", "Make it", s -> work("Making it", () -> { Star.folder(c, z, p, s); return null; }))), wide(0)); l.addView(chip("Text file", false, () -> ask("New text file", "note.txt", "Make it", s -> work("Making it", () -> { Star.note(c, z, p, s); return null; }))), wide(8));
        if (Star.linux(z)) l.addView(chip("Terminal in this folder", false, () -> { shut(); h.terminal("Shell", "cd '" + p.replace("'", "'\\''") + "' && exec bash -l"); }), wide(8));
    }
    private interface Said { void said(String s); }
    private void ask(String head, String text, String yes, final Said r) {
        LinearLayout l = panel(head); final EditText e = field(text, false); l.addView(e, wide(0)); final Runnable go = () -> { String s = e.getText().toString().trim(); if (s.isEmpty()) return; shut(); r.said(s); }; e.setImeOptions(EditorInfo.IME_ACTION_DONE); e.setOnEditorActionListener((v, a, k) -> { go.run(); return true; }); l.addView(chip(yes, true, go), wide(10)); int d = text.lastIndexOf('.'); e.requestFocus(); e.setSelection(0, d > 0 ? d : text.length()); e.postDelayed(() -> keys().showSoftInput(e, 0), 120);
    }
    private InputMethodManager keys() { return (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE); }
    private EditText field(String s, boolean code) { EditText e = new EditText(c); e.setText(s); e.setTextColor(T.INK); e.setHintTextColor(T.DIM); e.setTextSize(code ? 13 : 16); e.setTypeface(code ? T.mono() : T.body()); e.setBackground(T.round(T.CARD, code ? 20 : 24, T.LINE)); e.setPadding(T.dp(16), code ? T.dp(14) : 0, T.dp(16), code ? T.dp(14) : 0); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (code ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0)); if (code) e.setGravity(Gravity.TOP | Gravity.START); return e; }
    private void search() { if (busy) return; final int z = home || mode == BIN ? Star.PHONE : zone; final String p = home || mode != FOLDER ? Star.top(z) : path; if (z == Star.PHONE && !needPhone()) return; ask("Search in " + (p.equals(Star.top(z)) ? Star.NAMES[z] : p.substring(p.lastIndexOf('/') + 1)), "", "Search", s -> { zone = z; path = p; mode = FLAT; flat = "?" + s; load(true); }); }

    // ---------------------------------------------------------------- opening

    private void open(final Star.Item i) {
        if (i.size > 400000) { other(i); return; } io.execute(() -> {
            final String s = words(i); post(() -> { if (s == null) other(i); else edit(i, s); }); });
    }
    /** The text of a file, or null when it isn't one. */
    private String words(Star.Item i) {
        int d = i.name.lastIndexOf('.'); String m = d < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(i.name.substring(d + 1).toLowerCase(Locale.ROOT)); if (m != null && (m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/") || m.equals("application/pdf"))) return null;
        try (InputStream in = Star.read(c, i)) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) { for (int k = 0; k < n; k++) if (b[k] == 0) return null; o.write(b, 0, n); if (o.size() > 400000) return null; } byte[] all = o.toByteArray(); String s = new String(all, StandardCharsets.UTF_8); return java.util.Arrays.equals(s.getBytes(StandardCharsets.UTF_8), all) ? s : null; } catch (final IOException e) { post(() -> h.toast("" + e.getMessage())); return null; }
    }
    private void edit(Star.Item i, String s) {
        shut(); LinearLayout l = column(); l.setClickable(true); l.setBackgroundColor(T.VOID); l.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), h.insetBottom() + T.dp(10)); LinearLayout r = row(); TextView n = T.heading(c, i.name, 18); n.setMaxLines(1); n.setEllipsize(TextUtils.TruncateAt.MIDDLE); r.addView(n, new LinearLayout.LayoutParams(0, -2, 1)); r.addView(icon("share", "Open with another app", () -> other(i)), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); r.addView(icon("close", "Close", this::back), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); l.addView(r);
        EditText e = field(s, true); e.setHorizontallyScrolling(false); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = T.dp(6); l.addView(e, p); l.addView(chip("Save", true, () -> save(false)), wide(10)); writing = e; written = i; before = s; addView(l, new LayoutParams(-1, -1)); panel = l; l.setAlpha(0); l.setTranslationY(T.dp(40)); l.animate().alpha(1).translationY(0).setDuration(240).setInterpolator(T.OUT).start();
    }
    private void save(final boolean close) { final Star.Item i = written; final String s = writing.getText().toString(); io.execute(() -> { String e = null; try { Star.save(c, i, s.getBytes(StandardCharsets.UTF_8)); } catch (IOException x) { e = x.getMessage() == null ? "It couldn't be saved" : x.getMessage(); } final String bad = e; post(() -> { h.toast(bad == null ? "Saved" : bad); if (bad == null && written == i) { before = s; if (close) { shut(); load(false); } } }); }); }
    private String mime(Star.Item i) { int d = i.name.lastIndexOf('.'); String m = d < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(i.name.substring(d + 1).toLowerCase(Locale.ROOT)); return m == null ? "*/*" : m; }
    private void other(final Star.Item i) { io.execute(() -> { try { final Uri u = Star.uri(c, i); post(() -> h.start(new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime(i)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | (i.zone == Star.BRIDGE ? 0 : Intent.FLAG_GRANT_WRITE_URI_PERMISSION)))); } catch (final IOException e) { post(() -> h.toast("" + e.getMessage())); } }); }
    private void share(final List<Star.Item> l) { io.execute(() -> { final ArrayList<Uri> u = new ArrayList<>(); try { for (Star.Item i : l) u.add(Star.uri(c, i)); } catch (final IOException e) { post(() -> h.toast("" + e.getMessage())); return; } post(() -> { Intent i = new Intent(u.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE).setType(l.size() == 1 ? mime(l.get(0)) : "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); ClipData d = ClipData.newRawUri("", u.get(0)); for (int k = 1; k < u.size(); k++) d.addItem(new ClipData.Item(u.get(k))); i.setClipData(d); if (u.size() == 1) i.putExtra(Intent.EXTRA_STREAM, u.get(0)); else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, u); h.start(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }); }); }

    // ---------------------------------------------------------------- panels

    private LinearLayout panel(String s) {
        shut(); FrameLayout f = new FrameLayout(c); f.setBackgroundColor(T.alpha(T.VOID, .74f)); f.setOnClickListener(v -> shut()); f.setContentDescription("Close"); LinearLayout l = column(); l.setClickable(true); l.setBackground(T.plate(26)); l.setPadding(T.dp(18), T.dp(18), T.dp(18), T.dp(18)); TextView t = T.heading(c, s, 18); t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.MIDDLE); t.setPadding(0, 0, 0, T.dp(14)); l.addView(t);
        LayoutParams p = new LayoutParams(-1, -2, Gravity.BOTTOM); p.setMargins(T.dp(10), 0, T.dp(10), h.insetBottom() + T.dp(10)); f.addView(l, p); addView(f, new LayoutParams(-1, -1)); panel = f; l.setTranslationY(T.dp(60)); l.animate().translationY(0).setDuration(240).setInterpolator(T.OUT).start(); return l;
    }
    private void say(LinearLayout l, String s, int color) { TextView t = T.text(c, s, 14, color); t.setLineSpacing(T.dp(3), 1); t.setPadding(0, 0, 0, T.dp(14)); l.addView(t); }
    private void say2(LinearLayout l, String s) { TextView t = T.text(c, s, 12, T.DIM); t.setLineSpacing(T.dp(3), 1); t.setPadding(T.dp(4), T.dp(12), 0, T.dp(4)); t.setTextIsSelectable(true); l.addView(t); }
    private void shut() { if (panel != null) { keys().hideSoftInputFromWindow(getWindowToken(), 0); removeView(panel); panel = null; writing = null; written = null; } }
    boolean back() {
        if (panel != null) { if (writing != null && !writing.getText().toString().equals(before)) { final View was = panel; final EditText w = writing; final Star.Item i = written; final String b = before; panel = null; LinearLayout l = panel("Keep your changes?"); final View ask = panel; writing = w; written = i; before = b; LinearLayout r = row(); r.addView(chip("Throw away", false, () -> { removeView(was); panel = ask; shut(); }), part(0)); r.addView(chip("Save", true, () -> { removeView(ask); panel = was; save(true); }), part(8)); l.addView(r); ask.setOnClickListener(v -> { removeView(ask); panel = was; }); return true; } shut(); return true; }
        if (busy) { h.toast("Still working. Stop is at the bottom"); return true; } if (home) return false; up(); return true;
    }
    @Override public void onShow() { if (home) home(); else { bridge(); if (!busy && panel == null && picked.isEmpty()) load(false); } requestApplyInsets(); }
    @Override public void onHide() { }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); stop = true; turn++; io.shutdown(); art.shutdown(); }
    @Override public void onApps() {}

    /** The station. The ring is how full the phone is; a tap fires once. */
    private final class Station extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path plates = new Path(), ball = new Path(); private final float full; private Shader body, dish, glow; private float beam = -1, r, m;
        Station(float f) { super(c); full = f; }
        @Override protected void onSizeChanged(int w, int hh, int a, int b) {
            m = w / 2f; r = m * .76f; body = new RadialGradient(m - r * .45f, m - r * .55f, r * 1.8f, new int[]{T.CRIMSON, T.BLOOD, T.VOID}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
            float x = m + r * .36f, y = m - r * .4f, q = r * .3f; dish = new RadialGradient(x + q * .2f, y + q * .3f, q * 1.2f, new int[]{T.EMBER, T.BLOOD, T.VOID}, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP); glow = new LinearGradient(x, y, w, 0, T.EMBER, T.alpha(T.CRIMSON, 0), Shader.TileMode.CLAMP); ball.reset(); ball.addCircle(m, m, r, Path.Direction.CW); plates.reset();
            for (int i = -3; i <= 4; i++) { if (i == 0) continue; float yy = m + i * r * .22f, half = (float) Math.sqrt(Math.max(0, r * r - (yy - m) * (yy - m))); plates.moveTo(m - half, yy); plates.quadTo(m, yy + i * r * .035f, m + half, yy); float step = half * 2 / 7; for (int k = 1; k < 7; k++) { float xx = m - half + step * (k + (i & 1) * .4f); plates.moveTo(xx, yy); plates.lineTo(m + (xx - m) * 1.02f, yy + r * .11f); } }
        }
        void fire(final Runnable then) { if (beam >= 0) return; ValueAnimator a = ValueAnimator.ofFloat(0, 1); a.setDuration(300); a.setInterpolator(T.OUT); a.addUpdateListener(v -> { beam = (float) v.getAnimatedValue(); invalidate(); }); a.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator x) { beam = -1; invalidate(); if (isAttachedToWindow()) then.run(); } }); a.start(); }
        @Override protected void onDraw(Canvas k) {
            float ring = m * .93f, x = m + r * .36f, y = m - r * .4f, q = r * .3f; p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(T.dp(4)); p.setColor(T.LINE); k.drawCircle(m, m, ring, p); p.setColor(full > .9f ? T.EMBER : T.CRIMSON); k.drawArc(m - ring, m - ring, m + ring, m + ring, -90, 360 * full, false, p);
            p.setStyle(Paint.Style.FILL); p.setShader(body); k.drawCircle(m, m, r, p); p.setShader(null); k.save(); k.clipPath(ball); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, T.dp(.8f))); p.setColor(T.alpha(T.VOID, .55f)); k.drawPath(plates, p); p.setStyle(Paint.Style.FILL); p.setColor(T.VOID); k.drawRect(0, m - T.dp(2), m * 2, m + T.dp(2), p); p.setColor(T.alpha(T.EMBER, .5f)); k.drawRect(0, m + T.dp(2), m * 2, m + T.dp(2.6f), p); k.restore();
            p.setColor(T.alpha(T.VOID, .6f)); k.drawCircle(x, y, q * 1.1f, p); p.setShader(dish); k.drawCircle(x, y, q, p); p.setShader(null); p.setColor(T.INK); k.drawCircle(x + q * .15f, y + q * .2f, q * .12f, p);
            if (beam >= 0) { p.setStyle(Paint.Style.STROKE); p.setShader(glow); p.setStrokeWidth(T.dp(5) * (1 - beam * .6f)); k.drawLine(x, y, x + (m * 2 - x) * beam, y - y * beam, p); p.setShader(null); p.setColor(T.alpha(T.INK, 1 - beam)); p.setStrokeWidth(T.dp(1.6f)); k.drawLine(x, y, x + (m * 2 - x) * beam, y - y * beam, p); }
        }
    }
}
