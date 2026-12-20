package com.sith.os;

import android.content.Context;
import android.os.Environment;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Copies of everything the user made in Synthia: the open song, the saved ones, their own synth sounds, kits and audio clips.
 * They lie in Music/Synthia/Backups, outside the app, so they outlive an update and even the app itself.
 */
final class SynthVault {
    private static final String NOW = "synthia", TITLE = "synthiaTitle", SONGS = "synthiaSongs", MINE = "synthiaSounds", LAST = "synthiaVaultMark", WHEN = "synthiaVaultWhen", FOR = "synthiaVaultFor";
    /** A backup is made before the first run of each of these. */
    private static final int VERSION = 44, KEEP = 12; private static final long MOST = 400L << 20;
    private static final ExecutorService work = Executors.newSingleThreadExecutor();
    interface Done { void with(File f, String why); }

    /** The folder outside the app, or one the app may always use when the phone doesn't allow that. */
    static File dir(Context c) {
        if (Star.phoneAllowed(c)) { File d = new File(Environment.getExternalStorageDirectory(), "Music/Synthia/Backups"); if (d.isDirectory() || d.mkdirs()) return d; }
        File d = new File(c.getFilesDir(), "synthia-backups"); d.mkdirs(); return d;
    }
    static boolean outside(Context c) { return !dir(c).getPath().startsWith(c.getFilesDir().getPath()); }
    /** All there is, as text, the way the app keeps it. */
    static String text(Store s) {
        try { return new JSONObject().put("synthia", 1).put("now", s.object(NOW)).put("title", s.get(TITLE, "")).put("songs", s.object(SONGS)).put("sounds", s.object(MINE)).toString(); } catch (JSONException e) { return ""; }
    }
    /** Before the first run of a new version, whatever it may do. */
    static void guard(Context c, Store s) { if (s.get(FOR, 0) >= VERSION) return; if (s.object(NOW).length() == 0 && s.object(SONGS).length() == 0) { s.put(FOR, VERSION); return; } make(c, s, "before update", (f, why) -> { if (f != null) s.put(FOR, VERSION); }); }
    /** Quietly, when something changed since the last copy. */
    static void auto(Context c, Store s, boolean soon) {
        String t = text(s); if (t.isEmpty() || mark(t).equals(s.get(LAST, ""))) return; long last = 0; try { last = Long.parseLong(s.get(WHEN, "0")); } catch (NumberFormatException ignored) {}
        if (!soon && System.currentTimeMillis() - last < 3 * 3600000L) return; make(c, s, "auto", null);
    }
    private static String mark(String t) { return t.length() + ":" + t.hashCode(); }
    /** Done is called on the vault's own thread, with no file and a reason when it failed. */
    static void make(Context c, final Store s, final String kind, final Done done) {
        final Context app = c.getApplicationContext(); final String t = text(s);
        work.execute(() -> {
            File f = null; String why = "";
            try {
                if (t.isEmpty()) throw new IOException("The songs can't be read"); String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.US).format(new java.util.Date());
                File d = dir(app), tmp = new File(d, "backup.tmp"); f = new File(d, "Synthia " + stamp + " " + kind + ".zip");
                try (FileOutputStream o = new FileOutputStream(tmp)) { pack(t, app.getFilesDir(), o); o.getFD().sync(); }
                try (InputStream i = new FileInputStream(tmp)) { if (!t.equals(unpack(i, null))) throw new IOException("The copy doesn't match"); }
                if (!tmp.renameTo(f)) throw new IOException("The phone refused the file"); s.put(LAST, mark(t)); s.put(WHEN, "" + System.currentTimeMillis()); prune(d);
            } catch (IOException | RuntimeException e) { f = null; why = e.getMessage() == null ? "The storage may be full" : e.getMessage(); }
            if (done != null) done.with(f, why);
        });
    }
    /** Only the quiet copies are thrown away, oldest first. */
    private static void prune(File d) { File[] l = d.listFiles((x, n) -> n.startsWith("Synthia ") && n.endsWith(" auto.zip")); if (l == null) return; Arrays.sort(l); for (int i = 0; i < l.length - KEEP; i++) l[i].delete(); }
    /** Newest first. */
    static List<File> list(Context c) { List<File> a = new ArrayList<>(); File[] l = dir(c).listFiles((x, n) -> n.startsWith("Synthia ") && n.endsWith(".zip")); if (l != null) { Arrays.sort(l); for (int i = l.length - 1; i >= 0; i--) a.add(l[i]); } return a; }

    static void pack(String text, File home, OutputStream o) throws IOException {
        ZipOutputStream z = new ZipOutputStream(o); z.putNextEntry(new ZipEntry("songs.json")); z.write(text.getBytes(StandardCharsets.UTF_8)); z.closeEntry();
        File[] clips = new File(home, "clips").listFiles(); if (clips != null) for (File f : clips) if (f.isFile()) add(z, "clips/" + f.getName(), f);
        File[] kits = new File(home, "kits").listFiles(); if (kits != null) for (File k : kits) { File[] in = k.listFiles(); if (in != null) for (File f : in) if (f.isFile() && !f.getName().endsWith(".tmp")) add(z, "kits/" + k.getName() + "/" + f.getName(), f); }
        z.finish();
    }
    private static void add(ZipOutputStream z, String n, File f) throws IOException { if (!okay(n)) return; z.putNextEntry(new ZipEntry(n)); try (InputStream i = new FileInputStream(f)) { byte[] b = new byte[1 << 16]; for (int r; (r = i.read(b)) > 0; ) z.write(b, 0, r); } z.closeEntry(); }
    /** Nothing but the names this class writes, so a strange file can't reach elsewhere. */
    private static boolean okay(String n) { return n.matches("clips/[a-z0-9]+\\.pcm|kits/[a-z0-9]+/(kit\\.json|pad[0-7]\\.pcm)"); }
    /** The text of a backup, or null; its sound files go to home unless that is null. What is already there is never replaced. */
    static String unpack(InputStream in, File home) throws IOException {
        String text = null; long all = 0; java.util.Set<String> kept = new java.util.HashSet<>(); ZipInputStream z = new ZipInputStream(in); byte[] b = new byte[1 << 16];
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            String n = e.getName(); boolean songs = n.equals("songs.json"); if (!songs && (home == null || !okay(n))) { while (z.read(b) > 0) ; continue; }
            if (songs) { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); for (int r; (r = z.read(b)) > 0; ) { if ((all += r) > MOST) throw new IOException("That backup is too big"); o.write(b, 0, r); } text = new String(o.toByteArray(), StandardCharsets.UTF_8); continue; }
            File f = new File(home, n), d = f.getParentFile(); boolean kit = n.startsWith("kits/"); if (kit ? d.isDirectory() && !kept.contains(d.getName()) : f.exists()) { while (z.read(b) > 0) ; continue; }
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("No room for the sounds"); if (kit) kept.add(d.getName()); File t = new File(d, "in.tmp");
            try (FileOutputStream o = new FileOutputStream(t)) { for (int r; (r = z.read(b)) > 0; ) { if ((all += r) > MOST) throw new IOException("That backup is too big"); o.write(b, 0, r); } } if (!t.renameTo(f)) throw new IOException("No room for the sounds");
        }
        return text;
    }
    interface Got { void with(JSONObject o, String why); }
    static void read(Context c, final File f, final Got got) {
        final File home = c.getApplicationContext().getFilesDir();
        work.execute(() -> { JSONObject o = null; String why = ""; try (InputStream i = new FileInputStream(f)) { String t = unpack(i, home); o = t == null ? null : new JSONObject(t); if (o == null || o.optInt("synthia") != 1) { o = null; why = "That isn't a Synthia backup"; } } catch (IOException | JSONException | RuntimeException e) { o = null; why = "That backup can't be read"; } got.with(o, why); });
    }
    /** Adds the songs or sounds of a backup to those there are. One of the same name that differs comes in under another name. Returns how many were added. */
    static int merge(JSONObject into, JSONObject from) throws JSONException {
        int n = 0; if (from == null) return 0;
        for (Iterator<String> i = from.keys(); i.hasNext(); ) { String k = i.next(), as = k; JSONObject x = from.optJSONObject(k); if (x == null) continue; String t = x.toString(); boolean there = false; for (int q = 1; into.has(as); q++) { if (t.equals(String.valueOf(into.opt(as)))) { there = true; break; } as = k + (q == 1 ? " (backup)" : " (backup " + q + ")"); } if (there) continue; into.put(as, x); n++; }
        return n;
    }
    private SynthVault() {}
}
