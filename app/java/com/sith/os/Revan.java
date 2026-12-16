package com.sith.os;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Revan: lends the Android shell's powers to Sith OS. sith-revan starts main() over wireless debugging, so it runs as the user "shell".
 * Any app can reach a local port, so both sides first prove they know a key that only Sith OS has. No Android classes: it is tested on a PC.
 */
public final class Revan {
    static final int PORT = 47218, VERSION = 1; private static final int PIECE = 1 << 16;
    static final class Entry { String name; boolean dir, link, exec; long size, time; }

    // ---------------------------------------------------------------- the server, as shell

    public static void main(String[] a) {
        byte[] key = hex(System.getenv("REVAN_KEY")); if (key == null || key.length != 32) { System.err.println("No key"); System.exit(2); } String p = System.getenv("REVAN_PORT");
        try (ServerSocket s = new ServerSocket(p == null ? PORT : Integer.parseInt(p), 16, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}))) {
            final Semaphore room = new Semaphore(24);
            for (;;) { final Socket c = s.accept(); if (!room.tryAcquire()) { c.close(); continue; } final byte[] k = key; Thread t = new Thread(() -> { try { serve(c, k); } catch (IOException | RuntimeException ignored) {} finally { room.release(); try { c.close(); } catch (IOException ignored) {} } }, "revan"); t.setDaemon(true); t.start(); }
        } catch (IOException e) { System.err.println("Revan couldn't start: " + e.getMessage()); System.exit(1); }
    }
    private static void serve(Socket c, byte[] key) throws IOException {
        c.setSoTimeout(4000); c.setTcpNoDelay(true); DataInputStream in = new DataInputStream(new BufferedInputStream(c.getInputStream())); DataOutputStream out = new DataOutputStream(new BufferedOutputStream(c.getOutputStream()));
        byte[] theirs = new byte[32], mine = new byte[32], proof = new byte[32]; in.readFully(theirs); new SecureRandom().nextBytes(mine); out.write(mine); out.write(mac(key, 'S', theirs, mine)); out.flush();
        in.readFully(proof); if (!MessageDigest.isEqual(proof, mac(key, 'C', theirs, mine))) return; c.setSoTimeout(0);
        try {
            switch (in.readByte()) {
                case 'P': out.writeByte(1); out.writeInt(VERSION); out.writeUTF(user()); break;
                case 'X': exec(in, out, c); return;
                case 'L': { File d = new File(in.readUTF()); File[] l = d.listFiles(); if (l == null) throw new IOException(d.isDirectory() ? "Android keeps this folder closed" : "No such folder"); out.writeByte(1); out.writeInt(l.length); for (File f : l) { out.writeUTF(f.getName()); out.writeByte((f.isDirectory() ? 1 : 0) | (Files.isSymbolicLink(f.toPath()) ? 2 : 0) | (f.canExecute() ? 4 : 0)); out.writeLong(f.length()); out.writeLong(f.lastModified()); } break; }
                case 'R': { File f = new File(in.readUTF()); if (f.isDirectory()) throw new IOException("That's a folder"); try (InputStream i = new FileInputStream(f)) { out.writeByte(1); byte[] b = new byte[PIECE]; for (int n; (n = i.read(b)) > 0; ) { out.writeInt(n); out.write(b, 0, n); } out.writeInt(0); } break; }
                case 'W': {
                    // whole or not at all: the old file stays until the new one has arrived
                    File f = new File(in.readUTF()), t = new File(f.getPath() + ".revan"); boolean whole = false;
                    try { try (OutputStream o = new FileOutputStream(t)) { out.writeByte(1); out.flush(); byte[] b = new byte[PIECE]; for (int n; (n = in.readInt()) != 0; ) { if (n < 0 || n > PIECE) throw new IOException("Bad data"); in.readFully(b, 0, n); o.write(b, 0, n); } whole = true; } Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING); } finally { if (!whole) t.delete(); } out.writeByte(1); break;
                }
                case 'Q': out.writeByte(1); out.flush(); System.exit(0); break;
                default: throw new IOException("Unknown request");
            }
        } catch (IOException e) { out.writeByte(0); String m = e.getMessage(); m = m == null ? "It didn't work" : m.contains("EACCES") || m.contains("Permission denied") ? "Android doesn't allow that" : m; out.writeUTF(m.length() > 300 ? m.substring(0, 300) : m); }
        out.flush();
    }
    private static void exec(DataInputStream in, final DataOutputStream out, final Socket c) throws IOException {
        int n = in.readInt(); if (n < 1 || n > 256) throw new IOException("Bad command"); List<String> a = new ArrayList<>(); for (int i = 0; i < n; i++) a.add(in.readUTF());
        ProcessBuilder b = new ProcessBuilder(a); b.environment().remove("REVAN_KEY"); b.environment().remove("CLASSPATH"); final Process p = b.start(); p.getOutputStream().close(); out.writeByte(1); out.flush();
        Thread err = new Thread(() -> pump(p.getErrorStream(), out, 2), "revan-err"); err.start();
        // the caller hanging up ends the command
        final DataInputStream watch = in; Thread gone = new Thread(() -> { try { watch.read(); } catch (IOException ignored) {} p.destroy(); }, "revan-watch"); gone.setDaemon(true); gone.start();
        pump(p.getInputStream(), out, 1); try { err.join(); int code = p.waitFor(); synchronized (out) { out.writeByte(0); out.writeInt(code); out.flush(); } } catch (InterruptedException e) { p.destroy(); }
    }
    private static void pump(InputStream i, DataOutputStream out, int kind) { byte[] b = new byte[8192]; try { for (int n; (n = i.read(b)) > 0; ) synchronized (out) { out.writeByte(kind); out.writeInt(n); out.write(b, 0, n); out.flush(); } } catch (IOException ignored) {} }
    private static String user() { try { for (String l : Files.readAllLines(new File("/proc/self/status").toPath(), StandardCharsets.UTF_8)) if (l.startsWith("Uid:")) return l.substring(4).trim().split("\\s+")[0]; } catch (IOException | RuntimeException ignored) {} return "?"; }

    // ---------------------------------------------------------------- the launcher's side. All of it off the main thread.

    static final class Out { String text = "", error = ""; int code; }
    private static final class Line implements Closeable { Socket s; DataInputStream in; DataOutputStream out; @Override public void close() { try { s.close(); } catch (IOException ignored) {} } void ok() throws IOException { if (in.readByte() != 1) throw new IOException(in.readUTF()); } }
    private static Line dial(byte[] key) throws IOException {
        Line l = new Line(); l.s = new Socket();
        try {
            l.s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), PORT), 1500); l.s.setSoTimeout(4000); l.s.setTcpNoDelay(true); l.in = new DataInputStream(new BufferedInputStream(l.s.getInputStream())); l.out = new DataOutputStream(new BufferedOutputStream(l.s.getOutputStream()));
            byte[] mine = new byte[32], theirs = new byte[32], proof = new byte[32]; new SecureRandom().nextBytes(mine); l.out.write(mine); l.out.flush(); l.in.readFully(theirs); l.in.readFully(proof);
            if (!MessageDigest.isEqual(proof, mac(key, 'S', mine, theirs))) throw new IOException("Something else answers in Revan's place"); l.out.write(mac(key, 'C', mine, theirs)); l.s.setSoTimeout(0); return l;
        } catch (IOException e) { l.close(); throw e instanceof java.net.ConnectException || e instanceof java.net.SocketTimeoutException || e instanceof java.io.EOFException ? new IOException("Revan is asleep") : e; }
    }
    /** The user number it runs as, "2000" for shell, or null when it isn't there or is from an older Sith OS. */
    static String awake(byte[] key) { try (Line l = dial(key)) { l.s.setSoTimeout(4000); l.out.writeByte('P'); l.out.flush(); l.ok(); int v = l.in.readInt(); String u = l.in.readUTF(); return v == VERSION ? u : null; } catch (IOException e) { return null; } }
    static Out run(byte[] key, String... cmd) throws IOException {
        try (Line l = dial(key)) {
            l.out.writeByte('X'); l.out.writeInt(cmd.length); for (String s : cmd) l.out.writeUTF(s); l.out.flush(); l.ok(); ByteArrayOutputStream[] o = {new ByteArrayOutputStream(), new ByteArrayOutputStream()}; byte[] b = new byte[8192]; Out r = new Out();
            for (int k; (k = l.in.readByte()) != 0; ) { int n = l.in.readInt(); if (n < 0 || n > b.length || k > 2) throw new IOException("Bad answer"); l.in.readFully(b, 0, n); if (o[k - 1].size() < 4 << 20) o[k - 1].write(b, 0, n); }
            r.code = l.in.readInt(); r.text = o[0].toString("UTF-8"); r.error = o[1].toString("UTF-8"); return r;
        }
    }
    static List<Entry> list(byte[] key, String dir) throws IOException { try (Line l = dial(key)) { l.out.writeByte('L'); l.out.writeUTF(dir); l.out.flush(); l.ok(); int n = l.in.readInt(); List<Entry> r = new ArrayList<>(); for (int i = 0; i < n; i++) { Entry e = new Entry(); e.name = l.in.readUTF(); int f = l.in.readByte(); e.dir = (f & 1) != 0; e.link = (f & 2) != 0; e.exec = (f & 4) != 0; e.size = l.in.readLong(); e.time = l.in.readLong(); r.add(e); } return r; } }
    static InputStream read(byte[] key, String path) throws IOException {
        final Line l = dial(key); try { l.out.writeByte('R'); l.out.writeUTF(path); l.out.flush(); l.ok(); } catch (IOException e) { l.close(); throw e; }
        return new FilterInputStream(l.in) { int left; boolean end;
            @Override public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 1 ? -1 : b[0] & 255; }
            @Override public int read(byte[] b, int at, int n) throws IOException { if (end) return -1; if (n == 0) return 0; if (left == 0) { left = l.in.readInt(); if (left <= 0) { end = true; return -1; } } int k = l.in.read(b, at, Math.min(n, left)); if (k < 0) throw new IOException("Revan stopped halfway"); left -= k; return k; }
            @Override public int available() { return 0; } @Override public void close() { l.close(); } };
    }
    /** The file takes the place of the old one when this is closed; drop() leaves the old one as it was. */
    static final class Sink extends OutputStream {
        private final Line l; private boolean done;
        private Sink(Line l) { this.l = l; }
        @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }
        @Override public void write(byte[] b, int at, int n) throws IOException { while (n > 0) { int k = Math.min(n, PIECE); l.out.writeInt(k); l.out.write(b, at, k); at += k; n -= k; } }
        @Override public void close() throws IOException { if (done) return; done = true; try { l.out.writeInt(0); l.out.flush(); l.ok(); } finally { l.close(); } }
        void drop() { if (!done) { done = true; l.close(); } }
    }
    static Sink write(byte[] key, String path) throws IOException { Line l = dial(key); try { l.out.writeByte('W'); l.out.writeUTF(path); l.out.flush(); l.ok(); return new Sink(l); } catch (IOException e) { l.close(); throw e; } }

    static byte[] mac(byte[] key, char side, byte[] a, byte[] b) throws IOException { try { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key, "HmacSHA256")); m.update((byte) side); m.update(a); m.update(b); return m.doFinal(); } catch (GeneralSecurityException e) { throw new IOException(e); } }
    static byte[] hex(String s) { if (s == null || s.trim().length() % 2 != 0) return null; s = s.trim(); byte[] b = new byte[s.length() / 2]; try { for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16); } catch (NumberFormatException e) { return null; } return b; }
    private Revan() {}
}
