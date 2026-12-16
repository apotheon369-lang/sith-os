package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/** Synthia, the beat studio: Beat, Play, Mix and Master over SynthEngine. */
final class SynthiaSheet extends FrameLayout implements Live {
    private interface Pick { void at(int i); }
    private static final String SAVE = "synthia", TUNING = "synthiaTuning", CLICK = "synthiaClick", CLICK_VOL = "synthiaClickVolume", COUNT = "synthiaCountIn", SONGS = "synthiaSongs", BUFFERS = "synthiaBuffers", AUTO = "synthiaAuto";
    private static final String[] TRACK = {"Kick", "Snare", "Clap", "Hat", "Open", "Perc", "808", "FX", "Bass", "Lead", "Keys", "Pad"};
    private static final String[] TABS = {"Beat", "Song", "FX", "Play", "Mix", "Master"}, SYNTHS = {"Bass", "Lead", "Keys", "Pad"};
    private static final int[] OCT = {36, 60, 48, 48};
    private final Context c; private final Host h; private final SynthEngine e;
    private final FrameLayout stage; private final ImageView playBtn; private final TextView bpm, lag; private final TextView[] tabs = new TextView[6];
    private final ArrayDeque<String> undo = new ArrayDeque<>();
    private View live, beside; private View panel; private int tab, page, synth = 1, octave, track; private boolean lock = true, rec, shown, ticking, busy; private int seenDrops;
    private TextView lagNow;

    SynthiaSheet(Context c, Host h) {
        super(c); this.c = c; this.h = h; e = SynthEngine.get(c);
        e.tuning(h.store().get(TUNING, 4320) / 10f); e.metronome(h.store().get(CLICK, false), h.store().get(CLICK_VOL, 50) / 100f);
        if (!e.playing()) { JSONObject o = h.store().object(SAVE); e.song(o.length() > 0 ? SynthSong.from(o) : first()); }
        e.buffers(h.store().get(BUFFERS, 2)); gridSteps = h.store().get("synthiaGridZoom", 160) / 10f; barDp = h.store().get("synthiaSongZoom", 440) / 10f; UserKits.tidy(c, h.store().get(SAVE, "") + h.store().get(SONGS, "") + e.song().toJson());
        LinearLayout col = column(); col.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), h.insetBottom() + T.dp(8)); addView(col, new LayoutParams(-1, -1));
        LinearLayout top = row(); top.addView(T.heading(c, "Synthia", 26), new LinearLayout.LayoutParams(0, -2, 1));
        lag = chip("Click", () -> { boolean on = !e.metronome(); h.store().put(CLICK, on); e.metronome(on, h.store().get(CLICK_VOL, 50) / 100f); head(); }); lag.setContentDescription("Metronome"); top.addView(lag, new LinearLayout.LayoutParams(-2, T.dp(40)));
        top.addView(icon("gear", "Studio settings", this::settings), new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));
        top.addView(icon("close", "Close", h::dismiss), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); col.addView(top);
        LinearLayout bar = row();
        playBtn = new ImageView(c); playBtn.setPadding(T.dp(14), T.dp(14), T.dp(14), T.dp(14)); playBtn.setBackground(T.plate(26)); T.tap(playBtn, this::toggle); bar.addView(playBtn, new LinearLayout.LayoutParams(T.dp(52), T.dp(52)));
        bpm = chip("", null); bpm.setOnTouchListener(new Tempo()); Arrows ba = new Arrows(); ba.setBounds(0, 0, T.dp(18), T.dp(18)); bpm.setCompoundDrawables(ba, null, null, null); bpm.setPadding(T.dp(10), 0, T.dp(10), 0); bpm.setBackground(T.round(T.CARD, 26, T.LINE)); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, T.dp(52), 1); bl.leftMargin = bl.rightMargin = T.dp(8); bar.addView(bpm, bl);
        TextView sh = chip("Shablam", this::shablam); sh.setTextSize(16); sh.setBackground(T.hot(26)); bar.addView(sh, new LinearLayout.LayoutParams(0, T.dp(52), 1.3f));
        ImageView un = icon("back", "Undo", this::undo); bar.addView(un, new LinearLayout.LayoutParams(T.dp(48), T.dp(52)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(6); col.addView(bar, p);
        stage = new FrameLayout(c); p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = T.dp(10); col.addView(stage, p);
        LinearLayout foot = row(); foot.setBackground(T.round(T.CARD, 26, T.LINE));
        for (int i = 0; i < 6; i++) { final int k = i; tabs[i] = chip(TABS[i], () -> { sampler = null; tab = k; fill(); }); tabs[i].setPadding(0, 0, 0, 0); foot.addView(tabs[i], new LinearLayout.LayoutParams(0, T.dp(52), 1)); }
        p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(10); col.addView(foot, p);
        head(); fill();
    }
    private static SynthSong first() { SynthSong s = SynthSong.fresh(); s.shablam("Trap", 66); return s; }
    private SynthSong s() { return e.song(); }

    // ---------------------------------------------------------------- pieces

    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView chip(String t, Runnable r) { TextView v = T.text(c, t, 14, T.INK); v.setGravity(Gravity.CENTER); v.setMaxLines(1); v.setEllipsize(android.text.TextUtils.TruncateAt.END); v.setPadding(T.dp(14), 0, T.dp(14), 0); if (r != null) T.tap(v, r); return v; }
    private TextView chip(String t, boolean on, Runnable r) { TextView v = chip(t, r); v.setBackground(on ? T.hot(24) : T.round(T.CARD, 24, T.LINE)); v.setSelected(on); return v; }
    private ImageView icon(String id, String says, Runnable r) { ImageView v = new ImageView(c); v.setImageDrawable(new Glyph(id, T.INK)); v.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12)); v.setContentDescription(says); T.tap(v, r); return v; }
    private static LinearLayout.LayoutParams part(float w, int left) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, T.dp(48), w); p.leftMargin = T.dp(left); return p; }
    private static LinearLayout.LayoutParams wide(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, T.dp(48)); p.topMargin = T.dp(top); return p; }

    private void head() {
        lag.setBackground(e.metronome() ? T.hot(20) : T.round(T.CARD, 20, T.LINE)); lag.setTextColor(e.metronome() ? T.INK : T.DIM); lag.setSelected(e.metronome());
        boolean on = e.playing(); playBtn.setImageDrawable(new Glyph(on ? "pause" : "play", on ? T.EMBER : T.INK)); playBtn.setContentDescription(on ? "Pause" : "Play");
        bpm.setText(Math.round(s().bpm) + " BPM"); bpm.setContentDescription(Math.round(s().bpm) + " beats per minute. Drag sideways to change"); setKeepScreenOn(on);
    }
    private void toggle() { if (e.playing() && e.songMode() == (tab == 1)) e.pause(); else if (tab != 1) { e.play(); tick(); } else if (s().songLength() == 0) { h.toast("Tap the timeline to add a pattern first"); return; } else { e.playSong(bar < s().songLength() ? bar : 0); tick(); } head(); if (live != null) live.invalidate(); }
    private final Runnable saver = this::save;
    private void save() { h.store().put(SAVE, s().toJson()); }
    private void changed() { removeCallbacks(saver); postDelayed(saver, 700); }
    private void keep() { undo.push(s().toJson().toString()); while (undo.size() > 12) undo.removeLast(); }
    private void undo() {
        if (undo.isEmpty()) { h.toast("Nothing to undo"); return; }
        try { e.song(SynthSong.from(new JSONObject(undo.pop()))); } catch (JSONException x) { return; }
        changed(); head(); fill();
    }
    private void shablam() {
        String[] n = new String[SynthSong.STYLES.length + 1]; n[0] = "Surprise me"; System.arraycopy(SynthSong.STYLES, 0, n, 1, n.length - 1);
        pick("Pick a style", n, -1, i -> {
            keep(); long seed = System.nanoTime(); s().shablam(i == 0 ? SynthSong.STYLES[(int) Math.floorMod(seed >> 8, (long) SynthSong.STYLES.length)] : n[i], seed); e.kit();
            for (int k = 0; k < 4; k++) e.patch(k, null);
            changed(); if (!e.playing() || e.songMode()) { if (tab == 1) tab = 0; e.play(); } tick(); head(); fill(); h.toast(s().style + " in " + s().key);
        });
    }
    private final class Tempo implements OnTouchListener {
        float x, from;
        @Override public boolean onTouch(View v, MotionEvent m) {
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) { x = m.getX(); from = s().bpm; T.tick(v); v.getParent().requestDisallowInterceptTouchEvent(true); }
            else if (m.getActionMasked() == MotionEvent.ACTION_MOVE) { s().bpm = Math.max(40, Math.min(240, Math.round(from + (m.getX() - x) / T.dp(3)))); bpm.setText(Math.round(s().bpm) + " BPM"); }
            else if (m.getActionMasked() == MotionEvent.ACTION_UP) changed();
            return true;
        }
    }

    // ---------------------------------------------------------------- frames, only while something plays and is seen

    private void tick() { if (shown && !ticking) { ticking = true; Choreographer.getInstance().postFrameCallback(frame); } }
    private int still;
    private final Choreographer.FrameCallback frame = t -> {
        ticking = false; if (!shown) return;
        if (live != null) live.invalidate(); if (beside != null && tab == 1) beside.invalidate();
        if (live instanceof Timeline) ((Timeline) live).follow();
        if (lagNow != null) lagNow.setText(now());
        auto();
        still = SynthiaSheet.this.e.playing() ? 0 : still + 1;
        if (still < 150) tick(); else still = 0;
    };
    private void auto() {
        int d = e.dropouts(); if (d <= seenDrops) return;
        boolean a = h.store().get(AUTO, true); seenDrops = d;
        if (a && e.buffers() < 8) { e.buffers(e.buffers() + 1); h.store().put(BUFFERS, e.buffers()); }
    }

    // ---------------------------------------------------------------- tabs

    private void fill() {
        for (int i = 0; i < 6; i++) { tabs[i].setBackground(i == tab ? T.hot(26) : null); tabs[i].setTextColor(i == tab ? T.INK : T.DIM); tabs[i].setSelected(i == tab); }
        stage.removeAllViews(); live = null; e.allOff();
        LinearLayout l = column(); if (sampler != null) sampler(l); else if (tab == 0) { if (roll) roll(l); else beat(l); } else if (tab == 1) song(l); else if (tab == 2 && strip >= 0) strip(l); else if (tab == 2) { ScrollView sc = new ScrollView(c); sc.setVerticalScrollBarEnabled(false); bin(l); effects(l); sc.addView(l); stage.addView(sc); return; } else if (tab == 3) playing(l); else if (tab == 4) mix(l); else { ScrollView sc = new ScrollView(c); sc.setVerticalScrollBarEnabled(false); master(l); sc.addView(l); stage.addView(sc); return; }
        stage.addView(l, new LayoutParams(-1, -1));
    }
    private void beat(LinearLayout l) {
        page = Math.min(page, s().bars - 1); LinearLayout a = row();
        a.addView(chip("Kit: " + kitName(), false, this::kits), part(1.3f, 0));
        a.addView(chip("Piano roll", true, () -> { roll = true; fill(); }), part(1, 6)); a.addView(chip("Pattern " + (char) ('A' + s().current), false, () -> { String[] n = new String[8]; for (int i = 0; i < 8; i++) n[i] = "Pattern " + (char) ('A' + i) + (empty(i) ? ", empty" : ""); pick("Pattern", n, s().current, i -> { s().current = i; changed(); fill(); }); }), part(.9f, 6)); l.addView(a);
        Grid g = new Grid(); live = g; if (page != (int) ((gridFrom + shownSteps() / 2) / 16)) gridFrom = page * 16; gridAt(gridFrom); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = T.dp(8); l.addView(g, p);
        zoomBar = new Slide("Zoom", 0, 1, .5f, () -> 1 - log(gridSteps, 4, 64), v -> { gridZoom(4 * (float) Math.pow(16, 1 - v), gridFrom + shownSteps() / 2, .5f); g.invalidate(); h.store().put("synthiaGridZoom", Math.round(gridSteps * 10)); }, v -> Math.round(shownSteps()) + " steps"); l.addView(zoomBar, new LinearLayout.LayoutParams(-1, T.dp(44)));
        TextView how = T.text(c, "Drag a hit sideways to make it longer or shorter, up or down for loudness.", 12, T.DIM); how.setPadding(0, 0, 0, T.dp(6)); l.addView(how);
        LinearLayout b = row();
        for (int i = 0; i < 4; i++) { final int k = i; boolean has = i < s().bars;
            TextView t = chip(has ? s().bars > 2 ? "" + (i + 1) : "Bar " + (i + 1) : "+", has && i == page, () -> { if (k >= s().bars) { keep(); addBar(); } else page = k; gridFrom = page * 16; fill(); }); t.setPadding(0, 0, 0, 0); if (!has) { t.setContentDescription("Add a bar"); t.setTextColor(T.DIM); }
            b.addView(t, part(1, i == 0 ? 0 : 6)); if (!has) break; }
        TextView ai = chip("AI", true, this::aiLoop); ai.setPadding(0, 0, 0, 0); ai.setContentDescription("AI drum loop"); LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(T.dp(48), T.dp(48)); ap.leftMargin = T.dp(6); b.addView(ai, ap);
        ImageView tr = icon("trash", "Clear this pattern", () -> { keep(); s().clear(s().current); changed(); if (live != null) live.invalidate(); h.toast("Cleared. Undo brings it back"); }); b.addView(tr, new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); l.addView(b);
    }
    // The song: a brush (pattern) and a length, tapped onto five lanes.
    private static final int HEAD = 128, ROW = 78;
    private String laneName(int l) { SynthSong s = s(); if (!s.laneName[l].isEmpty()) return s.laneName[l]; return s.kind[l] == SynthSong.DRUMS ? "Drums" : s.lanePatch[l] >= 0 ? SynthPatch.NAMES[s.lanePatch[l]] : SynthSong.KINDS[s.kind[l]]; }
    private void addSound() {
        if (s().lanes >= SynthSong.LANES) { h.toast("A song can have 16 sounds"); return; }
        pick("Add a sound", new String[]{"My WAV or MP3", "Drums", "Bass", "Lead", "Keys", "Pad"}, -1, i -> {
            if (i == 0) { loadClip(-1); return; }
            if (i == 1) { keep(); added(s().addLane(SynthSong.DRUMS, -1, "", "")); return; }
            pickPatch(SynthSong.KINDS[i - 1], i - 1, -1, n -> { keep(); added(s().addLane(i - 1, n, "", "")); });
        });
    }
    private void added(int l) { e.clips(); changed(); fill(); if (l >= 0 && lanesUp != null) { final ScrollView v = lanesUp; v.post(() -> v.smoothScrollTo(0, T.dp(RULER + l * ROW))); } }
    /** The synth's own eight sounds first, then the rest. */
    private void pickPatch(String title, int kind, int on, Pick done) {
        final int[] at = new int[32]; String[] n = new String[32]; int k = 0; for (int i = 0; i < 8; i++) at[k++] = (kind - 1) * 8 + i; for (int i = 0; i < 32; i++) if (i / 8 != kind - 1) at[k++] = i; int lit = -1; for (int i = 0; i < 32; i++) { n[i] = SynthPatch.NAMES[at[i]]; if (at[i] == on) lit = i; }
        pick(title + " sound", n, lit, i -> done.at(at[i]));
    }
    private void changeSound(int l) {
        SynthSong s = s(); final int kind = s.kind[l];
        if (kind == SynthSong.AUDIO) loadClip(l); else if (kind == SynthSong.DRUMS) kits();
        else pickPatch(laneName(l), kind, s.lanePatch[l] >= 0 ? s.lanePatch[l] : s.patch[kind - 1], n -> { keep(); s().lanePatch[l] = n; changed(); fill(); });
    }
    private void dropSound(int l) { String n = laneName(l); keep(); s().removeLane(l); e.clips(); changed(); fill(); h.toast(n + " deleted. Undo brings it back"); }
    /** A file from the phone, as a new lane or in place of one's sound. */
    private void loadClip(final int l) {
        if (loading || !(h.activity() instanceof MainActivity)) return; final Context a = c.getApplicationContext();
        ((MainActivity) h.activity()).pickAudio(l < 0, files -> {
            if (files.isEmpty()) return; loading = true; h.toast("Loading");
            new Thread(() -> {
                final List<String[]> got = new ArrayList<>(); String why = ""; for (android.net.Uri u : files) try { got.add(UserKits.clip(a, u)); } catch (IOException | RuntimeException x) { why = x instanceof IOException && x.getMessage() != null ? x.getMessage() : "That file can't be read"; }
                final String say = why; h.activity().runOnUiThread(() -> { loading = false; if (!say.isEmpty()) h.toast(say); if (got.isEmpty()) return; keep(); SynthSong s = s(); int at = l;
                    if (l >= 0 && l < s.lanes && s.kind[l] == SynthSong.AUDIO) { s.laneFile[l] = got.get(0)[0]; s.laneName[l] = got.get(0)[1]; } else for (String[] g : got) at = s.addLane(SynthSong.AUDIO, -1, g[0], g[1]);
                    added(at); if (at < 0) h.toast("A song can have 16 sounds"); else if (l < 0) h.toast("Added. Tap its row to place it"); });
            }, "synthia-clip").start();
        });
    }
    private ScrollView lanesUp; private int lanesAt;
    private static final int[] SPANS = {1, 2, 4, 8};
    private int brush = -1, span = 4, bar, scrolled;
    private void song(LinearLayout l) {
        if (brush < 0) brush = s().current; bar = Math.min(bar, s().songBars - 1);
        LinearLayout a = row(); for (int i = 0; i < 8; i++) { final int k = i; TextView t = chip("" + (char) ('A' + i), i == brush, () -> { brush = k; fill(); }); t.setPadding(0, 0, 0, 0); if (empty(i) && i != brush) t.setTextColor(T.alpha(T.DIM, .55f)); t.setContentDescription("Pattern " + (char) ('A' + i) + (empty(i) ? ", empty" : "")); a.addView(t, part(1, i == 0 ? 0 : 4)); } l.addView(a);
        LinearLayout b = row(); TextView say = T.text(c, "Tap adds", 13, T.DIM); b.addView(say, new LinearLayout.LayoutParams(-2, -2));
        for (int n : SPANS) { TextView t = chip(n == 1 ? "1 bar" : n + " bars", n == span, () -> { span = n; fill(); }); t.setPadding(0, 0, 0, 0); b.addView(t, part(1, 6)); } l.addView(b, wide(6));
        LinearLayout m = row(); m.setGravity(Gravity.TOP); final int tall = T.dp(RULER + Math.max(1, s().lanes) * ROW); Lanes names = new Lanes(); m.addView(names, new LinearLayout.LayoutParams(T.dp(HEAD), tall));
        final HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.setOverScrollMode(OVER_SCROLL_NEVER); sc.setFillViewport(true);
        Timeline t = new Timeline(sc); live = t; beside = names; sc.addView(t, new FrameLayout.LayoutParams(-2, tall)); m.addView(sc, new LinearLayout.LayoutParams(0, tall, 1)); sc.setOnScrollChangeListener((v, x, y, ox, oy) -> scrolled = x); final int to = scrolled; sc.post(() -> sc.scrollTo(to, 0));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = T.dp(8); final ScrollView up = new ScrollView(c); lanesUp = up; up.setVerticalScrollBarEnabled(false); up.setOverScrollMode(OVER_SCROLL_NEVER); up.addView(m, new FrameLayout.LayoutParams(-1, tall)); up.setOnScrollChangeListener((v, x, y, ox, oy) -> lanesAt = y); final int down = lanesAt; up.post(() -> up.scrollTo(0, down)); l.addView(up, p);
        zoomBar = new Slide("Zoom", 0, 1, log(44, 8, 130), () -> log(barDp, 8, 130), v -> { t.zoom(8 * (float) Math.pow(130 / 8f, v), sc.getWidth() / 2f); h.store().put("synthiaSongZoom", Math.round(barDp * 10)); }, v -> { int n = Math.max(1, Math.round((sc.getWidth() > 0 ? sc.getWidth() : T.dp(220)) / (float) T.dp(barDp))); return n + (n == 1 ? " bar" : " bars"); }); l.addView(zoomBar, new LinearLayout.LayoutParams(-1, T.dp(44)));
        TextView hint = T.text(c, s().songLength() == 0 ? "Tap a row to drop pattern " + (char) ('A' + brush) + " in, or let Synthia build the song." : "Tap to add or remove. Drag a clip's right end to resize it. Hold it to edit its pattern.", 12, T.DIM); hint.setPadding(0, 0, 0, T.dp(8)); l.addView(hint);
        LinearLayout d = row(); Object[][] bs = {{"+ Sound", (Runnable) this::addSound}, {"+ Bars", (Runnable) this::addBars}, {"Bar " + (bar + 1), (Runnable) this::barMenu}, {"Build", (Runnable) this::build}};
        for (int i = 0; i < 4; i++) { TextView t2 = chip((String) bs[i][0], i == 0 || i == 3 && s().songLength() == 0, (Runnable) bs[i][1]); t2.setPadding(0, 0, 0, 0); d.addView(t2, part(1, i == 0 ? 0 : 6)); } l.addView(d);
    }
    private void build() {
        final int v = s().current; if (empty(v)) { h.toast("Pattern " + (char) ('A' + v) + " is empty. Make a beat first, or tap Shablam"); return; }
        int other = v; for (int i = 1; i < 8 && other == v; i++) if (!empty((v + i) % 8)) other = (v + i) % 8; final int hook = other;
        pick("Build a song from pattern " + (char) ('A' + v) + (hook == v ? "" : " and " + (char) ('A' + hook)), SynthSong.PLANS, -1, i -> { keep(); s().build(SynthSong.PLAN[i], v, hook); bar = scrolled = 0; changed(); e.playSong(0); tick(); head(); fill(); });
    }
    private void addBars() {
        final int n = s().songBars; String[] q = {"4 empty bars", "8 empty bars", "Copy last 4 bars", "Copy last 8 bars"};
        pick("Add to the end", q, -1, i -> { int k = i % 2 == 0 ? 4 : 8; boolean copy = i > 1; int at = copy ? s().songLength() : n; if (copy && at < k) { h.toast("The song is shorter than " + k + " bars"); return; } edit(s -> s.insert(at, k, copy), at); });
    }
    private interface Edit { boolean on(SynthSong s); }
    private void edit(Edit x, int show) { keep(); if (!x.on(s())) { undo.pop(); h.toast("A song can have " + SynthSong.MAX_BARS + " bars at most"); return; } bar = Math.max(0, Math.min(show, s().songBars - 1)); scrolled = Math.max(0, bar * T.dp(barDp) - T.dp(100)); changed(); fill(); }
    private void barMenu() {
        final int at = bar; String[] q = {"Play from here", "Insert empty bar", "Copy this bar", "Copy 4 bars", "Delete this bar", "Delete 4 bars", "Clear whole song"};
        pick("Bar " + (at + 1), q, -1, i -> {
            if (i == 0) { if (at >= s().songLength()) h.toast("Nothing plays after bar " + s().songLength()); else { e.playSong(at); tick(); head(); } }
            else if (i == 1) edit(s -> s.insert(at, 1, false), at); else if (i == 2) edit(s -> s.insert(at + 1, 1, true), at + 1);
            else if (i == 3) { int k = Math.min(4, s().songBars - at); edit(s -> s.insert(at + k, k, true), at + k); }
            else if (i < 6) edit(s -> { s.remove(at, i == 4 ? 1 : 4); return true; }, at); else edit(s -> { for (byte[] a : s.arr) java.util.Arrays.fill(a, (byte) 0); s.songBars = 16; return true; }, 0);
        });
    }
    private static final int RULER = 34;
    /** How much shows: dp a bar in the song, steps across in the beat grid, and the grid's first step. */
    private float barDp = 44, gridSteps = 16, gridFrom; private Slide zoomBar;
    private int total() { return s().bars * 16; }
    private float shownSteps() { return Math.max(4, Math.min(total(), gridSteps)); }
    private void gridAt(float from) { gridFrom = Math.max(0, Math.min(total() - shownSteps(), from)); page = Math.max(0, Math.min(s().bars - 1, (int) ((gridFrom + shownSteps() / 2) / 16))); }
    /** Zooms the grid around a step that stays where it is on screen. */
    private void gridZoom(float steps, float keep, float part) { gridSteps = Math.max(4, Math.min(64, steps)); gridAt(keep - shownSteps() * part); }
    private static float log(float v, float lo, float hi) { return (float) (Math.log(v / lo) / Math.log(hi / lo)); }
    private boolean empty(int p) { for (byte[] t : s().vel[p]) for (byte v : t) if (v > 0) return false; return true; }
    /** One more bar, starting as a copy of the last. */
    private void addBar() {
        SynthSong s = s(); int n = s.bars;
        for (int q = 0; q < SynthSong.PATTERNS; q++) s.copyBar(q, n - 1, n);
        s.bars = n + 1; page = n; changed();
    }
    private void playing(LinearLayout l) {
        LinearLayout a = row(); a.addView(chip(kitName(), false, this::kits), part(1, 0)); a.addView(chip(brushName(), brushChord != 0, this::chordMenu), part(1, 6));
        a.addView(chip(rec ? "Recording" : "Record", rec, () -> { rec = !rec; if (rec) { keep(); if (!e.playing() || e.songMode()) { if (h.store().get(COUNT, true)) e.playCounted(); else e.play(); tick(); head(); } } fill(); }), part(1, 6)); l.addView(a);
        Pads pads = new Pads(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1.15f); p.topMargin = T.dp(8); l.addView(pads, p);
        LinearLayout b = row(); for (int i = 0; i < 4; i++) { final int k = i; TextView t = chip(SYNTHS[i], i == synth, () -> { synth = k; octave = 0; fill(); }); t.setPadding(0, 0, 0, 0); b.addView(t, part(1, i == 0 ? 0 : 6)); } LinearLayout.LayoutParams q = wide(10); l.addView(b, q);
        LinearLayout d = row(); d.addView(icon("minus", "Octave down", () -> { if (octave > -2) octave--; fill(); }), new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));
        d.addView(chip(SynthPatch.NAMES[s().patch[synth]], false, () -> pick(SYNTHS[synth] + " sound", SynthPatch.NAMES, s().patch[synth], i -> { s().patch[synth] = i; e.patch(synth, null); changed(); fill(); })), part(1.3f, 0));
        d.addView(chip(lock ? "In key" : "All keys", lock, () -> { lock = !lock; fill(); }), part(.8f, 6));
        d.addView(chip(keyName(), false, this::keyMenu), part(.9f, 6));
        d.addView(icon("plus", "Octave up", () -> { if (octave < 2) octave++; fill(); }), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); l.addView(d, wide(6));
        Keys k = new Keys(); p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = T.dp(8); l.addView(k, p);
    }
    private void mix(LinearLayout l) {
        Mixer m = new Mixer(); live = m; l.addView(m, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView t = T.heading(c, TRACK[track], 16); t.setPadding(0, T.dp(10), 0, 0); l.addView(t);
        l.addView(new Slide("Pan", -1, 1, 0, () -> s().pan[track], v -> s().pan[track] = v, v -> Math.abs(v) < .02f ? "Center" : (v < 0 ? "Left " : "Right ") + Math.round(Math.abs(v) * 100)), wide(0));
        l.addView(new Slide("Reverb", 0, 1, 0, () -> s().send[track], v -> s().send[track] = v, SynthiaSheet::pct), wide(0));
        l.addView(new Slide("Echo", 0, 1, 0, () -> s().delay[track], v -> s().delay[track] = v, SynthiaSheet::pct), wide(0));
    }
    private void master(LinearLayout l) {
        Say db = v -> (v > 0 ? "+" : "") + Math.round(v * 10) / 10f + " dB";
        l.addView(T.heading(c, "Tone", 16)); l.addView(new Slide("Low", -12, 12, 0, () -> s().low, v -> s().low = v, db), wide(0)); l.addView(new Slide("Mid", -12, 12, 0, () -> s().mid, v -> s().mid = v, db), wide(0)); l.addView(new Slide("High", -12, 12, 0, () -> s().high, v -> s().high = v, db), wide(0));
        TextView t = T.heading(c, "Finish", 16); t.setPadding(0, T.dp(12), 0, 0); l.addView(t);
        l.addView(new Slide("Width", 0, 2, 1, () -> s().width, v -> s().width = v, SynthiaSheet::pct), wide(0));
        l.addView(new Slide("Swing", 0, .6f, 0, () -> s().swing, v -> s().swing = v, SynthiaSheet::pct), wide(0)); l.addView(new Slide("Level", -12, 0, -1, () -> s().ceiling, v -> s().ceiling = v, db), wide(0));
        t = T.heading(c, "Your songs", 16); t.setPadding(0, T.dp(12), 0, T.dp(8)); l.addView(t);
        LinearLayout a = row(); a.addView(chip("Save a copy", false, this::keepSong), part(1, 0)); a.addView(chip("Open", false, this::openSong), part(1, 8)); l.addView(a);
        LinearLayout b = row(); b.addView(chip("Export WAV", true, () -> export(false)), part(1, 0)); b.addView(chip("Share", false, () -> export(true)), part(1, 8)); l.addView(b, wide(8));
        TextView n = T.text(c, "Exports the whole song, or the pattern if the Song tab is empty. Files go to Music/Synthia. Double tap a slider to reset it.", 12, T.DIM); n.setPadding(0, T.dp(10), 0, T.dp(8)); l.addView(n);
    }
    private static String pct(float v) { return Math.round(v * 100) + "%"; }

    // ---------------------------------------------------------------- piano roll, key and chords

    private boolean roll; private int brushChord, lastLen = 4; // 0 one note, -1 the key's chord, -2 the key's seventh, else a number in CHORDS plus 1
    private static LinearLayout.LayoutParams tall(int i) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, T.dp(62)); p.topMargin = T.dp(i == 0 ? 0 : 8); return p; }
    private int chordFor(int midi, int y) { if (brushChord == 0 || y == 0 && tab != 3 && brushChord < 0) return 0; return brushChord > 0 ? brushChord : Harmony.diatonic(midi, s().root, s().scale, brushChord == -2) + 1; }
    private String brushName() { return brushChord == 0 ? "Single notes" : brushChord == -1 ? "Chords" : brushChord == -2 ? "7th chords" : Harmony.CHORDS[brushChord - 1]; }
    private String keyName() { return SynthSong.NOTES[s().root] + " " + Harmony.SCALES[s().scale]; }
    private void chordMenu() {
        String[] n = new String[Harmony.CHORDS.length + 3]; n[0] = "Single notes"; n[1] = "Chords in key"; n[2] = "7th chords in key"; for (int i = 3; i < n.length; i++) n[i] = Character.toUpperCase(Harmony.CHORDS[i - 3].charAt(0)) + Harmony.CHORDS[i - 3].substring(1);
        pick("One tap plays", n, brushChord <= 0 ? -brushChord : brushChord + 2, i -> { brushChord = i < 3 ? -i : i - 2; fill(); });
    }
    private void keyMenu() {
        pick("Key", SynthSong.NOTES, s().root, 4, r -> { String[] n = new String[Harmony.SCALES.length]; for (int i = 0; i < n.length; i++) n[i] = SynthSong.NOTES[r] + " " + Harmony.SCALES[i];
            pick("Scale", n, s().scale, i -> { keep(); int by = r - s().root; if (by != 0) s().transpose(by); s().key(r, i); changed(); fill(); h.toast(by != 0 ? "Moved your notes to " + n[i] : "Scale: " + n[i]); }); });
    }
    private void progressions() {
        final List<String> g = new ArrayList<>(); for (String[] q : Harmony.PROGRESSIONS) if (!g.contains(q[0])) g.add(q[0]);
        pick("Chord progressions in " + SynthSong.NOTES[s().root], g.toArray(new String[0]), -1, i -> {
            final List<String[]> l = new ArrayList<>(); for (String[] q : Harmony.PROGRESSIONS) if (q[0].equals(g.get(i))) l.add(q); String[] n = new String[l.size()]; for (int k = 0; k < n.length; k++) n[k] = l.get(k)[1] + "\n" + Harmony.spell(l.get(k)[3], s().root);
            pick(g.get(i), n, -1, 1, k -> pick(l.get(k)[1], SynthSong.FEELS, -1, f -> progression(l.get(k), f)));
        });
    }
    private void progression(String[] q, int feel) {
        SynthSong s = s(); List<int[]> ch = Harmony.chords(q[3]); keep();
        if (ch.size() <= 8) { s.key(s.root, Harmony.scale(q[2])); s.chords(s.current, ch, feel); }
        else {
            // twelve bars need three patterns: this one and two empty ones, then laid out in the song
            int[] at = {s.current, -1, -1}; int n = 1; for (int i = 0; i < 8 && n < 3; i++) if (i != s.current && empty(i)) at[n++] = i;
            if (n < 3) { undo.pop(); h.toast("A 12-bar blues needs two empty patterns"); return; }
            s.key(s.root, Harmony.scale(q[2])); s.stretch(s.current); s.copyPattern(at[0], at[1]); s.copyPattern(at[0], at[2]); for (int i = 0; i < 3; i++) s.chords(at[i], ch.subList(i * 4, i * 4 + 4), feel);
            int from = s.songLength(); if (from + 12 <= SynthSong.MAX_BARS) { s.songBars = Math.max(s.songBars, from + 12); for (int i = 0; i < 3; i++) for (int l = 0; l < s.lanes; l++) if (s.kind[l] != SynthSong.AUDIO) s.fill(l, from + i * 4, 4, at[i] + 1); h.toast("12 bars added to the Song tab"); }
        }
        synth = 2; octave = 0; page = 0; changed(); if (!e.playing()) e.play(); tick(); head(); fill();
    }
    private void roll(LinearLayout l) {
        page = Math.min(page, s().bars - 1); LinearLayout a = row(); a.addView(chip("Drum grid", false, () -> { roll = false; fill(); }), part(1.25f, 0)); for (int i = 0; i < 4; i++) { final int k = i; TextView t = chip(SYNTHS[i], i == synth, () -> { synth = k; octave = 0; fill(); }); t.setPadding(0, 0, 0, 0); a.addView(t, part(.8f, 5)); } l.addView(a);
        LinearLayout b = row(); b.addView(chip(keyName(), false, this::keyMenu), part(1, 0)); b.addView(chip(brushName(), brushChord != 0, this::chordMenu), part(1, 6)); b.addView(chip("Progressions", true, this::progressions), part(1.1f, 6)); l.addView(b, wide(6));
        Roll r = new Roll(); live = r; LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = p.bottomMargin = T.dp(8); l.addView(r, p);
        LinearLayout d = row(); for (int i = 0; i < 4; i++) { final int k = i; boolean has = i < s().bars; TextView t = chip(has ? "" + (i + 1) : "+", has && i == page, () -> { if (k >= s().bars) { keep(); addBar(); } else page = k; fill(); }); t.setPadding(0, 0, 0, 0); t.setContentDescription(has ? "Bar " + (i + 1) : "Add a bar"); d.addView(t, part(.7f, i == 0 ? 0 : 5)); if (!has) break; }
        d.addView(chip(lock ? "In key" : "All notes", lock, () -> { lock = !lock; fill(); }), part(1.4f, 5)); d.addView(icon("minus", "Octave down", () -> { if (octave > -2) octave--; fill(); }), new LinearLayout.LayoutParams(T.dp(44), T.dp(48))); d.addView(icon("plus", "Octave up", () -> { if (octave < 2) octave++; fill(); }), new LinearLayout.LayoutParams(T.dp(44), T.dp(48))); l.addView(d);
    }

    // ---------------------------------------------------------------- effects

    private static final String[] BAND = {"Bell", "Low shelf", "High shelf", "Low cut", "High cut"};
    private int band = 2; private TextView bandSay; private Slide bandQ;
    // The sound bin: a button for every sound, and behind each its own effects.
    private int strip = SynthSong.ALL; // -1 the master, else a strip of SynthSong
    private static final int[] BIN = {-1, SynthSong.ALL, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, SynthSong.CLIPS};
    private static final String[] KNOB = {"Volume", "Pan", "Pitch", "Length", "Low cut", "High cut", "Bite", "Drive", "Crush", "Chorus", "Reverb", "Echo"};
    private static String stripName(int i) { return i < 0 ? "Master" : i == SynthSong.ALL ? "All" : i == SynthSong.CLIPS ? "Clips" : TRACK[i]; }
    private void bin(LinearLayout l) {
        for (int y = 0; y < 3; y++) { LinearLayout r = row(); for (int x = 0; x < 5; x++) { final int k = BIN[y * 5 + x]; TextView t = chip(stripName(k), k == strip, () -> { strip = k; fill(); if (k >= 0 && k < 12 && !e.playing()) hearStrip(); }); t.setPadding(0, 0, 0, 0); if (k != strip && k >= 0 && s().touched(k)) t.setTextColor(T.EMBER); t.setContentDescription(stripName(k) + (k < 0 ? " effects on the finished mix" : k == SynthSong.ALL ? " sounds at once" : " effects") + (k >= 0 && s().touched(k) ? ", changed" : "")); r.addView(t, part(1, x == 0 ? 0 : 6)); } l.addView(r, wide(y == 0 ? 0 : 6)); }
    }
    private void hearStrip() { final int i = strip; if (i < 0 || i > 11) return; if (i < 8) { e.pad(i, .9f); return; } final int y = i - 8, n = OCT[y] + s().root; e.noteOn(y, n, .85f); postDelayed(() -> e.noteOff(y, n), 500); }
    private static String knobSays(int k, float v) {
        switch (k) {
            case SynthSong.PLACE: return Math.abs(v - .5f) < .01f ? "Center" : (v < .5f ? "Left " : "Right ") + Math.round(Math.abs(v - .5f) * 200);
            case SynthSong.PITCH: int n = Math.round((v - .5f) * 24); return (n > 0 ? "+" : "") + n;
            case SynthSong.LENGTH: return v > .995f ? "Full" : pct(v);
            case SynthSong.LOWCUT: return v < .005f ? "Off" : Math.round(20 * Math.pow(50, v)) + " Hz";
            case SynthSong.HIGHCUT: if (v > .995f) return "Off"; double f = 200 * Math.pow(100, v); return f < 1000 ? Math.round(f) + " Hz" : Math.round(f / 100) / 10f + " kHz";
            case SynthSong.LEVEL: return Math.round(v * 150) + "%";
            default: return v < .005f ? "Off" : pct(v);
        }
    }
    private void strip(LinearLayout l) {
        bin(l); final int i = strip; final boolean one = i < 12;
        TextView t = T.heading(c, i == SynthSong.ALL ? "All sounds" : i == SynthSong.CLIPS ? "Your own clips" : TRACK[i], 18); t.setPadding(0, T.dp(12), 0, 0); l.addView(t);
        TextView d = T.text(c, i == SynthSong.ALL ? "On top of what each sound has. Nothing you set on one sound is lost." : i == SynthSong.CLIPS ? "Every WAV and MP3 on the Song tab goes through here." : "Only this sound. Turn a knob by dragging up or down, double tap to reset it.", 12, T.DIM); d.setPadding(0, T.dp(2), 0, T.dp(6)); l.addView(d);
        LinearLayout a = row();
        if (one) {
            a.addView(chip("Hear", false, this::hearStrip), part(1, 0)); a.addView(chip("Mute", s().mute[i], () -> { s().mute[i] = !s().mute[i]; changed(); fill(); }), part(1, 6)); a.addView(chip("Solo", s().solo[i], () -> { s().solo[i] = !s().solo[i]; changed(); fill(); }), part(1, 6));
            a.addView(chip(i < 8 ? "Kit" : "Sound", false, () -> { if (i < 8) kits(); else pickPatch(TRACK[i], i - 7, s().patch[i - 8], n -> { keep(); s().patch[i - 8] = n; e.patch(i - 8, null); changed(); fill(); hearStrip(); }); }), part(1, 6));
        }
        a.addView(chip("Reset", false, () -> { keep(); s().resetStrip(i); changed(); fill(); h.toast(stripName(i) + " is back to normal. Undo brings it back"); }), part(1, one ? 6 : 0)); for (int q = 0; q < a.getChildCount(); q++) a.getChildAt(q).setPadding(0, 0, 0, 0); l.addView(a, wide(0));
        for (int y = 0; y < 3; y++) { LinearLayout r = row(); r.setPadding(0, T.dp(6), 0, 0); for (int x = 0; x < 4; x++) { final int k = y * 4 + x; if (i == SynthSong.CLIPS && (k == SynthSong.PITCH || k == SynthSong.LENGTH)) { r.addView(new View(c), knob()); continue; } r.addView(new Knob(KNOB[k], () -> s().knob(i, k), v -> s().knob(i, k, v), v -> knobSays(k, v), SynthSong.knobHome(i, k)), knob()); } l.addView(r, new LinearLayout.LayoutParams(-1, 0, 1)); }
    }
    private void effects(LinearLayout l) {
        band = Math.min(band, Math.max(0, s().eqN - 1)); Curve cv = new Curve(); live = cv; LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, T.dp(210)); cp.topMargin = T.dp(10); l.addView(cv, cp);
        LinearLayout a = row(); bandSay = T.text(c, "", 13, T.INK); a.addView(bandSay, new LinearLayout.LayoutParams(0, -2, 1));
        if (s().eqN > 0) { a.addView(chip(BAND[s().eqType[band]], false, () -> pick("Band " + (band + 1), BAND, s().eqType[band], i -> { keep(); s().eqType[band] = i; if (i > 2) s().eqQ[band] = .7f; changed(); fill(); })), new LinearLayout.LayoutParams(-2, T.dp(48))); a.addView(icon("trash", "Remove this band", () -> { keep(); SynthSong s = s(); for (int i = band; i < s.eqN - 1; i++) { s.eqType[i] = s.eqType[i + 1]; s.eqF[i] = s.eqF[i + 1]; s.eqG[i] = s.eqG[i + 1]; s.eqQ[i] = s.eqQ[i + 1]; } s.eqN--; changed(); fill(); }), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); }
        l.addView(a, wide(4)); if (s().eqN > 0) { bandQ = new Slide("Focus", .2f, 8, 1, () -> Math.min(8, s().eqQ[band]), v -> s().eqQ[band] = v, v -> "Q " + Math.round(v * 10) / 10f); l.addView(bandQ, wide(0)); }
        LinearLayout b = row(); b.addView(chip(s().eqN < SynthSong.BANDS ? "+ Add band  " + s().eqN + "/20" : "20 bands, the most", false, this::addBand), part(1.5f, 0)); b.addView(chip("Flatten", false, () -> { keep(); s().flat(); changed(); fill(); }), part(1, 8)); l.addView(b, wide(2));
        LinearLayout k = row(); k.setPadding(0, T.dp(8), 0, 0); k.addView(new Knob("Compress", () -> s().glue, v -> s().glue = v), knob());
        k.addView(new Knob("Attack", () -> s().attack, v -> s().attack = v, v -> ms(.001 * Math.pow(2, 6.6 * v)), .35f), knob()); k.addView(new Knob("Release", () -> s().release, v -> s().release = v, v -> ms(.03 * Math.pow(2, 5.1 * v)), .35f), knob());
        k.addView(new Knob("Gain", () -> (s().makeup + 12) / 24, v -> s().makeup = Math.abs(v - .5f) < .015f ? 0 : v * 24 - 12, v -> { float d = Math.round((v * 24 - 12) * 10) / 10f; return (d > 0 ? "+" : "") + d + " dB"; }, .5f), knob()); l.addView(k, new LinearLayout.LayoutParams(-1, T.dp(108)));
        k = row(); k.setPadding(0, T.dp(4), 0, 0); k.addView(new Knob("Saturate", () -> s().drive, v -> s().drive = v), knob()); k.addView(new Knob("Chorus", () -> s().chorus, v -> s().chorus = v), knob()); k.addView(new Knob("Phaser", () -> s().phaser, v -> s().phaser = v), knob()); l.addView(k, new LinearLayout.LayoutParams(-1, T.dp(104))); bandRow();
    }
    private static String ms(double s) { return s < .01 ? Math.round(s * 10000) / 10f + " ms" : Math.round(s * 1000) + " ms"; }
    private LinearLayout.LayoutParams knob() { return new LinearLayout.LayoutParams(0, -1, 1); }
    private void bandRow() { if (s().eqN == 0) { bandSay.setText("No bands"); return; } float f = s().eqF[band], g = s().eqG[band]; bandSay.setText("Band " + (band + 1) + "   " + (f < 1000 ? Math.round(f) + " Hz" : Math.round(f / 10) / 100f + " kHz") + (s().eqType[band] < 3 ? "   " + (g > 0 ? "+" : "") + Math.round(g * 10) / 10f + " dB" : "")); if (bandQ != null) bandQ.invalidate(); }
    /** A new band goes into the widest gap. */
    private void addBand() {
        SynthSong s = s(); int n = s.eqN; if (n >= SynthSong.BANDS) return; keep(); float[] f = java.util.Arrays.copyOf(s.eqF, n + 2); f[n] = 20; f[n + 1] = 20000; java.util.Arrays.sort(f); float best = 0, at = 1000; for (int i = 1; i < f.length; i++) if (f[i] / f[i - 1] > best) { best = f[i] / f[i - 1]; at = (float) Math.sqrt(f[i] * f[i - 1]); }
        s.eqType[n] = 0; s.eqF[n] = at; s.eqG[n] = 0; s.eqQ[n] = 1; s.eqN = n + 1; band = n; changed(); fill();
    }

    // ---------------------------------------------------------------- studio settings

    private void settings() {
        LinearLayout l = panel("Studio settings"); l.addView(T.text(c, "Tuning: the A above middle C", 14, T.INK)); int[] hz = {432, 440, 444}; LinearLayout a = row();
        for (int i = 0; i < 3; i++) { final int f = hz[i]; a.addView(chip(f + " Hz", Math.abs(e.tuning() - f) < .05f, () -> { tune(f); settings(); }), part(1, i == 0 ? 0 : 8)); } l.addView(a, wide(8));
        l.addView(new Slide("Fine", 415, 466, 432, e::tuning, this::tune, v -> Math.round(v * 10) / 10f + " Hz"), wide(2));
        l.addView(chip(e.metronome() ? "Metronome is on" : "Metronome is off", e.metronome(), () -> { boolean on = !e.metronome(); h.store().put(CLICK, on); e.metronome(on, h.store().get(CLICK_VOL, 50) / 100f); head(); settings(); }), wide(10));
        l.addView(new Slide("Click", 0, 1, .5f, () -> h.store().get(CLICK_VOL, 50) / 100f, v -> { h.store().put(CLICK_VOL, Math.round(v * 100)); e.metronome(e.metronome(), v); }, SynthiaSheet::pct), wide(2));
        boolean ci = h.store().get(COUNT, true); l.addView(chip(ci ? "Count-in before recording: 1 bar" : "Count-in before recording: off", ci, () -> { h.store().put(COUNT, !ci); settings(); }), wide(2)); l.addView(chip("Sound bin: effects for every sound", true, () -> { shut(); sampler = null; tab = 2; strip = SynthSong.ALL; fill(); }), wide(8)); l.addView(chip("Sound delay", false, this::latency), wide(8));
    }
    private void tune(float hz) { float v = Math.round(hz * 10) / 10f; h.store().put(TUNING, Math.round(v * 10)); e.tuning(v); }

    // ---------------------------------------------------------------- kits and the sampler

    private UserKits.Kit sampler; private int pad; private boolean loading;
    private String kitName() { UserKits.Kit k = UserKits.get(c, s().userKit); return k != null ? k.name : SynthKits.KITS[s().kit]; }
    private void kits() {
        final List<UserKits.Kit> own = UserKits.list(c); final int o = own.size(); String[] n = new String[o + 1 + SynthKits.KITS.length]; int on = -1; n[0] = "+ Make my own kit"; for (int i = 0; i < o; i++) { n[i + 1] = own.get(i).name; if (own.get(i).id.equals(s().userKit)) on = i + 1; } for (int i = 0; i < SynthKits.KITS.length; i++) n[o + 1 + i] = SynthKits.KITS[i]; if (on < 0) on = o + 1 + s().kit;
        pick("Drum kit", n, on, i -> { if (i == 0) { UserKits.Kit k = UserKits.create(c, s().kit); s().userKit = k.id; sampler = k; pad = 0; } else if (i <= o) { s().userKit = own.get(i - 1).id; if (tab != 3) sampler = own.get(i - 1); } else { s().userKit = ""; s().kit = i - o - 1; } e.kit(); changed(); fill(); });
    }
    private void sampler(LinearLayout l) {
        final UserKits.Kit k = sampler; LinearLayout a = row(); a.addView(T.heading(c, k.name, 18), new LinearLayout.LayoutParams(0, -2, 1)); a.addView(icon("trash", "Delete this kit", () -> pick("Delete " + k.name + "?", new String[]{"Keep it", "Delete"}, -1, i -> { if (i == 0) return; UserKits.delete(c, k.id); s().userKit = ""; sampler = null; e.kit(); changed(); fill(); })), new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); a.addView(chip("Done", true, () -> { sampler = null; fill(); }), new LinearLayout.LayoutParams(-2, T.dp(48))); l.addView(a);
        for (int y = 0; y < 2; y++) { LinearLayout r = row(); for (int x = 0; x < 4; x++) { final int i = y * 4 + x; boolean own = !k.sound[i].isEmpty(); TextView t = chip(SynthKits.PADS[i] + "\n" + (own ? k.sound[i] : "built in"), i == pad, () -> { pad = i; e.pad(i, .9f); fill(); }); t.setSingleLine(false); t.setMaxLines(2); t.setTextSize(12); t.setLineSpacing(T.dp(3), 1); t.setPadding(T.dp(6), 0, T.dp(6), 0); if (own && i != pad) t.setTextColor(T.EMBER); LinearLayout.LayoutParams p = part(1, x == 0 ? 0 : 6); p.height = T.dp(64); r.addView(t, p); } LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(8); l.addView(r, p); }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = T.dp(10); p.bottomMargin = T.dp(6); l.addView(new Wave(), p); boolean own = !k.sound[pad].isEmpty();
        if (own) {
            l.addView(new Slide("Pitch", -12, 12, 0, () -> k.pitch[pad], v -> { k.pitch[pad] = Math.round(v); tuned(false); }, v -> (v > 0 ? "+" : "") + Math.round(v)), wide(0)); l.addView(new Slide("Volume", 0, 1.5f, 1, () -> k.gain[pad], v -> { k.gain[pad] = v; tuned(false); }, SynthiaSheet::pct), wide(0));
            LinearLayout b = row(); b.addView(chip("Reverse", k.back[pad], () -> { k.back[pad] = !k.back[pad]; tuned(true); fill(); }), part(1, 0)); b.addView(chip("Built-in sound", false, () -> { k.reset(pad); tuned(false); fill(); }), part(1, 8)); l.addView(b, wide(2));
        }
        LinearLayout b = row(); b.addView(chip(loading ? "Loading" : own ? "Change sound" : "Add a sound", true, () -> load(false)), part(1, 0)); b.addView(chip("Add several", false, () -> load(true)), part(1, 8)); l.addView(b, wide(8));
    }
    private boolean hearIt;
    private UserKits.Kit edited;
    private final Runnable retune = this::retune;
    private void retune() { if (edited == null) return; UserKits.save(c, edited); edited = null; e.kit(); if (hearIt) { hearIt = false; final int i = pad; postDelayed(() -> e.pad(i, .9f), 250); } }
    /** Saves a little after the last change; keeps hold of the kit, so leaving the sampler at once loses nothing. */
    private void tuned(boolean hear) { hearIt |= hear; edited = sampler; removeCallbacks(retune); postDelayed(retune, 200); }
    private void load(final boolean many) {
        if (loading || !(h.activity() instanceof MainActivity)) return; final UserKits.Kit k = sampler; final int from = pad; final Context a = c.getApplicationContext();
        ((MainActivity) h.activity()).pickAudio(many, files -> {
            if (files.isEmpty()) return; loading = true; fill();
            new Thread(() -> {
                int ok = 0; String why = ""; for (int i = 0; i < files.size() && from + i < 8; i++) try { UserKits.put(a, k, from + i, files.get(i)); ok++; } catch (IOException | RuntimeException x) { why = x instanceof IOException && x.getMessage() != null ? x.getMessage() : "That file can't be read"; }
                final int n = ok; final String say = why; h.activity().runOnUiThread(() -> { loading = false; e.kit(); changed(); if (sampler == k) fill(); h.toast(!say.isEmpty() ? n > 0 ? n + " added. One didn't work: " + say : say : n == 1 ? "Sound added" : n + " sounds added"); });
            }, "synthia-load").start();
        });
    }

    // ---------------------------------------------------------------- AI drum loops

    private static final String[] AIS = Ai.PROGRAMS, AI_NAMES = Ai.NAMES;
    private Ai aiRun; private int aiTurn; private String aiWish = "";
    private void aiLoop() {
        LinearLayout l = panel("AI drum loop"); ((LayoutParams) l.getLayoutParams()).gravity = Gravity.TOP; final int who = Math.max(0, Math.min(2, h.store().get("synthiaAi", 0))), bars = h.store().get("synthiaAiBars", 2);
        final android.widget.EditText w = new android.widget.EditText(c); w.setHint("Describe it: dark bouncy trap, busy hats"); w.setText(aiWish); w.setTextSize(15); w.setTextColor(T.INK); w.setHintTextColor(T.DIM); w.setTypeface(T.body()); w.setBackground(T.round(T.CARD, 20, T.LINE)); w.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12)); w.setMaxLines(3); w.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE); w.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(400)}); l.addView(w, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout a = row(); for (int i = 0; i < 3; i++) { final int k = i; TextView t = chip(AI_NAMES[i], i == who, () -> { aiWish = w.getText().toString(); h.store().put("synthiaAi", k); aiLoop(); }); t.setPadding(0, 0, 0, 0); a.addView(t, part(1, i == 0 ? 0 : 6)); } l.addView(a, wide(10));
        LinearLayout b = row(); for (int n : new int[]{1, 2, 4}) { final int k = n; b.addView(chip(n == 1 ? "1 bar" : n + " bars", n == bars, () -> { aiWish = w.getText().toString(); h.store().put("synthiaAiBars", k); aiLoop(); }), part(1, n == 1 ? 0 : 6)); } l.addView(b, wide(8));
        final boolean there = Ai.ready(c, who);
        TextView say = T.text(c, there ? "Replaces the drums of pattern " + (char) ('A' + s().current) + ". Undo brings them back. Uses your own " + AI_NAMES[who] + " account." : AI_NAMES[who] + " isn't set up in the terminal yet. Open it once to install it and sign in, then come back.", 13, T.DIM); say.setLineSpacing(T.dp(3), 1); say.setPadding(0, T.dp(12), 0, T.dp(12)); l.addView(say);
        TextView go = chip(there ? "Make the loop" : "Set up " + AI_NAMES[who], true, () -> { aiWish = w.getText().toString(); ((android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0); if (there) aiAsk(who, bars); else { shut(); h.terminal(AI_NAMES[who], AIS[who]); } }); go.setTextSize(16); l.addView(go, new LinearLayout.LayoutParams(-1, T.dp(52)));
    }
    private void aiAsk(final int who, final int bars) {
        final int turn = ++aiTurn; LinearLayout l = panel(AI_NAMES[who] + " is making your loop"); ((LayoutParams) l.getLayoutParams()).gravity = Gravity.TOP; final TextView t = T.text(c, "This usually takes under a minute.", 14, T.DIM); t.setPadding(0, 0, 0, T.dp(14)); l.addView(t); l.addView(chip("Cancel", false, () -> { aiStop(); aiLoop(); }), wide(0)); panel.setOnClickListener(null); panel.setClickable(true);
        final long from = System.currentTimeMillis(); final Runnable clock = new Runnable() { @Override public void run() { if (turn != aiTurn) return; long s = (System.currentTimeMillis() - from) / 1000; t.setText(s < 4 ? "This usually takes under a minute." : s + " seconds so far"); postDelayed(this, 1000); } }; post(clock);
        aiRun = Ai.ask(c.getApplicationContext(), who, SynthSong.loopPrompt(aiWish, bars), 240, (out, err) -> post(() -> { if (turn == aiTurn) aiDone(who, bars, out, err); }));
    }
    private void aiDone(int who, int bars, String out, String err) {
        aiTurn++; aiRun = null; shut(); keep(); String n = s().loop(out, s().current, bars);
        if (n != null) { e.kit(); gridFrom = page = 0; changed(); if (!e.playing() || e.songMode()) e.play(); tick(); head(); tab = 0; roll = false; fill(); h.toast(n); return; }
        undo.pop(); String all = out + " " + err, why = Ai.trouble(who, all); boolean sign = Ai.signIn(all);
        LinearLayout l = panel("No loop this time"); TextView t = T.text(c, why.endsWith("didn't answer. Try again.") ? AI_NAMES[who] + " didn't answer with a loop. Try again, or describe it in other words." : why, 14, T.INK); t.setLineSpacing(T.dp(3), 1); t.setPadding(0, 0, 0, T.dp(14)); l.addView(t);
        LinearLayout r = row(); if (sign) r.addView(chip("Open " + AI_NAMES[who], true, () -> { shut(); h.terminal(AI_NAMES[who], AIS[who]); }), part(1, 0)); r.addView(chip("Back", !sign, this::aiLoop), part(1, sign ? 8 : 0)); l.addView(r, wide(0));
    }
    private void aiStop() { aiTurn++; Ai a = aiRun; aiRun = null; if (a != null) a.stop(); }

    // ---------------------------------------------------------------- songs and export

    private void keepSong() {
        JSONObject all = h.store().object(SONGS); String base = s().style.isEmpty() ? "My beat" : s().style + " in " + s().key, n = base; for (int i = 2; all.has(n); i++) n = base + " " + i;
        try { all.put(n, s().toJson()); } catch (JSONException x) { return; } h.store().put(SONGS, all); h.toast("Saved as " + n);
    }
    private void openSong() {
        JSONObject all = h.store().object(SONGS); List<String> n = new ArrayList<>(); for (Iterator<String> i = all.keys(); i.hasNext(); ) n.add(i.next());
        if (n.isEmpty()) { h.toast("No saved songs yet"); return; }
        pick("Open a song", n.toArray(new String[0]), -1, i -> { JSONObject o = all.optJSONObject(n.get(i)); if (o == null) return; keep(); e.song(SynthSong.from(o)); changed(); head(); fill(); });
    }
    private void export(final boolean share) {
        if (busy) { h.toast("Still exporting"); return; }
        if (!Shared.ready(h.activity())) return;
        busy = true; h.toast("Exporting"); final Context app = c.getApplicationContext();
        final String name = (s().style.isEmpty() ? "Synthia" : "Synthia " + s().style) + " " + new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.US).format(new java.util.Date()) + ".wav";
        new Thread(() -> {
            Uri u = null; boolean ok = false;
            try { u = Shared.music(app, "Synthia", name, "audio/x-wav", o -> e.export(o, true, null)); ok = true; } catch (IOException | RuntimeException x) { u = null; }
            final boolean done = ok; final Uri at = u;
            h.activity().runOnUiThread(() -> { busy = false; h.toast(done ? "Saved in Music/Synthia" : "The export failed. Is the storage full?"); if (done && share && at != null) h.start(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("audio/x-wav").putExtra(Intent.EXTRA_STREAM, at).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share your beat")); });
        }, "synthia-export").start();
    }

    // ---------------------------------------------------------------- panels from below

    private LinearLayout panel(String title) {
        shut(); FrameLayout f = new FrameLayout(c); f.setBackgroundColor(T.alpha(T.VOID, .72f)); f.setOnClickListener(v -> shut()); f.setContentDescription("Close");
        LinearLayout l = column(); l.setClickable(true); l.setBackground(T.plate(26)); l.setPadding(T.dp(18), T.dp(18), T.dp(18), T.dp(18)); TextView t = T.heading(c, title, 18); t.setPadding(0, 0, 0, T.dp(10)); l.addView(t);
        LayoutParams p = new LayoutParams(-1, -2, Gravity.BOTTOM); p.setMargins(T.dp(10), h.insetTop() + T.dp(40), T.dp(10), h.insetBottom() + T.dp(10)); f.addView(l, p);
        addView(f, new LayoutParams(-1, -1)); panel = f; f.setAlpha(0); f.animate().alpha(1).setDuration(180).setInterpolator(T.OUT).start(); l.setTranslationY(T.dp(60)); l.animate().translationY(0).setDuration(260).setInterpolator(T.OUT).start(); return l;
    }
    private void shut() { if (panel != null) { removeView(panel); panel = null; lagNow = null; } }
    private void pick(String title, String[] n, int on, Pick done) { pick(title, n, on, 2, done); }
    private void pick(String title, String[] n, int on, int cols, Pick done) {
        LinearLayout l = panel(title), g = column(); LinearLayout r = null;
        for (int i = 0; i < n.length; i++) { final int k = i; if (i % cols == 0) { r = row(); g.addView(r, cols == 1 ? tall(i) : wide(i == 0 ? 0 : 8)); } TextView t = chip(n[i], i == on, () -> { shut(); done.at(k); }); if (cols > 2) t.setPadding(0, 0, 0, 0); if (cols == 1) { t.setSingleLine(false); t.setMaxLines(2); t.setLineSpacing(T.dp(4), 1); t.setGravity(Gravity.CENTER_VERTICAL); } LinearLayout.LayoutParams q = part(1, i % cols == 0 ? 0 : 8); if (cols == 1) q.height = -1; r.addView(t, q); }
        for (int i = n.length; i % cols != 0; i++) r.addView(new View(c), part(1, 8));
        ScrollView sc = new ScrollView(c) { @Override protected void onMeasure(int w, int hh) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(T.dp(440), MeasureSpec.AT_MOST)); } }; sc.setVerticalScrollBarEnabled(false); sc.addView(g); l.addView(sc);
    }
    private String now() { float ms = e.latencyMs(); return (ms < 0 ? "Play something to measure the delay" : Math.round(ms) + " ms from touch to sound card") + "\n" + e.dropouts() + (e.dropouts() == 1 ? " dropout" : " dropouts") + " so far"; }
    private void latency() {
        LinearLayout l = panel("Sound delay"); lagNow = T.text(c, now(), 14, T.EMBER); lagNow.setLineSpacing(T.dp(3), 1); l.addView(lagNow); tick();
        l.addView(new Slide("Buffer", 1, 8, 2, () -> (float) e.buffers(), v -> { e.buffers(Math.round(v)); h.store().put(BUFFERS, e.buffers()); }, v -> Math.round(v) + " of 8"), wide(8));
        TextView t = T.text(c, "Lower reacts faster. Higher stops crackles. Bluetooth headphones add a long delay that no app can remove: the phone's speaker or a wire is best for playing live.", 13, T.DIM); t.setLineSpacing(T.dp(3), 1); t.setPadding(0, T.dp(6), 0, T.dp(12)); l.addView(t);
        boolean a = h.store().get(AUTO, true); l.addView(chip(a ? "Auto: raises itself when it crackles" : "Auto is off", a, () -> { h.store().put(AUTO, !a); seenDrops = e.dropouts(); latency(); }), wide(0));
    }
    boolean back() { if (aiRun != null) aiStop(); if (panel != null) { shut(); return true; } if (sampler != null) { sampler = null; fill(); return true; } if (tab == 0 && roll) { roll = false; fill(); return true; } return false; }

    @Override public void onShow() { shown = true; seenDrops = e.dropouts(); e.start(); head(); if (e.playing()) tick(); String in = Linux.loop; if (in != null) { Linux.loop = null; take(in); } }
    /** Music that sith-loop sent, into the pattern it names or the one that is open. */
    private void take(String in) {
        keep(); int p = s().current; try { int k = "ABCDEFGH".indexOf(new JSONObject(in).optString("pattern", "?").toUpperCase(java.util.Locale.ROOT)); if (k >= 0) p = k; } catch (org.json.JSONException ignored) {}
        String n = s().piece(in, p); if (n == null) { undo.pop(); h.toast("There was no music in that"); return; }
        s().current = p; e.kit(); gridFrom = page = 0; changed(); if (!e.playing() || e.songMode()) e.play(); tick(); head(); tab = 0; roll = false; sampler = null; fill(); h.toast(n + ", in pattern " + (char) ('A' + p) + ". Undo brings the old one back");
    }
    @Override public void onHide() { shown = false; rec = false; removeCallbacks(saver); save(); removeCallbacks(retune); hearIt = false; retune(); if (aiRun != null) aiStop(); shut(); e.stop(); setKeepScreenOn(false); Choreographer.getInstance().removeFrameCallback(frame); ticking = false; }
    @Override public void onApps() {}

    // ---------------------------------------------------------------- recording

    private void write(final int t, final int midi, final float v) { write(t, midi, v, 0); }
    private void write(final int t, final int midi, final float v, final int ch) {
        if (!rec || !e.playing() || e.songMode()) return;
        final SynthSong s = s(); final int at = e.step(), n = s.bars * 16, p = e.pattern(); if (at < 0) return;
        final boolean next = e.phase() > .5f; final int st = (at + (next ? 1 : 0)) % n;
        // a step still to come is written once it has passed, or it would sound twice
        postDelayed(() -> { if (t >= 8) { s.note[p][t][st] = (byte) midi; s.chord[p][t - 8][st] = (byte) ch; } else s.cut[p][t][st] = 0; s.ratchet[p][t][st] = 1; s.vel[p][t][st] = (byte) Math.max(1, Math.min(127, Math.round(v * 127))); changed(); }, next ? Math.round(15000 / s.bpm) : 0);
    }

    // ---------------------------------------------------------------- drawn views

    /** The double arrow that marks what can be dragged: the svg path M3 12H21M8 7L3 12L8 17M16 7L21 12L16 17 on a 24 grid. */
    private static final android.graphics.Path ARROW = new android.graphics.Path();
    static { ARROW.moveTo(3, 12); ARROW.lineTo(21, 12); ARROW.moveTo(8, 7); ARROW.lineTo(3, 12); ARROW.lineTo(8, 17); ARROW.moveTo(16, 7); ARROW.lineTo(21, 12); ARROW.lineTo(16, 17); }
    private static Paint pen() { Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.8f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); return p; }
    private static void arrow(Canvas k, Paint pen, float cx, float cy, float size, boolean upright, int color) { pen.setColor(color); k.save(); k.translate(cx, cy); if (upright) k.rotate(90); k.scale(size / 24, size / 24); k.translate(-12, -12); k.drawPath(ARROW, pen); k.restore(); }
    private static final class Arrows extends android.graphics.drawable.Drawable {
        private final Paint pen = pen();
        @Override public void draw(Canvas k) { android.graphics.Rect b = getBounds(); arrow(k, pen, b.exactCenterX(), b.exactCenterY(), b.width(), false, T.EMBER); }
        @Override public void setAlpha(int a) {} @Override public void setColorFilter(android.graphics.ColorFilter f) {} @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
    private abstract class Drawn extends View {
        final Paint pen = pen(), edge = new Paint(Paint.ANTI_ALIAS_FLAG); { edge.setStyle(Paint.Style.STROKE); }
        void arrows(Canvas k, float cx, float cy, float size, boolean upright, int color) { arrow(k, pen, cx, cy, size, upright, color); }
        /** An outline drawn just inside a box. */
        void line(Canvas k, float l, float t, float rr, float b, float rad, float w, int color) { edge.setStrokeWidth(w); edge.setColor(color); r.set(l + w / 2, t + w / 2, rr - w / 2, b - w / 2); k.drawRoundRect(r, rad, rad, edge); }
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG); final RectF r = new RectF();
        Drawn() { super(c); tx.setTypeface(T.body()); tx.setTextSize(T.dp(12)); }
        void box(Canvas k, float l, float t, float rr, float b, float rad, int color) { r.set(l, t, rr, b); p.setColor(color); k.drawRoundRect(r, rad, rad, p); }
        void label(Canvas k, String s, float x, float cy, int color) { tx.setColor(color); k.drawText(s, x, cy - (tx.ascent() + tx.descent()) / 2, tx); }
    }
    /** 12 tracks by 16 steps. Tap turns a step on or off, dragging up or down sets how hard, holding makes a roll; a name mutes. */
    private final class Grid extends Drawn {
        int dt = -1, ds; float y0; int v0; boolean moved, held; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        final Runnable hold = () -> { if (dt < 0 || moved) return; held = true; SynthSong s = s(); int p = s.current; keep(); if (s.vel[p][dt][ds] <= 0) { s.vel[p][dt][ds] = 96; if (dt < 8) s.cut[p][dt][ds] = 0; } s.ratchet[p][dt][ds] = (byte) (s.ratchet[p][dt][ds] % 4 + 1); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); changed(); invalidate(); };
        Grid() { setContentDescription("Beat grid, 12 sounds by 16 steps"); }
        float left() { return T.dp(54); } float rh() { return getHeight() / 12f; } float cw() { return (getWidth() - left()) / shownSteps(); }
        boolean pan, two, size; float from0, lastX; int was, long0; byte[] lens(int t) { return (t < 8 ? s().cut : s().len)[s().current][t]; }
        final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { float part = Math.max(0, Math.min(1, (d.getFocusX() - left()) / (getWidth() - left()))), at = gridFrom + shownSteps() * part; gridZoom(shownSteps() / d.getScaleFactor(), at, part); if (zoomBar != null) zoomBar.invalidate(); invalidate(); return true; }
        });
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int p = s.current, now = e.playing() && e.pattern() == p ? e.step() : -1, first = (int) gridFrom, last = Math.min(total(), (int) Math.ceil(gridFrom + shownSteps())); float x0 = left(), rh = rh(), cw = cw(), g = T.dp(1.5f), rad = T.dp(5), sx = 0, sy = 0; String says = null;
            for (int t = 0; t < 12; t++) {
                float y = t * rh; boolean off = s.mute[t]; label(k, TRACK[t], 0, y + rh / 2, off ? T.alpha(T.DIM, .45f) : T.INK);
                k.save(); k.clipRect(x0, y, getWidth(), y + rh);
                for (int i = first; i < last; i++) {
                    int st = i, v = s.vel[p][t][st]; float x = x0 + (i - gridFrom) * cw, a = x + g, b = x + cw - g, top = y + g, bot = y + rh - g;
                    box(k, a, top, b, bot, rad, i / 4 % 2 == 0 ? T.RAISED : T.CARD); if (i % 16 == 0 && i > 0) { p0(k, x, y, rh); }
                    if (v <= 0 && i == now) box(k, a, top, b, bot, rad, T.alpha(T.INK, .14f));
                }
                for (int i = Math.max(0, s.holder(p, t, first) >= 0 ? s.holder(p, t, first) : first); i < last; i++) {
                    int st = i, v = s.vel[p][t][st]; float x = x0 + (i - gridFrom) * cw, a = x + g, b = x + cw - g, top = y + g, bot = y + rh - g;
                    if (v > 0) {
                        int w0 = s.reach(p, t, st); boolean lit = now >= i && now < i + w0; float end = x + w0 * cw - g;
                        float f = .35f + .65f * v / 127f; int col = lit ? T.INK : off ? T.alpha(T.CRIMSON, .3f) : t < 8 ? T.CRIMSON : T.EMBER; int n = s.ratchet[p][t][st]; float hh = (bot - top) * f, w = (b - a - (n - 1) * g) / n;
                        for (int q = 0; q < n; q++) box(k, a + q * (w + g), bot - hh, a + q * (w + g) + w, bot, Math.min(rad, w / 2), col);
                        if (w0 > 1) box(k, b - rad, bot - hh, end, bot, rad, n > 1 ? T.alpha(col, off ? .2f : .6f) : col);
                        boolean held = size && t == dt && i == ds; if (w0 > 1 || t < 8 && s.cut[p][t][st] > 0 || held) line(k, a, bot - hh, end, bot, rad, T.dp(held ? 2 : 1), held ? T.INK : T.EMBER);
                        float sz = Math.min(T.dp(held ? 18 : 14), Math.min(cw * .85f, rh * .6f)); if (sz >= T.dp(7) && !off) arrows(k, end - sz / 2 - T.dp(1), bot - Math.max(hh / 2, sz / 2), sz, false, lit ? T.VOID : T.INK);
                        if (held) { says = w0 + (w0 == 1 ? " step" : " steps"); sx = a; sy = y > T.dp(26) ? y - T.dp(26) : y + rh; }
                    }
                }
                k.restore();
            }
            if (says != null) { float tw = tx.measureText(says) + T.dp(16), bx = Math.max(x0, Math.min(getWidth() - tw, sx)); box(k, bx, sy, bx + tw, sy + T.dp(24), T.dp(12), T.BLOOD); label(k, says, bx + T.dp(8), sy + T.dp(12), T.INK); }
        }
        void p0(Canvas k, float x, float y, float rh) { box(k, x - T.dp(1), y, x + T.dp(1), y + rh, 0, T.alpha(T.EMBER, .7f)); }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); int p = s.current;
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) { pan = two = size = false; lastX = m.getX(); from0 = gridFrom; }
            if (m.getPointerCount() > 1 && !two) { two = true; removeCallbacks(hold); if ((moved || size) && dt >= 0) { if (size) lens(dt)[ds] = (byte) long0; else s.vel[p][dt][ds] = (byte) was; if (!undo.isEmpty()) undo.pop(); } size = false; dt = -1; }
            pinch.onTouchEvent(m);
            if (two) { if (m.getActionMasked() == MotionEvent.ACTION_UP) post(SynthiaSheet.this::fill); return true; }
            if (dt >= 0 && !moved && !held && m.getActionMasked() == MotionEvent.ACTION_MOVE && !pan && Math.abs(m.getX() - lastX) > slop && Math.abs(m.getX() - lastX) > Math.abs(m.getY() - y0)) { removeCallbacks(hold); if (v0 > 0 && !size) { size = true; keep(); } else if (!size) pan = true; }
            if (size) {
                if (m.getActionMasked() == MotionEvent.ACTION_MOVE) { int was = lens(dt)[ds]; s.size(p, dt, ds, (int) Math.floor(gridFrom + (m.getX() - left()) / cw()) - ds + 1); if (lens(dt)[ds] != was) T.tick(this); }
                else if (m.getActionMasked() == MotionEvent.ACTION_UP || m.getActionMasked() == MotionEvent.ACTION_CANCEL) { changed(); size = false; dt = -1; }
                invalidate(); return true;
            }
            if (pan) { gridAt(from0 - (m.getX() - lastX) / cw()); invalidate(); if (m.getActionMasked() == MotionEvent.ACTION_UP || m.getActionMasked() == MotionEvent.ACTION_CANCEL) { dt = -1; pan = false; post(SynthiaSheet.this::fill); } return true; }
            switch (m.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dt = Math.max(0, Math.min(11, (int) (m.getY() / rh()))); y0 = m.getY(); moved = held = false;
                    if (m.getX() < left()) { s.mute[dt] = !s.mute[dt]; T.tick(this); changed(); dt = -1; invalidate(); return true; }
                    ds = Math.max(0, Math.min(total() - 1, (int) (gridFrom + (m.getX() - left()) / cw()))); { int on = s.holder(p, dt, ds); if (on >= 0) ds = on; } long0 = lens(dt)[ds]; v0 = was = s.vel[p][dt][ds]; postDelayed(hold, 380); return true;
                case MotionEvent.ACTION_MOVE:
                    if (dt < 0 || held) return true; float d = y0 - m.getY(); if (!moved && Math.abs(d) > slop) { moved = true; removeCallbacks(hold); keep(); if (v0 <= 0) { v0 = 96; if (dt < 8) s.cut[p][dt][ds] = 0; } }
                    if (moved) { s.vel[p][dt][ds] = (byte) Math.max(8, Math.min(127, v0 + Math.round(d * 100 / T.dp(120)))); invalidate(); } return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(hold); if (dt >= 0 && !held) { if (!moved) { boolean on = v0 <= 0; s.vel[p][dt][ds] = (byte) (on ? 100 : 0); if (on) { s.ratchet[p][dt][ds] = 1; if (dt < 8) s.cut[p][dt][ds] = 0; } T.tick(this); if (on && !e.playing()) { if (dt < 8) e.pad(dt, .8f); else { final int y = dt - 8, n = s.note[p][dt][ds]; e.noteOn(y, n, .8f); postDelayed(() -> e.noteOff(y, n), 220); } } } changed(); } dt = -1; invalidate(); return true;
                case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); dt = -1; return true;
                default: return true;
            }
        }
    }
    private final class Lanes extends Drawn {
        private final Glyph[] g = {new Glyph("sound", T.INK), new Glyph("edit", T.INK), new Glyph("trash", T.INK)}; int dl = -1, db; float dx, dy; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        Lanes() { setContentDescription("Sounds. Each has mute, solo, change and delete buttons"); }
        float bw() { return (getWidth() - T.dp(6)) / 4f; }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); float rh = T.dp(ROW), w = bw(), b = T.dp(2); if (s.lanes == 0) label(k, "Add a sound", 0, T.dp(RULER) + rh / 2, T.DIM);
            for (int i = 0; i < s.lanes; i++) {
                float y = T.dp(RULER) + i * rh; boolean on = s.heard(i); tx.setTextSize(T.dp(13)); String n = laneName(i); int fit = tx.breakText(n, true, getWidth() - T.dp(10), null); label(k, fit < n.length() ? n.substring(0, Math.max(1, fit - 1)) + "\u2026" : n, T.dp(2), y + T.dp(17), on ? T.INK : T.alpha(T.DIM, .6f));
                for (int q = 0; q < 4; q++) {
                    float x = q * w, t = y + T.dp(31), z = y + rh - T.dp(7); boolean lit = q == 0 ? s.laneMute[i] : q == 1 && s.laneSolo[i]; box(k, x + b, t, x + w - b, z, T.dp(11), lit ? T.CRIMSON : T.RAISED);
                    if (q < 2) { tx.setTextAlign(Paint.Align.CENTER); label(k, q == 0 ? "M" : "S", x + w / 2, (t + z) / 2, lit ? T.INK : T.DIM); tx.setTextAlign(Paint.Align.LEFT); }
                    else { int r2 = T.dp(9), cx = (int) (x + w / 2), cy = (int) ((t + z) / 2); Glyph d = g[q == 2 ? s.kind[i] == SynthSong.AUDIO ? 1 : 0 : 2]; d.setBounds(cx - r2, cy - r2, cx + r2, cy + r2); d.draw(k); }
                }
            }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); int l = (int) Math.floor((m.getY() - T.dp(RULER)) / T.dp(ROW));
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) { dl = l >= 0 && l < s.lanes ? l : -1; db = (m.getY() - T.dp(RULER)) % T.dp(ROW) < T.dp(28) ? 2 : Math.max(0, Math.min(3, (int) (m.getX() / bw()))); dx = m.getX(); dy = m.getY(); return true; }
            if (m.getActionMasked() != MotionEvent.ACTION_UP || dl < 0 || dl >= s.lanes || Math.hypot(m.getX() - dx, m.getY() - dy) > slop) return true;
            T.tick(this); if (db == 0) s.laneMute[dl] = !s.laneMute[dl]; else if (db == 1) s.laneSolo[dl] = !s.laneSolo[dl]; else if (db == 2) { changeSound(dl); return true; } else { dropSound(dl); return true; }
            changed(); invalidate(); if (live != null) live.invalidate(); return true;
        }
    }
    /** Bars across, lanes down. The same pattern side by side is drawn as one clip, marked where it starts over. */
    private final class Timeline extends Drawn {
        final HorizontalScrollView sc; float cw = T.dp(barDp); final float top = T.dp(RULER); boolean two;
        final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { zoom(barDp * d.getScaleFactor(), d.getFocusX() - sc.getScrollX()); if (zoomBar != null) zoomBar.invalidate(); return true; }
        });
        /** Zooms around a place on the visible part, in px from its left. */
        void zoom(float dp, float at) {
            float bar0 = (sc.getScrollX() + at) / cw; barDp = Math.max(8, Math.min(130, dp)); cw = T.dp(barDp); final int x = Math.max(0, Math.round(bar0 * cw - at)); scrolled = x;
            getLayoutParams().width = -2; requestLayout(); invalidate(); sc.post(() -> sc.scrollTo(x, 0));
        }
        final android.view.GestureDetector taps = new android.view.GestureDetector(c, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent m) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent m) { tap(m.getX(), m.getY()); return true; }
            @Override public void onLongPress(MotionEvent m) {
                int b = (int) (m.getX() / cw), l = lane(m.getY()); if (l < 0 || b >= s().songBars || s().arr[l][b] == 0 || s().kind[l] == SynthSong.AUDIO) return;
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); s().current = s().arr[l][b] - 1; page = s().barOf(l, b); tab = 0; changed(); post(SynthiaSheet.this::fill);
            }
        });
        Timeline(HorizontalScrollView sc) { this.sc = sc; tx.setTextAlign(Paint.Align.LEFT); setContentDescription("Song timeline, " + s().songBars + " bars by " + s().lanes + " sounds"); }
        @Override protected void onMeasure(int w, int hh) { setMeasuredDimension(Math.max(getSuggestedMinimumWidth(), (int) (s().songBars * cw)), MeasureSpec.getSize(hh)); }
        /** -1 is the ruler, -2 nothing. */
        int lane(float y) { if (y < top) return -1; int l = (int) ((y - top) / T.dp(ROW)); return l < s().lanes ? l : -2; }
        void tap(float x, float y) {
            SynthSong s = s(); int b = (int) (x / cw), l = lane(y); if (b < 0 || b >= s.songBars || l == -2) return; T.tick(this);
            if (l < 0) { bar = b; if (e.playing() && e.songMode() && b < s.songLength()) e.playSong(b); fill(); return; }
            keep(); int was = s.arr[l][b]; boolean first = s.songLength() == 0;
            if (was == brush + 1) { int n = 0; while (n < span && b + n < s.songBars && s.arr[l][b + n] == was) n++; s.fill(l, b, n, 0); } else s.fill(l, b, span, brush + 1);
            changed(); if (first || s.songLength() == 0) fill(); else invalidate();
        }
        // a clip held by its right end: lane, first bar, end, pattern, and the lane as it was
        int rl = -1, rf, rt, rc; float rx; boolean sizing; byte[] base; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        private void grab(float x, float y) {
            SynthSong s = s(); rl = -1; sizing = false; int l = lane(y), b = (int) (x / cw); if (l < 0 || b < 0 || b >= s.songBars) return; byte[] a = s.arr[l];
            if (a[b] == 0) { if (b == 0 || a[b - 1] == 0 || x - b * cw > T.dp(10)) return; b--; }
            int t = b; while (t < s.songBars && a[t] == a[b]) t++; int f = b; while (f > 0 && a[f - 1] == a[b]) f--;
            if (t * cw - x > Math.min(T.dp(30), (t - f) * cw * .5f)) return;
            rl = l; rf = f; rt = t; rc = a[b]; rx = x; base = a.clone(); getParent().requestDisallowInterceptTouchEvent(true);
        }
        private boolean resize(MotionEvent m) {
            SynthSong s = s(); int a = m.getActionMasked(); if (rl < 0 || rl >= s.lanes) return false;
            if (a == MotionEvent.ACTION_MOVE) {
                if (!sizing && Math.abs(m.getX() - rx) > slop) { sizing = true; keep(); MotionEvent x = MotionEvent.obtain(m); x.setAction(MotionEvent.ACTION_CANCEL); taps.onTouchEvent(x); x.recycle(); }
                if (!sizing) return false; int most = rt; while (most < s.songBars && base[most] == 0) most++;
                int to = Math.max(rf + 1, Math.min(most, Math.round(m.getX() / cw))); byte[] r = s.arr[rl]; int old = r[to - 1] == rc && (to >= s.songBars || r[to] != rc) ? to : -1;
                System.arraycopy(base, 0, r, 0, r.length); for (int b = rf; b < Math.max(rt, to); b++) r[b] = (byte) (b < to ? rc : 0); if (old != to) T.tick(this); invalidate(); return true;
            }
            boolean was = sizing; if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { rl = -1; sizing = false; if (was) { changed(); invalidate(); } } return was;
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) { two = false; grab(m.getX(), m.getY()); }
            if (m.getPointerCount() > 1 && rl >= 0) { if (sizing) { System.arraycopy(base, 0, s().arr[rl], 0, base.length); if (!undo.isEmpty()) undo.pop(); invalidate(); } rl = -1; sizing = false; }
            if (resize(m)) return true;
            if (m.getPointerCount() > 1 && !two) { two = true; getParent().requestDisallowInterceptTouchEvent(true); MotionEvent x = MotionEvent.obtain(m); x.setAction(MotionEvent.ACTION_CANCEL); taps.onTouchEvent(x); x.recycle(); }
            pinch.onTouchEvent(m); return two || taps.onTouchEvent(m);
        }
        void follow() { int st = e.songStep(); if (!e.playing() || st < 0) return; float x = st / 16f * cw; int v = sc.getScrollX(), w = sc.getWidth(); if (w > 0 && (x < v || x > v + w - cw)) sc.scrollTo((int) Math.max(0, x - cw), 0); }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int n = s.songBars, end = s.songLength(), a = Math.max(0, (int) (sc.getScrollX() / cw)), z = Math.min(n, (int) ((sc.getScrollX() + sc.getWidth()) / cw) + 1); float rh = T.dp(ROW), g = T.dp(1.5f), rad = T.dp(9);
            int every = cw >= T.dp(26) ? 1 : cw >= T.dp(13) ? 2 : 4; for (int b = a; b < z; b++) { float x = b * cw; if (b % every != 0 && b != bar) continue; if (b == bar) box(k, x + g, T.dp(3), x + Math.max(cw, T.dp(24)) - g, top - T.dp(5), T.dp(12), T.BLOOD); if (b != bar && Math.abs(b - bar) * cw < T.dp(24)) continue; label(k, "" + (b + 1), x + Math.min(T.dp(8), cw * .2f), top / 2 - T.dp(1), b == bar ? T.INK : b % 4 == 0 && b < end ? T.EMBER : T.DIM); }
            for (int b = a; b < z; b++) { boolean any = false; for (int l = 0; l < s.lanes && !any; l++) any = s.arr[l][b] != 0 && s.heard(l); if (any) box(k, b * cw, top - T.dp(4), (b + 1) * cw + 1, top - T.dp(1), 0, T.EMBER); }
            for (int l = 0; l < s.lanes; l++) {
                boolean audio = s.kind[l] == SynthSong.AUDIO, heard = s.heard(l);
                float y = top + l * rh + g, y2 = top + (l + 1) * rh - g;
                for (int b = a; b < z; b++) if (s.arr[l][b] == 0) box(k, b * cw + g, y, (b + 1) * cw - g, y2, rad, b / 4 % 2 == 0 ? T.RAISED : T.CARD);
                for (int b = a; b < z; ) {
                    int c0 = s.arr[l][b]; if (c0 == 0) { b++; continue; }
                    int f = b; while (f > 0 && s.arr[l][f - 1] == c0) f--; int t = b; while (t < n && s.arr[l][t] == c0) t++;
                    boolean on = c0 == brush + 1, full = audio || s.plays(c0 - 1, s.kind[l]); box(k, f * cw + g, y, t * cw - g, y2, rad, !full ? T.VOID : !heard ? T.alpha(T.BLOOD, .45f) : on ? T.CRIMSON : T.BLOOD);
                    boolean held = sizing && l == rl && f == rf; line(k, f * cw + g, y, t * cw - g, y2, rad, T.dp(held ? 3 : full && heard ? 2 : 1), held || on && heard && full ? T.INK : heard && full ? T.EMBER : T.DIM);
                    if (t <= z && (t - f) * cw >= T.dp(26)) { float ax = t * cw - g - T.dp(13), ay = y2 - T.dp(13); box(k, ax - T.dp(10), ay - T.dp(9), ax + T.dp(10), ay + T.dp(9), T.dp(9), T.alpha(T.VOID, .6f)); arrows(k, ax, ay, T.dp(15), false, T.INK); }
                    if (audio) { k.save(); k.clipRect(f * cw + g, y, t * cw - g, y2); label(k, laneName(l), f * cw + T.dp(10), (y + y2) / 2, T.INK); k.restore(); b = t; continue; }
                    for (int q = f; q < t; q += s.bars) { if (q > f) box(k, q * cw - g / 2, y + T.dp(6), q * cw + g / 2, y2 - T.dp(6), 0, T.alpha(T.INK, .35f)); label(k, "" + (char) ('A' + c0 - 1), q * cw + T.dp(10), y + T.dp(14), T.INK); }
                    notes(k, s, s.kind[l], c0 - 1, Math.max(a, f), Math.min(z, t), f, y + T.dp(25), y2 - T.dp(6)); b = t;
                }
            }
            int st = e.playing() && e.songMode() ? e.songStep() : -1; if (st >= 0) { float x = (st + e.phase()) / 16f * cw; box(k, x - T.dp(1), T.dp(3), x + T.dp(1), getHeight(), 0, T.INK); }
        }
        /** A little of what the clip plays. */
        void notes(Canvas k, SynthSong s, int l, int p0, int from, int to, int first, float y, float y2) {
            if (y2 - y < T.dp(8)) return; float q = cw / 16; int col = T.alpha(T.INK, .55f); p.setColor(col);
            for (int b = from; b < to; b++) for (int i = 0; i < 16; i++) {
                int st = (b - first) % s.bars * 16 + i; float x = b * cw + i * q;
                if (l == 0) { for (int t = 0; t < 8; t++) if (s.vel[p0][t][st] > 0) { float yy = y + (y2 - y) * t / 8; k.drawRect(x, yy, x + q * .8f, yy + (y2 - y) / 11, p); } }
                else if (s.vel[p0][7 + l][st] > 0) { float yy = y2 - (y2 - y) * Math.max(0, Math.min(1, (s.note[p0][7 + l][st] - 24) / 72f)); k.drawRect(x, yy - T.dp(1.5f), Math.min(to * cw, x + q * Math.min(16, s.len[p0][7 + l][st])) - 1, yy + T.dp(1.5f), p); }
            }
        }
    }
    /** Notes over time for one synth. Tap adds, tap again removes, drag a note sideways for its length or up and down for its pitch. */
    private final class Roll extends Drawn {
        final int rows = lock ? 15 : 25, y = synth, t = 8 + y, base = OCT[y] + octave * 12; final int[] notes = new int[rows + 1]; final float left = T.dp(40);
        int hit = -1; boolean fresh, moved, wide; float x0, y0; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        Roll() {
            setContentDescription("Piano roll for " + SYNTHS[y]); int[] sc = Harmony.STEPS[lock ? s().scale : 23]; int r = lock ? s().root : 0;
            for (int i = 0; i <= rows; i++) notes[i] = Math.min(120, base + r + i / sc.length * 12 + sc[i % sc.length]);
        }
        float rh() { return getHeight() / (float) rows; } float cw() { return (getWidth() - left) / 16f; }
        /** Where a pitch stands, in rows from the bottom; between rows when it isn't in the scale. */
        float place(int n) { if (n < notes[0] || n > notes[rows - 1]) return -1; for (int i = 0; i < rows; i++) if (n < notes[i + 1]) return i + (n - notes[i]) / (float) (notes[i + 1] - notes[i]); return -1; }
        int row(float yy) { return Math.max(0, Math.min(rows - 1, rows - 1 - (int) (yy / rh()))); }
        int step(float x) { return page * 16 + Math.max(0, Math.min(15, (int) ((x - left) / cw()))); }
        int find(int st, int r) {
            SynthSong s = s(); int pt = s.current;
            for (int a = st; a >= 0; a--) { if (s.vel[pt][t][a] <= 0 || a + s.len[pt][t][a] <= st) continue; int ch = s.chord[pt][y][a]; for (int iv : ch == 0 ? new int[]{0} : Harmony.TONES[ch - 1]) { float q = place(s.note[pt][t][a] + iv); if (q >= 0 && Math.round(q) == r) return a; } }
            return -1;
        }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int pt = s.current; float rh = rh(), cw = cw(), g = T.dp(.75f); tx.setTextSize(Math.min(T.dp(12), rh * .7f));
            for (int i = 0; i < rows; i++) {
                float a = (rows - 1 - i) * rh; int n = notes[i]; boolean tonic = Math.floorMod(n - s.root, 12) == 0, in = Harmony.in(n, s.root, s.scale);
                box(k, 0, a + g, left - T.dp(3), a + rh - g, T.dp(5), tonic ? T.BLOOD : in ? T.RAISED : T.CARD); label(k, SynthSong.NOTES[n % 12] + (tonic ? n / 12 - 1 : ""), T.dp(6), a + rh / 2, in ? T.INK : T.DIM);
                p.setColor(tonic ? T.alpha(T.BLOOD, .45f) : in ? T.CARD : T.VOID); k.drawRect(left, a + g, getWidth(), a + rh - g, p);
            }
            for (int i = 0; i <= 16; i++) { p.setColor(i % 4 == 0 ? T.alpha(T.INK, .2f) : T.LINE); float x = left + i * cw; k.drawRect(x - g, 0, x + g, getHeight(), p); }
            int from = page * 16;
            for (int a = Math.max(0, from - 63); a < from + 16; a++) {
                if (s.vel[pt][t][a] <= 0 || a + s.len[pt][t][a] <= from) continue; int ch = s.chord[pt][y][a]; float x = left + Math.max(0, a - from) * cw, z = left + Math.min(16, a - from + s.len[pt][t][a]) * cw; int low = -1;
                for (int iv : ch == 0 ? new int[]{0} : Harmony.TONES[ch - 1]) { float q = place(s.note[pt][t][a] + iv); if (q < 0) continue; float top = (rows - 1 - q) * rh; box(k, x + g, top + g, z - g, top + rh - g, T.dp(5), iv == 0 ? T.CRIMSON : T.EMBER); if (low < 0) { low = 1; if (ch > 0 && z - x > T.dp(24)) label(k, Harmony.name(s.note[pt][t][a], ch - 1), x + T.dp(5), top + rh / 2, T.INK); }
                    float sz = Math.min(T.dp(16), rh * .8f); if (iv == 0 && a - from + s.len[pt][t][a] <= 16 && z - x > sz + T.dp(2)) arrows(k, z - sz / 2 - T.dp(3), top + rh / 2, sz, false, T.INK); }
            }
            int now = e.playing() && (e.pattern() == pt || e.songMode()) ? e.step() - from : -1; if (now >= 0 && now < 16) { float x = left + (now + e.phase()) * cw; box(k, x - T.dp(1), 0, x + T.dp(1), getHeight(), 0, T.INK); }
        }
        void hear(int a) { if (e.playing()) return; SynthSong s = s(); final int n = s.note[s.current][t][a], ch = s.chord[s.current][y][a]; e.chordOn(y, n, ch, .8f); postDelayed(() -> e.chordOff(y, n, ch), 260); }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); int pt = s.current, st = step(m.getX()), r = row(m.getY());
            switch (m.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    hit = -1; if (m.getX() < left) { int n = notes[r], ch = chordFor(n, y); e.chordOn(y, n, ch, .8f); postDelayed(() -> e.chordOff(y, n, ch), 300); return true; }
                    x0 = m.getX(); y0 = m.getY(); moved = false; keep(); hit = find(st, r); fresh = hit < 0;
                    if (fresh) { hit = st; s.note[pt][t][st] = (byte) notes[r]; s.chord[pt][y][st] = (byte) chordFor(notes[r], y); s.len[pt][t][st] = (byte) Math.min(lastLen, s.bars * 16 - st); s.ratchet[pt][t][st] = 1; s.vel[pt][t][st] = 100; T.tick(this); hear(st); }
                    invalidate(); return true;
                case MotionEvent.ACTION_MOVE:
                    if (hit < 0) return true; float dx = Math.abs(m.getX() - x0), dy = Math.abs(m.getY() - y0); if (!moved && Math.max(dx, dy) > slop) { moved = true; wide = dx >= dy; }
                    if (moved && wide) { lastLen = Math.max(1, Math.min(64, st - hit + 1)); s.len[pt][t][hit] = (byte) lastLen; }
                    else if (moved && s.note[pt][t][hit] != notes[r]) { s.note[pt][t][hit] = (byte) notes[r]; if (s.chord[pt][y][hit] > 0 && brushChord != 0) s.chord[pt][y][hit] = (byte) chordFor(notes[r], y); hear(hit); }
                    invalidate(); return true;
                case MotionEvent.ACTION_UP: if (hit >= 0) { if (!fresh && !moved) { s.vel[pt][t][hit] = 0; s.chord[pt][y][hit] = 0; T.tick(this); } changed(); } hit = -1; invalidate(); return true;
                case MotionEvent.ACTION_CANCEL: hit = -1; return true;
                default: return true;
            }
        }
    }
    /** The EQ: what is heard behind, the curve in front, one point a band. */
    private final class Curve extends Drawn {
        final float[] re = new float[SynthCore.TAP], im = new float[SynthCore.TAP], bars = new float[96], win = new float[SynthCore.TAP]; final android.graphics.Path line = new android.graphics.Path(), area = new android.graphics.Path(); final double[][] co = new double[SynthSong.BANDS][5]; int drag = -1; android.graphics.LinearGradient glow;
        Curve() { setContentDescription("Equalizer curve. Drag a point sideways for frequency, up or down for level"); for (int i = 0; i < win.length; i++) win[i] = .5f - .5f * (float) Math.cos(2 * Math.PI * i / win.length); }
        @Override protected void onSizeChanged(int w, int hh, int a, int b) { glow = new android.graphics.LinearGradient(0, 0, 0, hh, new int[]{T.alpha(T.CRIMSON, .55f), T.alpha(T.CRIMSON, .12f), T.alpha(T.CRIMSON, .4f)}, null, android.graphics.Shader.TileMode.CLAMP); }
        float x(float f) { return getWidth() * (float) (Math.log(f / 20) / Math.log(1000)); } float f(float x) { return 20 * (float) Math.pow(1000, Math.max(0, Math.min(1, x / getWidth()))); }
        float yy(float d) { return getHeight() * (.5f - d / 42); }
        float py(int i) { return yy(s().eqType[i] < 3 ? s().eqG[i] : 0); }
        void spectrum() {
            int n = re.length, at = e.tapAt(); float[] t = e.tap(); for (int i = 0; i < n; i++) { re[i] = t[at + i & n - 1] * win[i]; im[i] = 0; }
            for (int i = 1, j = 0; i < n; i++) { int b = n >> 1; for (; (j & b) != 0; b >>= 1) j ^= b; j ^= b; if (i < j) { float q = re[i]; re[i] = re[j]; re[j] = q; } }
            for (int len = 2; len <= n; len <<= 1) { double an = -2 * Math.PI / len; float wr = (float) Math.cos(an), wi = (float) Math.sin(an); for (int i = 0; i < n; i += len) { float cr = 1, ci = 0; for (int j = 0; j < len / 2; j++) { int a = i + j, b = a + len / 2; float xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr; re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi; float q = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = q; } } }
            for (int b = 0; b < bars.length; b++) { int lo = Math.max(1, (int) (20 * Math.pow(1000, b / (double) bars.length) * n / SynthCore.SR)), hi = Math.max(lo + 1, (int) (20 * Math.pow(1000, (b + 1) / (double) bars.length) * n / SynthCore.SR)); float pk = 0; for (int i = lo; i < hi && i < n / 2; i++) pk = Math.max(pk, re[i] * re[i] + im[i] * im[i]); float d = 10 * (float) Math.log10(pk * 16 / ((float) n * n) + 1e-9f) + 4.5f * (float) (Math.log(lo * 23.4 / 1000) / Math.log(2)) * .6f, v = Math.max(0, Math.min(1, (d + 66) / 66)); bars[b] = Math.max(v, bars[b] * .9f); }
        }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int w = getWidth(), hh = getHeight(), n = s.eqN; box(k, 0, 0, w, hh, T.dp(22), T.CARD);
            if (e.playing()) spectrum(); else for (int i = 0; i < bars.length; i++) bars[i] *= .85f;
            float bw = w / (float) bars.length; for (int i = 0; i < bars.length; i++) if (bars[i] > .01f) box(k, i * bw + 1, hh - hh * .9f * bars[i], (i + 1) * bw - 1, hh, bw / 3, T.alpha(T.BLOOD, .75f));
            tx.setTextSize(T.dp(11)); for (int q : new int[]{100, 1000, 10000}) { float x = x(q); p.setColor(T.LINE); k.drawRect(x, 0, x + 1, hh, p); label(k, q < 1000 ? "100" : q / 1000 + "k", x + T.dp(4), hh - T.dp(10), T.DIM); }
            for (int d = -12; d <= 12; d += 12) { p.setColor(d == 0 ? T.alpha(T.INK, .25f) : T.LINE); k.drawRect(0, yy(d), w, yy(d) + 1, p); label(k, (d > 0 ? "+" : "") + d, T.dp(8), yy(d) - T.dp(8), T.DIM); }
            for (int i = 0; i < n; i++) SynthCore.band(s.eqType[i], s.eqF[i], s.eqG[i], s.eqQ[i], co[i]);
            line.rewind(); area.rewind(); area.moveTo(0, yy(0)); for (int x = 0; ; x += T.dp(3)) { if (x > w) x = w; float f = f(x); double d = 0; for (int i = 0; i < n; i++) d += SynthCore.gainAt(co[i], f); float q = Math.max(-T.dp(4), Math.min(hh + T.dp(4), yy((float) d))); if (x == 0) line.moveTo(x, q); else line.lineTo(x, q); area.lineTo(x, q); if (x == w) break; }
            area.lineTo(w, yy(0)); area.close(); p.setColor(T.INK); p.setShader(glow); k.drawPath(area, p); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(T.dp(5)); p.setColor(T.alpha(T.CRIMSON, .3f)); k.drawPath(line, p); p.setStrokeWidth(T.dp(2)); p.setColor(T.EMBER); k.drawPath(line, p); p.setStyle(Paint.Style.FILL);
            for (int pass = 0; pass < 2; pass++) for (int i = 0; i < n; i++) { if (i == band != (pass == 1)) continue; float x = x(s.eqF[i]), q = py(i); if (i == band) { p.setColor(T.alpha(T.CRIMSON, .35f)); k.drawCircle(x, q, T.dp(19), p); } p.setColor(i == band ? T.CRIMSON : T.RAISED); k.drawCircle(x, q, T.dp(12), p); tx.setTextAlign(Paint.Align.CENTER); label(k, "" + (i + 1), x, q, T.INK); tx.setTextAlign(Paint.Align.LEFT); }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); int a = m.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { drag = -1; float best = T.dp(40); for (int i = 0; i < s.eqN; i++) { float d = (float) Math.hypot(m.getX() - x(s.eqF[i]), m.getY() - py(i)); if (d < best) { best = d; drag = i; } } if (drag >= 0) { getParent().requestDisallowInterceptTouchEvent(true); keep(); band = drag; T.tick(this); bandRow(); } }
            else if (a == MotionEvent.ACTION_MOVE && drag >= 0 && drag < s.eqN) { s.eqF[drag] = f(m.getX()); if (s.eqType[drag] < 3) { float g = Math.max(-18, Math.min(18, (.5f - m.getY() / getHeight()) * 42)); s.eqG[drag] = Math.abs(g) < .4f ? 0 : g; } bandRow(); }
            else if (a == MotionEvent.ACTION_UP) { if (drag >= 0) changed(); drag = -1; }
            invalidate(); return true;
        }
    }
    /** One big knob: drag up or right for more, double tap for its usual place. */
    private final class Knob extends Drawn {
        final String n; final Read g; final Put w; final Say say; final float def; float y0, x0, v0; long last; boolean on;
        Knob(String n, Read g, Put w) { this(n, g, w, v -> v < .005f ? "Off" : pct(v), 0); }
        Knob(String n, Read g, Put w, Say say, float def) { this.n = n; this.g = g; this.w = w; this.say = say; this.def = def; tx.setTextAlign(Paint.Align.CENTER); says(); }
        void says() { setContentDescription(n + " " + say.of(g.get())); }
        @Override protected void onDraw(Canvas k) {
            float cx = getWidth() / 2f, rad = Math.min(getWidth() / 2f - T.dp(6), (getHeight() - T.dp(38)) / 2f), cy = rad + T.dp(4), v = g.get(); double an = Math.toRadians(135 + 270 * v);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(T.dp(5)); r.set(cx - rad, cy - rad, cx + rad, cy + rad); p.setColor(T.LINE); k.drawArc(r, 135, 270, false, p); if (v > .004f) { p.setColor(T.EMBER); k.drawArc(r, 135, 270 * v, false, p); } p.setStyle(Paint.Style.FILL);
            float in = rad - T.dp(9); p.setShader(new android.graphics.LinearGradient(0, cy - in, 0, cy + in, T.theme.hot, null, android.graphics.Shader.TileMode.CLAMP)); p.setAlpha(255); k.drawCircle(cx, cy, in, p); p.setShader(null); p.setStrokeWidth(T.dp(3)); p.setColor(T.INK); k.drawLine(cx + (float) Math.cos(an) * in * .45f, cy + (float) Math.sin(an) * in * .45f, cx + (float) Math.cos(an) * in * .82f, cy + (float) Math.sin(an) * in * .82f, p);
            tx.setTextSize(T.dp(12)); arrows(k, cx, cy, in * .7f, true, T.alpha(T.INK, .45f)); label(k, n, cx, cy + rad + T.dp(10), T.INK); label(k, say.of(v), cx, cy + rad + T.dp(25), T.DIM);
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { y0 = m.getY(); x0 = m.getX(); v0 = g.get(); on = false; keep(); getParent().requestDisallowInterceptTouchEvent(true); }
            else if (a == MotionEvent.ACTION_MOVE) { float d = y0 - m.getY() + (m.getX() - x0); if (Math.abs(d) > T.dp(4)) on = true; if (on) { w.set(Math.max(0, Math.min(1, v0 + d / T.dp(170)))); invalidate(); } }
            else if (a == MotionEvent.ACTION_UP) { if (!on) { if (m.getEventTime() - last < 320) { w.set(def); invalidate(); T.tick(this); } last = m.getEventTime(); } says(); changed(); }
            return true;
        }
    }
    /** A pad's sound with the part that plays lit; drag either end. */
    private final class Wave extends Drawn {
        float[] top = new float[0]; int side;
        Wave() { setContentDescription("Sound wave. Drag the ends to trim"); final UserKits.Kit k = sampler; final int i = pad; final Context a = c.getApplicationContext(); new Thread(() -> { float[] x = UserKits.raw(a, k.id, i); if (x == null) return; float[] t = new float[160]; for (int b = 0; b < t.length; b++) for (int q = (int) ((long) b * x.length / t.length); q < (long) (b + 1) * x.length / t.length; q++) t[b] = Math.max(t[b], Math.abs(x[q])); post(() -> { top = t; invalidate(); }); }, "synthia-wave").start(); }
        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), hh = getHeight(), a = sampler.from[pad] * w, b = sampler.to[pad] * w; box(k, 0, 0, w, hh, T.dp(18), T.CARD);
            if (sampler.sound[pad].isEmpty()) { tx.setTextSize(T.dp(14)); tx.setTextAlign(Paint.Align.CENTER); label(k, SynthKits.PADS[pad] + " uses the built-in sound", w / 2, hh / 2 - T.dp(10), T.INK); label(k, "Add a WAV or MP3 to replace it", w / 2, hh / 2 + T.dp(12), T.DIM); return; }
            float bw = w / 160, mid = hh / 2; for (int i = 0; i < top.length; i++) { float x = i * bw, q = Math.max(T.dp(1), top[i] * hh * .42f); box(k, x + bw * .15f, mid - q, x + bw * .85f, mid + q, bw / 3, x >= a && x <= b ? T.CRIMSON : T.LINE); }
            for (float x : new float[]{a, b}) { box(k, x - T.dp(1), 0, x + T.dp(1), hh, 0, T.EMBER); float q = Math.max(T.dp(11), Math.min(w - T.dp(11), x)); box(k, q - T.dp(11), mid - T.dp(18), q + T.dp(11), mid + T.dp(18), T.dp(9), T.EMBER); arrows(k, q, mid, T.dp(17), false, T.VOID); }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            if (sampler == null || sampler.sound[pad].isEmpty()) return false; float v = Math.max(0, Math.min(1, m.getX() / getWidth()));
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) side = Math.abs(v - sampler.from[pad]) < Math.abs(v - sampler.to[pad]) || v < sampler.from[pad] ? 0 : 1;
            if (side == 0) sampler.from[pad] = Math.min(v, sampler.to[pad] - .01f); else sampler.to[pad] = Math.max(v, sampler.from[pad] + .01f);
            if (m.getActionMasked() == MotionEvent.ACTION_UP) tuned(true); invalidate(); return true;
        }
    }
    /** Eight pads; lower on the pad hits harder. */
    private final class Pads extends Drawn {
        final int[] at = new int[10]; int down;
        Pads() { setContentDescription("Eight drum pads"); tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(T.dp(13)); }
        @Override protected void onDraw(Canvas k) {
            float w = getWidth() / 4f, hh = getHeight() / 2f, g = T.dp(4);
            for (int i = 0; i < 8; i++) { float x = i % 4 * w, y = i / 4 * hh; boolean on = (down >> i & 1) != 0; box(k, x + g, y + g, x + w - g, y + hh - g, T.dp(18), on ? T.CRIMSON : T.LINE); if (!on) box(k, x + g + T.dp(1), y + g + T.dp(1), x + w - g - T.dp(1), y + hh - g - T.dp(1), T.dp(17), T.RAISED); label(k, i == 3 ? "Hat" : i == 4 ? "Open hat" : SynthKits.PADS[i], x + w / 2, y + hh / 2, T.INK); }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked(), i = m.getActionIndex(), id = m.getPointerId(i);
            if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); if (Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER); }
            if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) && id < 10) {
                float hh = getHeight() / 2f; int n = Math.max(0, Math.min(3, (int) (m.getX(i) * 4 / getWidth()))) + (m.getY(i) >= hh ? 4 : 0); float v = .55f + .45f * Math.max(0, Math.min(1, m.getY(i) % hh / hh));
                e.pad(n, v); at[id] = n + 1; down |= 1 << n; write(n, 60, v); invalidate();
            } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) && id < 10) { if (at[id] > 0) down &= ~(1 << at[id] - 1); at[id] = 0; invalidate(); }
            else if (a == MotionEvent.ACTION_CANCEL) { down = 0; java.util.Arrays.fill(at, 0); invalidate(); }
            return true;
        }
    }
    /** Two octaves. "In key" leaves only the notes of the song's scale, so nothing sounds wrong. */
    private final class Keys extends Drawn {
        final int[] at = new int[10], ch = new int[10]; final int[] notes; final boolean locked = lock; final int m, upper; final int base = OCT[synth] + octave * 12, y = synth;
        Keys() {
            setContentDescription("Keyboard"); tx.setTextAlign(Paint.Align.CENTER); int[] sc = {0, 2, 4, 5, 7, 9, 11}; int root = 0;
            if (locked) { sc = Harmony.STEPS[s().scale]; root = s().root; } m = sc.length; upper = 8;
            notes = new int[locked ? 16 : 14]; for (int i = 0; i < notes.length; i++) notes[i] = Math.min(120, base + root + i / m * 12 + sc[i % m]);
        }
        boolean black(int i) { int d = i % 7; return d != 2 && d != 6 && i < 13; }
        boolean held(int n) { for (int x : at) if (x == n + 1) return true; return false; }
        @Override protected void onDraw(Canvas k) {
            int rows = locked ? 2 : 1, per = locked ? 8 : 14; float w = getWidth() / (float) per, hh = getHeight() / (float) rows, g = T.dp(locked ? 3 : 1);
            for (int i = 0; i < notes.length; i++) {
                int rw = locked ? 1 - i / 8 : 0; float x = i % per * w, t = rw * hh; boolean on = held(notes[i]), root = i % m == 0;
                box(k, x + g, t + g, x + w - g, t + hh - g, T.dp(locked ? 12 : 6), on ? T.CRIMSON : locked ? root ? T.BLOOD : T.RAISED : T.alpha(T.INK, .88f));
                if (locked || root) { int n = notes[i]; tx.setColor(locked || on ? T.INK : T.VOID); k.drawText(SynthSong.NOTES[n % 12], x + w / 2, t + hh - T.dp(14), tx); }
            }
            if (!locked) for (int i = 0; i < 13; i++) if (black(i)) box(k, (i + 1) * w - w * .3f, 0, (i + 1) * w + w * .3f, hh * .58f, T.dp(5), held(notes[i] + 1) ? T.CRIMSON : T.VOID);
        }
        int hit(float x, float yy) {
            if (locked) { int i = Math.max(0, Math.min(7, (int) (x * 8 / getWidth()))) + (yy < getHeight() / 2f ? 8 : 0); return i < notes.length ? notes[i] : -1; }
            float w = getWidth() / 14f; if (yy < getHeight() * .58f) { int i = Math.round(x / w) - 1; if (i >= 0 && i < 13 && black(i) && Math.abs(x - (i + 1) * w) < w * .36f) return notes[i] + 1; }
            return notes[Math.max(0, Math.min(13, (int) (x / w)))];
        }
        void set(int id, int n, float v) { if (at[id] == n + 1) return; if (at[id] > 0) e.chordOff(y, at[id] - 1, ch[id]); at[id] = n + 1; if (n >= 0) { ch[id] = chordFor(n, y); e.chordOn(y, n, ch[id], v); write(8 + y, n, v, ch[id]); } }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked(), i = m.getActionIndex(), id = m.getPointerId(i);
            if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); if (Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER); }
            if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) && id < 10) set(id, hit(m.getX(i), m.getY(i)), .8f);
            else if (a == MotionEvent.ACTION_MOVE) { for (int q = 0; q < m.getPointerCount(); q++) if (m.getPointerId(q) < 10) set(m.getPointerId(q), hit(m.getX(q), m.getY(q)), .7f); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) { if (id < 10) set(id, -1, 0); }
            else if (a == MotionEvent.ACTION_CANCEL) for (int q = 0; q < 10; q++) set(q, -1, 0);
            invalidate(); return true;
        }
    }
    /** Twelve faders with their meters, mute and solo. */
    private final class Mixer extends Drawn {
        int drag = -1;
        Mixer() { setContentDescription("Mixer"); }
        float x0() { return T.dp(54); } float x1() { return getWidth() - T.dp(92); }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); float rh = getHeight() / 12f, a = x0(), b = x1();
            for (int t = 0; t < 12; t++) {
                float cy = (t + .5f) * rh, f = a + (b - a) * Math.min(1, s.gain[t] / 1.5f), h2 = T.dp(5), lv = Math.min(1, (float) Math.sqrt(e.level(t)));
                if (t == track) box(k, -T.dp(6), t * rh + T.dp(1), getWidth(), (t + 1) * rh - T.dp(1), T.dp(12), T.RAISED);
                label(k, TRACK[t], 0, cy, t == track ? T.EMBER : T.INK); box(k, a, cy - h2, b, cy + h2, h2, T.LINE);
                if (lv > .02f) box(k, a, cy - h2, a + (b - a) * lv, cy + h2, h2, T.BLOOD); box(k, f - T.dp(10), cy - T.dp(10), f + T.dp(10), cy + T.dp(10), T.dp(8), T.CRIMSON); arrows(k, f, cy, T.dp(14), false, T.INK);
                tog(k, "M", b + T.dp(12), cy, s.mute[t]); tog(k, "S", b + T.dp(54), cy, s.solo[t]);
            }
        }
        void tog(Canvas k, String n, float x, float cy, boolean on) { box(k, x, cy - T.dp(13), x + T.dp(36), cy + T.dp(13), T.dp(13), on ? T.CRIMSON : T.CARD); label(k, n, x + T.dp(13), cy, on ? T.INK : T.DIM); }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); float x = m.getX();
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) {
                int t = Math.max(0, Math.min(11, (int) (m.getY() * 12 / getHeight()))); T.tick(this);
                if (x > x1() + T.dp(6)) { if (x < x1() + T.dp(51)) s.mute[t] = !s.mute[t]; else s.solo[t] = !s.solo[t]; changed(); invalidate(); return true; }
                if (t != track) { track = t; post(SynthiaSheet.this::fill); return false; }
                drag = x >= x0() - T.dp(8) ? t : -1; return true;
            }
            if (drag >= 0 && m.getActionMasked() == MotionEvent.ACTION_MOVE) { s.gain[drag] = Math.max(0, Math.min(1.5f, (x - x0()) / (x1() - x0()) * 1.5f)); invalidate(); }
            if (m.getActionMasked() == MotionEvent.ACTION_UP || m.getActionMasked() == MotionEvent.ACTION_CANCEL) { if (drag >= 0) changed(); drag = -1; }
            return true;
        }
    }
    private interface Read { float get(); } private interface Put { void set(float v); } private interface Say { String of(float v); }
    private final class Slide extends Drawn {
        final String n; final float lo, hi, def; final Read g; final Put w; final Say say; long last; float x0; boolean on; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        Slide(String n, float lo, float hi, float def, Read g, Put w, Say say) { this.n = n; this.lo = lo; this.hi = hi; this.def = def; this.g = g; this.w = w; this.say = say; tx.setTextSize(T.dp(14)); says(); }
        void says() { setContentDescription(n + " " + say.of(g.get())); }
        float a() { return T.dp(66); } float b() { return getWidth() - T.dp(80); }
        @Override protected void onDraw(Canvas k) {
            float cy = getHeight() / 2f, a = a(), b = b(), v = g.get(), f = a + (b - a) * (v - lo) / (hi - lo), z = lo < 0 && hi > 0 ? a + (b - a) * -lo / (hi - lo) : a, q = T.dp(3);
            label(k, n, 0, cy, T.INK); box(k, a, cy - q, b, cy + q, q, T.LINE); box(k, Math.min(f, z), cy - q, Math.max(f, z), cy + q, q, T.CRIMSON); p.setColor(T.EMBER); k.drawCircle(f, cy, T.dp(11), p); arrows(k, f, cy, T.dp(14), false, T.VOID); label(k, say.of(v), b + T.dp(16), cy, T.DIM);
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int t = m.getActionMasked();
            if (t == MotionEvent.ACTION_DOWN) { x0 = m.getX(); on = false; return true; }
            if (t == MotionEvent.ACTION_MOVE) { if (!on && Math.abs(m.getX() - x0) > slop) { on = true; getParent().requestDisallowInterceptTouchEvent(true); } if (on) at(m.getX()); }
            if (t == MotionEvent.ACTION_UP) { if (!on) { if (m.getEventTime() - last < 320) { w.set(def); invalidate(); } else at(m.getX()); last = m.getEventTime(); T.tick(this); } says(); changed(); }
            return true;
        }
        void at(float x) { if (x < a() - T.dp(16)) return; w.set(lo + (hi - lo) * Math.max(0, Math.min(1, (x - a()) / (b() - a())))); invalidate(); }
    }
}
