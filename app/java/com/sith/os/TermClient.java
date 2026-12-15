package com.sith.os;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** One terminal of the built-in Linux: its process, and the frames that carry its screen and keys. */
final class TermClient {
    interface Listener {
        void state(int s, String message);
        void data(byte[] b, int len);
    }

    static final int OFF = 0, CONNECTING = 1, UP = 2, GONE = 3;

    private static final int MAX_FRAME = 1024 * 1024;
    private static final int MAX_QUEUE = 4096;

    private static final byte TYPE_DATA = 0;
    private static final byte TYPE_RESIZE = 1;
    private static final byte TYPE_EXIT = 3;

    private static final byte[] POISON = new byte[0];

    private final Context app;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger(0);
    private final Object lock = new Object();

    private volatile Process activeProcess;
    private volatile LinkedBlockingQueue<byte[]> activeQueue;
    private volatile int lastCols = 80, lastRows = 24;
    private volatile int currentState = OFF;

    TermClient(Context c, Listener l) {
        this.app = c.getApplicationContext();
        this.listener = l;
    }

    void open(final String command, final int cols, final int rows) {
        final int gen;
        final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>(MAX_QUEUE);
        synchronized (lock) {
            gen = generation.incrementAndGet();
            teardownActiveLocked();
            lastCols = clampDim(cols, 80);
            lastRows = clampDim(rows, 24);
            activeQueue = queue;
        }
        notifyState(gen, CONNECTING, "Connecting…");

        Thread reader = new Thread(new Runnable() {
            @Override public void run() {
                runSession(gen, command == null ? "" : command, queue);
            }
        }, "sith-term-in-" + gen);
        reader.setDaemon(true);
        reader.start();
    }

    void send(byte[] b) {
        if (b == null || b.length == 0) return;
        LinkedBlockingQueue<byte[]> q = activeQueue;
        if (q == null) return;
        int off = 0;
        while (off < b.length) {
            int n = Math.min(b.length - off, MAX_FRAME);
            q.offer(packFrame(TYPE_DATA, b, off, n));
            off += n;
        }
    }

    void resize(int cols, int rows) {
        int c = clampDim(cols, 80);
        int r = clampDim(rows, 24);
        lastCols = c;
        lastRows = r;
        LinkedBlockingQueue<byte[]> q = activeQueue;
        if (q == null || currentState != UP) return;
        byte[] payload = new byte[] {
            (byte) ((c >>> 8) & 0xFF), (byte) (c & 0xFF),
            (byte) ((r >>> 8) & 0xFF), (byte) (r & 0xFF)
        };
        q.offer(packFrame(TYPE_RESIZE, payload, 0, 4));
    }

    void close() {
        final int gen;
        boolean wasOpen;
        synchronized (lock) {
            gen = generation.incrementAndGet();
            teardownActiveLocked();
            wasOpen = (currentState != OFF);
            currentState = OFF;
        }
        if (wasOpen && listener != null) {
            main.post(new Runnable() {
                @Override public void run() {
                    if (generation.get() == gen) listener.state(OFF, "");
                }
            });
        }
    }

    private void teardownActiveLocked() {
        LinkedBlockingQueue<byte[]> q = activeQueue;
        activeQueue = null;
        if (q != null) {
            q.clear();
            q.offer(POISON);
        }
        Process p = activeProcess;
        activeProcess = null;
        if (p != null) end(p);
    }

    private void runSession(final int gen, final String command, final LinkedBlockingQueue<byte[]> queue) {
        Process proc = null;
        Thread writer = null;
        boolean reportedGone = false, counted = false, talked = false;
        String failMsg = "Linux couldn't start";
        try {
            if (!Linux.installed(app)) notifyState(gen, UP, ""); // so the unpacking shows
            Linux.install(app, line -> { byte[] b = line.getBytes(StandardCharsets.UTF_8); notifyData(gen, b, b.length); });
            if (generation.get() != gen) return;
            int openCols = lastCols, openRows = lastRows;
            proc = Linux.start(app, command, openCols, openRows);
            synchronized (lock) {
                if (generation.get() != gen) return;
                activeProcess = proc;
            }
            main.post(() -> LinuxService.count(app, 1));
            counted = true;
            InputStream in = new BufferedInputStream(proc.getInputStream(), 1 << 16);
            final OutputStream out = proc.getOutputStream();
            writer = new Thread(() -> runWriter(gen, queue, out), "sith-term-out-" + gen);
            writer.setDaemon(true);
            writer.start();
            notifyState(gen, UP, "");
            resize(lastCols, lastRows);

            byte[] hdr = new byte[5];
            while (generation.get() == gen) {
                if (!readFully(in, hdr, 5)) {
                    failMsg = talked ? "Android closed Linux" : "Linux couldn't start";
                    break;
                }
                int type = hdr[0] & 0xFF;
                int len = ((hdr[1] & 0xFF) << 24) | ((hdr[2] & 0xFF) << 16) | ((hdr[3] & 0xFF) << 8) | (hdr[4] & 0xFF);
                if (len < 0 || len > MAX_FRAME) {
                    failMsg = "Protocol error";
                    break;
                }
                byte[] payload = len > 0 ? new byte[len] : POISON;
                if (len > 0 && !readFully(in, payload, len)) break;
                if (type == TYPE_DATA) {
                    if (len > 0) { talked = true; notifyData(gen, payload, len); }
                } else if (type == TYPE_EXIT) {
                    int code = len == 4 ? ((payload[2] & 0xFF) << 8) | (payload[3] & 0xFF) : 0;
                    String why = talked || code == 0 ? "" : Linux.lastError(app);
                    notifyState(gen, GONE, code == 0 ? "Session ended" : "Exited (" + code + ")" + (why.isEmpty() ? "" : ": " + why));
                    reportedGone = true;
                    break;
                }
            }
        } catch (IOException | RuntimeException e) {
            if (generation.get() == gen && e.getMessage() != null) failMsg = e.getMessage();
        } finally {
            queue.clear();
            queue.offer(POISON);
            if (writer != null) writer.interrupt();
            synchronized (lock) {
                if (activeProcess == proc) activeProcess = null;
                if (activeQueue == queue) activeQueue = null;
            }
            if (proc != null) end(proc);
            if (counted) main.post(() -> LinuxService.count(app, -1));
            if (!reportedGone && generation.get() == gen) {
                notifyState(gen, GONE, failMsg);
            }
        }
    }
    /** Closing its input makes the helper end the shell and everything it started. */
    private static void end(final Process p) {
        new Thread(() -> {
            try { p.getOutputStream().close(); } catch (IOException ignored) {}
            try { if (!p.waitFor(4, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly(); } catch (InterruptedException ignored) {}
        }, "sith-term-end").start();
    }

    private void runWriter(int gen, LinkedBlockingQueue<byte[]> queue, OutputStream out) {
        try {
            while (generation.get() == gen) {
                byte[] frame = queue.take();
                if (frame == POISON) break;
                out.write(frame);
                while ((frame = queue.poll()) != null) {
                    if (frame == POISON) {
                        out.flush();
                        return;
                    }
                    out.write(frame);
                }
                out.flush();
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
        }
    }

    private void notifyState(final int gen, final int state, final String message) {
        if (generation.get() != gen) return;
        currentState = state;
        if (listener == null) return;
        final String msg = message == null ? "" : message;
        main.post(new Runnable() {
            @Override public void run() {
                if (generation.get() == gen) listener.state(state, msg);
            }
        });
    }

    private void notifyData(final int gen, final byte[] data, final int len) {
        if (generation.get() != gen || listener == null) return;
        main.post(new Runnable() {
            @Override public void run() {
                if (generation.get() == gen) listener.data(data, len);
            }
        });
    }

    private static byte[] packFrame(byte type, byte[] data, int off, int len) {
        byte[] f = new byte[5 + len];
        f[0] = type;
        f[1] = (byte) ((len >>> 24) & 0xFF);
        f[2] = (byte) ((len >>> 16) & 0xFF);
        f[3] = (byte) ((len >>> 8) & 0xFF);
        f[4] = (byte) (len & 0xFF);
        if (len > 0) System.arraycopy(data, off, f, 5, len);
        return f;
    }

    private static boolean readFully(InputStream in, byte[] dst, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(dst, off, len - off);
            if (n < 0) return false;
            off += n;
        }
        return true;
    }

    private static int clampDim(int v, int fallback) {
        if (v <= 0) return fallback;
        return Math.min(v, 500);
    }
}
