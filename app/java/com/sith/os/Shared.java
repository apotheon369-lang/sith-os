package com.sith.os;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Saves sound files in the phone's Music folder on every Android version. */
final class Shared {
    interface Write { void to(OutputStream o) throws IOException; }
    /** Android 8 and 9 ask for a permission first. False when the question is on screen now: the user tries again after it. */
    static boolean ready(Activity a) {
        if (Build.VERSION.SDK_INT >= 29 || a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true;
        a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 78); return false;
    }
    /** Writes Music/folder/name and returns its address for sharing. Off the main thread. */
    static Uri music(Context c, String folder, String name, String mime, Write w) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver r = c.getContentResolver(); ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, mime); v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/" + folder); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri u = r.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v); if (u == null) throw new IOException("No place to save");
            try { try (OutputStream o = r.openOutputStream(u)) { w.to(o); } v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0); r.update(u, v, null, null); return u; }
            catch (IOException | RuntimeException e) { try { r.delete(u, null, null); } catch (RuntimeException ignored) {} throw e; }
        }
        File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), folder), f = new File(d, name); if (!d.isDirectory() && !d.mkdirs()) throw new IOException("No place to save");
        try (OutputStream o = new FileOutputStream(f)) { w.to(o); } catch (IOException | RuntimeException e) { f.delete(); throw e; }
        final Uri[] at = new Uri[1]; final CountDownLatch done = new CountDownLatch(1); MediaScannerConnection.scanFile(c, new String[]{f.getPath()}, new String[]{mime}, (p, u) -> { at[0] = u; done.countDown(); });
        try { done.await(8, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } return at[0];
    }
    private Shared() {}
}
