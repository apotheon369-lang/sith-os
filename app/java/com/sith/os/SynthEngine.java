package com.sith.os;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Process;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.locks.LockSupport;

/** Plays SynthCore through the phone's fast mixer. Every call is made from the main thread, except export. */
final class SynthEngine {
    interface Progress { void at(float part); }
    private static SynthEngine one;
    static SynthEngine get(Context c) { if (one == null) one = new SynthEngine(c.getApplicationContext()); return one; }

    private static final int PAD = 1, ON = 2, OFF = 3, ALL_OFF = 4, PLAY = 5, PAUSE = 6, MASK = 255;
    private final AtomicLongArray ring = new AtomicLongArray(MASK + 1);
    private volatile int head, tail; // head: next to write (main thread), tail: next to read (audio thread)
    private final SynthCore core = new SynthCore();
    private final int burst;
    private volatile Thread thread;
    private volatile boolean run, playing, asleep;
    private volatile int bursts = 2, drops;
    private volatile float latency = -1;
    private final Context app;

    private SynthEngine(Context c) {
        app = c; int b = 192;
        try { b = Integer.parseInt(((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)); } catch (RuntimeException ignored) {}
        burst = Math.max(96, Math.min(1920, (b + 15) / 16 * 16));
        kit();
    }

    void start() {
        if (run) return;
        run = true; Thread t = new Thread(this::loop, "synthia"); thread = t; t.start();
    }
    void stop() {
        if (!run) return;
        playing = false; send(PAUSE, 0, 0, 0); run = false; Thread t = thread; thread = null;
        if (t != null) { LockSupport.unpark(t); try { t.join(400); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    }
    boolean running() { return run; }
    void song(SynthSong s) { core.song = s; kit(); }
    SynthSong song() { return core.song; }
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Samples by what they are made from; only those of the song are kept. */
    private final java.util.Map<String, float[]> sounds = new java.util.HashMap<>(); private volatile int turn;
    private static String which(SynthSong s, int t, float hz) {
        if (s.synth(t)) return null; if (s.clip(t)) return s.file[t].isEmpty() ? null : "clip:" + s.file[t];
        String own = !s.file[t].isEmpty() ? s.file[t] : s.kitOf[t] < 0 ? s.userKit : ""; int k = s.kitOf[t] < 0 ? s.kit : s.kitOf[t]; return (own.isEmpty() ? "" : own + ":" + UserKits.version) + "/" + (s.dry ? "d" : "") + k + "/" + s.src[t] + (s.src[t] == SynthSong.BOOM || !own.isEmpty() ? "@" + hz : "");
    }
    private static float[] make(Context c, SynthSong s, int t, float hz) {
        if (s.clip(t)) return UserKits.clip(c, s.file[t]); String own = !s.file[t].isEmpty() ? s.file[t] : s.kitOf[t] < 0 ? s.userKit : ""; UserKits.Kit u = UserKits.get(c, own); int k = s.kitOf[t] < 0 ? s.kit : s.kitOf[t];
        float[] x = UserKits.pad(c, u, s.src[t], hz); if (x != null) return x; x = SynthKits.render(u != null ? u.base : k, s.src[t], s.dry); return s.src[t] == SynthSong.BOOM ? UserKits.speed(x, hz / 440) : x; // the 808s are written at 440
    }
    /** Gives every drum and audio track its sound; those not made yet follow when they are. Call after tracks, kits or tuning change. Main thread. */
    void kit() {
        final SynthSong s = core.song; final float hz = core.tuning; final int mine = ++turn; final java.util.Map<String, Integer> need = new java.util.LinkedHashMap<>(); final java.util.Set<String> used = new java.util.HashSet<>();
        for (int i = 0; i < s.count; i++) { int t = s.order[i]; String w = which(s, t, hz); if (w == null) continue; used.add(w); if (!sounds.containsKey(w)) need.put(w, t); }
        sounds.keySet().retainAll(used); hand(s, hz); if (need.isEmpty()) return;
        Thread t = new Thread(() -> { for (java.util.Map.Entry<String, Integer> n : need.entrySet()) { if (mine != turn) return; final float[] x = make(app, s, n.getValue(), hz); final String w = n.getKey(); main.post(() -> { if (x == null) return; if (mine == turn) { sounds.put(w, x); hand(core.song, core.tuning); } }); } }, "synthia-kit");
        t.setPriority(Thread.NORM_PRIORITY - 1); t.start();
    }
    private void hand(SynthSong s, float hz) {
        float[][] b = new float[SynthSong.MAX][], c = new float[SynthSong.MAX][], was = core.bank;
        for (int i = 0; i < s.count; i++) { int t = s.order[i]; String w = which(s, t, hz); float[] x = w == null ? null : sounds.get(w); if (s.clip(t)) c[t] = x; else if (s.drum(t)) b[t] = x != null ? x : was[t]; } core.bank = b; core.clips = c;
    }
    void play() { start(); playing = true; send(PLAY, 0, 0, 0); }
    /** Plays the arrangement from a bar. */
    void playSong(int bar) { start(); playing = true; send(PLAY, 1, bar, 0); }
    boolean songMode() { return core.songMode; }
    int songStep() { return core.songStep; }
    void pause() { playing = false; send(PAUSE, 0, 0, 0); }
    boolean playing() { return playing; }
    int step() { return core.step; }
    int pattern() { return core.pattern; }
    float phase() { return core.phase; }
    float moving(int strip, int k) { return core.moving(strip, k); }
    void tuning(float hz) { core.tuning = hz; kit(); }
    float tuning() { return core.tuning; }
    void metronome(boolean on, float gain) { core.metro = on; core.metroGain = gain; }
    boolean metronome() { return core.metro; }
    void click(int kind) { core.metroKind = kind; }
    /** Bars of clicks, then the pattern: for recording. */
    void playCounted(int bars) { start(); playing = true; send(PLAY, 2, bars, 0); }
    /** Twice the rate inside the synths, and how many notes may sound together. */
    void quality(boolean ultra, int voices) { core.ultra = ultra; core.poly = voices; }
    /** What only the ears get. */
    void ears(float volume, boolean mono, boolean small) { core.monitor = volume; core.mono = mono; core.small = small; }
    /** Share of its time the sound thread needs, 0 to 1 and more when it can't keep up. */
    float load() { return load; }
    int voices() { return core.sounding(); }
    int burst() { return burst; }
    private volatile float load;
    void listen(int track) { core.tapOf = track; }
    float[] tap() { return core.tap; }
    int tapAt() { return core.tapAt; }
    void chordOn(int s, int midi, int chord, float v) { if (chord <= 0) { noteOn(s, midi, v); return; } start(); for (int x : Harmony.TONES[chord - 1]) send(ON, s, Math.min(120, midi + x) | 128, v * .8f); }
    void chordOff(int s, int midi, int chord) { if (chord <= 0) { noteOff(s, midi); return; } for (int x : Harmony.TONES[chord - 1]) noteOff(s, Math.min(120, midi + x)); }
    float level(int track) { return core.peak[track]; }
    /** A finger on the 3D synth; all zero lets go. */
    void touch(int t, float bright, float shape, float shiver) { float[] x = core.touch[t]; x[0] = bright; x[1] = shape; x[2] = shiver; }
    /** What a drum or audio track plays, for a picture of it; null until it is made. */
    float[] sample(int t) { float[] x = core.bank[t]; return x != null ? x : core.clips[t]; }
    float master() { return core.masterPeak; }
    void pad(int p, float v) { start(); send(PAD, p, 0, v); }
    void noteOn(int s, int midi, float v) { start(); send(ON, s, midi, v); }
    /** One of several notes meant to sound together, also on a sound that plays one at a time. */
    void noteWith(int s, int midi, float v) { start(); send(ON, s, midi | 128, v); }
    void noteOff(int s, int midi) { send(OFF, s, midi, 0); }
    void allOff() { send(ALL_OFF, 0, 0, 0); }
    int buffers() { return bursts; }
    void buffers(int b) { bursts = Math.max(1, Math.min(8, b)); }
    float latencyMs() { return latency; }
    int dropouts() { return drops; }

    private void send(int type, int a, int b, float v) {
        int h = head, n = h + 1 & MASK;
        if (n == tail) return;
        ring.set(h, (long) type << 48 | (long) (a & 255) << 40 | (long) (b & 255) << 32 | Float.floatToRawIntBits(v) & 0xFFFFFFFFL); head = n;
        if (asleep) LockSupport.unpark(thread);
    }
    private void drain() {
        int t = tail, h = head;
        while (t != h) {
            long m = ring.get(t); t = t + 1 & MASK; tail = t;
            int a = (int) (m >> 40 & 255), b = (int) (m >> 32 & 255); float v = Float.intBitsToFloat((int) m);
            switch ((int) (m >> 48)) {
                case PAD: core.pad(a, v, 0); break;
                case ON: core.noteOn(a, b & 127, v, -1, b > 127); break;
                case OFF: core.noteOff(a, b); break;
                case ALL_OFF: core.allOff(); break;
                case PLAY: if (a == 1) core.playSong(b); else if (a == 2) core.playCounted(b); else core.play(); break;
                case PAUSE: core.pause(); break;
                default:
            }
        }
    }

    private AudioTrack open() {
        try {
            AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(SynthCore.SR).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(Math.max(burst * 8 * 8, AudioTrack.getMinBufferSize(SynthCore.SR, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT))).build();
            if (t.getState() == AudioTrack.STATE_INITIALIZED) return t;
            t.release();
        } catch (RuntimeException ignored) {}
        return null;
    }
    private void loop() {
        Thread me = Thread.currentThread();
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO); } catch (RuntimeException ignored) {}
        float[] out = new float[burst * 2]; AudioTimestamp ts = new AudioTimestamp();
        while (run && thread == me) {
            AudioTrack t = open();
            if (t == null) { LockSupport.parkNanos(500_000_000L); continue; }
            int set = 0, under = 0, quiet = 0, tick = 0; long wrote = 0;
            try {
                t.play();
                while (run && thread == me) {
                    int want = bursts;
                    if (want != set) { t.setBufferSizeInFrames(want * burst); set = want; }
                    drain(); long from = System.nanoTime(); core.render(out, burst); float took = (System.nanoTime() - from) * (float) SynthCore.SR / 1e9f / burst; load += (took - load) * .04f;
                    int n = t.write(out, 0, out.length, AudioTrack.WRITE_BLOCKING);
                    if (n < 0) break; // the route changed or the track died: open another
                    wrote += n / 2;
                    if (++tick % 64 == 0) {
                        int u = t.getUnderrunCount(); if (u > under && wrote > SynthCore.SR) drops += u - under; under = u;
                        if (t.getTimestamp(ts)) {
                            float ms = (wrote - ts.framePosition) * 1000f / SynthCore.SR - (System.nanoTime() - ts.nanoTime) / 1e6f;
                            if (ms > 0 && ms < 2000) latency = latency < 0 ? ms : latency + (ms - latency) * .2f;
                        }
                    }
                    quiet = core.busy() || core.masterPeak > 1e-4f ? 0 : quiet + burst;
                    if (quiet > 3 * SynthCore.SR) {
                        t.pause(); t.flush(); asleep = true; load = 0;
                        while (run && head == tail) LockSupport.park(this);
                        asleep = false; quiet = 0; wrote = 0; latency = -1; under = t.getUnderrunCount(); break;
                    }
                }
            } catch (IllegalStateException ignored) {
            } finally { t.release(); }
        }
    }

    /** How an export is written. */
    static final class Out {
        /** 16 or 24 bits, or 32 for floating point. */ int bits = 16; /** Lifts the loudest moment to -1 dB. */ boolean normal; boolean ultra; /** Seconds after the last bar for echoes to fade. */ int tail = 3; /** One track alone, without the master's effects, or -1. */ int stem = -1; /** The final touch, or null. */ SynthFinish fin; /** Mastering to a released record's sound: a place in SynthMaster.NAMES, 0 for none. */ int master;
    }
    private SynthCore desk(boolean song, Out how) {
        SynthSong s = SynthSong.from(core.song.toJson()); s.chain = new int[0];
        if (how.stem >= 0) { s.glue = s.drive = s.chorus = s.phaser = s.low = s.mid = s.high = s.makeup = 0; s.out = s.width = 1; s.ceiling = 0; s.eq.flat(); }
        SynthCore k = new SynthCore(); k.song = s; k.tuning = core.tuning; k.ultra = how.ultra; k.poly = SynthCore.VOICES; k.only = how.stem;
        for (int i = 0; i < s.count; i++) { int t = s.order[i]; if (s.clip(t)) k.clips[t] = make(app, s, t, k.tuning); else if (s.drum(t)) k.bank[t] = make(app, s, t, k.tuning); }
        k.render(new float[9600], 4800); // lets the mixer settle
        k.play(steps(s, song), song); return k;
    }
    private static int steps(SynthSong s, boolean song) { return 16 * (song ? s.songLength() : s.bars); }
    /** Writes the pattern, or the whole song, as a stereo WAV with its tail. Call off the main thread. */
    void export(OutputStream wav, boolean song, Out how, Progress p) throws IOException {
        song &= core.song.songLength() > 0; float gain = 1; float[] o = new float[1920]; SynthCore k = desk(song, how);
        long frames = (long) (steps(k.song, song) * (double) SynthCore.SR * 15 / Math.max(40, Math.min(240, k.song.bpm))) + SynthCore.SR * (long) Math.max(Math.max(1, how.tail), k.song.ring()); frames = (frames + 959) / 960 * 960;
        SynthFinish fin = how.fin != null && how.fin.any() && how.stem < 0 ? how.fin.again(SynthCore.SR) : null;
        if (fin != null) { for (long f = 0; f < frames; f += 960) { k.render(o, 960); fin.measure(o, 960); if (p != null && f % 48000 == 0) p.at(f / (float) frames * .33f); } fin.settle(); k = desk(song, how); }
        SynthMaster mas = how.master > 0 && how.stem < 0 ? new SynthMaster(how.master) : null;
        if (mas != null) for (int q = 0; q < SynthMaster.PASSES; q++) { // it listens to the whole song a few times before it is written
            SynthFinish f1 = fin == null ? null : fin.again(SynthCore.SR); for (long f = 0; f < frames; f += 960) { k.render(o, 960); if (f1 != null) f1.run(o, 960); mas.run(o, 960); if (p != null && f % 48000 == 0) p.at((q + f / (float) frames) / (SynthMaster.PASSES + 1)); }
            mas.next(); k = desk(song, how); if (fin != null) fin = fin.again(SynthCore.SR);
        }
        else if (how.normal || fin != null) { // fin can raise the peaks, so they are always looked at; without Normalize it only ever turns down
            SynthFinish f2 = fin == null ? null : fin.again(SynthCore.SR); float top = 0; float base = fin != null ? .33f : 0;
            for (long f = 0; f < frames; f += 960) { k.render(o, 960); if (f2 != null) f2.run(o, 960); float fade = Math.min(1, (frames - f) / (float) SynthCore.SR); for (float x : o) top = Math.max(top, Math.abs(x * fade)); if (p != null && f % 48000 == 0) p.at(base + f / (float) frames * (.5f - base / 2)); }
            if (top > 1e-4f) gain = how.normal ? .891f / top : Math.min(1, .891f / top); k = desk(song, how); if (fin != null) fin = fin.again(SynthCore.SR);
        }
        BufferedOutputStream w = new BufferedOutputStream(wav, 1 << 16); int size = how.bits / 8; boolean real = how.bits == 32; long bytes = frames * 2 * size; java.util.Random dice = new java.util.Random(432);
        w.write("RIFF".getBytes("US-ASCII")); le(w, bytes + (real ? 50 : 36), 4); w.write("WAVEfmt ".getBytes("US-ASCII")); le(w, real ? 18 : 16, 4); le(w, real ? 3 : 1, 2); le(w, 2, 2); le(w, SynthCore.SR, 4); le(w, SynthCore.SR * 2L * size, 4); le(w, 2 * size, 2); le(w, how.bits, 2);
        if (real) { le(w, 0, 2); w.write("fact".getBytes("US-ASCII")); le(w, 4, 4); le(w, frames, 4); } w.write("data".getBytes("US-ASCII")); le(w, bytes, 4);
        if (mas != null) { k.render(o, 960); if (fin != null) fin.run(o, 960); mas.run(o, 960); } // its first block is only its delay
        for (long f = 0; f < frames; f += 960) {
            k.render(o, 960); if (fin != null) fin.run(o, 960); if (mas != null) mas.run(o, 960); float fade = Math.min(1, (frames - f) / (float) SynthCore.SR) * gain;
            for (float q : o) {
                float x = q * fade; if (real) { le(w, Float.floatToIntBits(x) & 0xFFFFFFFFL, 4); continue; } x = Math.max(-1, Math.min(1, x));
                if (size == 3) le(w, Math.round(x * 8388607.0), 3); else { int v = Math.round(x * 32766 + (x == 0 ? 0 : dice.nextFloat() - dice.nextFloat())); w.write(v); w.write(v >> 8); } // the noise hides the steps of 16 bits
            }
            if (p != null && f % 48000 == 0) p.at(mas != null ? (SynthMaster.PASSES + f / (float) frames) / (SynthMaster.PASSES + 1) : how.normal || fin != null ? .5f + f / (float) frames * .5f : f / (float) frames);
        }
        w.flush(); if (p != null) p.at(1);
    }
    private static void le(OutputStream w, long v, int n) throws IOException { for (int i = 0; i < n; i++) w.write((int) (v >> 8 * i) & 255); }
}
