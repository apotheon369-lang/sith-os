package com.sith.os;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/** Unpacks a .tar.gz with links and permissions. No Android calls. */
final class Unpack {
    interface Progress { void files(int n); }
    static int tgz(InputStream raw, File to, Progress p) throws IOException {
        InputStream in = new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16); byte[] h = new byte[512], buf = new byte[1 << 16]; String longName = null, longLink = null; int n = 0; Path root = to.toPath(); Files.createDirectories(root);
        while (full(in, h, 512)) {
            if (h[0] == 0) { boolean end = true; for (byte b : h) if (b != 0) { end = false; break; } if (end) break; }
            long size = num(h, 124, 12); int mode = (int) num(h, 100, 8); char type = (char) h[156]; String name = text(h, 0, 100), link = text(h, 157, 100), pre = text(h, 345, 155);
            if (type == 'L' || type == 'K' || type == 'x' || type == 'g') {
                if (size > 1 << 20) throw new IOException("Broken archive"); byte[] d = new byte[(int) size]; if (!full(in, d, d.length)) throw new EOFException(); pad(in, size);
                if (type == 'L') longName = text(d, 0, d.length); else if (type == 'K') longLink = text(d, 0, d.length);
                else if (type == 'x') for (int i = 0; i < d.length; ) { int sp = i; while (d[sp] != ' ') sp++; int len = Integer.parseInt(new String(d, i, sp - i, StandardCharsets.US_ASCII)); String kv = new String(d, sp + 1, len - (sp - i) - 2, StandardCharsets.UTF_8); if (kv.startsWith("path=")) longName = kv.substring(5); else if (kv.startsWith("linkpath=")) longLink = kv.substring(9); i += len; }
                continue;
            }
            if (longName != null) name = longName; else if (!pre.isEmpty() && text(h, 257, 5).equals("ustar") && h[262] == 0) name = pre + "/" + name; if (longLink != null) link = longLink; longName = longLink = null;
            Path f = inside(root, name);
            if (f.equals(root)) { skip(in, size, buf); continue; }
            if (type != '5' || !Files.isDirectory(f, LinkOption.NOFOLLOW_LINKS)) { Files.createDirectories(f.getParent()); if (type != '5') Files.deleteIfExists(f); }
            if (type == '5') { if (!Files.exists(f)) Files.createDirectories(f); mode(f, mode | 0700); }
            else if (type == '2') Files.createSymbolicLink(f, new File(link).toPath());
            else if (type == '1') Files.copy(inside(root, link), f, StandardCopyOption.COPY_ATTRIBUTES); // Android allows apps no hard links
            else if (type == '0' || type == 0) { try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f.toFile()), 1 << 16)) { long left = size; while (left > 0) { int r = in.read(buf, 0, (int) Math.min(buf.length, left)); if (r < 0) throw new EOFException(); o.write(buf, 0, r); left -= r; } } pad(in, size); mode(f, mode | 0600); size = 0; }
            if (size > 0 && type != '0') skip(in, size, buf);
            if (++n % 50 == 0 && p != null) p.files(n);
        }
        return n;
    }
    /** Where a name in the archive goes. Refuses names that would leave the folder. */
    private static Path inside(Path root, String name) throws IOException { while (name.startsWith("/")) name = name.substring(1); Path f = root.resolve(name).normalize(); if (!f.startsWith(root)) throw new IOException("Broken archive"); Path up = f.getParent(); if (!f.equals(root) && up != null && Files.exists(up) && !up.toRealPath().startsWith(root.toRealPath())) throw new IOException("Broken archive"); return f; }
    private static void mode(Path f, int m) throws IOException { PosixFilePermission[] all = {PosixFilePermission.OTHERS_EXECUTE, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_READ, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_READ, PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_READ}; Set<PosixFilePermission> s = EnumSet.noneOf(PosixFilePermission.class); for (int i = 0; i < 9; i++) if ((m >> i & 1) != 0) s.add(all[i]); Files.setPosixFilePermissions(f, s); }
    private static boolean full(InputStream in, byte[] b, int n) throws IOException { int o = 0; while (o < n) { int r = in.read(b, o, n - o); if (r < 0) { if (o == 0) return false; throw new EOFException(); } o += r; } return true; }
    private static void pad(InputStream in, long size) throws IOException { long left = (512 - size % 512) % 512; byte[] b = new byte[512]; if (left > 0 && !full(in, b, (int) left)) throw new EOFException(); }
    private static void skip(InputStream in, long size, byte[] b) throws IOException { long left = (size + 511) / 512 * 512; while (left > 0) { int r = in.read(b, 0, (int) Math.min(b.length, left)); if (r < 0) throw new EOFException(); left -= r; } }
    private static long num(byte[] b, int at, int n) { if ((b[at] & 128) != 0) { long v = 0; for (int i = at + n - 8; i < at + n; i++) v = v << 8 | b[i] & 255; return v; } long v = 0; for (int i = at; i < at + n; i++) if (b[i] >= '0' && b[i] <= '7') v = v * 8 + b[i] - '0'; else if (b[i] != ' ') break; return v; }
    private static String text(byte[] b, int at, int n) { int e = at; while (e < at + n && b[e] != 0) e++; return new String(b, at, e - at, StandardCharsets.UTF_8); }
    private Unpack() {}
}
