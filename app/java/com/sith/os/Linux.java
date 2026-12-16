package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/** Sith OS's own Linux: a small Ubuntu in the app's folder, run by proot. Needs no root and no other app. */
final class Linux {
    interface Say { void line(String s); }
    private static final String MARK = "var/lib/sith/base"; // present once unpacking finished
    private static final String BASE = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/", NAME = "ubuntu-base-24.04.5-base-";
    /** Chip as the app's library folder names it, as Ubuntu names it, and the checksum of its archive. */
    private static final String[][] CHIPS = {{"arm64", "arm64", "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"}, {"arm", "armhf", "4fcee4d278f1c5232e085a021a85e4c6cef3853557a88d98ff380b5e5d5841bb"}, {"x86_64", "amd64", "e77b6f10c2590cef872b33ee9f635a0e3fd1f57fb074c0e52b5c7f56147a0c86"}};
    private static FileObserver door;
    /** Music sent from Linux by sith-loop, until Synthia takes it. */
    static volatile String loop;

    /** By its real name: Android calls it /data/user/0 and /data/data, and proot's stand-ins for hard links only work under one. */
    static File home(Context c) { File f = new File(c.getFilesDir(), "linux"); try { return f.getCanonicalFile(); } catch (IOException e) { return f; } }
    static File root(Context c) { return new File(home(c), "root"); }
    static boolean installed(Context c) { return new File(root(c), MARK).isFile(); }

    /** Unpacks Linux if it isn't there. Keeps /root when the rest is replaced. Only one tab at a time. */
    static synchronized void install(Context c, Say say) throws IOException {
        File root = root(c);
        if (!installed(c)) {
            if (home(c).getParentFile().getUsableSpace() < 700L << 20) throw new IOException("Linux needs 700 MB of free space");
            home(c).mkdirs(); File pack = new File(home(c), "base.tgz"); fetch(c, pack, say);
            File fresh = new File(home(c), "new"); wipe(fresh); say.line("Unpacking\r\n");
            try (InputStream in = Files.newInputStream(pack.toPath())) { Unpack.tgz(in, fresh, n -> say.line("\r" + n + " files")); }
            say.line("\r\n"); base(fresh); pack.delete();
            File mine = new File(root, "root"); if (mine.isDirectory()) { wipe(new File(fresh, "root")); if (!mine.renameTo(new File(fresh, "root"))) throw new IOException("Your home folder couldn't be kept, so nothing was changed"); }
            put(new File(fresh, MARK), "ubuntu 24.04.5\n", false);
            wipe(root); if (!fresh.renameTo(root)) throw new IOException("Linux couldn't be put in place");
        }
        tools(c, root); key(c); knock(c, root); DeathStar.changed(c);
    }
    /** What Sith OS and Revan know each other by. Made once, kept in the app's own folder, shown to Linux as /run/sith/revan.key. */
    static synchronized byte[] key(Context c) {
        File f = new File(home(c), "run/revan.key"); byte[] k = Revan.hex(get(f)); if (k != null && k.length == 32) return k; k = new byte[32]; new java.security.SecureRandom().nextBytes(k); StringBuilder s = new StringBuilder(); for (byte b : k) s.append(String.format("%02x", b)); try { put(f, s.toString(), false); } catch (IOException ignored) {} return k;
    }
    /** Makes the next start unpack Linux again. The home folder stays. */
    static synchronized void reset(Context c) { new File(root(c), MARK).delete(); }

    private static String[] chip(Context c) throws IOException { String n = new File(c.getApplicationInfo().nativeLibraryDir).getName(); for (String[] x : CHIPS) if (x[0].equals(n)) return x; throw new IOException("There's no Linux for this phone's chip (" + n + ")"); }
    /** Downloads the base system for this chip, going on where a broken download stopped, and checks it. */
    private static void fetch(Context c, File to, Say say) throws IOException {
        String[] chip = chip(c); String name = NAME + chip[1] + ".tar.gz", sum = chip[2];
        if (to.isFile() && sha(to).equals(sum)) return;
        say.line("Getting Sith Linux, about 30 MB. This happens once.\r\n"); IOException last = null;
        for (int go = 0; go < 6; go++) {
            try {
                int code = part(BASE + name, to, say);
                if (code == 404) { // this release is gone: take the newest, checked against Ubuntu's own list
                    String[] l = newest(chip[1]); if (name.equals(l[0])) throw new IOException("Ubuntu's server doesn't have the download"); name = l[0]; sum = l[1]; to.delete(); continue;
                }
                if (sha(to).equals(sum)) { say.line("\r100%     \r\n"); return; }
                to.delete(); last = new IOException("The download arrived damaged. Try again");
            } catch (java.net.UnknownHostException e) { last = new IOException("No internet connection. Linux needs it the first time"); }
            catch (IOException e) { last = e.getMessage() != null && e.getMessage().startsWith("Ubuntu") ? e : new IOException("The download keeps stopping. Try again: it goes on where it was"); }
            try { Thread.sleep(1500L * (go + 1)); } catch (InterruptedException e) { throw new IOException("Stopped"); }
        }
        throw last == null ? new IOException("The download failed. Try again") : last;
    }
    private static int part(String url, File to, Say say) throws IOException {
        long have = to.length(); java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection(); h.setConnectTimeout(20000); h.setReadTimeout(30000); h.setRequestProperty("Accept-Encoding", "identity"); if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
        try {
            int code = h.getResponseCode(); if (code == 404 || code == 416) { if (code == 416) return 200; return code; } if (code != 200 && code != 206) throw new IOException("Answer " + code);
            boolean on = code == 206; if (!on) have = 0; long all = have + h.getContentLengthLong(); int shown = -1;
            try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(to, on)) { byte[] b = new byte[1 << 16]; for (int k; (k = in.read(b)) > 0; ) { o.write(b, 0, k); have += k; int p = all > 0 ? (int) (have * 100 / all) : 0; if (p != shown && p < 100) { shown = p; say.line("\r" + p + "%"); } } }
            if (all > 0 && have < all) throw new IOException("Cut off"); return 200;
        } finally { h.disconnect(); }
    }
    private static String[] newest(String arch) throws IOException {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(BASE + "SHA256SUMS").openConnection(); h.setConnectTimeout(20000); h.setReadTimeout(30000); String[] best = null; int top = -1;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8))) { for (String l; (l = r.readLine()) != null; ) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9a-f]{64}) \\*?(ubuntu-base-24\\.04(?:\\.(\\d+))?-base-" + arch + "\\.tar\\.gz)").matcher(l.trim()); if (m.matches()) { int v = m.group(3) == null ? 0 : Integer.parseInt(m.group(3)); if (v > top) { top = v; best = new String[]{m.group(2), m.group(1)}; } } } } finally { h.disconnect(); }
        if (best == null) throw new IOException("Ubuntu's server doesn't have the download"); return best;
    }
    private static String sha(File f) throws IOException { try (InputStream in = Files.newInputStream(f.toPath())) { java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256"); byte[] b = new byte[1 << 16]; for (int k; (k = in.read(b)) > 0; ) d.update(b, 0, k); StringBuilder s = new StringBuilder(); for (byte x : d.digest()) s.append(String.format("%02x", x)); return s.toString(); } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); } }

    private static void base(File r) throws IOException {
        put(new File(r, "etc/resolv.conf"), "nameserver 1.1.1.1\nnameserver 8.8.8.8\n", false);
        put(new File(r, "etc/hosts"), "127.0.0.1 localhost sith\n::1 localhost ip6-localhost\n", false); put(new File(r, "etc/hostname"), "sith\n", false);
        put(new File(r, "etc/apt/apt.conf.d/99sith"), "APT::Sandbox::User \"root\";\nAPT::Install-Recommends \"false\";\nAcquire::Retries \"4\";\nAcquire::Languages \"none\";\n", false);
        put(new File(r, "etc/dpkg/dpkg.cfg.d/99sith"), "path-exclude=/usr/share/man/*\npath-exclude=/usr/share/doc/*\npath-include=/usr/share/doc/*/copyright\nforce-unsafe-io\n", false);
        // a service can't start here, and a package shouldn't fail over it
        put(new File(r, "usr/sbin/policy-rc.d"), "#!/bin/sh\nexit 101\n", true);
        new File(r, "var/lib/proot/l2s").mkdirs();
    }
    /** The launcher's own commands, fresh with every version of the app. */
    private static void tools(Context c, File r) throws IOException {
        String v; try { v = String.valueOf(c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime); } catch (Exception e) { v = "?"; }
        File stamp = new File(r, "var/lib/sith/tools"); if (v.equals(get(stamp))) return;
        String[] l = c.getAssets().list("linux/bin"); if (l == null || l.length == 0) throw new IOException("This build of Sith OS has no Linux tools");
        for (String n : l) {
            boolean stub = n.endsWith(".stub"); File f = new File(r, "usr/local/bin/" + (stub ? n.substring(0, n.length() - 5) : n));
            if (stub && Files.isSymbolicLink(f.toPath())) continue; // the real one is installed
            copy(c, "linux/bin/" + n, f); f.setExecutable(true, false);
        }
        File sk = new File(r, "usr/local/share/sith/skills"); wipe(sk); tree(c, "linux/skills", sk);
        copy(c, "linux/profile.sh", new File(r, "etc/profile.d/sith.sh"));
        File rc = new File(r, "root/.bashrc"); String now = get(rc); if (!now.contains("# sith prompt")) put(rc, now + "\nPS1='\\[\\e[38;5;197m\\]sith\\[\\e[0m\\] \\w \\$ ' # sith prompt\n", false); put(stamp, v, false);
    }
    /** What Linux asks of the phone: a file in /run/sith holding a web link, or a request to pick a file. */
    private static void knock(final Context c, File r) {
        final File d = new File(home(c), "run"); d.mkdirs(); if (door != null) return; final Context app = c.getApplicationContext(); final Handler main = new Handler(Looper.getMainLooper());
        door = new FileObserver(d.getPath(), FileObserver.MOVED_TO) { @Override public void onEvent(int e, String n) {
            if (!"open".equals(n)) return; File f = new File(d, "open"); final String s = get(f); f.delete();
            main.post(() -> { try {
                if (s.startsWith("import:")) app.startActivity(new Intent(app, MainActivity.class).putExtra("pick", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                else if (s.startsWith("loop:") && s.length() < 64000) { loop = s.substring(5); app.startActivity(new Intent(app, MainActivity.class).putExtra("open", "synthia").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                else if (s.startsWith("https://") || s.startsWith("http://")) app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(s)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException ignored) {} });
        } };
        door.startWatching();
    }
    /** A picked file goes to ~/import; sith-import waits for its name. Off the main thread. */
    static void arrived(Context c, Uri u, String name) {
        String n = name == null ? "" : name.replaceAll("[/\\\\\\p{Cntrl}]", "_"); File done = new File(home(c), "run/imported");
        try { if (u == null) n = ""; else { if (n.isEmpty() || n.startsWith(".")) n = "file" + n; File f = new File(root(c), "root/import/" + n); f.getParentFile().mkdirs(); try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(f)) { if (in == null) throw new IOException(); byte[] b = new byte[1 << 16]; for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k); } } } catch (IOException | RuntimeException e) { n = ""; }
        try { File t = new File(home(c), "run/.imported"); put(t, n, false); t.renameTo(done); } catch (IOException ignored) {}
    }

    /** A shell on a terminal of its own, speaking TermClient's frames. */
    static Process start(Context c, String command, int cols, int rows) throws IOException { return launch(c, command, cols, rows, null); }
    /** Runs a login shell line without a terminal, its words in $1, $2 and so on, so nothing the user typed is read as a command. */
    static Process quiet(Context c, String line, String... words) throws IOException { List<String> a = new ArrayList<>(Arrays.asList("/bin/bash", "-lc", line, "sith")); a.addAll(Arrays.asList(words)); return launch(c, null, 0, 0, a); }
    /** A program has been installed into the home folder. */
    static boolean has(Context c, String program) { return Files.exists(new File(root(c), "root/.local/bin/" + program).toPath(), LinkOption.NOFOLLOW_LINKS); }
    static boolean ready(Context c) { return installed(c) && new File(root(c), "var/lib/sith/ready").isFile(); }
    private static Process launch(Context c, String command, int cols, int rows, List<String> plain) throws IOException {
        File lib = new File(c.getApplicationInfo().nativeLibraryDir), h = home(c), r = root(c), tmp = new File(h, "tmp"), proc = new File(h, "proc"); tmp.mkdirs(); proc.mkdirs();
        File pty = new File(lib, "libsithpty.so"), proot = new File(lib, "libproot.so"); if (!pty.canExecute() || !proot.canExecute()) throw new IOException("This phone didn't unpack the Linux parts of Sith OS");
        List<String> a = new ArrayList<>(Arrays.asList(pty.getPath(), "" + cols, "" + rows, proot.getPath(), "--kill-on-exit", "--link2symlink", "-0", "-r", r.getPath(), "-b", "/dev", "-b", "/proc", "-b", "/sys"));
        // Android hides these from apps, and programs stumble without them
        String[][] fake = {{"stat", "cpu  100 0 100 100000 0 0 0 0 0 0\n" + cpus() + "ctxt 1\nbtime 1700000000\nprocesses 1\nprocs_running 1\nprocs_blocked 0\n"}, {"uptime", "1000.00 1000.00\n"}, {"loadavg", "0.10 0.10 0.10 1/100 1000\n"}, {"version", "Linux version 5.15.0 (sith@sith) #1 SMP PREEMPT\n"}, {"vmstat", "nr_free_pages 100000\npgpgin 1\npgpgout 1\npswpin 0\npswpout 0\n"}};
        for (String[] f : fake) { File real = new File("/proc/" + f[0]); boolean ok; try (InputStream in = Files.newInputStream(real.toPath())) { ok = in.read() >= 0; } catch (IOException | SecurityException e) { ok = false; } if (ok) continue; File x = new File(proc, f[0]); if (!x.isFile()) put(x, f[1], false); a.add("-b"); a.add(x.getPath() + ":/proc/" + f[0]); }
        new File(h, "run").mkdirs(); new File(r, "run/sith").mkdirs(); new File(r, "sdcard").mkdirs();
        a.addAll(Arrays.asList("-b", tmp.getPath() + ":/tmp", "-b", tmp.getPath() + ":/dev/shm", "-b", new File(h, "run").getPath() + ":/run/sith"));
        if (new File("/storage/emulated/0").canRead()) { a.add("-b"); a.add("/storage/emulated/0:/sdcard"); }
        a.addAll(Arrays.asList("-w", "/root", "/usr/bin/env", "-i", "HOME=/root", "USER=root", "LOGNAME=root", "SHELL=/bin/bash", "LANG=C.UTF-8", "TERM=xterm-256color", "COLORTERM=truecolor", "TZ=" + TimeZone.getDefault().getID(), "TMPDIR=/tmp", "PATH=/root/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"));
        if (plain != null) { a.subList(0, 3).clear(); a.addAll(plain); } else if (command == null || command.trim().isEmpty()) a.addAll(Arrays.asList("/bin/bash", "-l")); else a.addAll(Arrays.asList("/bin/bash", "-c", "bash -lc \"$1\"; exec bash -l", "--", command.trim()));
        groups(r); ProcessBuilder b = new ProcessBuilder(a); b.directory(h); Map<String, String> e = b.environment(); e.remove("LD_PRELOAD");
        e.put("LD_LIBRARY_PATH", lib.getPath()); e.put("PROOT_LOADER", new File(lib, "libproot-loader.so").getPath()); e.put("PROOT_TMP_DIR", tmp.getPath()); e.put("PROOT_L2S_DIR", new File(r, "var/lib/proot/l2s").getPath());
        b.redirectError(new File(h, plain == null ? "error.txt" : "quiet.txt")); if (plain != null) b.redirectInput(new File("/dev/null")); return b.start();
    }
    /** Gives Android's group numbers names, or every shell starts with complaints about them. */
    private static void groups(File r) {
        File f = new File(r, "etc/group"); String have = get(f); if (have.isEmpty()) return; StringBuilder add = new StringBuilder();
        for (String l : get(new File("/proc/self/status")).split("\n")) if (l.startsWith("Groups:")) for (String g : l.substring(7).trim().split("\\s+")) if (!g.isEmpty() && !have.contains(":" + g + ":")) add.append("android_").append(g).append(":x:").append(g).append(":\n");
        String me = "" + android.os.Process.myUid(); if (!have.contains(":" + me + ":")) add.append("android_").append(me).append(":x:").append(me).append(":\n");
        if (add.length() > 0) try (FileOutputStream o = new FileOutputStream(f, true)) { o.write(add.toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException ignored) {}
    }
    private static String cpus() { StringBuilder s = new StringBuilder(); for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) s.append("cpu").append(i).append(" 10 0 10 10000 0 0 0 0 0 0\n"); return s.toString(); }
    static String quietError(Context c) { String s = get(new File(home(c), "quiet.txt")).trim(); return s.length() > 600 ? s.substring(s.length() - 600) : s; }
    static String lastError(Context c) { String s = get(new File(home(c), "error.txt")).trim(); return s.length() > 300 ? s.substring(s.length() - 300) : s; }

    /** A folder of the app's files, with what is in it. */
    private static void tree(Context c, String asset, File to) throws IOException { String[] l = c.getAssets().list(asset); if (l == null || l.length == 0) { copy(c, asset, to); return; } for (String n : l) tree(c, asset + "/" + n, new File(to, n)); }
    private static void copy(Context c, String asset, File to) throws IOException { to.getParentFile().mkdirs(); File t = new File(to.getPath() + ".new"); try (InputStream in = c.getAssets().open(asset); OutputStream o = new FileOutputStream(t)) { byte[] b = new byte[1 << 15]; for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k); } if (!t.renameTo(to)) throw new IOException("Linux's tools couldn't be written"); }
    private static void put(File f, String s, boolean run) throws IOException { f.getParentFile().mkdirs(); Files.deleteIfExists(f.toPath()); try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } if (run) f.setExecutable(true, false); }
    private static String get(File f) { try { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); } catch (IOException e) { return ""; } }
    /** Deletes a tree without following links out of it. */
    private static void wipe(File f) throws IOException { Path p = f.toPath(); if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) return; if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) { f.setWritable(true); f.setExecutable(true); File[] l = f.listFiles(); if (l != null) for (File x : l) wipe(x); } Files.delete(p); }
    private Linux() {}
}
