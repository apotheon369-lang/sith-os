# Sith OS
A native Android launcher (package com.sith.os): iOS calm and motion, evil dark crimson 3D look, with a real Linux terminal. Phone: Galaxy A16, Android 16, 384x832 dp, 3.4 GB RAM, 90 Hz.
## How to work
- You are one of 20 agents. Create ONLY the file(s) your task names. Never edit another file. Others write the other classes now, so they may not exist yet: use only the signatures below.
- NEVER run a shell command: this run can't approve one, and trying ends it with nothing saved. Only use file view, search and edit tools. The commander compiles and tests.
- Read app/java/com/sith/os/{T,App,Host,Live,Store}.java first. Then write your whole file. Then reread it as a strict reviewer and fix it. Finish with at most 5 lines: what you made, what you are unsure about.
## Code rules
- Java 8 source, android.jar API 34, minSdk 26, targetSdk 34. No AndroidX, no Kotlin, no third-party libraries, no XML resources, no R class: every view is built in code. Lambdas are fine. Package-private classes, package com.sith.os.
- Check every Android call exists in API 34, and guard calls newer than 26 with Build.VERSION.SDK_INT.
- The app is not a system app and has no root. Anything that needs a permission must fail softly: catch SecurityException, show a calm state with a button that opens the right settings page.
- Main thread only for views; disk, icons and sockets off it. No leaks: undo in onHide() what onShow() started.
## Look and motion
- Only T's colors. Crimson marks active or tappable things. Cards radius 26, controls 18, pills round, T.plate() for raised surfaces, T.hot() for the active one. Depth comes from light at the top edge and dark at the bottom.
- T.heading (Orbitron) only for titles of 20 sp and up and the clock; T.text for everything else. Body 14, captions 12, never below 11. Sentence case. T.rune() for one short decorative word at most, next to plain text with the same meaning.
- 8 dp rhythm, 16 dp sides, touch targets at least 48 dp, main actions low for one hand. Every icon-only button has a contentDescription.
- Motion 180-320 ms with T.OUT, only transform and alpha, only in answer to touch. Nothing loops while idle. No blur, no allocation in onDraw, no requestLayout while dragging.
## Classes (constructor is always (Context c, Host h) unless shown)
- HomePager extends FrameLayout implements Live: pages of app icons, 4 columns x 5 rows. void goHome(); boolean editing(); void stopEditing(); void addApp(String key)
- Dock extends LinearLayout implements Live: 4 fixed apps
- FolderView extends FrameLayout(Context c, Host h, String name, java.util.List<String> keys, FolderView.Changed cb); interface Changed { void changed(String name, java.util.List<String> keys); }
- AppLibrary extends FrameLayout implements Live
- SearchSheet extends FrameLayout implements Live
- ControlCenter extends FrameLayout implements Live
- Toggles(Context c, Host h): plain class. static final String[] ALL; String name(String id); boolean on(String id); String state(String id); void toggle(String id); void details(String id); int volume(); void volume(int percent); int brightness(); void brightness(int percent); void watch(Runnable changed); void unwatch(); ids: torch wifi bluetooth data airplane sound dnd rotate location battery
- Glyph extends android.graphics.drawable.Drawable(String id, int color): line icons drawn as Paths on a 24 unit grid for the toggle ids plus: search gear close back plus minus play pause next previous trash info pin edit folder terminal moon sun bell chevron check keyboard copy paste calendar bolt grid share
- NoticeCenter extends FrameLayout implements Live; NoticeService extends NotificationListenerService with static NoticeService live(); static void watch(Runnable r); static void unwatch(Runnable r); static int count(String pkg)
- MediaCard extends FrameLayout implements Live
- ClockWidget extends FrameLayout implements Live
- VitalsWidget extends FrameLayout implements Live
- TodayView extends ScrollView implements Live: page left of home
- Wallpaper extends View: void offset(float pageOffset); void style(String id); static final String[] STYLES
- AppMenu extends FrameLayout(Context c, Host h, App app, android.graphics.Rect anchorOnScreen)
- SettingsSheet extends FrameLayout implements Live
- SetupSheet extends FrameLayout implements Live
- TermEmulator(int cols, int rows, TermEmulator.Out out): pure Java, no Android imports. interface Out { void send(byte[] b); void title(String t); void bell(); void clipboard(String text); } synchronized void feed(byte[] b, int off, int len); void resize(int cols, int rows); int cols(); int rows(); int cursorX(); int cursorY(); boolean cursorVisible(); int history(); long[] line(int row) (row negative = scrollback, -1 the newest); boolean appCursor(); boolean bracketedPaste(); int mouseMode(); boolean mouseSgr(); boolean altScreen(); int version() (grows on every change)
  Cell in a long: bits 0-20 code point (0 = blank, 0x1FFFFF = right half of a wide char), bits 21-28 flags (1 bold, 2 dim, 4 italic, 8 underline, 16 inverse, 32 strike, 64 blink, 128 hidden), bits 29-45 foreground, bits 46-62 background. A 17-bit color: 0 default; 1-256 palette index+1; 0x10000 | rgb565 for true color.
- TermClient(Context c, TermClient.Listener l): interface Listener { void state(int s, String message); void data(byte[] b, int len); } static final int OFF, CONNECTING, UP, GONE; void open(String command, int cols, int rows); void send(byte[] b); void resize(int cols, int rows); void close(); callbacks on the main thread
- TermView extends View(Context c): void attach(TermEmulator e, TermView.Keys k); interface Keys { void send(byte[] b); void grid(int cols, int rows); } void refresh(); void textSize(float sp); void key(String name, boolean ctrl, boolean alt) names: esc tab enter up down left right home end pgup pgdn del backspace; void paste(); void copyScreen(); void showKeyboard(); void setModifiers(boolean ctrl, boolean alt) for the next typed key
- TermSheet extends FrameLayout implements Live: tabs of terminals. void open(String title, String command); boolean back()
- Tesseract extends FrameLayout implements Live: a 4D hypercube whose 16 corners are apps
- Holocron extends FrameLayout implements Live: a 3D ring of apps spun with the thumb
- AlbumVault extends FrameLayout implements Live: free, legal albums to play and download
- PowerSheet extends FrameLayout implements Live: wireless debugging and access
- SystemSheet extends FrameLayout implements Live: Sith Settings, the phone's settings in our look
## Synthia, the beat studio (48 kHz, float stereo, everything synthesized in Java, no sample files, no native code)
- SynthSong: plain model, all fields volatile or primitives arrays so the UI may write while the engine reads. TRACKS = 12: 0-7 drum pads, 8-11 synths (8 bass, 9 lead, 10 chords, 11 pad). PATTERNS = 8, STEPS = 64. byte[][][] vel [pattern][track][step] 0 off, 1-127; byte[][][] note (midi, synth tracks); byte[][][] len (steps); byte[][][] ratchet (1-4, hi-hat rolls); int bars 1-4; float bpm, swing 0-0.6; int kit; int[] patch (4); float[] gain, pan, send (reverb), delay (all per track); boolean[] mute, solo; int[] chain (pattern order, empty = loop the current one); int current; master: float low, mid, high (dB), drive, glue, width, ceiling. JSONObject toJson(); static SynthSong from(JSONObject); static SynthSong fresh(); void shablam(String style, long seed) fills a tasteful full pattern in key, styles in static final String[] STYLES (Trap, Drill, Boom bap, House, Techno, Phonk, Synthwave, Dark ambient, Lo-fi, Cinematic)
- SynthKits: static final String[] KITS (12 kits: classic 808, modern trap, drill, phonk, boom bap, house, techno, industrial, lo-fi, cinematic, glitch, Sith); static final String[] PADS = {"Kick","Snare","Clap","Closed hat","Open hat","Perc","808","FX"}; static float[] render(int kit, int pad): mono one-shot at 48 kHz, normalized to -1 dB peak, click-free ends, run off the audio thread
- SynthPatch: parameters of one synth sound. static final String[] NAMES (32 sounds), static SynthPatch get(int i) (a fresh copy)
- SynthEngine: static SynthEngine get(Context c); void start(); void stop(); boolean running(); void song(SynthSong s); SynthSong song(); void kit(int k) (renders off thread, swaps when ready); void patch(int synth, SynthPatch p) (synth 0-3); void play(); void pause(); boolean playing(); int step(); float level(int track); float master(); void pad(int pad, float velocity); void noteOn(int synth, int midi, float velocity); void noteOff(int synth, int midi); void allOff(); int buffers(); void buffers(int bursts) (1-8, the latency control, takes effect live); float latencyMs() (measured through AudioTrack.getTimestamp, -1 when unknown); int dropouts(); void export(java.io.OutputStream wav, boolean chain, Progress p) with interface Progress { void at(float part); } offline 16-bit stereo WAV, call off the main thread
- SynthiaSheet extends FrameLayout implements Live: her screen. boolean back()
