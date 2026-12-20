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

/**
 * Synthia, the beat studio. Tracks is the song, one row a track; a tap on a track opens its own notes, sound, EQ and effects.
 * Beat is all of them on one grid, Play is pads and keys, Mixer is the desk, Master is the finished sound and the songs.
 */
final class SynthiaSheet extends FrameLayout implements Live {
    interface Pick { void at(int i); }
    private static final String SAVE = "synthia", TUNING = "synthiaTuning", CLICK = "synthiaClick", CLICK_VOL = "synthiaClickVolume", SONGS = "synthiaSongs", BUFFERS = "synthiaBuffers", AUTO = "synthiaAuto", TITLE = "synthiaTitle", MINE = "synthiaSounds", BEFORE = "synthiaBeforeTracks", BEFORE_ALL = "synthiaSongsBeforeTracks";
    private static final String[] TABS = {"Tracks", "Beat", "Play", "Mixer", "Master"}, GROUPS = {"Kyber", "Holocron", "Sarlacc", "Sandstorm", "Nightsister", "Beskar", "Droid", "Cantina", "Throne", "Death Star", "Crypt", "Low end", "Leads", "Keys", "Pads", "Wild", "World", "Yours"};
    private static final int[][] GROUP_AT = {{128, 136}, {136, 144}, {144, 152}, {152, 160}, {160, 168}, {168, 176}, {176, 184}, {184, 192}, {192, 200}, {200, 208}, {96, 128}, {0, 8}, {8, 16}, {16, 24}, {24, 32}, {32, 56}, {56, 96}};
    private static final int YOURS = 17;
    private static final int TRACKS = 0, BEAT = 1, PLAY = 2, MIXER = 3, MASTER = 4, NOTES = 0, SOUND = 1, EFFECTS = 2, CURVES = 3;
    private static final int[] HUES = {0xFFF0483A, 0xFFF0903A, 0xFFE6C23C, 0xFF9CCB45, 0xFF45C06A, 0xFF35BFB0, 0xFF3E9BEA, 0xFF6E74F0, 0xFF9C62F0, 0xFFD052D8, 0xFFEE5A98, 0xFFBFA07C};
    private final Context c; private final Host h; private final SynthEngine e;
    private FrameLayout stage; private ImageView playBtn; private TextView bpm, lag; private final TextView[] tabs = new TextView[TABS.length];
    private final ArrayDeque<String> undo = new ArrayDeque<>();
    /** track is the one whose page is open, SynthSong.ALL for effects on everything, or -1; player is the one the keyboard plays. */
    private int tab, page, octave, track = -1, part, player = -1; private String title = "";
    private View live, beside; private View panel; private boolean lock = true, rec, shown, ticking, busy; private int seenDrops;

    /** The settings page while it is open. */
    private SynthSettings options;

    SynthiaSheet(Context c, Host h) {
        super(c); this.c = c; this.h = h; e = SynthEngine.get(c);
        e.tuning(h.store().get(TUNING, 4320) / 10f); e.metronome(h.store().get(CLICK, false), h.store().get(CLICK_VOL, 50) / 100f);
        SynthVault.guard(c, h.store());
        // songs from before every sound had its own track are kept as they were, once
        if (h.store().get(BEFORE_ALL, "").isEmpty()) { String now = h.store().get(SAVE, ""), all = h.store().get(SONGS, "{}"); h.store().put(BEFORE, now.contains("\"tracks\"") ? "" : now); h.store().put(BEFORE_ALL, all); }
        if (!e.playing()) { JSONObject o = h.store().object(SAVE); e.song(o.length() > 0 ? SynthSong.from(o) : first()); } title = h.store().get(TITLE, "");
        e.buffers(h.store().get(BUFFERS, 2)); gridSteps = h.store().get("synthiaGridZoom", 160) / 10f; barDp = h.store().get("synthiaSongZoom", 440) / 10f; UserKits.tidy(c, h.store().get(SAVE, "") + h.store().get(SONGS, "") + h.store().get(BEFORE, "") + h.store().get(BEFORE_ALL, "") + e.song().toJson());
        hand = h.store().get("synthiaHand", h.store().get("synthiaHex", false) ? 1 : 0); playHand = h.store().get("synthiaPlayHand", 0); playMode = h.store().get("synthiaPlayMode", 1); SynthLook.load(c, h.store()); SynthSettings.apply(h.store(), e); shell();
    }
    private int zoned = -1;
    private static final String[] TAB_ICONS = {"tracks", "beat", "piano", "mixer", "master"};
    /** The frame around every page: title, zoom, transport and the parts of the studio. Built again when the look or size changes. */
    void shell() {
        removeAllViews(); panel = null; zoned = tab; SynthLook.zone(tab); setBackground(SynthLook.back());
        LinearLayout col = column(); col.setPadding(SynthLook.dp(12), h.insetTop() + SynthLook.dp(6), SynthLook.dp(12), h.insetBottom() + SynthLook.dp(6)); addView(col, new LayoutParams(-1, -1));
        LinearLayout bar = row(); TextView name = SynthLook.heading(c, "SYNTHIA", 22); name.setGravity(Gravity.CENTER); float tight = Math.min(1, .86f / SynthLook.scale); name.setTextSize(20 * SynthLook.scale * tight * tight); name.setSingleLine(true); name.setTextColor(SynthLook.INK); name.setShadowLayer(SynthLook.dp(10), 0, 0, SynthLook.ACCENT); name.setVisibility(SynthLook.scale > 1.08f ? INVISIBLE : VISIBLE);
        lag = ichip("metronome", "", false, () -> { boolean on = !e.metronome(); h.store().put(CLICK, on); e.metronome(on, h.store().get(CLICK_VOL, 50) / 100f); head(); }); lag.setContentDescription("Metronome");
        playBtn = new ImageView(c); playBtn.setPadding(SynthLook.dp(11), SynthLook.dp(11), SynthLook.dp(11), SynthLook.dp(11)); playBtn.setBackground(SynthLook.hot(22)); T.tap(playBtn, this::toggle); bar.addView(playBtn, new LinearLayout.LayoutParams(SynthLook.dp(48), SynthLook.dp(44)));
        bpm = chip("", null); bpm.setOnTouchListener(new Tempo()); Arrows ba = new Arrows(); ba.setBounds(0, 0, SynthLook.dp(16), SynthLook.dp(16)); bpm.setCompoundDrawables(ba, null, null, null); bpm.setCompoundDrawablePadding(SynthLook.dp(7)); bpm.setPadding(SynthLook.dp(10), 0, SynthLook.dp(10), 0); bpm.setBackground(SynthLook.chip(22)); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, SynthLook.dp(44)); bl.leftMargin = SynthLook.dp(6); bar.addView(bpm, bl); bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        lag.setPadding(SynthLook.dp(12), 0, SynthLook.dp(12), 0); lag.setCompoundDrawablePadding(0); bar.addView(lag, sq(44));
        ImageView un = icon("undo", "Undo", this::undo); LinearLayout.LayoutParams ul = sq(44); ul.leftMargin = SynthLook.dp(4); un.setBackground(SynthLook.chip(22)); bar.addView(un, ul);
        bar.addView(icon("gear", "Settings", this::settings), sq(44)); bar.addView(icon("close", "Close", h::dismiss), sq(44));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); col.addView(bar, p); View blade = new View(c); blade.setBackground(SynthLook.blade()); p = new LinearLayout.LayoutParams(-1, Math.max(2, SynthLook.dp(2))); p.topMargin = SynthLook.dp(7); col.addView(blade, p);
        stage = new FrameLayout(c); p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = SynthLook.dp(8); col.addView(stage, p);
        LinearLayout foot = row(); foot.setBackground(SynthLook.plate(22)); foot.setPadding(SynthLook.dp(3), SynthLook.dp(3), SynthLook.dp(3), SynthLook.dp(3));
        for (int i = 0; i < TABS.length; i++) { final int k = i; tabs[i] = chip(TABS[i], () -> { options = null; sampler = null; track = -1; tab = k; fill(); }); tabs[i].setPadding(0, SynthLook.dp(4), 0, SynthLook.dp(3)); tabs[i].setTextSize(SynthLook.sp(11)); tabs[i].setCompoundDrawablePadding(SynthLook.dp(1)); foot.addView(tabs[i], new LinearLayout.LayoutParams(0, SynthLook.dp(50), 1)); }
        p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = SynthLook.dp(8); col.addView(foot, p);
        head(); fill();
    }
    private static LinearLayout.LayoutParams sq(int d) { return new LinearLayout.LayoutParams(SynthLook.dp(d), SynthLook.dp(d)); }
    private static SynthSong first() { SynthSong s = SynthSong.fresh(); s.christen(); return s; }
    SynthSong s() { return e.song(); }

    // ---------------------------------------------------------------- pieces

    LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    TextView chip(String t, Runnable r) { TextView v = SynthLook.word(c, t, 13.5f); v.setGravity(Gravity.CENTER); v.setMaxLines(1); v.setEllipsize(android.text.TextUtils.TruncateAt.END); v.setPadding(SynthLook.dp(12), 0, SynthLook.dp(12), 0); if (r != null) T.tap(v, r); return v; }
    TextView chip(String t, boolean on, Runnable r) { TextView v = chip(t, r); lit(v, on); return v; }
    void lit(TextView v, boolean on) { v.setBackground(on ? SynthLook.hot(20) : SynthLook.chip(20)); v.setTextColor(on ? SynthLook.on(SynthLook.ACCENT) : SynthLook.INK); v.setSelected(on); android.graphics.drawable.Drawable[] d = v.getCompoundDrawables(); for (android.graphics.drawable.Drawable x : d) if (x instanceof SynthIcon) ((SynthIcon) x).tint(on ? SynthLook.on(SynthLook.ACCENT) : SynthLook.EMBER); }
    /** A chip with an SVG icon before its word, so what it does reads at a glance. */
    TextView ichip(String id, String t, boolean on, Runnable r) { TextView v = chip(t, r); SynthIcon g = new SynthIcon(id, SynthLook.EMBER); int z = SynthLook.dp(16); g.setBounds(0, 0, z, z); v.setCompoundDrawables(g, null, null, null); v.setCompoundDrawablePadding(SynthLook.dp(6)); lit(v, on); return v; }
    /** The explaining line of a page, unless the user turned those off to have more room. */
    private static void tip(LinearLayout l, View v) { if (SynthLook.hints) l.addView(v); }
    ImageView icon(String id, String says, Runnable r) { ImageView v = new ImageView(c); v.setImageDrawable(new SynthIcon(id, SynthLook.INK)); v.setPadding(SynthLook.dp(9), SynthLook.dp(9), SynthLook.dp(9), SynthLook.dp(9)); v.setContentDescription(says); v.setHapticFeedbackEnabled(SynthLook.haptic); T.tap(v, r); return v; }
    static LinearLayout.LayoutParams part(float w, int left) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, SynthLook.dp(42), w); p.leftMargin = SynthLook.dp(left); return p; }
    static LinearLayout.LayoutParams wide(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, SynthLook.dp(42)); p.topMargin = SynthLook.dp(top); return p; }

    private int hue(int t) { return HUES[Math.floorMod(s().color[t], HUES.length)]; }
    private static int shade(int x, float f) { return 0xFF000000 | (int) ((x >> 16 & 255) * f) << 16 | (int) ((x >> 8 & 255) * f) << 8 | (int) ((x & 255) * f); }
    private int[] some(int what) { SynthSong s = s(); int[] a = new int[s.count]; int n = 0; for (int i = 0; i < s.count; i++) { int t = s.order[i]; if (what == 0 && !s.clip(t) || what == 1 && s.drum(t) || what == 2 && s.synth(t)) a[n++] = t; } return java.util.Arrays.copyOf(a, n); }
    private int[] playable() { return some(0); } private int[] drums() { return some(1); } private int[] synths() { return some(2); }
    /** Where a track stands in the open pattern while it plays, or -1. */
    private int stepOf(int t) {
        SynthSong s = s(); if (!e.playing()) return -1; if (!e.songMode()) return e.pattern() == s.current ? e.step() : -1;
        int st = e.songStep(), b = st / 16; return st < 0 || b >= s.songBars || s.arr[t][b] != s.current + 1 ? -1 : s.barOf(t, b) * 16 + st % 16;
    }
    private int base(int t) { return t < 0 ? 48 : s().drum(t) ? 48 : new int[]{36, 60, 48, 48}[s().src[t] - 8]; }
    private void hear(final int t, final int midi) { if (t < 0 || t >= SynthSong.MAX) return; if (s().drum(t)) { e.noteOn(t, midi, .9f); return; } if (!s().synth(t)) return; e.noteOn(t, midi, .85f); postDelayed(() -> e.noteOff(t, midi), 500); }
    private void hear(int t) { hear(t, s().drum(t) ? 60 : base(t) + s().root); }
    private void hearSoon(final int t) { postDelayed(() -> hear(t), 260); }
    private void hearPad(int part) { for (int t : drums()) if (s().src[t] == part && s().kitOf[t] < 0 && s().file[t].isEmpty()) { hear(t); return; } }
    private void open(int t, int p) { if (t < 0) return; track = t; part = t < SynthSong.MAX && s().clip(t) && p == NOTES ? SOUND : p; if (t < SynthSong.MAX && s().synth(t)) player = t; sampler = null; fill(); }

    void head() {
        lit(lag, e.metronome());
        boolean on = e.playing(); playBtn.setImageDrawable(new SynthIcon(on ? "pause" : "play", SynthLook.on(SynthLook.ACCENT))); playBtn.setContentDescription(on ? "Pause" : "Play");
        bpm.setText(Math.round(s().bpm) + " BPM"); bpm.setContentDescription(Math.round(s().bpm) + " beats per minute. Drag sideways to change"); setKeepScreenOn(on || h.store().get(SynthSettings.AWAKE, false));
    }
    /** On Tracks the song plays; everywhere else the open pattern goes round. */
    private void toggle() {
        boolean song = tab == TRACKS && track < 0 && s().songLength() > 0;
        if (e.playing() && (e.songMode() == song || track >= 0 || tab != TRACKS)) e.pause(); else { if (song) e.playSong(bar < s().songLength() ? bar : 0); else e.play(); tick(); } head(); if (live != null) live.invalidate();
    }
    private final Runnable saver = this::save;
    private void save() { h.store().put(SAVE, s().toJson()); }
    /** A copy of the open song before something takes its place. */
    private void safe() { removeCallbacks(saver); save(); SynthVault.auto(c, h.store(), true); }
    void backup() { removeCallbacks(saver); save(); h.toast("Making a backup"); SynthVault.make(c, h.store(), "kept", (f, why) -> h.activity().runOnUiThread(() -> { h.toast(f != null ? "Backup made" : "No backup was made. " + why); if (options != null) fill(); })); }
    void restore() {
        final List<java.io.File> l = SynthVault.list(c); if (l.isEmpty()) { h.toast("There are no backups yet"); return; } String[] n = new String[l.size()]; for (int i = 0; i < n.length; i++) { String x = l.get(i).getName(); n[i] = x.substring(8, x.length() - 4).replace('.', ':'); }
        pick("Bring back which one?", n, -1, 1, i -> { safe(); SynthVault.read(c, l.get(i), (o, why) -> h.activity().runOnUiThread(() -> { if (o == null) h.toast(why); else brought(o); })); });
    }
    /** Saved songs and sounds join those there are; the backup's open song becomes the open one, and Undo returns. */
    private void brought(JSONObject o) {
        UserKits.version++; int n; try { JSONObject all = h.store().object(SONGS), own = h.store().object(MINE); n = SynthVault.merge(all, o.optJSONObject("songs")); SynthVault.merge(own, o.optJSONObject("sounds")); h.store().put(SONGS, all); h.store().put(MINE, own); } catch (JSONException x) { h.toast("That backup can't be read"); return; }
        JSONObject now = o.optJSONObject("now"); if (now != null && now.length() > 0) { keep(); e.pause(); e.song(SynthSong.from(now)); named(o.optString("title", "")); save(); } e.kit();
        options = null; track = -1; sampler = null; tab = TRACKS; bar = scrolled = 0; head(); fill(); h.toast("Your song is back" + (n == 0 ? "" : n == 1 ? ", and one saved song" : ", and " + n + " saved songs"));
    }
    private void changed() { removeCallbacks(saver); postDelayed(saver, 700); }
    private void keep() { undo.push(s().toJson().toString()); while (undo.size() > h.store().get(SynthSettings.UNDO, 12)) undo.removeLast(); }
    private void undo() {
        if (undo.isEmpty()) { h.toast("Nothing to undo"); return; }
        try { e.song(SynthSong.from(new JSONObject(undo.pop()))); } catch (JSONException x) { return; }
        changed(); head(); fill();
    }
    /** Two shelves of ready rhythms: kick, snare and hat loops, or the rhythm and scale of a place. */
    private void shelf(int side, String[] n, Pick done) {
        pick("Loops", n, -1, side == 1 ? 1 : 2, done); LinearLayout l = (LinearLayout) ((android.view.ViewGroup) panel).getChildAt(0), r = row();
        r.addView(ichip("drum", "Drum loops", side == 0, this::loops), part(1, 0)); r.addView(ichip("orb", "World beats", side == 1, this::roots), part(1, 8)); LinearLayout.LayoutParams p = wide(0); p.bottomMargin = SynthLook.dp(14); l.addView(r, 1, p);
    }
    private void roots() { String[] n = new String[SynthRoots.ALL.length]; for (int i = 0; i < n.length; i++) n[i] = SynthRoots.ALL[i].name + "\n" + SynthRoots.ALL[i].place; shelf(1, n, i -> { keep(); root(i); }); }
    /** Plays one tradition in the open pattern and says what is heard. */
    private void root(final int i) {
        final SynthRoots x = SynthRoots.ALL[i]; x.into(s()); s().christen(); e.kit(); gridFrom = page = 0; changed(); track = -1; sampler = null; options = null; tab = BEAT; e.play(); tick(); head(); fill();
        LinearLayout l = panel(x.name); ((android.view.View) l.getParent()).setBackgroundColor(T.alpha(SynthLook.VOID, .35f)); TextView where = SynthLook.text(c, x.place + "  \u00b7  " + keyName(), 13, SynthLook.EMBER); where.setPadding(0, 0, 0, SynthLook.dp(8)); l.addView(where);
        TextView say = SynthLook.text(c, x.story, 14, SynthLook.INK); say.setLineSpacing(SynthLook.dp(4), 1); l.addView(say); TextView own = SynthLook.text(c, "The rhythm follows the tradition. The scale and the sounds are set, the tune is yours to play.", 12, SynthLook.DIM); own.setPadding(0, SynthLook.dp(8), 0, 0); l.addView(own);
        LinearLayout r = row(); r.addView(chip("Next place", false, () -> root((i + 1) % SynthRoots.ALL.length)), part(1, 0)); l.addView(r, wide(12)); l.addView(chip("Use it", true, () -> { shut(); fill(); }), wide(8));
    }
    private final class Tempo implements OnTouchListener {
        float x, from;
        @Override public boolean onTouch(View v, MotionEvent m) {
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) { x = m.getX(); from = s().bpm; T.tick(v); v.getParent().requestDisallowInterceptTouchEvent(true); }
            else if (m.getActionMasked() == MotionEvent.ACTION_MOVE) { s().bpm = Math.max(40, Math.min(240, Math.round(from + (m.getX() - x) / SynthLook.dp(3)))); bpm.setText(Math.round(s().bpm) + " BPM"); }
            else if (m.getActionMasked() == MotionEvent.ACTION_UP) changed();
            return true;
        }
    }

    // ---------------------------------------------------------------- frames, only while something plays and is seen

    void tick() { if (shown && !ticking) { ticking = true; Choreographer.getInstance().postFrameCallback(frame); } }
    private int still; private boolean odd;
    private final Choreographer.FrameCallback frame = t -> {
        ticking = false; if (!shown) return; if (SynthLook.half && (odd = !odd)) { tick(); return; }
        if (live != null) live.invalidate(); if (beside != null) beside.invalidate();
        if (live instanceof Timeline) ((Timeline) live).follow();
        if (options != null) options.tick();
        auto();
        still = SynthiaSheet.this.e.playing() || live instanceof SynthOrb || options != null && options.alive() ? 0 : still + 1;
        if (still < 150) tick(); else still = 0;
    };
    private void auto() {
        int d = e.dropouts(); if (d <= seenDrops) return;
        boolean a = h.store().get(AUTO, true); seenDrops = d;
        if (a && e.buffers() < 8) { e.buffers(e.buffers() + 1); h.store().put(BUFFERS, e.buffers()); }
    }

    // ---------------------------------------------------------------- tabs

    void fill() {
        if (track >= 0 && track < SynthSong.MAX && s().at(track) < 0) track = -1; if (player < 0 || s().at(player) < 0 || !s().synth(player)) { int[] y = synths(); player = y.length == 0 ? -1 : y[0]; for (int t : y) if (s().src[t] == SynthSong.LEAD) { player = t; break; } }
        if (zoned != tab) { zoned = tab; shell(); return; }
        for (int i = 0; i < TABS.length; i++) { int a = SynthLook.accent(i); boolean on = i == tab && options == null; tabs[i].setBackground(on ? SynthLook.hot(18) : null); tabs[i].setTextColor(on ? SynthLook.on(a) : SynthLook.DIM); tabs[i].setSelected(on); SynthIcon g = new SynthIcon(TAB_ICONS[i], on ? SynthLook.on(a) : a); int z = SynthLook.dp(18); g.setBounds(0, 0, z, z); tabs[i].setCompoundDrawables(null, g, null, null); }
        stage.removeAllViews(); live = beside = null; e.allOff(); for (int t = 0; t < SynthSong.MAX; t++) e.touch(t, 0, 0, 0); boolean one = track >= 0 && track < SynthSong.MAX; e.listen(one && part == EFFECTS ? track : -1);
        if (options != null) { LinearLayout l = column(); options.into(l); stage.addView(l, new LayoutParams(-1, -1)); return; }
        LinearLayout l = column(); if (sampler != null) sampler(l); else if (track >= 0) trackPage(l); else if (tab == TRACKS) song(l); else if (tab == BEAT) beat(l); else if (tab == PLAY) playing(l); else if (tab == MIXER) mix(l); else { scroll(l, stage, new LayoutParams(-1, -1)); master(l); return; }
        stage.addView(l, new LayoutParams(-1, -1));
    }
    private ScrollView scroll(View l, android.view.ViewGroup in, android.view.ViewGroup.LayoutParams p) { ScrollView sc = new ScrollView(c); sc.setVerticalScrollBarEnabled(false); sc.setFillViewport(true); sc.addView(l, new FrameLayout.LayoutParams(-1, -2)); in.addView(sc, p); return sc; }
    private static LinearLayout.LayoutParams rest(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = SynthLook.dp(top); return p; }
    private void bars(LinearLayout b) {
        for (int i = 0; i < 4; i++) { final int k = i; boolean has = i < s().bars; TextView t = chip(has ? "" + (i + 1) : "+", has && i == page, () -> { if (k >= s().bars) { keep(); addBar(); } else page = k; gridFrom = rollFrom = page * 16; fill(); }); t.setPadding(0, 0, 0, 0); t.setContentDescription(has ? "Bar " + (i + 1) : "Add a bar"); if (!has) t.setTextColor(SynthLook.DIM); b.addView(t, part(.8f, 6)); if (!has) break; }
    }
    private void beat(LinearLayout l) {
        page = Math.min(page, s().bars - 1); LinearLayout a = row();
        a.addView(ichip("drum", kitName(), false, this::kits), part(1.5f, 0)); a.addView(ichip("loop", "Loops", false, this::loops), part(1.05f, 5)); l.addView(a);
        Grid g = new Grid(); live = g; if (page != (int) ((gridFrom + shownSteps() / 2) / 16)) gridFrom = page * 16; gridAt(gridFrom); scroll(g, l, rest(8));
        zoomBar = new Slide("Zoom", 0, 1, .5f, () -> 1 - log(gridSteps, 4, 64), v -> { gridZoom(4 * (float) Math.pow(16, 1 - v), gridFrom + shownSteps() / 2, .5f); g.invalidate(); h.store().put("synthiaGridZoom", Math.round(gridSteps * 10)); }, v -> Math.round(shownSteps()) + " steps"); l.addView(zoomBar, new LinearLayout.LayoutParams(-1, SynthLook.dp(44)));
        TextView how = SynthLook.text(c, "Tap a name for its piano roll and effects. Drag a hit sideways for length, up or down for loudness.", 12, SynthLook.DIM); how.setPadding(0, 0, 0, SynthLook.dp(6)); tip(l, how);
        LinearLayout b = row(); b.addView(chip("+ Track", true, this::addTrack), part(1.5f, 0)); bars(b);
        b.addView(icon("trash", "Clear this pattern", () -> { keep(); s().clear(s().current); changed(); if (live != null) live.invalidate(); h.toast("Cleared. Undo brings it back"); }), new LinearLayout.LayoutParams(SynthLook.dp(48), SynthLook.dp(48))); l.addView(b);
    }

    // ---------------------------------------------------------------- tracks: the song

    private static final int HEAD = 118, ROW = 64;
    private ScrollView lanesUp; private int lanesAt;
    private static final int[] SPANS = {1, 2, 4, 8};
    private int span = 4, bar, scrolled;
    private void song(LinearLayout l) {
        bar = Math.min(bar, s().songBars - 1);
        LinearLayout b = row(); TextView say = SynthLook.text(c, "Tap adds", 12, SynthLook.DIM); b.addView(say, new LinearLayout.LayoutParams(-2, -2));
        for (int n : SPANS) { TextView t = chip(n == 1 ? "1 bar" : n + " bars", n == span, () -> { span = n; fill(); }); t.setPadding(0, 0, 0, 0); LinearLayout.LayoutParams q = part(1, 5); q.height = SynthLook.dp(32); b.addView(t, q); } l.addView(b, new LinearLayout.LayoutParams(-1, SynthLook.dp(34)));
        LinearLayout m = row(); m.setGravity(Gravity.TOP); final int tall = SynthLook.dp(RULER + Math.max(1, s().count) * ROW); Heads names = new Heads(); m.addView(names, new LinearLayout.LayoutParams(SynthLook.dp(HEAD), tall));
        final HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.setOverScrollMode(OVER_SCROLL_NEVER); sc.setFillViewport(true);
        Timeline t = new Timeline(sc); live = t; beside = names; sc.addView(t, new FrameLayout.LayoutParams(-2, tall)); m.addView(sc, new LinearLayout.LayoutParams(0, tall, 1)); sc.setOnScrollChangeListener((v, x, y, ox, oy) -> { scrolled = x; t.invalidate(); }); final int to = scrolled; sc.post(() -> sc.scrollTo(to, 0));
        final ScrollView up = new ScrollView(c); lanesUp = up; up.setVerticalScrollBarEnabled(false); up.setOverScrollMode(OVER_SCROLL_NEVER); up.addView(m, new FrameLayout.LayoutParams(-1, tall)); up.setOnScrollChangeListener((v, x, y, ox, oy) -> lanesAt = y); final int down = lanesAt; up.post(() -> up.scrollTo(0, down)); up.setBackground(SynthLook.round(SynthLook.PANEL, 14, SynthLook.LINE)); up.setPadding(SynthLook.dp(3), 0, SynthLook.dp(3), SynthLook.dp(3)); l.addView(up, rest(6));
        zoomBar = new Slide("Zoom", 0, 1, log(44, 8, 130), () -> log(barDp, 8, 130), v -> { t.zoom(8 * (float) Math.pow(130 / 8f, v), sc.getWidth() / 2f); h.store().put("synthiaSongZoom", Math.round(barDp * 10)); }, v -> { int n = Math.max(1, Math.round((sc.getWidth() > 0 ? sc.getWidth() : SynthLook.dp(220)) / (float) SynthLook.dp(barDp))); return n + (n == 1 ? " bar" : " bars"); }); l.addView(zoomBar, new LinearLayout.LayoutParams(-1, SynthLook.dp(38)));
        TextView hint = SynthLook.text(c, s().songLength() == 0 ? "Tap a lane to drop that track's part in." : "Drag a clip to move it, drag its end to resize, tap to add or remove, hold it for its notes. The bar under a name is its volume.", 11, SynthLook.DIM); hint.setPadding(0, 0, 0, SynthLook.dp(6)); tip(l, hint);
        LinearLayout d = row(); Object[][] bs = {{"plus", "Track", (Runnable) this::addTrack}, {"tracks", "Bars", (Runnable) this::addBars}, {"clock", "Bar " + (bar + 1), (Runnable) this::barMenu}, {"curve", "Curves", (Runnable) () -> open(SynthSong.ALL, CURVES)}};
        for (int i = 0; i < bs.length; i++) { TextView t2 = ichip((String) bs[i][0], (String) bs[i][1], i == 0, (Runnable) bs[i][2]); t2.setPadding(SynthLook.dp(3), 0, SynthLook.dp(3), 0); if (i == 3 && s().moves(SynthSong.ALL)) t2.setTextColor(SynthLook.EMBER); d.addView(t2, part(1, i == 0 ? 0 : 5)); } l.addView(d);
    }
    /** What a tap drops in a lane: the part this track plays nearest to the left, or to the right, or the one that is open. */
    private int lanePattern(SynthSong s, int t, int b) {
        for (int i = b; i >= 0; i--) if (s.arr[t][i] != 0) return s.arr[t][i]; for (int i = b; i < s.songBars; i++) if (s.arr[t][i] != 0) return s.arr[t][i];
        for (int p = 0; p < SynthSong.PATTERNS; p++) if (s.plays(p, t)) return p + 1; return s.current + 1;
    }
    private void addBars() {
        final int n = s().songBars; String[] q = {"4 empty bars", "8 empty bars", "Copy last 4 bars", "Copy last 8 bars"};
        pick("Add to the end", q, -1, i -> { int k = i % 2 == 0 ? 4 : 8; boolean copy = i > 1; int at = copy ? s().songLength() : n; if (copy && at < k) { h.toast("The song is shorter than " + k + " bars"); return; } edit(s -> s.insert(at, k, copy), at); });
    }
    private interface Edit { boolean on(SynthSong s); }
    private void edit(Edit x, int show) { keep(); if (!x.on(s())) { undo.pop(); h.toast("A song can have " + SynthSong.MAX_BARS + " bars at most"); return; } bar = Math.max(0, Math.min(show, s().songBars - 1)); scrolled = Math.max(0, bar * SynthLook.dp(barDp) - SynthLook.dp(100)); changed(); fill(); }
    private void barMenu() {
        final int at = bar; String[] q = {"Play from here", "Insert empty bar", "Copy this bar", "Copy 4 bars", "Delete this bar", "Delete 4 bars", "Clear whole song"};
        pick("Bar " + (at + 1), q, -1, i -> {
            if (i == 0) { if (at >= s().songLength()) h.toast("Nothing plays after bar " + s().songLength()); else { e.playSong(at); tick(); head(); } }
            else if (i == 1) edit(s -> s.insert(at, 1, false), at); else if (i == 2) edit(s -> s.insert(at + 1, 1, true), at + 1);
            else if (i == 3) { int k = Math.min(4, s().songBars - at); edit(s -> s.insert(at + k, k, true), at + k); }
            else if (i < 6) edit(s -> { s.remove(at, i == 4 ? 1 : 4); return true; }, at); else edit(s -> { for (byte[] a : s.arr) java.util.Arrays.fill(a, (byte) 0); for (int w = 0; w <= SynthSong.MAX; w++) s.still(w); s.songBars = 16; return true; }, 0);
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

    private boolean full() { if (s().count < SynthSong.MAX) return false; h.toast("A song can have " + SynthSong.MAX + " tracks"); return true; }
    private void addTrack() {
        if (full()) return;
        pick("Add a track", new String[]{"Drum", "Sith synths", "All synth sounds", "My WAV or MP3", "Copy a track"}, -1, k0 -> { if (k0 == 1) { instruments(); return; } final int i = k0 == 0 ? 0 : k0 - 1;
            if (i == 0) { pick("Which drum?", java.util.Arrays.copyOf(SynthSong.PART, 8), -1, k -> { keep(); added(s().add(k, -1, "", s().fresh(SynthSong.PART[k])), SOUND); }); return; }
            if (i == 2) { loadClip(-1); return; }
            if (i == 3) { final int[] o = java.util.Arrays.copyOf(s().order, s().count); String[] n = new String[o.length]; for (int k = 0; k < n.length; k++) n[k] = s().name[o[k]]; pick("Copy which track?", n, -1, k -> { keep(); added(s().copy(o[k]), NOTES); }); return; }
            keep(); int p = 96; int t = s().add(SynthSong.BASS + roleOf(p), p, "", s().fresh(SynthPatch.NAMES[p])); fresh = t; added(t, SOUND); if (t >= 0) sounds(t, groupOf(p));
        });
    }
    /** The ten instruments with an engine of their own. */
    private void instruments() {
        String[] n = new String[SynthVst.NAMES.length - 1]; for (int i = 0; i < n.length; i++) n[i] = SynthVst.NAMES[i + 1] + "\n" + SynthVst.SAYS[i + 1];
        pick("Sith synths", n, -1, 1, i -> { keep(); int p = SynthPatch.FIRST_VST + i * 8, t = s().add(SynthSong.BASS + roleOf(p), p, "", s().fresh(SynthPatch.NAMES[p])); fresh = t; sheetOf = 0; added(t, SOUND); if (t >= 0) sounds(t, i); });
    }
    /** A new synth track takes the kind of its first sound: 0 bass, 1 lead, 2 keys, 3 pad. */
    private int fresh = -1;
    private static int roleOf(int p) { return p >= SynthPatch.FIRST_VST ? SynthPatch.VST_ROLE[Math.min(SynthPatch.VST_ROLE.length - 1, p - SynthPatch.FIRST_VST)] : p >= 96 ? SynthPatch.CRYPT_ROLE[Math.min(31, p - 96)] : p < 32 ? p / 8 : 1; }
    private void added(int t, int show) { e.kit(); changed(); if (t < 0) { fill(); return; } open(t, show); if (!s().clip(t)) hearSoon(t); }
    private void rename(final int t) { ask("Name this track", s().name[t], n -> { keep(); s().name[t] = n; changed(); fill(); }); }
    private void trackMenu(final int t) {
        pick(s().name[t], new String[]{"Rename", "Change sound", "Colour", "Copy track", "Move up", "Move down", "Clear its notes", "Delete track"}, -1, i -> {
            SynthSong s = s(); if (i == 0) { rename(t); return; } if (i == 1) { changeSound(t); return; } if (i == 2) { colours(t); return; } if (i == 3 && full()) return; String n = s.name[t]; keep();
            if (i == 3) s.copy(t); else if (i == 4) s.move(t, -1); else if (i == 5) s.move(t, 1); else if (i == 6) s.wipe(s.current, t); else { s.drop(t); if (track == t) track = -1; h.toast(n + " deleted. Undo brings it back"); } e.kit(); changed(); fill();
        });
    }
    private void colours(final int t) {
        LinearLayout l = panel("Colour"); for (int y = 0; y < 2; y++) { LinearLayout r = row(); for (int x = 0; x < 6; x++) { final int k = y * 6 + x; View v = new View(c); v.setBackground(SynthLook.round(shade(HUES[k], .8f), 18, k == s().color[t] ? SynthLook.INK : SynthLook.LINE)); v.setContentDescription("Colour " + (k + 1)); T.tap(v, () -> { keep(); s().color[t] = k; shut(); changed(); fill(); }); r.addView(v, part(1, x == 0 ? 0 : 8)); } l.addView(r, wide(y == 0 ? 0 : 8)); }
    }

    // ---------------------------------------------------------------- one track: notes, sound, EQ and effects

    private void trackPage(LinearLayout l) {
        final int t = track; SynthSong s = s(); boolean all = t >= SynthSong.MAX;
        LinearLayout a = row(); a.addView(icon("back", "Back", () -> { track = -1; fill(); }), new LinearLayout.LayoutParams(SynthLook.dp(42), SynthLook.dp(48)));
        if (all) { a.addView(SynthLook.heading(c, "Whole song", 18), new LinearLayout.LayoutParams(0, -2, 1)); for (int i = EFFECTS; i <= CURVES; i++) { final int k = i; TextView v = ichip(k == CURVES ? "curve" : "eq", k == CURVES ? "Curves" : "Effects", k == CURVES == (part == CURVES), () -> { part = k; fill(); }); a.addView(v, part(1, 6)); } l.addView(a); if (part == CURVES) curves(l, t); else fxPage(l, t); return; }
        TextView n = chip(s.name[t], false, () -> rename(t)); n.setTextSize(16); n.setBackground(SynthLook.round(shade(hue(t), .42f), 24, hue(t))); SynthIcon g = new SynthIcon("edit", SynthLook.INK); g.setBounds(0, 0, SynthLook.dp(16), SynthLook.dp(16)); n.setCompoundDrawables(null, null, g, null); n.setContentDescription(s.name[t] + ". Tap to rename"); a.addView(n, part(1, 0));
        LinearLayout.LayoutParams sq = new LinearLayout.LayoutParams(SynthLook.dp(40), SynthLook.dp(40)); sq.leftMargin = SynthLook.dp(6); TextView m = chip("M", s.mute[t], () -> { s().mute[t] = !s().mute[t]; changed(); fill(); }), o = chip("S", s.solo[t], () -> { s().solo[t] = !s().solo[t]; changed(); fill(); }); for (TextView v : new TextView[]{m, o}) v.setPadding(0, 0, 0, 0); m.setContentDescription("Mute"); o.setContentDescription("Solo"); a.addView(m, sq); a.addView(o, sq);
        a.addView(icon("previous", "Track before", () -> step(-1)), new LinearLayout.LayoutParams(SynthLook.dp(42), SynthLook.dp(48))); a.addView(icon("next", "Track after", () -> step(1)), new LinearLayout.LayoutParams(SynthLook.dp(42), SynthLook.dp(48))); l.addView(a);
        LinearLayout b = row(); String[] p = {"Piano roll", s.synth(t) ? "3D synth" : "Sound", "EQ + FX", "Curves"}; for (int i = s.clip(t) ? 1 : 0; i < 4; i++) { final int k = i; TextView v = ichip(new String[]{"piano", s.synth(t) ? "orb" : "wave", "eq", "curve"}[i], p[i], i == part, () -> { part = k; fill(); }); if (i != part && (i == EFFECTS && s.touched(t) || i == CURVES && s.moves(t))) v.setTextColor(SynthLook.EMBER); v.setPadding(SynthLook.dp(3), 0, SynthLook.dp(3), 0); b.addView(v, part(i == 0 ? 1.15f : 1, b.getChildCount() == 0 ? 0 : 5)); }
        ImageView more = icon("grid", "More for this track", () -> trackMenu(t)); b.addView(more, new LinearLayout.LayoutParams(SynthLook.dp(48), SynthLook.dp(48))); l.addView(b, wide(4));
        if (part == NOTES) roll(l); else if (part == SOUND) { if (s.synth(t)) orb(l); else sample(l); } else if (part == CURVES) curves(l, t); else fxPage(l, t);
    }
    private void step(int by) { int i = s().at(track); open(s().order[Math.floorMod(i + by, s().count)], part); }
    private void roll(LinearLayout l) {
        final int t = track; page = Math.min(page, s().bars - 1); boolean y = s().synth(t); LinearLayout a = row(); a.addView(ichip("music", keyName(), false, this::keyMenu), part(1.2f, 0)); if (y) a.addView(chip(brushName(), brushChord != 0, this::chordMenu), part(1.1f, 6)); l.addView(a, wide(6));
        Roll r = new Roll(); live = r; l.addView(r, rest(8));
        TextView how = SynthLook.text(c, "Tap adds or removes a note. Drag it to move, its right end for length. Drag empty space to scroll, pinch to zoom. The strip below is loudness.", 12, SynthLook.DIM); how.setPadding(0, SynthLook.dp(6), 0, SynthLook.dp(6)); tip(l, how);
        LinearLayout d = row(); if (y) d.addView(chip(lock ? "In key" : "All notes", lock, () -> { lock = !lock; fill(); }), part(1.5f, 0)); else d.addView(chip("Hear", false, () -> hear(t)), part(1.5f, 0)); bars(d); if (y) d.addView(chip("Chords", true, this::progressions), part(1.4f, 6)); for (int i = 0; i < d.getChildCount(); i++) d.getChildAt(i).setPadding(0, 0, 0, 0); l.addView(d);
    }

    /** The synth's sound, as a body to play and knobs to change it. */
    private int hand, playHand, sheetOf;
    private SynthPatch patchOf(int t) { SynthPatch p = s().own[t]; return p != null ? p : SynthPatch.preset(s().patch[t]); }
    /** The track's own copy, made on the first change. */
    private SynthPatch mine(int t) { SynthPatch p = s().own[t]; if (p == null) s().own[t] = p = patchOf(t).copy(); return p; }
    private interface Turn { float of(SynthPatch p); } private interface Set { void to(SynthPatch p, float v); }
    private Knob turn(String n, final int t, Turn g, Set w, Say say) { return new Knob(n, () -> Math.max(0, Math.min(1, g.of(patchOf(t)))), v -> w.to(mine(t), v), say, Math.max(0, Math.min(1, g.of(SynthPatch.preset(s().patch[t]))))); }
    private static float lin(float v, float lo, float hi) { return lo * (float) Math.pow(hi / lo, v); }
    private static float lon(float x, float lo, float hi) { return (float) (Math.log(Math.max(lo, x) / lo) / Math.log(hi / lo)); }
    private void orb(LinearLayout l) {
        final int t = track; final SynthSong s = s();
        LinearLayout sw = row(); for (int y : synths()) { final int k = y; TextView v = chip(s.name[y], y == t, () -> open(k, SOUND)); if (y == t) { v.setBackground(SynthLook.tint(hue(y), 18)); v.setTextColor(SynthLook.INK); } LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, SynthLook.dp(32)); q.rightMargin = SynthLook.dp(5); sw.addView(v, q); } HorizontalScrollView hs = new HorizontalScrollView(c); hs.setHorizontalScrollBarEnabled(false); hs.addView(sw); l.addView(hs, new LinearLayout.LayoutParams(-1, SynthLook.dp(34)));
        hands(l, hand, false, i -> { hand = i; h.store().put("synthiaHand", i); fill(); });
        LinearLayout a = row(); a.addView(chip(SynthPatch.NAMES[s.patch[t]] + (s.own[t] != null ? ", yours" : ""), false, () -> changeSound(t)), part(1.6f, 0));
        a.addView(chip(SynthOrb.BODIES[patchOf(t).face], false, () -> { keep(); SynthPatch p = mine(t); p.face = (p.face + 1) % 5; changed(); fill(); }), part(.9f, 6)); a.addView(chip("Save", false, () -> saveSound(t)), part(.8f, 6)); for (int i = 1; i < 3; i++) a.getChildAt(i).setPadding(0, 0, 0, 0); l.addView(a, wide(6));
        final int[] at = new int[10]; java.util.Arrays.fill(at, -1); final int[] sc = Harmony.STEPS[lock ? s.scale : 23]; final int low = base(t) - 12 + (lock ? s.root : 0) + octave * 12, n = sc.length * 2 + 1;
        final SynthOrb.Player by = new SynthOrb.Player() {
            int midi(float x) { int i = Math.min(n - 1, (int) (x * n)); return Math.max(12, Math.min(120, low + 12 + i / sc.length * 12 + sc[i % sc.length])); }
            @Override public int keys() { return n; }
            @Override public SynthPatch sound() { return patchOf(t); } @Override public float level() { return e.level(t); } @Override public float[] tap() { return e.tap(); } @Override public int tapAt() { return e.tapAt(); }
            @Override public String note(float x) { int m = midi(x), ch = chordFor(m, t); return ch > 0 ? Harmony.name(m, ch - 1) : SynthSong.NOTES[m % 12] + (m / 12 - 1); }
            @Override public void play(int f, float x, float up) { int m = midi(x); e.touch(t, (up - .4f) * 3.4f, Math.max(0, up - .55f) * 1.6f, Math.max(0, up - .75f) * 1.6f); if (at[f] == m) return; if (at[f] >= 0) e.chordOff(t, at[f], chordFor(at[f], t)); at[f] = m; int ch = chordFor(m, t); e.chordOn(t, m, ch, .85f); write(t, m, .85f, ch); tick(); }
            @Override public void let(int f) { if (at[f] >= 0) e.chordOff(t, at[f], chordFor(at[f], t)); at[f] = -1; e.touch(t, 0, 0, 0); }
        };
        if (hand > 1) { View x = touch(t, hand); live = x; e.listen(t); l.addView(x, rest(6)); }
        else if (hand == 1) { final int[] hk = new int[10], hc = new int[10]; final int root = s.root, lowest = 36 + root + octave * 12 + (base(t) >= 48 ? 12 : 0); final int[] steps = Harmony.STEPS[s.scale];
            SynthHex x = new SynthHex(c, new SynthHex.Player() {
                @Override public int low() { return lowest; } @Override public int hue() { return SynthiaSheet.this.hue(t); } @Override public float level() { return e.level(t); }
                @Override public boolean inKey(int m) { int d = Math.floorMod(m - root, 12); for (int q : steps) if (q == d) return true; return false; } @Override public boolean root(int m) { return Math.floorMod(m - root, 12) == 0; }
                @Override public String name(int m) { return SynthSong.NOTES[m % 12] + (m / 12 - 1); }
                @Override public void on(int f, int m, float v) { if (hk[f] > 0) e.chordOff(t, hk[f] - 1, hc[f]); hk[f] = m + 1; hc[f] = chordFor(m, t); e.chordOn(t, m, hc[f], v); write(t, m, v, hc[f]); tick(); }
                @Override public void off(int f) { if (hk[f] > 0) e.chordOff(t, hk[f] - 1, hc[f]); hk[f] = 0; }
            }); live = x; e.listen(t); l.addView(x, rest(6)); }
        else { SynthOrb o = new SynthOrb(c, by); live = o; e.listen(t); l.addView(o, rest(6)); } tick();
        LinearLayout b = row(); final int en = patchOf(t).engine; if (en == 0 && sheetOf == 0) sheetOf = 1; final int at0 = sheetOf; for (int i = en > 0 ? 0 : 1; i < 3; i++) { final int q = i; b.addView(chip(i == 0 ? SynthVst.NAMES[en] : i == 1 ? "Tone" : "Motion", i == at0, () -> { sheetOf = q; fill(); }), part(i == 0 ? 1.4f : 1, b.getChildCount() == 0 ? 0 : 5)); } b.addView(chip(lock ? "In key" : "All", lock, () -> { lock = !lock; fill(); }), part(.8f, 6)); b.addView(icon("minus", "Octave down", () -> { if (octave > -2) octave--; fill(); }), new LinearLayout.LayoutParams(SynthLook.dp(44), SynthLook.dp(48))); b.addView(icon("plus", "Octave up", () -> { if (octave < 2) octave++; fill(); }), new LinearLayout.LayoutParams(SynthLook.dp(44), SynthLook.dp(48))); for (int i = 0; i < b.getChildCount() - 2; i++) b.getChildAt(i).setPadding(0, 0, 0, 0); l.addView(b, wide(8));
        Say pc = v -> v < .005f ? "Off" : pct(v), sec = v -> ms(lin(v, .002f, 5)); 
        Knob bright = turn("Bright", t, p -> lon(p.cutoff, 40, 16000), (p, v) -> p.cutoff = lin(v, 40, 16000), v -> hz(lin(v, 40, 16000))), bite = turn("Bite", t, p -> p.resonance, (p, v) -> p.resonance = v, pc), drive = turn("Drive", t, p -> p.drive, (p, v) -> p.drive = v, pc), sub = turn("Sub", t, p -> p.subLevel, (p, v) -> p.subLevel = v, pc), fold = turn("Fold", t, p -> p.fold, (p, v) -> p.fold = v, pc);
        String[] kn = SynthVst.KNOBS[Math.max(0, Math.min(SynthVst.NAMES.length - 1, en))], tell = SynthVst.TELLS[Math.max(0, Math.min(SynthVst.NAMES.length - 1, en))]; Knob[] k = at0 == 0 ? new Knob[]{
            turn(kn[0], t, p -> p.m1, (p, v) -> p.m1 = v, pc).says(tell[0]), turn(kn[1], t, p -> p.m2, (p, v) -> p.m2 = v, pc).says(tell[1]), turn(kn[2], t, p -> p.m3, (p, v) -> p.m3 = v, pc).says(tell[2]), turn(kn[3], t, p -> p.m4, (p, v) -> p.m4 = v, pc).says(tell[3]),
            bright, bite, turn("Attack", t, p -> lon(p.ampA, .001f, 5), (p, v) -> p.ampA = lin(v, .001f, 5), v -> ms(lin(v, .001f, 5))), turn("Fade", t, p -> lon(p.ampR, .002f, 5), (p, v) -> p.ampR = lin(v, .002f, 5), sec)}
        : at0 == 1 && en > 0 ? new Knob[]{bright, bite, turn("Sweep", t, p -> p.filterEnv / 5, (p, v) -> p.filterEnv = v * 5, pc), turn("Sweep time", t, p -> lon(p.modD, .003f, 5), (p, v) -> p.modD = lin(v, .003f, 5), v -> ms(lin(v, .003f, 5))), fold, drive, sub, turn("Air", t, p -> p.noiseLevel, (p, v) -> p.noiseLevel = v, pc)}
        : at0 == 1 ? new Knob[]{
            fold, turn("Metal", t, p -> p.fmAmount / 6, (p, v) -> p.fmAmount = v * 6, pc), turn("Ring", t, p -> p.ring, (p, v) -> p.ring = v, pc), turn("Fat", t, p -> p.unison <= 1 ? 0 : p.unisonDetune / 80, (p, v) -> { p.unison = v < .02f ? 1 : v < .25f ? 3 : 5; p.unisonDetune = v * 80; p.unisonSpread = Math.max(p.unisonSpread, .6f); }, pc),
            bright, bite, drive, sub} : new Knob[]{
            turn("Attack", t, p -> lon(p.ampA, .002f, 5), (p, v) -> p.ampA = lin(v, .002f, 5), sec), turn("Decay", t, p -> lon(p.ampD, .002f, 5), (p, v) -> p.ampD = lin(v, .002f, 5), sec), turn("Hold", t, p -> p.ampS, (p, v) -> p.ampS = v, pc), turn("Fade", t, p -> lon(p.ampR, .002f, 5), (p, v) -> p.ampR = lin(v, .002f, 5), sec),
            turn("Speed", t, p -> lon(p.lfoRate, .1f, 30), (p, v) -> p.lfoRate = lin(v, .1f, 30), v -> Math.round(lin(v, .1f, 30) * 10) / 10f + " Hz"), turn("Wobble", t, p -> p.lfoCutoff / 3, (p, v) -> p.lfoCutoff = v * 3, pc), turn("Vibrato", t, p -> p.lfoPitch / 2, (p, v) -> p.lfoPitch = v * 2, pc), turn("Glide", t, p -> p.mono ? Math.max(.02f, p.glide / .5f) : 0, (p, v) -> { p.mono = v > .01f; p.glide = v * .5f; }, v -> v < .01f ? "Many notes" : pct(v))};
        knobSay = null; if (at0 == 0) { knobSay = SynthLook.text(c, SynthVst.SAYS[en], 12, SynthLook.EMBER); knobSay.setPadding(SynthLook.dp(4), SynthLook.dp(5), 0, 0); l.addView(knobSay); }
        for (int y = 0; y < 2; y++) { LinearLayout r = row(); for (int x = 0; x < 4; x++) r.addView(k[y * 4 + x], knob()); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, SynthLook.dp(92)); p.topMargin = SynthLook.dp(y == 0 ? 6 : 2); l.addView(r, p); }
    }
    /** The ways to play a synth by touch. On Play the first one is the keyboard, elsewhere the 3D body. */
    private static final String[] HANDS = {"3D Orb", "Hex Nebula", "Saber", "Harp", "Storm", "Holocron"}, HAND_ICON = {"orb", "hex", "saber", "harp", "storm", "wheel"};
    private void hands(LinearLayout l, int on, boolean keys, Pick done) {
        LinearLayout r = row(); for (int i = 0; i < HANDS.length; i++) { if (keys && i == 1) continue; final int k = i; TextView v = ichip(keys && i == 0 ? "piano" : HAND_ICON[i], keys && i == 0 ? "Keys" : HANDS[i], i == on, () -> done.at(k)); v.setPadding(SynthLook.dp(11), 0, SynthLook.dp(11), 0); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, SynthLook.dp(42)); p.rightMargin = SynthLook.dp(5); r.addView(v, p); }
        HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.addView(r); final View lit = r.getChildAt(keys && on > 1 ? on - 1 : on); sc.post(() -> sc.scrollTo(Math.max(0, lit.getLeft() - SynthLook.dp(60)), 0)); l.addView(sc, wide(4));
    }
    private View touch(int t, int kind) { SynthHand by = new Hand(t); return kind == 2 ? new SynthSaber(c, by) : kind == 3 ? new SynthHarp(c, by) : kind == 4 ? new SynthStorm(c, by) : new SynthWheel(c, by); }
    /** Two octaves of the song's scale, or of all twelve notes, for an instrument played by touch. */
    private final class Hand implements SynthHand {
        final int t, low; final int[] sc = Harmony.STEPS[lock ? s().scale : 23]; final int[][] held = new int[10][3]; final int[] ch = new int[10];
        Hand(int t) { this.t = t; low = base(t) + (lock ? s().root : 0) + octave * 12; }
        private int midi(int n) { return Math.max(12, Math.min(120, low + Math.floorDiv(n, sc.length) * 12 + sc[Math.floorMod(n, sc.length)])); }
        @Override public int count() { return sc.length * 2 + 1; } @Override public int octave() { return sc.length; }
        @Override public String name(int n) { int m = midi(n); return SynthSong.NOTES[m % 12] + (m / 12 - 1); } @Override public boolean root(int n) { return Math.floorMod(midi(n) - s().root, 12) == 0; }
        @Override public int hue() { return SynthiaSheet.this.hue(t); } @Override public float level() { return e.level(t); } @Override public SynthPatch sound() { return patchOf(t); }
        @Override public void on(int f, int n, float v) { if (f < 0 || f > 9) return; off(f); int m = midi(n); ch[f] = chordFor(m, t); held[f][0] = m; e.chordOn(t, m, ch[f], v); write(t, m, v, ch[f]); tick(); }
        @Override public void chord(int f, int n, float v) { if (f < 0 || f > 9) return; off(f); ch[f] = 0; for (int i = 0; i < 3; i++) { int m = midi(n + i * (sc.length == 12 ? i == 2 ? 3 : 4 : sc.length < 7 ? 1 : 2) + (sc.length == 12 && i == 2 ? 1 : 0)); held[f][i] = m; e.noteWith(t, m, v * .8f); write(t, m, v * .8f, 0); } tick(); }
        @Override public void off(int f) { if (f < 0 || f > 9) return; for (int i = 0; i < 3; i++) { if (held[f][i] > 0) e.chordOff(t, held[f][i], i == 0 ? ch[f] : 0); held[f][i] = 0; } }
        @Override public void shape(float bright, float shape, float shiver) { e.touch(t, bright, shape, shiver); }
    }
    private static String hz(double f) { return f < 1000 ? Math.round(f) + " Hz" : Math.round(f / 100) / 10f + " kHz"; }
    private void saveSound(final int t) {
        ask("Name your sound", s().own[t] == null ? SynthPatch.NAMES[s().patch[t]] : s().name[t], n -> { JSONObject o = h.store().object(MINE); try { o.put(n, patchOf(t).toJson().put("like", s().patch[t])); } catch (JSONException x) { return; } h.store().put(MINE, o); h.toast(n + " is in Yours, for any track"); });
    }
    /** Factory sounds by kind, the wild ones and the user's own. A tap plays it. */
    private void sounds(final int t, final int group) {
        LinearLayout head = row(); for (int i = 0; i < GROUPS.length; i++) { final int k = i; TextView v = chip(GROUPS[i], i == group, () -> sounds(t, k)); v.setPadding(SynthLook.dp(10), 0, SynthLook.dp(10), 0); v.setTextSize(SynthLook.sp(12)); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, SynthLook.dp(34)); q.rightMargin = SynthLook.dp(5); head.addView(v, q); }
        HorizontalScrollView hs = new HorizontalScrollView(c); hs.setHorizontalScrollBarEnabled(false); hs.addView(head); hs.setPadding(0, 0, 0, SynthLook.dp(10)); final int sel = group; hs.post(() -> { View v = head.getChildAt(sel); if (v != null) hs.scrollTo(Math.max(0, v.getLeft() - SynthLook.dp(40)), 0); });
        if (group == YOURS) {
            final JSONObject o = h.store().object(MINE); final List<String> n = new ArrayList<>(); for (Iterator<String> i = o.keys(); i.hasNext(); ) n.add(i.next()); java.util.Collections.sort(n); final int[] on = {-1};
            browse("Your sounds", hs, n.toArray(new String[0]), -1, 2, i -> { on[0] = i; keep(); JSONObject x = o.optJSONObject(n.get(i)); s().own[t] = SynthPatch.from(x); if (x != null) s().patch[t] = SynthSong.clamp(x.optInt("like"), 0, SynthPatch.NAMES.length - 1); changed(); hear(t); });
            LinearLayout l = (LinearLayout) ((android.view.ViewGroup) panel).getChildAt(0); if (n.isEmpty()) l.addView(SynthLook.text(c, "Sounds you save from the 3D synth come here.", 14, SynthLook.DIM), 2); else { LinearLayout r = row(); r.addView(chip("Rename", false, () -> { if (on[0] < 0) { h.toast("Tap a sound first"); return; } final String was = n.get(on[0]); ask("Name your sound", was, as -> { try { Object x = o.remove(was); o.put(as, x); } catch (JSONException ignored) {} h.store().put(MINE, o); sounds(t, YOURS); }); }), part(1, 0)); r.addView(chip("Delete", false, () -> { if (on[0] < 0) { h.toast("Tap a sound first"); return; } String was = n.get(on[0]); o.remove(was); h.store().put(MINE, o); sounds(t, YOURS); h.toast(was + " deleted"); }), part(1, 8)); l.addView(r, l.getChildCount() - 1, wide(10)); } return;
        }
        final int from = GROUP_AT[group][0], n = GROUP_AT[group][1] - from; browse("Sound of " + s().name[t], hs, java.util.Arrays.copyOfRange(SynthPatch.NAMES, from, from + n), s().own[t] != null ? -1 : s().patch[t] - from, 2, i -> { keep(); int p = from + i; s().patch[t] = p; s().own[t] = null; if (fresh == t) { s().src[t] = SynthSong.BASS + roleOf(p); if (!s().name[t].startsWith(SynthPatch.NAMES[p])) { s().name[t] = ""; s().name[t] = s().fresh(SynthPatch.NAMES[p]); } } changed(); hear(t); });
    }
    private int groupOf(int p) { for (int g = 0; g < GROUP_AT.length; g++) if (p >= GROUP_AT[g][0] && p < GROUP_AT[g][1]) return g; return 0; }
    private void changeSound(int t) { if (s().clip(t)) loadClip(t); else if (s().synth(t)) sounds(t, s().own[t] != null ? YOURS : groupOf(s().patch[t])); else drumSound(t); }
    private String drumFrom(int t) { UserKits.Kit u = UserKits.get(c, s().file[t]); return u != null ? u.name : s().kitOf[t] >= 0 ? SynthKits.KITS[s().kitOf[t]] : "Song's kit, " + kitName(); }
    /** The same drum from another kit, for this track only. */
    private void drumSound(final int t) {
        final List<UserKits.Kit> own = UserKits.list(c); final int o = own.size(), m = SynthKits.KITS.length; String[] n = new String[1 + m + o]; n[0] = "Song's kit"; for (int i = 0; i < m; i++) n[1 + i] = SynthKits.KITS[m - 1 - i]; int on = s().kitOf[t] >= 0 ? m - s().kitOf[t] : 0; for (int i = 0; i < o; i++) { n[1 + m + i] = own.get(i).name; if (own.get(i).id.equals(s().file[t])) on = 1 + m + i; }
        LinearLayout head = row(); for (int i = 0; i < 8; i++) { final int k = i; TextView v = chip(new String[]{"Kick", "Snare", "Clap", "Hat", "Open", "Perc", "808", "FX"}[i], i == s().src[t], () -> { keep(); s().src[t] = k; e.kit(); changed(); drumSound(t); hearSoon(t); }); v.setPadding(0, 0, 0, 0); v.setTextSize(12); head.addView(v, part(1, i == 0 ? 0 : 3)); } head.setPadding(0, 0, 0, SynthLook.dp(12));
        browse("Sound of " + s().name[t], head, n, on, 2, i -> { keep(); s().kitOf[t] = i == 0 || i > m ? -1 : m - i; s().file[t] = i > m ? own.get(i - 1 - m).id : ""; e.kit(); changed(); hearSoon(t); });
    }
    /** A drum's or an audio track's sound. */
    private void sample(LinearLayout l) {
        final int t = track; boolean drum = s().drum(t); LinearLayout a = row(); a.addView(chip(drum ? drumFrom(t) : s().file[t].isEmpty() ? "No sound" : "Your file", false, () -> changeSound(t)), part(1.7f, 0)); a.addView(chip(drum ? "Change" : "Change file", true, () -> changeSound(t)), part(1, 6)); l.addView(a, wide(6));
        Shape w = new Shape(); live = w; LinearLayout.LayoutParams p = rest(8); l.addView(w, p); LinearLayout k = row(); int[] q = {SynthSong.PITCH, SynthSong.LENGTH, SynthSong.DIRT, SynthSong.LEVEL}; for (int i : q) if (drum || i != SynthSong.LENGTH) k.addView(fxKnob(t, i), knob()); p = new LinearLayout.LayoutParams(-1, SynthLook.dp(112)); p.topMargin = SynthLook.dp(8); l.addView(k, p);
        TextView how = SynthLook.text(c, drum ? "Tap the wave to hear it, left for lower and right for higher. In the piano roll this drum plays any pitch." : "Place it on the Tracks page. It starts where its clip starts.", 12, SynthLook.DIM); how.setPadding(0, SynthLook.dp(8), 0, 0); tip(l, how);
    }

    // ---------------------------------------------------------------- EQ and effects, the same for every track

    private static final String[] BAND = {"Bell", "Low shelf", "High shelf", "Low cut", "High cut"};
    private int band; private TextView bandSay; private Slide bandQ;
    private static final String[] KNOB = SynthPatch.join(new String[]{"Volume", "Pan", "Pitch", "Length", "Low cut", "High cut", "Bite", "Drive", "Crush", "Chorus", "Reverb", "Echo", "Compressor", "Pump", "Wide", "Chop", "Force Pulse", "Kessel Run", "Hyperspace", "Carbonite", "Lightsaber", "Dry", "Reverb low cut", "Reverb high cut", "Mustafar", "Kyber edge", "Death Star", "Tatooine dust", "Podracer", "Order 66", "Bacta tank", "Holo ghost", "Detonator", "Force choke", "Dark speech", "Protocol droid"}, SynthDark.NAMES);
    /** What each one does, said at the top of its page when it is touched. */
    private static final String[] KNOB_SAYS = SynthPatch.join(new String[]{"how loud it is", "left to right", "up or down in half tones", "cuts its tail short", "takes the lows away", "takes the highs away", "a whistle where the high cut sits", "warm to wild", "bits and grit", "doubles and drifts", "how much reverb", "repeats in time", "evens it out and lifts it", "ducks under the kick", "spreads it out", "gates in time", "tremolo in eighths", "from ear to ear over a bar", "a jet sweeping past", "old tape wobble", "the hum of a blade", "how much of the sound itself stays", "keeps the lows out of the reverb", "keeps the highs out of the reverb", "folds it over in lava", "a cutting edge on top", "a new octave under it", "sand that moves with the sound", "a phaser that races", "fires the end of every beat again", "sinks it under water", "a ghost an octave up", "makes every hit explode", "strangles the tail", "makes it talk: oo, oh, ah, eh, ee", "everything hums the song's home note"}, SynthDark.TELLS);
    /** The six parts of a track's effects, each with its colour. Every knob lives in exactly one. */
    private static final String[] SECT = {"EQ", "Space", "Grit", "Motion", "Body", "Sith"}, SECT_ICON = {"eq", "space", "bolt", "wave", "sliders", "saber"};
    private static final String[] SECT_SAYS = {"Shape the tone. Touch a knob to see what it does", "Pick a reverb, then blend Wet with Dry", "Heat, dirt and weight", "Things that move in time with the song", "Level, length and punch", "Weapons, beasts and machines of the dark side"};
    private static final int[] SECT_HUE = {0xFFE9E4E6, 0xFFA97BFF, 0xFFFF6A2B, 0xFFFF3D7F, 0xFFFFC247, 0xFFFF2B3D};
    private static final int[][][] SECT_KNOBS = {
            {{SynthSong.LOWCUT, SynthSong.HIGHCUT, SynthSong.BITE, SynthSong.SPEECH}},
            {{SynthSong.ROOM, SynthSong.DRY, SynthSong.REVLOW, SynthSong.REVHIGH}, {SynthSong.ECHO, SynthSong.HOLO, SynthSong.SWIRL, SynthSong.WIDE}},
            {{SynthSong.DIRT, SynthSong.MUSTAFAR, SynthSong.STAR, SynthSong.EDGE}, {SynthSong.CRUSH, SynthSong.CARBON, SynthSong.SABER, SynthSong.DUST}},
            {{SynthSong.ORDER, SynthSong.BACTA, SynthSong.POD, SynthSong.HYPER}, {SynthSong.PULSE, SynthSong.KESSEL, SynthSong.PUMP, SynthSong.CHOP}},
            {{SynthSong.LEVEL, SynthSong.PLACE, SynthSong.PITCH, SynthSong.LENGTH}, {SynthSong.PUNCH, SynthSong.CHOKE, SynthSong.SQUEEZE, SynthSong.DROID}},
            {{SynthSong.TIE, SynthSong.TRACTOR, SynthSong.BOWCASTER, SynthSong.BLASTER}, {SynthSong.KRAYT, SynthSong.CLOAK, SynthSong.GHOST, SynthSong.PROBE}}};
    private static final int[] KNOB_HUE = new int[SynthSong.KNOBS]; static { for (int s = 0; s < SECT_KNOBS.length; s++) for (int[] r : SECT_KNOBS[s]) for (int k : r) KNOB_HUE[k] = SECT_HUE[s]; }
    private int sect; private TextView fxSay, knobSay;
    private SynthSong.Eqs eqs() { return track >= 0 && track < SynthSong.MAX ? s().eqs[track] : s().eq; }
    private Knob fxKnob(final int i, final int k) { Knob n = new Knob(k == SynthSong.ROOM ? "Wet" : k == SynthSong.REVLOW ? "Low cut" : k == SynthSong.REVHIGH ? "High cut" : KNOB[k], () -> s().knob(i, k), v -> s().knob(i, k, v), v -> knobSays(k, v), s().knobHome(i, k)); n.hue = KNOB_HUE[k]; n.strip = i; n.knob = k; n.tell = KNOB_SAYS[k]; return n; }
    private static String knobSays(int k, float v) {
        switch (k) {
            case SynthSong.PLACE: return Math.abs(v - .5f) < .01f ? "Center" : (v < .5f ? "Left " : "Right ") + Math.round(Math.abs(v - .5f) * 200);
            case SynthSong.PITCH: int n = Math.round((v - .5f) * 24); return (n > 0 ? "+" : "") + n;
            case SynthSong.LENGTH: case SynthSong.DRY: return v > .995f ? "Full" : pct(v);
            case SynthSong.LOWCUT: case SynthSong.REVLOW: return v < .005f ? "Off" : Math.round(20 * Math.pow(50, v)) + " Hz";
            case SynthSong.HIGHCUT: case SynthSong.REVHIGH: if (v > .995f) return "Off"; double f = 200 * Math.pow(100, v); return f < 1000 ? Math.round(f) + " Hz" : Math.round(f / 100) / 10f + " kHz";
            case SynthSong.LEVEL: return Math.round(v * 150) + "%";
            default: return v < .005f ? "Off" : pct(v);
        }
    }
    private void fxPage(LinearLayout to, final int i) { LinearLayout l = column(); scroll(l, to, rest(6)); fxInto(l, i); }
    /** Five parts under one row of buttons: a lit word has something turned on. One line above the knobs says what the one you touch does. */
    private void fxInto(LinearLayout l, final int i) {
        final boolean one = i < SynthSong.MAX; final SynthSong s = s(); LinearLayout tabs = row();
        for (int q = 0; q < SECT.length; q++) {
            final int to = q; boolean on = q == sect, used = used(i, q); int hue = SECT_HUE[q]; TextView v = chip(SECT[q] + (used ? " \u2022" : ""), () -> { sect = to; fill(); }); SynthIcon g = new SynthIcon(SECT_ICON[q], on ? SynthLook.on(hue) : hue); int z = SynthLook.dp(20); g.setBounds(0, 0, z, z); v.setCompoundDrawables(null, g, null, null); v.setCompoundDrawablePadding(SynthLook.dp(2)); v.setPadding(0, SynthLook.dp(7), 0, SynthLook.dp(4)); v.setTextSize(SynthLook.sp(12.5f));
            v.setBackground(on ? SynthLook.round(hue, 16, 0xFFFFFFFF) : SynthLook.chip(16)); v.setTextColor(on ? SynthLook.on(hue) : used ? hue : SynthLook.INK); v.setSelected(on); v.setContentDescription(SECT[q] + (used ? ", in use" : "")); LinearLayout.LayoutParams p = part(1, q == 0 ? 0 : 5); p.height = SynthLook.dp(54); tabs.addView(v, p);
        }
        l.addView(tabs);
        LinearLayout h1 = row(); fxSay = SynthLook.text(c, SECT_SAYS[sect], 13, SynthLook.mix(SECT_HUE[sect], 0xFFFFFFFF, .25f)); fxSay.setMaxLines(2); h1.addView(fxSay, new LinearLayout.LayoutParams(0, -2, 1)); if (one && !s.clip(i)) h1.addView(icon("play", "Hear it", () -> hear(i)), sq(42));
        h1.addView(icon("undo", "Back to the raw sound", () -> { keep(); s().resetStrip(i); s().still(i); if (one) s().eqs[i].flat(); changed(); fill(); h.toast("Back to the raw sound. Undo brings it back"); }), sq(42)); l.addView(h1, wide(6));
        if (sect == 0 && one) eqView(l); if (sect == 1) rooms(l, i);
        knobRows(l, i, SECT_KNOBS[sect], 104);
        if (!one) tip(l, SynthLook.text(c, "These go on top of what each track has. Nothing you set on one track is lost.", 11, SynthLook.DIM));
        TextView n = SynthLook.text(c, "Drag a knob up or down, double tap it to reset. Every sound starts raw.", 11, SynthLook.DIM); n.setPadding(0, SynthLook.dp(8), 0, SynthLook.dp(12)); tip(l, n);
    }
    private void knobRows(LinearLayout l, int i, int[][] rows, int tall) {
        for (int[] y : rows) { LinearLayout r = row(); for (int k : y) { if (i < SynthSong.MAX && s().clip(i) && k == SynthSong.LENGTH) r.addView(new View(c), knob()); else r.addView(fxKnob(i, k), knob()); } LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, SynthLook.dp(tall)); p.topMargin = SynthLook.dp(6); l.addView(r, p); }
    }
    /** Whether anything in a part is away from its usual place. */
    private boolean used(int i, int q) { SynthSong s = s(); if (q == 0 && i < SynthSong.MAX && s.eqs[i].works()) return true; if (i < SynthSong.MAX && q == 1 && s.space[i] > 0 && s.knob(i, SynthSong.ROOM) > .005f) return true; for (int[] r : SECT_KNOBS[q]) for (int k : r) if (k != SynthSong.LEVEL && k != SynthSong.PLACE && Math.abs(s.knob(i, k) - s.knobHome(i, k)) > .005f || s.lines[i][k] != null) return true; return false; }
    private int roomsAt;
    /** The reverbs. On the whole song a tap gives every track the same one. */
    private void rooms(LinearLayout l, final int i) {
        final SynthSong s = s(); final boolean one = i < SynthSong.MAX; int now = one ? s.space[i] : s.count == 0 ? 0 : s.space[s.order[0]]; if (!one) for (int q = 0; q < s.count; q++) if (s.space[s.order[q]] != now) { now = -1; break; }
        final int on = now, hue = SECT_HUE[1]; LinearLayout r = row(); for (int q = 0; q < SynthSpace.NAMES.length; q++) {
            final int k = q; TextView v = chip(SynthSpace.NAMES[q], () -> { keep(); if (one) s().space[i] = k; else for (int x = 0; x < s().count; x++) s().space[s().order[x]] = k; if (s().knob(i, SynthSong.ROOM) < .005f) s().knob(i, SynthSong.ROOM, one ? .4f : .2f); changed(); fill(); if (one && !e.playing() && !s().clip(i)) hear(i); }); v.setBackground(q == on ? SynthLook.round(hue, 18, 0xFFFFFFFF) : SynthLook.chip(18)); v.setTextColor(q == on ? SynthLook.on(hue) : SynthLook.INK); v.setSelected(q == on);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, SynthLook.dp(46)); p.rightMargin = SynthLook.dp(6); r.addView(v, p); }
        final HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.addView(r); sc.setOnScrollChangeListener((v, x, y, ox, oy) -> roomsAt = x); final int to = roomsAt; sc.post(() -> sc.scrollTo(to, 0)); LinearLayout.LayoutParams p = wide(4); p.height = SynthLook.dp(48); l.addView(sc, p);
        TextView t = SynthLook.text(c, on < 0 ? "Your tracks use different reverbs. A tap gives all of them the same one" : SynthSpace.SAYS[on], 12, SynthLook.DIM); t.setPadding(SynthLook.dp(4), SynthLook.dp(4), 0, SynthLook.dp(4)); l.addView(t);
    }
    /** The curve, the band that is picked and its focus. */
    private void eqView(LinearLayout l) {
        final SynthSong.Eqs q = eqs(); band = Math.min(band, Math.max(0, q.n - 1)); Curve cv = new Curve(); live = cv; LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, SynthLook.dp(200)); cp.topMargin = SynthLook.dp(4); l.addView(cv, cp);
        LinearLayout a = row(); bandQ = null; bandSay = SynthLook.text(c, "", 13, SynthLook.INK); a.addView(bandSay, new LinearLayout.LayoutParams(0, -2, 1));
        if (q.n > 0) { a.addView(chip(BAND[q.type[band]], false, () -> pick("Band " + (band + 1), BAND, q.type[band], i -> { keep(); q.type[band] = i; if (i > 2) q.q[band] = .7f; changed(); fill(); })), new LinearLayout.LayoutParams(-2, SynthLook.dp(42))); a.addView(icon("trash", "Remove this band", () -> { keep(); q.remove(band); changed(); fill(); }), new LinearLayout.LayoutParams(SynthLook.dp(42), SynthLook.dp(42))); }
        l.addView(a, wide(4)); if (q.n > 0) { bandQ = new Slide("Focus", .2f, 8, 1, () -> Math.min(8, q.q[band]), v -> q.q[band] = v, v -> "Q " + Math.round(v * 10) / 10f); l.addView(bandQ, wide(0)); }
        LinearLayout b = row(); b.addView(chip(q.n < q.type.length ? "+ Add band  " + q.n + "/" + q.type.length : q.n + " bands, the most", false, () -> { if (q.n >= q.type.length) return; keep(); band = q.add(); changed(); fill(); }), part(1.5f, 0)); b.addView(chip("Flatten", false, () -> { keep(); q.flat(); changed(); fill(); }), part(1, 8)); l.addView(b, wide(2)); bandRow();
    }

    // ---------------------------------------------------------------- curves: knobs that move through the song

    private static final int[] CURVE_ORDER; static { int n = 0; int[] a = new int[SynthSong.KNOBS]; for (int[][] s : new int[][][]{{{SynthSong.LEVEL, SynthSong.HIGHCUT, SynthSong.LOWCUT, SynthSong.ROOM, SynthSong.ECHO, SynthSong.PLACE}}, SECT_KNOBS[0], SECT_KNOBS[1], SECT_KNOBS[2], SECT_KNOBS[3], SECT_KNOBS[4], SECT_KNOBS[5]}) for (int[] r : s) for (int k : r) { boolean had = false; for (int i = 0; i < n; i++) had |= a[i] == k; if (!had) a[n++] = k; } CURVE_ORDER = a; }
    private int curveKnob, curveScroll; private float curveFrom, curveBars;
    /** Between which heights the ready-made shapes of a knob move. */
    private float[] curveRange(int strip, int k) {
        switch (k) {
            case SynthSong.LEVEL: return new float[]{0, 2 / 3f}; case SynthSong.HIGHCUT: case SynthSong.REVHIGH: return new float[]{.25f, 1}; case SynthSong.DRY: return new float[]{0, 1}; case SynthSong.LOWCUT: case SynthSong.REVLOW: return new float[]{0, .65f}; case SynthSong.PLACE: return new float[]{0, 1}; case SynthSong.PITCH: return new float[]{0, .5f}; case SynthSong.LENGTH: return new float[]{.15f, 1};
            default: float a = s().knob(strip, k); return new float[]{a > .6f ? 0 : a, a > .6f ? a : Math.max(.7f, a)};
        }
    }
    private String curveSays(int k, float v) { if (k != SynthSong.LEVEL) return knobSays(k, v); int n = Math.round(v * 150); return n == 100 ? "As the fader" : n + "%"; }
    private void curves(LinearLayout l, final int i) {
        boolean one = i < SynthSong.MAX; if (one && s().clip(i) && curveKnob == SynthSong.LENGTH) curveKnob = SynthSong.LEVEL; bar = Math.max(0, Math.min(bar, s().songBars - 1));
        LinearLayout r = row(); for (int k : CURVE_ORDER) {
            if (one && s().clip(i) && k == SynthSong.LENGTH) continue; final int q = k; boolean has = s().lines[i][k] != null, on = k == curveKnob; TextView v = chip(KNOB[k], () -> { curveKnob = q; fill(); }); int hue = KNOB_HUE[k];
            v.setBackground(SynthLook.round(on ? hue : has ? shade(hue, .4f) : SynthLook.CARD, 18, has || on ? hue : SynthLook.LINE)); v.setTextColor(on ? SynthLook.on(hue) : SynthLook.INK); v.setPadding(SynthLook.dp(13), 0, SynthLook.dp(13), 0); v.setSelected(on); v.setContentDescription(KNOB[k] + (has ? ", has a curve" : ""));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, SynthLook.dp(42)); p.rightMargin = SynthLook.dp(5); r.addView(v, p);
        }
        final HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.addView(r); sc.setOnScrollChangeListener((v, x, y, ox, oy) -> curveScroll = x); final int to = curveScroll; sc.post(() -> sc.scrollTo(to, 0)); l.addView(sc, wide(6));
        final Bend b = new Bend(i, curveKnob); live = b; l.addView(b, rest(6));
        zoomBar = new Slide("Zoom", 0, 1, 0, () -> 1 - log(b.bars(), 2, Math.max(4, s().songBars)), v -> b.zoom(2 * (float) Math.pow(Math.max(4, s().songBars) / 2f, 1 - v), bar + .5f, .5f), v -> { int n = Math.round(b.bars()); return n + " bars"; }); l.addView(zoomBar, new LinearLayout.LayoutParams(-1, SynthLook.dp(40)));
        LinearLayout a = row(); a.addView(SynthLook.text(c, "From bar " + (bar + 1), 12, SynthLook.DIM), new LinearLayout.LayoutParams(-2, -2));
        for (int n : SPANS) { TextView t = chip(n == 1 ? "1 bar" : n + " bars", n == span, () -> { span = n; fill(); }); t.setPadding(0, 0, 0, 0); a.addView(t, part(1, 5)); } l.addView(a);
        LinearLayout d = row(); String[] ic = {"rise", "fall", "dip", "pulse"}; for (int k = 0; k < 4; k++) { final int q = k; TextView t = ichip(ic[k], SynthLine.SHAPES[k], true, () -> shapeIn(i, q)); t.setPadding(SynthLook.dp(3), 0, SynthLook.dp(3), 0); d.addView(t, part(1, k == 0 ? 0 : 5)); }
        d.addView(icon("trash", "Remove this curve", () -> { if (s().lines[i][curveKnob] == null) { h.toast("There is no " + KNOB[curveKnob].toLowerCase(java.util.Locale.ROOT) + " curve here"); return; } keep(); s().lines[i][curveKnob] = null; changed(); fill(); h.toast("Curve removed. Undo brings it back"); }), new LinearLayout.LayoutParams(SynthLook.dp(48), SynthLook.dp(48))); l.addView(d, wide(5));
        TextView w = SynthLook.text(c, s().songLength() == 0 ? "Curves play with the song, and the song is still empty. Add clips in Tracks first." : "Draw with a finger. Tap to add a point, tap a point to remove it, drag one to move it. Tap a bar number to choose where a shape starts. Curves only play in the song, not in Beat.", 11, SynthLook.DIM); w.setPadding(0, SynthLook.dp(5), 0, SynthLook.dp(6)); tip(l, w);
    }
    private void shapeIn(int i, int kind) {
        int from = bar * 16, n = Math.min(span, s().songBars - bar) * 16; float[] q = curveRange(i, curveKnob); keep();
        s().lines[i][curveKnob] = SynthLine.shape(s().lines[i][curveKnob], s().rest(i, curveKnob), kind, from, n, q[0], q[1], Math.max(16, s().songLength() * 16)); changed(); fill();
    }
    /** One knob's curve over the song. The strip at the top holds the bars: tap one to start there, drag to look elsewhere. */
    private final class Bend extends Drawn {
        final int strip, knob, hue; final float top = SynthLook.dp(30), pad = SynthLook.dp(12); final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        // a finger: on the ruler, on a point, or drawing
        int held = -1, n; float dx, dy, from0; boolean ruler, drawing, dragged, two; SynthLine was; final int[] px = new int[SynthLine.END + 1]; final float[] pv = new float[SynthLine.END + 1]; int lastStep; float lastV;
        final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { float at = d.getFocusX() / getWidth(); zoom(bars() / d.getScaleFactor(), curveFrom + at * bars(), at); if (zoomBar != null) zoomBar.invalidate(); return true; }
        });
        Bend(int strip, int knob) { this.strip = strip; this.knob = knob; hue = KNOB_HUE[knob]; setContentDescription(KNOB[knob] + " through the song"); if (bar < curveFrom || bar >= curveFrom + bars()) look(bar - bars() / 4); else look(curveFrom); }
        float bars() { float all = Math.max(4, s().songBars); return curveBars <= 0 ? all : Math.max(2, Math.min(all, curveBars)); }
        void look(float from) { curveFrom = Math.max(0, Math.min(s().songBars - bars(), from)); if (curveFrom < 0) curveFrom = 0; }
        /** Shows this many bars, with one place kept at a part of the width. */
        void zoom(float n, float keep, float part) { float all = Math.max(4, s().songBars); curveBars = n > all * .985f ? 0 : Math.max(2, n); look(keep - bars() * part); invalidate(); }
        float per() { return getWidth() / (bars() * 16); }
        float xOf(float step) { return (step - curveFrom * 16) * per(); }
        float low() { return getHeight() - pad; } float high() { return top + pad; }
        float yOf(float v) { return low() - (low() - high()) * v; }
        /** Steps a point jumps by: finer when you are closer. */
        int grid() { return per() > SynthLook.dp(10) ? 1 : per() > SynthLook.dp(3) ? 2 : 4; }
        int stepAt(float x, int by) { return Math.max(0, Math.min(s().songBars * 16, Math.round((curveFrom * 16 + x / per()) / by) * by)); }
        float valueAt(float y) {
            float v = Math.max(0, Math.min(1, (low() - y) / (low() - high()))), r = s().rest(strip, knob); if (Math.abs(v - r) < .025f) return r;
            return knob == SynthSong.PITCH ? Math.round(v * 24) / 24f : v;
        }
        SynthLine line() { return s().lines[strip][knob]; }
        void put(SynthLine l) { s().lines[strip][knob] = l; invalidate(); }
        int near(float x, float y) { SynthLine l = line(); int at = -1; double best = SynthLook.dp(24); if (l != null) for (int i = 0; i < l.size(); i++) { double d = Math.hypot(xOf(l.x[i]) - x, yOf(l.v[i]) - y); if (d < best) { best = d; at = i; } } return at; }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int w = getWidth(), end = s.songLength(); float cw = per() * 16; box(k, 0, 0, w, getHeight(), SynthLook.dp(12), SynthLook.PANEL); k.save(); k.clipRect(0f, 0f, w, getHeight());
            int a = (int) curveFrom, z = Math.min(s.songBars, (int) Math.ceil(curveFrom + bars())), every = cw >= SynthLook.dp(24) ? 1 : cw >= SynthLook.dp(12) ? 2 : 4;
            box(k, xOf(bar * 16), SynthLook.dp(3), Math.max(xOf(Math.min(s.songBars, bar + span) * 16), xOf(bar * 16) + SynthLook.dp(4)), getHeight() - SynthLook.dp(3), SynthLook.dp(6), T.alpha(SynthLook.ACCENT, .2f));
            for (int b = a; b < z; b++) {
                float x = xOf(b * 16); boolean any = false; if (strip < SynthSong.MAX) any = s.arr[strip][b] != 0; else for (int i = 0; i < s.count && !any; i++) any = s.arr[s.order[i]][b] != 0;
                if (any) box(k, x, top, x + cw + 1, getHeight(), 0, T.alpha(strip < SynthSong.MAX ? hue(strip) : SynthLook.ACCENT, .13f));
                box(k, x, b % 4 == 0 ? SynthLook.dp(6) : top, x + SynthLook.dp(1), getHeight(), 0, T.alpha(SynthLook.INK, b % 4 == 0 ? .24f : .1f)); if (cw > SynthLook.dp(70)) for (int q = 4; q < 16; q += 4) box(k, x + q * per(), top, x + q * per() + 1, getHeight(), 0, T.alpha(SynthLook.INK, .06f));
                if (b % every == 0) { tx.setTextSize(SynthLook.dp(12)); label(k, "" + (b + 1), x + SynthLook.dp(5), top / 2, b == bar ? SynthLook.INK : b < end ? SynthLook.EMBER : SynthLook.DIM); }
            }
            float ry = yOf(s.rest(strip, knob)); for (float x = 0; x < w; x += SynthLook.dp(10)) box(k, x, ry - SynthLook.dp(.5f), x + SynthLook.dp(5), ry + SynthLook.dp(.5f), 0, T.alpha(SynthLook.INK, .45f));
            SynthLine l = line(); int f = Math.max(0, (int) Math.floor(curveFrom * 16)), t = Math.min(s.songBars * 16, (int) Math.ceil((curveFrom + bars()) * 16));
            if (l != null) {
                trace(k, l, f, t, curveFrom * 16, per(), high(), low(), T.alpha(hue, .25f), SynthLook.dp(9)); trace(k, l, f, t, curveFrom * 16, per(), high(), low(), hue, SynthLook.dp(3));
                for (int i = 0; i < l.size(); i++) { float x = xOf(l.x[i]); if (x < -pad || x > w + pad) continue; p.setColor(SynthLook.VOID); k.drawCircle(x, yOf(l.v[i]), SynthLook.dp(i == held ? 10 : 6), p); p.setColor(i == held ? SynthLook.INK : hue); k.drawCircle(x, yOf(l.v[i]), SynthLook.dp(i == held ? 8 : 4.5f), p); }
            }
            if (drawing) { edge.setColor(SynthLook.INK); edge.setStrokeWidth(SynthLook.dp(3)); int pre = -1; for (int i = 0; i < px.length; i++) if (pv[i] >= 0) { if (pre >= 0) k.drawLine(xOf(pre), yOf(pv[pre]), xOf(i), yOf(pv[i]), edge); pre = i; } }
            tx.setTextSize(SynthLook.dp(12)); tx.setTextAlign(Paint.Align.RIGHT); label(k, curveSays(knob, 1), w - SynthLook.dp(8), high() + SynthLook.dp(15), SynthLook.DIM); label(k, curveSays(knob, 0), w - SynthLook.dp(8), low() - SynthLook.dp(13), SynthLook.DIM); tx.setTextAlign(Paint.Align.LEFT);
            String say = null; float sx = 0, sy = 0; if (held >= 0 && l != null && held < l.size()) { say = "Bar " + place(l.x[held]) + "   " + curveSays(knob, l.v[held]); sx = xOf(l.x[held]); sy = yOf(l.v[held]); } else if (drawing) { say = "Bar " + place(lastStep) + "   " + curveSays(knob, lastV); sx = xOf(lastStep); sy = yOf(lastV); }
            if (say != null) { tx.setTextSize(SynthLook.dp(14)); float q = tx.measureText(say) + SynthLook.dp(20), bx = Math.max(0, Math.min(w - q, sx - q / 2)), by = sy - SynthLook.dp(58) < top ? sy + SynthLook.dp(34) : sy - SynthLook.dp(58); box(k, bx, by, bx + q, by + SynthLook.dp(26), SynthLook.dp(9), SynthLook.INK); label(k, say, bx + SynthLook.dp(10), by + SynthLook.dp(13), 0xFF05060B); }
            else if (l == null) { tx.setTextSize(SynthLook.dp(13)); tx.setTextAlign(Paint.Align.CENTER); label(k, "Draw here to move " + KNOB[knob].toLowerCase(java.util.Locale.ROOT), w / 2f, (high() + low()) / 2, SynthLook.INK); tx.setTextAlign(Paint.Align.LEFT); }
            int st = e.playing() && e.songMode() ? e.songStep() : -1; if (st >= 0) { float at = st + e.phase(), x = xOf(at); box(k, x - SynthLook.dp(1), SynthLook.dp(3), x + SynthLook.dp(1), getHeight(), 0, SynthLook.INK); if (l != null) { p.setColor(SynthLook.INK); k.drawCircle(x, yOf(l.at(at)), SynthLook.dp(6), p); } }
            k.restore(); line(k, 0, 0, w, getHeight(), SynthLook.dp(12), SynthLook.dp(1), SynthLook.LINE);
        }
        private String place(int st) { return (st / 16 + 1) + "." + (st % 16 / 4 + 1) + (st % 4 == 0 ? "" : "." + (st % 4 + 1)); }
        /** Takes the finger's way into the drawing, filling the steps a fast finger skipped. */
        private void ink(float x, float y) {
            int st = stepAt(x, 1); float v = valueAt(y); if (n == 0) pv[st] = v; else { int d = st > lastStep ? 1 : -1; for (int i = lastStep; i != st; ) { i += d; pv[i] = lastV + (v - lastV) * (i - lastStep) / (st - lastStep); } pv[st] = v; } n++; lastStep = st; lastV = v;
        }
        private void drawn() {
            int m = 0, from = -1, to = 0; for (int i = 0; i < pv.length; i++) if (pv[i] >= 0) { if (from < 0) from = i; to = i; px[m] = i; pv[m++] = pv[i]; } if (m == 0) return;
            if (from == to) return; int edgeOf = Math.max(4, Math.round(SynthLook.dp(18) / per())), last = Math.max(16, s().songLength() * 16); // close to an end of the song means all the way
            if (from > 0 && from <= edgeOf) { System.arraycopy(px, 0, px, 1, m); System.arraycopy(pv, 0, pv, 1, m); m++; px[0] = from = 0; pv[0] = pv[1]; } if (to < last && last - to <= edgeOf) { px[m] = to = last; pv[m] = pv[m - 1]; m++; }
            m = SynthLine.thin(px, pv, m, .02f); keep(); put(SynthLine.draw(line(), s().rest(strip, knob), from, to, Math.max(16, s().songLength() * 16), px, pv, m)); changed();
        }
        private void drop() { if (held >= 0 && dragged) { put(was); if (!undo.isEmpty()) undo.pop(); } held = -1; drawing = ruler = dragged = false; invalidate(); }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked(); float x = m.getX(), y = m.getY();
            if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); two = dragged = drawing = false; dx = x; dy = y; from0 = curveFrom; ruler = y < top; held = ruler ? -1 : near(x, y); was = line(); n = 0; pinch.onTouchEvent(m); invalidate(); return true; }
            if (m.getPointerCount() > 1 && !two) { drop(); two = true; } pinch.onTouchEvent(m); if (two) return true;
            if (a == MotionEvent.ACTION_MOVE) {
                if (!dragged && Math.hypot(x - dx, y - dy) > slop) { dragged = true; if (held >= 0) keep(); else if (!ruler) { java.util.Arrays.fill(pv, -1); drawing = true; ink(dx, dy); } }
                if (!dragged) return true;
                if (ruler) look(from0 - (x - dx) / (per() * 16)); else if (held >= 0 && was != null) put(was.moved(held, stepAt(x, grid()), valueAt(y))); else { for (int i = 0; i < m.getHistorySize(); i++) ink(m.getHistoricalX(i), m.getHistoricalY(i)); ink(x, y); }
                invalidate(); return true;
            }
            if (a == MotionEvent.ACTION_CANCEL) { drop(); return true; } if (a != MotionEvent.ACTION_UP) return true;
            if (ruler) { if (!dragged) { bar = Math.max(0, Math.min(s().songBars - 1, (int) (curveFrom + x / (per() * 16)))); T.tick(this); if (e.playing() && e.songMode() && bar < s().songLength()) e.playSong(bar); post(SynthiaSheet.this::fill); } }
            else if (dragged) { if (held >= 0) changed(); else { drawing = false; boolean none = was == null; drawn(); if (none && line() != null) post(SynthiaSheet.this::fill); } }
            else { keep(); if (held >= 0) put(was.without(held)); else if (was == null) { int st = stepAt(x, grid()); put(st == 0 ? SynthLine.flat(valueAt(y)) : SynthLine.flat(s().rest(strip, knob)).with(st, valueAt(y))); } else put(was.with(stepAt(x, grid()), valueAt(y))); T.tick(this); changed(); if (was == null || line() == null) post(SynthiaSheet.this::fill); }
            held = -1; ruler = dragged = false; invalidate(); return true;
        }
    }

    private static String ms(double s) { return s < .01 ? Math.round(s * 10000) / 10f + " ms" : s < 1 ? Math.round(s * 1000) + " ms" : Math.round(s * 10) / 10f + " s"; }
    private LinearLayout.LayoutParams knob() { return new LinearLayout.LayoutParams(0, -1, 1); }
    private void bandRow() { SynthSong.Eqs q = eqs(); if (bandSay == null) return; if (q.n == 0) { bandSay.setText("No bands"); return; } float g = q.g[band]; bandSay.setText("Band " + (band + 1) + "   " + hz(q.f[band]) + (q.type[band] < 3 ? "   " + (g > 0 ? "+" : "") + Math.round(g * 10) / 10f + " dB" : "")); if (bandQ != null) bandQ.invalidate(); }

    // ---------------------------------------------------------------- play, mixer and master

    private int playMode = 2;
    private void playing(LinearLayout l) {
        LinearLayout m = row(); String[][] md = {{"drum", "Drums"}, {"piano", "Synths"}, {"grid", "Both"}}; for (int i = 0; i < 3; i++) { final int k = i; m.addView(ichip(md[i][0], md[i][1], playMode == i, () -> { playMode = k; h.store().put("synthiaPlayMode", k); fill(); }), part(1, i == 0 ? 0 : 5)); } l.addView(m);
        boolean drumsOn = playMode != 1, keysOn = playMode != 0;
        LinearLayout a = row(); if (drumsOn) a.addView(ichip("drum", kitName(), false, this::kits), part(1, 0)); if (keysOn) a.addView(ichip("music", brushName(), brushChord != 0, this::chordMenu), part(1, a.getChildCount() == 0 ? 0 : 5));
        a.addView(ichip("record", rec ? "Recording" : "Record", rec, () -> { rec = !rec; if (rec) { keep(); if (!e.playing() || e.songMode()) { int in = SynthSettings.countIn(h.store()); if (in > 0) e.playCounted(in); else e.play(); tick(); head(); } } fill(); }), part(1, 5)); l.addView(a, wide(5));
        if (drumsOn) { Pads pads = new Pads(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, keysOn ? .8f : 1); p.topMargin = SynthLook.dp(6); l.addView(pads, p); if (!keysOn) return; }
        LinearLayout b = row(); for (int t : synths()) { final int k = t; TextView v = chip(s().name[t], t == player, () -> { player = k; octave = 0; fill(); }); if (t == player) { v.setBackground(SynthLook.tint(hue(t), 18)); v.setTextColor(SynthLook.INK); } LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, SynthLook.dp(32)); q.rightMargin = SynthLook.dp(5); b.addView(v, q); } HorizontalScrollView hs = new HorizontalScrollView(c); hs.setHorizontalScrollBarEnabled(false); hs.addView(b); LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, SynthLook.dp(34)); hp.topMargin = SynthLook.dp(6); l.addView(hs, hp);
        if (player < 0) { TextView none = SynthLook.text(c, "Add a synth track to get a keyboard", 13, SynthLook.DIM); none.setGravity(Gravity.CENTER); l.addView(none, rest(8)); return; }
        LinearLayout d = row(); d.addView(icon("minus", "Octave down", () -> { if (octave > -2) octave--; fill(); }), sq(38));
        d.addView(ichip("orb", "3D synth", true, () -> open(player, SOUND)), part(1.1f, 0)); d.addView(chip(lock ? "In key" : "All keys", lock, () -> { lock = !lock; fill(); }), part(.9f, 5)); d.addView(ichip("music", keyName(), false, this::keyMenu), part(1.1f, 5)); for (int i = 1; i < 4; i++) d.getChildAt(i).setPadding(0, 0, 0, 0);
        d.addView(icon("plus", "Octave up", () -> { if (octave < 2) octave++; fill(); }), sq(38)); l.addView(d, wide(5));
        hands(l, playHand, true, i -> { playHand = i; h.store().put("synthiaPlayHand", i); fill(); });
        View k = playHand > 1 ? touch(player, playHand) : new Keys(); if (playHand > 1) { live = k; e.listen(player); tick(); } LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, keysOn && drumsOn ? 1.2f : 1); p.topMargin = SynthLook.dp(6); l.addView(k, p);
    }
    private int deskAt;
    private void mix(LinearLayout l) {
        LinearLayout r = row(); final HorizontalScrollView sc = new HorizontalScrollView(c); sc.setHorizontalScrollBarEnabled(false); sc.setFillViewport(true); Desk d = new Desk(false), m = new Desk(true); live = d; beside = m; sc.addView(d, new FrameLayout.LayoutParams(-2, -1)); r.addView(sc, new LinearLayout.LayoutParams(0, -1, 1)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(SynthLook.dp(Desk.WIDE), -1); p.leftMargin = SynthLook.dp(6); r.addView(m, p); l.addView(r, rest(0));
        sc.setOnScrollChangeListener((v, x, y, ox, oy) -> { deskAt = x; d.invalidate(); }); final int to = deskAt; sc.post(() -> sc.scrollTo(to, 0)); TextView how = SynthLook.text(c, "Tap a slot or a name to open it. Drag knobs and faders up or down, double tap to reset. Swipe for more tracks.", 12, SynthLook.DIM); how.setPadding(0, SynthLook.dp(6), 0, 0); tip(l, how);
    }
    private void master(LinearLayout l) {
        Say db = v -> (v > 0 ? "+" : "") + Math.round(v * 10) / 10f + " dB"; l.addView(SynthLook.heading(c, title.isEmpty() ? "Finished sound" : title, 18)); eqView(l);
        LinearLayout k = row(); k.setPadding(0, SynthLook.dp(8), 0, 0); k.addView(new Knob("Compress", () -> s().glue, v -> s().glue = v), knob());
        k.addView(new Knob("Attack", () -> s().attack, v -> s().attack = v, v -> ms(.001 * Math.pow(2, 6.6 * v)), .35f), knob()); k.addView(new Knob("Release", () -> s().release, v -> s().release = v, v -> ms(.03 * Math.pow(2, 5.1 * v)), .35f), knob());
        k.addView(new Knob("Gain", () -> (s().makeup + 12) / 24, v -> s().makeup = Math.abs(v - .5f) < .015f ? 0 : v * 24 - 12, v -> { float d = Math.round((v * 24 - 12) * 10) / 10f; return (d > 0 ? "+" : "") + d + " dB"; }, .5f), knob()); l.addView(k, new LinearLayout.LayoutParams(-1, SynthLook.dp(108)));
        k = row(); k.setPadding(0, SynthLook.dp(4), 0, 0); k.addView(new Knob("Saturate", () -> s().drive, v -> s().drive = v), knob()); k.addView(new Knob("Chorus", () -> s().chorus, v -> s().chorus = v), knob()); k.addView(new Knob("Phaser", () -> s().phaser, v -> s().phaser = v), knob()); k.addView(new Knob("Width", () -> s().width / 2, v -> s().width = v * 2, v -> pct(v * 2), .5f), knob()); l.addView(k, new LinearLayout.LayoutParams(-1, SynthLook.dp(104)));
        TextView every = SynthLook.heading(c, "On every track at once", 16); every.setPadding(0, SynthLook.dp(14), 0, SynthLook.dp(4)); l.addView(every); fxInto(l, SynthSong.ALL);
        l.addView(new Slide("Low", -12, 12, 0, () -> s().low, v -> s().low = v, db), wide(6)); l.addView(new Slide("Mid", -12, 12, 0, () -> s().mid, v -> s().mid = v, db), wide(0)); l.addView(new Slide("High", -12, 12, 0, () -> s().high, v -> s().high = v, db), wide(0));
        l.addView(new Slide("Swing", 0, .6f, 0, () -> s().swing, v -> s().swing = v, SynthiaSheet::pct), wide(0)); l.addView(new Slide("Limit", -12, 0, -1, () -> s().ceiling, v -> s().ceiling = v, db), wide(0));
        TextView t = SynthLook.heading(c, "Your songs", 16); t.setPadding(0, SynthLook.dp(12), 0, SynthLook.dp(8)); l.addView(t);
        LinearLayout a = row(); a.addView(chip("Save", true, this::keepSong), part(1, 0)); a.addView(chip("Open", false, this::openSong), part(1, 8)); a.addView(chip("Rename", false, () -> whichSong("Rename which song?", n -> ask("Name this song", n, as -> { JSONObject all = h.store().object(SONGS); if (all.has(as)) { h.toast("There is already a song called " + as); return; } try { all.put(as, all.remove(n)); } catch (JSONException x) { return; } h.store().put(SONGS, all); if (title.equals(n)) named(as); fill(); }))), part(1, 8)); a.addView(chip("Delete", false, () -> whichSong("Delete which song?", n -> pick("Delete " + n + "?", new String[]{"Keep it", "Delete"}, -1, i -> { if (i == 0) return; JSONObject all = h.store().object(SONGS); all.remove(n); h.store().put(SONGS, all); h.toast(n + " deleted"); }))), part(1, 8)); for (int i = 0; i < 4; i++) a.getChildAt(i).setPadding(0, 0, 0, 0); l.addView(a);
        LinearLayout b = row(); b.addView(chip("New song", false, () -> pick("Start a new song?", new String[]{"Keep this one", "New song"}, -1, i -> { if (i == 0) return; safe(); keep(); e.pause(); e.song(SynthSong.fresh()); named(""); tab = BEAT; changed(); head(); fill(); h.toast("Undo brings your song back"); })), part(1, 0)); b.addView(chip("Export WAV", true, () -> export(false)), part(1, 8)); b.addView(chip("Share", false, () -> export(true)), part(.8f, 8)); for (int i = 0; i < 3; i++) b.getChildAt(i).setPadding(0, 0, 0, 0); l.addView(b, wide(8));
        l.addView(ichip("tracks", "Export stems: a file per track", false, () -> export(false, true)), wide(8));
        TextView n = SynthLook.text(c, "Exports the whole song, or the pattern if Tracks is empty. Files go to Music/Synthia.", 12, SynthLook.DIM); n.setPadding(0, SynthLook.dp(10), 0, SynthLook.dp(8)); l.addView(n);
    }
    static String pct(float v) { return Math.round(v * 100) + "%"; }

    // ---------------------------------------------------------------- key and chords

    private int brushChord, lastLen = 4; // 0 one note, -1 the key's chord, -2 the key's seventh, else a number in CHORDS plus 1
    private static LinearLayout.LayoutParams tall(int i) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, SynthLook.dp(62)); p.topMargin = SynthLook.dp(i == 0 ? 0 : 8); return p; }
    private int chordFor(int midi, int y) { if (brushChord == 0 || !s().synth(y)) return 0; return brushChord > 0 ? brushChord : Harmony.diatonic(midi, s().root, s().scale, brushChord == -2) + 1; }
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
            int from = s.songLength(); if (from + 12 <= SynthSong.MAX_BARS) { s.songBars = Math.max(s.songBars, from + 12); for (int i = 0; i < 3; i++) for (int q1 = 0; q1 < s.count; q1++) { int t = s.order[q1]; if (!s.clip(t) && s.plays(at[i], t)) s.fill(t, from + i * 4, 4, at[i] + 1); } h.toast("12 bars added to Tracks"); }
        }
        open(s.role(SynthSong.CHORDS), NOTES); page = 0; changed(); e.kit(); if (!e.playing()) e.play(); tick(); head(); fill();
    }
    // ---------------------------------------------------------------- studio settings

    /** Opens the settings page, or closes it. */
    void settings() { if (options == null) options = new SynthSettings(c, this, h, e); else options = null; fill(); }
    /** The look changed: everything is built again around the open page. */
    void relook() { SynthLook.load(c, h.store()); zoned = tab; shell(); }
    void dry(boolean on) { keep(); s().dry = on; e.kit(); changed(); fill(); }
    void everywhere() { options = null; sampler = null; track = SynthSong.ALL; part = EFFECTS; fill(); }
    /** A song from a piece of text, as Lab's copy makes them. */
    boolean paste(String t) {
        JSONObject o; try { o = new JSONObject(t); } catch (JSONException x) { return false; } if (o.optJSONArray("tracks") == null) return false; SynthSong n; try { n = SynthSong.from(o); } catch (RuntimeException x) { return false; } if (n.count == 0) return false;
        safe(); keep(); e.pause(); e.song(n); named(""); options = null; track = -1; sampler = null; tab = TRACKS; bar = scrolled = 0; changed(); head(); fill(); return true;
    }
    void tune(float hz) { float v = Math.round(hz * 10) / 10f; h.store().put(TUNING, Math.round(v * 10)); e.tuning(v); }

    // ---------------------------------------------------------------- kits and the sampler

    private UserKits.Kit sampler; private int pad; private boolean loading;
    private String kitName() { UserKits.Kit k = UserKits.get(c, s().userKit); return k != null ? k.name : SynthKits.KITS[s().kit]; }
    private void kits() {
        final List<UserKits.Kit> own = UserKits.list(c); final int o = own.size(), m = SynthKits.KITS.length; String[] n = new String[o + 1 + m]; int on = -1; n[0] = "+ Make my own kit"; for (int i = 0; i < o; i++) { n[i + 1] = own.get(i).name; if (own.get(i).id.equals(s().userKit)) on = i + 1; } for (int i = 0; i < m; i++) n[o + 1 + i] = SynthKits.KITS[m - 1 - i]; if (on < 0) on = o + m - s().kit;
        browse("Drum kit", null, n, on, 2, i -> { keep(); if (i == 0) { shut(); UserKits.Kit k = UserKits.create(c, Math.min(11, s().kit)); s().userKit = k.id; sampler = k; pad = 0; fill(); } else if (i <= o) { s().userKit = own.get(i - 1).id; if (tab != PLAY && track < 0) { shut(); sampler = own.get(i - 1); fill(); } } else { s().userKit = ""; s().kit = o + m - i; } e.kit(); changed(); if (i > 0 && !e.playing()) { postDelayed(() -> hearPad(0), 300); postDelayed(() -> hearPad(1), 800); } });
    }
    private void sampler(LinearLayout l) {
        final UserKits.Kit k = sampler; LinearLayout a = row(); TextView kn = SynthLook.heading(c, k.name, 18); T.tap(kn, () -> ask("Name this kit", k.name, n -> { k.name = n; UserKits.save(c, k); fill(); })); a.addView(kn, new LinearLayout.LayoutParams(0, -2, 1)); a.addView(icon("edit", "Rename this kit", kn::performClick), new LinearLayout.LayoutParams(SynthLook.dp(48), SynthLook.dp(48))); a.addView(icon("trash", "Delete this kit", () -> pick("Delete " + k.name + "?", new String[]{"Keep it", "Delete"}, -1, i -> { if (i == 0) return; UserKits.delete(c, k.id); s().userKit = ""; sampler = null; e.kit(); changed(); fill(); })), new LinearLayout.LayoutParams(SynthLook.dp(48), SynthLook.dp(48))); a.addView(chip("Done", true, () -> { sampler = null; fill(); }), new LinearLayout.LayoutParams(-2, SynthLook.dp(48))); l.addView(a);
        for (int y = 0; y < 2; y++) { LinearLayout r = row(); for (int x = 0; x < 4; x++) { final int i = y * 4 + x; boolean own = !k.sound[i].isEmpty(); TextView t = chip(SynthKits.PADS[i] + "\n" + (own ? k.sound[i] : "built in"), i == pad, () -> { pad = i; hearPad(i); fill(); }); t.setSingleLine(false); t.setMaxLines(2); t.setTextSize(12); t.setLineSpacing(SynthLook.dp(3), 1); t.setPadding(SynthLook.dp(6), 0, SynthLook.dp(6), 0); if (own && i != pad) t.setTextColor(SynthLook.EMBER); LinearLayout.LayoutParams p = part(1, x == 0 ? 0 : 6); p.height = SynthLook.dp(64); r.addView(t, p); } LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = SynthLook.dp(8); l.addView(r, p); }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = SynthLook.dp(10); p.bottomMargin = SynthLook.dp(6); l.addView(new Wave(), p); boolean own = !k.sound[pad].isEmpty();
        if (own) {
            l.addView(new Slide("Pitch", -12, 12, 0, () -> k.pitch[pad], v -> { k.pitch[pad] = Math.round(v); tuned(false); }, v -> (v > 0 ? "+" : "") + Math.round(v)), wide(0)); l.addView(new Slide("Volume", 0, 1.5f, 1, () -> k.gain[pad], v -> { k.gain[pad] = v; tuned(false); }, SynthiaSheet::pct), wide(0));
            LinearLayout b = row(); b.addView(chip("Reverse", k.back[pad], () -> { k.back[pad] = !k.back[pad]; tuned(true); fill(); }), part(1, 0)); b.addView(chip("Rename", false, () -> ask("Name this sound", k.sound[pad], n -> { k.sound[pad] = n; UserKits.save(c, k); fill(); })), part(1, 8)); b.addView(chip("Built in", false, () -> { k.reset(pad); tuned(false); fill(); }), part(1, 8)); l.addView(b, wide(2));
        }
        LinearLayout b = row(); b.addView(chip(loading ? "Loading" : own ? "Change sound" : "Add a sound", true, () -> load(false)), part(1, 0)); b.addView(chip("Add several", false, () -> load(true)), part(1, 8)); l.addView(b, wide(8));
    }
    private boolean hearIt;
    private UserKits.Kit edited;
    private final Runnable retune = this::retune;
    private void retune() { if (edited == null) return; UserKits.save(c, edited); edited = null; e.kit(); if (hearIt) { hearIt = false; final int i = pad; postDelayed(() -> hearPad(i), 250); } }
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

    /** A file from the phone, as a new track or in place of one's sound. */
    private void loadClip(final int t) {
        if (loading || !(h.activity() instanceof MainActivity)) return; final Context a = c.getApplicationContext();
        ((MainActivity) h.activity()).pickAudio(t < 0, files -> {
            if (files.isEmpty()) return; loading = true; h.toast("Loading");
            new Thread(() -> {
                final List<String[]> got = new ArrayList<>(); String why = ""; for (android.net.Uri u : files) try { got.add(UserKits.clip(a, u)); } catch (IOException | RuntimeException x) { why = x instanceof IOException && x.getMessage() != null ? x.getMessage() : "That file can't be read"; }
                final String say = why; h.activity().runOnUiThread(() -> { loading = false; if (!say.isEmpty()) h.toast(say); if (got.isEmpty()) return; keep(); SynthSong s = s(); int at = t;
                    if (t >= 0 && s.at(t) >= 0 && s.clip(t)) { s.file[t] = got.get(0)[0]; s.name[t] = called(got.get(0)[1]); } else for (String[] g : got) at = s.add(SynthSong.CLIP, -1, g[0], s.fresh(called(g[1])));
                    if (at < 0) h.toast("A song can have " + SynthSong.MAX + " tracks"); else if (t < 0) h.toast("Added. Tap its row to place it"); if (t < 0) { track = -1; tab = TRACKS; e.kit(); changed(); fill(); if (lanesUp != null) { final ScrollView v = lanesUp; v.post(() -> v.fullScroll(FOCUS_DOWN)); } } else added(at, SOUND); });
            }, "synthia-clip").start();
        });
    }
    private static String called(String n) { return n.length() > 24 ? n.substring(0, 24).trim() : n; }

    // ---------------------------------------------------------------- ready loops

    /** Thirty kick, snare and hat loops. They only write notes, so everything stays free to change. */
    private void loops() {
        shelf(0, SynthLoops.names(), i -> { keep(); String n = SynthLoops.into(s(), i); if (n == null) { undo.pop(); full(); return; } e.kit(); gridFrom = page = 0; changed(); if (!e.playing() || e.songMode()) e.play(); tick(); head(); track = -1; tab = BEAT; fill(); h.toast(n); });
    }

    // ---------------------------------------------------------------- songs and export

    private void named(String n) { title = n; h.store().put(TITLE, n); }
    private void keepSong() {
        String base = !title.isEmpty() ? title : s().style.isEmpty() ? "My beat" : s().style + " in " + s().key;
        ask("Name this song", base, n -> { JSONObject all = h.store().object(SONGS); Runnable go = () -> { try { all.put(n, s().toJson()); } catch (JSONException x) { return; } h.store().put(SONGS, all); named(n); h.toast("Saved as " + n); if (tab == MASTER) fill(); }; if (all.has(n) && !n.equals(title)) pick("Replace " + n + "?", new String[]{"Keep both as they are", "Replace"}, -1, i -> { if (i == 1) go.run(); }); else go.run(); });
    }
    private void whichSong(String ask, Named done) {
        JSONObject all = h.store().object(SONGS); List<String> n = new ArrayList<>(); for (Iterator<String> i = all.keys(); i.hasNext(); ) n.add(i.next());
        if (n.isEmpty()) { h.toast("No saved songs yet"); return; } java.util.Collections.sort(n); pick(ask, n.toArray(new String[0]), n.indexOf(title), i -> done.as(n.get(i)));
    }
    private void openSong() { whichSong("Open a song", n -> { JSONObject o = h.store().object(SONGS).optJSONObject(n); if (o == null) return; safe(); keep(); e.pause(); e.song(SynthSong.from(o)); named(n); bar = scrolled = 0; tab = TRACKS; changed(); head(); fill(); }); }
    private void export(final boolean share) { touch(share); }
    /** The final touch: mixing effects for the exported file only. The song stays as it is. */
    void touch(final boolean share) {
        if (busy) { h.toast("Still exporting"); return; }
        final Store st = h.store(); LinearLayout l = panel("Final touch");
        TextView why = SynthLook.word(c, "Works only on the file you export. Your song stays as it is.", 13); why.setTextColor(SynthLook.EMBER); why.setPadding(0, 0, 0, SynthLook.dp(6)); l.addView(why);
        final String[] keys = {SynthFinish.BALANCE, SynthFinish.GLUE, SynthFinish.WARM, SynthFinish.WIDE, SynthFinish.AIR};
        final String[] names = {"Balance", "Glue", "Warmth", "Width", "Air"};
        final String[] help = {"Keeps low, mid and high in proportion", "Gentle compressor that holds it together", "Soft tape saturation", "Spreads the stereo picture", "Lifts the top end"};
        final String[] amt = {"Off", "Low", "Mid", "High"};
        LinearLayout g = column();
        TextView mt = SynthLook.heading(c, "Master", 16); mt.setTextColor(SynthLook.EMBER); g.addView(mt); final TextView say = SynthLook.word(c, "", 13); say.setPadding(0, SynthLook.dp(2), 0, SynthLook.dp(6)); g.addView(say);
        final String[] tell = {"No mastering, only what you pick below", "Matched to released records, at Spotify's loudness (-14 LUFS)", "Denser and louder (-11 LUFS)", "As loud as a pressed record (-9 LUFS). Spotify turns it down"};
        final LinearLayout mr = row(); final TextView[] ms = new TextView[4]; final TextView[] extra = new TextView[1]; final View[] bal = new View[2];
        final Runnable show = () -> { int m = st(); for (int q = 0; q < 4; q++) lit(ms[q], q == m); say.setText(tell[m]); for (View v : bal) if (v != null) v.setVisibility(m > 0 ? View.GONE : View.VISIBLE); if (extra[0] != null) extra[0].setVisibility(m > 0 ? View.GONE : View.VISIBLE); };
        for (int a = 0; a < 4; a++) { final int v = a; ms[a] = chip(SynthMaster.NAMES[a], false, () -> { st.put(SynthMaster.KEY, v); show.run(); }); ms[a].setPadding(0, 0, 0, 0); mr.addView(ms[a], part(1, a == 0 ? 0 : 6)); } g.addView(mr, wide(0));
        for (int k = 0; k < keys.length; k++) {
            final String key = keys[k]; TextView t = SynthLook.word(c, names[k] + "  \u00b7  " + help[k], 13); t.setPadding(0, SynthLook.dp(k == 0 ? 2 : 10), 0, SynthLook.dp(4)); g.addView(t);
            LinearLayout r = row(); final TextView[] all = new TextView[4]; int on = Math.max(0, Math.min(3, st.get(key, k == 0 ? 2 : 0)));
            for (int a = 0; a < 4; a++) { final int v = a; all[a] = chip(amt[a], a == on, () -> { st.put(key, v); for (int q = 0; q < 4; q++) lit(all[q], q == v); }); all[a].setPadding(0, 0, 0, 0); r.addView(all[a], part(1, a == 0 ? 0 : 8)); }
            g.addView(r, wide(0)); if (k == 0) { bal[0] = t; bal[1] = r; }
        }
        final TextView norm = chip("Normalize to -1 dB", st.get(SynthSettings.NORMAL, false), null); T.tap(norm, () -> { boolean n = !norm.isSelected(); st.put(SynthSettings.NORMAL, n); lit(norm, n); }); g.addView(norm, wide(14)); extra[0] = norm; show.run();
        ScrollView sc = new ScrollView(c) { @Override protected void onMeasure(int w, int hh) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(SynthLook.dp(420), MeasureSpec.AT_MOST)); } }; sc.setVerticalScrollBarEnabled(false); sc.addView(g); l.addView(sc);
        LinearLayout b = row(); b.addView(chip("Cancel", false, this::shut), part(1, 0)); b.addView(chip(share ? "Export and share" : "Export WAV", true, () -> { shut(); export(share, false); }), part(1.4f, 8)); l.addView(b, wide(12));
    }
    private int st() { return Math.max(0, Math.min(3, h.store().get(SynthMaster.KEY, 1))); }
    static SynthFinish finish(Store st) { SynthFinish f = new SynthFinish(SynthCore.SR); f.balance = st.get(SynthFinish.BALANCE, 2); f.glue = st.get(SynthFinish.GLUE, 0); f.warm = st.get(SynthFinish.WARM, 0); f.wide = st.get(SynthFinish.WIDE, 0); f.air = st.get(SynthFinish.AIR, 0); return f; }
    /** The song as one file, or every track that sounds as a file of its own. */
    void export(final boolean share, final boolean stems) {
        if (busy) { h.toast("Still exporting"); return; }
        if (!Shared.ready(h.activity())) return;
        busy = true; h.toast(stems ? "Exporting a file for every track" : "Exporting"); final Context app = c.getApplicationContext(); final SynthSong s = s();
        final String name = (!title.isEmpty() ? clean(title) : s.style.isEmpty() ? "Synthia" : "Synthia " + s.style) + " " + new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.US).format(new java.util.Date());
        final List<Integer> t = new ArrayList<>(); final List<String> names = new ArrayList<>(); if (!stems) { t.add(-1); names.add(name + ".wav"); } else for (int i = 0; i < s.count; i++) if (s.heard(s.order[i])) { t.add(s.order[i]); names.add(String.format(java.util.Locale.US, "%02d ", i + 1) + clean(s.name[s.order[i]]) + " " + Math.round(s.bpm) + " BPM.wav"); }
        if (t.isEmpty()) { busy = false; h.toast("Every track is muted"); return; } final String folder = stems ? "Synthia/" + name : "Synthia"; final SynthEngine.Out how = SynthSettings.out(h.store()); if (stems) how.normal = false; else { how.master = st(); how.fin = finish(h.store()); if (how.master > 0) how.fin.balance = 0; } // or the tracks would lose their balance
        new Thread(() -> {
            final ArrayList<Uri> at = new ArrayList<>(); boolean ok = false;
            try { for (int i = 0; i < t.size(); i++) { how.stem = t.get(i); Uri u = Shared.music(app, folder, names.get(i), "audio/x-wav", o -> e.export(o, true, how, null)); if (u != null) at.add(u); } ok = true; } catch (IOException | RuntimeException x) { ok = false; }
            final boolean done = ok;
            h.activity().runOnUiThread(() -> { busy = false; h.toast(done ? (stems ? t.size() + " files saved in Music/" : "Saved in Music/") + folder : "The export failed. Is the storage full?"); if (done && share && !at.isEmpty()) h.start(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("audio/x-wav").putExtra(Intent.EXTRA_STREAM, at.get(0)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share your beat")); });
        }, "synthia-export").start();
    }
    private static String clean(String n) { return n.replaceAll("[\\\\/:*?\"<>|]", ""); }

    // ---------------------------------------------------------------- panels from below

    LinearLayout panel(String title) {
        shut(); FrameLayout f = new FrameLayout(c); f.setBackgroundColor(T.alpha(SynthLook.VOID, .72f)); f.setOnClickListener(v -> shut()); f.setContentDescription("Close");
        LinearLayout l = column(); l.setClickable(true); l.setBackground(SynthLook.plate(26)); l.setPadding(SynthLook.dp(18), SynthLook.dp(18), SynthLook.dp(18), SynthLook.dp(18)); TextView t = SynthLook.heading(c, title, 18); t.setPadding(0, 0, 0, SynthLook.dp(10)); l.addView(t);
        LayoutParams p = new LayoutParams(-1, -2, Gravity.BOTTOM); p.setMargins(SynthLook.dp(10), h.insetTop() + SynthLook.dp(40), SynthLook.dp(10), h.insetBottom() + SynthLook.dp(10)); f.addView(l, p);
        addView(f, new LayoutParams(-1, -1)); panel = f; if (SynthLook.motion) { f.setAlpha(0); f.animate().alpha(1).setDuration(180).setInterpolator(T.OUT).start(); l.setTranslationY(SynthLook.dp(60)); l.animate().translationY(0).setDuration(260).setInterpolator(T.OUT).start(); } return l;
    }
    void shut() { if (panel != null) { removeView(panel); panel = null; } }
    private void pick(String title, String[] n, int on, Pick done) { pick(title, n, on, 2, done); }
    /** Like pick, but stays open so sounds can be tried one after the other. head goes above the list. */
    private void browse(String title, View head, String[] n, int on, int cols, Pick done) {
        LinearLayout l = panel(title), g = column(); LinearLayout r = null; if (head != null) l.addView(head); final TextView[] all = new TextView[n.length];
        for (int i = 0; i < n.length; i++) { final int k = i; if (i % cols == 0) { r = row(); g.addView(r, wide(i == 0 ? 0 : 8)); } all[i] = chip(n[i], i == on, () -> { for (int q = 0; q < all.length; q++) { lit(all[q], q == k); } done.at(k); }); all[i].setPadding(SynthLook.dp(8), 0, SynthLook.dp(8), 0); r.addView(all[i], part(1, i % cols == 0 ? 0 : 8)); }
        for (int i = n.length; i % cols != 0; i++) r.addView(new View(c), part(1, 8));
        ScrollView sc = new ScrollView(c) { @Override protected void onMeasure(int w, int hh) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(SynthLook.dp(300), MeasureSpec.AT_MOST)); } }; sc.setVerticalScrollBarEnabled(false); sc.addView(g); l.addView(sc); if (on >= 0) sc.post(() -> sc.scrollTo(0, on / cols * SynthLook.dp(56) - SynthLook.dp(60)));
        l.addView(chip("Done", true, () -> { shut(); fill(); }), wide(12));
    }
    private interface Named { void as(String n); }
    /** Asks for a name; an empty one changes nothing. */
    private void ask(String title, String was, Named done) {
        LinearLayout l = panel(title); ((LayoutParams) l.getLayoutParams()).gravity = Gravity.TOP; final android.widget.EditText w = new android.widget.EditText(c); w.setText(was); w.setSelectAllOnFocus(true); w.setSingleLine(true); w.setTextSize(17); w.setTextColor(SynthLook.INK); w.setHighlightColor(T.alpha(SynthLook.ACCENT, .5f)); w.setTypeface(SynthLook.body()); w.setBackground(SynthLook.round(SynthLook.CARD, 20, SynthLook.LINE)); w.setPadding(SynthLook.dp(16), SynthLook.dp(14), SynthLook.dp(16), SynthLook.dp(14));
        w.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); w.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)}); w.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE); l.addView(w, new LinearLayout.LayoutParams(-1, -2));
        final android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE); final Runnable ok = () -> { String n = w.getText().toString().trim(); im.hideSoftInputFromWindow(w.getWindowToken(), 0); shut(); if (!n.isEmpty()) done.as(n); };
        w.setOnEditorActionListener((v, id, ev) -> { ok.run(); return true; }); LinearLayout r = row(); r.addView(chip("Cancel", false, () -> { im.hideSoftInputFromWindow(w.getWindowToken(), 0); shut(); }), part(1, 0)); r.addView(chip("Save", true, ok), part(1, 8)); l.addView(r, wide(12)); w.requestFocus(); w.postDelayed(() -> im.showSoftInput(w, 0), 120);
    }
    void pick(String title, String[] n, int on, int cols, Pick done) {
        LinearLayout l = panel(title), g = column(); LinearLayout r = null;
        boolean two = false; for (String x : n) if (x.indexOf('\n') >= 0) two = true;
        for (int i = 0; i < n.length; i++) { final int k = i; if (i % cols == 0) { r = row(); LinearLayout.LayoutParams rp = cols == 1 ? tall(i) : wide(i == 0 ? 0 : 8); if (two && cols > 1) rp.height = SynthLook.dp(50); g.addView(r, rp); } TextView t = chip(n[i], i == on, () -> { shut(); done.at(k); }); if (cols > 2) t.setPadding(0, 0, 0, 0); if (cols == 1) { t.setSingleLine(false); t.setMaxLines(2); t.setLineSpacing(SynthLook.dp(4), 1); t.setGravity(Gravity.CENTER_VERTICAL); } LinearLayout.LayoutParams q = part(1, i % cols == 0 ? 0 : 8); if (cols == 1) q.height = -1; else if (n[i].indexOf('\n') >= 0) { t.setSingleLine(false); t.setMaxLines(2); t.setLineSpacing(SynthLook.dp(2), 1); q.height = SynthLook.dp(50); } r.addView(t, q); }
        for (int i = n.length; i % cols != 0; i++) r.addView(new View(c), part(1, 8));
        ScrollView sc = new ScrollView(c) { @Override protected void onMeasure(int w, int hh) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(SynthLook.dp(440), MeasureSpec.AT_MOST)); } }; sc.setVerticalScrollBarEnabled(false); sc.addView(g); l.addView(sc);
    }
    String now() { float ms = e.latencyMs(); return (ms < 0 ? "Play something to measure the delay" : Math.round(ms) + " ms from touch to sound card") + "\n" + e.dropouts() + (e.dropouts() == 1 ? " dropout" : " dropouts") + " so far"; }
    boolean back() { if (panel != null) { shut(); fill(); return true; } if (options != null) { options = null; fill(); return true; } if (sampler != null) { sampler = null; fill(); return true; } if (track >= 0) { track = -1; fill(); return true; } return false; }

    @Override public void onShow() { shown = true; seenDrops = e.dropouts(); e.start(); head(); if (e.playing() || live instanceof SynthOrb) tick(); String in = Linux.loop; if (in != null) { Linux.loop = null; take(in); } }
    /** Music that sith-loop sent, into the pattern it names or the one that is open. */
    private void take(String in) {
        keep(); int p = s().current; try { int k = "ABCDEFGH".indexOf(new JSONObject(in).optString("pattern", "?").toUpperCase(java.util.Locale.ROOT)); if (k >= 0) p = k; } catch (org.json.JSONException ignored) {}
        String n = s().piece(in, p); if (n == null) { undo.pop(); h.toast("There was no music in that"); return; }
        s().current = p; e.kit(); gridFrom = page = 0; changed(); if (!e.playing() || e.songMode()) e.play(); tick(); head(); tab = BEAT; track = -1; sampler = null; options = null; fill(); h.toast(n + ". Undo brings the old one back");
    }
    @Override public void onHide() { shown = false; rec = false; removeCallbacks(saver); save(); SynthVault.auto(c, h.store(), false); removeCallbacks(retune); hearIt = false; retune(); shut(); e.listen(-1); for (int t = 0; t < SynthSong.MAX; t++) e.touch(t, 0, 0, 0); e.stop(); setKeepScreenOn(false); Choreographer.getInstance().removeFrameCallback(frame); ticking = false; }
    @Override public void onApps() {}

    // ---------------------------------------------------------------- recording

    private void write(final int t, final int midi, final float v, final int ch) {
        if (!rec || !e.playing() || e.songMode()) return;
        final SynthSong s = s(); final int at = e.step(), n = s.bars * 16, p = e.pattern(); if (at < 0) return;
        final int snap = h.store().get(SynthSettings.SNAP, 1), to = Math.round((at + e.phase()) / snap) * snap, st = to % n; final float ahead = to - at - e.phase();
        // a step still to come is written once it has passed, or it would sound twice
        postDelayed(() -> { for (int i = 0; i <= SynthSong.EXTRA; i++) if (s.synth(t) && s.pitch(p, t, st, i) == midi) return; s.put(p, t, st, midi, 2, ch, Math.max(1, Math.min(127, Math.round(v * 127)))); changed(); }, ahead > 0 ? Math.round((ahead + .5f) * 15000 / s.bpm) : 0);
    }

    // ---------------------------------------------------------------- drawn views

    /** The double arrow that marks what can be dragged: the svg path M3 12H21M8 7L3 12L8 17M16 7L21 12L16 17 on a 24 grid. */
    private static final android.graphics.Path ARROW = new android.graphics.Path();
    static { ARROW.moveTo(3, 12); ARROW.lineTo(21, 12); ARROW.moveTo(8, 7); ARROW.lineTo(3, 12); ARROW.lineTo(8, 17); ARROW.moveTo(16, 7); ARROW.lineTo(21, 12); ARROW.lineTo(16, 17); }
    private static Paint pen() { Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.8f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); return p; }
    private static void arrow(Canvas k, Paint pen, float cx, float cy, float size, boolean upright, int color) { pen.setColor(color); k.save(); k.translate(cx, cy); if (upright) k.rotate(90); k.scale(size / 24, size / 24); k.translate(-12, -12); k.drawPath(ARROW, pen); k.restore(); }
    private static final class Arrows extends android.graphics.drawable.Drawable {
        private final Paint pen = pen();
        @Override public void draw(Canvas k) { android.graphics.Rect b = getBounds(); arrow(k, pen, b.exactCenterX(), b.exactCenterY(), b.width(), false, SynthLook.EMBER); }
        @Override public void setAlpha(int a) {} @Override public void setColorFilter(android.graphics.ColorFilter f) {} @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
    private abstract class Drawn extends View {
        final Paint pen = pen(), edge = new Paint(Paint.ANTI_ALIAS_FLAG); { edge.setStyle(Paint.Style.STROKE); }
        void arrows(Canvas k, float cx, float cy, float size, boolean upright, int color) { arrow(k, pen, cx, cy, size, upright, color); }
        /** An outline drawn just inside a box. */
        void line(Canvas k, float l, float t, float rr, float b, float rad, float w, int color) { rad *= SynthLook.corner; edge.setStrokeWidth(w); edge.setColor(color); r.set(l + w / 2, t + w / 2, rr - w / 2, b - w / 2); k.drawRoundRect(r, rad, rad, edge); }
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG); final RectF r = new RectF();
        Drawn() { super(c); setHapticFeedbackEnabled(SynthLook.haptic); tx.setTypeface(SynthLook.body()); tx.setTextSize(SynthLook.dp(12)); }
        void box(Canvas k, float l, float t, float rr, float b, float rad, int color) { rad *= SynthLook.corner; r.set(l, t, rr, b); p.setColor(color); k.drawRoundRect(r, rad, rad, p); }
        String fit(String n, float w) { int f = tx.breakText(n, true, w, null); return f < n.length() ? n.substring(0, Math.max(1, f - 1)) + "\u2026" : n; }
        /** A curve from one step to another, x0 being where step from0 lies. */
        void trace(Canvas k, SynthLine l, int from, int to, float from0, float perStep, float top, float bottom, int color, float w) {
            edge.setColor(color); edge.setStrokeWidth(w); float px = (from - from0) * perStep, py = bottom - (bottom - top) * l.at(from);
            for (int i = 0; i < l.size() && l.x[i] <= to; i++) { if (l.x[i] <= from) continue; float x = (l.x[i] - from0) * perStep, y = bottom - (bottom - top) * l.v[i]; k.drawLine(px, py, x, y, edge); px = x; py = y; }
            float x = (to - from0) * perStep; if (x > px) k.drawLine(px, py, x, bottom - (bottom - top) * l.before(to), edge);
        }
        void label(Canvas k, String s, float x, float cy, int color) { tx.setColor(color); k.drawText(s, x, cy - (tx.ascent() + tx.descent()) / 2, tx); }
    }
    /** Every track by the steps of the open pattern. Tap turns a step on or off, dragging up or down sets how hard, holding makes a roll; a name opens its track. */
    private final class Grid extends Drawn {
        int dt = -1, ds, named = -1; float y0; int v0; boolean moved, held; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        final Runnable hold = () -> { if (dt < 0 || moved) return; held = true; SynthSong s = s(); int p = s.current; keep(); if (s.vel[p][dt][ds] <= 0) { s.vel[p][dt][ds] = 96; if (s.drum(dt)) s.cut[p][dt][ds] = 0; } s.ratchet[p][dt][ds] = (byte) (s.ratchet[p][dt][ds] % 4 + 1); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); changed(); invalidate(); };
        final int[] rows = playable(); final int N = Math.max(1, rows.length);
        Grid() { setContentDescription("Beat grid, " + rows.length + " tracks"); }
        @Override protected void onMeasure(int w, int hh) { setMeasuredDimension(MeasureSpec.getSize(w), Math.max(N * SynthLook.dp(38), MeasureSpec.getMode(hh) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hh) : 0)); }
        int row(int t) { for (int i = 0; i < rows.length; i++) if (rows[i] == t) return i; return 0; }
        float left() { return SynthLook.dp(70); } float rh() { return getHeight() / (float) N; } float cw() { return (getWidth() - left()) / shownSteps(); }
        boolean pan, two, size; float from0, lastX; int was, long0; byte[] lens(int t) { return (s().drum(t) ? s().cut : s().len)[s().current][t]; }
        final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { float part = Math.max(0, Math.min(1, (d.getFocusX() - left()) / (getWidth() - left()))), at = gridFrom + shownSteps() * part; gridZoom(shownSteps() / d.getScaleFactor(), at, part); if (zoomBar != null) zoomBar.invalidate(); invalidate(); return true; }
        });
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int p = s.current, first = (int) gridFrom, last = Math.min(total(), (int) Math.ceil(gridFrom + shownSteps())); float x0 = left(), rh = rh(), cw = cw(), g = SynthLook.dp(1.5f), rad = SynthLook.dp(5), sx = 0, sy = 0; String says = null;
            for (int q0 = 0; q0 < rows.length; q0++) {
                int t = rows[q0], now = stepOf(t); float y = q0 * rh; boolean off = !s.heard(t); int hue = hue(t), deep = shade(hue, .72f); box(k, 0, y + g, SynthLook.dp(4), y + rh - g, SynthLook.dp(2), off ? SynthLook.LINE : hue); tx.setTextSize(SynthLook.dp(12)); label(k, fit(s.name[t], x0 - SynthLook.dp(12)), SynthLook.dp(9), y + rh / 2, off ? T.alpha(SynthLook.DIM, .45f) : SynthLook.INK);
                k.save(); k.clipRect(x0, y, getWidth(), y + rh);
                for (int i = first; i < last; i++) {
                    int st = i, v = s.vel[p][t][st]; float x = x0 + (i - gridFrom) * cw, a = x + g, b = x + cw - g, top = y + g, bot = y + rh - g;
                    box(k, a, top, b, bot, rad, i / 4 % 2 == 0 ? SynthLook.RAISED : SynthLook.CARD); if (i % 16 == 0 && i > 0) { p0(k, x, y, rh); }
                    if (v <= 0 && i == now) box(k, a, top, b, bot, rad, T.alpha(SynthLook.INK, .14f));
                }
                for (int i = Math.max(0, s.holder(p, t, first) >= 0 ? s.holder(p, t, first) : first); i < last; i++) {
                    int st = i, v = s.vel[p][t][st]; float x = x0 + (i - gridFrom) * cw, a = x + g, b = x + cw - g, top = y + g, bot = y + rh - g;
                    if (v > 0) {
                        int w0 = s.reach(p, t, st); boolean lit = now >= i && now < i + w0; float end = x + w0 * cw - g;
                        float f = .35f + .65f * v / 127f; int col = lit ? mixWhite(hue) : off ? T.alpha(hue, .3f) : deep; int n = s.ratchet[p][t][st]; float hh = (bot - top) * f, w = (b - a - (n - 1) * g) / n;
                        for (int q = 0; q < n; q++) box(k, a + q * (w + g), bot - hh, a + q * (w + g) + w, bot, Math.min(rad, w / 2), col);
                        if (w0 > 1) box(k, b - rad, bot - hh, end, bot, rad, n > 1 ? T.alpha(col, off ? .2f : .6f) : col);
                        boolean held = size && t == dt && i == ds; if (w0 > 1 || s.drum(t) && s.cut[p][t][st] > 0 || held) line(k, a, bot - hh, end, bot, rad, SynthLook.dp(held ? 2 : 1), held ? SynthLook.INK : hue);
                        float sz = Math.min(SynthLook.dp(held ? 18 : 14), Math.min(cw * .85f, rh * .6f)); if (sz >= SynthLook.dp(7) && !off) arrows(k, end - sz / 2 - SynthLook.dp(1), bot - Math.max(hh / 2, sz / 2), sz, false, lit ? SynthLook.VOID : SynthLook.INK);
                        if (held) { says = w0 + (w0 == 1 ? " step" : " steps"); sx = a; sy = y > SynthLook.dp(26) ? y - SynthLook.dp(26) : y + rh; }
                    }
                }
                k.restore();
            }
            if (says != null) { float tw = tx.measureText(says) + SynthLook.dp(16), bx = Math.max(x0, Math.min(getWidth() - tw, sx)); box(k, bx, sy, bx + tw, sy + SynthLook.dp(24), SynthLook.dp(12), SynthLook.BLOOD); tx.setTextSize(SynthLook.dp(12)); label(k, says, bx + SynthLook.dp(8), sy + SynthLook.dp(12), SynthLook.INK); }
        }
        void p0(Canvas k, float x, float y, float rh) { box(k, x - SynthLook.dp(1), y, x + SynthLook.dp(1), y + rh, 0, T.alpha(SynthLook.EMBER, .7f)); }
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
                    if (rows.length == 0) return false; dt = rows[Math.max(0, Math.min(N - 1, (int) (m.getY() / rh())))]; y0 = m.getY(); moved = held = false;
                    if (m.getX() < left()) { named = dt; dt = -1; return true; } named = -1; getParent().requestDisallowInterceptTouchEvent(true);
                    ds = Math.max(0, Math.min(total() - 1, (int) (gridFrom + (m.getX() - left()) / cw()))); { int on = s.holder(p, dt, ds); if (on >= 0) ds = on; } long0 = lens(dt)[ds]; v0 = was = s.vel[p][dt][ds]; postDelayed(hold, 380); return true;
                case MotionEvent.ACTION_MOVE:
                    if (dt < 0 || held) return true; float d = y0 - m.getY(); if (!moved && Math.abs(d) > slop) { moved = true; removeCallbacks(hold); keep(); if (v0 <= 0) { v0 = 96; if (s.drum(dt)) s.cut[p][dt][ds] = 0; } }
                    if (moved) { s.vel[p][dt][ds] = (byte) Math.max(8, Math.min(127, v0 + Math.round(d * 100 / SynthLook.dp(120)))); invalidate(); } return true;
                case MotionEvent.ACTION_UP:
                    if (named >= 0) { if (Math.abs(m.getY() - y0) < slop) { T.tick(this); open(named, NOTES); } named = -1; return true; }
                    removeCallbacks(hold); if (dt >= 0 && !held) { if (!moved) { boolean on = v0 <= 0; s.vel[p][dt][ds] = (byte) (on ? 100 : 0); if (on) { s.ratchet[p][dt][ds] = 1; if (s.drum(dt)) s.cut[p][dt][ds] = 0; } T.tick(this); if (on && !e.playing()) { hear(dt, s.note[p][dt][ds]); } } changed(); } dt = -1; invalidate(); return true;
                case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); dt = named = -1; return true;
                default: return true;
            }
        }
    }
    /** The left side of Tracks: colour, name, mute, solo and more. The name opens the track. */
    private final class Heads extends Drawn {
        private int at = -1, what; private float dx, dy; private boolean held, sliding; private final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        private final Runnable hold = () -> { if (at < 0) return; held = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); trackMenu(at); };
        Heads() { setContentDescription("Tracks. Tap a name to open it, hold it for more, slide the bar under it for its volume"); }
        float bw() { return (getWidth() - SynthLook.dp(16)) / 3f; }
        float vol0() { return SynthLook.dp(10); } float vol1() { return getWidth() - SynthLook.dp(10); }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); float rh = SynthLook.dp(ROW); tx.setTypeface(SynthLook.body()); if (s.count == 0) label(k, "Add a track", 0, SynthLook.dp(RULER) + rh / 2, SynthLook.DIM);
            tx.setTextSize(SynthLook.dp(10)); label(k, "TRACK  \u00b7  VOLUME", SynthLook.dp(8), SynthLook.dp(RULER) / 2, SynthLook.DIM);
            for (int i = 0; i < s.count; i++) {
                int t = s.order[i], hue = hue(t); float y = SynthLook.dp(RULER) + i * rh, g = SynthLook.dp(2), w = bw(); boolean on = s.heard(t);
                box(k, 0, y + g, getWidth() - SynthLook.dp(4), y + rh - g, SynthLook.dp(10), SynthLook.CARD); line(k, 0, y + g, getWidth() - SynthLook.dp(4), y + rh - g, SynthLook.dp(10), SynthLook.dp(1), T.alpha(hue, on ? .55f : .2f)); box(k, 0, y + g, SynthLook.dp(5), y + rh - g, SynthLook.dp(3), on ? hue : SynthLook.LINE);
                tx.setTextSize(SynthLook.dp(13)); label(k, fit(s.name[t], getWidth() - SynthLook.dp(24)), SynthLook.dp(11), y + SynthLook.dp(13), on ? SynthLook.INK : T.alpha(SynthLook.DIM, .6f));
                // the volume bar: its level, and the sound coming through it while it plays
                float a = vol0(), z = vol1(), vy = y + SynthLook.dp(27), v = Math.min(1, s.gain[t] / 1.5f), fx = a + (z - a) * v, lv = Math.min(1, (float) Math.sqrt(e.level(t)));
                box(k, a, vy - SynthLook.dp(3), z, vy + SynthLook.dp(3), SynthLook.dp(3), SynthLook.VOID); box(k, a, vy - SynthLook.dp(3), fx, vy + SynthLook.dp(3), SynthLook.dp(3), shade(hue, on ? .85f : .35f));
                if (lv > .03f && e.playing()) box(k, a, vy - SynthLook.dp(1), a + (fx - a) * lv, vy + SynthLook.dp(1), 0, SynthLook.INK);
                p.setColor(sliding && at == t ? SynthLook.INK : mixWhite(hue)); k.drawCircle(fx, vy, SynthLook.dp(sliding && at == t ? 7 : 5), p);
                for (int q = 0; q < 3; q++) { float x = SynthLook.dp(8) + q * w, a2 = y + SynthLook.dp(36), z2 = y + rh - SynthLook.dp(6); boolean lit = q == 0 ? s.mute[t] : q == 1 && s.solo[t]; box(k, x + SynthLook.dp(2), a2, x + w - SynthLook.dp(2), z2, SynthLook.dp(8), lit ? q == 0 ? 0xFFFF3B3B : 0xFFFFC21F : SynthLook.RAISED); tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(SynthLook.dp(11)); label(k, q == 0 ? "M" : q == 1 ? "S" : "\u2022\u2022\u2022", x + w / 2, (a2 + z2) / 2, lit ? 0xFF05060B : SynthLook.INK); tx.setTextAlign(Paint.Align.LEFT); }
            }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); int a = m.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { float y = m.getY() - SynthLook.dp(RULER); int i = (int) Math.floor(y / SynthLook.dp(ROW)); at = i >= 0 && i < s.count ? s.order[i] : -1; float in = y - i * SynthLook.dp(ROW); what = in < SynthLook.dp(20) ? -1 : in < SynthLook.dp(34) ? 3 : Math.max(0, Math.min(2, (int) ((m.getX() - SynthLook.dp(8)) / bw()))); dx = m.getX(); dy = m.getY(); held = sliding = false; if (what < 0) postDelayed(hold, 420); if (what == 3 && at >= 0) { getParent().requestDisallowInterceptTouchEvent(true); keep(); } return true; }
            if (what == 3 && at >= 0) {
                if (a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) { if (!sliding && Math.abs(m.getX() - dx) > slop / 2f) sliding = true; if (sliding || a == MotionEvent.ACTION_UP) { float v = Math.max(0, Math.min(1, (m.getX() - vol0()) / (vol1() - vol0()))); if (Math.abs(v - 1 / 1.5f) < .02f) v = 1 / 1.5f; s.gain[at] = v * 1.5f; invalidate(); if (live != null) live.invalidate(); } }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { if (sliding || a == MotionEvent.ACTION_UP) changed(); h.toast(s.name[at] + " " + Math.round(s.gain[at] * 100) + "%"); sliding = false; at = -1; invalidate(); } return true;
            }
            if (Math.hypot(m.getX() - dx, m.getY() - dy) > slop || a == MotionEvent.ACTION_CANCEL) { removeCallbacks(hold); at = -1; return true; }
            if (a != MotionEvent.ACTION_UP) return true; removeCallbacks(hold); if (at < 0 || held) return true; T.tick(this); final int t = at; at = -1;
            if (what < 0) { post(() -> open(t, NOTES)); return true; } if (what == 2) { trackMenu(t); return true; } if (what == 0) s.mute[t] = !s.mute[t]; else s.solo[t] = !s.solo[t]; changed(); invalidate(); if (live != null) live.invalidate(); return true;
        }
    }
    private static int mixWhite(int c) { return SynthLook.mix(c, 0xFFFFFFFF, .45f); }
    /** Bars across, tracks down. The same pattern side by side is drawn as one clip, marked where it starts over. */
    private final class Timeline extends Drawn {
        final HorizontalScrollView sc; float cw = SynthLook.dp(barDp); final float top = SynthLook.dp(RULER); boolean two;
        final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { zoom(barDp * d.getScaleFactor(), d.getFocusX() - sc.getScrollX()); if (zoomBar != null) zoomBar.invalidate(); return true; }
        });
        /** Zooms around a place on the visible part, in px from its left. */
        void zoom(float dp, float at) {
            float bar0 = (sc.getScrollX() + at) / cw; barDp = Math.max(8, Math.min(130, dp)); cw = SynthLook.dp(barDp); final int x = Math.max(0, Math.round(bar0 * cw - at)); scrolled = x;
            getLayoutParams().width = -2; requestLayout(); invalidate(); sc.post(() -> sc.scrollTo(x, 0));
        }
        final android.view.GestureDetector taps = new android.view.GestureDetector(c, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent m) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent m) { tap(m.getX(), m.getY()); return true; }
            @Override public void onLongPress(MotionEvent m) {
                int b = (int) (m.getX() / cw), l = lane(m.getY()); if (l < 0 || b >= s().songBars) return; int t = s().order[l]; if (s().arr[t][b] == 0 || s().clip(t)) return;
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); s().current = s().arr[t][b] - 1; page = s().barOf(t, b); changed(); post(() -> open(t, NOTES));
            }
        });
        Timeline(HorizontalScrollView sc) { this.sc = sc; tx.setTextAlign(Paint.Align.LEFT); setContentDescription("Song timeline, " + s().songBars + " bars by " + s().count + " tracks"); }
        @Override protected void onMeasure(int w, int hh) { setMeasuredDimension(Math.max(getSuggestedMinimumWidth(), (int) (s().songBars * cw)), MeasureSpec.getSize(hh)); }
        /** -1 is the ruler, -2 nothing. */
        int lane(float y) { if (y < top) return -1; int l = (int) ((y - top) / SynthLook.dp(ROW)); return l < s().count ? l : -2; }
        void tap(float x, float y) {
            SynthSong s = s(); int b = (int) (x / cw), l = lane(y); if (b < 0 || b >= s.songBars || l == -2) return; T.tick(this);
            if (l < 0) { bar = b; if (e.playing() && e.songMode() && b < s.songLength()) e.playSong(b); fill(); return; }
            keep(); l = s.order[l]; int was = s.arr[l][b]; boolean first = s.songLength() == 0;
            if (was != 0) { int n = 0; while (n < span && b + n < s.songBars && s.arr[l][b + n] == was) n++; s.fill(l, b, n, 0); } else s.fill(l, b, span, lanePattern(s, l, b));
            changed(); if (first || s.songLength() == 0) fill(); else invalidate();
        }
        // a clip held by its right end: lane, first bar, end, pattern, and the lane as it was
        int rl = -1, rf, rt, rc; float rx; boolean sizing; byte[] base; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        private void grab(float x, float y) {
            SynthSong s = s(); rl = -1; sizing = false; ml = -1; int l = lane(y), b = (int) (x / cw); if (l < 0 || b < 0 || b >= s.songBars) return; byte[] a = s.arr[s.order[l]];
            boolean edge = a[b] == 0; if (edge) { if (b == 0 || a[b - 1] == 0 || x - b * cw > SynthLook.dp(10)) return; b--; }
            int t = b; while (t < s.songBars && a[t] == a[b]) t++; int f = b; while (f > 0 && a[f - 1] == a[b]) f--;
            if (t * cw - x > Math.min(SynthLook.dp(30), (t - f) * cw * .5f)) { if (edge) return; ml = l; mf = f; mt = t; mc = a[b]; mx = x; moving = false; base = a.clone(); getParent().requestDisallowInterceptTouchEvent(true); return; }
            rl = l; rf = f; rt = t; rc = a[b]; rx = x; base = a.clone(); getParent().requestDisallowInterceptTouchEvent(true);
        }
        // a clip held by its body, to move: lane, first bar, end, pattern, where the finger went down
        int ml = -1, mf, mt, mc; float mx; boolean moving;
        private boolean move(MotionEvent m) {
            SynthSong s = s(); int a = m.getActionMasked(); if (ml < 0 || ml >= s.count) return false;
            if (a == MotionEvent.ACTION_MOVE) {
                if (!moving && Math.abs(m.getX() - mx) > slop) { moving = true; keep(); MotionEvent x = MotionEvent.obtain(m); x.setAction(MotionEvent.ACTION_CANCEL); taps.onTouchEvent(x); x.recycle(); performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); }
                if (!moving) return false; int n = mt - mf, to = Math.max(0, Math.min(s.songBars - n, mf + Math.round((m.getX() - mx) / cw))); byte[] r = s.arr[s.order[ml]];
                int was = -1; for (int i = 0; i < s.songBars; i++) if (r[i] == mc && (i == 0 || r[i - 1] != mc)) { was = i; if (i >= to - n && i <= to + n) break; }
                System.arraycopy(base, 0, r, 0, r.length); for (int i = mf; i < mt; i++) r[i] = 0; for (int i = to; i < to + n; i++) r[i] = (byte) mc; if (was != to) T.tick(this); shown = to; invalidate(); return true;
            }
            boolean was = moving; if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { ml = -1; moving = false; if (was) { changed(); invalidate(); } } return was;
        }
        int shown = -1;
        private boolean resize(MotionEvent m) {
            SynthSong s = s(); int a = m.getActionMasked(); if (rl < 0 || rl >= s.count) return false;
            if (a == MotionEvent.ACTION_MOVE) {
                if (!sizing && Math.abs(m.getX() - rx) > slop) { sizing = true; keep(); MotionEvent x = MotionEvent.obtain(m); x.setAction(MotionEvent.ACTION_CANCEL); taps.onTouchEvent(x); x.recycle(); }
                if (!sizing) return false; int most = rt; while (most < s.songBars && base[most] == 0) most++;
                int to = Math.max(rf + 1, Math.min(most, Math.round(m.getX() / cw))); byte[] r = s.arr[s.order[rl]]; int old = r[to - 1] == rc && (to >= s.songBars || r[to] != rc) ? to : -1;
                System.arraycopy(base, 0, r, 0, r.length); for (int b = rf; b < Math.max(rt, to); b++) r[b] = (byte) (b < to ? rc : 0); if (old != to) T.tick(this); invalidate(); return true;
            }
            boolean was = sizing; if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { rl = -1; sizing = false; if (was) { changed(); invalidate(); } } return was;
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) { two = false; ml = -1; moving = false; grab(m.getX(), m.getY()); }
            if (m.getPointerCount() > 1 && ml >= 0) { if (moving) { System.arraycopy(base, 0, s().arr[s().order[ml]], 0, base.length); if (!undo.isEmpty()) undo.pop(); invalidate(); } ml = -1; moving = false; }
            if (move(m)) return true;
            if (m.getPointerCount() > 1 && rl >= 0) { if (sizing) { System.arraycopy(base, 0, s().arr[s().order[rl]], 0, base.length); if (!undo.isEmpty()) undo.pop(); invalidate(); } rl = -1; sizing = false; }
            if (resize(m)) return true;
            if (m.getPointerCount() > 1 && !two) { two = true; getParent().requestDisallowInterceptTouchEvent(true); MotionEvent x = MotionEvent.obtain(m); x.setAction(MotionEvent.ACTION_CANCEL); taps.onTouchEvent(x); x.recycle(); }
            pinch.onTouchEvent(m); return two || taps.onTouchEvent(m);
        }
        void follow() { int st = e.songStep(); if (!e.playing() || st < 0) return; float x = st / 16f * cw; int v = sc.getScrollX(), w = sc.getWidth(); if (w > 0 && (x < v || x > v + w - cw)) sc.scrollTo((int) Math.max(0, x - cw), 0); }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int n = s.songBars, end = s.songLength(), a = Math.max(0, (int) (sc.getScrollX() / cw)), z = Math.min(n, (int) ((sc.getScrollX() + sc.getWidth()) / cw) + 1); float rh = SynthLook.dp(ROW), g = SynthLook.dp(1.5f), rad = SynthLook.dp(9);
            int every = cw >= SynthLook.dp(26) ? 1 : cw >= SynthLook.dp(13) ? 2 : 4; for (int b = a; b < z; b++) { float x = b * cw; if (b % every != 0 && b != bar) continue; if (b == bar) box(k, x + g, SynthLook.dp(3), x + Math.max(cw, SynthLook.dp(24)) - g, top - SynthLook.dp(5), SynthLook.dp(12), SynthLook.BLOOD); if (b != bar && Math.abs(b - bar) * cw < SynthLook.dp(24)) continue; label(k, "" + (b + 1), x + Math.min(SynthLook.dp(8), cw * .2f), top / 2 - SynthLook.dp(1), b == bar ? SynthLook.INK : b % 4 == 0 && b < end ? SynthLook.EMBER : SynthLook.DIM); }
            for (int b = a; b < z; b++) { boolean any = false; for (int l = 0; l < s.count && !any; l++) any = s.arr[s.order[l]][b] != 0 && s.heard(s.order[l]); if (any) box(k, b * cw, top - SynthLook.dp(4), (b + 1) * cw + 1, top - SynthLook.dp(1), 0, SynthLook.EMBER); }
            for (int row = 0; row < s.count; row++) {
                int l = s.order[row], hue = hue(l); boolean audio = s.clip(l), heard = s.heard(l);
                float y = top + row * rh + g, y2 = top + (row + 1) * rh - g;
                for (int b = a; b < z; b++) if (s.arr[l][b] == 0) box(k, b * cw + g, y, (b + 1) * cw - g, y2, rad, b / 4 % 2 == 0 ? SynthLook.RAISED : SynthLook.CARD);
                for (int b = a; b < z; ) {
                    int c0 = s.arr[l][b]; if (c0 == 0) { b++; continue; }
                    int f = b; while (f > 0 && s.arr[l][f - 1] == c0) f--; int t = b; while (t < n && s.arr[l][t] == c0) t++;
                    boolean on = c0 == s.current + 1, full = audio || s.plays(c0 - 1, l); box(k, f * cw + g, y, t * cw - g, y2, rad, !full ? SynthLook.VOID : !heard ? T.alpha(shade(hue, .4f), .5f) : shade(hue, on ? .6f : .38f));
                    boolean held = sizing && row == rl && f == rf || moving && row == ml && s.arr[l][f] == mc; line(k, f * cw + g, y, t * cw - g, y2, rad, SynthLook.dp(held ? 3 : full && heard ? 2 : 1), held ? SynthLook.INK : heard && full ? hue : SynthLook.DIM);
                    if (t <= z && (t - f) * cw >= SynthLook.dp(26)) { float ax = t * cw - g - SynthLook.dp(13), ay = y2 - SynthLook.dp(13); box(k, ax - SynthLook.dp(10), ay - SynthLook.dp(9), ax + SynthLook.dp(10), ay + SynthLook.dp(9), SynthLook.dp(9), T.alpha(SynthLook.VOID, .6f)); arrows(k, ax, ay, SynthLook.dp(15), false, SynthLook.INK); }
                    if (audio) { k.save(); k.clipRect(f * cw + g, y, t * cw - g, y2); label(k, s.name[l], f * cw + SynthLook.dp(10), (y + y2) / 2, SynthLook.INK); k.restore(); b = t; continue; }
                    for (int q = f; q < t; q += s.bars) { if (q > f) box(k, q * cw - g / 2, y + SynthLook.dp(6), q * cw + g / 2, y2 - SynthLook.dp(6), 0, T.alpha(SynthLook.INK, .35f)); if (q == f && (t - f) * cw > SynthLook.dp(40)) { k.save(); k.clipRect(f * cw + g, y, t * cw - SynthLook.dp(28), y2); tx.setTextSize(SynthLook.dp(10)); label(k, s.name[l], q * cw + SynthLook.dp(8), y + SynthLook.dp(11), SynthLook.INK); k.restore(); } }
                    notes(k, s, l, c0 - 1, Math.max(a, f), Math.min(z, t), f, y + SynthLook.dp(21), y2 - SynthLook.dp(5)); b = t;
                }
                if (s.moves(l)) for (int q = SynthSong.KNOBS - 1; q >= 0; q--) if (s.lines[l][q] != null) trace(k, s.lines[l][q], a * 16, z * 16, 0, cw / 16, y + SynthLook.dp(4), y2 - SynthLook.dp(4), T.alpha(KNOB_HUE[q], heard ? .95f : .4f), SynthLook.dp(2));
            }
            int st = e.playing() && e.songMode() ? e.songStep() : -1; if (st >= 0) { float x = (st + e.phase()) / 16f * cw; box(k, x - SynthLook.dp(1), SynthLook.dp(3), x + SynthLook.dp(1), getHeight(), 0, SynthLook.INK); }
        }
        /** A little of what the clip plays. */
        void notes(Canvas k, SynthSong s, int l, int p0, int from, int to, int first, float y, float y2) {
            if (y2 - y < SynthLook.dp(8)) return; float q = cw / 16; int col = T.alpha(SynthLook.INK, .55f); p.setColor(col);
            for (int b = from; b < to; b++) for (int i = 0; i < 16; i++) {
                int st = (b - first) % s.bars * 16 + i; float x = b * cw + i * q;
                if (s.vel[p0][l][st] <= 0) continue; boolean drum = s.drum(l);
                for (int a = 0; a <= SynthSong.EXTRA; a++) { int n = s.pitch(p0, l, st, a); if (n == 0) continue; float yy = y2 - (y2 - y) * Math.max(0, Math.min(1, (n - 24) / 72f)); if (drum) k.drawRect(x, yy - (y2 - y) * .35f, x + q * .7f, yy + (y2 - y) * .35f, p); else k.drawRect(x, yy - SynthLook.dp(1.5f), Math.min(to * cw, x + q * Math.min(16, s.length(p0, l, st, a))) - 1, yy + SynthLook.dp(1.5f), p); }
            }
        }
    }
    private float rollFrom, rollSteps = 16, rollRows = 16, rollLow = -1; private int rollOf = -1;
    /** The piano roll of one track, with a strip for loudness. Up to four notes on a step, each with its own length; a drum plays one at a time, at any pitch. */
    private final class Roll extends Drawn {
        final int t = track; final boolean drum = s().drum(t); final int[] notes; final float left = SynthLook.dp(44), strip = SynthLook.dp(46);
        int hs = -1, hi, mode, v0, from0; float x0, y0, low0, start0; boolean moved, two, fresh; final int slop = ViewConfiguration.get(c).getScaledTouchSlop(); // mode: 0 nothing, 1 a note, 2 its end, 3 loudness, 4 scrolling, 5 the keys
        final android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { float sx = d.getCurrentSpanX() > 1 && d.getPreviousSpanX() > 1 ? d.getCurrentSpanX() / d.getPreviousSpanX() : 1, sy = d.getCurrentSpanY() > 1 && d.getPreviousSpanY() > 1 ? d.getCurrentSpanY() / d.getPreviousSpanY() : 1; if (d.getCurrentSpanX() > d.getCurrentSpanY()) { float k = (d.getFocusX() - left) / (getWidth() - left), at = rollFrom + rollSteps * k; rollSteps = Math.max(4, Math.min(total(), rollSteps / Math.max(.8f, Math.min(1.25f, sx)))); rollFrom = at - rollSteps * k; } else { float k = 1 - d.getFocusY() / tall(), at = rollLow + rollRows * k; rollRows = Math.max(8, Math.min(40, rollRows / Math.max(.8f, Math.min(1.25f, sy)))); rollLow = at - rollRows * k; } clamp(); invalidate(); return true; }
        });
        Roll() {
            setContentDescription("Piano roll for " + s().name[t]); int[] sc = Harmony.STEPS[lock && !drum ? s().scale : 23]; int r = lock && !drum ? s().root : 0; int[] a = new int[128]; int n = 0; for (int o = 12; o < 120; o += 12) for (int x : sc) if (o + r + x <= 119) a[n++] = o + r + x; notes = java.util.Arrays.copyOf(a, n);
            if (rollOf != t * 2 + (lock ? 1 : 0)) { rollOf = t * 2 + (lock ? 1 : 0); int lo = 127, hi = 0; SynthSong s = s(); for (int st = 0; st < total(); st++) for (int i = 0; i <= SynthSong.EXTRA; i++) { int x = s.pitch(s.current, t, st, i); if (x > 0) { lo = Math.min(lo, x); hi = Math.max(hi, x); } } if (hi == 0) lo = hi = drum ? 60 : base(t) + 8; rollLow = (place(lo) + place(hi)) / 2 - rollRows / 2; } clamp();
        }
        float tall() { return getHeight() - strip - SynthLook.dp(6); } float rh() { return tall() / rollRows; } float cw() { return (getWidth() - left) / rollSteps; }
        void clamp() { rollSteps = Math.max(4, Math.min(total(), rollSteps)); rollFrom = Math.max(0, Math.min(total() - rollSteps, rollFrom)); rollRows = Math.min(rollRows, notes.length); rollLow = Math.max(0, Math.min(notes.length - rollRows, rollLow)); page = Math.max(0, Math.min(s().bars - 1, (int) ((rollFrom + .5f) / 16))); }
        /** Where a pitch stands, in rows from the lowest; between rows when it isn't in the scale. */
        float place(int n) { if (n <= notes[0]) return 0; for (int i = 0; i < notes.length - 1; i++) if (n < notes[i + 1]) return i + (n - notes[i]) / (float) (notes[i + 1] - notes[i]); return notes.length - 1; }
        float top(float row) { return tall() - (row - rollLow + 1) * rh(); } float x(float st) { return left + (st - rollFrom) * cw(); }
        int rowAt(float y) { return Math.max(0, Math.min(notes.length - 1, (int) Math.floor(rollLow + (tall() - y) / rh()))); } int stepAt(float x) { return Math.max(0, Math.min(total() - 1, (int) Math.floor(rollFrom + (x - left) / cw()))); }
        boolean find(float px, float py) {
            SynthSong s = s(); int p = s.current; float near = SynthLook.dp(6); for (int st = total() - 1; st >= 0; st--) for (int i = SynthSong.EXTRA; i >= 0; i--) { int n = s.pitch(p, t, st, i); if (n == 0) continue; float a = x(st), b = x(st + s.length(p, t, st, i)); if (px < a - SynthLook.dp(1) || px > Math.max(b, a + SynthLook.dp(14)) + near) continue; int ch = i == 0 ? s.chord[p][t][st] : 0; for (int iv : ch == 0 ? new int[]{0} : Harmony.TONES[ch - 1]) { float q = top(place(n + iv)); if (py >= q && py < q + rh()) { hs = st; hi = i; return true; } } } return false;
        }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); int p0 = s.current, hue = hue(t); float rh = rh(), cw = cw(), g = SynthLook.dp(.75f), end = tall(); k.save(); k.clipRect(0, 0, getWidth(), end); tx.setTextSize(Math.min(SynthLook.dp(12), rh * .72f));
            for (int i = (int) rollLow; i < Math.min(notes.length, rollLow + rollRows + 1); i++) {
                float a = top(i); int n = notes[i]; boolean tonic = drum ? n == 60 : Math.floorMod(n - s.root, 12) == 0, in = drum || Harmony.in(n, s.root, s.scale), black = "101011010101".charAt(n % 12) == '0';
                box(k, 0, a + g, left - SynthLook.dp(3), a + rh - g, SynthLook.dp(5), tonic ? shade(hue, .55f) : black ? SynthLook.VOID : SynthLook.RAISED); if (rh > SynthLook.dp(9)) label(k, drum && n == 60 ? "As is" : SynthSong.NOTES[n % 12] + (tonic || n % 12 == 0 ? n / 12 - 1 : ""), SynthLook.dp(6), a + rh / 2, in ? SynthLook.INK : SynthLook.DIM);
                p.setColor(tonic ? T.alpha(shade(hue, .45f), .5f) : in ? SynthLook.CARD : SynthLook.VOID); k.drawRect(left, a + g, getWidth(), a + rh - g, p);
            }
            k.clipRect(left, 0, getWidth(), end); for (int i = (int) rollFrom; i <= rollFrom + rollSteps; i++) { if (cw < SynthLook.dp(7) && i % 4 != 0) continue; p.setColor(i % 16 == 0 ? T.alpha(SynthLook.INK, .45f) : i % 4 == 0 ? T.alpha(SynthLook.INK, .2f) : SynthLook.LINE); k.drawRect(x(i) - g, 0, x(i) + g, end, p); }
            for (int st = 0; st < total(); st++) for (int i = 0; i <= SynthSong.EXTRA; i++) {
                int n = s.pitch(p0, t, st, i); if (n == 0) continue; float a = x(st), z = x(st + s.length(p0, t, st, i)); if (z < left || a > getWidth()) continue; int ch = i == 0 ? s.chord[p0][t][st] : 0; float hard = .5f + .45f * s.vel[p0][t][st] / 127f; boolean first = true, held = st == hs && i == hi && (mode == 1 || mode == 2);
                for (int iv : ch == 0 ? new int[]{0} : Harmony.TONES[ch - 1]) { float q = top(place(n + iv)); box(k, a + g, q + g, z - g, q + rh - g, SynthLook.dp(5), shade(hue, first ? hard : hard * .75f)); line(k, a + g, q + g, z - g, q + rh - g, SynthLook.dp(5), SynthLook.dp(held ? 2 : 1), held ? SynthLook.INK : hue); if (first && z - a > SynthLook.dp(26) && rh > SynthLook.dp(12)) label(k, ch > 0 ? Harmony.name(n, ch - 1) : SynthSong.NOTES[n % 12], a + SynthLook.dp(5), q + rh / 2, SynthLook.INK); if (first && z - a > SynthLook.dp(16)) box(k, z - SynthLook.dp(6), q + rh * .25f, z - SynthLook.dp(4), q + rh * .75f, SynthLook.dp(1), T.alpha(SynthLook.INK, .8f)); first = false; }
            }
            k.restore(); float y = end + SynthLook.dp(6); box(k, left, y, getWidth(), getHeight(), SynthLook.dp(8), SynthLook.CARD); tx.setTextSize(SynthLook.dp(11)); label(k, "Loud", 0, y + strip / 2, SynthLook.DIM); k.save(); k.clipRect(left, y, getWidth(), getHeight()); for (int st = 0; st < total(); st++) if (s.vel[p0][t][st] > 0) { float a = x(st); box(k, a + SynthLook.dp(1), getHeight() - strip * s.vel[p0][t][st] / 127f, a + Math.max(SynthLook.dp(4), cw - SynthLook.dp(2)), getHeight(), SynthLook.dp(3), shade(hue, st == hs && mode == 3 ? 1 : .7f)); } k.restore();
            int now = stepOf(t); if (now >= 0) { float a = x(now + e.phase()); if (a >= left) box(k, a - SynthLook.dp(1), 0, a + SynthLook.dp(1), getHeight(), 0, SynthLook.INK); }
        }
        void sound(int midi, int ch) { if (e.playing() && !drum) return; if (drum) { e.noteOn(t, midi, .85f); return; } e.chordOn(t, midi, ch, .8f); postDelayed(() -> e.chordOff(t, midi, ch), 260); }
        @Override public boolean onTouchEvent(MotionEvent m) {
            SynthSong s = s(); int p = s.current, a = m.getActionMasked(); pinch.onTouchEvent(m);
            if (a == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true); x0 = m.getX(); y0 = m.getY(); moved = two = false; hs = -1; mode = 0; low0 = rollLow; start0 = rollFrom;
                if (y0 > tall()) { mode = 3; keep(); loud(m); } else if (x0 < left) { mode = 5; int n = notes[rowAt(y0)]; sound(n, chordFor(n, t)); } else if (find(x0, y0)) { float z = x(hs + s.length(p, t, hs, hi)); mode = x0 > z - Math.min(SynthLook.dp(16), Math.max(0, z - x(hs)) * .4f) ? 2 : 1; from0 = stepAt(x0) - hs; } invalidate(); return true;
            }
            if (m.getPointerCount() > 1 && !two) { two = true; if (moved && mode < 4 && mode > 0) changed(); mode = 0; hs = -1; } if (two) { if (a == MotionEvent.ACTION_UP) hs = -1; return true; }
            if (a == MotionEvent.ACTION_MOVE) {
                if (mode == 3) { loud(m); return true; } if (!moved && Math.hypot(m.getX() - x0, m.getY() - y0) <= slop) return true; if (!moved) { moved = true; if (mode == 0) mode = 4; if (mode < 3) keep(); }
                if (mode == 4) { rollFrom = start0 - (m.getX() - x0) / cw(); rollLow = low0 + (m.getY() - y0) / rh(); clamp(); }
                else if (mode == 5) { rollLow = low0 + (m.getY() - y0) / rh(); clamp(); }
                else if (mode == 2) { int w = (int) Math.ceil(rollFrom + (m.getX() - left) / cw()) - hs; s.length(p, t, hs, hi, w); lastLen = s.length(p, t, hs, hi); }
                else if (mode == 1) {
                    int st = Math.max(0, Math.min(total() - 1, stepAt(m.getX()) - from0)), n = notes[rowAt(m.getY())]; if (Math.abs(m.getY() - y0) < rh() * .6f && s.pitch(p, t, hs, hi) != n && !fresh) n = s.pitch(p, t, hs, hi); else fresh = true;
                    if (n != s.pitch(p, t, hs, hi)) { s.pitch(p, t, hs, hi, n); if (hi == 0 && s.chord[p][t][hs] > 0 && brushChord != 0) s.chord[p][t][hs] = (byte) chordFor(n, t); T.tick(this); sound(n, hi == 0 ? s.chord[p][t][hs] : 0); }
                    if (st != hs && !(drum && s.vel[p][t][st] > 0)) { int w = s.length(p, t, hs, hi), v = s.vel[p][t][hs], ch = hi == 0 ? s.chord[p][t][hs] : 0, cut = s.cut[p][t][hs], rt = s.ratchet[p][t][hs]; if (s.vel[p][t][st] <= 0 || s.more[p][t][st * SynthSong.EXTRA + SynthSong.EXTRA - 1] == 0 && ch == 0) { boolean alone = s.vel[p][t][st] <= 0; s.take(p, t, hs, hi); int i = s.put(p, t, st, n, w, ch, v); if (i < 0) { i = Math.max(0, s.put(p, t, hs, n, w, ch, v)); st = hs; } if (alone && i == 0) { s.ratchet[p][t][st] = (byte) rt; if (drum) s.cut[p][t][st] = (byte) cut; } hs = st; hi = i; } }
                } invalidate(); return true;
            }
            if (a == MotionEvent.ACTION_UP) {
                if (mode == 0 && !moved) { keep(); int st = stepAt(x0), n = notes[rowAt(y0)], ch = chordFor(n, t); if (s.put(p, t, st, n, drum ? 1 : lastLen, ch, 100) < 0) h.toast("Four notes fit on one step"); else sound(n, ch); T.tick(this); changed(); }
                else if ((mode == 1 || mode == 2) && !moved) { keep(); s.take(p, t, hs, hi); T.tick(this); changed(); } else if (mode > 0 && mode < 4) changed();
                int was = mode; mode = 0; hs = -1; fresh = false; invalidate(); if (was == 4 && moved && page != shownPage) { shownPage = page; } return true;
            }
            if (a == MotionEvent.ACTION_CANCEL) { if (moved && mode > 0 && mode < 4) changed(); mode = 0; hs = -1; fresh = false; invalidate(); } return true;
        }
        int shownPage = page;
        void loud(MotionEvent m) { SynthSong s = s(); int p = s.current, st = stepAt(Math.max(left, m.getX())); for (int a = st; a >= Math.max(0, st - (rollSteps > 24 ? 2 : 0)); a--) if (s.vel[p][t][a] > 0) { hs = a; s.vel[p][t][a] = (byte) Math.max(5, Math.min(127, Math.round((getHeight() - m.getY()) / strip * 127))); break; } invalidate(); }
    }
    /** What a drum or an audio file looks like. A tap plays it, pitched by where. */
    private final class Shape extends Drawn {
        final int t = track; float[] top = new float[0], from; Shape() { setContentDescription("Sound wave. Tap to hear it"); }
        @Override protected void onDraw(Canvas k) {
            float[] x = e.sample(t); if (x != from && x != null) { from = x; top = new float[120]; for (int b = 0; b < 120; b++) for (int q = (int) ((long) b * x.length / 120); q < (long) (b + 1) * x.length / 120; q++) top[b] = Math.max(top[b], Math.abs(x[q])); }
            float w = getWidth(), hh = getHeight(), bw = w / 120, mid = hh / 2, lv = Math.min(1, (float) Math.sqrt(e.level(t))); int hue = hue(t); box(k, 0, 0, w, hh, SynthLook.dp(26), SynthLook.CARD); tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(SynthLook.dp(14)); if (top.length == 0) { label(k, "Making the sound", w / 2, mid, SynthLook.DIM); postInvalidateDelayed(120); return; }
            for (int i = 0; i < 120; i++) { float a = Math.max(SynthLook.dp(1), top[i] * hh * (.36f + .08f * lv)); box(k, i * bw + bw * .15f, mid - a, (i + 1) * bw - bw * .15f, mid + a, bw / 3, shade(hue, .45f + .55f * Math.min(1, top[i] + lv * .3f))); } label(k, Math.round(from.length / 480f) / 100f + " seconds", w / 2, hh - SynthLook.dp(16), SynthLook.DIM);
        }
        @Override public boolean onTouchEvent(MotionEvent m) { if (m.getActionMasked() == MotionEvent.ACTION_DOWN && s().drum(t)) { e.noteOn(t, 48 + Math.round(24 * m.getX() / getWidth()), .95f); tick(); } return true; }
    }
    /** The EQ: what is heard behind, the curve in front, one point a band. */
    private final class Curve extends Drawn {
        final float[] re = new float[SynthCore.TAP], im = new float[SynthCore.TAP], bars = new float[96], win = new float[SynthCore.TAP]; final android.graphics.Path line = new android.graphics.Path(), area = new android.graphics.Path(); final double[][] co = new double[SynthSong.BANDS][5]; int drag = -1; final SynthSong.Eqs q0 = eqs(); android.graphics.LinearGradient glow;
        Curve() { setContentDescription("Equalizer curve. Drag a point sideways for frequency, up or down for level"); for (int i = 0; i < win.length; i++) win[i] = .5f - .5f * (float) Math.cos(2 * Math.PI * i / win.length); }
        @Override protected void onSizeChanged(int w, int hh, int a, int b) { glow = new android.graphics.LinearGradient(0, 0, 0, hh, new int[]{T.alpha(SynthLook.ACCENT, .55f), T.alpha(SynthLook.ACCENT, .12f), T.alpha(SynthLook.ACCENT, .4f)}, null, android.graphics.Shader.TileMode.CLAMP); }
        float x(float f) { return getWidth() * (float) (Math.log(f / 20) / Math.log(1000)); } float f(float x) { return 20 * (float) Math.pow(1000, Math.max(0, Math.min(1, x / getWidth()))); }
        float yy(float d) { return getHeight() * (.5f - d / 42); }
        float py(int i) { return yy(q0.type[i] < 3 ? q0.g[i] : 0); }
        void spectrum() {
            int n = re.length, at = e.tapAt(); float[] t = e.tap(); for (int i = 0; i < n; i++) { re[i] = t[at + i & n - 1] * win[i]; im[i] = 0; }
            for (int i = 1, j = 0; i < n; i++) { int b = n >> 1; for (; (j & b) != 0; b >>= 1) j ^= b; j ^= b; if (i < j) { float q = re[i]; re[i] = re[j]; re[j] = q; } }
            for (int len = 2; len <= n; len <<= 1) { double an = -2 * Math.PI / len; float wr = (float) Math.cos(an), wi = (float) Math.sin(an); for (int i = 0; i < n; i += len) { float cr = 1, ci = 0; for (int j = 0; j < len / 2; j++) { int a = i + j, b = a + len / 2; float xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr; re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi; float q = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = q; } } }
            for (int b = 0; b < bars.length; b++) { int lo = Math.max(1, (int) (20 * Math.pow(1000, b / (double) bars.length) * n / SynthCore.SR)), hi = Math.max(lo + 1, (int) (20 * Math.pow(1000, (b + 1) / (double) bars.length) * n / SynthCore.SR)); float pk = 0; for (int i = lo; i < hi && i < n / 2; i++) pk = Math.max(pk, re[i] * re[i] + im[i] * im[i]); float d = 10 * (float) Math.log10(pk * 16 / ((float) n * n) + 1e-9f) + 4.5f * (float) (Math.log(lo * 23.4 / 1000) / Math.log(2)) * .6f, v = Math.max(0, Math.min(1, (d + 66) / 66)); bars[b] = Math.max(v, bars[b] * .9f); }
        }
        @Override protected void onDraw(Canvas k) {
            int w = getWidth(), hh = getHeight(), n = q0.n; box(k, 0, 0, w, hh, SynthLook.dp(22), SynthLook.CARD);
            if (e.playing()) spectrum(); else for (int i = 0; i < bars.length; i++) bars[i] *= .85f;
            float bw = w / (float) bars.length; for (int i = 0; i < bars.length; i++) if (bars[i] > .01f) box(k, i * bw + 1, hh - hh * .9f * bars[i], (i + 1) * bw - 1, hh, bw / 3, T.alpha(SynthLook.BLOOD, .75f));
            tx.setTextSize(SynthLook.dp(11)); for (int q : new int[]{100, 1000, 10000}) { float x = x(q); p.setColor(SynthLook.LINE); k.drawRect(x, 0, x + 1, hh, p); label(k, q < 1000 ? "100" : q / 1000 + "k", x + SynthLook.dp(4), hh - SynthLook.dp(10), SynthLook.DIM); }
            for (int d = -12; d <= 12; d += 12) { p.setColor(d == 0 ? T.alpha(SynthLook.INK, .25f) : SynthLook.LINE); k.drawRect(0, yy(d), w, yy(d) + 1, p); label(k, (d > 0 ? "+" : "") + d, SynthLook.dp(8), yy(d) - SynthLook.dp(8), SynthLook.DIM); }
            for (int i = 0; i < n; i++) SynthCore.band(q0.type[i], q0.f[i], q0.g[i], q0.q[i], co[i]);
            line.rewind(); area.rewind(); area.moveTo(0, yy(0)); for (int x = 0; ; x += SynthLook.dp(3)) { if (x > w) x = w; float f = f(x); double d = 0; for (int i = 0; i < n; i++) d += SynthCore.gainAt(co[i], f); float q = Math.max(-SynthLook.dp(4), Math.min(hh + SynthLook.dp(4), yy((float) d))); if (x == 0) line.moveTo(x, q); else line.lineTo(x, q); area.lineTo(x, q); if (x == w) break; }
            area.lineTo(w, yy(0)); area.close(); p.setColor(SynthLook.INK); p.setShader(glow); k.drawPath(area, p); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(SynthLook.dp(5)); p.setColor(T.alpha(SynthLook.ACCENT, .3f)); k.drawPath(line, p); p.setStrokeWidth(SynthLook.dp(2)); p.setColor(SynthLook.EMBER); k.drawPath(line, p); p.setStyle(Paint.Style.FILL);
            for (int pass = 0; pass < 2; pass++) for (int i = 0; i < n; i++) { if (i == band != (pass == 1)) continue; float x = x(q0.f[i]), q = py(i); if (i == band) { p.setColor(T.alpha(SynthLook.ACCENT, .35f)); k.drawCircle(x, q, SynthLook.dp(19), p); } p.setColor(i == band ? SynthLook.ACCENT : SynthLook.RAISED); k.drawCircle(x, q, SynthLook.dp(12), p); tx.setTextAlign(Paint.Align.CENTER); label(k, "" + (i + 1), x, q, i == band ? SynthLook.on(SynthLook.ACCENT) : SynthLook.INK); tx.setTextAlign(Paint.Align.LEFT); }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { drag = -1; float best = SynthLook.dp(40); for (int i = 0; i < q0.n; i++) { float d = (float) Math.hypot(m.getX() - x(q0.f[i]), m.getY() - py(i)); if (d < best) { best = d; drag = i; } } if (drag >= 0) { getParent().requestDisallowInterceptTouchEvent(true); keep(); band = drag; T.tick(this); bandRow(); } }
            else if (a == MotionEvent.ACTION_MOVE && drag >= 0 && drag < q0.n) { q0.f[drag] = f(m.getX()); if (q0.type[drag] < 3) { float g = Math.max(-18, Math.min(18, (.5f - m.getY() / getHeight()) * 42)); q0.g[drag] = Math.abs(g) < .4f ? 0 : g; } bandRow(); }
            else if (a == MotionEvent.ACTION_UP) { if (drag >= 0) changed(); drag = -1; }
            invalidate(); return true;
        }
    }
    /** One big knob: drag up or right for more, double tap for its usual place. */
    private final class Knob extends Drawn {
        final String n; final Read g; final Put w; final Say say; final float def; float y0, x0, v0; long last; boolean on; int hue; /** Whose knob this is, when a curve may move it. */ int strip = -1, knob; /** What it does, said while it is held. */ String tell = "";
        Knob says(String t) { tell = t; return this; }
        boolean curved() { return strip >= 0 && s().lines[strip][knob] != null; }
        Knob(String n, Read g, Put w) { this(n, g, w, v -> v < .005f ? "Off" : pct(v), 0); }
        Knob(String n, Read g, Put w, Say say, float def) { this.n = n; this.g = g; this.w = w; this.say = say; this.def = def; tx.setTextAlign(Paint.Align.CENTER); says(); }
        void says() { setContentDescription(n + " " + say.of(g.get())); }
        @Override protected void onDraw(Canvas k) {
            float cx = getWidth() / 2f, rad = Math.min(getWidth() / 2f - SynthLook.dp(6), (getHeight() - SynthLook.dp(38)) / 2f), cy = rad + SynthLook.dp(4), v = g.get(); if (curved()) { float q = e.moving(strip, knob); if (q >= 0) v = q; if (shown && e.playing()) postInvalidateDelayed(50); p.setColor(hue != 0 ? hue : SynthLook.EMBER); k.drawCircle(getWidth() - SynthLook.dp(9), SynthLook.dp(9), SynthLook.dp(4), p); } double an = Math.toRadians(135 + 270 * v);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(SynthLook.dp(5)); r.set(cx - rad, cy - rad, cx + rad, cy + rad); p.setColor(SynthLook.LINE); k.drawArc(r, 135, 270, false, p); if (v > .004f) { int col = hue != 0 ? hue : SynthLook.ACCENT; p.setColor(T.alpha(col, .28f)); p.setStrokeWidth(SynthLook.dp(10)); k.drawArc(r, 135, 270 * v, false, p); p.setColor(col); p.setStrokeWidth(SynthLook.dp(5)); k.drawArc(r, 135, 270 * v, false, p); p.setColor(SynthLook.mix(col, 0xFFFFFFFF, .75f)); p.setStrokeWidth(SynthLook.dp(1.6f)); k.drawArc(r, 135, 270 * v, false, p); } p.setStyle(Paint.Style.FILL);
            float in = rad - SynthLook.dp(9); p.setShader(new android.graphics.LinearGradient(0, cy - in, 0, cy + in, SynthLook.HOT, null, android.graphics.Shader.TileMode.CLAMP)); p.setAlpha(255); k.drawCircle(cx, cy, in, p); p.setShader(null); p.setStrokeWidth(SynthLook.dp(3)); p.setColor(SynthLook.on(SynthLook.ACCENT)); k.drawLine(cx + (float) Math.cos(an) * in * .45f, cy + (float) Math.sin(an) * in * .45f, cx + (float) Math.cos(an) * in * .82f, cy + (float) Math.sin(an) * in * .82f, p);
            tx.setTextSize(SynthLook.dp(12)); label(k, n, cx, cy + rad + SynthLook.dp(10), SynthLook.INK); label(k, say.of(v), cx, cy + rad + SynthLook.dp(25), SynthLook.DIM);
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { y0 = m.getY(); x0 = m.getX(); v0 = g.get(); on = false; keep(); if (!tell.isEmpty() && strip >= 0 && fxSay != null) fxSay.setText(KNOB[knob] + ": " + tell); else if (!tell.isEmpty() && knobSay != null) knobSay.setText(n + ": " + tell); getParent().requestDisallowInterceptTouchEvent(true); }
            else if (a == MotionEvent.ACTION_MOVE) { float d = y0 - m.getY() + (m.getX() - x0); if (Math.abs(d) > SynthLook.dp(4)) on = true; if (on) { w.set(Math.max(0, Math.min(1, v0 + d / SynthLook.dp(170)))); invalidate(); } }
            else if (a == MotionEvent.ACTION_UP) { if (!on) { if (m.getEventTime() - last < 320) { w.set(def); invalidate(); T.tick(this); } last = m.getEventTime(); } else if (curved() && knob != SynthSong.LEVEL) h.toast("In the song, its curve moves this knob. Change it in Curves"); says(); changed(); }
            return true;
        }
    }
    /** A pad's sound with the part that plays lit; drag either end. */
    private final class Wave extends Drawn {
        float[] top = new float[0]; int side;
        Wave() { setContentDescription("Sound wave. Drag the ends to trim"); final UserKits.Kit k = sampler; final int i = pad; final Context a = c.getApplicationContext(); new Thread(() -> { float[] x = UserKits.raw(a, k.id, i); if (x == null) return; float[] t = new float[160]; for (int b = 0; b < t.length; b++) for (int q = (int) ((long) b * x.length / t.length); q < (long) (b + 1) * x.length / t.length; q++) t[b] = Math.max(t[b], Math.abs(x[q])); post(() -> { top = t; invalidate(); }); }, "synthia-wave").start(); }
        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), hh = getHeight(), a = sampler.from[pad] * w, b = sampler.to[pad] * w; box(k, 0, 0, w, hh, SynthLook.dp(18), SynthLook.CARD);
            if (sampler.sound[pad].isEmpty()) { tx.setTextSize(SynthLook.dp(14)); tx.setTextAlign(Paint.Align.CENTER); label(k, SynthKits.PADS[pad] + " uses the built-in sound", w / 2, hh / 2 - SynthLook.dp(10), SynthLook.INK); label(k, "Add a WAV or MP3 to replace it", w / 2, hh / 2 + SynthLook.dp(12), SynthLook.DIM); return; }
            float bw = w / 160, mid = hh / 2; for (int i = 0; i < top.length; i++) { float x = i * bw, q = Math.max(SynthLook.dp(1), top[i] * hh * .42f); box(k, x + bw * .15f, mid - q, x + bw * .85f, mid + q, bw / 3, x >= a && x <= b ? SynthLook.ACCENT : SynthLook.LINE); }
            for (float x : new float[]{a, b}) { box(k, x - SynthLook.dp(1), 0, x + SynthLook.dp(1), hh, 0, SynthLook.EMBER); float q = Math.max(SynthLook.dp(11), Math.min(w - SynthLook.dp(11), x)); box(k, q - SynthLook.dp(11), mid - SynthLook.dp(18), q + SynthLook.dp(11), mid + SynthLook.dp(18), SynthLook.dp(9), SynthLook.EMBER); arrows(k, q, mid, SynthLook.dp(17), false, SynthLook.VOID); }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            if (sampler == null || sampler.sound[pad].isEmpty()) return false; float v = Math.max(0, Math.min(1, m.getX() / getWidth()));
            if (m.getActionMasked() == MotionEvent.ACTION_DOWN) side = Math.abs(v - sampler.from[pad]) < Math.abs(v - sampler.to[pad]) || v < sampler.from[pad] ? 0 : 1;
            if (side == 0) sampler.from[pad] = Math.min(v, sampler.to[pad] - .01f); else sampler.to[pad] = Math.max(v, sampler.from[pad] + .01f);
            if (m.getActionMasked() == MotionEvent.ACTION_UP) tuned(true); invalidate(); return true;
        }
    }
    /** A pad for every drum track; lower on the pad hits harder. */
    private final class Pads extends Drawn {
        final int[] at = new int[10]; int down;
        final int[] t = drums(); final int cols = t.length <= 4 ? Math.max(1, t.length) : t.length > 12 ? 5 : 4, lines = Math.max(1, (t.length + cols - 1) / cols);
        Pads() { setContentDescription(t.length + " drum pads"); tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(SynthLook.dp(13)); }
        @Override protected void onDraw(Canvas k) {
            float w = getWidth() / (float) cols, hh = getHeight() / (float) lines, g = SynthLook.dp(4); if (t.length == 0) label(k, "Add a drum track to play it here", getWidth() / 2f, getHeight() / 2f, SynthLook.DIM);
            for (int i = 0; i < t.length; i++) { float x = i % cols * w, y = i / cols * hh; int hue = hue(t[i]); boolean on = (down >> i & 1) != 0; box(k, x + g, y + g, x + w - g, y + hh - g, SynthLook.dp(18), on ? hue : SynthLook.LINE); if (!on) box(k, x + g + SynthLook.dp(1), y + g + SynthLook.dp(1), x + w - g - SynthLook.dp(1), y + hh - g - SynthLook.dp(1), SynthLook.dp(17), SynthLook.RAISED); else box(k, x + g, y + g, x + w - g, y + hh - g, SynthLook.dp(18), T.alpha(SynthLook.VOID, .25f)); box(k, x + w / 2 - SynthLook.dp(12), y + hh - g - SynthLook.dp(9), x + w / 2 + SynthLook.dp(12), y + hh - g - SynthLook.dp(6), SynthLook.dp(2), hue); label(k, fit(s().name[t[i]], w - SynthLook.dp(16)), x + w / 2, y + hh / 2, SynthLook.INK); }
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked(), i = m.getActionIndex(), id = m.getPointerId(i);
            if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); if (Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER); }
            if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) && id < 10) {
                float hh = getHeight() / (float) lines; int n = Math.max(0, Math.min(cols - 1, (int) (m.getX(i) * cols / getWidth()))) + Math.max(0, Math.min(lines - 1, (int) (m.getY(i) / hh))) * cols; if (n >= t.length) return true; float v = .55f + .45f * Math.max(0, Math.min(1, m.getY(i) % hh / hh));
                e.pad(t[n], v); at[id] = n + 1; down |= 1 << n; write(t[n], 60, v, 0); invalidate();
            } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) && id < 10) { if (at[id] > 0) down &= ~(1 << at[id] - 1); at[id] = 0; invalidate(); }
            else if (a == MotionEvent.ACTION_CANCEL) { down = 0; java.util.Arrays.fill(at, 0); invalidate(); }
            return true;
        }
    }
    /** Two octaves. "In key" leaves only the notes of the song's scale, so nothing sounds wrong. */
    private final class Keys extends Drawn {
        final int[] at = new int[10], ch = new int[10]; final int[] notes; final boolean locked = lock; final int m, upper; final int base = base(player) + octave * 12, y = player;
        Keys() {
            setContentDescription("Keyboard"); tx.setTextAlign(Paint.Align.CENTER); int[] sc = {0, 2, 4, 5, 7, 9, 11}; int root = 0;
            if (locked) { sc = Harmony.STEPS[s().scale]; root = s().root; } m = sc.length; upper = 8;
            notes = new int[locked ? 16 : 14]; for (int i = 0; i < notes.length; i++) notes[i] = Math.min(120, base + root + i / m * 12 + sc[i % m]);
        }
        boolean black(int i) { int d = i % 7; return d != 2 && d != 6 && i < 13; }
        boolean held(int n) { for (int x : at) if (x == n + 1) return true; return false; }
        @Override protected void onDraw(Canvas k) {
            int rows = locked ? 2 : 1, per = locked ? 8 : 14; float w = getWidth() / (float) per, hh = getHeight() / (float) rows, g = SynthLook.dp(locked ? 3 : 1);
            for (int i = 0; i < notes.length; i++) {
                int rw = locked ? 1 - i / 8 : 0; float x = i % per * w, t = rw * hh; boolean on = held(notes[i]), root = i % m == 0;
                box(k, x + g, t + g, x + w - g, t + hh - g, SynthLook.dp(locked ? 12 : 6), on ? SynthLook.ACCENT : locked ? root ? SynthLook.BLOOD : SynthLook.RAISED : T.alpha(SynthLook.INK, .88f));
                if (locked || root) { int n = notes[i]; tx.setColor(on ? SynthLook.on(SynthLook.ACCENT) : locked ? SynthLook.INK : SynthLook.VOID); k.drawText(SynthSong.NOTES[n % 12], x + w / 2, t + hh - SynthLook.dp(14), tx); }
            }
            if (!locked) for (int i = 0; i < 13; i++) if (black(i)) box(k, (i + 1) * w - w * .3f, 0, (i + 1) * w + w * .3f, hh * .58f, SynthLook.dp(5), held(notes[i] + 1) ? SynthLook.ACCENT : SynthLook.VOID);
        }
        int hit(float x, float yy) {
            if (locked) { int i = Math.max(0, Math.min(7, (int) (x * 8 / getWidth()))) + (yy < getHeight() / 2f ? 8 : 0); return i < notes.length ? notes[i] : -1; }
            float w = getWidth() / 14f; if (yy < getHeight() * .58f) { int i = Math.round(x / w) - 1; if (i >= 0 && i < 13 && black(i) && Math.abs(x - (i + 1) * w) < w * .36f) return notes[i] + 1; }
            return notes[Math.max(0, Math.min(13, (int) (x / w)))];
        }
        final boolean place = h.store().get(SynthSettings.PLACE, false);
        /** Lower on a key is louder, when the settings say so. */
        float hard(float yy, float even) { if (!place) return even; float row = getHeight() / (locked ? 2f : 1f); return .3f + .7f * Math.max(0, Math.min(1, yy % row / row)); }
        void set(int id, int n, float v) { if (y < 0 || at[id] == n + 1) return; if (at[id] > 0) e.chordOff(y, at[id] - 1, ch[id]); at[id] = n + 1; if (n >= 0) { ch[id] = chordFor(n, y); e.chordOn(y, n, ch[id], v); write(y, n, v, ch[id]); } }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked(), i = m.getActionIndex(), id = m.getPointerId(i);
            if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); if (Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_POINTER); }
            if ((a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) && id < 10) set(id, hit(m.getX(i), m.getY(i)), hard(m.getY(i), .8f));
            else if (a == MotionEvent.ACTION_MOVE) { for (int q = 0; q < m.getPointerCount(); q++) if (m.getPointerId(q) < 10) set(m.getPointerId(q), hit(m.getX(q), m.getY(q)), hard(m.getY(q), .7f)); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) { if (id < 10) set(id, -1, 0); }
            else if (a == MotionEvent.ACTION_CANCEL) for (int q = 0; q < 10; q++) set(q, -1, 0);
            invalidate(); return true;
        }
    }
    /** The desk: for every track its sound, EQ, effects, sends, pan, level, fader, meter, mute, solo and name; then the reverb and the echo. The master stands still beside it. */
    private final class Desk extends Drawn {
        static final int WIDE = 78; private static final int REVERB = -2, ECHOES = -3, OUT = -1;
        private static final int SOUND_ = 0, EQ_ = 1, FX_ = 2, REV_ = 3, ECH_ = 4, PAN_ = 5, FADER = 6, MUTE_ = 7, SOLO_ = 8, NAME_ = 9;
        final boolean end; int at = -9, what = -1; float x0, y0, v0; boolean moved; long last; int lastOf = -9, lastWhat; final int slop = ViewConfiguration.get(c).getScaledTouchSlop(); final double[] co = new double[5]; final float[] hold = new float[SynthSong.MAX + 3]; final android.graphics.Path path = new android.graphics.Path();
        Desk(boolean end) { this.end = end; setContentDescription(end ? "Master channel" : "Mixer, " + s().count + " tracks"); }
        @Override protected void onMeasure(int w, int hh) { setMeasuredDimension(end ? MeasureSpec.getSize(w) : SynthLook.dp(WIDE) * (s().count + 2), MeasureSpec.getSize(hh)); }
        int who(int i) { int n = s().count; return end ? OUT : i < n ? s().order[i] : i == n ? REVERB : ECHOES; }
        float level(int t) { return t == OUT ? e.master() : t == REVERB ? e.level(SynthSong.MAX) : t == ECHOES ? e.level(SynthSong.MAX + 1) : e.level(t); }
        float get(int t, int w) { SynthSong s = s(); if (w == FADER) return (float) Math.sqrt(Math.min(1, (t == OUT ? s.out : t == REVERB ? s.reverbLevel : t == ECHOES ? s.echoLevel : s.gain[t]) / 1.5f)); return s.knob(t, w == REV_ ? SynthSong.ROOM : w == ECH_ ? SynthSong.ECHO : SynthSong.PLACE); }
        void set(int t, int w, float v) { SynthSong s = s(); v = Math.max(0, Math.min(1, v)); if (w == FADER) { float g = v * v * 1.5f; if (Math.abs(g - 1) < .025f) g = 1; if (t == OUT) s.out = g; else if (t == REVERB) s.reverbLevel = g; else if (t == ECHOES) s.echoLevel = g; else s.gain[t] = g; } else { if (w == PAN_ && Math.abs(v - .5f) < .03f) v = .5f; s.knob(t, w == REV_ ? SynthSong.ROOM : w == ECH_ ? SynthSong.ECHO : SynthSong.PLACE, v); } }
        float home(int t, int w) { return w == FADER ? (float) Math.sqrt(1 / 1.5f) : w == PAN_ ? .5f : 0; }
        // from the top: sound 0-30, EQ 34-68, effects 72-100, sends 106-158, pan 162-212, dB 216-234; from the bottom: name 34, mute and solo 34; the fader has the rest
        float f0() { return SynthLook.dp(246); } float f1() { return getHeight() - SynthLook.dp(88); }
        String db(float g) { return g < .0016f ? "-\u221e" : String.format(java.util.Locale.US, "%.1f", 20 * Math.log10(g)); }
        void slot(Canvas k, String s, float x, float w, float a, float b, boolean on, int hue) { box(k, x + SynthLook.dp(4), SynthLook.dp(a), x + w - SynthLook.dp(4), SynthLook.dp(b), SynthLook.dp(7), on ? shade(hue, .45f) : SynthLook.VOID); tx.setTextSize(SynthLook.dp(11)); label(k, fit(s, w - SynthLook.dp(14)), x + w / 2, SynthLook.dp((a + b) / 2), on ? SynthLook.INK : SynthLook.DIM); }
        void dial(Canvas k, float cx, float cy, float rad, float v, boolean middle, int hue) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(SynthLook.dp(2.5f)); p.setStrokeCap(Paint.Cap.ROUND); r.set(cx - rad, cy - rad, cx + rad, cy + rad); p.setColor(SynthLook.LINE); k.drawArc(r, 135, 270, false, p); p.setColor(hue); if (middle) { if (Math.abs(v - .5f) > .01f) k.drawArc(r, 270, 270 * (v - .5f), false, p); } else if (v > .01f) k.drawArc(r, 135, 270 * v, false, p); p.setStyle(Paint.Style.FILL);
            float in = rad - SynthLook.dp(3.5f); p.setShader(new android.graphics.LinearGradient(0, cy - in, 0, cy + in, T.alpha(SynthLook.INK, .55f), SynthLook.RAISED, android.graphics.Shader.TileMode.CLAMP)); p.setAlpha(255); k.drawCircle(cx, cy, in, p); p.setShader(null); double an = Math.toRadians(135 + 270 * v); p.setStrokeWidth(SynthLook.dp(2)); p.setColor(SynthLook.INK); k.drawLine(cx + (float) Math.cos(an) * in * .3f, cy + (float) Math.sin(an) * in * .3f, cx + (float) Math.cos(an) * in * .85f, cy + (float) Math.sin(an) * in * .85f, p);
        }
        @Override protected void onDraw(Canvas k) {
            SynthSong s = s(); float w = end ? getWidth() : SynthLook.dp(WIDE); int n = end ? 1 : s.count + 2; tx.setTextAlign(Paint.Align.CENTER); View up = (View) getParent(); int a0 = end ? 0 : Math.max(0, (int) (up.getScrollX() / w)), z0 = end ? 1 : Math.min(n, (int) ((up.getScrollX() + up.getWidth()) / w) + 1);
            for (int i = a0; i < z0; i++) {
                int t = who(i), hue = t >= 0 ? hue(t) : t == OUT ? SynthLook.ACCENT : 0xFF8F9A5A, hh = getHeight(); float x = i * w, cx = x + w / 2; boolean track = t >= 0, on = !track || s.heard(t); box(k, x + SynthLook.dp(1), 0, x + w - SynthLook.dp(1), hh, SynthLook.dp(10), t == at && moved ? SynthLook.RAISED : SynthLook.CARD);
                slot(k, track ? s.synth(t) ? s.own[t] != null ? "Yours" : SynthPatch.NAMES[s.patch[t]] : s.drum(t) ? s.kitOf[t] >= 0 ? SynthKits.KITS[s.kitOf[t]] : "Song kit" : "Audio" : t == OUT ? "Finish" : "Return", x, w, 4, 30, track, hue);
                SynthSong.Eqs q = track ? s.eqs[t] : s.eq; if (track || t == OUT) { box(k, x + SynthLook.dp(4), SynthLook.dp(34), x + w - SynthLook.dp(4), SynthLook.dp(68), SynthLook.dp(7), SynthLook.VOID); if (q.works()) { path.rewind(); float l = x + SynthLook.dp(7), ww = w - SynthLook.dp(14); for (int d = 0; d <= 20; d++) { double f = 20 * Math.pow(1000, d / 20.0), g = 0; for (int b = 0; b < q.n; b++) { SynthCore.band(q.type[b], q.f[b], q.g[b], q.q[b], co); g += SynthCore.gainAt(co, f); } float yy = SynthLook.dp(51) - (float) Math.max(-15, Math.min(15, g)) * SynthLook.dp(1); if (d == 0) path.moveTo(l, yy); else path.lineTo(l + ww * d / 20, yy); } p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(SynthLook.dp(1.8f)); p.setColor(hue); k.drawPath(path, p); p.setStyle(Paint.Style.FILL); } else { tx.setTextSize(SynthLook.dp(11)); label(k, "EQ", cx, SynthLook.dp(51), SynthLook.DIM); } }
                if (track) {
                    int fx = s.effects(t); slot(k, fx == 0 ? "FX" : fx + " FX on", x, w, 72, 100, fx > 0, 0xFF3E9BEA); float v = get(t, REV_), v2 = get(t, ECH_); dial(k, x + w * .28f, SynthLook.dp(122), SynthLook.dp(13), v, false, 0xFF3E9BEA); dial(k, x + w * .72f, SynthLook.dp(122), SynthLook.dp(13), v2, false, 0xFF3E9BEA); tx.setTextSize(SynthLook.dp(11)); label(k, "Rev", x + w * .28f, SynthLook.dp(146), SynthLook.DIM); label(k, "Echo", x + w * .72f, SynthLook.dp(146), SynthLook.DIM);
                    v = get(t, PAN_); dial(k, cx, SynthLook.dp(180), SynthLook.dp(17), v, true, 0xFF45C06A); int pn = Math.round((v - .5f) * 200); label(k, pn == 0 ? "Center" : pn < 0 ? "L " + -pn : "R " + pn, cx, SynthLook.dp(206), SynthLook.DIM);
                } else { tx.setTextSize(SynthLook.dp(12)); label(k, t == OUT ? "Tap to open" : "From every", cx, SynthLook.dp(t == OUT ? 86 : 110), SynthLook.DIM); if (t != OUT) label(k, t == REVERB ? "Rev knob" : "Echo knob", cx, SynthLook.dp(126), SynthLook.DIM); }
                float g = t == OUT ? s.out : t == REVERB ? s.reverbLevel : t == ECHOES ? s.echoLevel : s.gain[t], lv = level(t), f0 = f0(), f1 = f1(); int hx = t < 0 ? SynthSong.MAX - t - 1 : t; hold[hx] = lv > hold[hx] ? lv : hold[hx] * .985f;
                box(k, x + SynthLook.dp(4), SynthLook.dp(216), cx - SynthLook.dp(1), SynthLook.dp(236), SynthLook.dp(5), SynthLook.VOID); box(k, cx + SynthLook.dp(1), SynthLook.dp(216), x + w - SynthLook.dp(4), SynthLook.dp(236), SynthLook.dp(5), SynthLook.VOID); tx.setTextSize(SynthLook.dp(11)); label(k, db(g), x + w * .27f, SynthLook.dp(226), SynthLook.INK); label(k, hold[hx] < .001f ? "" : db(hold[hx]), x + w * .73f, SynthLook.dp(226), hold[hx] > .95f ? SynthLook.ACCENT : T.GREEN);
                // the fader, its scale, and the meter beside it
                float fx0 = x + w * .3f, mx = x + w * .74f; tx.setTextSize(SynthLook.dp(9)); for (int d : new int[]{0, 6, 12, 24, 48}) { float yy = f1 - (f1 - f0) * (float) Math.sqrt(Math.pow(10, -d / 20.0) / 1.5); p.setColor(SynthLook.LINE); k.drawRect(fx0 - SynthLook.dp(13), yy, fx0 + SynthLook.dp(13), yy + SynthLook.dp(1), p); label(k, "" + d, x + w * .56f, yy, SynthLook.DIM); }
                box(k, fx0 - SynthLook.dp(2), f0, fx0 + SynthLook.dp(2), f1, SynthLook.dp(2), SynthLook.VOID); box(k, mx - SynthLook.dp(5), f0, mx + SynthLook.dp(5), f1, SynthLook.dp(3), SynthLook.VOID); float my = f1 - (f1 - f0) * Math.min(1, (float) Math.sqrt(lv / 1.5f)), m1 = f1 - (f1 - f0) * .58f, m2 = f1 - (f1 - f0) * .77f; if (lv > .001f) { box(k, mx - SynthLook.dp(4), Math.max(my, m1), mx + SynthLook.dp(4), f1, SynthLook.dp(2), T.GREEN); if (my < m1) box(k, mx - SynthLook.dp(4), Math.max(my, m2), mx + SynthLook.dp(4), m1, 0, 0xFFE6C23C); if (my < m2) box(k, mx - SynthLook.dp(4), my, mx + SynthLook.dp(4), m2, SynthLook.dp(2), SynthLook.ACCENT); }
                float fy = f1 - (f1 - f0) * get(t, FADER); p.setShader(new android.graphics.LinearGradient(0, fy - SynthLook.dp(15), 0, fy + SynthLook.dp(15), new int[]{0xFFE8E4E4, 0xFF8B8486, 0xFFD8D3D4}, null, android.graphics.Shader.TileMode.CLAMP)); p.setAlpha(255); r.set(fx0 - SynthLook.dp(13), fy - SynthLook.dp(15), fx0 + SynthLook.dp(13), fy + SynthLook.dp(15)); k.drawRoundRect(r, SynthLook.dp(4), SynthLook.dp(4), p); p.setShader(null); box(k, fx0 - SynthLook.dp(13), fy - SynthLook.dp(1), fx0 + SynthLook.dp(13), fy + SynthLook.dp(1), 0, 0xFF1A1416);
                if (track) for (int b = 0; b < 2; b++) { boolean lit = b == 0 ? s.mute[t] : s.solo[t]; float l = b == 0 ? x + SynthLook.dp(4) : cx + SynthLook.dp(1); box(k, l, hh - SynthLook.dp(70), l + w / 2 - SynthLook.dp(5), hh - SynthLook.dp(40), SynthLook.dp(8), lit ? b == 0 ? SynthLook.ACCENT : shade(0xFFE6C23C, .8f) : SynthLook.RAISED); tx.setTextSize(SynthLook.dp(13)); label(k, b == 0 ? "M" : "S", l + w / 4 - SynthLook.dp(2.5f), hh - SynthLook.dp(55), lit ? SynthLook.INK : SynthLook.DIM); }
                box(k, x + SynthLook.dp(3), hh - SynthLook.dp(34), x + w - SynthLook.dp(3), hh - SynthLook.dp(3), SynthLook.dp(8), shade(hue, on ? .55f : .25f)); tx.setTextSize(SynthLook.dp(12)); label(k, fit(track ? s.name[t] : t == OUT ? "Master" : t == REVERB ? "Reverb" : "Echo", w - SynthLook.dp(12)), cx, hh - SynthLook.dp(18.5f), on ? SynthLook.INK : SynthLook.DIM);
            }
        }
        int zone(int t, float x, float y, float w) { float d = y / SynthLook.dp(1); if (y > getHeight() - SynthLook.dp(37)) return NAME_; if (y > getHeight() - SynthLook.dp(74)) return t < 0 ? -1 : x < w / 2 ? MUTE_ : SOLO_; if (y > SynthLook.dp(236)) return FADER; if (t < 0) return t == OUT && d < 210 ? NAME_ : -1; return d < 32 ? SOUND_ : d < 70 ? EQ_ : d < 103 ? FX_ : d < 156 ? x < w / 2 ? REV_ : ECH_ : d < 214 ? PAN_ : -1; }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int a = m.getActionMasked(); float w = end ? getWidth() : SynthLook.dp(WIDE);
            if (a == MotionEvent.ACTION_DOWN) { int i = (int) (m.getX() / w); if (i < 0 || !end && i >= s().count + 2) return false; at = who(i); x0 = m.getX(); y0 = m.getY(); what = zone(at, x0 - i * w, y0, w); moved = false; if (what >= REV_ && what <= FADER) v0 = get(at, what); return true; }
            boolean turns = what >= REV_ && what <= FADER;
            if (a == MotionEvent.ACTION_MOVE && turns) { float d = y0 - m.getY(); if (!moved && Math.abs(d) > slop && Math.abs(d) > Math.abs(m.getX() - x0)) { moved = true; keep(); y0 = m.getY(); d = 0; getParent().requestDisallowInterceptTouchEvent(true); } if (moved) { set(at, what, v0 + d / (what == FADER ? f1() - f0() : SynthLook.dp(150))); invalidate(); } return true; }
            if (a == MotionEvent.ACTION_CANCEL) { if (moved) changed(); moved = false; what = -1; invalidate(); return true; }
            if (a != MotionEvent.ACTION_UP) return true; boolean was = moved; moved = false; invalidate(); if (was) { changed(); return true; } if (what < 0 || Math.hypot(m.getX() - x0, m.getY() - y0) > slop) return true; final int t = at; T.tick(this);
            if (turns) { if (m.getEventTime() - last < 350 && lastOf == t && lastWhat == what) { keep(); set(t, what, home(t, what)); changed(); last = 0; } else last = m.getEventTime(); lastOf = t; lastWhat = what; return true; }
            if (what == MUTE_) { s().mute[t] = !s().mute[t]; changed(); } else if (what == SOLO_) { s().solo[t] = !s().solo[t]; changed(); } else if (t == OUT) post(() -> { tab = MASTER; fill(); }); else if (t < 0) return true; else { final int p = what == EQ_ || what == FX_ ? EFFECTS : what == SOUND_ ? SOUND : NOTES; post(() -> open(t, p)); } return true;
        }
    }
    private interface Read { float get(); } private interface Put { void set(float v); } private interface Say { String of(float v); }
    private final class Slide extends Drawn {
        final String n; final float lo, hi, def; final Read g; final Put w; final Say say; long last; float x0; boolean on; final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
        Slide(String n, float lo, float hi, float def, Read g, Put w, Say say) { this.n = n; this.lo = lo; this.hi = hi; this.def = def; this.g = g; this.w = w; this.say = say; tx.setTextSize(SynthLook.dp(14)); says(); }
        void says() { setContentDescription(n + " " + say.of(g.get())); }
        float a() { return SynthLook.dp(66); } float b() { return getWidth() - SynthLook.dp(80); }
        @Override protected void onDraw(Canvas k) {
            float cy = getHeight() / 2f, a = a(), b = b(), v = g.get(), f = a + (b - a) * (v - lo) / (hi - lo), z = lo < 0 && hi > 0 ? a + (b - a) * -lo / (hi - lo) : a, q = SynthLook.dp(3);
            label(k, n, 0, cy, SynthLook.INK); box(k, a, cy - q, b, cy + q, q, SynthLook.LINE); box(k, Math.min(f, z), cy - q, Math.max(f, z), cy + q, q, SynthLook.ACCENT); p.setColor(SynthLook.EMBER); k.drawCircle(f, cy, SynthLook.dp(11), p); label(k, say.of(v), b + SynthLook.dp(16), cy, SynthLook.DIM);
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            int t = m.getActionMasked();
            if (t == MotionEvent.ACTION_DOWN) { x0 = m.getX(); on = false; return true; }
            if (t == MotionEvent.ACTION_MOVE) { if (!on && Math.abs(m.getX() - x0) > slop) { on = true; getParent().requestDisallowInterceptTouchEvent(true); } if (on) at(m.getX()); }
            if (t == MotionEvent.ACTION_UP) { if (!on) { if (m.getEventTime() - last < 320) { w.set(def); invalidate(); } else at(m.getX()); last = m.getEventTime(); T.tick(this); } says(); changed(); }
            return true;
        }
        void at(float x) { if (x < a() - SynthLook.dp(16)) return; w.set(lo + (hi - lo) * Math.max(0, Math.min(1, (x - a()) / (b() - a())))); invalidate(); }
    }
}
