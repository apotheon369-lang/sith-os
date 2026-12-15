package com.sith.os;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONException;
import org.json.JSONObject;

/** Framed, mutually authenticated TCP client for the local Linux terminal bridge on 127.0.0.1:7718. */
final class TermClient {
    interface Listener {
        void state(int s, String message);
        void data(byte[] b, int len);
    }

    static final int OFF = 0, CONNECTING = 1, UP = 2, GONE = 3;

    private static final String HOST = "127.0.0.1";
    private static final int PORT = 7718;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int HANDSHAKE_TIMEOUT_MS = 5000;
    private static final int MAX_FRAME = 1024 * 1024;
    private static final int MAX_LINE = 256;
    private static final int MAX_QUEUE = 4096;

    private static final byte TYPE_DATA = 0;
    private static final byte TYPE_RESIZE = 1;
    private static final byte TYPE_OPEN = 2;
    private static final byte TYPE_EXIT = 3;

    private static final byte[] POISON = new byte[0];
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final Context app;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SecureRandom rng = new SecureRandom();
    private final AtomicInteger generation = new AtomicInteger(0);
    private final Object lock = new Object();

    private volatile Socket activeSocket;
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
        Socket s = activeSocket;
        activeSocket = null;
        if (s != null) {
            try { s.close(); } catch (IOException ignored) {}
        }
    }

    private void runSession(final int gen, final String command, final LinkedBlockingQueue<byte[]> queue) {
        Socket sock = null;
        Thread writer = null;
        boolean reportedGone = false;
        boolean tcpConnected = false;
        boolean sentClientMac = false;
        String failMsg = "Linux is asleep";

        try {
            String token = app.getSharedPreferences("term", Context.MODE_PRIVATE).getString("token", "");
            if (token != null) token = token.trim();
            if (token == null || token.isEmpty()) {
                failMsg = "Missing terminal token";
                return;
            }

            sock = new Socket();
            sock.setTcpNoDelay(true);
            synchronized (lock) {
                if (generation.get() != gen) return;
                activeSocket = sock;
            }
            sock.connect(new InetSocketAddress(HOST, PORT), CONNECT_TIMEOUT_MS);
            tcpConnected = true;
            if (generation.get() != gen) return;

            sock.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            BufferedInputStream in = new BufferedInputStream(sock.getInputStream(), 16384);
            final OutputStream out = sock.getOutputStream();

            // 1. Server sends 32-hex nonce + newline
            String serverNonce = readAsciiLine(in);
            if (!isHex(serverNonce, 32)) {
                failMsg = "Invalid server handshake";
                return;
            }

            // 2. Client answers with 32-hex nonce, space, HMAC-SHA256(token, "c" + serverNonce + clientNonce), newline
            String clientNonce = randomHex(16);
            String clientMac = hmacSha256Hex(token, "c" + serverNonce + clientNonce);
            out.write((clientNonce + " " + clientMac + "\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            sentClientMac = true;

            // 3. Server answers with HMAC-SHA256(token, "s" + clientNonce + serverNonce), newline
            String serverMac = readAsciiLine(in);
            if (!isHex(serverMac, 64)) {
                failMsg = "Authentication failed";
                return;
            }
            String expectedServerMac = hmacSha256Hex(token, "s" + clientNonce + serverNonce);
            if (!MessageDigest.isEqual(
                    serverMac.toLowerCase(Locale.US).getBytes(StandardCharsets.US_ASCII),
                    expectedServerMac.getBytes(StandardCharsets.US_ASCII))) {
                failMsg = "Authentication failed";
                return;
            }

            sock.setSoTimeout(0);

            // 4. Send initial OPEN frame
            int openCols = lastCols;
            int openRows = lastRows;
            JSONObject openJson = new JSONObject();
            openJson.put("command", command);
            openJson.put("cols", openCols);
            openJson.put("rows", openRows);
            byte[] openBytes = openJson.toString().getBytes(StandardCharsets.UTF_8);
            out.write(packFrame(TYPE_OPEN, openBytes, 0, openBytes.length));
            out.flush();

            // Start writer thread for outgoing DATA and RESIZE frames
            final Socket finalSock = sock;
            writer = new Thread(new Runnable() {
                @Override public void run() {
                    runWriter(gen, queue, out, finalSock);
                }
            }, "sith-term-out-" + gen);
            writer.setDaemon(true);
            writer.start();

            notifyState(gen, UP, "");

            // If dimensions changed while handshaking, sync immediately
            if (lastCols != openCols || lastRows != openRows) {
                resize(lastCols, lastRows);
            }

            // 5. Read framed messages from server
            byte[] hdr = new byte[5];
            while (generation.get() == gen) {
                if (!readFully(in, hdr, 5)) {
                    failMsg = "Connection closed";
                    break;
                }
                int type = hdr[0] & 0xFF;
                int len = ((hdr[1] & 0xFF) << 24)
                        | ((hdr[2] & 0xFF) << 16)
                        | ((hdr[3] & 0xFF) << 8)
                        | (hdr[4] & 0xFF);
                if (len < 0 || len > MAX_FRAME) {
                    failMsg = "Protocol error";
                    break;
                }
                byte[] payload = len > 0 ? new byte[len] : POISON;
                if (len > 0 && !readFully(in, payload, len)) {
                    failMsg = "Connection closed";
                    break;
                }
                if (type == TYPE_DATA) {
                    if (len > 0) notifyData(gen, payload, len);
                } else if (type == TYPE_EXIT) {
                    int code = 0;
                    if (len == 4) {
                        code = ((payload[0] & 0xFF) << 24)
                                | ((payload[1] & 0xFF) << 16)
                                | ((payload[2] & 0xFF) << 8)
                                | (payload[3] & 0xFF);
                    } else if (len == 1) {
                        code = payload[0] & 0xFF;
                    }
                    notifyState(gen, GONE, code == 0 ? "Session ended" : "Exited (" + code + ")");
                    reportedGone = true;
                    break;
                }
            }
        } catch (GeneralSecurityException e) {
            failMsg = "Authentication error";
        } catch (JSONException e) {
            failMsg = "Session error";
        } catch (IOException e) {
            if (currentState == UP) failMsg = "Connection lost";
            else if (sentClientMac) failMsg = "Authentication failed";
            else if (tcpConnected) failMsg = "Handshake failed";
            else failMsg = "Linux is asleep";
        } finally {
            queue.clear();
            queue.offer(POISON);
            if (writer != null) writer.interrupt();
            synchronized (lock) {
                if (activeSocket == sock) activeSocket = null;
                if (activeQueue == queue) activeQueue = null;
            }
            if (sock != null) {
                try { sock.close(); } catch (IOException ignored) {}
            }
            if (!reportedGone && generation.get() == gen) {
                notifyState(gen, GONE, failMsg);
            }
        }
    }

    private void runWriter(int gen, LinkedBlockingQueue<byte[]> queue, OutputStream out, Socket sock) {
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
            try { sock.close(); } catch (IOException ignored2) {}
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

    private static String readAsciiLine(InputStream in) throws IOException {
        byte[] buf = new byte[MAX_LINE];
        int n = 0;
        while (n < MAX_LINE) {
            int b = in.read();
            if (b < 0) throw new EOFException();
            if (b == '\n') {
                if (n > 0 && buf[n - 1] == '\r') n--;
                return new String(buf, 0, n, StandardCharsets.US_ASCII);
            }
            buf[n++] = (byte) b;
        }
        return "";
    }

    private String randomHex(int byteCount) {
        byte[] b = new byte[byteCount];
        rng.nextBytes(b);
        return toHex(b);
    }

    private static String hmacSha256Hex(String token, String msg) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return toHex(mac.doFinal(msg.getBytes(StandardCharsets.UTF_8)));
    }

    private static String toHex(byte[] b) {
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }

    private static boolean isHex(String s, int len) {
        if (s == null || s.length() != len) return false;
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) return false;
        }
        return true;
    }

    private static int clampDim(int v, int fallback) {
        if (v <= 0) return fallback;
        return Math.min(v, 500);
    }
}
