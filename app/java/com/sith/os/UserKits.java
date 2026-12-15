package com.sith.os;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The user's own drum kits: sounds read from WAV, MP3 and other audio files, kept in the app as mono 48 kHz. */
final class UserKits {
    private static final int SR = 48000;
    /** Grows with every change, so the engine knows to render again. */
    static volatile int version;

    static final class Kit {
        final String id; String name = "My kit"; int base;
        final String[] sound = new String[8]; final float[] from = new float[8], to = new float[8], pitch = new float[8], gain = new float[8]; final boolean[] back = new boolean[8];
        Kit(String id) { this.id = id; for (int i = 0; i < 8; i++) reset(i); }
        void reset(int i) { sound[i] = ""; from[i] = 0; to[i] = 1; pitch[i] = 0; gain[i] = 1; back[i] = false; }
    }
    private static File root(Context c) { return new File(c.getFilesDir(), "kits"); }
    private static File dir(Context c, String id) { return new File(root(c), id.replaceAll("[^a-z0-9]", "")); }
    static File pcm(Context c, String id, int pad) { return new File(dir(c, id), "pad" + pad + ".pcm"); }

    static List<Kit> list(Context c) { List<Kit> l = new ArrayList<>(); File[] f = root(c).listFiles(); if (f != null) { java.util.Arrays.sort(f); for (File d : f) { Kit k = get(c, d.getName()); if (k != null) l.add(k); } } return l; }
    static Kit get(Context c, String id) {
        if (id == null || id.isEmpty()) return null; File f = new File(dir(c, id), "kit.json"); if (!f.isFile()) return null;
        Kit k = new Kit(id);
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); k.name = o.optString("name", "My kit"); k.base = SynthSong.clamp(o.optInt("base"), 0, 11); JSONArray a = o.optJSONArray("pads");
            if (a != null) for (int i = 0; i < Math.min(8, a.length()); i++) { JSONObject p = a.optJSONObject(i); if (p == null) continue; k.sound[i] = p.optString("sound", ""); k.from[i] = f(p, "from", 0, 0, 1); k.to[i] = f(p, "to", 1, 0, 1); k.pitch[i] = f(p, "pitch", 0, -24, 24); k.gain[i] = f(p, "gain", 1, 0, 2); k.back[i] = p.optBoolean("back"); }
        } catch (IOException | JSONException e) { return k; }
        return k;
    }
    private static float f(JSONObject o, String n, float d, float lo, float hi) { double v = o.optDouble(n, d); return Double.isNaN(v) ? d : (float) Math.max(lo, Math.min(hi, v)); }
    static Kit create(Context c, int base) { List<Kit> l = list(c); Kit k = new Kit("k" + Long.toString(System.currentTimeMillis(), 36)); k.base = base; int n = l.size() + 1; for (boolean again = true; again; ) { again = false; k.name = "My kit " + n; for (Kit x : l) if (x.name.equals(k.name)) { again = true; n++; break; } } save(c, k); return k; }
    static boolean save(Context c, Kit k) {
        File d = dir(c, k.id); if (!d.isDirectory() && !d.mkdirs()) return false;
        try {
            JSONArray a = new JSONArray(); for (int i = 0; i < 8; i++) a.put(new JSONObject().put("sound", k.sound[i]).put("from", (double) k.from[i]).put("to", (double) k.to[i]).put("pitch", (double) k.pitch[i]).put("gain", (double) k.gain[i]).put("back", k.back[i]));
            File t = new File(d, "kit.tmp"); try (FileOutputStream o = new FileOutputStream(t)) { o.write(new JSONObject().put("name", k.name).put("base", k.base).put("pads", a).toString().getBytes(StandardCharsets.UTF_8)); }
            version++; return t.renameTo(new File(d, "kit.json"));
        } catch (IOException | JSONException e) { return false; }
    }
    static void delete(Context c, String id) { File[] f = dir(c, id).listFiles(); if (f != null) for (File x : f) x.delete(); dir(c, id).delete(); version++; }

    /** The stored sound, or null. */
    static float[] raw(Context c, String id, int pad) {
        return read(pcm(c, id, pad));
    }
    private static float[] read(File f) {
        if (!f.isFile()) return null;
        try { java.nio.ShortBuffer b = ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); float[] x = new float[b.remaining()]; for (int i = 0; i < x.length; i++) x[i] = b.get(i) / 32768f; return x; } catch (IOException e) { return null; }
    }
    /** One pad ready to play: the user's sound cut, turned, tuned and faded, else the base kit's. */
    static float[] pad(Context c, Kit k, int i, float tuning) {
        float[] x = k == null || k.sound[i].isEmpty() ? null : raw(c, k.id, i); if (x == null || x.length < 64) return null;
        int a = (int) (Math.min(k.from[i], k.to[i]) * x.length), b = (int) (Math.max(k.from[i], k.to[i]) * x.length); if (b - a < 64) b = Math.min(x.length, a + 64); if (b - a < 64) a = Math.max(0, b - 64);
        float[] y = java.util.Arrays.copyOfRange(x, a, b); if (k.back[i]) for (int p = 0, q = y.length - 1; p < q; p++, q--) { float t = y[p]; y[p] = y[q]; y[q] = t; }
        y = speed(y, Math.pow(2, k.pitch[i] / 12)); float pk = 1e-4f; for (float v : y) pk = Math.max(pk, Math.abs(v)); float g = .89f / pk * k.gain[i];
        int in = Math.min(24, y.length / 4), out = Math.min(240, y.length / 4); for (int n = 0; n < y.length; n++) { float e = n < in ? n / (float) in : 1; int left = y.length - 1 - n; if (left < out) e *= left / (float) out; y[n] *= g * e; }
        return y;
    }
    /** Plays x faster by a ratio, with cubic interpolation. */
    static float[] speed(float[] x, double r) {
        if (Math.abs(r - 1) < 1e-5 || x.length < 4) return x; int n = Math.max(1, (int) (x.length / r)); float[] y = new float[n];
        for (int i = 0; i < n; i++) { double p = i * r; int k = (int) p; float f = (float) (p - k), a = x[Math.max(0, k - 1)], b = x[Math.min(x.length - 1, k)], c = x[Math.min(x.length - 1, k + 1)], d = x[Math.min(x.length - 1, k + 2)]; y[i] = b + .5f * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a))); }
        return y;
    }

    /** Reads an audio file into a pad. Off the main thread. Throws with words for the user when it can't. */
    static void put(Context c, Kit k, int pad, Uri u) throws IOException {
        float[] x = decode(c, u, 12); int a = 0; while (a < x.length && Math.abs(x[a]) < .003f) a++; if (a >= x.length - 64) throw new IOException("That file is silent"); a = Math.max(0, a - 48); // starts at the sound, so pads feel quick
        File d = dir(c, k.id); if (!d.isDirectory() && !d.mkdirs()) throw new IOException("No room to save the sound");
        ByteBuffer b = ByteBuffer.allocate((x.length - a) * 2).order(ByteOrder.LITTLE_ENDIAN); for (int i = a; i < x.length; i++) b.putShort((short) Math.round(Math.max(-1, Math.min(1, x[i])) * 32767));
        File t = new File(d, "pad.tmp"); try (FileOutputStream o = new FileOutputStream(t)) { o.write(b.array()); } if (!t.renameTo(pcm(c, k.id, pad))) throw new IOException("No room to save the sound");
        k.reset(pad); k.sound[pad] = name(c, u); save(c, k);
    }
    // Sounds for the playlist: up to 30 seconds each, kept by id.
    private static File clipFile(Context c, String id) { return new File(new File(c.getFilesDir(), "clips"), id.replaceAll("[^a-z0-9]", "") + ".pcm"); }
    /** Keeps an audio file for the playlist. Returns {id, name}. Off the main thread. */
    static String[] clip(Context c, Uri u) throws IOException {
        float[] x = decode(c, u, 30); float pk = 0; for (float v : x) pk = Math.max(pk, Math.abs(v)); if (pk < .003f) throw new IOException("That file is silent");
        ByteBuffer b = ByteBuffer.allocate(x.length * 2).order(ByteOrder.LITTLE_ENDIAN); for (float v : x) b.putShort((short) Math.round(Math.max(-1, Math.min(1, v * .89f / pk)) * 32767));
        String id = "c" + Long.toString(System.nanoTime(), 36).replace("-", "n"); File f = clipFile(c, id); f.getParentFile().mkdirs(); try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); } catch (IOException e) { f.delete(); throw new IOException("No room to save the sound"); } return new String[]{id, name(c, u)};
    }
    static float[] clip(Context c, String id) { if (id.isEmpty()) return null; float[] x = read(clipFile(c, id)); if (x == null) return null; int n = Math.min(240, x.length / 4); for (int i = 0; i < n; i++) { x[i] *= i / (float) n; x[x.length - 1 - i] *= i / (float) n; } return x; }
    /** Deletes playlist sounds that no song in this text names. */
    static void tidy(Context c, String songs) { File[] l = new File(c.getFilesDir(), "clips").listFiles(); if (l != null) for (File f : l) { String n = f.getName(); if (n.endsWith(".pcm") && !songs.contains(n.substring(0, n.length() - 4))) f.delete(); } }
    private static String name(Context c, Uri u) {
        String n = null; try (Cursor q = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (q != null && q.moveToFirst()) n = q.getString(0); } catch (RuntimeException ignored) {}
        if (n == null || n.isEmpty()) return "Sound"; int dot = n.lastIndexOf('.'); return dot > 0 ? n.substring(0, dot) : n;
    }
    private static float[] decode(Context c, Uri u, int seconds) throws IOException {
        MediaExtractor ex = new MediaExtractor(); MediaCodec dec = null;
        try (AssetFileDescriptor fd = c.getContentResolver().openAssetFileDescriptor(u, "r")) {
            if (fd == null) throw new IOException("That file can't be opened");
            if (fd.getDeclaredLength() < 0) ex.setDataSource(fd.getFileDescriptor()); else ex.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getDeclaredLength());
            MediaFormat f = null; for (int i = 0; i < ex.getTrackCount(); i++) { MediaFormat m = ex.getTrackFormat(i); if (m.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { ex.selectTrack(i); f = m; break; } }
            if (f == null) throw new IOException("There's no sound in that file");
            dec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)); dec.configure(f, null, null, 0); dec.start();
            int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), enc = f.containsKey(MediaFormat.KEY_PCM_ENCODING) ? f.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
            float[] out = new float[SR * 2]; int n = 0, idle = 0; boolean fed = false; MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            while (idle < 300) {
                if (!fed) { int i = dec.dequeueInputBuffer(5000); if (i >= 0) { int r = ex.readSampleData(dec.getInputBuffer(i), 0); if (r < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; } else { dec.queueInputBuffer(i, 0, r, ex.getSampleTime(), 0); ex.advance(); } } }
                int o = dec.dequeueOutputBuffer(bi, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { MediaFormat m = dec.getOutputFormat(); rate = m.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = m.getInteger(MediaFormat.KEY_CHANNEL_COUNT); if (m.containsKey(MediaFormat.KEY_PCM_ENCODING)) enc = m.getInteger(MediaFormat.KEY_PCM_ENCODING); }
                if (o < 0) { idle++; continue; } idle = 0;
                ByteBuffer b = dec.getOutputBuffer(o); if (b != null && bi.size > 0) {
                    b.order(ByteOrder.LITTLE_ENDIAN); b.position(bi.offset); b.limit(bi.offset + bi.size); int w = enc == AudioFormat.ENCODING_PCM_FLOAT || enc == 22 ? 4 : enc == 21 ? 3 : enc == AudioFormat.ENCODING_PCM_8BIT ? 1 : 2;
                    while (b.remaining() >= w * ch) { float s = 0; for (int q = 0; q < ch; q++) s += enc == AudioFormat.ENCODING_PCM_FLOAT ? b.getFloat() : enc == 22 ? b.getInt() / 2147483648f : w == 3 ? ((b.get() & 255) << 8 | (b.get() & 255) << 16 | b.get() << 24) / 2147483648f : w == 1 ? ((b.get() & 255) - 128) / 128f : b.getShort() / 32768f; if (n == out.length) out = java.util.Arrays.copyOf(out, n * 2); out[n++] = s / ch; }
                }
                dec.releaseOutputBuffer(o, false); if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || n >= (long) rate * seconds) break;
            }
            if (n < 64) throw new IOException("That file has no sound I can read"); float[] x = speed(java.util.Arrays.copyOf(out, n), rate / (double) SR); return x.length > SR * seconds ? java.util.Arrays.copyOf(x, SR * seconds) : x;
        } catch (RuntimeException e) { throw new IOException("This phone can't read that kind of file"); }
        finally { if (dec != null) dec.release(); ex.release(); }
    }
    private UserKits() {}
}
