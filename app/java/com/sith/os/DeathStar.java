package com.sith.os;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;

/** Sith Linux as a drive in Android's Files app. A document's id is its path inside Linux. Only the system's file picker may ask; other apps get what the user picks. */
public final class DeathStar extends DocumentsProvider {
    static final String AUTHORITY = "com.sith.os.files", NAME = "DEATH STAR", HOME = "home";
    private static final String[] ROOT = {Root.COLUMN_ROOT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_AVAILABLE_BYTES},
        DOC = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS};
    /** Where files may be made, moved and deleted. Elsewhere a slip would break Linux, so files there can only be read and edited. */
    private static final String[] FREE = {"/root", "/home", "/opt", "/srv", "/tmp", "/mnt", "/media", "/usr/local"};

    @Override public boolean onCreate() { return true; }
    static void changed(Context c) { try { c.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(AUTHORITY), null); } catch (RuntimeException ignored) {} }

    // ---------------------------------------------------------------- paths

    static Path base(Context c) { return Linux.root(c).toPath(); }
    /** Tidy and absolute; anything that climbs is refused. */
    static String clean(String id) throws FileNotFoundException {
        if (id == null || !id.startsWith("/") || id.indexOf('\0') >= 0) throw new FileNotFoundException("No such file"); StringBuilder b = new StringBuilder();
        for (String s : id.split("/")) { if (s.isEmpty() || s.equals(".")) continue; if (s.equals("..")) throw new FileNotFoundException("No such file"); b.append('/').append(s); } return b.length() == 0 ? "/" : b.toString();
    }
    /** The real file behind a path in Linux. Links are followed as Linux would: an absolute one starts at Linux's own root, and none leads out of it. */
    static Path find(Path base, String id, boolean last) throws FileNotFoundException {
        ArrayDeque<String> todo = new ArrayDeque<>(); for (String s : clean(id).split("/")) if (!s.isEmpty()) todo.add(s); Path at = base; int hops = 0;
        while (!todo.isEmpty()) {
            String s = todo.poll(); if (s.isEmpty() || s.equals(".")) continue; if (s.equals("..")) { if (!at.equals(base)) at = at.getParent(); continue; }
            Path next = at.resolve(s); if (!Files.isSymbolicLink(next) || todo.isEmpty() && !last) { at = next; continue; } if (++hops > 40) throw new FileNotFoundException("The link goes in circles");
            String to; try { to = Files.readSymbolicLink(next).toString(); } catch (IOException e) { throw new FileNotFoundException("The link can't be read"); }
            // proot's stand-ins for hard links hold the phone's own path
            if (to.equals(base.toString()) || to.startsWith(base + "/")) to = to.substring(base.toString().length()) + "/"; if (to.startsWith("/")) at = base;
            String[] l = to.split("/"); for (int i = l.length - 1; i >= 0; i--) if (!l[i].isEmpty()) todo.addFirst(l[i]);
        }
        return at;
    }
    /** The real file behind any id: "sd:/…" is the phone's storage, "tmp:NAME" a copy made for opening, the rest is Linux. The last two are never listed. */
    private Path real(String id) throws FileNotFoundException {
        if (id != null && id.startsWith("sd:")) return new File(Star.PHONE_ROOT + clean(id.substring(3))).toPath();
        if (id != null && id.startsWith("tmp:")) { String n = clean("/" + id.substring(4)); if (n.lastIndexOf('/') != 0 || n.length() < 2) throw new FileNotFoundException("No such file"); return new File(Star.shelf(getContext()), n).toPath(); }
        return find(base(getContext()), id, true);
    }
    private static boolean outside(String id) { return id != null && (id.startsWith("sd:") || id.startsWith("tmp:")); }
    static boolean free(String id) { for (String f : FREE) if (id.startsWith(f + "/")) return true; return false; }
    static boolean freeIn(String dir) { for (String f : FREE) if (dir.equals(f) || dir.startsWith(f + "/")) return true; return false; }
    static String parent(String id) { int i = id.lastIndexOf('/'); return i <= 0 ? "/" : id.substring(0, i); }
    private static String name(String id) { return id.equals("/") ? NAME : id.equals("/root") ? "Home" : id.substring(id.lastIndexOf('/') + 1); }
    static String join(String dir, String n) { return dir.equals("/") ? "/" + n : dir + "/" + n; }
    /** A name nobody has yet: note.txt, note (1).txt. */
    static String unused(Path dir, String want) {
        String n = want == null ? "" : want.replaceAll("[/\\p{Cntrl}]", "_").trim(); if (n.isEmpty() || n.equals(".") || n.equals("..")) n = "file"; int dot = n.lastIndexOf('.'); String a = dot > 0 ? n.substring(0, dot) : n, b = dot > 0 ? n.substring(dot) : "", r = n;
        for (int i = 1; Files.exists(dir.resolve(r), LinkOption.NOFOLLOW_LINKS); i++) r = a + " (" + i + ")" + b; return r;
    }
    static String mime(Path p, String n) {
        if (Files.isDirectory(p)) return Document.MIME_TYPE_DIR; int d = n.lastIndexOf('.'); String x = d > 0 ? n.substring(d + 1).toLowerCase(Locale.ROOT) : "", m = x.isEmpty() ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(x); if (m != null) return m;
        // code and settings open in a text editor; a quick look tells them from programs
        try { if (!Files.isRegularFile(p)) return "application/octet-stream"; byte[] b = new byte[512]; int k; try (java.io.InputStream in = Files.newInputStream(p)) { k = in.read(b); } for (int i = 0; i < k; i++) if (b[i] == 0) return "application/octet-stream"; return "text/plain"; } catch (IOException e) { return "application/octet-stream"; }
    }
    private void told(String dir) { getContext().getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(AUTHORITY, dir), null); }

    // ---------------------------------------------------------------- looking

    @Override public Cursor queryRoots(String[] p) {
        MatrixCursor m = new MatrixCursor(p == null ? ROOT : p); if (!Linux.installed(getContext())) return m; long room = Linux.root(getContext()).getUsableSpace(); int f = Root.FLAG_LOCAL_ONLY | Root.FLAG_SUPPORTS_CREATE | Root.FLAG_SUPPORTS_IS_CHILD | Root.FLAG_SUPPORTS_SEARCH;
        String[][] l = {{HOME, NAME, "Your Linux home folder", "/root"}, {"all", NAME + " core", "All of Sith Linux", "/"}};
        for (String[] r : l) m.newRow().add(Root.COLUMN_ROOT_ID, r[0]).add(Root.COLUMN_TITLE, r[1]).add(Root.COLUMN_SUMMARY, r[2]).add(Root.COLUMN_DOCUMENT_ID, r[3]).add(Root.COLUMN_FLAGS, r[0].equals(HOME) ? f : f & ~Root.FLAG_SUPPORTS_CREATE).add(Root.COLUMN_ICON, 0x7F010005).add(Root.COLUMN_AVAILABLE_BYTES, room);
        return m;
    }
    private void row(MatrixCursor m, String id) {
        Path p; try { p = find(base(getContext()), id, true); } catch (FileNotFoundException e) { return; } boolean there = Files.exists(p), dir = Files.isDirectory(p), mine = free(id); String n = name(id), t = there ? mime(p, n) : "application/octet-stream"; File f = p.toFile();
        int g = 0; if (dir) { if (freeIn(id)) g |= Document.FLAG_DIR_SUPPORTS_CREATE; } else if (there && f.canWrite()) g |= Document.FLAG_SUPPORTS_WRITE; if (mine) g |= Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME | Document.FLAG_SUPPORTS_MOVE; if (there) g |= Document.FLAG_SUPPORTS_COPY; if (t.startsWith("image/") && f.length() < 8 << 20) g |= Document.FLAG_SUPPORTS_THUMBNAIL;
        m.newRow().add(Document.COLUMN_DOCUMENT_ID, id).add(Document.COLUMN_DISPLAY_NAME, n).add(Document.COLUMN_MIME_TYPE, t).add(Document.COLUMN_SIZE, dir ? null : f.length()).add(Document.COLUMN_LAST_MODIFIED, f.lastModified()).add(Document.COLUMN_FLAGS, g);
    }
    @Override public Cursor queryDocument(String id, String[] p) throws FileNotFoundException {
        if (outside(id)) { Path f = real(id); if (!Files.isRegularFile(f)) throw new FileNotFoundException("It's gone"); String n = f.getFileName().toString(); MatrixCursor m = new MatrixCursor(p == null ? DOC : p); m.newRow().add(Document.COLUMN_DOCUMENT_ID, id).add(Document.COLUMN_DISPLAY_NAME, n).add(Document.COLUMN_MIME_TYPE, mime(f, n)).add(Document.COLUMN_SIZE, f.toFile().length()).add(Document.COLUMN_LAST_MODIFIED, f.toFile().lastModified()).add(Document.COLUMN_FLAGS, id.startsWith("sd:") ? Document.FLAG_SUPPORTS_WRITE : 0); return m; }
        id = clean(id); if (!Files.exists(find(base(getContext()), id, false), LinkOption.NOFOLLOW_LINKS)) throw new FileNotFoundException("It's gone"); MatrixCursor m = new MatrixCursor(p == null ? DOC : p); row(m, id); return m; }
    @Override public Cursor queryChildDocuments(String id, String[] p, String sort) throws FileNotFoundException {
        id = clean(id); MatrixCursor m = new MatrixCursor(p == null ? DOC : p); String[] l = find(base(getContext()), id, true).toFile().list(); if (l == null) throw new FileNotFoundException("The folder can't be opened"); Arrays.sort(l);
        for (String n : l) if (!n.startsWith(".l2s.")) row(m, join(id, n)); m.setNotificationUri(getContext().getContentResolver(), DocumentsContract.buildChildDocumentsUri(AUTHORITY, id)); return m;
    }
    @Override public Cursor querySearchDocuments(String root, String q, String[] p) throws FileNotFoundException {
        MatrixCursor m = new MatrixCursor(p == null ? DOC : p); String w = q.toLowerCase(Locale.ROOT); ArrayDeque<String> d = new ArrayDeque<>(); d.add(root.equals(HOME) ? "/root" : "/"); Path b = base(getContext()); long end = System.currentTimeMillis() + 8000;
        while (!d.isEmpty() && m.getCount() < 200 && System.currentTimeMillis() < end) { String at = d.poll(); String[] l = find(b, at, false).toFile().list(); if (l == null) continue; for (String n : l) { if (n.startsWith(".l2s.")) continue; String id = join(at, n); if (n.toLowerCase(Locale.ROOT).contains(w)) row(m, id); if (Files.isDirectory(find(b, id, false), LinkOption.NOFOLLOW_LINKS)) d.add(id); } } return m;
    }
    @Override public boolean isChildDocument(String a, String b) { try { a = clean(a); b = clean(b); return a.equals("/") || b.equals(a) || b.startsWith(a + "/"); } catch (FileNotFoundException e) { return false; } }
    @Override public String getDocumentType(String id) throws FileNotFoundException { Path p = real(id); return mime(p, id.substring(id.lastIndexOf('/') + 1)); }
    @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal s) throws FileNotFoundException {
        File f = real(id).toFile(); if (id.startsWith("tmp:")) mode = "r"; if (!f.isFile()) throw new FileNotFoundException("That isn't a file"); return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode));
    }
    @Override public android.content.res.AssetFileDescriptor openDocumentThumbnail(String id, android.graphics.Point size, CancellationSignal s) throws FileNotFoundException { return new android.content.res.AssetFileDescriptor(openDocument(id, "r", s), 0, android.content.res.AssetFileDescriptor.UNKNOWN_LENGTH); }

    // ---------------------------------------------------------------- changing

    private Path may(String id) throws FileNotFoundException { if (!free(id)) throw new FileNotFoundException("That belongs to Linux itself"); return find(base(getContext()), id, false); }
    private Path into(String dir) throws FileNotFoundException { if (!freeIn(dir)) throw new FileNotFoundException("That folder belongs to Linux itself"); Path p = find(base(getContext()), dir, true); if (!Files.isDirectory(p)) throw new FileNotFoundException("That isn't a folder"); return p; }
    private static FileNotFoundException no(String s, IOException e) { FileNotFoundException f = new FileNotFoundException(s); f.initCause(e); return f; }

    @Override public String createDocument(String dir, String mime, String want) throws FileNotFoundException {
        dir = clean(dir); Path d = into(dir); String n = unused(d, want); try { if (Document.MIME_TYPE_DIR.equals(mime)) Files.createDirectory(d.resolve(n)); else Files.createFile(d.resolve(n)); } catch (IOException e) { throw no("It couldn't be made", e); } told(dir); return join(dir, n);
    }
    @Override public void deleteDocument(String id) throws FileNotFoundException { id = clean(id); try { wipe(may(id)); } catch (FileNotFoundException e) { throw e; } catch (IOException e) { throw no("It couldn't be deleted", e); } revokeDocumentPermission(id); told(parent(id)); }
    @Override public void removeDocument(String id, String dir) throws FileNotFoundException { deleteDocument(id); }
    @Override public String renameDocument(String id, String want) throws FileNotFoundException {
        id = clean(id); Path p = may(id); if (want != null && want.equals(name(id))) return null; String n = unused(p.getParent(), want); try { Files.move(p, p.resolveSibling(n)); } catch (IOException e) { throw no("It couldn't be renamed", e); } revokeDocumentPermission(id); told(parent(id)); return join(parent(id), n);
    }
    @Override public String moveDocument(String id, String from, String to) throws FileNotFoundException {
        id = clean(id); to = clean(to); Path p = may(id), d = into(to); if (d.startsWith(p)) throw new FileNotFoundException("A folder can't go into itself"); String n = unused(d, name(id)); try { Files.move(p, d.resolve(n)); } catch (IOException e) { throw no("It couldn't be moved", e); } revokeDocumentPermission(id); told(parent(id)); told(to); return join(to, n);
    }
    @Override public String copyDocument(String id, String to) throws FileNotFoundException {
        id = clean(id); to = clean(to); Path p = find(base(getContext()), id, true), d = into(to); if (d.startsWith(p)) throw new FileNotFoundException("A folder can't go into itself"); String n = unused(d, name(id)); try { copy(p, d.resolve(n)); } catch (IOException e) { throw no("It couldn't be copied", e); } told(to); return join(to, n);
    }
    /** Deletes links themselves, never what they point to. */
    static void wipe(Path p) throws IOException { if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) { File[] l = p.toFile().listFiles(); if (l != null) for (File f : l) wipe(f.toPath()); } Files.delete(p); }
    static void copy(Path a, Path b) throws IOException {
        if (Files.isDirectory(a, LinkOption.NOFOLLOW_LINKS)) { Files.createDirectory(b); File[] l = a.toFile().listFiles(); if (l != null) for (File f : l) copy(f.toPath(), b.resolve(f.getName())); } else Files.copy(a, b, LinkOption.NOFOLLOW_LINKS, StandardCopyOption.COPY_ATTRIBUTES);
    }
}
