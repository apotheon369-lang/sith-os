package com.sith.os;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;

/** What Death Star can do with files in its zones: the phone's storage, Sith Linux, and Android through Revan. All of it off the main thread. */
final class Star {
    static final int PHONE = 0, HOME = 1, CORE = 2, BRIDGE = 3; static final String[] NAMES = {"Phone storage", "Linux home", "Linux core", "Bridge root"};
    static final String PHONE_ROOT = "/storage/emulated/0"; private static final String TRASH = "starTrash"; private static final long KEEP = 30L * 86400000;
    static final class Item { String name, path, from; int zone; boolean dir, link; long size, time; @Override public boolean equals(Object o) { return o instanceof Item && ((Item) o).zone == zone && ((Item) o).path.equals(path); } @Override public int hashCode() { return path.hashCode(); } }
    interface Tell { /** Bytes so far; false stops. */ boolean at(long bytes); }

    static String top(int zone) { return zone == PHONE ? PHONE_ROOT : zone == HOME ? "/root" : "/"; }
    static boolean linux(int z) { return z == HOME || z == CORE; }
    static boolean phoneAllowed(Context c) { return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager() : c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED; }
    /** Copies of bridge files, made so that other apps can open them. */
    static File shelf(Context c) { File f = new File(c.getCacheDir(), "star"); f.mkdirs(); return f; }

    /** Whether things inside this folder may be made, moved and deleted. */
    static boolean open(int zone, String dir) {
        if (zone == PHONE) return dir.equals(PHONE_ROOT) || dir.startsWith(PHONE_ROOT + "/"); if (linux(zone)) return DeathStar.freeIn(dir);
        for (String s : new String[]{"/sdcard", "/storage/emulated/0", "/data/local/tmp"}) if (dir.equals(s) || dir.startsWith(s + "/")) return true; return false;
    }
    private static void must(int zone, String dir) throws IOException { if (!open(zone, dir)) throw new IOException(zone == BRIDGE ? "That belongs to Android itself" : "That belongs to Linux itself"); }
    private static File file(Context c, int zone, String path, boolean last) throws IOException { if (zone == PHONE) return new File(path); return DeathStar.find(DeathStar.base(c), path, last).toFile(); }
    private static void sh(Context c, String... cmd) throws IOException { Revan.Out o = Revan.run(Linux.key(c), cmd); if (o.code != 0) { String e = o.error.trim(); throw new IOException(e.contains("ermission denied") || e.contains("not permitted") || e.contains("Read-only") ? "Android doesn't allow that" : e.isEmpty() ? "It didn't work" : e.substring(Math.max(0, e.lastIndexOf('\n') + 1))); } }

    // ---------------------------------------------------------------- looking

    static List<Item> list(Context c, int zone, String dir) throws IOException {
        List<Item> r = new ArrayList<>();
        if (zone == BRIDGE) { for (Revan.Entry e : Revan.list(Linux.key(c), dir)) { Item i = item(zone, DeathStar.join(dir, e.name), e.name); i.dir = e.dir; i.link = e.link; i.size = e.size; i.time = e.time; r.add(i); } return r; }
        String[] l = file(c, zone, dir, true).list(); if (l == null) throw new IOException(zone == PHONE ? "Android keeps this folder closed. Bridge root may open it" : "The folder can't be opened");
        for (String n : l) { if (n.startsWith(".l2s.")) continue; Item i = item(zone, DeathStar.join(dir, n), n); File f; try { f = file(c, zone, i.path, true); } catch (IOException e) { continue; } i.link = zone != PHONE && Files.isSymbolicLink(file(c, zone, i.path, false).toPath()); i.dir = f.isDirectory(); i.size = f.length(); i.time = f.lastModified(); r.add(i); }
        return r;
    }
    static Item item(int zone, String path, String name) { Item i = new Item(); i.zone = zone; i.path = path; i.name = name; return i; }
    static List<Item> search(Context c, int zone, String dir, String words, Iterator<Boolean> going) {
        List<Item> r = new ArrayList<>(); String w = words.toLowerCase(Locale.ROOT); ArrayDeque<String> d = new ArrayDeque<>(); d.add(dir); long end = System.currentTimeMillis() + 12000;
        while (!d.isEmpty() && r.size() < 300 && System.currentTimeMillis() < end && going.hasNext()) { List<Item> l; try { l = list(c, zone, d.poll()); } catch (IOException e) { continue; } for (Item i : l) { if (i.name.toLowerCase(Locale.ROOT).contains(w)) r.add(i); if (i.dir && !i.link && !(i.path.equals("/proc") || i.path.equals("/sys") || i.path.equals("/dev"))) d.add(i.path); } } return r;
    }
    static final String[] KINDS = {"Photos", "Videos", "Music", "Documents", "Apps", "Biggest"};
    /** What Android's own index knows, newest first; the biggest by size. */
    static List<Item> kind(Context c, int k) {
        String t = MediaStore.Files.FileColumns.MEDIA_TYPE, m = MediaStore.Files.FileColumns.MIME_TYPE, w = k == 0 ? t + "=1" : k == 1 ? t + "=3" : k == 2 ? t + "=2" : k == 3 ? "(" + m + " LIKE 'text/%' OR " + m + "='application/pdf' OR " + m + " LIKE 'application/%word%' OR " + m + " LIKE 'application/%sheet%' OR " + m + " LIKE 'application/%excel%' OR " + m + " LIKE 'application/%presentation%' OR " + m + "='application/epub+zip')" : k == 4 ? "(" + m + "='application/vnd.android.package-archive' OR _data LIKE '%.apk')" : "_size>20000000";
        List<Item> r = new ArrayList<>(); try (Cursor q = c.getContentResolver().query(MediaStore.Files.getContentUri("external"), new String[]{"_data", "_size", "date_modified"}, w, null, k == 5 ? "_size DESC" : "date_modified DESC")) { while (q != null && r.size() < 600 && q.moveToNext()) { String p = q.getString(0); if (p == null || !p.startsWith(PHONE_ROOT + "/") || p.contains("/.deathstar/")) continue; File f = new File(p); if (!f.isFile()) continue; Item i = item(PHONE, p, f.getName()); i.size = f.length(); i.time = f.lastModified(); r.add(i); } } catch (RuntimeException ignored) {} return r;
    }

    // ---------------------------------------------------------------- reading and writing

    static InputStream read(Context c, Item i) throws IOException { return i.zone == BRIDGE ? Revan.read(Linux.key(c), i.path) : new FileInputStream(file(c, i.zone, i.path, true)); }
    static void save(Context c, Item i, byte[] b) throws IOException {
        if (i.zone == BRIDGE) { must(i.zone, DeathStar.parent(i.path)); Revan.Sink s = Revan.write(Linux.key(c), i.path); try { s.write(b, 0, b.length); s.close(); } finally { s.drop(); } return; }
        File f = file(c, i.zone, i.path, true), t = new File(f.getPath() + ".star"); boolean x = f.canExecute(); try { try (FileOutputStream o = new FileOutputStream(t)) { o.write(b); o.getFD().sync(); } if (x) t.setExecutable(true, false); if (!t.renameTo(f)) throw new IOException("It couldn't be saved"); } finally { t.delete(); } seen(c, i.zone, f.getPath());
    }
    static void folder(Context c, int zone, String dir, String name) throws IOException { named(name); must(zone, dir); if (zone == BRIDGE) sh(c, "mkdir", "--", DeathStar.join(dir, name)); else { File f = new File(file(c, zone, dir, true), name); if (f.exists()) throw new IOException("There is one with that name already"); if (!f.mkdir()) throw new IOException("It couldn't be made"); } }
    static void note(Context c, int zone, String dir, String name) throws IOException { named(name); must(zone, dir); if (taken(c, zone, dir, name)) throw new IOException("There is one with that name already"); save(c, item(zone, DeathStar.join(dir, name), name), new byte[0]); }
    static void rename(Context c, Item i, String name) throws IOException { named(name); String dir = DeathStar.parent(i.path); must(i.zone, dir); if (name.equals(i.name)) return; if (taken(c, i.zone, dir, name)) throw new IOException("There is one with that name already"); if (i.zone == BRIDGE) sh(c, "mv", "--", i.path, DeathStar.join(dir, name)); else { File f = file(c, i.zone, i.path, false), t = new File(f.getParentFile(), name); Files.move(f.toPath(), t.toPath()); seen(c, i.zone, f.getPath()); seen(c, i.zone, t.getPath()); } }
    private static void named(String n) throws IOException { if (n.isEmpty() || n.equals(".") || n.equals("..") || n.indexOf('/') >= 0 || n.indexOf('\0') >= 0) throw new IOException("That name can't be used"); }
    private static boolean taken(Context c, int zone, String dir, String n) throws IOException { if (zone != BRIDGE) return Files.exists(new File(file(c, zone, dir, true), n).toPath(), LinkOption.NOFOLLOW_LINKS); for (Revan.Entry e : Revan.list(Linux.key(c), dir)) if (e.name.equals(n)) return true; return false; }
    private static String unused(Context c, int zone, String dir, String want) throws IOException { if (zone != BRIDGE) return DeathStar.unused(file(c, zone, dir, true).toPath(), want); int d = want.lastIndexOf('.'); String a = d > 0 ? want.substring(0, d) : want, b = d > 0 ? want.substring(d) : "", n = want; for (int k = 1; taken(c, zone, dir, n); k++) n = a + " (" + k + ")" + b; return n; }

    /** Copies or moves into a folder of any zone. A moved original goes only once its copy is whole. Returns how many links to folders were left out. */
    static int put(Context c, Item i, int zone, String dir, boolean move, Tell t) throws IOException {
        must(zone, dir); if (move) must(i.zone, DeathStar.parent(i.path)); boolean near = i.zone == zone || linux(i.zone) && linux(zone);
        if (i.dir && near && (dir.equals(i.path) || dir.startsWith(i.path + "/"))) throw new IOException("A folder can't go into itself"); if (move && near && DeathStar.parent(i.path).equals(dir)) return 0; String to = DeathStar.join(dir, unused(c, zone, dir, i.name));
        if (near && move) { if (zone == BRIDGE) sh(c, "mv", "--", i.path, to); else { File a = file(c, i.zone, i.path, false), b = file(c, zone, to, false); Files.move(a.toPath(), b.toPath()); seen(c, zone, a.getPath()); seen(c, zone, b.getPath()); } return 0; }
        if (near && zone == BRIDGE) { sh(c, "cp", "-a", "--", i.path, to); return 0; } if (near && linux(zone)) { Path a = file(c, i.zone, i.path, false).toPath(); DeathStar.copy(a, file(c, zone, to, false).toPath()); return 0; }
        long[] n = {0}; int[] left = {0}; try { across(c, i, zone, to, n, left, t); } catch (IOException e) { try { gone(c, zone, to); } catch (IOException ignored) {} throw e; } if (move && left[0] == 0) gone(c, i.zone, i.path); return left[0];
    }
    private static void across(Context c, Item i, int zone, String to, long[] n, int[] left, Tell t) throws IOException {
        if (i.dir) { if (i.link) { left[0]++; return; } if (zone == BRIDGE) sh(c, "mkdir", "--", to); else if (!file(c, zone, to, true).mkdir()) throw new IOException("A folder couldn't be made"); for (Item x : list(c, i.zone, i.path)) across(c, x, zone, DeathStar.join(to, x.name), n, left, t); return; }
        File f = zone == BRIDGE ? null : file(c, zone, to, true); Revan.Sink s = zone == BRIDGE ? Revan.write(Linux.key(c), to) : null;
        try (InputStream in = read(c, i)) { OutputStream o = s != null ? s : new FileOutputStream(f); try { byte[] b = new byte[1 << 16]; for (int k; (k = in.read(b)) > 0; ) { o.write(b, 0, k); n[0] += k; if (!t.at(n[0])) throw new IOException("Stopped"); } if (s != null) s.close(); } finally { if (s != null) s.drop(); else o.close(); } }
        if (f != null) { f.setLastModified(i.time); if (linux(zone) && i.zone != PHONE && i.name.endsWith(".sh")) f.setExecutable(true, false); seen(c, zone, f.getPath()); }
    }
    /** Deletes for good. */
    static void gone(Context c, int zone, String path) throws IOException { must(zone, DeathStar.parent(path)); if (zone == BRIDGE) { sh(c, "rm", "-rf", "--", path); return; } File f = file(c, zone, path, false); if (Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS)) DeathStar.wipe(f.toPath()); seen(c, zone, f.getPath()); }
    private static void seen(Context c, int zone, String path) { if (zone == PHONE) android.media.MediaScannerConnection.scanFile(c.getApplicationContext(), new String[]{path}, null, null); }

    // ---------------------------------------------------------------- the trash: thirty days to change your mind

    private static String bin(int zone) { return (zone == PHONE ? PHONE_ROOT : "/root") + "/.deathstar"; }
    /** To the trash, or for good when the zone has none (the bridge). */
    static void drop(Context c, Store st, Item i) throws IOException {
        if (i.zone == BRIDGE) { gone(c, i.zone, i.path); return; } must(i.zone, DeathStar.parent(i.path)); File d = file(c, i.zone, bin(i.zone), true); d.mkdirs(); new File(d, ".nomedia").createNewFile(); File a = file(c, i.zone, i.path, false); String n; int k = 0; do n = (System.currentTimeMillis() + k++) + "~" + i.name; while (new File(d, n).exists());
        synchronized (Star.class) { JSONObject o = st.object(TRASH); try { o.put(i.zone == PHONE ? "p/" + n : "l/" + n, i.path); } catch (JSONException ignored) {} st.put(TRASH, o); } Files.move(a.toPath(), new File(d, n).toPath()); seen(c, i.zone, a.getPath());
    }
    static List<Item> trash(Context c, Store st) {
        List<Item> r = new ArrayList<>(); JSONObject o = st.object(TRASH); for (int z : new int[]{PHONE, HOME}) { if (z == PHONE ? !phoneAllowed(c) : !Linux.installed(c)) continue; File[] l; try { l = file(c, z, bin(z), true).listFiles(); } catch (IOException e) { continue; } if (l == null) continue;
            for (File f : l) { String n = f.getName(); int at = n.indexOf('~'); if (at < 1) continue; long when; try { when = Long.parseLong(n.substring(0, at)); } catch (NumberFormatException e) { continue; } Item i = item(z, bin(z) + "/" + n, n.substring(at + 1)); if (System.currentTimeMillis() - when > KEEP) { try { gone(c, z, i.path); } catch (IOException ignored) {} continue; } i.time = when; i.size = f.length(); i.dir = f.isDirectory(); i.from = o.optString((z == PHONE ? "p/" : "l/") + n, (z == PHONE ? PHONE_ROOT + "/Download/" : "/root/") + i.name); r.add(i); } }
        return r;
    }
    static void back(Context c, Item i) throws IOException { String dir = DeathStar.parent(i.from); File d = file(c, i.zone, dir, true); if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Its old folder couldn't be made again"); File t = new File(d, DeathStar.unused(d.toPath(), i.name)); Files.move(file(c, i.zone, i.path, false).toPath(), t.toPath()); seen(c, i.zone, t.getPath()); }

    // ---------------------------------------------------------------- other apps

    /** An address other apps can open once they are handed it. */
    static Uri uri(Context c, Item i) throws IOException {
        String id; if (i.zone == PHONE) id = "sd:" + i.path.substring(PHONE_ROOT.length()); else if (i.zone != BRIDGE) id = DeathStar.clean(i.path);
        else { File[] old = shelf(c).listFiles(); if (old != null) for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 3600000) f.delete(); File f = new File(shelf(c), i.name); try (InputStream in = read(c, i); OutputStream o = new FileOutputStream(f)) { byte[] b = new byte[1 << 16]; for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k); } id = "tmp:" + i.name; }
        return DocumentsContract.buildDocumentUri(DeathStar.AUTHORITY, id);
    }
    private Star() {}
}
