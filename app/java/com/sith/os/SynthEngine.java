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
    private volatile String kitWanted = ""; private final Context app;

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
    void song(SynthSong s) { java.util.Arrays.fill(core.custom, null); core.song = s; kit(); clips(); }
    SynthSong song() { return core.song; }
    /** Renders the song's kit off the main thread and swaps it in when ready. Does nothing when nothing changed. */
    void kit() {
        final SynthSong s = core.song; final String own = s.userKit; final int k = s.kit; final float hz = core.tuning;
        final String want = own.isEmpty() ? k + "@" + hz : own + ":" + UserKits.version + "@" + hz + "/" + k;
        if (want.equals(kitWanted)) return;
        kitWanted = want;
        Thread t = new Thread(() -> {
            float[][] b = new float[8][]; UserKits.Kit u = UserKits.get(app, own);
            for (int p = 0; p < 8; p++) { if (!want.equals(kitWanted)) return; b[p] = one(u, k, p, hz); }
            if (want.equals(kitWanted)) core.kit = b;
        }, "synthia-kit");
        t.setPriority(Thread.NORM_PRIORITY - 1); t.start();
    }
    private final java.util.Map<String, float[]> sounds = new java.util.HashMap<>();
    /** Hands every audio lane its sound; those not read yet follow when they are. Call after lanes change. Main thread. */
    void clips() {
        final SynthSong s = core.song; float[][] b = new float[SynthSong.LANES][]; final List<String> need = new ArrayList<>(), used = new ArrayList<>();
        for (int i = 0; i < s.lanes; i++) { String f = s.laneFile[i]; if (f.isEmpty()) continue; used.add(f); b[i] = sounds.get(f); if (b[i] == null && !need.contains(f)) need.add(f); }
        core.clips = b; sounds.keySet().retainAll(used); if (need.isEmpty()) return;
        new Thread(() -> { for (String f : need) { final float[] x = UserKits.clip(app, f); main.post(() -> { if (x == null) return; sounds.put(f, x); SynthSong now = core.song; float[][] n = core.clips.clone(); for (int i = 0; i < now.lanes; i++) if (now.laneFile[i].equals(f)) n[i] = x; core.clips = n; }); } }, "synthia-clips").start();
    }
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private float[] one(UserKits.Kit u, int kit, int pad, float hz) {
        float[] x = UserKits.pad(app, u, pad, hz); if (x != null) return x;
        x = SynthKits.render(u != null ? u.base : kit, pad);
        return pad == SynthSong.BOOM ? UserKits.speed(x, hz / 440) : x; // the 808s are written at 440
    }
    void patch(int synth, SynthPatch p) { if (synth >= 0 && synth < 4) core.custom[synth] = p; }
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
    void tuning(float hz) { core.tuning = hz; kit(); }
    float tuning() { return core.tuning; }
    void metronome(boolean on, float gain) { core.metro = on; core.metroGain = gain; }
    boolean metronome() { return core.metro; }
    /** One bar of clicks, then the pattern: for recording. */
    void playCounted() { start(); playing = true; send(PLAY, 2, 0, 0); }
    float[] tap() { return core.tap; }
    int tapAt() { return core.tapAt; }
    void chordOn(int s, int midi, int chord, float v) { if (chord <= 0) { noteOn(s, midi, v); return; } start(); for (int x : Harmony.TONES[chord - 1]) send(ON, s, Math.min(120, midi + x) | 128, v * .8f); }
    void chordOff(int s, int midi, int chord) { if (chord <= 0) { noteOff(s, midi); return; } for (int x : Harmony.TONES[chord - 1]) noteOff(s, Math.min(120, midi + x)); }
    float level(int track) { return core.peak[track]; }
    float master() { return core.masterPeak; }
    void pad(int p, float v) { start(); send(PAD, p, 0, v); }
    void noteOn(int s, int midi, float v) { start(); send(ON, s, midi, v); }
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
                case PLAY: if (a == 1) core.playSong(b); else if (a == 2) core.playCounted(); else core.play(); break;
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
                    drain(); core.render(out, burst);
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
                        t.pause(); t.flush(); asleep = true;
                        while (run && head == tail) LockSupport.park(this);
                        asleep = false; quiet = 0; wrote = 0; latency = -1; under = t.getUnderrunCount(); break;
                    }
                }
            } catch (IllegalStateException ignored) {
            } finally { t.release(); }
        }
    }

    /** Writes the pattern, or the whole song, as a 16-bit stereo WAV with its tail. Call off the main thread. */
    void export(OutputStream wav, boolean song, Progress p) throws IOException {
        SynthSong s = SynthSong.from(core.song.toJson()); int bars = s.songLength(); song &= bars > 0; s.chain = new int[0];
        int steps = 16 * (song ? bars : s.bars);
        SynthCore k = new SynthCore(); k.song = s; float[][] kit = new float[8][]; UserKits.Kit own = UserKits.get(app, s.userKit); for (int i = 0; i < 8; i++) kit[i] = one(own, s.kit, i, core.tuning); k.kit = kit; k.tuning = core.tuning; for (int i = 0; i < s.lanes; i++) k.clips[i] = UserKits.clip(app, s.laneFile[i]);
        System.arraycopy(core.custom, 0, k.custom, 0, 4);
        float[] o = new float[1920]; k.render(new float[9600], 4800); // lets the mixer settle
        long frames = (long) (steps * (double) SynthCore.SR * 15 / Math.max(40, Math.min(240, s.bpm))) + SynthCore.SR * 3; frames = (frames + 959) / 960 * 960;
        BufferedOutputStream w = new BufferedOutputStream(wav, 1 << 16); long bytes = frames * 4;
        w.write("RIFF".getBytes("US-ASCII")); le(w, bytes + 36, 4); w.write("WAVEfmt ".getBytes("US-ASCII")); le(w, 16, 4); le(w, 1, 2); le(w, 2, 2); le(w, SynthCore.SR, 4); le(w, SynthCore.SR * 4L, 4); le(w, 4, 2); le(w, 16, 2);
        w.write("data".getBytes("US-ASCII")); le(w, bytes, 4);
        k.play(steps, song);
        for (long f = 0; f < frames; f += 960) {
            k.render(o, 960); float fade = Math.min(1, (frames - f) / (float) SynthCore.SR);
            for (float x : o) { int v = Math.round(x * fade * 32767); w.write(v); w.write(v >> 8); }
            if (p != null && f % 48000 == 0) p.at(f / (float) frames);
        }
        w.flush(); if (p != null) p.at(1);
    }
    private static void le(OutputStream w, long v, int n) throws IOException { for (int i = 0; i < n; i++) w.write((int) (v >> 8 * i) & 255); }
}
