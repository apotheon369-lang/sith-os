package com.sith.os;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Synthia's settings: Look, Sound, Play, Files and Lab. It is a page of the studio, so the frame around it shows every
 * change at once and the music plays on.
 */
final class SynthSettings {
    static final String ULTRA = "synthiaUltra", VOICES = "synthiaVoices", VOLUME = "synthiaMonitor", MONO = "synthiaMono", SMALL = "synthiaSmallSpeaker", CLICK = "synthiaClick", CLICK_VOL = "synthiaClickVolume", CLICK_KIND = "synthiaClickKind", COUNT = "synthiaCountIn", COUNT_BARS = "synthiaCountBars",
            SNAP = "synthiaSnap", AWAKE = "synthiaAwake", UNDO = "synthiaUndo", PLACE = "synthiaKeyPlace", BITS = "synthiaBits", NORMAL = "synthiaNormal", TAIL = "synthiaTail", BEST = "synthiaExportUltra", BUFFERS = "synthiaBuffers", AUTO = "synthiaAuto", TUNING = "synthiaTuning";
    private static final String[] PARTS = {"Look", "Sound", "Play", "Files", "Lab"}, ICONS = {"palette", "speaker", "hand", "folder", "bolt"};

    /** Gives the engine what is saved. */
    static void apply(Store s, SynthEngine e) {
        e.quality(s.get(ULTRA, false), s.get(VOICES, 24)); e.ears(s.get(VOLUME, 100) / 100f, s.get(MONO, false), s.get(SMALL, false)); e.click(s.get(CLICK_KIND, 0));
    }
    static int countIn(Store s) { return s.get(COUNT_BARS, s.get(COUNT, true) ? 1 : 0); }
    static SynthEngine.Out out(Store s) { SynthEngine.Out o = new SynthEngine.Out(); o.bits = s.get(BITS, 16); o.normal = s.get(NORMAL, false); o.tail = s.get(TAIL, 3); o.ultra = s.get(BEST, false) || s.get(ULTRA, false); return o; }

    private final Context c; private final SynthiaSheet sheet; private final Host h; private final SynthEngine e; private final Store st;
    private int part; private final int[] at = new int[PARTS.length]; private ScrollView scroll; private Graph graph; private TextView stat, delay; private int beat;
    SynthSettings(Context c, SynthiaSheet sheet, Host h, SynthEngine e) { this.c = c; this.sheet = sheet; this.h = h; this.e = e; st = h.store(); }

    /** True while numbers on the page move by themselves. */
    boolean alive() { return graph != null || delay != null; }
    void tick() {
        if (graph != null) graph.add(e.load()); if (++beat % 15 != 0) return;
        if (delay != null) delay.setText(sheet.now()); if (stat != null) stat.setText(stats());
    }

    void into(LinearLayout l) {
        graph = null; stat = delay = null;
        LinearLayout top = sheet.row(); top.addView(SynthLook.heading(c, "Settings", 18), new LinearLayout.LayoutParams(0, -2, 1)); LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, SynthLook.dp(38)); top.addView(sheet.chip("Done", true, sheet::settings), dp); l.addView(top);
        LinearLayout r = sheet.row(); for (int i = 0; i < PARTS.length; i++) {
            final int k = i; boolean on = i == part; int hue = SynthLook.accent(i); TextView t = sheet.chip(PARTS[i], () -> { part = k; sheet.fill(); }); t.setBackground(on ? SynthLook.tint(hue, 16) : SynthLook.chip(16)); t.setSelected(on); t.setPadding(0, SynthLook.dp(6), 0, SynthLook.dp(4)); t.setTextSize(SynthLook.sp(12));
            SynthIcon g = new SynthIcon(ICONS[i], on ? SynthLook.INK : hue); int z = SynthLook.dp(20); g.setBounds(0, 0, z, z); t.setCompoundDrawables(null, g, null, null); t.setCompoundDrawablePadding(SynthLook.dp(2)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, SynthLook.dp(54), 1); p.leftMargin = SynthLook.dp(i == 0 ? 0 : 5); r.addView(t, p);
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.topMargin = SynthLook.dp(8); l.addView(r, rp);
        LinearLayout page = sheet.column(); scroll = new ScrollView(c); scroll.setVerticalScrollBarEnabled(false); scroll.addView(page, new FrameLayout.LayoutParams(-1, -2)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.topMargin = SynthLook.dp(8); l.addView(scroll, p);
        switch (part) { case 0: look(page); break; case 1: sound(page); break; case 2: play(page); break; case 3: files(page); break; default: lab(page); }
        final int down = at[part], mine = part; final ScrollView sc = scroll; sc.post(() -> { sc.scrollTo(0, down); sc.setOnScrollChangeListener((v, x, y, ox, oy) -> at[mine] = y); }); if (alive()) sheet.tick();
    }

    // ---------------------------------------------------------------- the five parts

    private void look(LinearLayout l) {
        LinearLayout a = card(l, "Colors", "A color for each part: Tracks, Beat, Play, Mixer and Master.");
        choose(a, SynthLook.SET_NAMES, SynthLook.set, 2, 50, i -> look(SynthLook.ACCENTS, i), (t, i) -> under(t, new Dots(SynthLook.accents(i))));
        a = card(l, "Background", null);
        choose(a, SynthLook.BACK_NAMES, SynthLook.backdrop, 3, 42, i -> look(SynthLook.BACKDROP, i), (t, i) -> { if (i != SynthLook.backdrop) t.setBackground(SynthLook.round(SynthLook.backdrop(i), 14, SynthLook.LINE)); });
        say(a, "Contrast"); choose(a, new String[]{"Soft", "Strong", "Maximum"}, SynthLook.contrast, 3, 38, i -> look(SynthLook.CONTRAST, i), null);
        a = card(l, "Lettering", null);
        choose(a, SynthLook.FONTS, SynthLook.font, 3, 42, i -> look(SynthLook.FONT, i), (t, i) -> { android.graphics.Typeface f = SynthLook.base(c, i); t.setTypeface(SynthLook.bold ? android.graphics.Typeface.create(f, android.graphics.Typeface.BOLD) : f); });
        a.addView(new Bar("Text size", 80, 140, 100, 5, Math.round(SynthLook.text * 100), v -> v + "%", null, v -> look(SynthLook.TEXT, v)), tall());
        a.addView(new Bar("Size of everything", 60, 140, 82, 2, Math.round(SynthLook.scale * 100), v -> v + "%", null, v -> look(SynthLook.SCALE, v)), tall());
        flip(a, "Thick letters", null, SynthLook.bold, on -> { st.put(SynthLook.BOLD, on); sheet.relook(); });
        a = card(l, "Surfaces", null);
        a.addView(new Bar("Glass", 0, 100, 70, 5, Math.round(SynthLook.glass * 100), v -> v == 0 ? "Off" : v + "%", null, v -> look(SynthLook.GLASS, v)), tall());
        a.addView(new Bar("Round corners", 0, 130, 100, 10, Math.round(SynthLook.corner * 100), v -> v == 0 ? "Square" : v + "%", null, v -> look(SynthLook.CORNER, v)), tall());
        a = card(l, "Space and movement", null);
        flip(a, "Explain each page", "The small help lines. Off gives the page more room.", SynthLook.hints, on -> { st.put(SynthLook.HINTS, on); sheet.relook(); });
        flip(a, "Sliding panels", null, SynthLook.motion, on -> { st.put(SynthLook.MOTION, on); sheet.relook(); });
        flip(a, "Save battery", "Draws moving pictures half as often. The sound stays the same.", SynthLook.half, on -> { st.put(SynthLook.HALF, on); sheet.relook(); });
    }
    private void look(String key, int v) { st.put(key, v); sheet.relook(); }

    private void sound(LinearLayout l) {
        LinearLayout a = card(l, "Sound quality", null); boolean ultra = st.get(ULTRA, false);
        choose(a, new String[]{"Standard", "Ultra"}, ultra ? 1 : 0, 2, 42, i -> { st.put(ULTRA, i == 1); set(); }, null);
        note(a, "Ultra runs the synths at 96 kHz inside, so bright, folded and driven sounds stay clean. It needs about twice the power.");
        a.addView(new Bar("Notes at once", 8, SynthCore.VOICES, 24, 4, st.get(VOICES, 24), v -> "" + v, null, v -> { st.put(VOICES, v); apply(st, e); }), tall());
        a = card(l, "This song's drums", null); flip(a, "Raw drum kits", "Takes the built-in reverb out of the older kits. New songs start raw. Yours stays as you made it until you turn this on.", sheet.s().dry, sheet::dry);
        a = card(l, "What you hear", "Only for your ears. Exports are not changed.");
        a.addView(new Bar("Synthia's volume", 0, 100, 100, 1, st.get(VOLUME, 100), v -> v + "%", v -> e.ears(v / 100f, st.get(MONO, false), st.get(SMALL, false)), v -> { st.put(VOLUME, v); apply(st, e); }), tall());
        flip(a, "Phone speaker bass", "Adds overtones, so you can follow an 808 on a small speaker.", st.get(SMALL, false), on -> { st.put(SMALL, on); set(); });
        flip(a, "Check in mono", "How a club or one speaker plays it. Sounds that vanish are too wide.", st.get(MONO, false), on -> { st.put(MONO, on); set(); });
        a = card(l, "Tuning", "The A above middle C."); final int[] hz = {432, 440, 444}; int on = -1; String[] n = new String[3]; for (int i = 0; i < 3; i++) { n[i] = hz[i] + " Hz"; if (Math.abs(e.tuning() - hz[i]) < .05f) on = i; }
        choose(a, n, on, 3, 40, i -> { sheet.tune(hz[i]); sheet.fill(); }, null);
        a.addView(new Bar("Fine", 4150, 4660, 4320, 1, Math.round(e.tuning() * 10), v -> v / 10f + " Hz", null, v -> { sheet.tune(v / 10f); sheet.fill(); }), tall());
        a = card(l, "Delay and crackles", null); delay = SynthLook.text(c, sheet.now(), 13, SynthLook.EMBER); delay.setLineSpacing(SynthLook.dp(3), 1); a.addView(delay);
        a.addView(new Bar("Buffer", 1, 8, 2, 1, e.buffers(), v -> v + " of 8", null, v -> { e.buffers(v); st.put(BUFFERS, v); }), tall());
        note(a, "Lower reacts faster, higher stops crackles. Bluetooth adds a long delay no app can remove.");
        flip(a, "Raise it by itself", "When the sound crackles.", st.get(AUTO, true), x -> { st.put(AUTO, x); sheet.fill(); });
        a = card(l, "Effects", null); a.addView(sheet.ichip("fx", "Effects on all tracks at once", false, sheet::everywhere), SynthiaSheet.wide(0));
    }
    private void set() { apply(st, e); sheet.fill(); }

    private void play(LinearLayout l) {
        LinearLayout a = card(l, "Metronome", null);
        flip(a, "Click along", null, e.metronome(), on -> { st.put(CLICK, on); e.metronome(on, st.get(CLICK_VOL, 50) / 100f); sheet.head(); sheet.fill(); });
        choose(a, new String[]{"Click", "Wood", "Cowbell", "Hat"}, st.get(CLICK_KIND, 0), 4, 38, i -> { st.put(CLICK_KIND, i); set(); }, null);
        a.addView(new Bar("Loudness", 0, 100, 50, 1, st.get(CLICK_VOL, 50), v -> v + "%", v -> e.metronome(e.metronome(), v / 100f), v -> { st.put(CLICK_VOL, v); e.metronome(e.metronome(), v / 100f); }), tall());
        a = card(l, "Recording", null); say(a, "Count-in"); final int[] bars = {0, 1, 2}; int now = countIn(st);
        choose(a, new String[]{"Off", "1 bar", "2 bars"}, now, 3, 38, i -> { st.put(COUNT_BARS, bars[i]); sheet.fill(); }, null);
        final int[] snap = {1, 2, 4}; int s = st.get(SNAP, 1); say(a, "Snap what you play to"); choose(a, new String[]{"1/16", "1/8", "1/4"}, s == 4 ? 2 : s == 2 ? 1 : 0, 3, 38, i -> { st.put(SNAP, snap[i]); sheet.fill(); }, null);
        a = card(l, "Touch", null);
        flip(a, "Loudness by touch", "On the Play keyboard, lower on a key is louder. Off plays every note alike.", st.get(PLACE, false), on -> { st.put(PLACE, on); sheet.fill(); });
        flip(a, "Vibrate", "A light tick on buttons and steps.", SynthLook.haptic, on -> { st.put(SynthLook.HAPTIC, on); sheet.relook(); });
        flip(a, "Keep the screen on", "Also while nothing plays.", st.get(AWAKE, false), on -> { st.put(AWAKE, on); sheet.head(); sheet.fill(); });
        a = card(l, "Undo", null); final int[] u = {12, 30, 60}; int d = st.get(UNDO, 12); choose(a, new String[]{"12 steps", "30 steps", "60 steps"}, d == 60 ? 2 : d == 30 ? 1 : 0, 3, 38, i -> { st.put(UNDO, u[i]); sheet.fill(); }, null);
    }

    private void files(LinearLayout l) {
        LinearLayout a = card(l, "Backups", SynthVault.outside(c) ? "Every song, sound, kit and clip, in Music/Synthia/Backups. They stay even if the app is removed." : "Allow access to all files in Death Star to keep these outside the app. Until then, removing the app removes them too.");
        java.util.List<java.io.File> safe = SynthVault.list(c); String last = safe.isEmpty() ? "" : safe.get(0).getName(); note(a, safe.isEmpty() ? "No backup yet." : safe.size() + (safe.size() == 1 ? " backup" : " backups") + ". Last: " + last.substring(8, last.length() - 4).replace('.', ':'));
        LinearLayout r = sheet.row(); r.addView(sheet.ichip("save", "Back up now", true, sheet::backup), SynthiaSheet.part(1, 0)); r.addView(sheet.ichip("undo", "Restore", false, sheet::restore), SynthiaSheet.part(1, 8)); a.addView(r, SynthiaSheet.wide(10)); note(a, "Synthia also makes them by itself: before an update, before another song opens, and as you work.");
        a = card(l, "Export", "Stereo WAV at 48 kHz, in Music/Synthia."); final int[] b = {16, 24, 32}; int now = st.get(BITS, 16);
        choose(a, new String[]{"16-bit", "24-bit", "32-bit float"}, now == 32 ? 2 : now == 24 ? 1 : 0, 3, 40, i -> { st.put(BITS, b[i]); sheet.fill(); }, null);
        note(a, "16 plays everywhere. 24 is for mixing in other studio apps. 32 float keeps every detail.");
        flip(a, "Export in Ultra", "Cleaner synths in the file, even when you play in Standard.", out(st).ultra, on -> { if (!on && st.get(ULTRA, false)) h.toast("Sound quality is set to Ultra, so exports are too"); st.put(BEST, on); sheet.fill(); });
        flip(a, "Lift to full level", "The loudest moment lands at -1 dB. Takes twice as long.", st.get(NORMAL, false), on -> { st.put(NORMAL, on); sheet.fill(); });
        a.addView(new Bar("Time for echoes to fade", 1, 10, 3, 1, st.get(TAIL, 3), v -> v + " s", null, v -> st.put(TAIL, v)), tall());
        r = sheet.row(); r.addView(sheet.ichip("save", "Export", true, () -> sheet.touch(false)), SynthiaSheet.part(1, 0)); r.addView(sheet.ichip("share", "Share", false, () -> sheet.touch(true)), SynthiaSheet.part(1, 8)); a.addView(r, SynthiaSheet.wide(10));
        a = card(l, "Stems", "Every track that sounds as its own file, without the master's effects. They line up when you drop them into another studio app."); a.addView(sheet.ichip("tracks", "Export stems", true, () -> sheet.export(false, true)), SynthiaSheet.wide(2));
        a = card(l, "Song as text", "Copy this song and paste it on another phone, or look inside it."); r = sheet.row(); r.addView(sheet.ichip("copy", "Copy", false, this::copySong), SynthiaSheet.part(1, 0)); r.addView(sheet.ichip("edit", "Paste", false, this::pasteSong), SynthiaSheet.part(1, 8)); a.addView(r, SynthiaSheet.wide(2));
    }

    private void lab(LinearLayout l) {
        LinearLayout a = card(l, "Engine, live", null); graph = new Graph(); a.addView(graph, new LinearLayout.LayoutParams(-1, SynthLook.dp(110)));
        stat = SynthLook.text(c, stats(), 13, SynthLook.INK); if (T.mono() != null) stat.setTypeface(T.mono()); stat.setLineSpacing(SynthLook.dp(5), 1); stat.setPadding(0, SynthLook.dp(10), 0, SynthLook.dp(2)); a.addView(stat);
        note(a, "The line is how much of its time the sound thread needs. Near the top it starts to crackle."); a.addView(sheet.ichip("copy", "Copy this report", false, () -> { clip("Synthia report", "Synthia engine\n" + stats()); h.toast("Report copied"); }), SynthiaSheet.wide(8));
        a = card(l, "Start over", "Your songs, sounds and kits stay."); a.addView(sheet.ichip("undo", "Reset all settings", false, () -> sheet.pick("Reset all settings?", new String[]{"Keep them", "Reset"}, -1, 2, i -> { if (i == 1) reset(); })), SynthiaSheet.wide(2));
    }
    private String stats() {
        SynthSong s = sheet.s(); int notes = e.voices(); return "Load      " + Math.round(e.load() * 100) + "%\nNotes     " + notes + " of " + st.get(VOICES, 24) + "\nTracks    " + s.count + " of " + SynthSong.MAX + "\nInside    " + (st.get(ULTRA, false) ? "96" : "48") + " kHz, 32-bit float\nBurst     " + e.burst() + " frames x " + e.buffers() + "\nDelay     " + (e.latencyMs() < 0 ? "play to measure" : Math.round(e.latencyMs()) + " ms") + "\nDropouts  " + e.dropouts();
    }
    private void reset() {
        for (String k : new String[]{ULTRA, MONO, SMALL, AWAKE, PLACE, NORMAL, BEST, CLICK, SynthLook.HALF}) st.put(k, false); for (String k : new String[]{AUTO, COUNT, SynthLook.BOLD, SynthLook.MOTION, SynthLook.HINTS, SynthLook.HAPTIC}) st.put(k, true);
        for (String k : new String[]{CLICK_KIND, SynthLook.FONT}) st.put(k, 0); st.put(SynthLook.ACCENTS, 1); st.put(SynthLook.BACKDROP, 1);
        st.put(VOICES, 24); st.put(VOLUME, 100); st.put(CLICK_VOL, 50); st.put(COUNT_BARS, 1); st.put(SNAP, 1); st.put(UNDO, 12); st.put(BITS, 16); st.put(TAIL, 3); st.put(BUFFERS, 2); st.put(SynthLook.SCALE, 82); st.put(SynthLook.TEXT, 100); st.put(SynthLook.GLASS, 70); st.put(SynthLook.CONTRAST, 1); st.put(SynthLook.CORNER, 100);
        e.buffers(2); e.metronome(false, .5f); sheet.tune(432); apply(st, e); sheet.relook(); h.toast("Settings are as they came");
    }
    private void clip(String what, String text) { ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE); if (m != null) m.setPrimaryClip(ClipData.newPlainText(what, text)); }
    private void copySong() { String t = sheet.s().toJson().toString(); if (t.length() > 250000) { h.toast("This song is too big for the clipboard"); return; } clip("Synthia song", t); h.toast("Song copied. Sounds you loaded from files are not in it"); }
    private void pasteSong() {
        ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE); ClipData d = m == null ? null : m.getPrimaryClip(); CharSequence t = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(c);
        h.toast(t != null && sheet.paste(t.toString()) ? "Song pasted. Undo brings yours back" : "There is no Synthia song on the clipboard");
    }

    // ---------------------------------------------------------------- pieces

    private LinearLayout card(LinearLayout l, String title, String sub) {
        LinearLayout a = sheet.column(); a.setBackground(SynthLook.plate(20)); int q = SynthLook.dp(14); a.setPadding(q, SynthLook.dp(12), q, q); TextView t = SynthLook.heading(c, title, 16); t.setTextColor(SynthLook.EMBER); t.setPadding(0, 0, 0, SynthLook.dp(8)); a.addView(t); if (sub != null) { TextView n = SynthLook.text(c, sub, 12.5f, SynthLook.DIM); n.setLineSpacing(SynthLook.dp(2), 1); n.setPadding(0, 0, 0, SynthLook.dp(8)); a.addView(n); }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = SynthLook.dp(8); l.addView(a, p); return a;
    }
    private void say(LinearLayout l, String t) { TextView v = SynthLook.text(c, t, 13.5f, SynthLook.INK); v.setPadding(0, SynthLook.dp(10), 0, SynthLook.dp(6)); l.addView(v); }
    private void note(LinearLayout l, String t) { TextView v = SynthLook.text(c, t, 12.5f, SynthLook.DIM); v.setLineSpacing(SynthLook.dp(2), 1); v.setPadding(0, SynthLook.dp(8), 0, 0); l.addView(v); }
    private static LinearLayout.LayoutParams tall() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, SynthLook.dp(54)); p.topMargin = SynthLook.dp(6); return p; }
    private interface Dress { void up(TextView t, int i); }
    private void choose(LinearLayout l, String[] n, int on, int cols, int high, SynthiaSheet.Pick done, Dress dress) {
        LinearLayout r = null; for (int i = 0; i < n.length; i++) {
            final int k = i; if (i % cols == 0) { r = sheet.row(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, SynthLook.dp(high)); p.topMargin = SynthLook.dp(i == 0 ? 0 : 6); l.addView(r, p); }
            TextView t = sheet.chip(n[i], i == on, () -> done.at(k)); t.setPadding(SynthLook.dp(4), 0, SynthLook.dp(4), 0); if (dress != null) dress.up(t, i); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.leftMargin = SynthLook.dp(i % cols == 0 ? 0 : 6); r.addView(t, p);
        }
        for (int i = n.length; i % cols != 0; i++) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.leftMargin = SynthLook.dp(6); r.addView(new View(c), p); }
    }
    private static void under(TextView t, Dots d) { d.setBounds(0, 0, SynthLook.dp(86), SynthLook.dp(12)); t.setCompoundDrawables(null, d, null, null); t.setCompoundDrawablePadding(SynthLook.dp(3)); t.setPadding(0, SynthLook.dp(8), 0, SynthLook.dp(5)); }
    private interface Flip { void to(boolean on); }
    /** A line with a switch at its end; all of it can be tapped. */
    private void flip(LinearLayout l, String title, String sub, final boolean on, final Flip f) {
        LinearLayout r = sheet.row(), w = sheet.column(); w.addView(SynthLook.text(c, title, 14, SynthLook.INK)); if (sub != null) { TextView n = SynthLook.text(c, sub, 12, SynthLook.DIM); n.setPadding(0, SynthLook.dp(3), 0, 0); w.addView(n); }
        r.addView(w, new LinearLayout.LayoutParams(0, -2, 1)); LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(SynthLook.dp(46), SynthLook.dp(26)); sp.leftMargin = SynthLook.dp(12); r.addView(new Switch(on), sp); r.setPadding(0, SynthLook.dp(6), 0, SynthLook.dp(6)); r.setMinimumHeight(SynthLook.dp(48)); r.setContentDescription(title + (on ? ", on" : ", off")); r.setHapticFeedbackEnabled(SynthLook.haptic); T.tap(r, () -> f.to(!on)); l.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }
    private final class Switch extends View {
        private final boolean on; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Switch(boolean on) { super(c); this.on = on; }
        @Override protected void onDraw(Canvas k) { float w = getWidth(), q = getHeight(), r = q / 2, g = SynthLook.dp(3); p.setColor(on ? SynthLook.ACCENT : SynthLook.LINE); k.drawRoundRect(0, 0, w, q, r, r, p); p.setColor(on ? SynthLook.on(SynthLook.ACCENT) : SynthLook.DIM); k.drawCircle(on ? w - r : r, r, r - g, p); }
    }
    /** Five small colours in a row. */
    private static final class Dots extends Drawable {
        private final int[] of; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Dots(int[] of) { this.of = of; }
        @Override public void draw(Canvas k) { android.graphics.Rect b = getBounds(); float r = b.height() / 2f, w = b.width() / (float) of.length; for (int i = 0; i < of.length; i++) { float x = b.left + (i + .5f) * w, y = b.exactCenterY(); p.setColor(0xFF05060B); k.drawCircle(x, y, r, p); p.setColor(of[i]); k.drawCircle(x, y, r * .78f, p); } }
        @Override public void setAlpha(int a) {} @Override public void setColorFilter(ColorFilter f) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
    private interface Word { String of(int v); } private interface Put { void to(int v); }
    /** A name and its value above a track to drag. while is told all along, done once the finger lifts. Double tap goes back to how it came. */
    private final class Bar extends View {
        final String n; final int lo, hi, home, step; final Word word; final Put along, done; int v, from; float x0, y0; boolean on; long last; final int slop = ViewConfiguration.get(c).getScaledTouchSlop(); final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tx = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bar(String n, int lo, int hi, int home, int step, int v, Word word, Put along, Put done) { super(c); this.n = n; this.lo = lo; this.hi = hi; this.home = home; this.step = step; this.v = Math.max(lo, Math.min(hi, v)); this.word = word; this.along = along; this.done = done; tx.setTypeface(SynthLook.body()); tx.setTextSize(SynthLook.dp(14) * SynthLook.text); setHapticFeedbackEnabled(SynthLook.haptic); says(); }
        void says() { setContentDescription(n + " " + word.of(v)); }
        float a() { return SynthLook.dp(11); } float b() { return getWidth() - SynthLook.dp(11); }
        @Override protected void onDraw(Canvas k) {
            float base = -tx.ascent(), cy = getHeight() - SynthLook.dp(16), a = a(), b = b(), f = a + (b - a) * (v - lo) / (hi - lo), q = SynthLook.dp(3); tx.setColor(SynthLook.INK); k.drawText(n, 0, base, tx); String w = word.of(v); tx.setColor(SynthLook.EMBER); k.drawText(w, getWidth() - tx.measureText(w), base, tx);
            p.setColor(SynthLook.LINE); k.drawRoundRect(a, cy - q, b, cy + q, q, q, p); p.setColor(SynthLook.ACCENT); k.drawRoundRect(a, cy - q, f, cy + q, q, q, p); float h0 = a + (b - a) * (home - lo) / (hi - lo); p.setColor(SynthLook.DIM); k.drawCircle(h0, cy + SynthLook.dp(11), SynthLook.dp(1.5f), p); p.setColor(on ? SynthLook.INK : SynthLook.EMBER); k.drawCircle(f, cy, SynthLook.dp(on ? 11 : 9), p);
        }
        @Override public boolean onTouchEvent(MotionEvent m) {
            switch (m.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = m.getX(); y0 = m.getY(); from = v; on = false; return true;
                case MotionEvent.ACTION_MOVE: if (!on && Math.abs(m.getX() - x0) > slop && Math.abs(m.getX() - x0) > Math.abs(m.getY() - y0)) { on = true; getParent().requestDisallowInterceptTouchEvent(true); } if (on) at(m.getX()); return true;
                case MotionEvent.ACTION_CANCEL: if (v != from) { v = from; if (along != null) along.to(v); } on = false; invalidate(); return true;
                case MotionEvent.ACTION_UP: {
                    boolean moved = on; on = false; if (!moved) { if (Math.abs(m.getY() - y0) > slop) return true; if (lastBar.equals(n) && m.getEventTime() - lastTap < 350) { v = home; if (along != null) along.to(v); } else at(m.getX()); lastBar = n; lastTap = m.getEventTime(); T.tick(this); }
                    says(); invalidate(); if (v != from) done.to(v); return true;
                }
                default: return true;
            }
        }
        void at(float x) { int was = v, t = lo + Math.round((hi - lo) * Math.max(0, Math.min(1, (x - a()) / (b() - a()))) / step) * step; v = Math.min(hi, t); if (Math.abs(v - home) * 2 < step) v = home; if (v != was && along != null) along.to(v); invalidate(); }
    }
    /** Remembered here, because a change of the look builds every bar again between the two taps. */
    private String lastBar = ""; private long lastTap;
    /** The load of the last seconds, as a line that fills up. */
    private final class Graph extends View {
        final float[] v = new float[120]; int w; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); final android.graphics.Path path = new android.graphics.Path();
        Graph() { super(c); setContentDescription("Load of the sound engine"); }
        void add(float x) { v[w] = x; w = (w + 1) % v.length; invalidate(); }
        @Override protected void onDraw(Canvas k) {
            float W = getWidth(), H = getHeight(), r = SynthLook.dp(12) * SynthLook.corner; p.setStyle(Paint.Style.FILL); p.setColor(SynthLook.VOID); k.drawRoundRect(0, 0, W, H, r, r, p); p.setColor(SynthLook.LINE); for (int i = 1; i < 4; i++) k.drawRect(0, H * i / 4, W, H * i / 4 + 1, p);
            path.rewind(); path.moveTo(0, H); float top = H - SynthLook.dp(4); for (int i = 0; i < v.length; i++) path.lineTo(W * i / (v.length - 1), H - 1 - top * Math.min(1, v[(w + i) % v.length])); path.lineTo(W, H); path.close(); float now = v[(w + v.length - 1) % v.length]; int col = now > .8f ? 0xFFFF3B3B : now > .5f ? 0xFFFFC21F : SynthLook.ACCENT;
            k.save(); k.clipRect(0, 0, W, H); p.setColor(T.alpha(col, .3f)); k.drawPath(path, p); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(SynthLook.dp(2)); p.setColor(col); k.drawPath(path, p); k.restore();
        }
    }
}
