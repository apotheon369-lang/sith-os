package com.sith.os;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Voice: tap, talk, and an AI answers out loud. A screen of its own: it listens only while it is open and after a tap. */
final class VoiceSheet extends FrameLayout implements Live {
    private static final int REST = 0, LISTEN = 1, THINK = 2, SPEAK = 3;
    private static final String WHO = "voiceWho", ALOUD = "voiceAloud", ON = "voiceOn", DEEP = "voiceDeep";
    private static final Pattern DO = Pattern.compile("\\[\\[\\s*(open|app|web)\\s*:\\s*([^\\]]{1,300})\\]\\]", Pattern.CASE_INSENSITIVE);
    private static final String[] PARTS = {"synthia", "albums", "star", "kylo", "forge", "terminal", "search", "controls", "notices", "library", "settings", "system", "power", "holocron", "tesseract"};
    private final Context c; private final Host h; private final Orb orb; private final TextView say; private final LinearLayout talk, foot, opts; private final ScrollView scroll; private final EditText type;
    private final List<String[]> past = new ArrayList<>(); private SpeechRecognizer ear; private TextToSpeech mouth; private boolean mouthReady, live; private Ai ai; private int state, turn; private float loud;

    VoiceSheet(Context c, Host h) {
        super(c); this.c = c; this.h = h;
        LinearLayout col = column(); col.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), h.insetBottom() + T.dp(10)); addView(col, new LayoutParams(-1, -1));
        LinearLayout top = row(); top.addView(T.heading(c, "Voice", 26), new LinearLayout.LayoutParams(0, -2, 1)); ImageView x = new ImageView(c); x.setImageDrawable(new Glyph("close", T.INK)); x.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12)); x.setContentDescription("Close"); T.tap(x, h::dismiss); top.addView(x, new LinearLayout.LayoutParams(T.dp(48), T.dp(48))); col.addView(top);
        foot = row(); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(8); col.addView(foot, p);
        scroll = new ScrollView(c); scroll.setVerticalScrollBarEnabled(false); talk = column(); talk.setPadding(0, T.dp(14), 0, T.dp(8)); scroll.addView(talk); col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        orb = new Orb(); T.tap(orb, this::tapped); p = new LinearLayout.LayoutParams(T.dp(190), T.dp(190)); p.gravity = Gravity.CENTER_HORIZONTAL; col.addView(orb, p);
        say = T.text(c, "", 15, T.INK); say.setGravity(Gravity.CENTER); say.setMinHeight(T.dp(44)); say.setLineSpacing(T.dp(2), 1); p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(4); col.addView(say, p);
        opts = row(); p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = T.dp(6); col.addView(opts, p);
        type = new EditText(c); type.setHint("Or type it"); type.setHintTextColor(T.DIM); type.setTextColor(T.INK); type.setTextSize(15); type.setTypeface(T.body()); type.setSingleLine(true); type.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI); type.setBackground(T.round(T.CARD, 24, T.LINE)); type.setPadding(T.dp(18), 0, T.dp(18), 0);
        type.setOnEditorActionListener((v, a, e) -> { String s = type.getText().toString().trim(); if (!s.isEmpty()) { type.setText(""); quiet(); ask(s); } return true; }); p = new LinearLayout.LayoutParams(-1, T.dp(48)); p.topMargin = T.dp(8); col.addView(type, p);
        // the keyboard would cover the last line, as this window draws under the bars
        setOnApplyWindowInsetsListener((v, in) -> { if (Build.VERSION.SDK_INT >= 30) { int k = in.getInsets(android.view.WindowInsets.Type.ime()).bottom; col.setPadding(T.dp(16), h.insetTop() + T.dp(8), T.dp(16), Math.max(h.insetBottom(), k) + T.dp(10)); orb.setVisibility(k > T.dp(120) ? GONE : VISIBLE); } return in; });
        chips(); set(REST, null);
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView chip(String s, boolean on, Runnable r) { TextView t = T.text(c, s, 13, on ? T.INK : T.DIM); t.setGravity(Gravity.CENTER); t.setMaxLines(1); t.setBackground(on ? T.hot(24) : T.round(T.CARD, 24, T.LINE)); t.setSelected(on); T.tap(t, r); return t; }
    private static LinearLayout.LayoutParams part(float w, int left) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, T.dp(48), w); p.leftMargin = T.dp(left); return p; }
    private int who() { return Math.max(0, Math.min(3, h.store().get(WHO, 0))); }
    private void chips() {
        foot.removeAllViews(); for (int i = 0; i < 4; i++) { final int k = i; foot.addView(chip(Ai.NAMES[i], i == who(), () -> { h.store().put(WHO, k); quiet(); chips(); set(REST, null); }), part(i == 1 ? 1.35f : 1, i == 0 ? 0 : 6)); }
        opts.removeAllViews(); boolean a = h.store().get(ALOUD, true), o = h.store().get(ON, false), d = h.store().get(DEEP, true);
        opts.addView(chip(a ? "Speaks" : "Silent", a, () -> { h.store().put(ALOUD, !a); if (a && mouth != null) { mouth.stop(); if (state == SPEAK) set(REST, null); } chips(); }), part(1, 0)); opts.addView(chip("Deep voice", d, () -> { h.store().put(DEEP, !d); chips(); }), part(1.1f, 6)); opts.addView(chip("Keep talking", o, () -> { h.store().put(ON, !o); chips(); }), part(1.2f, 6)); opts.addView(chip("Forget", false, () -> { past.clear(); talk.removeAllViews(); quiet(); set(REST, null); }), part(.9f, 6));
    }
    private void set(int s, String words) { state = s; say.setText(words != null ? words : s == LISTEN ? "Listening" : s == THINK ? Ai.NAMES[who()] + " is thinking. Tap to stop" : s == SPEAK ? "Tap to stop" : Ai.ready(c, who()) ? "Tap and talk" : Ai.NAMES[who()] + " isn't set up yet. Tap to set it up"); orb.setContentDescription(say.getText()); orb.go(); }
    private void bubble(String who, String s, boolean me) {
        LinearLayout b = column(); b.setBackground(me ? T.round(T.RAISED, 20, 0) : T.plate(20)); b.setPadding(T.dp(14), T.dp(10), T.dp(14), T.dp(11)); b.addView(T.text(c, who, 11, me ? T.DIM : T.EMBER)); TextView t = T.text(c, s, 15, T.INK); t.setLineSpacing(T.dp(3), 1); t.setPadding(0, T.dp(4), 0, 0); t.setTextIsSelectable(true); b.addView(t);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.gravity = me ? Gravity.END : Gravity.START; p.bottomMargin = T.dp(8); if (me) p.leftMargin = T.dp(48); else p.rightMargin = T.dp(28); talk.addView(b, p); if (talk.getChildCount() > 40) talk.removeViewAt(0); scroll.post(() -> scroll.smoothScrollTo(0, talk.getHeight()));
    }

    // ---------------------------------------------------------------- the turn: listen, think, speak

    private void tapped() {
        if (state == LISTEN) { if (ear != null) ear.stopListening(); return; }
        if (state != REST) { quiet(); set(REST, null); return; }
        if (!Ai.ready(c, who())) { h.terminal(Ai.NAMES[who()], Ai.SETUP[who()]); return; }
        listen();
    }
    private void listen() {
        if (!live) return;
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { h.activity().requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 80); set(REST, "Allow the microphone, then tap again"); return; }
        if (!SpeechRecognizer.isRecognitionAvailable(c)) { set(REST, "This phone has no speech service. Type below instead"); return; }
        quiet(); final int mine = ++turn; ear = SpeechRecognizer.createSpeechRecognizer(c); ear.setRecognitionListener(new RecognitionListener() {
            private boolean end; private String half = "";
            private void done(String s) { if (end || mine != turn) return; end = true; hush(); if (s == null || s.trim().isEmpty()) set(REST, "I didn't catch that. Tap and try again"); else ask(s.trim()); }
            private String first(Bundle b) { ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); return l == null || l.isEmpty() ? "" : l.get(0); }
            @Override public void onReadyForSpeech(Bundle b) { if (mine == turn) set(LISTEN, null); } @Override public void onBeginningOfSpeech() {} @Override public void onBufferReceived(byte[] b) {} @Override public void onEndOfSpeech() {} @Override public void onEvent(int t, Bundle b) {}
            @Override public void onRmsChanged(float db) { if (mine == turn) loud = Math.max(0, Math.min(1, (db + 2) / 12)); }
            @Override public void onPartialResults(Bundle b) { String s = first(b); if (!s.isEmpty() && mine == turn) { half = s; say.setText(s); } }
            @Override public void onResults(Bundle b) { String s = first(b); done(s.isEmpty() ? half : s); }
            @Override public void onError(int e) {
                if (mine != turn || end) return; if (!half.isEmpty() && e != SpeechRecognizer.ERROR_CLIENT) { done(half); return; } end = true; hush();
                set(REST, e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "Your phone's speech service needs internet. Type below instead" : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "The speech service may not use the microphone" : e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? "The speech service is busy. Try again" : "I didn't catch that. Tap and try again");
            }
        });
        set(LISTEN, "Getting ready");
        try { ear.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName())); } catch (RuntimeException e) { hush(); set(REST, "The speech service didn't start. Type below instead"); }
    }
    private void ask(final String words) {
        if (!Ai.ready(c, who())) { set(REST, null); return; }
        bubble("You", words, true); final int mine = ++turn, w = who(); set(THINK, null); StringBuilder s = new StringBuilder("You are the voice of Sith OS, a crimson Android home screen. You speak with its owner: calm, quick-witted, a little dark, loyal, never cruel. Your answer is read aloud, so use one to three short spoken sentences, no markdown, no lists, no emoji, no code. If you don't know, say so; you can't see the screen, the web or the phone's data.\n"
            + "You can do three things by putting a tag at the very end: [[open:NAME]] opens a part of Sith OS, one of " + String.join(", ", PARTS) + " (synthia is the beat studio, albums is free music, star is Death Star, the file manager, kylo removes built-in apps, forge is themes, controls is quick settings, notices is notifications, library is all apps); [[app:NAME]] opens an installed app by its name; [[web:WORDS]] searches the web in the browser. Use a tag only when asked for that. Time now: " + new java.text.SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.US).format(new java.util.Date()) + ".\n");
        for (int i = Math.max(0, past.size() - 8); i < past.size(); i++) s.append("\nOwner: ").append(past.get(i)[0]).append("\nYou: ").append(past.get(i)[1]); s.append("\nOwner: ").append(words).append("\nYou:");
        ai = Ai.ask(c.getApplicationContext(), w, s.toString(), 180, (out, err) -> post(() -> { if (mine != turn) return; ai = null; answer(words, w, out, err); }));
    }
    private void answer(String words, int w, String out, String err) {
        if (out.isEmpty() || w != Ai.LOCAL && out.length() < 400 && Ai.signIn(out) && (out + err).toLowerCase(Locale.ROOT).contains("run")) { set(REST, Ai.trouble(w, out + " " + err)); return; }
        String act = null, arg = null; Matcher m = DO.matcher(out); if (m.find()) { act = m.group(1).toLowerCase(Locale.ROOT); arg = m.group(2).trim(); } String text = DO.matcher(out).replaceAll("").replaceAll("(?s)<think>.*?</think>", "").replaceAll("[*_`#]+", "").trim(); if (text.isEmpty()) text = "Done."; if (text.length() > 1500) text = text.substring(0, 1500);
        past.add(new String[]{words, text}); bubble(Ai.NAMES[w], text, false); final String a = act, g = arg; final int mine = turn; speak(text, () -> { if (mine != turn) return; if (a != null) { act(a, g); return; } if (h.store().get(ON, false) && live) listen(); else set(REST, null); });
    }
    /** Only these: open a part, open an app, search the web. */
    private void act(String a, String g) {
        set(REST, null); if (!live) return;
        if (a.equals("open")) { for (String p : PARTS) if (p.equalsIgnoreCase(g) && h.activity() instanceof MainActivity) { ((MainActivity) h.activity()).go(p); return; } }
        else if (a.equals("app")) { App best = null; String q = g.toLowerCase(Locale.ROOT); for (App x : h.apps()) { String l = x.label.toLowerCase(Locale.ROOT); if (l.equals(q)) { best = x; break; } if (best == null && (l.startsWith(q) || q.contains(l) && l.length() > 3)) best = x; } if (best != null) { h.launch(best, null); return; } }
        else if (a.equals("web")) { h.start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(g)))); return; }
        set(REST, "I couldn't find " + g);
    }
    private void speak(String s, final Runnable then) {
        if (!h.store().get(ALOUD, true) || mouth == null || !mouthReady) { then.run(); return; }
        set(SPEAK, null); boolean d = h.store().get(DEEP, true); mouth.setPitch(d ? .62f : 1); mouth.setSpeechRate(d ? .96f : 1.04f); final String id = "v" + turn;
        mouth.setOnUtteranceProgressListener(new UtteranceProgressListener() { @Override public void onStart(String u) {} @Override public void onDone(String u) { if (id.equals(u)) post(then); } @Override public void onError(String u) { if (id.equals(u)) post(then); } });
        if (mouth.speak(s, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) then.run();
    }
    private void hush() { loud = 0; if (ear != null) { try { ear.cancel(); ear.destroy(); } catch (RuntimeException ignored) {} ear = null; } }
    /** Stops whatever is going on; late answers are ignored. */
    private void quiet() { turn++; hush(); if (ai != null) { ai.stop(); ai = null; } if (mouth != null) mouth.stop(); }

    @Override public void onShow() { live = true; if (mouth == null) mouth = new TextToSpeech(c.getApplicationContext(), r -> post(() -> { mouthReady = r == TextToSpeech.SUCCESS; })); if (state == REST) set(REST, null); requestApplyInsets(); }
    @Override public void onHide() { live = false; quiet(); state = REST; if (mouth != null) { mouth.shutdown(); mouth = null; mouthReady = false; } }
    @Override public void onApps() {}

    /** A ball of light: still at rest, swelling with your voice, turning while it thinks, pulsing while it speaks. */
    private final class Orb extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private float size = .7f, spin; private long last; private Shader core, glow; private boolean due;
        Orb() { super(c); }
        void go() { if (!due) { due = true; last = 0; postInvalidateOnAnimation(); } }
        @Override protected void onSizeChanged(int w, int hh, int a, int b) { float r = w / 2f; glow = new RadialGradient(r, r, r, new int[]{T.alpha(T.CRIMSON, .55f), T.alpha(T.BLOOD, .35f), 0}, new float[]{.35f, .65f, 1}, Shader.TileMode.CLAMP); core = new LinearGradient(0, r * .4f, 0, r * 1.6f, T.theme.hot, null, Shader.TileMode.CLAMP); }
        @Override protected void onDraw(Canvas k) {
            due = false; long now = android.os.SystemClock.uptimeMillis(); float dt = last == 0 ? 16 : Math.min(50, now - last); last = now; float r = getWidth() / 2f, t = now / 1000f, want = state == LISTEN ? .72f + .28f * loud : state == THINK ? .74f : state == SPEAK ? .8f + .1f * (float) (Math.sin(t * 7) * Math.sin(t * 2.3)) : .7f;
            size += (want - size) * Math.min(1, dt * .014f); if (state == THINK) spin += dt * .2f; p.setShader(glow); k.save(); k.scale(size * 1.18f, size * 1.18f, r, r); k.drawCircle(r, r, r, p); k.restore(); p.setShader(core); k.drawCircle(r, r, r * .5f * size, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(T.dp(2.5f)); p.setStrokeCap(Paint.Cap.ROUND); for (int i = 0; i < 3; i++) { float q = r * (.6f + .11f * i) * size; p.setColor(T.alpha(T.EMBER, state == REST ? .3f - .08f * i : .85f - .22f * i)); k.drawArc(r - q, r - q, r + q, r + q, spin * (i % 2 == 0 ? 1 : -1.4f) + i * 70, state == THINK ? 80 : state == REST ? 300 : 240 + 60 * loud, false, p); } p.setStyle(Paint.Style.FILL);
            if (state != REST && live || Math.abs(want - size) > .004f) go0();
        }
        private void go0() { due = true; postInvalidateOnAnimation(); }
    }
}
